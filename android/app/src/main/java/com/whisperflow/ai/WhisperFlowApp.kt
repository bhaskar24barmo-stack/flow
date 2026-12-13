package com.whisperflow.ai

import android.app.Application
import com.whisperflow.ai.core.diagnostics.CrashReporter
import com.whisperflow.ai.data.SettingsRepository
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class WhisperFlowApp : Application() {

    @Inject lateinit var settingsRepository: SettingsRepository

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        appScope.launch {
            runCatching {
                val s = settingsRepository.settings.first()
                CrashReporter.setEnabled(applicationContext, s.crashReportingEnabled)
            }
        }
    }
}
