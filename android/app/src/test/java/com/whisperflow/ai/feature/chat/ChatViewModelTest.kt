package com.whisperflow.ai.feature.chat

import com.whisperflow.ai.core.ai.AiProvider
import com.whisperflow.ai.core.ai.AiRepository
import com.whisperflow.ai.core.ai.ChatMessage
import com.whisperflow.ai.core.ai.ChatStreamEvent
import com.whisperflow.ai.core.ai.RewriteMode
import com.whisperflow.ai.core.ai.UnavailableLocalModel
import com.whisperflow.ai.core.auth.AppConfig
import com.whisperflow.ai.core.auth.AuthRemoteClient
import com.whisperflow.ai.core.auth.AuthRepository
import com.whisperflow.ai.core.auth.AuthSession
import com.whisperflow.ai.core.auth.InMemoryTokenStore
import com.whisperflow.ai.core.text.AppTextInserter
import com.whisperflow.ai.core.text.InsertMethod
import com.whisperflow.ai.core.text.InsertOutcome
import com.whisperflow.ai.core.text.InsertResult
import com.whisperflow.ai.core.voice.SpeechSpeaker
import com.whisperflow.ai.data.CloudSyncPort
import com.whisperflow.ai.data.SettingsSource
import com.whisperflow.ai.data.db.ChatDao
import com.whisperflow.ai.data.db.ChatMessageEntity
import com.whisperflow.ai.data.db.ConversationEntity
import com.whisperflow.ai.model.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun sendMessagePersistsConversationStreamsReplyAndSpeaksWhenEnabled() = runTest(testDispatcher) {
        val dao = FakeChatDao()
        val speaker = FakeSpeechSpeaker()
        val sync = FakeCloudSyncPort()
        val settings = FakeSettingsSource(AppSettings(voiceRepliesEnabled = true, cloudSyncEnabled = true))
        val vm = makeViewModel(
            dao = dao,
            signedIn = true,
            speaker = speaker,
            settingsSource = settings,
            cloudSync = sync,
        )

        val collectJob = launch { vm.uiState.collect {} }
        vm.sendMessage("Draft a quick hello")
        advanceUntilIdle()

        val state = vm.uiState.value
        assertFalse(state.isStreaming)
        assertEquals(1, state.conversations.size)
        assertEquals("Draft a quick hello", state.conversations.first().title)
        assertEquals(2, state.messages.size)
        assertEquals("user", state.messages[0].role)
        assertEquals("assistant", state.messages[1].role)
        assertEquals("Hello from AI", state.messages[1].content)
        assertEquals("Hello from AI", speaker.lastSpoken)
        assertEquals(1, sync.syncCount)

        collectJob.cancel()
    }

    @Test
    fun sendMessageWorksPasswordlessWhenSignedOut() = runTest(testDispatcher) {
        val dao = FakeChatDao()
        val speaker = FakeSpeechSpeaker()
        val vm = makeViewModel(dao = dao, signedIn = false, speaker = speaker)

        val collectJob = launch { vm.uiState.collect {} }
        vm.sendMessage("Hello?")
        advanceUntilIdle()

        val state = vm.uiState.value
        assertFalse(state.requiresSignIn)
        assertEquals(2, state.messages.size)
        assertEquals("Hello from AI", state.messages[1].content)
        assertEquals("Hello from AI", speaker.lastSpoken)

        collectJob.cancel()
    }

    @Test
    fun sendMessageShowsErrorWhenBackendUrlMissing() = runTest(testDispatcher) {
        val dao = FakeChatDao()
        val vm = makeViewModel(dao = dao, signedIn = false, backendUrl = "")

        val collectJob = launch { vm.uiState.collect {} }
        vm.sendMessage("Hello?")
        advanceUntilIdle()

        val state = vm.uiState.value
        assertFalse(state.requiresSignIn)
        assertNotNull(state.errorMessage)
        assertEquals(0, state.messages.size)

        collectJob.cancel()
    }

    @Test
    fun newSelectDeleteAndInsertIntoFocusedAppWork() = runTest(testDispatcher) {
        val dao = FakeChatDao()
        val inserter = FakeTextInserter()
        val vm = makeViewModel(dao = dao, signedIn = true, inserter = inserter)
        val collectJob = launch { vm.uiState.collect {} }

        vm.startNewConversation()
        advanceUntilIdle()
        val firstId = vm.uiState.value.activeConversationId!!

        vm.startNewConversation()
        advanceUntilIdle()
        val secondId = vm.uiState.value.activeConversationId!!
        assertEquals(2, vm.uiState.value.conversations.size)

        vm.selectConversation(firstId)
        advanceUntilIdle()
        assertEquals(firstId, vm.uiState.value.activeConversationId)

        vm.insertIntoFocusedApp("Insert me")
        advanceUntilIdle()
        assertEquals("Insert me", inserter.lastInserted)
        assertEquals("Inserted into focused app", vm.uiState.value.statusBanner)

        vm.deleteConversation(firstId)
        advanceUntilIdle()
        assertEquals(secondId, vm.uiState.value.activeConversationId)

        collectJob.cancel()
    }

    private fun makeViewModel(
        dao: FakeChatDao,
        signedIn: Boolean,
        speaker: FakeSpeechSpeaker = FakeSpeechSpeaker(),
        inserter: FakeTextInserter = FakeTextInserter(),
        settingsSource: FakeSettingsSource = FakeSettingsSource(AppSettings()),
        cloudSync: FakeCloudSyncPort = FakeCloudSyncPort(),
        backendUrl: String = "https://api.example.com",
    ): ChatViewModel {
        val config = AppConfig(
            backendUrl = backendUrl,
            supabaseUrl = "https://proj.supabase.co",
            supabaseAnonKey = "anon",
            googleWebClientId = "",
        )
        val session = if (signedIn) AuthSession("tok", "ref", 999_999L, "u1", "a@b.com") else null
        val authRepo = AuthRepository(DummyAuthRemote(), InMemoryTokenStore(session), config, clockEpochSec = { 100L })
        val aiRepo = AiRepository(FakeAiProvider(), UnavailableLocalModel(), authRepo, config)
        return ChatViewModel(
            chatDao = dao,
            aiRepository = aiRepo,
            authRepository = authRepo,
            settingsSource = settingsSource,
            cloudSync = cloudSync,
            speaker = speaker,
            textInserter = inserter,
        )
    }

    private class FakeChatDao : ChatDao {
        private val convs = MutableStateFlow<List<ConversationEntity>>(emptyList())
        private val msgs = MutableStateFlow<List<ChatMessageEntity>>(emptyList())

        override fun observeConversations(): Flow<List<ConversationEntity>> =
            convs.map { list -> list.sortedByDescending { it.updatedAt } }

        override suspend fun getConversation(id: String): ConversationEntity? =
            convs.value.firstOrNull { it.id == id }

        override suspend fun upsertConversation(entity: ConversationEntity) {
            convs.value = convs.value.filterNot { it.id == entity.id } + entity
        }

        override suspend fun updateConversationMeta(id: String, title: String, updatedAt: Long) {
            convs.value = convs.value.map { if (it.id == id) it.copy(title = title, updatedAt = updatedAt) else it }
        }

        override suspend fun touchConversation(id: String, updatedAt: Long) {
            convs.value = convs.value.map { if (it.id == id) it.copy(updatedAt = updatedAt) else it }
        }

        override suspend fun deleteConversation(id: String) {
            convs.value = convs.value.filterNot { it.id == id }
            msgs.value = msgs.value.filterNot { it.conversationId == id }
        }

        override suspend fun clearAllConversations() {
            convs.value = emptyList()
            msgs.value = emptyList()
        }

        override fun observeMessages(conversationId: String): Flow<List<ChatMessageEntity>> =
            msgs.map { list -> list.filter { it.conversationId == conversationId }.sortedBy { it.createdAt } }

        override suspend fun getMessagesOnce(conversationId: String): List<ChatMessageEntity> =
            observeMessages(conversationId).first()

        override suspend fun upsertMessage(entity: ChatMessageEntity) {
            msgs.value = msgs.value.filterNot { it.id == entity.id } + entity
        }

        override suspend fun updateMessageContent(id: String, content: String) {
            msgs.value = msgs.value.map { if (it.id == id) it.copy(content = content) else it }
        }
    }

    private class FakeAiProvider : AiProvider {
        override fun streamChat(messages: List<ChatMessage>, conversationId: String?): Flow<ChatStreamEvent> = flow {
            emit(ChatStreamEvent.Delta("Hello "))
            emit(ChatStreamEvent.Delta("from AI"))
            emit(ChatStreamEvent.Done(requestId = "r1"))
        }

        override suspend fun rewrite(text: String, mode: RewriteMode, instruction: String?) = Result.success(text)
        override suspend fun summarize(text: String) = Result.success(text)
        override suspend fun translate(text: String, source: String?, target: String) = Result.success(text)
    }

    private class FakeSpeechSpeaker : SpeechSpeaker {
        private val _speaking = MutableStateFlow(false)
        override val isSpeaking: StateFlow<Boolean> = _speaking
        var lastSpoken: String? = null

        override fun speak(text: String, localeTag: String?) {
            lastSpoken = text
        }

        override fun stop() = Unit
    }

    private class FakeTextInserter : AppTextInserter {
        var lastInserted: String? = null
        override fun insert(text: String, blockedPackages: Set<String>, blocklistEnabled: Boolean): InsertOutcome {
            lastInserted = text
            return InsertOutcome(InsertResult.Inserted, InsertMethod.SetText, "com.notes")
        }
    }

    private class FakeSettingsSource(initial: AppSettings) : SettingsSource {
        override val settings = MutableStateFlow(initial)
    }

    private class FakeCloudSyncPort : CloudSyncPort {
        var syncCount = 0
        override suspend fun syncProfilePreference(enabled: Boolean) = Unit
        override suspend fun syncConversationAndMessages(conversation: ConversationEntity, messages: List<ChatMessageEntity>) {
            syncCount++
        }
        override suspend fun syncDictationIfOptedIn(entity: com.whisperflow.ai.data.db.DictationEntity, cloudSyncEnabled: Boolean) = Unit
    }

    private class DummyAuthRemote : AuthRemoteClient {
        override suspend fun sendEmailOtp(email: String) = Result.success(Unit)
        override suspend fun verifyEmailOtp(email: String, token: String) = Result.failure<AuthSession>(Exception())
        override suspend fun signInWithGoogleIdToken(idToken: String) = Result.failure<AuthSession>(Exception())
        override suspend fun exchangePkceCode(authCode: String, codeVerifier: String) = Result.failure<AuthSession>(Exception())
        override suspend fun refreshSession(refreshToken: String) = Result.failure<AuthSession>(Exception())
        override suspend fun fetchUser(accessToken: String) = Result.failure<Pair<String, String?>>(Exception())
        override suspend fun signOut(accessToken: String) = Result.success(Unit)
        override suspend fun deleteMyData(accessToken: String) = Result.success(Unit)
    }
}
