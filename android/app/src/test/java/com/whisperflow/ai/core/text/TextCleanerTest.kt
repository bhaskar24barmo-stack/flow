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

    @Test fun whisperFlowFormatBuildsBulletPointsAndRemovesFillers() {
        val out = TextCleaner.whisperFlowFormat(
            "um first buy milk second call Sam third send the report"
        )
        assertEquals("• Buy milk\n• Call Sam\n• Send the report", out)
    }

    @Test fun whisperFlowFormatResolvesSelfCorrections() {
        val out = TextCleaner.whisperFlowFormat("start at 3 pm wait no let's meet at 4 pm tomorrow")
        assertEquals("Let's meet at 4 pm tomorrow", out)
    }
}
