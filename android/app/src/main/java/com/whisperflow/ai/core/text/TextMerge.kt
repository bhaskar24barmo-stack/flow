package com.whisperflow.ai.core.text

/** Pure string logic for inserting dictated text at the cursor. Unit-tested. */
object TextMerge {
    data class Result(val text: String, val cursor: Int)

    fun merge(existing: String, selStart: Int, selEnd: Int, insert: String): Result {
        var s = selStart
        var e = selEnd
        if (s < 0 || e < 0 || s > existing.length || e > existing.length) {
            s = existing.length
            e = existing.length
        }
        if (s > e) {
            val t = s; s = e; e = t
        }
        val prefix = if (s > 0 && !existing[s - 1].isWhitespace()) " " else ""
        val text = existing.substring(0, s) + prefix + insert + existing.substring(e)
        return Result(text, s + prefix.length + insert.length)
    }
}
