package com.whisperflow.ai.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.whisperflow.ai.model.AppSettings
import com.whisperflow.ai.model.SettingsCodec
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore by preferencesDataStore(name = "whisperflow_settings")

interface SettingsSource {
    val settings: Flow<AppSettings>
}

@Singleton
class SettingsRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) : SettingsSource {

    private object K {
        val speech = stringPreferencesKey(SettingsCodec.KEY_SPEECH)
        val translate = booleanPreferencesKey(SettingsCodec.KEY_TRANSLATE)
        val target = stringPreferencesKey(SettingsCodec.KEY_TARGET)
        val size = intPreferencesKey(SettingsCodec.KEY_SIZE)
        val roaming = booleanPreferencesKey(SettingsCodec.KEY_ROAMING)
        val roamStyle = stringPreferencesKey(SettingsCodec.KEY_ROAM_STYLE)
        val skin = intPreferencesKey(SettingsCodec.KEY_SKIN)
        val posX = intPreferencesKey(SettingsCodec.KEY_POS_X)
        val posY = intPreferencesKey(SettingsCodec.KEY_POS_Y)
        val autoInsert = booleanPreferencesKey(SettingsCodec.KEY_AUTO_INSERT)
        val blocklistEnabled = booleanPreferencesKey(SettingsCodec.KEY_BLOCKLIST_ENABLED)
        val blockedPackages = stringSetPreferencesKey(SettingsCodec.KEY_BLOCKED_PACKAGES)
        val voiceReplies = booleanPreferencesKey(SettingsCodec.KEY_VOICE_REPLIES)
        val cloudSync = booleanPreferencesKey(SettingsCodec.KEY_CLOUD_SYNC)
        val renderer3d = booleanPreferencesKey(SettingsCodec.KEY_RENDERER_3D)
        val characterId = stringPreferencesKey(SettingsCodec.KEY_CHARACTER_ID)
        val screenConsented = booleanPreferencesKey(SettingsCodec.KEY_SCREEN_CONSENTED)
        val operatorA11yConsented = booleanPreferencesKey(SettingsCodec.KEY_OPERATOR_A11Y_CONSENTED)
        val crashReporting = booleanPreferencesKey(SettingsCodec.KEY_CRASH_REPORTING)
        val aiPolish = booleanPreferencesKey(SettingsCodec.KEY_AI_POLISH)
        val useGroqWhisper = booleanPreferencesKey(SettingsCodec.KEY_USE_GROQ_WHISPER)
        val avatarOpacity = floatPreferencesKey(SettingsCodec.KEY_AVATAR_OPACITY)
        val ttsSpeed = floatPreferencesKey(SettingsCodec.KEY_TTS_SPEED)
        val ttsVoiceName = stringPreferencesKey(SettingsCodec.KEY_TTS_VOICE_NAME)
        val ttsLanguage = stringPreferencesKey(SettingsCodec.KEY_TTS_LANGUAGE)
        val handsFreeTalk = booleanPreferencesKey(SettingsCodec.KEY_HANDS_FREE_TALK)
        val overlayDesired = booleanPreferencesKey(SettingsCodec.KEY_OVERLAY_DESIRED)
        val overlayExpected = booleanPreferencesKey(SettingsCodec.KEY_OVERLAY_EXPECTED)
        val overlayHeartbeat = longPreferencesKey(SettingsCodec.KEY_OVERLAY_HEARTBEAT)
        val overlayPaused = booleanPreferencesKey(SettingsCodec.KEY_OVERLAY_PAUSED)
    }

    override val settings: Flow<AppSettings> = context.dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { p ->
            SettingsCodec.fromMap(
                mapOf(
                    SettingsCodec.KEY_SPEECH to p[K.speech],
                    SettingsCodec.KEY_TRANSLATE to p[K.translate],
                    SettingsCodec.KEY_TARGET to p[K.target],
                    SettingsCodec.KEY_SIZE to p[K.size],
                    SettingsCodec.KEY_ROAMING to p[K.roaming],
                    SettingsCodec.KEY_ROAM_STYLE to p[K.roamStyle],
                    SettingsCodec.KEY_SKIN to p[K.skin],
                    SettingsCodec.KEY_POS_X to p[K.posX],
                    SettingsCodec.KEY_POS_Y to p[K.posY],
                    SettingsCodec.KEY_AUTO_INSERT to p[K.autoInsert],
                    SettingsCodec.KEY_BLOCKLIST_ENABLED to p[K.blocklistEnabled],
                    SettingsCodec.KEY_BLOCKED_PACKAGES to p[K.blockedPackages],
                    SettingsCodec.KEY_VOICE_REPLIES to p[K.voiceReplies],
                    SettingsCodec.KEY_CLOUD_SYNC to p[K.cloudSync],
                    SettingsCodec.KEY_RENDERER_3D to p[K.renderer3d],
                    SettingsCodec.KEY_CHARACTER_ID to p[K.characterId],
                    SettingsCodec.KEY_SCREEN_CONSENTED to p[K.screenConsented],
                    SettingsCodec.KEY_OPERATOR_A11Y_CONSENTED to p[K.operatorA11yConsented],
                    SettingsCodec.KEY_CRASH_REPORTING to p[K.crashReporting],
                    SettingsCodec.KEY_AI_POLISH to p[K.aiPolish],
                    SettingsCodec.KEY_USE_GROQ_WHISPER to p[K.useGroqWhisper],
                    SettingsCodec.KEY_AVATAR_OPACITY to p[K.avatarOpacity],
                    SettingsCodec.KEY_TTS_SPEED to p[K.ttsSpeed],
                    SettingsCodec.KEY_TTS_VOICE_NAME to p[K.ttsVoiceName],
                    SettingsCodec.KEY_TTS_LANGUAGE to p[K.ttsLanguage],
                    SettingsCodec.KEY_HANDS_FREE_TALK to p[K.handsFreeTalk],
                    SettingsCodec.KEY_OVERLAY_DESIRED to p[K.overlayDesired],
                    SettingsCodec.KEY_OVERLAY_EXPECTED to p[K.overlayExpected],
                    SettingsCodec.KEY_OVERLAY_HEARTBEAT to p[K.overlayHeartbeat],
                    SettingsCodec.KEY_OVERLAY_PAUSED to p[K.overlayPaused],
                )
            )
        }

    /** Saves user-facing settings. Does not touch the remembered overlay position. */
    suspend fun save(s: AppSettings) {
        context.dataStore.edit {
            it[K.speech] = s.speechLanguage
            it[K.translate] = s.translateEnabled
            it[K.target] = s.targetLanguage
            it[K.size] = s.characterSizeDp.coerceIn(70, 180)
            it[K.roaming] = s.roamingEnabled
            it[K.roamStyle] = s.roamStyle
            it[K.skin] = s.skin.coerceAtLeast(0)
            it[K.autoInsert] = s.autoInsert
            it[K.blocklistEnabled] = s.blocklistEnabled
            it[K.blockedPackages] = s.blockedPackages
            it[K.voiceReplies] = s.voiceRepliesEnabled
            it[K.cloudSync] = s.cloudSyncEnabled
            it[K.renderer3d] = s.renderer3dEnabled
            it[K.characterId] = s.selectedCharacterId
            it[K.screenConsented] = s.screenIntelligenceConsented
            it[K.operatorA11yConsented] = s.operatorA11yFallbackConsented
            it[K.crashReporting] = s.crashReportingEnabled
            it[K.aiPolish] = s.aiPolishEnabled
            it[K.useGroqWhisper] = s.useGroqWhisper
            it[K.avatarOpacity] = s.avatarOpacity.coerceIn(0.35f, 1.0f)
            it[K.ttsSpeed] = s.ttsSpeed.coerceIn(0.75f, 1.5f)
            it[K.ttsVoiceName] = s.ttsVoiceName
            it[K.ttsLanguage] = s.ttsLanguageTag
            it[K.handsFreeTalk] = s.handsFreeTalkEnabled
        }
    }

    suspend fun setOverlayLifecycleState(desired: Boolean, expectedRunning: Boolean, paused: Boolean = false) {
        context.dataStore.edit {
            it[K.overlayDesired] = desired
            it[K.overlayExpected] = expectedRunning
            it[K.overlayPaused] = paused
            if (expectedRunning) {
                it[K.overlayHeartbeat] = System.currentTimeMillis()
            }
        }
    }

    suspend fun updateOverlayHeartbeat(tsMs: Long) {
        context.dataStore.edit { it[K.overlayHeartbeat] = tsMs }
    }

    suspend fun setHandsFreeTalkEnabled(enabled: Boolean) {
        context.dataStore.edit { it[K.handsFreeTalk] = enabled }
    }

    suspend fun setAiPolishEnabled(enabled: Boolean) {
        context.dataStore.edit { it[K.aiPolish] = enabled }
    }

    suspend fun setScreenIntelligenceConsented(consented: Boolean) {
        context.dataStore.edit { it[K.screenConsented] = consented }
    }

    suspend fun setOperatorA11yFallbackConsented(consented: Boolean) {
        context.dataStore.edit { it[K.operatorA11yConsented] = consented }
    }

    suspend fun setSpeechLanguage(speechTag: String) {
        context.dataStore.edit {
            it[K.speech] = speechTag
        }
    }

    suspend fun setCloudSyncEnabled(enabled: Boolean) {
        context.dataStore.edit {
            it[K.cloudSync] = enabled
        }
    }

    suspend fun savePosition(x: Int, y: Int) {
        context.dataStore.edit {
            it[K.posX] = x
            it[K.posY] = y
        }
    }
}
