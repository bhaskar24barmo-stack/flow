package com.whisperflow.ai.core.diagnostics

import android.os.Build
import android.util.Log
import com.whisperflow.ai.BuildConfig
import com.whisperflow.ai.core.text.InsertMethod
import com.whisperflow.ai.core.text.InsertOutcome
import com.whisperflow.ai.core.text.InsertResult
import com.whisperflow.ai.core.voice.SpeechError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class DiagnosticLevel { DEBUG, INFO, WARN, ERROR }

data class DiagnosticEvent(
    val timestampMs: Long,
    val level: DiagnosticLevel,
    val tag: String,
    val message: String,
)

/**
 * Pure JVM-testable ring buffer for diagnostic events.
 * Redacts personal dictated text when [isDebug] is false so release debug dumps never leak user speech.
 */
class DiagnosticLogBuffer(
    private val maxEntries: Int = 100,
    private val isDebug: Boolean = false,
) {
    private val lock = Any()
    private val entries = ArrayDeque<DiagnosticEvent>(maxEntries)
    private val _events = MutableStateFlow<List<DiagnosticEvent>>(emptyList())
    val events: StateFlow<List<DiagnosticEvent>> = _events

    fun record(
        level: DiagnosticLevel,
        tag: String,
        message: String,
        sensitiveUserText: String? = null,
        timestampMs: Long = System.currentTimeMillis(),
    ) {
        val finalMessage = if (sensitiveUserText != null) {
            "$message ${redactUserText(sensitiveUserText, isDebug)}"
        } else {
            message
        }
        val event = DiagnosticEvent(timestampMs, level, tag, finalMessage)
        synchronized(lock) {
            if (entries.size >= maxEntries) {
                entries.removeFirst()
            }
            entries.addLast(event)
            _events.value = entries.toList()
        }
    }

    fun clear() {
        synchronized(lock) {
            entries.clear()
            _events.value = emptyList()
        }
    }

    fun snapshot(): List<DiagnosticEvent> = synchronized(lock) { entries.toList() }

    companion object {
        fun redactUserText(text: String, isDebug: Boolean): String {
            return if (isDebug) {
                val preview = text.replace('\n', ' ').take(24)
                "[debug_preview=\"$preview\" len=${text.length}]"
            } else {
                "[REDACTED len=${text.length}]"
            }
        }
    }
}

/**
 * Structured logging + ring buffer + last-outcome state holder for WhisperFlow diagnostics.
 */
object AppLogger {
    private const val ROOT_TAG = "WhisperFlow"

    val buffer = DiagnosticLogBuffer(maxEntries = 120, isDebug = BuildConfig.DEBUG)

    private val _lastOutcome = MutableStateFlow<InsertOutcome?>(null)
    val lastOutcome: StateFlow<InsertOutcome?> = _lastOutcome

    private val _lastSpeechError = MutableStateFlow<SpeechErrorEvent?>(null)
    val lastSpeechError: StateFlow<SpeechErrorEvent?> = _lastSpeechError

    data class SpeechErrorEvent(
        val error: SpeechError,
        val rawCode: Int? = null,
        val detail: String? = null,
        val timestampMs: Long = System.currentTimeMillis(),
        val needsForegroundRecovery: Boolean = false,
    )

    fun d(tag: String, msg: String, sensitiveUserText: String? = null) =
        log(DiagnosticLevel.DEBUG, tag, msg, sensitiveUserText, null)

    fun i(tag: String, msg: String, sensitiveUserText: String? = null) =
        log(DiagnosticLevel.INFO, tag, msg, sensitiveUserText, null)

    fun w(tag: String, msg: String, throwable: Throwable? = null, sensitiveUserText: String? = null) =
        log(DiagnosticLevel.WARN, tag, msg, sensitiveUserText, throwable)

    fun e(tag: String, msg: String, throwable: Throwable? = null, sensitiveUserText: String? = null) =
        log(DiagnosticLevel.ERROR, tag, msg, sensitiveUserText, throwable)

    fun recordOutcome(outcome: InsertOutcome, source: String = "TextInserter") {
        _lastOutcome.value = outcome
        val level = when (outcome.result) {
            InsertResult.Inserted -> DiagnosticLevel.INFO
            InsertResult.CopiedToClipboard,
            InsertResult.ServiceDisabled,
            InsertResult.SensitiveField,
            InsertResult.BlockedApp -> DiagnosticLevel.WARN
            InsertResult.Error -> DiagnosticLevel.ERROR
        }
        val pkg = outcome.packageName ?: "unknown"
        val extra = outcome.detail?.let { " ($it)" }.orEmpty()
        log(level, source, "outcome=${outcome.result} method=${outcome.method} pkg=$pkg$extra", null, null)
    }

    fun recordSpeechError(
        error: SpeechError,
        rawCode: Int? = null,
        detail: String? = null,
        needsForegroundRecovery: Boolean = false,
    ) {
        _lastSpeechError.value = SpeechErrorEvent(
            error = error,
            rawCode = rawCode,
            detail = detail,
            needsForegroundRecovery = needsForegroundRecovery,
        )
        val extra = buildString {
            append("speechError=").append(error.name)
            if (rawCode != null) append(" code=").append(rawCode)
            if (needsForegroundRecovery) append(" foregroundRecovery=true")
            if (!detail.isNullOrBlank()) append(" (").append(detail).append(')')
        }
        log(DiagnosticLevel.ERROR, "SpeechEngine", extra, null, null)
    }

    fun clearSpeechError() {
        _lastSpeechError.value = null
    }

    fun redact(text: String): String = DiagnosticLogBuffer.redactUserText(text, BuildConfig.DEBUG)

    fun formatDebugReport(
        micGranted: Boolean,
        overlayGranted: Boolean,
        a11yEnabled: Boolean,
        a11yConnected: Boolean,
        notificationsGranted: Boolean,
        overlayRunning: Boolean,
        recognizerAvailable: Boolean,
        imeEnabled: Boolean,
        imeSelected: Boolean,
    ): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
        val outcome = _lastOutcome.value
        val speechErr = _lastSpeechError.value
        return buildString {
            appendLine("=== WhisperFlow AI Debug Info ===")
            appendLine("App: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) debug=${BuildConfig.DEBUG}")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("Permissions: mic=$micGranted overlay=$overlayGranted a11yEnabled=$a11yEnabled a11yConnected=$a11yConnected notif=$notificationsGranted")
            appendLine("Services: overlayRunning=$overlayRunning recognizerAvailable=$recognizerAvailable imeEnabled=$imeEnabled imeSelected=$imeSelected")
            if (outcome != null) {
                appendLine(
                    "LastOutcome: result=${outcome.result} method=${outcome.method} pkg=${outcome.packageName ?: "none"} " +
                        "at=${fmt.format(Date(outcome.timestampMs))} detail=${outcome.detail ?: "-"}"
                )
            } else {
                appendLine("LastOutcome: none")
            }
            if (speechErr != null) {
                appendLine(
                    "LastSpeechError: ${speechErr.error} code=${speechErr.rawCode ?: "-"} " +
                        "recovery=${speechErr.needsForegroundRecovery} at=${fmt.format(Date(speechErr.timestampMs))}"
                )
            }
            appendLine("--- Recent Events (${buffer.snapshot().size}) ---")
            buffer.snapshot().forEach { ev ->
                appendLine("${fmt.format(Date(ev.timestampMs))} [${ev.level.name}/${ev.tag}] ${ev.message}")
            }
        }
    }

    private fun log(
        level: DiagnosticLevel,
        tag: String,
        msg: String,
        sensitiveUserText: String?,
        throwable: Throwable?,
    ) {
        val fullMessage = buildString {
            append(msg)
            if (sensitiveUserText != null) {
                append(' ').append(DiagnosticLogBuffer.redactUserText(sensitiveUserText, BuildConfig.DEBUG))
            }
            if (throwable != null) {
                append(" | ").append(throwable.javaClass.simpleName).append(": ").append(throwable.message.orEmpty())
            }
        }
        buffer.record(level, tag, fullMessage)
        val androidTag = "$ROOT_TAG/$tag"
        runCatching {
            when (level) {
                DiagnosticLevel.DEBUG -> if (BuildConfig.DEBUG) Log.d(androidTag, fullMessage)
                DiagnosticLevel.INFO -> Log.i(androidTag, fullMessage)
                DiagnosticLevel.WARN -> Log.w(androidTag, fullMessage, throwable)
                DiagnosticLevel.ERROR -> Log.e(androidTag, fullMessage, throwable)
            }
        }
    }
}
