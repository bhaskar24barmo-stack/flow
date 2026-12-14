package com.whisperflow.ai.model

import com.whisperflow.ai.core.text.Blocklist
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSettingsTest {

    @Test fun defaultsAreSafeAndConsistent() {
        val d = AppSettings()
        assertEquals("en-IN", d.speechLanguage)
        assertFalse(d.translateEnabled)
        assertEquals("en", d.targetLanguage)
        assertEquals(84, d.characterSizeDp)
        assertTrue(d.roamingEnabled)
        assertEquals("playful", d.roamStyle)
        assertEquals(1, d.skin)
        assertEquals(-1, d.posX)
        assertEquals(-1, d.posY)
        assertTrue(d.autoInsert)
        assertTrue(d.blocklistEnabled)
        assertEquals(Blocklist.DEFAULT_PACKAGES, d.blockedPackages)
        assertTrue(d.voiceRepliesEnabled)
        assertEquals("mochi_jelly", d.selectedCharacterId)
        assertFalse(d.cloudSyncEnabled)
        assertTrue(d.aiPolishEnabled)
        assertTrue(d.useGroqWhisper)
        assertEquals(0.95f, d.avatarOpacity, 0.01f)
        assertEquals(1.0f, d.ttsSpeed, 0.01f)
        assertEquals("en-IN", d.ttsLanguageTag)
        assertFalse(d.handsFreeTalkEnabled)
        assertFalse(d.overlayDesiredEnabled)
        assertFalse(d.overlayExpectedRunning)
    }

    @Test fun settingsCodecRoundTripPreservesAllFields() {
        val custom = AppSettings(
            speechLanguage = "te-IN",
            translateEnabled = true,
            targetLanguage = "hi",
            characterSizeDp = 140,
            roamingEnabled = false,
            roamStyle = "calm",
            skin = 2,
            posX = 320,
            posY = 640,
            autoInsert = false,
            blocklistEnabled = false,
            blockedPackages = setOf("com.custom.app"),
            voiceRepliesEnabled = true,
            cloudSyncEnabled = true,
            aiPolishEnabled = false,
            useGroqWhisper = false,
            avatarOpacity = 0.65f,
            ttsSpeed = 1.25f,
            ttsVoiceName = "en-in-voice",
            ttsLanguageTag = "hi-IN",
            handsFreeTalkEnabled = true,
            overlayDesiredEnabled = true,
            overlayExpectedRunning = true,
            overlayHeartbeatMs = 12345L,
            overlayPaused = true,
        )
        val map = SettingsCodec.toMap(custom)
        val restored = SettingsCodec.fromMap(map)
        assertEquals(custom, restored)
    }

    @Test fun settingsCodecPreservesExplicitEmptyBlocklistAndClampsBounds() {
        val restored = SettingsCodec.fromMap(
            mapOf(
                SettingsCodec.KEY_SIZE to 999,
                SettingsCodec.KEY_SKIN to -4,
                SettingsCodec.KEY_BLOCKED_PACKAGES to emptySet<String>(),
            )
        )
        assertEquals(180, restored.characterSizeDp)
        assertEquals(0, restored.skin)
        assertTrue(restored.blockedPackages.isEmpty())
    }

    @Test fun settingsCodecFallsBackToDefaultPackagesWhenUnset() {
        val restored = SettingsCodec.fromMap(emptyMap())
        assertEquals(Blocklist.DEFAULT_PACKAGES, restored.blockedPackages)
        assertTrue(restored.autoInsert)
    }

    @Test fun nextSpeechLanguageCyclesThroughList() {
        val first = Languages.speech.first().speechTag
        val second = Languages.nextSpeechLanguage(first)
        assertEquals(Languages.speech[1], second)

        val last = Languages.speech.last().speechTag
        assertEquals(Languages.speech.first(), Languages.nextSpeechLanguage(last))
    }
}
