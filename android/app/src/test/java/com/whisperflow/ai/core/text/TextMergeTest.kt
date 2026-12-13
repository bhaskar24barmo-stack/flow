package com.whisperflow.ai.core.text

import org.junit.Assert.assertEquals
import org.junit.Test

class TextMergeTest {
    @Test fun emptyField() {
        val r = TextMerge.merge("", 0, 0, "hello")
        assertEquals("hello", r.text)
        assertEquals(5, r.cursor)
    }

    @Test fun appendsWithSpace() {
        val r = TextMerge.merge("Hi", 2, 2, "there")
        assertEquals("Hi there", r.text)
        assertEquals(8, r.cursor)
    }

    @Test fun noDoubleSpace() {
        val r = TextMerge.merge("Hi ", 3, 3, "there")
        assertEquals("Hi there", r.text)
        assertEquals(8, r.cursor)
    }

    @Test fun replacesSelection() {
        val r = TextMerge.merge("Hello world", 6, 11, "India")
        assertEquals("Hello India", r.text)
        assertEquals(11, r.cursor)
    }

    @Test fun invalidSelectionAppends() {
        val r = TextMerge.merge("abc", -1, -1, "x")
        assertEquals("abc x", r.text)
        assertEquals(5, r.cursor)
    }

    @Test fun insertsMidText() {
        val r = TextMerge.merge("ab", 1, 1, "X")
        assertEquals("a Xb", r.text)
        assertEquals(3, r.cursor)
    }

    @Test fun reversedSelectionIsNormalised() {
        val r = TextMerge.merge("Hello world", 11, 6, "India")
        assertEquals("Hello India", r.text)
    }

    @Test fun insertsAtStartWithoutLeadingSpace() {
        val r = TextMerge.merge("world", 0, 0, "Hello ")
        assertEquals("Hello world", r.text)
        assertEquals(6, r.cursor)
    }

    @Test fun preservesNewlineWithoutExtraSpace() {
        val r = TextMerge.merge("Line 1\n", 7, 7, "Line 2")
        assertEquals("Line 1\nLine 2", r.text)
        assertEquals(13, r.cursor)
    }

    @Test fun handlesUnicodeAndIndicScripts() {
        val r = TextMerge.merge("నమస్తే", 6, 6, "భారత్")
        assertEquals("నమస్తే భారత్", r.text)
        assertEquals(12, r.cursor)
    }

    @Test fun replacesEntireText() {
        val r = TextMerge.merge("old draft", 0, 9, "new draft")
        assertEquals("new draft", r.text)
        assertEquals(9, r.cursor)
    }

    @Test fun outOfBoundsEndSelectionAppendsToEnd() {
        val r = TextMerge.merge("Hello", 0, 99, "world")
        assertEquals("Hello world", r.text)
        assertEquals(11, r.cursor)
    }
}
