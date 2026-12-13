package com.whisperflow.ai.service.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.whisperflow.ai.core.diagnostics.AppLogger
import com.whisperflow.ai.core.screen.ScreenExtractionResult
import com.whisperflow.ai.core.screen.ScreenRedactor
import com.whisperflow.ai.core.screen.ScreenSource
import com.whisperflow.ai.core.text.TextInserter
import dagger.hilt.android.AndroidEntryPoint

/**
 * Passive service. It never reacts to events on its own; it only exposes
 * [findFocusedEditable] so the overlay can insert text after an explicit user gesture.
 */
@AndroidEntryPoint
class WhisperAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        AppLogger.i(TAG, "Accessibility service connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() {
        AppLogger.w(TAG, "Accessibility service interrupted")
    }

    override fun onUnbind(intent: Intent?): Boolean {
        if (instance === this) instance = null
        AppLogger.i(TAG, "Accessibility service unbound")
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    fun activeWindowPackage(): String? = runCatching {
        rootInActiveWindow?.packageName?.toString()
    }.getOrNull()

    /**
     * Extracts visible non-password text from the active window only when explicitly requested
     * by opt-in Screen Intelligence, skipping blocklisted apps and password fields before reading.
     */
    fun extractVisibleScreenText(
        blockedPackages: Set<String>,
        blocklistEnabled: Boolean,
    ): ScreenExtractionResult {
        val root = rootInActiveWindow ?: return ScreenExtractionResult(
            text = "",
            redactedCount = 0,
            source = ScreenSource.ACCESSIBILITY,
            reason = "No active window available.",
        )
        val pkg = root.packageName?.toString()
        if (com.whisperflow.ai.core.text.Blocklist.isBlocked(pkg, blockedPackages, blocklistEnabled)) {
            return ScreenExtractionResult(
                text = "",
                redactedCount = 0,
                blocked = true,
                source = ScreenSource.ACCESSIBILITY,
                packageName = pkg,
                reason = "Blocked app ($pkg) is skipped before reading screen text.",
            )
        }
        val lines = mutableListOf<String>()
        val visited = intArrayOf(0)
        val skippedPasswords = intArrayOf(0)
        collectReadableText(root, depth = 0, visited = visited, skippedPasswords = skippedPasswords, out = lines)
        val redacted = ScreenRedactor.redact(
            rawText = lines.joinToString("\n"),
            packageName = pkg,
            blockedPackages = blockedPackages,
            blocklistEnabled = blocklistEnabled,
            source = ScreenSource.ACCESSIBILITY,
        )
        return redacted.copy(redactedCount = redacted.redactedCount + skippedPasswords[0])
    }

    private fun collectReadableText(
        node: AccessibilityNodeInfo,
        depth: Int,
        visited: IntArray,
        skippedPasswords: IntArray,
        out: MutableList<String>,
    ) {
        if (depth > MAX_DEPTH || visited[0] >= MAX_NODES) return
        visited[0]++
        if (node.isPassword || ScreenRedactor.isPasswordInputType(node.inputType)) {
            skippedPasswords[0]++
            return
        }
        if (!node.isShowingHintText) {
            node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(it) }
        }
        node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(it) }
        for (i in 0 until node.childCount) {
            if (visited[0] >= MAX_NODES) break
            val child = node.getChild(i) ?: continue
            collectReadableText(child, depth + 1, visited, skippedPasswords, out)
        }
    }

    fun findFocusedEditable(): AccessibilityNodeInfo? {
        val root = rootInActiveWindow ?: return null
        root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.let { if (it.isEditable) return it }
        return searchEditable(root, depth = 0, visited = intArrayOf(0))
    }

    fun isPasswordFieldFocused(): Boolean = runCatching {
        val focused = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        focused.isPassword || TextInserter.isPasswordInputType(focused.inputType)
    }.getOrDefault(false)

    fun isImeWindowVisible(): Boolean = runCatching {
        windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
    }.getOrDefault(false)

    private fun searchEditable(
        node: AccessibilityNodeInfo,
        depth: Int,
        visited: IntArray,
    ): AccessibilityNodeInfo? {
        if (depth > MAX_DEPTH || visited[0] >= MAX_NODES) return null
        visited[0]++
        if (node.isEditable && node.isFocused) return node
        for (i in 0 until node.childCount) {
            if (visited[0] >= MAX_NODES) break
            val child = node.getChild(i) ?: continue
            searchEditable(child, depth + 1, visited)?.let { return it }
        }
        return null
    }

    companion object {
        private const val TAG = "AccessibilityService"
        private const val MAX_DEPTH = 32
        private const val MAX_NODES = 300

        @Volatile
        var instance: WhisperAccessibilityService? = null
            private set
    }
}
