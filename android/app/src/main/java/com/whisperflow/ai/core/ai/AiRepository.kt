package com.whisperflow.ai.core.ai

import com.whisperflow.ai.core.auth.AppConfig
import com.whisperflow.ai.core.auth.AuthRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AiRepository @Inject constructor(
    private val cloudProvider: AiProvider,
    val localModel: LocalModel,
    private val authRepository: AuthRepository,
    private val config: AppConfig,
) {
    fun unavailableReason(): String? = when {
        !config.isBackendConfigured -> "Backend URL not configured in local.properties."
        authRepository.session.value == null -> "Sign in in Settings to use Cloud AI."
        else -> null
    }

    fun isCloudReady(): Boolean = unavailableReason() == null

    fun streamChat(
        messages: List<ChatMessage>,
        conversationId: String? = null,
        voiceMode: Boolean = false,
    ): Flow<ChatStreamEvent> = cloudProvider.streamChat(messages, conversationId, voiceMode)

    suspend fun rewrite(
        text: String,
        mode: RewriteMode,
        instruction: String? = null,
    ): Result<String> = cloudProvider.rewrite(text, mode, instruction)

    suspend fun summarize(text: String): Result<String> = cloudProvider.summarize(text)

    suspend fun translate(
        text: String,
        source: String?,
        target: String,
    ): Result<String> = cloudProvider.translate(text, source, target)
}
