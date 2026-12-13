package com.whisperflow.ai.service.overlay

import com.whisperflow.ai.core.text.Blocklist
import kotlin.math.roundToInt

/**
 * Pure policy & geometry helpers for [OverlayService] so auto-hide and keyboard-nudge
 * behavior can be unit-tested on the JVM without Android framework classes.
 */
object OverlayPrivacyAndPlacement {

    fun shouldHideAvatar(
        isLockScreen: Boolean,
        activePackageName: String?,
        isPasswordFocused: Boolean,
        blockedPackages: Set<String>,
        blocklistEnabled: Boolean,
    ): Boolean {
        if (isLockScreen) return true
        if (isPasswordFocused) return true
        return Blocklist.isBlocked(activePackageName, blockedPackages, blocklistEnabled)
    }

    /**
     * Nudges the avatar upward above the soft keyboard band so it never covers
     * the keyboard's Send / Enter key when typing in messaging apps.
     */
    fun computeKeyboardSafeY(
        currentY: Int,
        avatarHeightPx: Int,
        screenHeightPx: Int,
        keyboardVisible: Boolean,
        imeBottomInsetPx: Int,
        marginPx: Int,
    ): Int {
        if (!keyboardVisible || screenHeightPx <= 0) return currentY
        val effectiveKeyboardPx = if (imeBottomInsetPx > 0) {
            imeBottomInsetPx
        } else {
            (screenHeightPx * 0.42f).roundToInt()
        }
        val maxSafeY = (screenHeightPx - effectiveKeyboardPx - avatarHeightPx - marginPx)
            .coerceAtLeast(marginPx)
        return currentY.coerceAtMost(maxSafeY)
    }
}
