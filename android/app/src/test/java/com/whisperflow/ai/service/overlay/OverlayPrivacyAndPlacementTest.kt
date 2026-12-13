package com.whisperflow.ai.service.overlay

import com.whisperflow.ai.core.text.Blocklist
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayPrivacyAndPlacementTest {

    @Test
    fun hidesAvatarOnLockScreenPasswordFieldsAndBankingApps() {
        assertTrue(
            OverlayPrivacyAndPlacement.shouldHideAvatar(
                isLockScreen = true,
                activePackageName = "com.whatsapp",
                isPasswordFocused = false,
                blockedPackages = Blocklist.DEFAULT_PACKAGES,
                blocklistEnabled = true,
            )
        )
        assertTrue(
            OverlayPrivacyAndPlacement.shouldHideAvatar(
                isLockScreen = false,
                activePackageName = "com.whatsapp",
                isPasswordFocused = true,
                blockedPackages = Blocklist.DEFAULT_PACKAGES,
                blocklistEnabled = true,
            )
        )
        assertTrue(
            OverlayPrivacyAndPlacement.shouldHideAvatar(
                isLockScreen = false,
                activePackageName = "com.phonepe.app",
                isPasswordFocused = false,
                blockedPackages = Blocklist.DEFAULT_PACKAGES,
                blocklistEnabled = true,
            )
        )
        assertFalse(
            OverlayPrivacyAndPlacement.shouldHideAvatar(
                isLockScreen = false,
                activePackageName = "com.whatsapp",
                isPasswordFocused = false,
                blockedPackages = Blocklist.DEFAULT_PACKAGES,
                blocklistEnabled = true,
            )
        )
    }

    @Test
    fun nudgesAvatarAboveKeyboardBandAndLeavesTopPositionsUntouched() {
        val nudged = OverlayPrivacyAndPlacement.computeKeyboardSafeY(
            currentY = 1850,
            avatarHeightPx = 180,
            screenHeightPx = 2400,
            keyboardVisible = true,
            imeBottomInsetPx = 800,
            marginPx = 24,
        )
        assertEquals(1396, nudged)

        val untouched = OverlayPrivacyAndPlacement.computeKeyboardSafeY(
            currentY = 400,
            avatarHeightPx = 180,
            screenHeightPx = 2400,
            keyboardVisible = true,
            imeBottomInsetPx = 800,
            marginPx = 24,
        )
        assertEquals(400, untouched)
    }
}
