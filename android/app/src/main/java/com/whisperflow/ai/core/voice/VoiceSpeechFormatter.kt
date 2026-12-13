package com.whisperflow.ai.core.voice

/**
 * Normalizes AI Markdown/chat replies into natural, clean text for Android [android.speech.tts.TextToSpeech]
 * so spoken voice replies never read out asterisks, backticks, or raw URLs.
 */
object VoiceSpeechFormatter {

    private val FENCED_CODE = Regex("```[\\s\\S]*?```")
    private val INLINE_CODE = Regex("`([^`]+)`")
    private val MARKDOWN_LINK = Regex("\\[([^\\]]+)]\\((https?://[^)]+)\\)")
    private val RAW_URL = Regex("https?://\\S+")
    private val HEADING_PREFIX = Regex("(?m)^\\s{0,3}#{1,6}\\s*")
    private val BULLET_PREFIX = Regex("(?m)^\\s*(?:[-*•]|\\d+\\.)\\s+")
    private val EMPHASIS_MARKERS = Regex("[*_~]{1,3}")
    private val EXTRA_SPACES = Regex("[ \\t]{2,}")
    private val MULTI_NEWLINES = Regex("\\n{2,}")

    fun toSpokenText(raw: String): String {
        var text = raw.trim()
        if (text.isEmpty()) return ""

        text = FENCED_CODE.replace(text, " See the screen for the code snippet. ")
        text = MARKDOWN_LINK.replace(text) { it.groupValues[1] }
        text = INLINE_CODE.replace(text) { it.groupValues[1] }
        text = RAW_URL.replace(text, "")
        text = HEADING_PREFIX.replace(text, "")
        text = BULLET_PREFIX.replace(text, ", ")
        text = EMPHASIS_MARKERS.replace(text, "")
        text = text.replace("|", ", ")
        text = MULTI_NEWLINES.replace(text, ". ")
        text = text.replace("\n", ", ")
        text = EXTRA_SPACES.replace(text, " ")
        text = text.replace(Regex(",\\s*,+"), ",")
        text = text.replace(Regex("\\.\\s*\\.+"), ".")
        text = text.removePrefix(",").trim()

        return text
    }
}
