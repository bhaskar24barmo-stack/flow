package com.whisperflow.ai.core.text

import org.junit.Assert.assertEquals
import org.junit.Test

class TextCleanerTest {

    @Test fun cleanCollapsesSpacesAndCapitalizesSentences() {
        val out = TextCleaner.clean("  hello   world .  how are   you ? ")
        assertEquals("Hello world. How are you?", out)
    }

    @Test fun cleanHandlesEmptyInput() {
        assertEquals("", TextCleaner.clean("   "))
    }

    @Test fun cleanCapitalizesAfterNewline() {
        assertEquals("First line.\nSecond line", TextCleaner.clean("first line.\n second line"))
    }
}
