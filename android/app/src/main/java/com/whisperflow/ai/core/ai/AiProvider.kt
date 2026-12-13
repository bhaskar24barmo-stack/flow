package com.whisperflow.ai.core.ai

import kotlinx.coroutines.flow.Flow

interface AiProvider {
    fun streamChat(
        messages: List<ChatMessage>,
        conversationId: String? = null,
    ): Flow<ChatStreamEvent>

    fun streamChat(
        messages: List<ChatMessage>,
        conversationId: String? = null,
        voiceMode: Boolean = false,
    ): Flow<ChatStreamEvent> = streamChat(messages, conversationId)

    suspend fun rewrite(
        text: String,
        mode: RewriteMode,
        instruction: String? = null,
    ): Result<String>

    suspend fun summarize(text: String): Result<String>

    suspend fun translate(
        text: String,
        source: String?,
        target: String,
    ): Result<String>
}
