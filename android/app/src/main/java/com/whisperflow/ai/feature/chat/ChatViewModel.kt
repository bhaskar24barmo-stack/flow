package com.whisperflow.ai.feature.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.whisperflow.ai.core.ai.AiError
import com.whisperflow.ai.core.ai.AiRepository
import com.whisperflow.ai.core.ai.ChatMessage
import com.whisperflow.ai.core.ai.ChatRole
import com.whisperflow.ai.core.ai.ChatStreamEvent
import com.whisperflow.ai.core.auth.AuthRepository
import com.whisperflow.ai.core.text.AppTextInserter
import com.whisperflow.ai.core.text.InsertResult
import com.whisperflow.ai.core.voice.SpeechSpeaker
import com.whisperflow.ai.data.CloudSyncPort
import com.whisperflow.ai.data.SettingsSource
import com.whisperflow.ai.data.db.ChatDao
import com.whisperflow.ai.data.db.ChatMessageEntity
import com.whisperflow.ai.data.db.ConversationEntity
import com.whisperflow.ai.model.AppSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

data class ChatUiState(
    val conversations: List<ConversationEntity> = emptyList(),
    val activeConversationId: String? = null,
    val messages: List<ChatMessageEntity> = emptyList(),
    val streamingReply: String = "",
    val isStreaming: Boolean = false,
    val isSpeaking: Boolean = false,
    val isSignedIn: Boolean = false,
    val isBackendConfigured: Boolean = false,
    val localModelInfo: String = "",
    val errorMessage: String? = null,
    val requiresSignIn: Boolean = false,
    val statusBanner: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ChatViewModel @Inject constructor(
    private val chatDao: ChatDao,
    private val aiRepository: AiRepository,
    private val authRepository: AuthRepository,
    private val settingsSource: SettingsSource,
    private val cloudSync: CloudSyncPort,
    private val speaker: SpeechSpeaker,
    private val textInserter: AppTextInserter,
) : ViewModel() {

    private val activeConversationId = MutableStateFlow<String?>(null)
    private val streamingReply = MutableStateFlow("")
    private val isStreaming = MutableStateFlow(false)
    private val errorMessage = MutableStateFlow<String?>(null)
    private val requiresSignIn = MutableStateFlow(false)
    private val statusBanner = MutableStateFlow<String?>(null)
    private val latestSettings = MutableStateFlow(AppSettings())

    private var streamJob: Job? = null

    private val conversationsFlow = chatDao.observeConversations()
    private val activeMessagesFlow = activeConversationId.flatMapLatest { convId ->
        if (convId == null) flowOf(emptyList()) else chatDao.observeMessages(convId)
    }

    init {
        viewModelScope.launch {
            settingsSource.settings.collect { latestSettings.value = it }
        }
        viewModelScope.launch {
            conversationsFlow.collect { list ->
                if (activeConversationId.value == null && list.isNotEmpty()) {
                    activeConversationId.value = list.first().id
                } else if (activeConversationId.value != null && list.none { it.id == activeConversationId.value }) {
                    activeConversationId.value = list.firstOrNull()?.id
                }
            }
        }
    }

    val uiState: StateFlow<ChatUiState> = combine(
        combine(conversationsFlow, activeConversationId, activeMessagesFlow) { convs, activeId, msgs ->
            Triple(convs, activeId, msgs)
        },
        combine(streamingReply, isStreaming, speaker.isSpeaking) { reply, streaming, speaking ->
            Triple(reply, streaming, speaking)
        },
        combine(authRepository.session, errorMessage, requiresSignIn, statusBanner) { session, err, signIn, banner ->
            Quad(session != null, err, signIn, banner)
        },
    ) { (convs, activeId, msgs), (reply, streaming, speaking), (signedIn, err, signIn, banner) ->
        ChatUiState(
            conversations = convs,
            activeConversationId = activeId,
            messages = msgs,
            streamingReply = reply,
            isStreaming = streaming,
            isSpeaking = speaking,
            isSignedIn = aiRepository.isCloudReady(),
            isBackendConfigured = authRepository.isBackendConfigured,
            localModelInfo = aiRepository.localModel.modelName,
            errorMessage = err,
            requiresSignIn = signIn,
            statusBanner = banner,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ChatUiState(
            isSignedIn = aiRepository.isCloudReady(),
            isBackendConfigured = authRepository.isBackendConfigured,
            localModelInfo = aiRepository.localModel.modelName,
            requiresSignIn = false,
        ),
    )

    fun startNewConversation() {
        cancelStreaming()
        val now = System.currentTimeMillis()
        val conv = ConversationEntity(
            id = UUID.randomUUID().toString(),
            title = "New chat",
            createdAt = now,
            updatedAt = now,
        )
        viewModelScope.launch {
            chatDao.upsertConversation(conv)
            activeConversationId.value = conv.id
            errorMessage.value = null
            statusBanner.value = null
        }
    }

    fun selectConversation(conversationId: String) {
        if (activeConversationId.value == conversationId) return
        cancelStreaming()
        activeConversationId.value = conversationId
        errorMessage.value = null
    }

    fun deleteConversation(conversationId: String) {
        if (activeConversationId.value == conversationId) {
            cancelStreaming()
        }
        viewModelScope.launch {
            chatDao.deleteConversation(conversationId)
        }
    }

    fun sendMessage(rawPrompt: String) {
        val prompt = rawPrompt.trim()
        if (prompt.isEmpty() || isStreaming.value) return

        errorMessage.value = null
        statusBanner.value = null

        val unavailable = aiRepository.unavailableReason()
        if (unavailable != null) {
            errorMessage.value = unavailable
            requiresSignIn.value = false
            return
        }
        requiresSignIn.value = false

        streamJob?.cancel()
        streamJob = viewModelScope.launch {
            val now = System.currentTimeMillis()
            val convId = activeConversationId.value ?: UUID.randomUUID().toString().also { newId ->
                val title = prompt.replace('\n', ' ').take(42).ifBlank { "New chat" }
                chatDao.upsertConversation(
                    ConversationEntity(
                        id = newId,
                        title = title,
                        createdAt = now,
                        updatedAt = now,
                    )
                )
                activeConversationId.value = newId
            }

            val existing = chatDao.getConversation(convId)
            val existingMessages = chatDao.getMessagesOnce(convId)
            if (existing != null && existing.title == "New chat" && existingMessages.isEmpty()) {
                val title = prompt.replace('\n', ' ').take(42).ifBlank { "New chat" }
                chatDao.updateConversationMeta(convId, title, now)
            } else {
                chatDao.touchConversation(convId, now)
            }

            val userMsg = ChatMessageEntity(
                id = UUID.randomUUID().toString(),
                conversationId = convId,
                role = "user",
                content = prompt,
                createdAt = now,
            )
            chatDao.upsertMessage(userMsg)

            val historyForApi = (existingMessages + userMsg)
                .takeLast(MAX_CONTEXT_MESSAGES)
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

            isStreaming.value = true
            streamingReply.value = ""
            val replyBuilder = StringBuilder()

            aiRepository.streamChat(
                historyForApi,
                conversationId = convId,
                voiceMode = latestSettings.value.voiceRepliesEnabled,
            ).collect { event ->
                when (event) {
                    is ChatStreamEvent.Delta -> {
                        replyBuilder.append(event.text)
                        streamingReply.value = replyBuilder.toString()
                    }

                    is ChatStreamEvent.Done -> {
                        val finalReply = replyBuilder.toString().trim()
                        if (finalReply.isNotEmpty()) {
                            val replyAt = System.currentTimeMillis()
                            val assistantMsg = ChatMessageEntity(
                                id = UUID.randomUUID().toString(),
                                conversationId = convId,
                                role = "assistant",
                                content = finalReply,
                                createdAt = replyAt,
                            )
                            chatDao.upsertMessage(assistantMsg)
                            chatDao.touchConversation(convId, replyAt)

                            val settings = latestSettings.value
                            if (settings.voiceRepliesEnabled) {
                                speaker.speak(
                                    finalReply,
                                    localeTag = settings.ttsLanguageTag,
                                    speed = settings.ttsSpeed,
                                    voiceName = settings.ttsVoiceName,
                                )
                            }
                            if (settings.cloudSyncEnabled) {
                                chatDao.getConversation(convId)?.let { conv ->
                                    cloudSync.syncConversationAndMessages(conv, listOf(userMsg, assistantMsg))
                                }
                            }
                        }
                        streamingReply.value = ""
                        isStreaming.value = false
                    }

                    is ChatStreamEvent.Error -> {
                        val partial = replyBuilder.toString().trim()
                        if (partial.isNotEmpty()) {
                            chatDao.upsertMessage(
                                ChatMessageEntity(
                                    id = UUID.randomUUID().toString(),
                                    conversationId = convId,
                                    role = "assistant",
                                    content = partial,
                                    createdAt = System.currentTimeMillis(),
                                )
                            )
                        }
                        streamingReply.value = ""
                        isStreaming.value = false
                        errorMessage.value = event.error.userMessage
                        requiresSignIn.value = false
                    }
                }
            }
            isStreaming.value = false
        }
    }

    fun cancelStreaming() {
        streamJob?.cancel()
        streamJob = null
        isStreaming.value = false
        streamingReply.value = ""
    }

    fun speakText(text: String) {
        val settings = latestSettings.value
        speaker.speak(
            text,
            localeTag = settings.ttsLanguageTag,
            speed = settings.ttsSpeed,
            voiceName = settings.ttsVoiceName,
        )
    }

    fun clearAllHistory() {
        cancelStreaming()
        viewModelScope.launch {
            chatDao.clearAllConversations()
            activeConversationId.value = null
            statusBanner.value = "Local conversation history cleared."
        }
    }

    fun stopSpeaking() {
        speaker.stop()
    }

    fun insertIntoFocusedApp(text: String) {
        val settings = latestSettings.value
        val outcome = textInserter.insert(
            text = text,
            blockedPackages = settings.blockedPackages,
            blocklistEnabled = settings.blocklistEnabled,
        )
        statusBanner.value = when (outcome.result) {
            InsertResult.Inserted -> "Inserted into focused app"
            InsertResult.CopiedToClipboard -> "No external field focused — copied to clipboard"
            InsertResult.ServiceDisabled -> "Accessibility disabled — copied to clipboard"
            InsertResult.SensitiveField -> "Skipped: password field"
            InsertResult.BlockedApp -> "Skipped: blocked app"
            InsertResult.Error -> "Could not insert — copied to clipboard"
        }
    }

    fun clearMessages() {
        errorMessage.value = null
        statusBanner.value = null
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

    private companion object {
        const val MAX_CONTEXT_MESSAGES = 20
    }
}
