package com.whisperflow.ai.service.ime

import android.annotation.SuppressLint
import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.os.SystemClock
import android.text.TextUtils
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.TextView
import com.whisperflow.ai.MainActivity
import com.whisperflow.ai.R
import com.whisperflow.ai.core.ai.AiRepository
import com.whisperflow.ai.core.ai.DictationPostProcessor
import com.whisperflow.ai.core.diagnostics.AppLogger
import com.whisperflow.ai.core.permissions.PermissionChecks
import com.whisperflow.ai.core.text.Blocklist
import com.whisperflow.ai.core.text.InsertMethod
import com.whisperflow.ai.core.text.InsertOutcome
import com.whisperflow.ai.core.text.InsertResult
import com.whisperflow.ai.core.text.TextInserter
import com.whisperflow.ai.core.translate.TranslationManager
import com.whisperflow.ai.core.voice.AndroidSpeechEngine
import com.whisperflow.ai.core.voice.GroqSpeechEngine
import com.whisperflow.ai.core.voice.SpeechEngine
import com.whisperflow.ai.core.voice.SpeechError
import com.whisperflow.ai.core.voice.SpeechToText
import com.whisperflow.ai.core.voice.WavAudioCaptureAdapter
import com.whisperflow.ai.data.CloudSyncRepository
import com.whisperflow.ai.data.SettingsRepository
import com.whisperflow.ai.data.db.DictationDao
import com.whisperflow.ai.data.db.DictationEntity
import com.whisperflow.ai.model.AppSettings
import com.whisperflow.ai.model.Languages
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Fallback custom keyboard (InputMethodService) for apps or OEMs where accessibility insertion
 * is restricted. Dictates directly via [currentInputConnection] and respects password fields and
 * the per-app blocklist.
 */
@AndroidEntryPoint
class WhisperInputMethodService : InputMethodService() {

    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var dictationDao: DictationDao
    @Inject lateinit var aiRepository: AiRepository
    @Inject lateinit var postProcessor: DictationPostProcessor
    @Inject lateinit var speechToText: SpeechToText
    @Inject lateinit var translationManager: TranslationManager
    @Inject lateinit var cloudSyncRepository: CloudSyncRepository

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var engine: SpeechEngine
    private var settingsJob: Job? = null
    private var processingJob: Job? = null

    private var statusView: TextView? = null
    private var micButton: Button? = null
    private var langButton: Button? = null
    private var aiButton: Button? = null

    private var settings = AppSettings()
    private var listening = false
    private var downAtMs = 0L
    private var stoppingOnUp = false

    override fun onCreate() {
        super.onCreate()
        engine = GroqSpeechEngine(
            recorder = WavAudioCaptureAdapter(applicationContext),
            speechToText = speechToText,
            fallbackEngine = AndroidSpeechEngine(applicationContext),
            scope = scope,
            shouldUseCloud = { settings.useGroqWhisper && aiRepository.isCloudReady() },
            isOnline = { GroqSpeechEngine.isDeviceOnline(applicationContext) },
            onTranscribingState = { transcribing ->
                if (transcribing) {
                    micButton?.text = getString(R.string.ime_mic_processing)
                    setStatus("Transcribing (Groq Whisper)…")
                }
            },
        )
        settingsJob = scope.launch {
            settingsRepository.settings.collect { s ->
                settings = s
                updateLangButton()
                updateAiButton()
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreateInputView(): View {
        val root = layoutInflater.inflate(R.layout.ime_keyboard, null)
        statusView = root.findViewById(R.id.ime_status)
        micButton = root.findViewById(R.id.ime_mic_btn)
        langButton = root.findViewById(R.id.ime_lang_btn)
        aiButton = root.findViewById(R.id.ime_ai_btn)

        val switchBtn: Button = root.findViewById(R.id.ime_switch_btn)
        val backspaceBtn: Button = root.findViewById(R.id.ime_backspace_btn)
        val spaceBtn: Button = root.findViewById(R.id.ime_space_btn)
        val enterBtn: Button = root.findViewById(R.id.ime_enter_btn)

        updateLangButton()
        updateAiButton()

        aiButton?.setOnClickListener {
            val next = !settings.aiPolishEnabled
            scope.launch { settingsRepository.setAiPolishEnabled(next) }
            if (next && !aiRepository.isCloudReady()) {
                setStatus("Sign in inside Flow app to enable OpenRouter AI polish")
            } else {
                setStatus(if (next) "OpenRouter AI Polish enabled" else "Raw speech mode (AI Polish off)")
            }
        }

        langButton?.setOnClickListener {
            val next = Languages.nextSpeechLanguage(settings.speechLanguage)
            scope.launch { settingsRepository.setSpeechLanguage(next.speechTag) }
            setStatus("Language: ${next.label}")
        }

        switchBtn.setOnClickListener {
            getSystemService(InputMethodManager::class.java)?.showInputMethodPicker()
        }

        backspaceBtn.setOnClickListener {
            val ic = currentInputConnection ?: return@setOnClickListener
            val selected = ic.getSelectedText(0)
            if (!TextUtils.isEmpty(selected)) {
                ic.commitText("", 1)
            } else {
                ic.deleteSurroundingText(1, 0)
            }
        }

        spaceBtn.setOnClickListener {
            currentInputConnection?.commitText(" ", 1)
        }

        enterBtn.setOnClickListener {
            handleEnterKey()
        }

        micButton?.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downAtMs = SystemClock.elapsedRealtime()
                    if (listening) {
                        stoppingOnUp = true
                    } else {
                        stoppingOnUp = false
                        v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        startDictation()
                    }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    if (stoppingOnUp) {
                        stoppingOnUp = false
                        stopDictation()
                    } else if (listening && SystemClock.elapsedRealtime() - downAtMs >= HOLD_THRESHOLD_MS) {
                        stopDictation()
                    } else if (listening) {
                        micButton?.text = getString(R.string.ime_mic_tap_stop)
                    }
                    true
                }

                MotionEvent.ACTION_CANCEL -> {
                    if (listening && !stoppingOnUp) {
                        cancelDictation()
                    }
                    stoppingOnUp = false
                    true
                }

                else -> false
            }
        }

        return root
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        isInputViewOpen = true
        updateLangButton()
        when {
            isPasswordEditor(info) -> setStatus(getString(R.string.ime_status_password_blocked))
            isBlockedEditor(info) -> setStatus(getString(R.string.ime_status_app_blocked))
            else -> setStatus(getString(R.string.ime_status_ready))
        }
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        isInputViewOpen = false
        cancelDictation()
    }

    override fun onDestroy() {
        settingsJob?.cancel()
        processingJob?.cancel()
        engine.release()
        scope.cancel()
        super.onDestroy()
    }

    private fun startDictation() {
        val info = currentInputEditorInfo
        val pkg = info?.packageName
        if (isBlockedEditor(info)) {
            setStatus(getString(R.string.ime_status_app_blocked))
            AppLogger.recordOutcome(
                InsertOutcome(InsertResult.BlockedApp, InsertMethod.Blocked, pkg, detail = "Blocked in IME"),
                source = TAG,
            )
            return
        }
        if (isPasswordEditor(info)) {
            setStatus(getString(R.string.ime_status_password_blocked))
            AppLogger.recordOutcome(
                InsertOutcome(InsertResult.SensitiveField, InsertMethod.Blocked, pkg, detail = "Password field in IME"),
                source = TAG,
            )
            return
        }
        if (!PermissionChecks.micGranted(this)) {
            setStatus("Microphone permission required — opening app")
            openMainApp()
            return
        }

        listening = true
        micButton?.text = getString(R.string.ime_mic_listening)
        setStatus(
            if (settings.useGroqWhisper && aiRepository.isCloudReady()) {
                "Listening · Groq (${Languages.bySpeechTag(settings.speechLanguage).label})…"
            } else {
                "Listening (${Languages.bySpeechTag(settings.speechLanguage).label})..."
            }
        )

        engine.start(settings.speechLanguage, object : SpeechEngine.Listener {
            override fun onPartial(text: String) {
                if (listening) setStatus(text)
            }

            override fun onFinal(text: String) {
                listening = false
                micButton?.text = getString(R.string.ime_mic_idle)
                handleFinalSpeech(text, pkg)
            }

            override fun onError(error: SpeechError) {
                listening = false
                micButton?.text = getString(R.string.ime_mic_idle)
                setStatus(error.userMessage)
                if (error == SpeechError.NoPermission) openMainApp()
            }
        })
    }

    private fun stopDictation() {
        if (!listening) return
        listening = false
        micButton?.text = getString(R.string.ime_mic_processing)
        setStatus("Finalizing...")
        engine.stopAndFinalize()
    }

    private fun cancelDictation() {
        if (!listening) return
        listening = false
        engine.cancel()
        micButton?.text = getString(R.string.ime_mic_idle)
        setStatus(getString(R.string.ime_status_ready))
    }

    private fun handleFinalSpeech(raw: String, pkg: String?) {
        processingJob?.cancel()
        processingJob = scope.launch {
            val s = settings
            val processed = postProcessor.process(raw = raw, settings = s) { stage ->
                setStatus(stage)
            }
            val text = processed.finalText
            val translatedTo = processed.translatedTo
            if (text.isBlank()) {
                setStatus("Didn't catch that")
                return@launch
            }

            val ic = currentInputConnection
            if (ic == null) {
                setStatus("No active text connection")
                AppLogger.recordOutcome(
                    InsertOutcome(InsertResult.Error, InsertMethod.None, pkg, detail = "InputConnection null"),
                    source = TAG,
                )
                return@launch
            }

            val before = ic.getTextBeforeCursor(1, 0)?.toString().orEmpty()
            val toCommit = if (before.isNotEmpty() && !before.last().isWhitespace()) " $text" else text
            val committed = ic.commitText(toCommit, 1)

            val outcome = if (committed) {
                InsertOutcome(InsertResult.Inserted, InsertMethod.Ime, pkg)
            } else {
                InsertOutcome(InsertResult.Error, InsertMethod.Ime, pkg, detail = "commitText returned false")
            }
            AppLogger.recordOutcome(outcome, source = TAG)

            runCatching {
                val entity = DictationEntity(
                    createdAt = System.currentTimeMillis(),
                    originalText = raw,
                    finalText = text,
                    speechLanguage = s.speechLanguage,
                    translatedTo = translatedTo,
                    targetPackage = pkg,
                    inserted = committed,
                )
                dictationDao.insert(entity)
                cloudSyncRepository.syncDictationIfOptedIn(entity, s.cloudSyncEnabled)
            }

            setStatus(
                when {
                    !committed -> "Could not commit text"
                    processed.usedAiPolish -> "Flow AI polished & typed ✓"
                    else -> "Typed via Flow keyboard"
                }
            )
        }
    }

    private fun handleEnterKey() {
        val info = currentInputEditorInfo
        val ic = currentInputConnection ?: return
        val action = info?.imeOptions?.and(EditorInfo.IME_MASK_ACTION) ?: EditorInfo.IME_ACTION_NONE
        val isMultiLine = (info?.inputType?.and(android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE) ?: 0) != 0
        if (!isMultiLine && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
            ic.performEditorAction(action)
        } else {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        }
    }

    private fun isPasswordEditor(info: EditorInfo?): Boolean =
        info != null && TextInserter.isPasswordInputType(info.inputType)

    private fun isBlockedEditor(info: EditorInfo?): Boolean =
        Blocklist.isBlocked(info?.packageName, settings.blockedPackages, settings.blocklistEnabled)

    private fun updateLangButton() {
        langButton?.text = Languages.bySpeechTag(settings.speechLanguage).label
    }

    private fun updateAiButton() {
        val enabled = settings.aiPolishEnabled
        val ready = aiRepository.isCloudReady()
        aiButton?.text = when {
            enabled && ready -> "AI: ON ✨"
            enabled -> "AI: Sign in"
            else -> "AI: OFF"
        }
        aiButton?.setTextColor(
            when {
                enabled && ready -> 0xFF6EE7B7.toInt()
                enabled -> 0xFFFDE68A.toInt()
                else -> 0xFFB8A9D9.toInt()
            }
        )
    }

    private fun setStatus(msg: String) {
        statusView?.text = msg
    }

    private fun openMainApp() {
        runCatching {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
        }
    }

    companion object {
        @Volatile
        var isInputViewOpen: Boolean = false
            private set

        private const val TAG = "WhisperIME"
        private const val HOLD_THRESHOLD_MS = 350L
    }
}
