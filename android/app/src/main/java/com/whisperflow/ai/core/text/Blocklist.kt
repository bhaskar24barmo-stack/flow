package com.whisperflow.ai.core.text

/**
 * Per-app blocklist rules. Checked before reading any field metadata or typing into another app.
 * Pure Kotlin so it is fast and unit-testable on the JVM.
 */
object Blocklist {

    /** Common banking, UPI, and password-manager apps blocked by default for privacy. */
    val DEFAULT_PACKAGES: Set<String> = setOf(
        "com.google.android.apps.walletnfcrel",
        "com.x8bit.bitwarden",
        "com.onepassword.android",
        "com.agilebits.onepassword",
        "com.lastpass.lpandroid",
        "keepass2android.keepass2android",
        "com.dashlane",
        "com.phonepe.app",
        "com.google.android.apps.nbu.paisa.user",
        "net.one97.paytm",
        "com.sbi.lotusintouch",
        "com.icicibank.imobile",
        "com.csam.icici.bank.imobile",
        "com.snapwork.hdfc",
        "com.axis.mobile",
    )

    private val PACKAGE_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z0-9_]+)+$")

    fun isBlocked(
        packageName: String?,
        blockedPackages: Set<String>,
        enabled: Boolean = true,
    ): Boolean {
        if (!enabled) return false
        val pkg = packageName?.trim()?.lowercase().orEmpty()
        if (pkg.isEmpty()) return false
        return blockedPackages.any { it.trim().lowercase() == pkg }
    }

    /** Returns a normalized lowercase package ID if valid, or null if malformed. */
    fun normalizePackageName(raw: String): String? {
        val trimmed = raw.trim().lowercase()
        if (!PACKAGE_REGEX.matches(trimmed)) return null
        return trimmed
    }

    fun addPackage(current: Set<String>, rawPackage: String): Set<String>? {
        val normalized = normalizePackageName(rawPackage) ?: return null
        return current + normalized
    }

    fun removePackage(current: Set<String>, packageName: String): Set<String> {
        val target = packageName.trim().lowercase()
        return current.filterNot { it.trim().lowercase() == target }.toSet()
    }
}
