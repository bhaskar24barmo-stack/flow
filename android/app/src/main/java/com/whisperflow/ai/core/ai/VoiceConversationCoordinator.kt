package com.whisperflow.ai.core.ai

import com.whisperflow.ai.data.db.ChatDao
import com.whisperflow.ai.data.db.ChatMessageEntity
import com.whisperflow.ai.data.db.ConversationEntity
import com.whisperflow.ai.model.AppSettings
import kotlinx.coroutines.flow.firstOrNull
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Coordinates one-to-one voice conversation ("Talk mode") between the user and Flowba AI.
 *
 * Stores all turns locally in Room ([ChatDao]) only, sends at most the last [MAX_HISTORY_TURNS]
 * messages (10 turns = 20 messages) to `/api/v1/ai/chat`, streams reply tokens cleanly, and
 * supports clearing local conversation history.
 */
@Singleton
class VoiceConversationCoordinator @Inject constructor(
    private val chatDao: ChatDao,
    private val aiRepository: AiRepository,
) {
    private var talkConversationId: String? = null

    suspend fun ensureTalkConversation(): String {
        talkConversationId?.let { existingId ->
            if (chatDao.getConversation(existingId) != null) return existingId
        }
        val convList = chatDao.observeConversations().firstOrNull().orEmpty()
        val found = convList.firstOrNull { it.title == TALK_CONVERSATION_TITLE }
        if (found != null) {
            talkConversationId = found.id
            return found.id
        }
        val newId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        chatDao.upsertConversation(
            ConversationEntity(
                id = newId,
                title = TALK_CONVERSATION_TITLE,
                createdAt = now,
                updatedAt = now,
            )
        )
        talkConversationId = newId
        return newId
    }

    suspend fun sendTurn(
        userSpeech: String,
        settings: AppSettings,
        onDelta: (String) -> Unit = {},
    ): Result<String> {
        val prompt = userSpeech.trim()
        if (prompt.isEmpty()) {
            return Result.failure(IllegalArgumentException("Spoken message is empty."))
        }
        val unavailable = aiRepository.unavailableReason()
        if (unavailable != null) {
            return Result.failure(AiException(AiError.NotConfigured))
        }

        val convId = ensureTalkConversation()
        val now = System.currentTimeMillis()
        val userMsg = ChatMessageEntity(
            id = UUID.randomUUID().toString(),
            conversationId = convId,
            role = "user",
            content = prompt,
            createdAt = now,
        )
        val prior = chatDao.getMessagesOnce(convId)
        chatDao.upsertMessage(userMsg)
        chatDao.touchConversation(convId, now)

        val window = (prior + userMsg)
            .takeLast(MAX_HISTORY_TURNS * 2)
            .map { entity ->
                ChatMessage(
                    role = when (entity.role) {
                        "assistant" -> ChatRole.ASSISTANT
                        "system" -> ChatRole.SYSTEM
                        else -> ChatRole.USER
                    },
                    content = entity.content,
                )
            }

        val builder = StringBuilder()
        var streamError: AiError? = null

        aiRepository.streamChat(window, conversationId = convId, voiceMode = true).collect { event ->
            when (event) {
                is ChatStreamEvent.Delta -> {
                    builder.append(event.text)
                    onDelta(builder.toString())
                }
                is ChatStreamEvent.Done -> Unit
                is ChatStreamEvent.Error -> {
                    streamError = event.error
                }
            }
        }

        val err = streamError
        if (err != null) {
            return Result.failure(AiException(err))
        }

        val reply = builder.toString().trim()
        if (reply.isEmpty()) {
            return Result.failure(AiException(AiError.ServerError("Empty AI reply.")))
        }

        val replyAt = System.currentTimeMillis()
        chatDao.upsertMessage(
            ChatMessageEntity(
                id = UUID.randomUUID().toString(),
                conversationId = convId,
                role = "assistant",
                content = reply,
                createdAt = replyAt,
            )
        )
        chatDao.touchConversation(convId, replyAt)
        return Result.success(reply)
    }

    suspend fun clearHistory() {
        talkConversationId = null
        chatDao.clearAllConversations()
    }

    companion object {
        const val TALK_CONVERSATION_TITLE = "Flowba Talk"
        const val MAX_HISTORY_TURNS = 10
    }
}
