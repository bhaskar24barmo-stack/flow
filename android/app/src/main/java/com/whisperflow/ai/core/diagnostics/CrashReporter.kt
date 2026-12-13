package com.whisperflow.ai.core.diagnostics

import android.content.Context
import android.os.Build
import java.io.File

/**
 * Opt-in local crash reporter (off by default).
 * Only writes sanitized stack traces when the user explicitly enables crash reporting in Settings;
 * never logs dictated text, prompts, or tokens.
 */
object CrashReporter {
    private const val FILE_NAME = "crash_reports.log"
    private const val MAX_BYTES = 64 * 1024L

    @Volatile
    private var enabled = false

    @Volatile
    private var installed = false

    @Volatile
    private var defaultHandler: Thread.UncaughtExceptionHandler? = null

    fun setEnabled(context: Context, optIn: Boolean) {
        enabled = optIn
        if (optIn && !installed) {
            install(context.applicationContext)
        }
    }

    private fun install(appContext: Context) {
        synchronized(this) {
            if (installed) return
            defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                if (enabled) {
                    runCatching { recordCrash(appContext, thread.name, throwable) }
                }
                defaultHandler?.uncaughtException(thread, throwable)
            }
            installed = true
        }
    }

    internal fun formatSanitizedReport(
        threadName: String,
        throwable: Throwable,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): String = buildString {
        appendLine("--- Crash Report ---")
        appendLine("timestamp=${System.currentTimeMillis()} sdk=$sdkInt thread=$threadName")
        appendLine("exception=${throwable::class.java.name}")
        throwable.stackTrace.take(15).forEach { frame ->
            appendLine("  at ${frame.className}.${frame.methodName}(${frame.fileName}:${frame.lineNumber})")
        }
    }

    private fun recordCrash(context: Context, threadName: String, throwable: Throwable) {
        val file = File(context.filesDir, FILE_NAME)
        if (file.exists() && file.length() > MAX_BYTES) {
            file.writeText("")
        }
        file.appendText(formatSanitizedReport(threadName, throwable))
    }

    fun readReports(context: Context): String {
        val file = File(context.filesDir, FILE_NAME)
        return if (file.exists()) file.readText() else ""
    }

    fun clearReports(context: Context) {
        val file = File(context.filesDir, FILE_NAME)
        if (file.exists()) file.delete()
    }
}
