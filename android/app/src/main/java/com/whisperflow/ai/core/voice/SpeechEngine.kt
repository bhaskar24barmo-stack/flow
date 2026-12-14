package com.whisperflow.ai.core.voice

enum class SpeechError(
    val userMessage: String,
    val needsForegroundRecovery: Boolean = false,
) {
    NoPermission(
        "Microphone permission is required. Open WhisperFlow to grant it.",
        needsForegroundRecovery = true,
    ),
    NotAvailable("No speech recognition service found on this device"),
    Audio(
        "Mic blocked in background (Android 11+/14+ restriction). Tap to open WhisperFlow.",
        needsForegroundRecovery = true,
    ),
    ClientBlocked(
        "Speech service could not start from background. Tap to open WhisperFlow.",
        needsForegroundRecovery = true,
    ),
    NoMatch("Didn't catch that"),
    Network("No internet connection for cloud speech. Switched to offline or check network."),
    Busy("Speech recognizer or microphone is busy, try again"),
    Unauthorized("Speech server rejected request (401). Trying Device STT."),
    RateLimited("Daily or per-minute speech limit reached (429). Try Device STT."),
    ClipTooShort("Clip ignored — hold longer than 0.5 seconds."),
    Other("Cloud speech failed — switched to Device STT fallback"),
}

/** Abstraction so Android SpeechRecognizer can later be swapped for local Whisper or a cloud STT. */
interface SpeechEngine {
    interface Listener {
        fun onReady() {}
        fun onLevel(level: Float) {}
        fun onPartial(text: String) {}
        fun onFinal(text: String)
        fun onError(error: SpeechError)
    }

    fun start(languageTag: String, listener: Listener)

    /** The user released the button: finish and deliver the final text. */
    fun stopAndFinalize()

    fun cancel()

    fun release()
}
