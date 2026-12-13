package com.whisperflow.ai.core.text

/**
 * Local deterministic text cleanup for dictated drafts (collapses whitespace, normalizes spacing
 * around punctuation, and applies sentence-start capitalization).
 */
object TextCleaner {

    private val MULTI_SPACE = Regex("[ \\t\\x0B\\f\\r]+")
    private val SPACE_BEFORE_PUNCT = Regex("\\s+([,.!?;:])")

    fun clean(raw: String): String {
        val collapsed = raw
            .trim()
            .replace(MULTI_SPACE, " ")
            .replace(SPACE_BEFORE_PUNCT, "$1")
            .replace(Regex(" *\\n *"), "\n")
        if (collapsed.isEmpty()) return ""
        return sentenceCase(collapsed)
    }

    fun sentenceCase(input: String): String {
        val sb = StringBuilder(input.length)
        var capitalizeNext = true
        for (ch in input) {
            if (capitalizeNext && ch.isLetter()) {
                sb.append(ch.titlecaseChar())
                capitalizeNext = false
            } else {
                sb.append(ch)
                if (ch == '.' || ch == '!' || ch == '?' || ch == '\n') {
                    capitalizeNext = true
                } else if (!ch.isWhitespace()) {
                    capitalizeNext = false
                }
            }
        }
        return sb.toString()
    }
}
