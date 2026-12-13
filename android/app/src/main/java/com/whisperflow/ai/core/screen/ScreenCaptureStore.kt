package com.whisperflow.ai.core.screen

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * In-memory transient holder for opt-in Screen Intelligence snapshots.
 * Never persisted to disk unless the user explicitly copies or inserts a reply.
 */
object ScreenCaptureStore {
    private val _isScreenShared = MutableStateFlow(false)
    val isScreenShared: StateFlow<Boolean> = _isScreenShared.asStateFlow()

    private val _snapshot = MutableStateFlow<ScreenExtractionResult?>(null)
    val snapshot: StateFlow<ScreenExtractionResult?> = _snapshot.asStateFlow()

    private val _captureError = MutableStateFlow<String?>(null)
    val captureError: StateFlow<String?> = _captureError.asStateFlow()

    fun setScreenShared(active: Boolean) {
        _isScreenShared.value = active
    }

    fun publishSnapshot(result: ScreenExtractionResult) {
        _captureError.value = null
        _snapshot.value = result
    }

    fun publishError(message: String) {
        _captureError.value = message
    }

    fun clear() {
        _snapshot.value = null
        _captureError.value = null
        _isScreenShared.value = false
    }
}
