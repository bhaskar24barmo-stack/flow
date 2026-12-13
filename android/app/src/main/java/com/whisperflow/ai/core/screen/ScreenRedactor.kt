package com.whisperflow.ai.core.screen

import android.text.InputType
import com.whisperflow.ai.core.text.Blocklist

data class ScreenExtractionResult(
    val text: String,
    val redactedCount: Int,
    val blocked: Boolean = false,
    val source: ScreenSource = ScreenSource.ACCESSIBILITY,
    val packageName: String? = null,
    val reason: String? = null,
)

enum class ScreenSource(val label: String) {
    ACCESSIBILITY("Accessibility Text"),
    MEDIA_PROJECTION("Screenshot OCR"),
}

/**
 * Redacts sensitive information (passwords, OTPs, payment cards, CVV/PINs, API tokens)
 * and enforces per-app blocklists locally before any screen text leaves the device.
 */
object ScreenRedactor {
    private const val REDACTED = "[REDACTED]"
    private const val MAX_OUTPUT_CHARS = 8_000

    private val cardNumberRegex = Regex("""\b(?:\d[ -]*?){13,19}\b""")
    private val otpKeywordRegex = Regex(
        """(?i)\b(otp|one[- ]?time(?: password)?|verification code|auth(?:entication)? code|2fa|passcode|pin|cvv|cvc)\b([^\d\n]{0,20})(\d{3,8})\b"""
    )
    private val secretAssignRegex = Regex(
        """(?i)\b(password|passwd|pwd|secret|api[_-]?key|access[_-]?token|bearer)\b\s*[:=]\s*([^\s,;]+)"""
    )
    private val apiKeyPrefixRegex = Regex("""\b(sk-[A-Za-z0-9_-]{12,}|AIza[0-9A-Za-z_-]{20,}|ghp_[A-Za-z0-9]{20,})\b""")

    fun isPasswordInputType(inputType: Int): Boolean {
        val klass = inputType and InputType.TYPE_MASK_CLASS
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return when (klass) {
            InputType.TYPE_CLASS_TEXT -> variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
    }

    fun redact(
        rawText: String,
        packageName: String?,
        blockedPackages: Set<String>,
        blocklistEnabled: Boolean,
        source: ScreenSource = ScreenSource.ACCESSIBILITY,
    ): ScreenExtractionResult {
        if (Blocklist.isBlocked(packageName, blockedPackages, blocklistEnabled)) {
            return ScreenExtractionResult(
                text = "",
                redactedCount = 0,
                blocked = true,
                source = source,
                packageName = packageName,
                reason = "Blocked app (${packageName ?: "unknown"}) is skipped before reading screen context.",
            )
        }

        var count = 0
        var sanitized = rawText

        sanitized = secretAssignRegex.replace(sanitized) { m ->
            count++
            "${m.groupValues[1]}: $REDACTED"
        }
        sanitized = otpKeywordRegex.replace(sanitized) { m ->
            count++
            "${m.groupValues[1]}${m.groupValues[2]}$REDACTED"
        }
        sanitized = apiKeyPrefixRegex.replace(sanitized) {
            count++
            REDACTED
        }
        sanitized = cardNumberRegex.replace(sanitized) { m ->
            val digitsOnly = m.value.count { it.isDigit() }
            if (digitsOnly in 13..19) {
                count++
                REDACTED
            } else {
                m.value
            }
        }

        val trimmed = sanitized
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString("\n")
            .take(MAX_OUTPUT_CHARS)

        return ScreenExtractionResult(
            text = trimmed,
            redactedCount = count,
            blocked = false,
            source = source,
            packageName = packageName,
        )
    }
}
