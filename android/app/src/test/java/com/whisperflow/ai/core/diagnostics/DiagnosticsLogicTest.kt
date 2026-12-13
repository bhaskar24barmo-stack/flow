package com.whisperflow.ai.core.diagnostics

import com.whisperflow.ai.core.text.InsertMethod
import com.whisperflow.ai.core.text.InsertOutcome
import com.whisperflow.ai.core.text.InsertResult
import com.whisperflow.ai.data.db.DictationEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticsLogicTest {

    @Test fun releaseRingBufferRedactsUserSpeechText() {
        val buffer = DiagnosticLogBuffer(maxEntries = 10, isDebug = false)
        val rawSpeech = "my secret bank otp is 1234"
        buffer.record(
            level = DiagnosticLevel.INFO,
            tag = "SpeechEngine",
            message = "Finalized",
            sensitiveUserText = rawSpeech,
            timestampMs = 1000L,
        )
        val events = buffer.snapshot()
        assertEquals(1, events.size)
        val msg = events.first().message
        assertFalse(msg.contains("secret"))
        assertFalse(msg.contains("1234"))
        assertTrue(msg.contains("[REDACTED len=${rawSpeech.length}]"))
    }

    @Test fun ringBufferEvictsOldestBeyondCapacity() {
        val buffer = DiagnosticLogBuffer(maxEntries = 3, isDebug = false)
        for (i in 1..5) {
            buffer.record(DiagnosticLevel.INFO, "Test", "event-$i", timestampMs = i.toLong())
        }
        val messages = buffer.snapshot().map { it.message }
        assertEquals(listOf("event-3", "event-4", "event-5"), messages)
    }

    @Test fun insertOutcomeReportsInsertedOnlyForInsertedResult() {
        val ok = InsertOutcome(InsertResult.Inserted, InsertMethod.SetText, "com.whatsapp")
        val pasted = InsertOutcome(InsertResult.Inserted, InsertMethod.Paste, "com.whatsapp")
        val clip = InsertOutcome(InsertResult.CopiedToClipboard, InsertMethod.ClipboardOnly, "com.whatsapp")
        val blocked = InsertOutcome(InsertResult.BlockedApp, InsertMethod.Blocked, "com.phonepe.app")
        val sensitive = InsertOutcome(InsertResult.SensitiveField, InsertMethod.Blocked, "com.app")

        assertTrue(ok.wasInserted)
        assertTrue(pasted.wasInserted)
        assertFalse(clip.wasInserted)
        assertFalse(blocked.wasInserted)
        assertFalse(sensitive.wasInserted)
    }

    @Test fun dictationEntityMatchesOutcomeInsertionFlag() {
        val outcome = InsertOutcome(InsertResult.BlockedApp, InsertMethod.Blocked, "com.phonepe.app")
        val entity = DictationEntity(
            createdAt = 123456L,
            originalText = "hello",
            finalText = "Hello",
            speechLanguage = "en-IN",
            translatedTo = null,
            targetPackage = outcome.packageName,
            inserted = outcome.wasInserted,
        )
        assertFalse(entity.inserted)
        assertEquals("com.phonepe.app", entity.targetPackage)
    }
}
