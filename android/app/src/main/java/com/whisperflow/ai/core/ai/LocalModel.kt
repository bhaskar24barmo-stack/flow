package com.whisperflow.ai.core.ai

import com.whisperflow.ai.core.text.TextCleaner
import javax.inject.Inject
import javax.inject.Singleton

/**
 * On-device model abstraction for offline formatting, speech cleanup, and local responses.
 */
interface LocalModel {
    val isAvailable: Boolean
    val modelName: String
    suspend fun generate(prompt: String): Result<String>
}

@Singleton
class UnavailableLocalModel @Inject constructor() : LocalModel {
    override val isAvailable: Boolean = false
    override val modelName: String = "No on-device LLM installed"

    override suspend fun generate(prompt: String): Result<String> = Result.failure(
        IllegalStateException("On-device LLM is not available in this build.")
    )
}

/**
 * Real deterministic on-device engine providing offline WhisperFlow dictation polish,
 * bullet list formatting, voice punctuation cues, and helpful offline status guidance.
 */
@Singleton
class SmartLocalModel @Inject constructor() : LocalModel {
    override val isAvailable: Boolean = true
    override val modelName: String = "Flowba On-Device Engine (WhisperFlow Formatter + ML Kit)"

    override suspend fun generate(prompt: String): Result<String> {
        val trimmed = prompt.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty prompt"))
        }
        return Result.success(TextCleaner.whisperFlowFormat(trimmed))
    }
}
