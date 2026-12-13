package com.whisperflow.ai.core.voice

import java.io.File

/**
 * Provider-agnostic speech-to-text contract so transcription backends
 * (Groq Whisper via backend proxy, OpenAI Whisper, or local whisper.cpp)
 * can be swapped cleanly without touching overlay or IME callers.
 */
interface SpeechToText {
    suspend fun transcribe(file: File, language: String?): Result<String>
}

sealed class SttError(val userMessage: String) : Exception(userMessage) {
    data object NoInternet : SttError("No internet connection. Switched or check network.")
    data object Unauthorized : SttError("Sign in (401) to use Groq STT, or switch to Device STT.")
    data object InvalidKey : SttError("Server Groq API key rejected (401/502).")
    data object RateLimited : SttError("Daily or per-minute limit reached (429). Try Device STT or retry later.")
    data object EmptyResult : SttError("Didn't catch any speech.")
    data object Timeout : SttError("Speech transcription timed out (30s).")
    data object ClipTooShort : SttError("Recording ignored (hold at least 0.5s).")
    data object NotConfigured : SttError("Backend URL not configured in local.properties.")
    data class ServerError(val detail: String? = null) :
        SttError(detail?.takeIf { it.isNotBlank() } ?: "Speech transcription failed.")
}
