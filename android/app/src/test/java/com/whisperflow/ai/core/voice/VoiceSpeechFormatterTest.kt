package com.whisperflow.ai.core.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceSpeechFormatterTest {

    @Test
    fun stripsMarkdownLinksUrlsAndBulletsForClearTts() {
        val raw = """
            ### Quick Summary
            - **First**, open [Flowba Settings](https://whisperflow-ai.vercel.app/download).
            - Next run `adb devices` at https://example.com/docs
        """.trimIndent()

        val spoken = VoiceSpeechFormatter.toSpokenText(raw)
        assertFalse(spoken.contains("**"))
        assertFalse(spoken.contains("###"))
        assertFalse(spoken.contains("`"))
        assertFalse(spoken.contains("https://"))
        assertTrue(spoken.contains("First, open Flowba Settings."))
        assertTrue(spoken.contains("adb devices"))
    }

    @Test
    fun handlesEmptyAndFencedCodeCleanly() {
        assertEquals("", VoiceSpeechFormatter.toSpokenText("   "))
        val codeReply = "Here is an example:\n```kotlin\nprintln(1)\n```"
        val spoken = VoiceSpeechFormatter.toSpokenText(codeReply)
        assertTrue(spoken.contains("See the screen for the code snippet"))
        assertFalse(spoken.contains("```"))
    }
}
