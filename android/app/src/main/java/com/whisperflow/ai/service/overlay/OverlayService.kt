package com.whisperflow.ai.service.overlay

import android.Manifest
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.FrameLayout
import android.widget.Toast
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.whisperflow.ai.MainActivity
import com.whisperflow.ai.core.ai.AiRepository
import com.whisperflow.ai.core.ai.DictationPostProcessor
import com.whisperflow.ai.core.ai.RewriteMode
import com.whisperflow.ai.core.ai.VoiceConversationCoordinator
import com.whisperflow.ai.core.auth.AuthRepository
import com.whisperflow.ai.core.design.Skins
import com.whisperflow.ai.core.diagnostics.AppLogger
import com.whisperflow.ai.core.operator.ActionWhitelistValidator
import com.whisperflow.ai.core.operator.CommandParser
import com.whisperflow.ai.core.operator.IntentActionExecutor
import com.whisperflow.ai.core.operator.OperatorActionType
import com.whisperflow.ai.core.operator.ValidatedAction
import com.whisperflow.ai.core.screen.ScreenCaptureStore
import com.whisperflow.ai.core.text.InsertMethod
import com.whisperflow.ai.core.text.InsertResult
import com.whisperflow.ai.core.text.TextCleaner
import com.whisperflow.ai.core.text.TextInserter
import com.whisperflow.ai.core.translate.TranslationManager
import com.whisperflow.ai.core.voice.AndroidSpeechEngine
import com.whisperflow.ai.core.voice.GroqSpeechEngine
import com.whisperflow.ai.core.voice.SpeechEngine
import com.whisperflow.ai.core.voice.SpeechError
import com.whisperflow.ai.core.voice.SpeechToText
import com.whisperflow.ai.core.voice.SttError
import com.whisperflow.ai.core.voice.VoiceSpeaker
import com.whisperflow.ai.core.voice.WavAudioCaptureAdapter
import com.whisperflow.ai.data.CloudSyncRepository
import com.whisperflow.ai.data.SettingsRepository
import com.whisperflow.ai.data.db.DictationDao
import com.whisperflow.ai.data.db.DictationEntity
import com.whisperflow.ai.data.db.OperatorLogDao
import com.whisperflow.ai.data.db.OperatorLogEntity
import com.whisperflow.ai.feature.floating.BubbleEditActivity
import com.whisperflow.ai.feature.floating.BubbleView
import com.whisperflow.ai.feature.floating.CharacterActivity
import com.whisperflow.ai.feature.floating.CharacterEntry
import com.whisperflow.ai.feature.floating.CharacterManifestLoader
import com.whisperflow.ai.feature.floating.FlowFloatingPill
import com.whisperflow.ai.feature.floating.FlowStatus
import com.whisperflow.ai.feature.floating.LiveTranscriptPill
import com.whisperflow.ai.feature.floating.QuickActionMenu
import com.whisperflow.ai.feature.floating.TalkReplyBubble
import com.whisperflow.ai.feature.operator.PhoneOperatorActivity
import com.whisperflow.ai.feature.screen.ScreenIntelligenceActivity
import com.whisperflow.ai.model.AppSettings
import com.whisperflow.ai.model.CharacterState
import com.whisperflow.ai.model.Languages
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Foreground service (`foregroundServiceType="microphone"`) that owns the floating character,
 * quick-action menu, edit-before-insert preview bubble, drag/tap/hold-to-talk gestures,
 * roaming, sleep, TTS voice replies, and the dictation/rewrite pipeline.
 *
 * Android 11+/14+ FGS note:
 * Starting a microphone foreground service from the background is restricted on Android 11+/14+.
 * Always start [OverlayService] while [MainActivity] is in the foreground. If the OS revokes
 * microphone capture later in standby, [showRecoveryNotification] provides a one-tap prompt to
 * bring [MainActivity] to the foreground and re-arm the service.
 */
@AndroidEntryPoint
class OverlayService : Service() {

    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var dictationDao: DictationDao
    @Inject lateinit var translationManager: TranslationManager
    @Inject lateinit var textInserter: TextInserter
    @Inject lateinit var aiRepository: AiRepository
    @Inject lateinit var postProcessor: DictationPostProcessor
    @Inject lateinit var talkCoordinator: VoiceConversationCoordinator
    @Inject lateinit var speechToText: SpeechToText
    @Inject lateinit var authRepository: AuthRepository
    @Inject lateinit var cloudSyncRepository: CloudSyncRepository
    @Inject lateinit var voiceSpeaker: VoiceSpeaker
    @Inject lateinit var intentExecutor: IntentActionExecutor
    @Inject lateinit var operatorLogDao: OperatorLogDao

    private data class BubbleDraft(
        val rawText: String = "",
        val draftText: String = "",
        val translatedTo: String? = null,
        val isTranslating: Boolean = false,
        val isRewriting: Boolean = false,
        val statusMessage: String? = null,
        val visible: Boolean = false,
    )

    private val ui = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val owner = OverlayLifecycleOwner()

    private lateinit var windowManager: WindowManager
    private lateinit var engine: SpeechEngine
    private var params: WindowManager.LayoutParams? = null
    private var rootView: TouchLayer? = null

    private var bubbleParams: WindowManager.LayoutParams? = null
    private var bubbleView: ComposeView? = null

    private var quickMenuParams: WindowManager.LayoutParams? = null
    private var quickMenuView: ComposeView? = null

    private var liveTranscriptParams: WindowManager.LayoutParams? = null
    private var liveTranscriptView: ComposeView? = null

    private var talkParams: WindowManager.LayoutParams? = null
    private var talkView: ComposeView? = null

    private var starting = false

    private val characterState = MutableStateFlow(CharacterState.Idle)
    private val flowStatus = MutableStateFlow(FlowStatus.Idle)
    private val audioLevel = MutableStateFlow(0f)
    private val walking = MutableStateFlow(false)
    private val settingsState = MutableStateFlow(AppSettings())
    private val bubbleDraft = MutableStateFlow(BubbleDraft())
    private val quickMenuVisible = MutableStateFlow(false)
    private val liveTranscriptVisible = MutableStateFlow(false)
    private val partialSpeechText = MutableStateFlow("")
    private val liveStageMessage = MutableStateFlow("Listening…")
    private val screenOffState = MutableStateFlow(false)
    private val minimizedState = MutableStateFlow(false)
    private val pausedState = MutableStateFlow(false)
    private val sensitiveHiddenState = MutableStateFlow(false)
    private val talkModeActive = MutableStateFlow(false)
    private val talkPromptText = MutableStateFlow("")
    private val talkReplyText = MutableStateFlow("")
    private val talkStatusText = MutableStateFlow("")
    private val pendingTalkAction = MutableStateFlow<ValidatedAction?>(null)
    @Volatile private var bulletDictationOnce = false
    private var lastStopWasBargeIn = false
    private var characterEntries: List<CharacterEntry> = emptyList()

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> screenOffState.value = true
                Intent.ACTION_SCREEN_ON -> screenOffState.value = false
            }
        }
    }

    private var moveAnimator: ValueAnimator? = null
    private var roamJob: Job? = null
    private var sleepJob: Job? = null
    private var monitorJob: Job? = null
    private var processingJob: Job? = null
    private var autoStopJob: Job? = null
    private var translateJob: Job? = null
    private var rewriteJob: Job? = null
    private var lastInteraction = SystemClock.elapsedRealtime()
    private var preKeyboardY: Int? = null
    @Volatile private var speechHeardInTurn = false
    @Volatile private var lastVoiceActivityMs = 0L
    @Volatile private var dictationStartedMs = 0L

    // gesture state
    private var touchSlop = 0
    private var downRawX = 0f
    private var downRawY = 0f
    private var downParamX = 0
    private var downParamY = 0
    private var dragging = false
    private var holding = false
    private var dictating = false
    private var statusResetJob: Job? = null
    private val longPress = Runnable {
        if (!dragging && !dictating && processingJob?.isActive != true) {
            holding = true
            beginDictation(autoStopOnSilence = false)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        owner.create()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        engine = GroqSpeechEngine(
            recorder = WavAudioCaptureAdapter(applicationContext),
            speechToText = speechToText,
            fallbackEngine = AndroidSpeechEngine(applicationContext),
            scope = scope,
            shouldUseCloud = { settingsState.value.useGroqWhisper && aiRepository.isCloudReady() },
            isOnline = { GroqSpeechEngine.isDeviceOnline(applicationContext) },
            onTranscribingState = { transcribing ->
                if (transcribing) {
                    characterState.value = CharacterState.Thinking
                    flowStatus.value = FlowStatus.Transcribing
                    liveStageMessage.value = "Transcribing with Groq Whisper…"
                }
            },
        )
        characterEntries = CharacterManifestLoader.loadFromAssets(applicationContext)
        voiceSpeaker.warmUpVoices()
        registerScreenReceiver()
        createNotificationChannels()
        observeSpeakingState()
        AppLogger.i(TAG, "OverlayService created")
    }

    private fun registerScreenReceiver() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        ContextCompat.registerReceiver(
            this,
            screenReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    private fun observeSpeakingState() {
        scope.launch {
            var wasSpeaking = false
            voiceSpeaker.isSpeaking.collect { speaking ->
                if (speaking) {
                    wasSpeaking = true
                    if (characterState.value != CharacterState.Listening) {
                        characterState.value = CharacterState.Speaking
                    }
                } else {
                    if (characterState.value == CharacterState.Speaking) {
                        characterState.value = CharacterState.Idle
                    }
                    if (wasSpeaking) {
                        wasSpeaking = false
                        val bargeIn = lastStopWasBargeIn
                        lastStopWasBargeIn = false
                        if (!bargeIn &&
                            talkModeActive.value &&
                            settingsState.value.handsFreeTalkEnabled &&
                            !pausedState.value &&
                            !sensitiveHiddenState.value &&
                            !dictating
                        ) {
                            delay(450)
                            if (talkModeActive.value && settingsState.value.handsFreeTalkEnabled && !dictating) {
                                beginDictation(autoStopOnSilence = true)
                            }
                        }
                    }
                }
            }
        }
        scope.launch {
            voiceSpeaker.ttsError.collect { err ->
                if (!err.isNullOrBlank()) {
                    if (talkModeActive.value) talkStatusText.value = err else toast(err)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                AppLogger.i(TAG, "Kill switch triggered (ACTION_STOP)")
                statusResetJob?.cancel()
                monitorJob?.cancel()
                autoStopJob?.cancel()
                engine.cancel()
                voiceSpeaker.stop()
                dictating = false
                dismissLiveTranscriptWindow()
                dismissTalkWindow()
                dismissQuickMenu()
                dismissBubble()
                scope.launch {
                    settingsRepository.setOverlayLifecycleState(desired = false, expectedRunning = false, paused = false)
                }
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_PAUSE -> {
                AppLogger.i(TAG, "Overlay paused from notification")
                pausedState.value = true
                autoStopJob?.cancel()
                engine.cancel()
                voiceSpeaker.stop()
                dictating = false
                dismissLiveTranscriptWindow()
                dismissTalkWindow()
                dismissQuickMenu()
                dismissBubble()
                applyAvatarVisibility()
                refreshNotification()
                scope.launch {
                    settingsRepository.setOverlayLifecycleState(desired = true, expectedRunning = true, paused = true)
                }
                return START_STICKY
            }

            ACTION_RESUME -> {
                AppLogger.i(TAG, "Overlay resumed from notification")
                pausedState.value = false
                applyAvatarVisibility()
                refreshNotification()
                scope.launch {
                    settingsRepository.setOverlayLifecycleState(desired = true, expectedRunning = true, paused = false)
                }
                return START_STICKY
            }

            ACTION_BUBBLE_EDIT_RESULT -> {
                val edited = intent.getStringExtra(EXTRA_EDITED_TEXT).orEmpty().trim()
                val insertNow = intent.getBooleanExtra(EXTRA_INSERT_NOW, false)
                if (edited.isNotEmpty()) {
                    val current = bubbleDraft.value
                    if (insertNow) {
                        dismissBubble()
                        val s = settingsState.value
                        processingJob?.cancel()
                        processingJob = scope.launch {
                            characterState.value = CharacterState.Thinking
                            // Give the translucent edit activity time to finish so the target app regains focus.
                            delay(240)
                            insertAndRecord(
                                raw = current.rawText.ifBlank { edited },
                                finalText = edited,
                                translatedTo = current.translatedTo,
                                settings = s,
                            )
                            characterState.value = CharacterState.Idle
                        }
                    } else {
                        bubbleDraft.value = current.copy(
                            draftText = edited,
                            statusMessage = "Updated from editor",
                            visible = true,
                        )
                        showBubbleWindow()
                    }
                } else {
                    dismissBubble()
                }
                return START_STICKY
            }

            ACTION_BUBBLE_EDIT_RESTORE -> {
                if (bubbleDraft.value.draftText.isNotBlank()) {
                    bubbleDraft.value = bubbleDraft.value.copy(visible = true)
                    showBubbleWindow()
                }
                return START_STICKY
            }
        }

        if (!startAsForeground()) {
            AppLogger.e(TAG, "startForeground failed (check mic permission or Android 14+ background FGS limit)")
            toast("Could not start assistant (open WhisperFlow & check microphone permission)")
            showRecoveryNotification("Open WhisperFlow to re-enable microphone assistant")
            stopSelf()
            return START_NOT_STICKY
        }

        if (rootView == null && !starting) {
            if (!Settings.canDrawOverlays(this)) {
                AppLogger.w(TAG, "SYSTEM_ALERT_WINDOW not granted")
                toast("Allow \"Display over other apps\" first")
                stopSelf()
                return START_NOT_STICKY
            }
            starting = true
            scope.launch {
                try {
                    settingsState.value = settingsRepository.settings.first()
                    pausedState.value = settingsState.value.overlayPaused
                    settingsRepository.setOverlayLifecycleState(
                        desired = true,
                        expectedRunning = true,
                        paused = pausedState.value,
                    )
                    addOverlay()
                    applyAvatarVisibility()
                    _isRunning.value = true
                    AppLogger.i(TAG, "Floating overlay started")
                    observeSettings()
                    startSleepWatcher()
                    startHeartbeatAndContextMonitor()
                    scheduleRoaming()
                } catch (e: Exception) {
                    AppLogger.e(TAG, "Failed to add overlay", e)
                    toast("Could not show floating assistant")
                    stopSelf()
                } finally {
                    starting = false
                }
            }
        }
        return START_STICKY
    }

    // ---------------------------------------------------------------- overlay window

    private fun addOverlay() {
        val s = settingsState.value
        val (pillW, pillH) = pillDimensions(s.characterSizeDp)
        val (maxX, maxY) = bounds(pillW, pillH)
        val lp = WindowManager.LayoutParams(
            pillW, pillH,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = if (s.posX >= 0) s.posX.coerceIn(0, maxX) else maxX
            y = if (s.posY >= 0) s.posY.coerceIn(0, maxY) else maxY / 2
        }
        params = lp

        val compose = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                val st by characterState.collectAsState()
                val fs by flowStatus.collectAsState()
                val lvl by audioLevel.collectAsState()
                val walk by walking.collectAsState()
                val cfg by settingsState.collectAsState()
                val isScreenOff by screenOffState.collectAsState()
                val isMinimized by minimizedState.collectAsState()
                val entry = CharacterManifestLoader.findById(characterEntries, cfg.selectedCharacterId)
                FlowFloatingPill(
                    state = st,
                    flowStatus = fs,
                    level = lvl,
                    walking = walk,
                    skin = Skins.get(cfg.skin),
                    use3d = cfg.renderer3dEnabled,
                    characterEntry = entry,
                    screenOff = isScreenOff,
                    aiReady = cfg.aiPolishEnabled && aiRepository.unavailableReason() == null,
                    opacity = cfg.avatarOpacity,
                    minimized = isMinimized,
                    onFallbackTo2d = { reason ->
                        AppLogger.w(TAG, "Falling back to 2D renderer: $reason")
                        toast("3D character unavailable on this GPU; using 2D mode")
                    },
                )
            }
        }
        val layer = TouchLayer(this).apply {
            addView(
                compose,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )
            touchCallback = ::onTouch
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
        }
        owner.resume()
        windowManager.addView(layer, lp)
        rootView = layer
    }

    private fun observeSettings() {
        scope.launch {
            settingsRepository.settings.collect { s ->
                val old = settingsState.value
                settingsState.value = s
                val lp = params ?: return@collect
                val (pillW, pillH) = pillDimensions(s.characterSizeDp)
                if (lp.width != pillW || lp.height != pillH) {
                    lp.width = pillW
                    lp.height = pillH
                    val (maxX, maxY) = bounds(pillW, pillH)
                    lp.x = lp.x.coerceIn(0, maxX)
                    lp.y = lp.y.coerceIn(0, maxY)
                    updateLayout()
                }
                if (old.roamingEnabled != s.roamingEnabled || old.roamStyle != s.roamStyle) scheduleRoaming()
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val lp = params ?: return
        val (maxX, maxY) = bounds(lp.width, lp.height)
        lp.x = lp.x.coerceIn(0, maxX)
        lp.y = lp.y.coerceIn(0, maxY)
        updateLayout()
        if (bubbleView != null) positionBubbleWindow()
        if (quickMenuView != null) positionQuickMenuWindow()
        if (liveTranscriptView != null) positionLiveTranscriptWindow()
    }

    private fun updateLayout() {
        val v = rootView ?: return
        val lp = params ?: return
        try {
            windowManager.updateViewLayout(v, lp)
        } catch (e: IllegalArgumentException) {
            AppLogger.w(TAG, "updateViewLayout failed", e)
        }
    }

    // ---------------------------------------------------------------- edit-before-insert bubble

    private fun showBubbleWindow() {
        val charLp = params ?: return
        val m = resources.displayMetrics
        val margin = dp(12)
        val bubbleW = (m.widthPixels - margin * 2).coerceAtMost(dp(330))

        if (bubbleView == null) {
            val lp = WindowManager.LayoutParams(
                bubbleW,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                // Keep FLAG_NOT_FOCUSABLE so the underlying target app retains text input focus!
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
            }
            bubbleParams = lp

            val compose = ComposeView(this).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setViewTreeLifecycleOwner(owner)
                setViewTreeSavedStateRegistryOwner(owner)
                setViewTreeViewModelStoreOwner(owner)
                setContent {
                    val draft by bubbleDraft.collectAsState()
                    val cfg by settingsState.collectAsState()
                    if (draft.visible) {
                        BubbleView(
                            draftText = draft.draftText,
                            speechLanguageTag = cfg.speechLanguage,
                            targetLanguageCode = cfg.targetLanguage,
                            isTranslating = draft.isTranslating,
                            isRewriting = draft.isRewriting,
                            statusMessage = draft.statusMessage,
                            onSelectSpeechLanguage = ::onBubbleLanguageChanged,
                            onInsert = ::onBubbleInsert,
                            onEdit = ::onBubbleEdit,
                            onTranslate = ::onBubbleTranslate,
                            onRewrite = ::onBubbleRewrite,
                            onSummarize = ::onBubbleSummarize,
                            onClean = ::onBubbleClean,
                            onSpeak = ::onBubbleSpeak,
                            onCancel = ::dismissBubble,
                        )
                    }
                }
            }
            bubbleView = compose
            computeBubbleCoords(lp, charLp, bubbleW)
            runCatching {
                windowManager.addView(compose, lp)
            }.onFailure {
                AppLogger.e(TAG, "Failed to add preview bubble", it)
                bubbleView = null
                bubbleParams = null
            }
        } else {
            positionBubbleWindow()
        }
    }

    private fun positionBubbleWindow() {
        val v = bubbleView ?: return
        val lp = bubbleParams ?: return
        val charLp = params ?: return
        val m = resources.displayMetrics
        val margin = dp(12)
        val bubbleW = (m.widthPixels - margin * 2).coerceAtMost(dp(330))
        lp.width = bubbleW
        computeBubbleCoords(lp, charLp, bubbleW)
        runCatching { windowManager.updateViewLayout(v, lp) }
    }

    private fun computeBubbleCoords(
        bubbleLp: WindowManager.LayoutParams,
        charLp: WindowManager.LayoutParams,
        bubbleW: Int,
    ) {
        val m = resources.displayMetrics
        val margin = dp(12)
        val approxBubbleH = dp(235)
        bubbleLp.x = ((m.widthPixels - bubbleW) / 2).coerceAtLeast(margin)
        val charCenterY = charLp.y + charLp.height / 2
        val targetY = if (charCenterY > m.heightPixels / 2) {
            (charLp.y - approxBubbleH - dp(8)).coerceAtLeast(dp(40))
        } else {
            (charLp.y + charLp.height + dp(8)).coerceAtMost((m.heightPixels - approxBubbleH - dp(24)).coerceAtLeast(dp(40)))
        }
        bubbleLp.y = targetY
    }

    private fun hideBubbleWindowOnly() {
        bubbleView?.let { v -> runCatching { windowManager.removeView(v) } }
        bubbleView = null
        bubbleParams = null
    }

    private fun dismissBubble() {
        translateJob?.cancel()
        rewriteJob?.cancel()
        bubbleDraft.value = BubbleDraft()
        hideBubbleWindowOnly()
    }

    // ---------------------------------------------------------------- quick-action menu

    private fun toggleQuickMenu() {
        if (quickMenuVisible.value) {
            dismissQuickMenu()
        } else {
            showQuickMenu()
        }
    }

    private fun showQuickMenu() {
        val charLp = params ?: return
        dismissBubble()
        quickMenuVisible.value = true
        applyAvatarVisibility()
        val m = resources.displayMetrics
        val margin = dp(8)
        val wheelW = dp(224).coerceAtMost(m.widthPixels - margin * 2)
        val wheelH = dp(292).coerceAtMost(m.heightPixels - dp(48))

        if (quickMenuView == null) {
            val lp = WindowManager.LayoutParams(
                wheelW,
                wheelH,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
            }
            quickMenuParams = lp
            val compose = ComposeView(this).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setViewTreeLifecycleOwner(owner)
                setViewTreeSavedStateRegistryOwner(owner)
                setViewTreeViewModelStoreOwner(owner)
                setContent {
                    val visible by quickMenuVisible.collectAsState()
                    val cfg by settingsState.collectAsState()
                    val entry = CharacterManifestLoader.findById(characterEntries, cfg.selectedCharacterId)
                    val charCenterX = (params?.x ?: 0) + (params?.width ?: 0) / 2
                    val anchoredRight = charCenterX >= resources.displayMetrics.widthPixels / 2
                    if (visible) {
                        QuickActionMenu(
                            isSignedIn = aiRepository.unavailableReason() == null,
                            hasAccessibilityFeatures = com.whisperflow.ai.BuildConfig.HAS_ACCESSIBILITY_FEATURES,
                            voiceRepliesEnabled = cfg.voiceRepliesEnabled,
                            roamingEnabled = cfg.roamingEnabled,
                            useGroqWhisper = cfg.useGroqWhisper,
                            anchoredRightEdge = anchoredRight,
                            characterEntry = entry,
                            skin = Skins.get(cfg.skin),
                            onTalk = {
                                dismissQuickMenu()
                                startTalkMode()
                            },
                            onDictate = {
                                dismissQuickMenu()
                                bulletDictationOnce = false
                                beginDictation(autoStopOnSilence = true)
                            },
                            onBullets = {
                                dismissQuickMenu()
                                bulletDictationOnce = true
                                beginDictation(autoStopOnSilence = true)
                            },
                            onRewrite = {
                                dismissQuickMenu()
                                openLatestDraftForAction(autoTranslate = false)
                            },
                            onTranslate = {
                                dismissQuickMenu()
                                openLatestDraftForAction(autoTranslate = true)
                            },
                            onSummarize = {
                                dismissQuickMenu()
                                openLatestDraftForAction(autoTranslate = false, autoSummarize = true)
                            },
                            onScreenAi = {
                                dismissQuickMenu()
                                launchScreenIntelligence()
                            },
                            onCommand = {
                                dismissQuickMenu()
                                PhoneOperatorActivity.launch(this@OverlayService)
                            },
                            onToggleVoiceReplies = {
                                val next = cfg.copy(voiceRepliesEnabled = !cfg.voiceRepliesEnabled)
                                scope.launch { settingsRepository.save(next) }
                            },
                            onToggleRoam = {
                                val next = cfg.copy(roamingEnabled = !cfg.roamingEnabled)
                                scope.launch { settingsRepository.save(next) }
                            },
                            onToggleSpeechEngine = {
                                val next = cfg.copy(useGroqWhisper = !cfg.useGroqWhisper)
                                scope.launch { settingsRepository.save(next) }
                            },
                            onMinimize = {
                                dismissQuickMenu()
                                toggleMinimized(true)
                            },
                            onOpenApp = {
                                dismissQuickMenu()
                                openApp()
                            },
                            onDismiss = ::dismissQuickMenu,
                        )
                    }
                }
            }
            quickMenuView = compose
            computeHalfCircleCoords(lp, charLp, wheelW, wheelH)
            runCatching {
                windowManager.addView(compose, lp)
            }.onFailure {
                AppLogger.e(TAG, "Failed to add quick-action wheel", it)
                quickMenuView = null
                quickMenuParams = null
                quickMenuVisible.value = false
                applyAvatarVisibility()
            }
        } else {
            positionQuickMenuWindow()
        }
    }

    private fun positionQuickMenuWindow() {
        val v = quickMenuView ?: return
        val lp = quickMenuParams ?: return
        val charLp = params ?: return
        val m = resources.displayMetrics
        val margin = dp(8)
        val wheelW = dp(224).coerceAtMost(m.widthPixels - margin * 2)
        val wheelH = dp(292).coerceAtMost(m.heightPixels - dp(48))
        lp.width = wheelW
        lp.height = wheelH
        computeHalfCircleCoords(lp, charLp, wheelW, wheelH)
        runCatching { windowManager.updateViewLayout(v, lp) }
    }

    private fun computeHalfCircleCoords(
        wheelLp: WindowManager.LayoutParams,
        charLp: WindowManager.LayoutParams,
        wheelW: Int,
        wheelH: Int,
    ) {
        val m = resources.displayMetrics
        val margin = dp(6)
        val charCenterX = charLp.x + charLp.width / 2
        val charCenterY = charLp.y + charLp.height / 2
        val onRightEdge = charCenterX >= m.widthPixels / 2
        val maxX = (m.widthPixels - wheelW - margin).coerceAtLeast(margin)
        val maxY = (m.heightPixels - wheelH - dp(24)).coerceAtLeast(dp(28))
        val targetX = if (onRightEdge) {
            (charCenterX + dp(40) - wheelW)
        } else {
            (charCenterX - dp(40))
        }
        wheelLp.x = targetX.coerceIn(margin, maxX)
        wheelLp.y = (charCenterY - wheelH / 2).coerceIn(dp(28), maxY)
    }

    private fun dismissQuickMenu() {
        quickMenuVisible.value = false
        quickMenuView?.let { v -> runCatching { windowManager.removeView(v) } }
        quickMenuView = null
        quickMenuParams = null
        applyAvatarVisibility()
    }

    private fun computeOverlayWindowCoords(
        targetLp: WindowManager.LayoutParams,
        charLp: WindowManager.LayoutParams,
        widthPx: Int,
        approxHeightDp: Int,
    ) {
        val m = resources.displayMetrics
        val margin = dp(12)
        val approxH = dp(approxHeightDp)
        targetLp.x = ((m.widthPixels - widthPx) / 2).coerceAtLeast(margin)
        val charCenterY = charLp.y + charLp.height / 2
        targetLp.y = if (charCenterY > m.heightPixels / 2) {
            (charLp.y - approxH - dp(8)).coerceAtLeast(dp(40))
        } else {
            (charLp.y + charLp.height + dp(8)).coerceAtMost((m.heightPixels - approxH - dp(24)).coerceAtLeast(dp(40)))
        }
    }

    private fun launchScreenIntelligence() {
        val cfg = settingsState.value
        if (cfg.screenIntelligenceConsented) {
            val a11y = com.whisperflow.ai.service.accessibility.WhisperAccessibilityService.instance
            if (a11y != null) {
                ScreenCaptureStore.setScreenShared(true)
                val extracted = a11y.extractVisibleScreenText(
                    blockedPackages = cfg.blockedPackages,
                    blocklistEnabled = cfg.blocklistEnabled,
                )
                ScreenCaptureStore.publishSnapshot(extracted)
            } else {
                ScreenCaptureStore.clear()
            }
        } else {
            ScreenCaptureStore.clear()
        }
        ScreenIntelligenceActivity.launch(this)
    }

    private fun openLatestDraftForAction(
        autoTranslate: Boolean,
        autoSummarize: Boolean = false,
    ) {
        scope.launch {
            val existing = bubbleDraft.value.draftText
            val latest = if (existing.isNotBlank()) null else dictationDao.getLatest()
            val text = existing.ifBlank { latest?.finalText.orEmpty() }
            if (text.isBlank()) {
                toast("Hold the avatar to dictate first")
                return@launch
            }
            bubbleDraft.value = BubbleDraft(
                rawText = latest?.originalText ?: text,
                draftText = text,
                translatedTo = latest?.translatedTo,
                statusMessage = if (autoTranslate || autoSummarize) null else "Tap AI Polish ✨ or Tone ▾",
                visible = true,
            )
            showBubbleWindow()
            when {
                autoTranslate -> onBubbleTranslate()
                autoSummarize -> onBubbleSummarize()
            }
        }
    }

    private fun onBubbleLanguageChanged(speechTag: String) {
        scope.launch {
            settingsRepository.setSpeechLanguage(speechTag)
            val label = Languages.bySpeechTag(speechTag).label
            bubbleDraft.value = bubbleDraft.value.copy(
                statusMessage = "Speech language set to $label"
            )
            AppLogger.i(TAG, "Quick language switched to $speechTag")
        }
    }

    private fun onBubbleInsert() {
        val draft = bubbleDraft.value
        val s = settingsState.value
        val text = draft.draftText.trim()
        dismissBubble()
        if (text.isEmpty()) return
        processingJob?.cancel()
        processingJob = scope.launch {
            characterState.value = CharacterState.Thinking
            insertAndRecord(
                raw = draft.rawText.ifBlank { text },
                finalText = text,
                translatedTo = draft.translatedTo,
                settings = s,
            )
            characterState.value = CharacterState.Idle
        }
    }

    private fun onBubbleEdit() {
        val text = bubbleDraft.value.draftText
        bubbleDraft.value = bubbleDraft.value.copy(visible = false)
        hideBubbleWindowOnly()
        BubbleEditActivity.launch(this, text)
    }

    private fun onBubbleTranslate() {
        val current = bubbleDraft.value
        if (current.isTranslating || current.isRewriting || current.draftText.isBlank()) return
        val s = settingsState.value
        translateJob?.cancel()
        translateJob = scope.launch {
            bubbleDraft.value = current.copy(isTranslating = true, statusMessage = "Translating…")
            val source = translationManager.detect(current.draftText)
                ?: Languages.bySpeechTag(s.speechLanguage).mlKitCode
            val mlResult = translationManager.translate(current.draftText, source, s.targetLanguage)
            if (mlResult.isSuccess) {
                val translated = mlResult.getOrThrow()
                val targetName = Languages.targets.firstOrNull { it.mlKitCode == s.targetLanguage }?.label
                    ?: s.targetLanguage
                bubbleDraft.value = bubbleDraft.value.copy(
                    draftText = translated,
                    translatedTo = s.targetLanguage,
                    isTranslating = false,
                    statusMessage = "Translated to $targetName",
                )
            } else if (aiRepository.isCloudReady()) {
                val targetName = Languages.targets.firstOrNull { it.mlKitCode == s.targetLanguage }?.label
                    ?: s.targetLanguage
                aiRepository.translate(current.draftText, source = null, target = targetName)
                    .onSuccess { translated ->
                        bubbleDraft.value = bubbleDraft.value.copy(
                            draftText = translated,
                            translatedTo = s.targetLanguage,
                            isTranslating = false,
                            statusMessage = "Translated via OpenRouter AI → $targetName",
                        )
                    }
                    .onFailure { err ->
                        AppLogger.w(TAG, "Cloud translation fallback failed", err)
                        bubbleDraft.value = bubbleDraft.value.copy(
                            isTranslating = false,
                            statusMessage = err.message ?: "Translation unavailable",
                        )
                    }
            } else {
                AppLogger.w(TAG, "Bubble translation failed", mlResult.exceptionOrNull())
                bubbleDraft.value = bubbleDraft.value.copy(
                    isTranslating = false,
                    statusMessage = "Translation unavailable offline (connect or download language model)",
                )
            }
        }
    }

    private fun onBubbleRewrite(mode: RewriteMode) {
        val current = bubbleDraft.value
        if (current.isRewriting || current.isTranslating || current.draftText.isBlank()) return
        val unavailable = aiRepository.unavailableReason()
        if (unavailable != null) {
            bubbleDraft.value = current.copy(statusMessage = unavailable)
            return
        }

        val s = settingsState.value
        rewriteJob?.cancel()
        rewriteJob = scope.launch {
            characterState.value = CharacterState.Thinking
            bubbleDraft.value = current.copy(
                isRewriting = true,
                statusMessage = "Rewriting (${mode.label})...",
            )
            aiRepository.rewrite(current.draftText, mode)
                .onSuccess { rewritten ->
                    bubbleDraft.value = bubbleDraft.value.copy(
                        draftText = rewritten,
                        isRewriting = false,
                        statusMessage = "Rewritten (${mode.label})",
                    )
                    if (s.voiceRepliesEnabled) {
                        voiceSpeaker.speak(rewritten, s.speechLanguage)
                    } else {
                        characterState.value = CharacterState.Idle
                    }
                }
                .onFailure { err ->
                    AppLogger.w(TAG, "Bubble rewrite failed", err)
                    characterState.value = CharacterState.Idle
                    bubbleDraft.value = bubbleDraft.value.copy(
                        isRewriting = false,
                        statusMessage = err.message ?: "Cloud AI rewrite failed",
                    )
                }
        }
    }

    private fun onBubbleSummarize() {
        val current = bubbleDraft.value
        if (current.isRewriting || current.isTranslating || current.draftText.isBlank()) return
        val unavailable = aiRepository.unavailableReason()
        if (unavailable != null) {
            bubbleDraft.value = current.copy(statusMessage = unavailable)
            return
        }

        val s = settingsState.value
        rewriteJob?.cancel()
        rewriteJob = scope.launch {
            characterState.value = CharacterState.Thinking
            bubbleDraft.value = current.copy(
                isRewriting = true,
                statusMessage = "Summarizing with OpenRouter AI…",
            )
            aiRepository.summarize(current.draftText)
                .onSuccess { summary ->
                    bubbleDraft.value = bubbleDraft.value.copy(
                        draftText = summary,
                        isRewriting = false,
                        statusMessage = "Summarized with Flow AI ✨",
                    )
                    if (s.voiceRepliesEnabled) {
                        voiceSpeaker.speak(
                            summary,
                            localeTag = s.ttsLanguageTag,
                            speed = s.ttsSpeed,
                            voiceName = s.ttsVoiceName,
                        )
                    } else {
                        characterState.value = CharacterState.Idle
                    }
                }
                .onFailure { err ->
                    AppLogger.w(TAG, "Bubble summarize failed", err)
                    characterState.value = CharacterState.Idle
                    bubbleDraft.value = bubbleDraft.value.copy(
                        isRewriting = false,
                        statusMessage = err.message ?: "Cloud AI summarize failed",
                    )
                }
        }
    }

    private fun onBubbleSpeak() {
        val text = bubbleDraft.value.draftText
        if (text.isBlank()) return
        val s = settingsState.value
        if (voiceSpeaker.isSpeaking.value) {
            lastStopWasBargeIn = true
            voiceSpeaker.stop()
        } else {
            lastStopWasBargeIn = false
            voiceSpeaker.speak(
                text,
                localeTag = s.ttsLanguageTag,
                speed = s.ttsSpeed,
                voiceName = s.ttsVoiceName,
            )
        }
    }

    private fun onBubbleClean() {
        val current = bubbleDraft.value
        val cleaned = TextCleaner.clean(current.draftText)
        bubbleDraft.value = current.copy(
            draftText = cleaned,
            statusMessage = "Cleaned locally",
        )
    }

    // ---------------------------------------------------------------- touch handling

    private fun onTouch(e: MotionEvent): Boolean {
        val lp = params ?: return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                moveAnimator?.cancel()
                roamJob?.cancel()
                touched()
                downRawX = e.rawX
                downRawY = e.rawY
                downParamX = lp.x
                downParamY = lp.y
                dragging = false
                holding = false
                ui.postDelayed(longPress, LONG_PRESS_MS)
            }

            MotionEvent.ACTION_MOVE -> {
                if (holding) return true
                val dx = e.rawX - downRawX
                val dy = e.rawY - downRawY
                if (!dragging && hypot(dx, dy) > touchSlop) {
                    dragging = true
                    ui.removeCallbacks(longPress)
                }
                if (dragging) {
                    val (maxX, maxY) = bounds(lp.width, lp.height)
                    lp.x = (downParamX + dx).roundToInt().coerceIn(0, maxX)
                    lp.y = (downParamY + dy).roundToInt().coerceIn(0, maxY)
                    updateLayout()
                    if (liveTranscriptView != null) positionLiveTranscriptWindow()
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                ui.removeCallbacks(longPress)
                val cancelled = e.actionMasked == MotionEvent.ACTION_CANCEL
                when {
                    holding -> endDictation(cancelled)
                    dragging -> snapToEdge()
                    !cancelled && minimizedState.value -> toggleMinimized(false)
                    !cancelled && voiceSpeaker.isSpeaking.value -> {
                        lastStopWasBargeIn = true
                        voiceSpeaker.stop()
                    }
                    !cancelled && dictating -> endDictation(cancelled = false)
                    !cancelled -> toggleQuickMenu()
                }
                holding = false
                dragging = false
                touched()
                scheduleRoaming()
            }
        }
        return true
    }

    private fun touched() {
        lastInteraction = SystemClock.elapsedRealtime()
        if (characterState.value == CharacterState.Sleeping) characterState.value = CharacterState.Idle
    }

    private fun openApp(
        openDiagnostics: Boolean = false,
        openChat: Boolean = false,
        openAuth: Boolean = false,
    ) {
        try {
            val intent = Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (openDiagnostics) intent.putExtra(MainActivity.EXTRA_OPEN_DIAGNOSTICS, true)
            if (openChat) intent.putExtra(MainActivity.EXTRA_OPEN_CHAT, true)
            if (openAuth) intent.putExtra(MainActivity.EXTRA_OPEN_AUTH, true)
            startActivity(intent)
        } catch (e: Exception) {
            AppLogger.w(TAG, "Cannot open app from overlay", e)
        }
    }

    // ---------------------------------------------------------------- dictation pipeline

    private fun beginDictation(autoStopOnSilence: Boolean = !holding) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            AppLogger.recordSpeechError(SpeechError.NoPermission, detail = "RECORD_AUDIO missing", needsForegroundRecovery = true)
            toast(SpeechError.NoPermission.userMessage)
            showRecoveryNotification(SpeechError.NoPermission.userMessage)
            openApp()
            return
        }
        statusResetJob?.cancel()
        autoStopJob?.cancel()
        dismissQuickMenu()
        dismissBubble()
        voiceSpeaker.stop()
        rootView?.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        characterState.value = CharacterState.Listening
        flowStatus.value = FlowStatus.Listening
        partialSpeechText.value = ""
        val s = settingsState.value
        val useGroq = s.useGroqWhisper && aiRepository.isCloudReady() && GroqSpeechEngine.isDeviceOnline(applicationContext)
        liveStageMessage.value = if (useGroq) "Listening (Groq Whisper)…" else "Listening (Device)…"
        if (talkModeActive.value) {
            talkStatusText.value = if (autoStopOnSilence) "Listening… speak naturally (auto-sends on pause)" else "Listening… release when done"
            dismissLiveTranscriptWindow()
        } else {
            liveTranscriptVisible.value = true
            showLiveTranscriptWindow()
        }
        dictating = true
        speechHeardInTurn = false
        val nowMs = SystemClock.elapsedRealtime()
        dictationStartedMs = nowMs
        lastVoiceActivityMs = nowMs
        if (autoStopOnSilence) {
            startAutoStopSilenceWatcher()
        }

        engine.start(s.speechLanguage, object : SpeechEngine.Listener {
            override fun onLevel(level: Float) {
                audioLevel.value = level
                if (level > 0.055f) {
                    speechHeardInTurn = true
                    lastVoiceActivityMs = SystemClock.elapsedRealtime()
                }
            }

            override fun onPartial(text: String) {
                partialSpeechText.value = text
                if (text.isNotBlank()) {
                    speechHeardInTurn = true
                    lastVoiceActivityMs = SystemClock.elapsedRealtime()
                }
            }

            override fun onFinal(text: String) {
                autoStopJob?.cancel()
                audioLevel.value = 0f
                dictating = false
                partialSpeechText.value = text
                handleResult(text)
            }

            override fun onError(error: SpeechError) {
                autoStopJob?.cancel()
                audioLevel.value = 0f
                dictating = false
                if (talkModeActive.value) {
                    talkStatusText.value = error.userMessage
                }
                showErrorState(error.userMessage)
                if (error.needsForegroundRecovery) {
                    showRecoveryNotification(error.userMessage)
                }
            }
        })
    }

    private fun startAutoStopSilenceWatcher() {
        autoStopJob?.cancel()
        autoStopJob = scope.launch {
            while (isActive && dictating) {
                delay(180L)
                if (!dictating || holding) break
                val now = SystemClock.elapsedRealtime()
                val sinceStart = now - dictationStartedMs
                val sinceVoice = now - lastVoiceActivityMs
                when {
                    speechHeardInTurn && sinceVoice >= 2_400L -> {
                        endDictation(cancelled = false)
                        break
                    }
                    !speechHeardInTurn && sinceStart >= 9_000L -> {
                        endDictation(cancelled = true)
                        if (talkModeActive.value) {
                            talkStatusText.value = "Didn't catch speech — tap Speak and talk naturally."
                        } else {
                            toast("No speech heard")
                        }
                        break
                    }
                    sinceStart >= 45_000L -> {
                        endDictation(cancelled = false)
                        break
                    }
                }
            }
        }
    }

    private fun endDictation(cancelled: Boolean) {
        if (!dictating) return
        autoStopJob?.cancel()
        dictating = false
        audioLevel.value = 0f
        if (cancelled) {
            engine.cancel()
            dismissLiveTranscriptWindow()
            characterState.value = CharacterState.Idle
            flowStatus.value = FlowStatus.Idle
        } else {
            characterState.value = CharacterState.Thinking
            flowStatus.value = FlowStatus.Transcribing
            liveStageMessage.value = "Finalizing speech…"
            if (talkModeActive.value) {
                talkStatusText.value = "Understanding speech…"
            }
            engine.stopAndFinalize()
        }
    }

    private fun handleResult(raw: String) {
        processingJob?.cancel()
        if (talkModeActive.value) {
            handleTalkResult(raw)
            return
        }
        processingJob = scope.launch {
            characterState.value = CharacterState.Thinking
            flowStatus.value = FlowStatus.Transcribing
            val baseSettings = settingsState.value
            val useBulletMode = bulletDictationOnce
            bulletDictationOnce = false
            val s = if (useBulletMode) baseSettings.copy(aiPolishEnabled = true) else baseSettings
            val processed = postProcessor.process(raw = raw, settings = s) { stage ->
                liveStageMessage.value = stage
            }
            dismissLiveTranscriptWindow()
            val text = processed.finalText.let { polished ->
                if (useBulletMode && !polished.contains("\n• ")) {
                    val items = polished.split(Regex("""(?<=[.!?])\s+|\s*;\s*"""))
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                    if (items.size > 1) items.joinToString("\n") { "• $it" } else "• $polished"
                } else {
                    polished
                }
            }
            if (text.isBlank()) {
                showErrorState(SttError.EmptyResult.userMessage)
                return@launch
            }

            if (s.autoInsert) {
                insertAndRecord(
                    raw = raw,
                    finalText = text,
                    translatedTo = processed.translatedTo,
                    settings = s,
                )
                showDoneState()
            } else {
                val status = when {
                    processed.translatedTo != null -> {
                        val targetLabel = Languages.targets.firstOrNull { it.mlKitCode == processed.translatedTo }?.label
                            ?: processed.translatedTo
                        if (processed.usedAiPolish) "AI Polished ✨ → $targetLabel" else "Translated to $targetLabel"
                    }
                    processed.usedAiPolish -> "Polished by OpenRouter AI ✨"
                    processed.translateFailed -> "Translation unavailable; showing text"
                    processed.aiStatusNote != null -> processed.aiStatusNote
                    else -> null
                }
                bubbleDraft.value = BubbleDraft(
                    rawText = raw,
                    draftText = text,
                    translatedTo = processed.translatedTo,
                    isTranslating = false,
                    statusMessage = status,
                    visible = true,
                )
                showDoneState()
                showBubbleWindow()
            }
        }
    }

    private fun startTalkMode() {
        dismissQuickMenu()
        dismissBubble()
        talkModeActive.value = true
        talkPromptText.value = ""
        talkReplyText.value = ""
        pendingTalkAction.value = null
        val ready = aiRepository.unavailableReason() == null
        talkStatusText.value = if (!ready) {
            "Offline voice commands enabled (local actions work anytime)."
        } else {
            "Speak naturally or say a command (e.g. Open WhatsApp)!"
        }
        showTalkWindow()
        beginDictation(autoStopOnSilence = true)
    }

    private fun handleTalkResult(raw: String) {
        val prompt = TextCleaner.clean(raw)
        processingJob = scope.launch {
            dismissLiveTranscriptWindow()
            if (prompt.isBlank()) {
                showErrorState(SttError.EmptyResult.userMessage)
                return@launch
            }
            talkPromptText.value = prompt
            talkReplyText.value = ""
            pendingTalkAction.value = null
            talkStatusText.value = "Flowba is thinking…"
            characterState.value = CharacterState.Thinking
            flowStatus.value = FlowStatus.Transcribing
            showTalkWindow()

            val s = settingsState.value

            // Direct phone control inside 1-to-1 Talk mode (e.g. "open WhatsApp", "set timer for 5 minutes").
            val localCmd = CommandParser.parseLocal(prompt)
            if (localCmd != null) {
                val validated = ActionWhitelistValidator.validate(localCmd, usedAiParser = false).getOrNull()
                if (validated != null) {
                    val needsConfirm = validated.command.action == OperatorActionType.DIAL_CALL ||
                        validated.command.action == OperatorActionType.COMPOSE_MESSAGE
                    if (needsConfirm) {
                        pendingTalkAction.value = validated
                        val confirmMsg = "Ready: ${validated.summary}. Tap Confirm to continue."
                        talkReplyText.value = confirmMsg
                        talkStatusText.value = "Confirmation required for privacy & safety"
                        showDoneState()
                        if (s.voiceRepliesEnabled || talkModeActive.value) {
                            lastStopWasBargeIn = false
                            voiceSpeaker.speak(
                                confirmMsg,
                                localeTag = s.ttsLanguageTag,
                                speed = s.ttsSpeed,
                                voiceName = s.ttsVoiceName,
                            )
                        }
                        return@launch
                    }

                    val execRes = executeTalkPhoneAction(prompt, validated, s)
                    talkReplyText.value = execRes.detail
                    talkStatusText.value = if (execRes.success) "Phone action executed" else "Action unavailable"
                    if (execRes.success) showDoneState() else showErrorState(execRes.detail)
                    if (s.voiceRepliesEnabled || talkModeActive.value) {
                        lastStopWasBargeIn = false
                        voiceSpeaker.speak(
                            execRes.detail,
                            localeTag = s.ttsLanguageTag,
                            speed = s.ttsSpeed,
                            voiceName = s.ttsVoiceName,
                        )
                    }
                    return@launch
                }
            }

            val result = talkCoordinator.sendTurn(prompt, s) { delta ->
                talkReplyText.value = delta
            }
            result
                .onSuccess { reply ->
                    talkReplyText.value = reply
                    talkStatusText.value = ""
                    showDoneState()
                    if (s.voiceRepliesEnabled || talkModeActive.value) {
                        lastStopWasBargeIn = false
                        voiceSpeaker.speak(
                            reply,
                            localeTag = s.ttsLanguageTag,
                            speed = s.ttsSpeed,
                            voiceName = s.ttsVoiceName,
                        )
                    }
                }
                .onFailure { err ->
                    val msg = err.message ?: "Talk request failed"
                    talkStatusText.value = msg
                    showErrorState(msg)
                }
        }
    }

    private suspend fun executeTalkPhoneAction(
        utterance: String,
        validated: ValidatedAction,
        settings: AppSettings,
    ) = intentExecutor.execute(validated, accessibilityFallbackConsented = settings.operatorA11yFallbackConsented).also { res ->
        runCatching {
            operatorLogDao.insert(
                OperatorLogEntity(
                    createdAt = System.currentTimeMillis(),
                    rawCommand = utterance,
                    actionType = validated.command.action.name,
                    summary = validated.summary,
                    status = if (res.success) "executed" else "failed",
                    detail = res.detail,
                )
            )
        }
    }

    private fun confirmPendingTalkAction() {
        val action = pendingTalkAction.value ?: return
        pendingTalkAction.value = null
        val prompt = talkPromptText.value.ifBlank { action.summary }
        val s = settingsState.value
        scope.launch {
            val res = executeTalkPhoneAction(prompt, action, s)
            talkReplyText.value = res.detail
            talkStatusText.value = if (res.success) "Phone action executed" else "Action unavailable"
            if (res.success) showDoneState() else showErrorState(res.detail)
        }
    }

    private fun showTalkWindow() {
        val charLp = params ?: return
        val m = resources.displayMetrics
        val margin = dp(12)
        val talkW = (m.widthPixels - margin * 2).coerceAtMost(dp(330))

        if (talkView == null) {
            val lp = WindowManager.LayoutParams(
                talkW,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
            }
            talkParams = lp
            val compose = ComposeView(this).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setViewTreeLifecycleOwner(owner)
                setViewTreeSavedStateRegistryOwner(owner)
                setViewTreeViewModelStoreOwner(owner)
                setContent {
                    val active by talkModeActive.collectAsState()
                    val prompt by talkPromptText.collectAsState()
                    val reply by talkReplyText.collectAsState()
                    val status by talkStatusText.collectAsState()
                    val pending by pendingTalkAction.collectAsState()
                    val st by characterState.collectAsState()
                    val cfg by settingsState.collectAsState()
                    if (active) {
                        TalkReplyBubble(
                            userPrompt = prompt,
                            replyText = reply,
                            statusMessage = status,
                            isListening = dictating && st == CharacterState.Listening,
                            isThinking = st == CharacterState.Thinking,
                            isSpeaking = st == CharacterState.Speaking,
                            handsFreeEnabled = cfg.handsFreeTalkEnabled,
                            pendingActionLabel = pending?.let { "Confirm: ${it.summary}" },
                            onConfirmAction = ::confirmPendingTalkAction,
                            onSpeakAgain = {
                                if (dictating) endDictation(cancelled = false) else beginDictation(autoStopOnSilence = true)
                            },
                            onStopVoice = {
                                lastStopWasBargeIn = true
                                voiceSpeaker.stop()
                            },
                            onToggleHandsFree = {
                                val next = !cfg.handsFreeTalkEnabled
                                scope.launch { settingsRepository.setHandsFreeTalkEnabled(next) }
                            },
                            onCloseTalk = ::dismissTalkWindow,
                        )
                    }
                }
            }
            talkView = compose
            computeOverlayWindowCoords(lp, charLp, talkW, approxHeightDp = 240)
            runCatching {
                windowManager.addView(compose, lp)
            }.onFailure {
                AppLogger.w(TAG, "Failed to add Talk reply bubble", it)
                talkView = null
                talkParams = null
                talkModeActive.value = false
            }
        } else {
            val v = talkView ?: return
            val lp = talkParams ?: return
            lp.width = talkW
            computeOverlayWindowCoords(lp, charLp, talkW, approxHeightDp = 240)
            runCatching { windowManager.updateViewLayout(v, lp) }
        }
    }

    private fun dismissTalkWindow() {
        talkModeActive.value = false
        lastStopWasBargeIn = true
        voiceSpeaker.stop()
        if (dictating) endDictation(cancelled = true)
        talkView?.let { v -> runCatching { windowManager.removeView(v) } }
        talkView = null
        talkParams = null
    }

    private fun showDoneState() {
        statusResetJob?.cancel()
        characterState.value = CharacterState.Idle
        flowStatus.value = FlowStatus.Done
        statusResetJob = scope.launch {
            delay(1_500)
            if (flowStatus.value == FlowStatus.Done) {
                flowStatus.value = FlowStatus.Idle
            }
        }
    }

    private fun showErrorState(message: String) {
        statusResetJob?.cancel()
        characterState.value = CharacterState.Idle
        flowStatus.value = FlowStatus.Error
        liveStageMessage.value = message
        partialSpeechText.value = message
        toast(message)
        statusResetJob = scope.launch {
            delay(2_400)
            if (!dictating && flowStatus.value == FlowStatus.Error) {
                dismissLiveTranscriptWindow()
                flowStatus.value = FlowStatus.Idle
            }
        }
    }

    private fun showLiveTranscriptWindow() {
        val charLp = params ?: return
        val m = resources.displayMetrics
        val margin = dp(12)
        val hudW = (m.widthPixels - margin * 2).coerceAtMost(dp(330))

        if (liveTranscriptView == null) {
            val lp = WindowManager.LayoutParams(
                hudW,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
            }
            liveTranscriptParams = lp
            val compose = ComposeView(this).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setViewTreeLifecycleOwner(owner)
                setViewTreeSavedStateRegistryOwner(owner)
                setViewTreeViewModelStoreOwner(owner)
                setContent {
                    val visible by liveTranscriptVisible.collectAsState()
                    val st by characterState.collectAsState()
                    val fs by flowStatus.collectAsState()
                    val partial by partialSpeechText.collectAsState()
                    val stage by liveStageMessage.collectAsState()
                    val lvl by audioLevel.collectAsState()
                    val cfg by settingsState.collectAsState()
                    if (visible) {
                        LiveTranscriptPill(
                            state = st,
                            flowStatus = fs,
                            partialText = partial,
                            stageMessage = stage,
                            languageLabel = Languages.bySpeechTag(cfg.speechLanguage).label,
                            level = lvl,
                            aiReady = cfg.aiPolishEnabled && aiRepository.unavailableReason() == null,
                        )
                    }
                }
            }
            liveTranscriptView = compose
            computeOverlayWindowCoords(lp, charLp, hudW, approxHeightDp = 110)
            runCatching {
                windowManager.addView(compose, lp)
            }.onFailure {
                AppLogger.w(TAG, "Failed to add live transcript window", it)
                liveTranscriptView = null
                liveTranscriptParams = null
                liveTranscriptVisible.value = false
            }
        } else {
            positionLiveTranscriptWindow()
        }
    }

    private fun positionLiveTranscriptWindow() {
        val v = liveTranscriptView ?: return
        val lp = liveTranscriptParams ?: return
        val charLp = params ?: return
        val m = resources.displayMetrics
        val margin = dp(12)
        val hudW = (m.widthPixels - margin * 2).coerceAtMost(dp(330))
        lp.width = hudW
        computeOverlayWindowCoords(lp, charLp, hudW, approxHeightDp = 110)
        runCatching { windowManager.updateViewLayout(v, lp) }
    }

    private fun dismissLiveTranscriptWindow() {
        liveTranscriptVisible.value = false
        liveTranscriptView?.let { v -> runCatching { windowManager.removeView(v) } }
        liveTranscriptView = null
        liveTranscriptParams = null
    }

    private suspend fun insertAndRecord(
        raw: String,
        finalText: String,
        translatedTo: String?,
        settings: AppSettings,
    ) {
        val outcome = textInserter.insert(
            text = finalText,
            blockedPackages = settings.blockedPackages,
            blocklistEnabled = settings.blocklistEnabled,
        )
        runCatching {
            val entity = DictationEntity(
                createdAt = System.currentTimeMillis(),
                originalText = raw,
                finalText = finalText,
                speechLanguage = settings.speechLanguage,
                translatedTo = translatedTo,
                targetPackage = outcome.packageName,
                inserted = outcome.wasInserted,
            )
            dictationDao.insert(entity)
            cloudSyncRepository.syncDictationIfOptedIn(entity, settings.cloudSyncEnabled)
        }.onFailure {
            AppLogger.w(TAG, "Failed to save dictation history", it)
        }

        when (outcome.result) {
            InsertResult.Inserted -> {
                if (outcome.method == InsertMethod.Paste) {
                    AppLogger.i(TAG, "Inserted via clipboard+paste fallback")
                }
            }
            InsertResult.CopiedToClipboard -> {
                val msg = when {
                    !com.whisperflow.ai.BuildConfig.HAS_ACCESSIBILITY_FEATURES ->
                        "Copied to clipboard. Switch to WhisperFlow Keyboard to type directly."
                    outcome.detail?.contains("rejected", ignoreCase = true) == true ->
                        "App rejected direct input. Copied to clipboard."
                    else -> "No text field focused. Copied to clipboard."
                }
                toast(msg)
            }
            InsertResult.ServiceDisabled ->
                toast("Enable WhisperFlow in Accessibility settings to type. Copied to clipboard.")
            InsertResult.SensitiveField ->
                toast("Skipped: password field")
            InsertResult.BlockedApp ->
                toast("Skipped: app is in your blocklist")
            InsertResult.Error ->
                toast("Text insertion error. Check Diagnostics.")
        }
    }

    // ---------------------------------------------------------------- movement, roaming, sleep

    private fun pillDimensions(sizeDp: Int, minimized: Boolean = minimizedState.value): Pair<Int, Int> {
        if (minimized) return dp(26) to dp(54)
        val side = dp(sizeDp.coerceIn(70, 150))
        return side to side
    }

    private fun toggleMinimized(minimize: Boolean) {
        minimizedState.value = minimize
        val lp = params ?: return
        val (w, h) = pillDimensions(settingsState.value.characterSizeDp, minimize)
        lp.width = w
        lp.height = h
        val (maxX, maxY) = bounds(w, h)
        lp.x = lp.x.coerceIn(0, maxX)
        lp.y = lp.y.coerceIn(0, maxY)
        updateLayout()
        snapToEdge()
    }

    private fun startHeartbeatAndContextMonitor() {
        monitorJob?.cancel()
        monitorJob = scope.launch {
            var ticks = 0
            while (isActive) {
                delay(700L)
                ticks++
                if (ticks % 21 == 0) {
                    settingsRepository.updateOverlayHeartbeat(System.currentTimeMillis())
                }
                evaluatePrivacyAndKeyboardNudge()
            }
        }
    }

    private fun evaluatePrivacyAndKeyboardNudge() {
        val cfg = settingsState.value
        val km = getSystemService(KeyguardManager::class.java)
        val lockScreen = km?.isKeyguardLocked == true
        val a11y = com.whisperflow.ai.service.accessibility.WhisperAccessibilityService.instance
        val activePkg = a11y?.activeWindowPackage()
        val passwordFocused = a11y?.isPasswordFieldFocused() == true

        val sensitive = OverlayPrivacyAndPlacement.shouldHideAvatar(
            isLockScreen = lockScreen,
            activePackageName = activePkg,
            isPasswordFocused = passwordFocused,
            blockedPackages = cfg.blockedPackages,
            blocklistEnabled = cfg.blocklistEnabled,
        )
        if (sensitiveHiddenState.value != sensitive) {
            sensitiveHiddenState.value = sensitive
            if (sensitive) {
                dismissQuickMenu()
                dismissLiveTranscriptWindow()
                dismissTalkWindow()
            }
            applyAvatarVisibility()
        }

        val lp = params ?: return
        val imeOpen = com.whisperflow.ai.service.ime.WhisperInputMethodService.isInputViewOpen ||
            (a11y?.isImeWindowVisible() == true) ||
            detectSystemImeInsetPx() > 0

        if (imeOpen && !dragging && !holding) {
            val safeY = OverlayPrivacyAndPlacement.computeKeyboardSafeY(
                currentY = lp.y,
                avatarHeightPx = lp.height,
                screenHeightPx = resources.displayMetrics.heightPixels,
                keyboardVisible = true,
                imeBottomInsetPx = detectSystemImeInsetPx(),
                marginPx = dp(12),
            )
            if (safeY < lp.y) {
                if (preKeyboardY == null) preKeyboardY = lp.y
                lp.y = safeY
                updateLayout()
            }
        } else if (!imeOpen && preKeyboardY != null) {
            val (_, maxY) = bounds(lp.width, lp.height)
            lp.y = (preKeyboardY ?: lp.y).coerceIn(0, maxY)
            preKeyboardY = null
            updateLayout()
        }
    }

    private fun detectSystemImeInsetPx(): Int {
        if (Build.VERSION.SDK_INT >= 30) {
            return runCatching {
                val metrics = windowManager.currentWindowMetrics
                val insets = metrics.windowInsets
                if (insets.isVisible(WindowInsets.Type.ime())) {
                    insets.getInsets(WindowInsets.Type.ime()).bottom
                } else {
                    0
                }
            }.getOrDefault(0)
        }
        return 0
    }

    private fun applyAvatarVisibility() {
        val hide = pausedState.value || sensitiveHiddenState.value || quickMenuVisible.value
        rootView?.visibility = if (hide) View.GONE else View.VISIBLE
    }

    private fun bounds(widthPx: Int, heightPx: Int): Pair<Int, Int> {
        val m = resources.displayMetrics
        return Pair((m.widthPixels - widthPx).coerceAtLeast(0), (m.heightPixels - heightPx).coerceAtLeast(0))
    }

    private fun animateTo(tx: Int, ty: Int, durationMs: Long, isWalk: Boolean, onDone: () -> Unit = {}) {
        val lp = params ?: return
        moveAnimator?.cancel()
        val sx = lp.x
        val sy = lp.y
        var cancelled = false
        moveAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = durationMs
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener {
                val f = it.animatedFraction
                lp.x = (sx + (tx - sx) * f).roundToInt()
                lp.y = (sy + (ty - sy) * f).roundToInt()
                updateLayout()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationStart(animation: Animator) {
                    if (isWalk) walking.value = true
                }

                override fun onAnimationCancel(animation: Animator) {
                    cancelled = true
                }

                override fun onAnimationEnd(animation: Animator) {
                    walking.value = false
                    if (!cancelled) onDone()
                }
            })
            start()
        }
    }

    private fun snapToEdge() {
        val lp = params ?: return
        val (maxX, _) = bounds(lp.width, lp.height)
        val targetX = if (lp.x + lp.width / 2 < resources.displayMetrics.widthPixels / 2) 0 else maxX
        animateTo(targetX, lp.y, 220, isWalk = false) { savePosition() }
    }

    private fun savePosition() {
        val lp = params ?: return
        val x = lp.x
        val y = lp.y
        scope.launch { settingsRepository.savePosition(x, y) }
    }

    private fun scheduleRoaming() {
        roamJob?.cancel()
        if (!settingsState.value.roamingEnabled) return
        roamJob = scope.launch {
            while (isActive) {
                val playful = settingsState.value.roamStyle == "playful"
                val waitMs = if (playful) Random.nextLong(5_500, 12_000) else Random.nextLong(9_000, 18_000)
                delay(waitMs)
                if (
                    characterState.value != CharacterState.Idle ||
                    dragging ||
                    holding ||
                    minimizedState.value ||
                    bubbleDraft.value.visible ||
                    quickMenuVisible.value ||
                    talkModeActive.value ||
                    preKeyboardY != null
                ) {
                    continue
                }
                val lp = params ?: continue
                val (maxX, maxY) = bounds(lp.width, lp.height)
                val topSafe = (maxY / 10).coerceAtLeast(dp(36))
                val bottomSafe = (maxY * 3 / 4).coerceAtLeast(topSafe + 1)
                // In playful mode, creatures occasionally hop along top/edge rails; in calm mode, stick to left/right edges
                val roll = if (playful) Random.nextInt(10) else Random.nextInt(2)
                val (tx, ty) = when {
                    playful && roll >= 7 -> {
                        val railX = Random.nextInt((maxX / 6).coerceAtLeast(1), (maxX * 5 / 6).coerceAtLeast(2))
                        val railY = if (Random.nextBoolean()) topSafe else Random.nextInt(topSafe, bottomSafe)
                        railX to railY
                    }
                    roll % 2 == 0 -> 0 to Random.nextInt(topSafe, bottomSafe)
                    else -> maxX to Random.nextInt(topSafe, bottomSafe)
                }
                val distance = hypot((tx - lp.x).toFloat(), (ty - lp.y).toFloat())
                val speed = resources.displayMetrics.density * (if (playful) 155f else 115f)
                animateTo(tx, ty, (distance / speed * 1000).toLong().coerceIn(650, 4_800), isWalk = true) {
                    savePosition()
                }
            }
        }
    }

    private fun startSleepWatcher() {
        sleepJob?.cancel()
        sleepJob = scope.launch {
            while (isActive) {
                delay(5_000)
                val idleFor = SystemClock.elapsedRealtime() - lastInteraction
                if (characterState.value == CharacterState.Idle && !dragging && !holding && !bubbleDraft.value.visible && !quickMenuVisible.value && idleFor > SLEEP_AFTER_MS) {
                    characterState.value = CharacterState.Sleeping
                }
            }
        }
    }

    // ---------------------------------------------------------------- foreground notification & kill switch

    private fun startAsForeground(): Boolean = try {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), type)
        true
    } catch (e: Exception) {
        AppLogger.e(TAG, "startForeground failed", e)
        false
    }

    private fun createNotificationChannels() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Assistant", NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannel(
            NotificationChannel(RECOVERY_CHANNEL_ID, "Microphone Recovery", NotificationManager.IMPORTANCE_HIGH)
        )
    }

    private fun buildNotification(): Notification {
        val paused = pausedState.value
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val pauseResumeAction = if (paused) {
            PendingIntent.getService(
                this, 4,
                Intent(this, OverlayService::class.java).setAction(ACTION_RESUME),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        } else {
            PendingIntent.getService(
                this, 5,
                Intent(this, OverlayService::class.java).setAction(ACTION_PAUSE),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }
        val stop = PendingIntent.getService(
            this, 1,
            Intent(this, OverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(if (paused) "Flowba AI paused" else "Flowba AI is active")
            .setContentText(if (paused) "Tap Resume to show floating avatar" else "Tap avatar for menu · Hold to speak")
            .setContentIntent(open)
            .addAction(0, "Open", open)
            .addAction(0, if (paused) "Resume" else "Pause", pauseResumeAction)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stop)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun refreshNotification() {
        runCatching {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            nm.notify(NOTIFICATION_ID, buildNotification())
        }
    }

    private fun showRecoveryNotification(reason: String) {
        runCatching {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            val openDiag = PendingIntent.getActivity(
                this,
                2,
                Intent(this, MainActivity::class.java)
                    .putExtra(MainActivity.EXTRA_OPEN_DIAGNOSTICS, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val notification = NotificationCompat.Builder(this, RECOVERY_CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("Tap to re-arm Flow mic")
                .setContentText(reason)
                .setStyle(NotificationCompat.BigTextStyle().bigText(reason))
                .setContentIntent(openDiag)
                .setAutoCancel(true)
                .build()
            nm.notify(RECOVERY_NOTIFICATION_ID, notification)
        }
    }

    // ---------------------------------------------------------------- misc

    private fun dp(v: Int) = (v * resources.displayMetrics.density).roundToInt()

    private fun toast(msg: String) {
        val show = { Toast.makeText(applicationContext, msg, Toast.LENGTH_SHORT).show() }
        if (Looper.myLooper() == Looper.getMainLooper()) show() else ui.post { show() }
    }

    override fun onDestroy() {
        _isRunning.value = false
        ui.removeCallbacksAndMessages(null)
        roamJob?.cancel()
        sleepJob?.cancel()
        monitorJob?.cancel()
        processingJob?.cancel()
        autoStopJob?.cancel()
        statusResetJob?.cancel()
        translateJob?.cancel()
        rewriteJob?.cancel()
        moveAnimator?.apply {
            cancel()
            removeAllListeners()
            removeAllUpdateListeners()
        }
        moveAnimator = null
        engine.release()
        voiceSpeaker.release()
        runCatching { unregisterReceiver(screenReceiver) }
        dismissLiveTranscriptWindow()
        dismissTalkWindow()
        dismissQuickMenu()
        hideBubbleWindowOnly()
        rootView?.let { runCatching { windowManager.removeView(it) } }
        rootView = null
        owner.destroy()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "OverlayService"
        private const val CHANNEL_ID = "whisperflow_assistant"
        private const val RECOVERY_CHANNEL_ID = "whisperflow_recovery"
        private const val NOTIFICATION_ID = 1001
        private const val RECOVERY_NOTIFICATION_ID = 1002
        private const val LONG_PRESS_MS = 220L
        private const val SLEEP_AFTER_MS = 90_000L

        const val ACTION_STOP = "com.whisperflow.ai.action.STOP"
        const val ACTION_PAUSE = "com.whisperflow.ai.action.PAUSE"
        const val ACTION_RESUME = "com.whisperflow.ai.action.RESUME"
        const val ACTION_BUBBLE_EDIT_RESULT = "com.whisperflow.ai.action.BUBBLE_EDIT_RESULT"
        const val ACTION_BUBBLE_EDIT_RESTORE = "com.whisperflow.ai.action.BUBBLE_EDIT_RESTORE"
        const val EXTRA_EDITED_TEXT = "extra_edited_text"
        const val EXTRA_INSERT_NOW = "extra_insert_now"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, OverlayService::class.java))
        }

        fun stop(context: Context) {
            if (_isRunning.value) {
                runCatching {
                    context.startService(Intent(context, OverlayService::class.java).setAction(ACTION_STOP))
                }
            }
        }

        fun deliverBubbleEditResult(context: Context, editedText: String, insertNow: Boolean) {
            runCatching {
                context.startService(
                    Intent(context, OverlayService::class.java)
                        .setAction(ACTION_BUBBLE_EDIT_RESULT)
                        .putExtra(EXTRA_EDITED_TEXT, editedText)
                        .putExtra(EXTRA_INSERT_NOW, insertNow)
                )
            }
        }

        fun restoreBubble(context: Context) {
            runCatching {
                context.startService(
                    Intent(context, OverlayService::class.java).setAction(ACTION_BUBBLE_EDIT_RESTORE)
                )
            }
        }
    }
}
