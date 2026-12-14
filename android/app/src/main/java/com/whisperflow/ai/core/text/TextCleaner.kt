package com.whisperflow.ai.core.text

/**
 * Deterministic text cleanup + on-device WhisperFlow formatting (voice punctuation commands,
 * filler removal, self-correction cleanup, and spoken list -> bullet point conversion).
 */
object TextCleaner {

    private val MULTI_SPACE = Regex("[ \\t\\x0B\\f\\r]+")
    private val SPACE_BEFORE_PUNCT = Regex("\\s+([,.!?;:])")
    private val FILLER_TOKENS = Regex("(?i)\\b(?:um+|uh+|erm+|hmm+)\\b[,\\s]*")
    private val SELF_CORRECTION_CLAUSE = Regex("(?i)\\b([^.!?,\\n]{1,40})\\s+(?:wait no|no actually|sorry I mean)\\s+")

    fun clean(raw: String): String {
        val collapsed = raw
            .trim()
            .replace(MULTI_SPACE, " ")
            .replace(SPACE_BEFORE_PUNCT, "$1")
            .replace(Regex(" *\\n *"), "\n")
        if (collapsed.isEmpty()) return ""
        return sentenceCase(collapsed)
    }

    /**
     * Local WhisperFlow-style speech-to-text formatter for complete, crisp dictation output:
     * resolves voice formatting cues, removes hesitation fillers, and formats multi-point lists
     * into bullet points (`• ...`).
     */
    fun whisperFlowFormat(raw: String): String {
        var text = raw.trim()
        if (text.isEmpty()) return ""

        // 1. Voice formatting & punctuation keywords
        text = text
            .replace(Regex("(?i)\\s*\\bnew paragraph\\b[,\\s]*"), "\n\n")
            .replace(Regex("(?i)\\s*\\bnew line\\b[,\\s]*"), "\n")
            .replace(Regex("(?i)\\s*\\b(?:next bullet|bullet point|add bullet)\\b[:\\s]*"), "\n• ")
            .replace(Regex("(?i)\\s+question mark\\b"), "?")
            .replace(Regex("(?i)\\s+exclamation mark\\b"), "!")
            .replace(Regex("(?i)\\s+comma\\b"), ",")
            .replace(Regex("(?i)\\s+(?:period|full stop)\\b"), ".")

        // 2. Strip spoken hesitation noises & immediate self-correction false starts
        text = FILLER_TOKENS.replace(text, " ")
        text = SELF_CORRECTION_CLAUSE.replace(text, "")

        // 3. Auto-convert spoken enumerations ("first ... second ... third ..." or "point 1 ... point 2 ...")
        text = convertSpokenListToBullets(text)

        // 4. Normalize whitespace, newlines, and capitalize cleanly
        text = text
            .replace(MULTI_SPACE, " ")
            .replace(SPACE_BEFORE_PUNCT, "$1")
            .replace(Regex(" *\\n *"), "\n")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()

        if (text.isEmpty()) return ""
        return sentenceCase(text)
    }

    private fun convertSpokenListToBullets(input: String): String {
        val ordinalCue = Regex(
            "(?i)(?:^|[.,;\\s])((?:point|step|item|number)\\s+(?:one|two|three|four|five|\\d+)|(?:first|firstly|second|secondly|third|thirdly|fourth|fifth))[:,\\s]+",
        )
        val matches = ordinalCue.findAll(input).toList()
        if (matches.size < 2) return input

        val sb = StringBuilder()
        val prefix = input.substring(0, matches.first().range.first).trim().trimEnd(',', ';')
        if (prefix.isNotEmpty()) {
            sb.append(prefix)
            if (!prefix.endsWith(":") && !prefix.endsWith(".")) sb.append(":")
            sb.append('\n')
        }
        for (i in matches.indices) {
            val start = matches[i].range.last + 1
            val end = if (i + 1 < matches.size) matches[i + 1].range.first else input.length
            val item = input.substring(start, end).trim().trim(',', ';', '.')
            if (item.isNotEmpty()) {
                sb.append("• ").append(item)
                if (i + 1 < matches.size) sb.append('\n')
            }
        }
        return sb.toString()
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
                } else if (!ch.isWhitespace() && ch != '•') {
                    capitalizeNext = false
                }
            }
        }
        return sb.toString()
    }
}
