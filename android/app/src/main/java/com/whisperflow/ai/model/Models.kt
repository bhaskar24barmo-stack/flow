package com.whisperflow.ai.model

import com.whisperflow.ai.core.text.Blocklist

/** Visual/behavioural state of the floating character. */
enum class CharacterState { Idle, Listening, Thinking, Speaking, Sleeping }

/**
 * A language the user can speak in or translate into.
 * [speechTag] is the BCP-47 tag handed to Android SpeechRecognizer,
 * [mlKitCode] is the ML Kit language code used by translation / language-id.
 */
data class LanguageOption(val label: String, val speechTag: String, val mlKitCode: String)

object Languages {
    /** Spoken-language choices. Add a row here to extend language support. */
    val speech = listOf(
        LanguageOption("English (India)", "en-IN", "en"),
        LanguageOption("English (US)", "en-US", "en"),
        LanguageOption("Hindi", "hi-IN", "hi"),
        LanguageOption("Bengali", "bn-IN", "bn"),
        LanguageOption("Telugu", "te-IN", "te"),
        LanguageOption("Tamil", "ta-IN", "ta"),
        LanguageOption("Kannada", "kn-IN", "kn"),
        LanguageOption("Auto-detect", "auto", "en"),
    )

    /** Translation target choices. */
    val targets = listOf(
        LanguageOption("English", "en-US", "en"),
        LanguageOption("Hindi", "hi-IN", "hi"),
        LanguageOption("Telugu", "te-IN", "te"),
        LanguageOption("Tamil", "ta-IN", "ta"),
        LanguageOption("Kannada", "kn-IN", "kn"),
    )

    fun bySpeechTag(tag: String): LanguageOption =
        speech.firstOrNull { it.speechTag == tag } ?: speech.first()

    fun nextSpeechLanguage(currentTag: String): LanguageOption {
        val idx = speech.indexOfFirst { it.speechTag == currentTag }
        val nextIdx = if (idx < 0) 0 else (idx + 1) % speech.size
        return speech[nextIdx]
    }
}

data class AppSettings(
    val speechLanguage: String = "en-IN",
    val translateEnabled: Boolean = false,
    val targetLanguage: String = "en",
    val characterSizeDp: Int = 84,
    val roamingEnabled: Boolean = true,
    val roamStyle: String = "playful",
    val skin: Int = 1,
    val posX: Int = -1,
    val posY: Int = -1,
    val autoInsert: Boolean = false,
    val blocklistEnabled: Boolean = true,
    val blockedPackages: Set<String> = Blocklist.DEFAULT_PACKAGES,
    val voiceRepliesEnabled: Boolean = true,
    val cloudSyncEnabled: Boolean = false,
    val renderer3dEnabled: Boolean = false,
    val selectedCharacterId: String = "mochi_jelly",
    val screenIntelligenceConsented: Boolean = false,
    val operatorA11yFallbackConsented: Boolean = false,
    val crashReportingEnabled: Boolean = false,
    val aiPolishEnabled: Boolean = true,
    val useGroqWhisper: Boolean = true,
    val avatarOpacity: Float = 0.95f,
    val ttsSpeed: Float = 1.0f,
    val ttsVoiceName: String = "",
    val ttsLanguageTag: String = "en-IN",
    val handsFreeTalkEnabled: Boolean = false,
    val overlayDesiredEnabled: Boolean = false,
    val overlayExpectedRunning: Boolean = false,
    val overlayHeartbeatMs: Long = 0L,
    val overlayPaused: Boolean = false,
)

/**
 * Pure key-value serialization helper for [AppSettings] so defaults and preference mapping
 * can be unit-tested on the JVM without Android DataStore.
 */
object SettingsCodec {
    const val KEY_SPEECH = "speech_language"
    const val KEY_TRANSLATE = "translate_enabled"
    const val KEY_TARGET = "target_language"
    const val KEY_SIZE = "character_size_dp"
    const val KEY_ROAMING = "roaming_enabled"
    const val KEY_ROAM_STYLE = "roam_style"
    const val KEY_SKIN = "skin"
    const val KEY_POS_X = "pos_x"
    const val KEY_POS_Y = "pos_y"
    const val KEY_AUTO_INSERT = "auto_insert"
    const val KEY_BLOCKLIST_ENABLED = "blocklist_enabled"
    const val KEY_BLOCKED_PACKAGES = "blocked_packages"
    const val KEY_VOICE_REPLIES = "voice_replies_enabled"
    const val KEY_CLOUD_SYNC = "cloud_sync_enabled"
    const val KEY_RENDERER_3D = "renderer_3d_enabled"
    const val KEY_CHARACTER_ID = "selected_character_id"
    const val KEY_SCREEN_CONSENTED = "screen_intelligence_consented"
    const val KEY_OPERATOR_A11Y_CONSENTED = "operator_a11y_consented"
    const val KEY_CRASH_REPORTING = "crash_reporting_enabled"
    const val KEY_AI_POLISH = "ai_polish_enabled"
    const val KEY_USE_GROQ_WHISPER = "use_groq_whisper"
    const val KEY_AVATAR_OPACITY = "avatar_opacity"
    const val KEY_TTS_SPEED = "tts_speed"
    const val KEY_TTS_VOICE_NAME = "tts_voice_name"
    const val KEY_TTS_LANGUAGE = "tts_language_tag"
    const val KEY_HANDS_FREE_TALK = "hands_free_talk_enabled"
    const val KEY_OVERLAY_DESIRED = "overlay_desired_enabled"
    const val KEY_OVERLAY_EXPECTED = "overlay_expected_running"
    const val KEY_OVERLAY_HEARTBEAT = "overlay_heartbeat_ms"
    const val KEY_OVERLAY_PAUSED = "overlay_paused"

    fun toMap(s: AppSettings): Map<String, Any> = mapOf(
        KEY_SPEECH to s.speechLanguage,
        KEY_TRANSLATE to s.translateEnabled,
        KEY_TARGET to s.targetLanguage,
        KEY_SIZE to s.characterSizeDp.coerceIn(70, 180),
        KEY_ROAMING to s.roamingEnabled,
        KEY_ROAM_STYLE to s.roamStyle,
        KEY_SKIN to s.skin.coerceAtLeast(0),
        KEY_POS_X to s.posX,
        KEY_POS_Y to s.posY,
        KEY_AUTO_INSERT to s.autoInsert,
        KEY_BLOCKLIST_ENABLED to s.blocklistEnabled,
        KEY_BLOCKED_PACKAGES to s.blockedPackages,
        KEY_VOICE_REPLIES to s.voiceRepliesEnabled,
        KEY_CLOUD_SYNC to s.cloudSyncEnabled,
        KEY_RENDERER_3D to s.renderer3dEnabled,
        KEY_CHARACTER_ID to s.selectedCharacterId,
        KEY_SCREEN_CONSENTED to s.screenIntelligenceConsented,
        KEY_OPERATOR_A11Y_CONSENTED to s.operatorA11yFallbackConsented,
        KEY_CRASH_REPORTING to s.crashReportingEnabled,
        KEY_AI_POLISH to s.aiPolishEnabled,
        KEY_USE_GROQ_WHISPER to s.useGroqWhisper,
        KEY_AVATAR_OPACITY to s.avatarOpacity.coerceIn(0.35f, 1.0f),
        KEY_TTS_SPEED to s.ttsSpeed.coerceIn(0.75f, 1.5f),
        KEY_TTS_VOICE_NAME to s.ttsVoiceName,
        KEY_TTS_LANGUAGE to s.ttsLanguageTag,
        KEY_HANDS_FREE_TALK to s.handsFreeTalkEnabled,
        KEY_OVERLAY_DESIRED to s.overlayDesiredEnabled,
        KEY_OVERLAY_EXPECTED to s.overlayExpectedRunning,
        KEY_OVERLAY_HEARTBEAT to s.overlayHeartbeatMs,
        KEY_OVERLAY_PAUSED to s.overlayPaused,
    )

    fun fromMap(values: Map<String, Any?>): AppSettings {
        val d = AppSettings()
        val rawBlocked = values[KEY_BLOCKED_PACKAGES] as? Set<*>
        val blocked = rawBlocked?.mapNotNull { it as? String }?.toSet() ?: d.blockedPackages
        return AppSettings(
            speechLanguage = (values[KEY_SPEECH] as? String)?.takeIf { it.isNotBlank() } ?: d.speechLanguage,
            translateEnabled = values[KEY_TRANSLATE] as? Boolean ?: d.translateEnabled,
            targetLanguage = (values[KEY_TARGET] as? String)?.takeIf { it.isNotBlank() } ?: d.targetLanguage,
            characterSizeDp = ((values[KEY_SIZE] as? Number)?.toInt() ?: d.characterSizeDp).coerceIn(70, 180),
            roamingEnabled = values[KEY_ROAMING] as? Boolean ?: d.roamingEnabled,
            roamStyle = (values[KEY_ROAM_STYLE] as? String)?.takeIf { it in setOf("playful", "calm") } ?: d.roamStyle,
            skin = ((values[KEY_SKIN] as? Number)?.toInt() ?: d.skin).coerceAtLeast(0),
            posX = (values[KEY_POS_X] as? Number)?.toInt() ?: d.posX,
            posY = (values[KEY_POS_Y] as? Number)?.toInt() ?: d.posY,
            autoInsert = values[KEY_AUTO_INSERT] as? Boolean ?: d.autoInsert,
            blocklistEnabled = values[KEY_BLOCKLIST_ENABLED] as? Boolean ?: d.blocklistEnabled,
            blockedPackages = blocked,
            voiceRepliesEnabled = values[KEY_VOICE_REPLIES] as? Boolean ?: d.voiceRepliesEnabled,
            cloudSyncEnabled = values[KEY_CLOUD_SYNC] as? Boolean ?: d.cloudSyncEnabled,
            renderer3dEnabled = values[KEY_RENDERER_3D] as? Boolean ?: d.renderer3dEnabled,
            selectedCharacterId = (values[KEY_CHARACTER_ID] as? String)?.takeIf { it.isNotBlank() } ?: d.selectedCharacterId,
            screenIntelligenceConsented = values[KEY_SCREEN_CONSENTED] as? Boolean ?: d.screenIntelligenceConsented,
            operatorA11yFallbackConsented = values[KEY_OPERATOR_A11Y_CONSENTED] as? Boolean ?: d.operatorA11yFallbackConsented,
            crashReportingEnabled = values[KEY_CRASH_REPORTING] as? Boolean ?: d.crashReportingEnabled,
            aiPolishEnabled = values[KEY_AI_POLISH] as? Boolean ?: d.aiPolishEnabled,
            useGroqWhisper = values[KEY_USE_GROQ_WHISPER] as? Boolean ?: d.useGroqWhisper,
            avatarOpacity = ((values[KEY_AVATAR_OPACITY] as? Number)?.toFloat() ?: d.avatarOpacity).coerceIn(0.35f, 1.0f),
            ttsSpeed = ((values[KEY_TTS_SPEED] as? Number)?.toFloat() ?: d.ttsSpeed).coerceIn(0.75f, 1.5f),
            ttsVoiceName = (values[KEY_TTS_VOICE_NAME] as? String) ?: d.ttsVoiceName,
            ttsLanguageTag = (values[KEY_TTS_LANGUAGE] as? String)?.takeIf { it.isNotBlank() } ?: d.ttsLanguageTag,
            handsFreeTalkEnabled = values[KEY_HANDS_FREE_TALK] as? Boolean ?: d.handsFreeTalkEnabled,
            overlayDesiredEnabled = values[KEY_OVERLAY_DESIRED] as? Boolean ?: d.overlayDesiredEnabled,
            overlayExpectedRunning = values[KEY_OVERLAY_EXPECTED] as? Boolean ?: d.overlayExpectedRunning,
            overlayHeartbeatMs = (values[KEY_OVERLAY_HEARTBEAT] as? Number)?.toLong() ?: d.overlayHeartbeatMs,
            overlayPaused = values[KEY_OVERLAY_PAUSED] as? Boolean ?: d.overlayPaused,
        )
    }
}
