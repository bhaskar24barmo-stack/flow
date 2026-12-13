package com.whisperflow.ai.core.text

enum class InsertResult {
    Inserted,
    CopiedToClipboard,
    ServiceDisabled,
    SensitiveField,
    BlockedApp,
    Error,
}

enum class InsertMethod {
    SetText,
    Paste,
    ClipboardOnly,
    Blocked,
    Ime,
    None,
}

data class InsertOutcome(
    val result: InsertResult,
    val method: InsertMethod,
    val packageName: String?,
    val timestampMs: Long = System.currentTimeMillis(),
    val detail: String? = null,
) {
    val wasInserted: Boolean
        get() = result == InsertResult.Inserted
}
