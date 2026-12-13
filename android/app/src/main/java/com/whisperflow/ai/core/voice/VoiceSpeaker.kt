package com.whisperflow.ai.core.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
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
    fun speak(text: String, localeTag: String? = null)
    fun stop()
}

/**
 * Lifecycle-safe wrapper around Android [TextToSpeech] for optional AI voice replies.
 * Exposes [isSpeaking] so the floating character can animate [com.whisperflow.ai.model.CharacterState.Speaking].
 */
@Singleton
class VoiceSpeaker @Inject constructor(
    @ApplicationContext private val context: Context,
) : SpeechSpeaker {
    private val lock = Any()
    private var tts: TextToSpeech? = null
    private var ready = false
    private var initializing = false
    private var pendingText: String? = null
    private var pendingLocaleTag: String? = null

    private val _isSpeaking = MutableStateFlow(false)
    override val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    override fun speak(text: String, localeTag: String?) {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return

        synchronized(lock) {
            if (tts == null && !initializing) {
                pendingText = cleaned
                pendingLocaleTag = localeTag
                initEngineLocked()
                return
            }
            if (!ready) {
                pendingText = cleaned
                pendingLocaleTag = localeTag
                return
            }
            speakNowLocked(cleaned, localeTag)
        }
    }

    override fun stop() {
        synchronized(lock) {
            pendingText = null
            runCatching { tts?.stop() }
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
                        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) {
                                _isSpeaking.value = true
                            }

                            override fun onDone(utteranceId: String?) {
                                _isSpeaking.value = false
                            }

                            @Deprecated("Deprecated in Java")
                            override fun onError(utteranceId: String?) {
                                _isSpeaking.value = false
                            }

                            override fun onError(utteranceId: String?, errorCode: Int) {
                                _isSpeaking.value = false
                            }

                            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                                _isSpeaking.value = false
                            }
                        })
                        val nextText = pendingText
                        val nextLocale = pendingLocaleTag
                        pendingText = null
                        pendingLocaleTag = null
                        if (!nextText.isNullOrBlank()) {
                            speakNowLocked(nextText, nextLocale)
                        }
                    } else {
                        AppLogger.w(TAG, "TextToSpeech init failed with status=$status")
                        ready = false
                        pendingText = null
                        _isSpeaking.value = false
                    }
                }
            }
        }.onFailure { err ->
            initializing = false
            ready = false
            AppLogger.w(TAG, "TextToSpeech unavailable on device", err)
        }
    }

    private fun speakNowLocked(text: String, localeTag: String?) {
        val engine = tts ?: return
        if (!localeTag.isNullOrBlank()) {
            val locale = Locale.forLanguageTag(localeTag)
            val langResult = engine.setLanguage(locale)
            if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                engine.language = Locale.getDefault()
            }
        }
        val utteranceId = UUID.randomUUID().toString()
        _isSpeaking.value = true
        val res = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        if (res != TextToSpeech.SUCCESS) {
            _isSpeaking.value = false
        }
    }

    private companion object {
        const val TAG = "VoiceSpeaker"
    }
}
