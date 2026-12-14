package com.whisperflow.ai.core.voice

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.whisperflow.ai.core.diagnostics.AppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

interface AudioCapturePort {
    fun start(onLevel: (Float) -> Unit, onError: (String) -> Unit): Boolean
    fun stop(): RecordingResult
    fun cancel()
}

class WavAudioCaptureAdapter(context: Context) : AudioCapturePort {
    private val recorder = WavAudioRecorder(context)
    override fun start(onLevel: (Float) -> Unit, onError: (String) -> Unit): Boolean =
        recorder.start(onLevel, onError)

    override fun stop(): RecordingResult = recorder.stop()
    override fun cancel() = recorder.cancel()
}

/**
 * [SpeechEngine] implementation backed by Groq Whisper (`whisper-large-v3-turbo`) via our
 * `/api/v1/stt` backend proxy, with automatic fallback to [AndroidSpeechEngine] when offline,
 * signed out, or configured to Device mode.
 */
class GroqSpeechEngine(
    private val recorder: AudioCapturePort,
    private val speechToText: SpeechToText,
    private val fallbackEngine: SpeechEngine,
    private val scope: CoroutineScope,
    private val shouldUseCloud: () -> Boolean,
    private val isOnline: () -> Boolean,
    private val onTranscribingState: (Boolean) -> Unit = {},
) : SpeechEngine {

    private var listener: SpeechEngine.Listener? = null
    private var activeLanguageTag: String = "en-IN"
    private var usingFallback = false
    private var uploadJob: Job? = null
    @Volatile private var cloudCooldownUntilMs: Long = 0L

    override fun start(languageTag: String, listener: SpeechEngine.Listener) {
        cancel()
        this.listener = listener
        this.activeLanguageTag = languageTag

        val now = System.currentTimeMillis()
        val inCooldown = now < cloudCooldownUntilMs
        if (!shouldUseCloud() || !isOnline() || inCooldown) {
            usingFallback = true
            AppLogger.i(
                TAG,
                "GroqSpeechEngine falling back to AndroidSpeechEngine (cloud=${shouldUseCloud()}, online=${isOnline()}, cooldown=$inCooldown)"
            )
            fallbackEngine.start(languageTag, listener)
            return
        }

        var failedBeforeStart = false
        val started = recorder.start(
            onLevel = { lvl -> listener.onLevel(lvl) },
            onError = { err ->
                failedBeforeStart = true
                AppLogger.w(TAG, "WavAudioRecorder start failed: $err; using fallback engine")
            },
        )
        if (started && !failedBeforeStart) {
            usingFallback = false
            listener.onReady()
        } else {
            usingFallback = true
            fallbackEngine.start(languageTag, listener)
        }
    }

    override fun stopAndFinalize() {
        val cb = listener ?: return
        if (usingFallback) {
            fallbackEngine.stopAndFinalize()
            return
        }

        when (val rec = recorder.stop()) {
            is RecordingResult.TooShort -> {
                cb.onError(SpeechError.ClipTooShort)
            }
            is RecordingResult.Failed -> {
                cb.onError(SpeechError.Busy)
            }
            is RecordingResult.Recorded -> {
                onTranscribingState(true)
                uploadJob?.cancel()
                uploadJob = scope.launch {
                    try {
                        val result = speechToText.transcribe(rec.file, activeLanguageTag)
                        result
                            .onSuccess { text -> cb.onFinal(text) }
                            .onFailure { err -> cb.onError(mapSttError(err)) }
                    } finally {
                        onTranscribingState(false)
                    }
                }
            }
        }
    }

    override fun cancel() {
        uploadJob?.cancel()
        uploadJob = null
        onTranscribingState(false)
        if (usingFallback) {
            fallbackEngine.cancel()
        } else {
            recorder.cancel()
        }
        usingFallback = false
    }

    override fun release() {
        cancel()
        fallbackEngine.release()
    }

    private fun mapSttError(err: Throwable): SpeechError {
        if (err is SttError.InvalidKey || err is SttError.NotConfigured || err is SttError.ServerError) {
            cloudCooldownUntilMs = System.currentTimeMillis() + CLOUD_COOLDOWN_MS
        }
        return when (err) {
            is SttError.NoInternet -> SpeechError.Network
            is SttError.Unauthorized, is SttError.InvalidKey -> SpeechError.Unauthorized
            is SttError.RateLimited -> SpeechError.RateLimited
            is SttError.ClipTooShort -> SpeechError.ClipTooShort
            is SttError.EmptyResult -> SpeechError.NoMatch
            else -> SpeechError.Other
        }
    }

    companion object {
        private const val TAG = "GroqSpeechEngine"
        private const val CLOUD_COOLDOWN_MS = 60_000L

        fun isDeviceOnline(context: Context): Boolean = runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }.getOrDefault(true)
    }
}
