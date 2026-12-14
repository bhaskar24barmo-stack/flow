package com.whisperflow.ai.core.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.whisperflow.ai.core.diagnostics.AppLogger

/**
 * Hold-to-talk on top of [SpeechRecognizer]. The recognizer normally ends on silence, so while the
 * user is still holding we restart it and join the segments. Must be used from the main thread.
 *
 * Android 11+/14+ background microphone restriction notes:
 * - Starting a microphone capture or `foregroundServiceType="microphone"` service while the app is
 *   in the background can be rejected by the OS (`SecurityException`, `ERROR_AUDIO`, `ERROR_CLIENT`,
 *   or `ERROR_INSUFFICIENT_PERMISSIONS`), especially after process standby or on strict OEM ROMs.
 * - Compliant workaround: `OverlayService` declares `foregroundServiceType="microphone"` and is
 *   started while `MainActivity` is in the foreground. If the OS revokes mic access later in the
 *   background, we surface a recovery prompt so one tap brings `MainActivity` to the foreground and
 *   re-arms the microphone FGS cleanly without any private/reflection hacks.
 */
class AndroidSpeechEngine(private val context: Context) : SpeechEngine {

    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var listener: SpeechEngine.Listener? = null
    private var intent: Intent? = null

    private val transcript = StringBuilder()
    private var lastPartial = ""
    private var active = false
    private var stopRequested = false
    private var finished = true
    private var restarts = 0

    private val stopTimeout = Runnable {
        if (lastPartial.isNotBlank()) appendSegment(lastPartial)
        finish()
    }

    override fun start(languageTag: String, listener: SpeechEngine.Listener) {
        cancel()
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            AppLogger.recordSpeechError(
                SpeechError.NotAvailable,
                detail = "SpeechRecognizer.isRecognitionAvailable=false"
            )
            listener.onError(SpeechError.NotAvailable)
            return
        }
        this.listener = listener
        transcript.setLength(0)
        lastPartial = ""
        stopRequested = false
        finished = false
        restarts = 0
        intent = buildIntent(languageTag)
        recognizer = try {
            SpeechRecognizer.createSpeechRecognizer(context).also {
                it.setRecognitionListener(callback)
            }
        } catch (e: SecurityException) {
            AppLogger.recordSpeechError(
                SpeechError.NoPermission,
                detail = "SecurityException creating SpeechRecognizer: ${e.message}",
                needsForegroundRecovery = true,
            )
            fail(SpeechError.NoPermission)
            return
        } catch (e: Exception) {
            AppLogger.recordSpeechError(
                SpeechError.NotAvailable,
                detail = "Failed to create SpeechRecognizer: ${e.message}",
            )
            fail(SpeechError.NotAvailable)
            return
        }
        AppLogger.d(TAG, "Starting SpeechRecognizer lang=$languageTag")
        beginSegment()
    }

    override fun stopAndFinalize() {
        if (finished) return
        stopRequested = true
        if (active) {
            runCatching { recognizer?.stopListening() }
            main.postDelayed(stopTimeout, STOP_TIMEOUT_MS)
        } else {
            finish()
        }
    }

    override fun cancel() {
        main.removeCallbacks(stopTimeout)
        finished = true
        stopRequested = false
        restarts = 0
        lastPartial = ""
        transcript.setLength(0)
        teardown(immediate = true)
    }

    override fun release() = cancel()

    private fun buildIntent(languageTag: String) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        val resolvedTag = if (languageTag.isBlank() || languageTag.equals("auto", ignoreCase = true)) {
            java.util.Locale.getDefault().toLanguageTag()
        } else {
            languageTag
        }
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, resolvedTag)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 4500L)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 4000L)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 2500L)
        if (Build.VERSION.SDK_INT >= 33) {
            putExtra(
                RecognizerIntent.EXTRA_ENABLE_FORMATTING,
                RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY
            )
        }
    }

    private fun beginSegment() {
        active = true
        try {
            recognizer?.startListening(intent)
        } catch (e: SecurityException) {
            active = false
            AppLogger.recordSpeechError(
                SpeechError.NoPermission,
                detail = "SecurityException in startListening: ${e.message}",
                needsForegroundRecovery = true,
            )
            fail(SpeechError.NoPermission)
        } catch (e: Exception) {
            active = false
            AppLogger.recordSpeechError(
                SpeechError.ClientBlocked,
                detail = "${e.javaClass.simpleName} in startListening: ${e.message}",
                needsForegroundRecovery = true,
            )
            fail(SpeechError.ClientBlocked)
        }
    }

    private fun appendSegment(text: String) {
        if (text.isBlank()) return
        if (transcript.isNotEmpty()) transcript.append(' ')
        transcript.append(text.trim())
        lastPartial = ""
    }

    private fun continueOrFinish() {
        if (restarts >= MAX_RESTARTS) {
            finish()
            return
        }
        restarts++
        main.post {
            when {
                finished -> Unit
                stopRequested -> finish()
                else -> beginSegment()
            }
        }
    }

    private fun finish() {
        if (finished) return
        finished = true
        main.removeCallbacks(stopTimeout)
        if (stopRequested && lastPartial.isNotBlank()) appendSegment(lastPartial)
        val text = transcript.toString().trim()
        val l = listener
        teardown(immediate = false)
        if (text.isEmpty()) {
            AppLogger.w(TAG, "Speech finalized with empty transcript")
            l?.onError(SpeechError.NoMatch)
        } else {
            AppLogger.i(TAG, "Speech finalized", sensitiveUserText = text)
            l?.onFinal(text)
        }
    }

    private fun fail(error: SpeechError) {
        if (finished) return
        finished = true
        main.removeCallbacks(stopTimeout)
        val l = listener
        teardown(immediate = false)
        l?.onError(error)
    }

    private fun teardown(immediate: Boolean) {
        active = false
        listener = null
        val r = recognizer
        recognizer = null
        if (r != null) {
            runCatching { r.cancel() }
            if (immediate) {
                runCatching { r.destroy() }
            } else {
                main.post { runCatching { r.destroy() } }
            }
        }
    }

    private val callback = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            if (!finished) {
                AppLogger.clearSpeechError()
                listener?.onReady()
            }
        }

        override fun onBeginningOfSpeech() = Unit

        override fun onRmsChanged(rmsdB: Float) {
            if (!finished) listener?.onLevel(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() = Unit

        override fun onError(error: Int) {
            active = false
            if (finished) return
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                    if (stopRequested) finish() else continueOrFinish()

                SpeechRecognizer.ERROR_AUDIO -> {
                    if (transcript.isNotEmpty()) {
                        finish()
                    } else {
                        AppLogger.recordSpeechError(
                            SpeechError.Audio,
                            rawCode = error,
                            detail = "ERROR_AUDIO (Android 11+/14+ background mic restriction or mic in use)",
                            needsForegroundRecovery = true,
                        )
                        fail(SpeechError.Audio)
                    }
                }

                SpeechRecognizer.ERROR_CLIENT -> {
                    if (stopRequested) {
                        finish()
                    } else {
                        AppLogger.recordSpeechError(
                            SpeechError.ClientBlocked,
                            rawCode = error,
                            detail = "ERROR_CLIENT (recognizer refused background start)",
                            needsForegroundRecovery = true,
                        )
                        fail(SpeechError.ClientBlocked)
                    }
                }

                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    AppLogger.recordSpeechError(
                        SpeechError.NoPermission,
                        rawCode = error,
                        detail = "ERROR_INSUFFICIENT_PERMISSIONS",
                        needsForegroundRecovery = true,
                    )
                    fail(SpeechError.NoPermission)
                }

                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                    AppLogger.recordSpeechError(SpeechError.Busy, rawCode = error)
                    fail(SpeechError.Busy)
                }

                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                SpeechRecognizer.ERROR_SERVER -> {
                    if (transcript.isNotEmpty()) {
                        finish()
                    } else {
                        AppLogger.recordSpeechError(SpeechError.Network, rawCode = error)
                        fail(SpeechError.Network)
                    }
                }

                else -> {
                    if (transcript.isNotEmpty()) {
                        finish()
                    } else {
                        AppLogger.recordSpeechError(
                            SpeechError.Other,
                            rawCode = error,
                            detail = "Unhandled SpeechRecognizer code=$error",
                        )
                        fail(SpeechError.Other)
                    }
                }
            }
        }

        override fun onResults(results: Bundle?) {
            active = false
            if (finished) return
            val text = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                .orEmpty()
            appendSegment(text)
            if (stopRequested) finish() else continueOrFinish()
        }

        override fun onPartialResults(partialResults: Bundle?) {
            if (finished) return
            val p = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                .orEmpty()
            if (p.isBlank()) return
            lastPartial = p
            val joined = if (transcript.isEmpty()) p else "$transcript $p"
            listener?.onPartial(joined)
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private companion object {
        const val TAG = "AndroidSpeechEngine"
        const val STOP_TIMEOUT_MS = 3000L
        const val MAX_RESTARTS = 20
    }
}
