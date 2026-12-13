package com.whisperflow.ai.core.screen

import com.whisperflow.ai.core.text.Blocklist
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenRedactorTest {

    @Test
    fun blocksBlocklistedAppsBeforeReading() {
        val result = ScreenRedactor.redact(
            rawText = "Account balance 12345",
            packageName = "com.phonepe.app",
            blockedPackages = Blocklist.DEFAULT_PACKAGES,
            blocklistEnabled = true,
        )
        assertTrue(result.blocked)
        assertEquals("", result.text)
    }

    @Test
    fun redactsOtpsCardsPasswordsAndTokens() {
        val raw = """
            Your verification code is 482910
            Card: 4111 2222 3333 4444
            password=MySecretValue!
            key=sk-1234567890abcdef1234
            Meet at 5pm near the cafe
        """.trimIndent()

        val result = ScreenRedactor.redact(
            rawText = raw,
            packageName = "com.whatsapp",
            blockedPackages = Blocklist.DEFAULT_PACKAGES,
            blocklistEnabled = true,
        )
        assertFalse(result.blocked)
        assertTrue(result.redactedCount >= 4)
        assertFalse(result.text.contains("482910"))
        assertFalse(result.text.contains("4111"))
        assertFalse(result.text.contains("MySecretValue"))
        assertFalse(result.text.contains("sk-1234567890"))
        assertTrue(result.text.contains("Meet at 5pm near the cafe"))
        assertTrue(result.text.contains("[REDACTED]"))
    }
}
