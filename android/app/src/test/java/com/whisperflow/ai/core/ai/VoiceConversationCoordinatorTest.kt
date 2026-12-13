package com.whisperflow.ai.core.ai

import com.whisperflow.ai.core.auth.AccessTokenProvider
import com.whisperflow.ai.core.auth.AppConfig
import com.whisperflow.ai.core.auth.AuthRepository
import com.whisperflow.ai.core.auth.AuthSession
import com.whisperflow.ai.core.auth.InMemoryTokenStore
import com.whisperflow.ai.core.auth.SupabaseAuthClient
import com.whisperflow.ai.data.db.ChatDao
import com.whisperflow.ai.data.db.ChatMessageEntity
import com.whisperflow.ai.data.db.ConversationEntity
import com.whisperflow.ai.model.AppSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class VoiceConversationCoordinatorTest {

    private lateinit var server: MockWebServer
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private class InMemoryChatDao : ChatDao {
        private val conversations = MutableStateFlow<List<ConversationEntity>>(emptyList())
        private val messages = mutableListOf<ChatMessageEntity>()

        override fun observeConversations(): Flow<List<ConversationEntity>> = conversations

        override suspend fun getConversation(id: String): ConversationEntity? =
            conversations.value.firstOrNull { it.id == id }

        override suspend fun upsertConversation(entity: ConversationEntity) {
            conversations.value = conversations.value.filterNot { it.id == entity.id } + entity
        }

        override suspend fun updateConversationMeta(id: String, title: String, updatedAt: Long) {
            conversations.value = conversations.value.map {
                if (it.id == id) it.copy(title = title, updatedAt = updatedAt) else it
            }
        }

        override suspend fun touchConversation(id: String, updatedAt: Long) {
            conversations.value = conversations.value.map {
                if (it.id == id) it.copy(updatedAt = updatedAt) else it
            }
        }

        override suspend fun deleteConversation(id: String) {
            conversations.value = conversations.value.filterNot { it.id == id }
            messages.removeAll { it.conversationId == id }
        }

        override suspend fun clearAllConversations() {
            conversations.value = emptyList()
            messages.clear()
        }

        override fun observeMessages(conversationId: String): Flow<List<ChatMessageEntity>> =
            conversations.map { messages.filter { it.conversationId == conversationId } }

        override suspend fun getMessagesOnce(conversationId: String): List<ChatMessageEntity> =
            messages.filter { it.conversationId == conversationId }.sortedBy { it.createdAt }

        override suspend fun upsertMessage(entity: ChatMessageEntity) {
            messages.removeAll { it.id == entity.id }
            messages.add(entity)
        }

        override suspend fun updateMessageContent(id: String, content: String) {
            val idx = messages.indexOfFirst { it.id == id }
            if (idx >= 0) messages[idx] = messages[idx].copy(content = content)
        }
    }

    private fun buildCoordinator(dao: ChatDao): VoiceConversationCoordinator {
        val baseUrl = server.url("/").toString().trimEnd('/')
        val cfg = AppConfig(
            backendUrl = baseUrl,
            supabaseUrl = baseUrl,
            supabaseAnonKey = "anon",
            googleWebClientId = "",
        )
        val session = AuthSession(
            accessToken = "jwt",
            refreshToken = "refresh",
            expiresAtEpochSec = (System.currentTimeMillis() / 1000L) + 3600L,
            userId = "u1",
            email = "u@example.com",
        )
        val http = OkHttpClient()
        val auth = AuthRepository(
            remote = SupabaseAuthClient(http, cfg, json),
            tokenStore = InMemoryTokenStore(session),
            config = cfg,
        )
        val provider = BackendAiProvider(
            httpClient = http,
            config = cfg,
            tokenProvider = object : AccessTokenProvider {
                override suspend fun getValidAccessToken(forceRefresh: Boolean): String = "jwt"
            },
            json = json,
        )
        return VoiceConversationCoordinator(
            chatDao = dao,
            aiRepository = AiRepository(provider, UnavailableLocalModel(), auth, cfg),
        )
    }

    @Test
    fun streamsReplyStoresLocallyAndCapsContextTo10Turns() = runTest {
        val dao = InMemoryChatDao()
        val coord = buildCoordinator(dao)

        // Seed 12 prior turns (24 messages) so we verify capping at 10 turns (20 messages)
        val convId = coord.ensureTalkConversation()
        repeat(24) { idx ->
            dao.upsertMessage(
                ChatMessageEntity(
                    id = "seed-$idx",
                    conversationId = convId,
                    role = if (idx % 2 == 0) "user" else "assistant",
                    content = "seed $idx",
                    createdAt = idx.toLong(),
                )
            )
        }

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody(
                    "event: delta\n" +
                        "data: {\"text\":\"Hello \"}\n\n" +
                        "event: delta\n" +
                        "data: {\"text\":\"from Flowba!\"}\n\n" +
                        "event: done\n" +
                        "data: {\"requestId\":\"r1\",\"model\":\"m\",\"tokensIn\":5,\"tokensOut\":3}\n\n"
                )
        )

        val deltas = mutableListOf<String>()
        val res = coord.sendTurn("How is the weather?", AppSettings()) { deltas.add(it) }
        assertTrue(res.isSuccess)
        assertEquals("Hello from Flowba!", res.getOrThrow())
        assertEquals("Hello from Flowba!", deltas.last())

        val reqBody = server.takeRequest().body.readUtf8()
        // Verify seed 0..4 were trimmed (only last 20 messages sent!)
        assertTrue(!reqBody.contains("\"seed 0\""))
        assertTrue(reqBody.contains("\"How is the weather?\""))

        coord.clearHistory()
        assertTrue(dao.getMessagesOnce(convId).isEmpty())
    }

    @Test
    fun mapsDailyQuotaErrorClearly() = runTest {
        val dao = InMemoryChatDao()
        val coord = buildCoordinator(dao)
        server.enqueue(
            MockResponse()
                .setResponseCode(429)
                .setBody("""{"error":{"code":"QUOTA_EXCEEDED","message":"Daily limit"}}""")
        )

        val res = coord.sendTurn("Hi", AppSettings())
        assertTrue(res.isFailure)
        val err = res.exceptionOrNull() as? AiException
        assertTrue(err?.error is AiError.QuotaExceeded || err?.error is AiError.RateLimited)
    }
}
