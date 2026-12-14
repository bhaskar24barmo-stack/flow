package com.whisperflow.ai.feature.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.whisperflow.ai.BuildConfig
import com.whisperflow.ai.core.diagnostics.CrashReporter
import com.whisperflow.ai.core.voice.SpeechSpeaker
import com.whisperflow.ai.data.CloudSyncPort
import com.whisperflow.ai.data.DataExportHelper
import com.whisperflow.ai.data.SettingsRepository
import com.whisperflow.ai.data.db.ChatDao
import com.whisperflow.ai.model.AppSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val repo: SettingsRepository,
    private val cloudSync: CloudSyncPort,
    private val dataExportHelper: DataExportHelper,
    private val chatDao: ChatDao,
    private val speechSpeaker: SpeechSpeaker,
) : ViewModel() {

    val settings: StateFlow<AppSettings> = repo.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    val availableVoices: StateFlow<List<String>> = speechSpeaker.availableVoices
    val isSpeaking: StateFlow<Boolean> = speechSpeaker.isSpeaking
    val ttsError: StateFlow<String?> = speechSpeaker.ttsError

    init {
        speechSpeaker.warmUpVoices()
    }

    fun testVoicePreview() {
        val s = settings.value
        val sample = if (s.ttsLanguageTag.startsWith("hi", ignoreCase = true)) {
            "नमस्ते! मैं फ्लोबा एआई हूँ, अब आपकी आवाज़ साफ़ और स्पष्ट सुनाई देगी।"
        } else {
            "Hi! I'm Flowba AI. Tap me anytime for the circular tool wheel, or hold to speak cleanly."
        }
        speechSpeaker.speak(
            text = sample,
            localeTag = s.ttsLanguageTag,
            speed = s.ttsSpeed,
            voiceName = s.ttsVoiceName,
        )
    }

    fun stopVoicePreview() {
        speechSpeaker.stop()
    }

    private val _dataStatus = MutableStateFlow<String?>(null)
    val dataStatus: StateFlow<String?> = _dataStatus.asStateFlow()

    fun save(s: AppSettings) {
        val prevCloudSync = settings.value.cloudSyncEnabled
        if (s.crashReportingEnabled != settings.value.crashReportingEnabled) {
            CrashReporter.setEnabled(appContext, s.crashReportingEnabled)
        }
        viewModelScope.launch {
            repo.save(s)
            if (prevCloudSync != s.cloudSyncEnabled) {
                cloudSync.syncProfilePreference(s.cloudSyncEnabled)
            }
        }
    }

    fun exportAllData(onReady: (String) -> Unit) {
        viewModelScope.launch {
            _dataStatus.value = "Preparing JSON export..."
            runCatching {
                dataExportHelper.exportJson(BuildConfig.VERSION_NAME)
            }.onSuccess { json ->
                _dataStatus.value = "Data export ready (${json.length} chars)."
                onReady(json)
            }.onFailure { err ->
                _dataStatus.value = "Export failed: ${err.message}"
            }
        }
    }

    fun clearConversationHistory() {
        viewModelScope.launch {
            chatDao.clearAllConversations()
            _dataStatus.value = "Local conversation history cleared."
        }
    }

    fun wipeAllLocalData() {
        viewModelScope.launch {
            dataExportHelper.wipeAllLocalData()
            CrashReporter.clearReports(appContext)
            _dataStatus.value = "All local history, chats, operator logs, and crash logs deleted."
        }
    }
}
