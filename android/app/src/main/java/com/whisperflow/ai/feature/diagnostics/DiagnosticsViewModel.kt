package com.whisperflow.ai.feature.diagnostics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.whisperflow.ai.core.ai.AiRepository
import com.whisperflow.ai.core.auth.AuthRepository
import com.whisperflow.ai.core.text.AppTextInserter
import com.whisperflow.ai.core.text.InsertOutcome
import com.whisperflow.ai.data.SettingsSource
import com.whisperflow.ai.model.AppSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class DiagnosticsViewModel @Inject constructor(
    private val settingsSource: SettingsSource,
    private val textInserter: AppTextInserter,
    val authRepository: AuthRepository,
    val aiRepository: AiRepository,
) : ViewModel() {

    val settings: StateFlow<AppSettings> = settingsSource.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    private val _testOutcome = MutableStateFlow<InsertOutcome?>(null)
    val testOutcome: StateFlow<InsertOutcome?> = _testOutcome.asStateFlow()

    fun runInsertionTest(onDone: () -> Unit) {
        viewModelScope.launch {
            // Allow the Accessibility window focus node to settle after requesting focus.
            delay(140)
            val s = settings.value
            _testOutcome.value = textInserter.insert(
                text = "WhisperFlow test ✓",
                blockedPackages = s.blockedPackages,
                blocklistEnabled = s.blocklistEnabled,
            )
            onDone()
        }
    }

    fun clearTestOutcome() {
        _testOutcome.value = null
    }
}
