package com.whisperflow.ai.core.ai

import javax.inject.Inject
import javax.inject.Singleton

/**
 * Abstraction for future on-device LLMs (e.g., MediaPipe LLM / llama.cpp / Gemini Nano).
 * Never emits placeholder/fake AI output when unavailable.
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
        IllegalStateException("On-device LLM is not available in this build. Sign in & connect to use Cloud AI.")
    )
}
