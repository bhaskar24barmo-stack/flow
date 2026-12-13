package com.whisperflow.ai.core.text

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.text.InputType
import android.view.accessibility.AccessibilityNodeInfo
import com.whisperflow.ai.core.diagnostics.AppLogger
import com.whisperflow.ai.service.accessibility.WhisperAccessibilityService
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

interface AppTextInserter {
    fun insert(
        text: String,
        blockedPackages: Set<String> = Blocklist.DEFAULT_PACKAGES,
        blocklistEnabled: Boolean = true,
    ): InsertOutcome
}

/**
 * Inserts text into whatever editable field currently has input focus in another app,
 * using the accessibility service.
 *
 * Enforces privacy guards (per-app blocklist, password-field skip) BEFORE reading or typing
 * into any node, then runs an explicit 3-step fallback chain:
 *   1) ACTION_SET_TEXT (+ ACTION_SET_SELECTION)
 *   2) Clipboard + ACTION_PASTE
 *   3) Clipboard-only fallback (CopiedToClipboard)
 */
@Singleton
class TextInserter @Inject constructor(
    @ApplicationContext private val context: Context,
) : AppTextInserter {

    override fun insert(
        text: String,
        blockedPackages: Set<String>,
        blocklistEnabled: Boolean,
    ): InsertOutcome {
        if (!com.whisperflow.ai.BuildConfig.HAS_ACCESSIBILITY_FEATURES) {
            val copied = copyToClipboard(text)
            val outcome = InsertOutcome(
                result = InsertResult.CopiedToClipboard,
                method = if (copied) InsertMethod.ClipboardOnly else InsertMethod.None,
                packageName = null,
                detail = "Copied to clipboard (use WhisperFlow Keyboard for direct typing)",
            )
            AppLogger.recordOutcome(outcome)
            return outcome
        }

        val service = WhisperAccessibilityService.instance
        if (service == null) {
            val copied = copyToClipboard(text)
            val outcome = InsertOutcome(
                result = InsertResult.ServiceDisabled,
                method = if (copied) InsertMethod.ClipboardOnly else InsertMethod.None,
                packageName = null,
                detail = "Accessibility service not connected",
            )
            AppLogger.recordOutcome(outcome)
            return outcome
        }

        // Check active window package against blocklist before touching any node or clipboard.
        val activePkg = service.activeWindowPackage()
        if (Blocklist.isBlocked(activePkg, blockedPackages, blocklistEnabled)) {
            val outcome = InsertOutcome(
                result = InsertResult.BlockedApp,
                method = InsertMethod.Blocked,
                packageName = activePkg,
                detail = "Blocked by per-app blocklist",
            )
            AppLogger.recordOutcome(outcome)
            return outcome
        }

        val node = try {
            service.findFocusedEditable()
        } catch (e: Exception) {
            AppLogger.e(TAG, "Failed to inspect focused node", e)
            val copied = copyToClipboard(text)
            val outcome = InsertOutcome(
                result = InsertResult.Error,
                method = if (copied) InsertMethod.ClipboardOnly else InsertMethod.None,
                packageName = activePkg,
                detail = e.message ?: "Node inspection error",
            )
            AppLogger.recordOutcome(outcome)
            return outcome
        }

        if (node == null) {
            val copied = copyToClipboard(text)
            val outcome = InsertOutcome(
                result = InsertResult.CopiedToClipboard,
                method = if (copied) InsertMethod.ClipboardOnly else InsertMethod.None,
                packageName = activePkg,
                detail = "No focused editable field",
            )
            AppLogger.recordOutcome(outcome)
            return outcome
        }

        val pkg = node.packageName?.toString() ?: activePkg
        // Re-check node's package against blocklist BEFORE reading node.text or typing.
        if (Blocklist.isBlocked(pkg, blockedPackages, blocklistEnabled)) {
            val outcome = InsertOutcome(
                result = InsertResult.BlockedApp,
                method = InsertMethod.Blocked,
                packageName = pkg,
                detail = "Blocked by per-app blocklist",
            )
            AppLogger.recordOutcome(outcome)
            return outcome
        }

        if (node.isPassword || isPasswordInputType(node.inputType)) {
            val outcome = InsertOutcome(
                result = InsertResult.SensitiveField,
                method = InsertMethod.Blocked,
                packageName = pkg,
                detail = "Password field skipped",
            )
            AppLogger.recordOutcome(outcome)
            return outcome
        }

        return try {
            // Step 1: ACTION_SET_TEXT + ACTION_SET_SELECTION
            val existing = if (node.isShowingHintText) "" else node.text?.toString().orEmpty()
            val merged = TextMerge.merge(existing, node.textSelectionStart, node.textSelectionEnd, text)

            val setArgs = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, merged.text)
            }
            if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, setArgs)) {
                val selArgs = Bundle().apply {
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, merged.cursor)
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, merged.cursor)
                }
                node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selArgs)
                val outcome = InsertOutcome(
                    result = InsertResult.Inserted,
                    method = InsertMethod.SetText,
                    packageName = pkg,
                )
                AppLogger.recordOutcome(outcome)
                return outcome
            }

            // Step 2: Clipboard + ACTION_PASTE
            val copied = copyToClipboard(text)
            val pasted = copied && node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
            if (pasted) {
                val outcome = InsertOutcome(
                    result = InsertResult.Inserted,
                    method = InsertMethod.Paste,
                    packageName = pkg,
                )
                AppLogger.recordOutcome(outcome)
                return outcome
            }

            // Step 3: Clipboard-only fallback
            val outcome = InsertOutcome(
                result = if (copied) InsertResult.CopiedToClipboard else InsertResult.Error,
                method = if (copied) InsertMethod.ClipboardOnly else InsertMethod.None,
                packageName = pkg,
                detail = if (copied) "SetText and Paste rejected by field" else "Clipboard write failed",
            )
            AppLogger.recordOutcome(outcome)
            outcome
        } catch (e: Exception) {
            AppLogger.e(TAG, "Unexpected text insertion failure", e)
            val copied = copyToClipboard(text)
            val outcome = InsertOutcome(
                result = InsertResult.Error,
                method = if (copied) InsertMethod.ClipboardOnly else InsertMethod.None,
                packageName = pkg,
                detail = e.message ?: "Unexpected insertion error",
            )
            AppLogger.recordOutcome(outcome)
            outcome
        }
    }

    private fun copyToClipboard(text: String): Boolean = runCatching {
        val cm = context.getSystemService(ClipboardManager::class.java) ?: return@runCatching false
        cm.setPrimaryClip(ClipData.newPlainText("WhisperFlow", text))
        true
    }.getOrDefault(false)

    companion object {
        private const val TAG = "TextInserter"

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
    }
}
