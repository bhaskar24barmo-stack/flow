package com.whisperflow.ai.core.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.whisperflow.ai.core.diagnostics.AppLogger
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

interface SpeechSpeaker {
    val isSpeaking: StateFlow<Boolean>
    val ttsError: StateFlow<String?>
        get() = EMPTY_ERROR
    val availableVoices: StateFlow<List<String>>
        get() = EMPTY_VOICES

    fun speak(text: String, localeTag: String? = null)
    fun speak(text: String, localeTag: String? = null, speed: Float = 1.0f, voiceName: String = "") {
        speak(text, localeTag)
    }

    fun warmUpVoices() {}
    fun stop()

    private companion object {
        val EMPTY_ERROR = MutableStateFlow<String?>(null)
        val EMPTY_VOICES = MutableStateFlow<List<String>>(emptyList())
    }
}

/**
 * Lifecycle-safe wrapper around Android [TextToSpeech] for AI voice replies and Talk mode.
 *
 * Uses [AudioAttributes.USAGE_ASSISTANT] + transient audio ducking via [AudioManager] and
 * [VoiceSpeechFormatter] sanitization so AI replies sound clear without speaking Markdown tokens.
 */
@Singleton
class VoiceSpeaker @Inject constructor(
    @ApplicationContext private val context: Context,
) : SpeechSpeaker {
    private val lock = Any()
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val speechAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANT)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private var focusRequest: AudioFocusRequest? = null
    private var tts: TextToSpeech? = null
    private var ready = false
    private var initializing = false
    private var pendingText: String? = null
    private var pendingLocaleTag: String? = null
    private var pendingSpeed: Float = 1.0f
    private var pendingVoiceName: String = ""

    private val _isSpeaking = MutableStateFlow(false)
    override val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _ttsError = MutableStateFlow<String?>(null)
    override val ttsError: StateFlow<String?> = _ttsError.asStateFlow()

    private val _availableVoices = MutableStateFlow<List<String>>(emptyList())
    override val availableVoices: StateFlow<List<String>> = _availableVoices.asStateFlow()

    override fun warmUpVoices() {
        synchronized(lock) {
            if (tts == null && !initializing) {
                initEngineLocked()
            } else if (ready) {
                refreshVoicesLocked()
            }
        }
    }

    override fun speak(text: String, localeTag: String?) {
        speak(text, localeTag, speed = 1.0f, voiceName = "")
    }

    override fun speak(text: String, localeTag: String?, speed: Float, voiceName: String) {
        val spoken = VoiceSpeechFormatter.toSpokenText(text)
        if (spoken.isEmpty()) return
        val clampedSpeed = speed.coerceIn(0.75f, 1.5f)

        synchronized(lock) {
            _ttsError.value = null
            if (tts == null && !initializing) {
                pendingText = spoken
                pendingLocaleTag = localeTag
                pendingSpeed = clampedSpeed
                pendingVoiceName = voiceName
                initEngineLocked()
                return
            }
            if (!ready) {
                pendingText = spoken
                pendingLocaleTag = localeTag
                pendingSpeed = clampedSpeed
                pendingVoiceName = voiceName
                return
            }
            speakNowLocked(spoken, localeTag, clampedSpeed, voiceName)
        }
    }

    override fun stop() {
        synchronized(lock) {
            pendingText = null
            runCatching { tts?.stop() }
            abandonAudioFocusLocked()
            _isSpeaking.value = false
        }
    }

    /** Stops playback and shuts down the underlying TTS engine cleanly. */
    fun release() {
        synchronized(lock) {
            pendingText = null
            pendingLocaleTag = null
            ready = false
            initializing = false
            runCatching {
                tts?.stop()
                tts?.shutdown()
            }
            tts = null
            abandonAudioFocusLocked()
            _isSpeaking.value = false
        }
    }

    private fun initEngineLocked() {
        initializing = true
        runCatching {
            tts = TextToSpeech(context) { status ->
                synchronized(lock) {
                    initializing = false
                    if (status == TextToSpeech.SUCCESS) {
                        ready = true
                        _ttsError.value = null
                        runCatching { tts?.setAudioAttributes(speechAttributes) }
                        refreshVoicesLocked()
                        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) {
                                _isSpeaking.value = true
                            }

                            override fun onDone(utteranceId: String?) {
                                synchronized(lock) { abandonAudioFocusLocked() }
                                _isSpeaking.value = false
                            }

                            @Deprecated("Deprecated in Java")
                            override fun onError(utteranceId: String?) {
                                synchronized(lock) { abandonAudioFocusLocked() }
                                _isSpeaking.value = false
                                _ttsError.value = "Text-to-Speech playback failed."
                            }

                            override fun onError(utteranceId: String?, errorCode: Int) {
                                synchronized(lock) { abandonAudioFocusLocked() }
                                _isSpeaking.value = false
                                _ttsError.value = "Text-to-Speech error ($errorCode)."
                            }

                            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                                synchronized(lock) { abandonAudioFocusLocked() }
                                _isSpeaking.value = false
                            }
                        })
                        val nextText = pendingText
                        val nextLocale = pendingLocaleTag
                        val nextSpeed = pendingSpeed
                        val nextVoice = pendingVoiceName
                        pendingText = null
                        pendingLocaleTag = null
                        if (!nextText.isNullOrBlank()) {
                            speakNowLocked(nextText, nextLocale, nextSpeed, nextVoice)
                        }
                    } else {
                        AppLogger.w(TAG, "TextToSpeech init failed with status=$status")
                        ready = false
                        pendingText = null
                        _isSpeaking.value = false
                        _ttsError.value = "Text-to-Speech engine missing or disabled on this phone."
                    }
                }
            }
        }.onFailure { err ->
            initializing = false
            ready = false
            AppLogger.w(TAG, "TextToSpeech unavailable on device", err)
            _ttsError.value = "Text-to-Speech unavailable on this device."
        }
    }

    private fun refreshVoicesLocked() {
        val voices = runCatching {
            tts?.voices
                ?.filter {
                    val lang = it.locale?.language?.lowercase().orEmpty()
                    lang == "en" || lang == "hi"
                }
                ?.sortedByDescending { it.quality }
                ?.map { it.name }
                ?.distinct()
                ?.take(25)
                .orEmpty()
        }.getOrDefault(emptyList())
        _availableVoices.value = voices
    }

    private fun pickBestDefaultVoice(engine: TextToSpeech, targetLocale: Locale): Voice? {
        return runCatching {
            engine.voices
                ?.filter { voice ->
                    voice.locale?.language.equals(targetLocale.language, ignoreCase = true) &&
                        !voice.isNetworkConnectionRequired
                }
                ?.maxWithOrNull(
                    compareBy<Voice>(
                        { it.locale?.country.equals(targetLocale.country, ignoreCase = true) },
                        { it.quality },
                    )
                )
        }.getOrNull()
    }

    private fun requestAudioFocusLocked() {
        val am = audioManager ?: return
        runCatching {
            focusRequest?.let { am.abandonAudioFocusRequest(it) }
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(speechAttributes)
                .setAcceptsDelayedFocusGain(false)
                .build()
            focusRequest = req
            am.requestAudioFocus(req)
        }
    }

    private fun abandonAudioFocusLocked() {
        val am = audioManager ?: return
        val req = focusRequest ?: return
        focusRequest = null
        runCatching { am.abandonAudioFocusRequest(req) }
    }

    private fun speakNowLocked(text: String, localeTag: String?, speed: Float, voiceName: String) {
        val engine = tts ?: return
        engine.setSpeechRate(speed.coerceIn(0.75f, 1.5f))
        engine.setPitch(1.02f)

        val resolvedTag = if (localeTag.isNullOrBlank() || localeTag.equals("auto", ignoreCase = true)) {
            "en-IN"
        } else {
            localeTag
        }
        val targetLocale = Locale.forLanguageTag(resolvedTag)

        val langResult = engine.setLanguage(targetLocale)
        if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.language = Locale.getDefault()
        }

        if (voiceName.isNotBlank()) {
            val match = runCatching { engine.voices?.firstOrNull { it.name == voiceName } }.getOrNull()
            if (match != null) {
                engine.voice = match
            }
        } else {
            pickBestDefaultVoice(engine, targetLocale)?.let { bestVoice ->
                engine.voice = bestVoice
            }
        }

        requestAudioFocusLocked()
        val utteranceId = UUID.randomUUID().toString()
        _isSpeaking.value = true
        val res = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        if (res != TextToSpeech.SUCCESS) {
            abandonAudioFocusLocked()
            _isSpeaking.value = false
            _ttsError.value = "Text-to-Speech failed to start."
        }
    }

    private companion object {
        const val TAG = "VoiceSpeaker"
    }
}
