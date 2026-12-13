package com.whisperflow.ai.core.ai

import okio.BufferedSource

data class SseFrame(
    val event: String?,
    val data: String,
)

/**
 * Streaming SSE parser over an OkHttp [BufferedSource].
 * Emits each frame as soon as the blank delimiter line arrives.
 */
object SseParser {
    fun parse(source: BufferedSource, onFrame: (SseFrame) -> Unit) {
        var currentEvent: String? = null
        val dataLines = mutableListOf<String>()

        fun flush() {
            if (dataLines.isNotEmpty()) {
                onFrame(SseFrame(event = currentEvent, data = dataLines.joinToString("\n")))
                dataLines.clear()
            }
            currentEvent = null
        }

        while (!source.exhausted()) {
            val rawLine = source.readUtf8Line() ?: break
            val line = rawLine.trimEnd('\r')
            when {
                line.isEmpty() -> flush()
                line.startsWith(":") -> Unit // SSE heartbeat/comment
                line.startsWith("event:") -> currentEvent = line.substring(6).trim()
                line.startsWith("data:") -> {
                    val payload = line.substring(5).let { if (it.startsWith(" ")) it.substring(1) else it }
                    dataLines.add(payload)
                }
            }
        }
        flush()
    }
}
