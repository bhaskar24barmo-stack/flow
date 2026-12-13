package com.whisperflow.ai.feature.floating

import android.content.Context
import android.view.Choreographer
import android.view.Surface
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.filament.Camera
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.LightManager
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.SwapChain
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.DisplayHelper
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import com.google.android.filament.utils.Utils
import com.whisperflow.ai.core.design.Skin
import com.whisperflow.ai.core.diagnostics.AppLogger
import com.whisperflow.ai.model.CharacterState
import java.nio.ByteBuffer
import kotlin.math.max

/**
 * Google Filament 3D GLB character renderer targeting a transparent [TextureView] inside the
 * floating overlay. Automatically invokes [onFallback] if native Filament init or GLB loading fails.
 */
@Composable
fun FilamentCharacterView(
    state: CharacterState,
    level: Float,
    walking: Boolean,
    skin: Skin,
    characterEntry: CharacterEntry,
    screenOff: Boolean,
    onFallback: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val currentState by rememberUpdatedState(state)
    val currentLevel by rememberUpdatedState(level)
    val currentWalking by rememberUpdatedState(walking)
    val currentSkin by rememberUpdatedState(skin)
    val currentScreenOff by rememberUpdatedState(screenOff)

    var holder by remember(characterEntry.file) { mutableStateOf<FilamentOverlayController?>(null) }

    DisposableEffect(characterEntry.file) {
        val controller = runCatching {
            FilamentOverlayController(
                context = context.applicationContext,
                entry = characterEntry,
                onFailure = onFallback,
            )
        }.getOrElse { err ->
            AppLogger.w("FilamentChar", "Filament controller creation failed", err)
            onFallback(err.message ?: "Filament initialization failed")
            null
        }
        holder = controller
        onDispose {
            controller?.destroy()
            holder = null
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            TextureView(ctx).apply {
                isOpaque = false
                holder?.attach(this)
            }
        },
        update = { view ->
            holder?.attach(view)
            holder?.updateInputs(
                state = currentState,
                level = currentLevel,
                walking = currentWalking,
                skin = currentSkin,
                screenOff = currentScreenOff,
            )
        },
    )
}

private class FilamentOverlayController(
    private val context: Context,
    private val entry: CharacterEntry,
    private val onFailure: (String) -> Unit,
) {
    private val choreographer = Choreographer.getInstance()
    private val uiHelper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK).apply {
        isOpaque = false
    }
    private val displayHelper = DisplayHelper(context)

    private var engine: Engine
    private var renderer: Renderer
    private var scene: Scene
    private var view: View
    private var camera: Camera
    private var cameraEntity: Int
    private var keyLightEntity: Int
    private var fillLightEntity: Int
    private var materialProvider: UbershaderProvider
    private var assetLoader: AssetLoader
    private var resourceLoader: ResourceLoader
    private var asset: FilamentAsset? = null
    private var swapChain: SwapChain? = null
    private var attachedView: TextureView? = null
    private var destroyed = false

    private var charState: CharacterState = CharacterState.Idle
    private var audioLevel: Float = 0f
    private var isWalking: Boolean = false
    private var isScreenOff: Boolean = false

    private var currentClipIndex: Int = -1
    private var previousClipIndex: Int = -1
    private var clipStartNs: Long = 0L
    private var prevClipTimeSec: Float = 0f
    private var crossFadeStartNs: Long = 0L
    private var lastRenderNs: Long = 0L
    private var frameScheduled: Boolean = false

    private var jawEntity: Int = 0
    private var jawBaseTransform: FloatArray? = null

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            frameScheduled = false
            if (destroyed) return
            val interval = CharacterAnimationHelper.frameIntervalNanos(charState, isWalking, isScreenOff)
            if (interval == CharacterAnimationHelper.PAUSED_FRAME_INTERVAL_NS) {
                return
            }
            if (lastRenderNs == 0L || frameTimeNanos - lastRenderNs >= interval) {
                lastRenderNs = frameTimeNanos
                renderFrame(frameTimeNanos)
            }
            scheduleNextFrame()
        }
    }

    init {
        ensureUtilsInitialized()
        engine = Engine.create()
        renderer = engine.createRenderer()
        renderer.clearOptions = Renderer.ClearOptions().apply {
            clear = true
            clearColor = floatArrayOf(0f, 0f, 0f, 0f)
        }
        scene = engine.createScene()
        view = engine.createView().apply {
            isPostProcessingEnabled = false
            blendMode = View.BlendMode.TRANSLUCENT
            this.scene = this@FilamentOverlayController.scene
        }
        cameraEntity = EntityManager.get().create()
        camera = engine.createCamera(cameraEntity).apply {
            setExposure(16f, 1f / 125f, 100f)
            lookAt(0.0, 0.12, 2.25, 0.0, 0.10, 0.0, 0.0, 1.0, 0.0)
        }
        view.camera = camera

        keyLightEntity = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(1.0f, 0.98f, 1.0f)
            .intensity(110_000f)
            .direction(-0.35f, -0.65f, -0.75f)
            .build(engine, keyLightEntity)
        scene.addEntity(keyLightEntity)

        fillLightEntity = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(0.45f, 0.65f, 1.0f)
            .intensity(55_000f)
            .direction(0.6f, 0.4f, -0.5f)
            .build(engine, fillLightEntity)
        scene.addEntity(fillLightEntity)

        materialProvider = UbershaderProvider(engine)
        assetLoader = AssetLoader(engine, materialProvider, EntityManager.get())
        resourceLoader = ResourceLoader(engine)

        loadCharacterGlb(entry.file)

        uiHelper.renderCallback = object : UiHelper.RendererCallback {
            override fun onNativeWindowChanged(surface: Surface) {
                if (destroyed) return
                swapChain?.let { engine.destroySwapChain(it) }
                swapChain = engine.createSwapChain(surface)
                attachedView?.display?.let { displayHelper.attach(renderer, it) }
                scheduleNextFrame()
            }

            override fun onDetachedFromSurface() {
                displayHelper.detach()
                swapChain?.let {
                    engine.destroySwapChain(it)
                    engine.flushAndWait()
                }
                swapChain = null
            }

            override fun onResized(width: Int, height: Int) {
                view.viewport = Viewport(0, 0, width, height)
                val aspect = if (height > 0) width.toDouble() / height.toDouble() else 1.0
                camera.setProjection(40.0, aspect, 0.1, 20.0, Camera.Fov.VERTICAL)
            }
        }
    }

    private fun loadCharacterGlb(fileName: String) {
        val bytes = context.assets.open("characters/$fileName").use { it.readBytes() }
        val buffer = ByteBuffer.allocateDirect(bytes.size).apply {
            put(bytes)
            rewind()
        }
        val loaded = assetLoader.createAsset(buffer)
            ?: throw IllegalStateException("Failed to parse GLB asset $fileName")
        resourceLoader.loadResources(loaded)
        loaded.releaseSourceData()
        asset = loaded
        scene.addEntities(loaded.entities)
        fitAssetToUnitFrame(loaded)

        jawEntity = loaded.getFirstEntityByName(entry.jawNodeName)
        if (jawEntity != 0) {
            val tm = engine.transformManager
            val inst = tm.getInstance(jawEntity)
            if (inst != 0) {
                val base = FloatArray(16)
                tm.getTransform(inst, base)
                jawBaseTransform = base
            }
        }
        selectAnimationForCurrentState()
    }

    private fun fitAssetToUnitFrame(loaded: FilamentAsset) {
        val box = loaded.boundingBox
        val halfExtent = box.halfExtent
        val maxHalf = max(halfExtent[0], max(halfExtent[1], halfExtent[2])).coerceAtLeast(0.001f)
        val scale = 0.55f / maxHalf
        val cx = box.center[0]
        val cy = box.center[1]
        val cz = box.center[2]
        val tm = engine.transformManager
        val rootInst = tm.getInstance(loaded.root)
        if (rootInst != 0) {
            val m = floatArrayOf(
                scale, 0f, 0f, 0f,
                0f, scale, 0f, 0f,
                0f, 0f, scale, 0f,
                -cx * scale, -cy * scale, -cz * scale, 1f,
            )
            tm.setTransform(rootInst, m)
        }
    }

    fun attach(textureView: TextureView) {
        if (destroyed || attachedView === textureView) return
        attachedView = textureView
        uiHelper.attachTo(textureView)
    }

    fun updateInputs(
        state: CharacterState,
        level: Float,
        walking: Boolean,
        skin: Skin,
        screenOff: Boolean,
    ) {
        if (destroyed) return
        val stateChanged = state != charState || walking != isWalking
        charState = state
        audioLevel = level
        isWalking = walking
        isScreenOff = screenOff

        // Tint directional fill light subtly with active skin glow.
        val li = engine.lightManager.getInstance(fillLightEntity)
        if (li != 0) {
            engine.lightManager.setColor(li, skin.glow.red, skin.glow.green, skin.glow.blue)
        }

        if (stateChanged) {
            selectAnimationForCurrentState()
        }
        if (CharacterAnimationHelper.frameIntervalNanos(charState, isWalking, isScreenOff) !=
            CharacterAnimationHelper.PAUSED_FRAME_INTERVAL_NS
        ) {
            scheduleNextFrame()
        }
    }

    private fun selectAnimationForCurrentState() {
        val animator = asset?.instance?.animator ?: return
        val count = animator.animationCount
        if (count == 0) return
        val desiredName = CharacterAnimationHelper.resolveClipName(entry.clips, charState, isWalking)
        var targetIdx = -1
        for (i in 0 until count) {
            if (animator.getAnimationName(i).equals(desiredName, ignoreCase = true)) {
                targetIdx = i
                break
            }
        }
        if (targetIdx < 0) targetIdx = 0
        if (targetIdx != currentClipIndex) {
            val now = System.nanoTime()
            if (currentClipIndex >= 0) {
                previousClipIndex = currentClipIndex
                prevClipTimeSec = (now - clipStartNs) / 1_000_000_000f
                crossFadeStartNs = now
            }
            currentClipIndex = targetIdx
            clipStartNs = now
        }
    }

    private fun scheduleNextFrame() {
        if (destroyed || frameScheduled) return
        if (CharacterAnimationHelper.frameIntervalNanos(charState, isWalking, isScreenOff) ==
            CharacterAnimationHelper.PAUSED_FRAME_INTERVAL_NS
        ) {
            return
        }
        frameScheduled = true
        choreographer.postFrameCallback(frameCallback)
    }

    private fun renderFrame(frameTimeNanos: Long) {
        val sc = swapChain ?: return
        val loaded = asset
        if (loaded != null) {
            val animator = loaded.instance.animator
            val count = animator.animationCount
            val elapsedSec = if (clipStartNs == 0L) 0f else (frameTimeNanos - clipStartNs) / 1_000_000_000f
            if (count > 0 && currentClipIndex in 0 until count) {
                val dur = animator.getAnimationDuration(currentClipIndex).coerceAtLeast(0.1f)
                animator.applyAnimation(currentClipIndex, elapsedSec % dur)
                if (previousClipIndex in 0 until count && crossFadeStartNs > 0L) {
                    val blendElapsed = (frameTimeNanos - crossFadeStartNs) / 1_000_000_000f
                    if (blendElapsed < CROSS_FADE_SEC) {
                        val prevDur = animator.getAnimationDuration(previousClipIndex).coerceAtLeast(0.1f)
                        val alpha = (1f - blendElapsed / CROSS_FADE_SEC).coerceIn(0f, 1f)
                        animator.applyCrossFade(previousClipIndex, prevClipTimeSec % prevDur, alpha)
                    } else {
                        previousClipIndex = -1
                        crossFadeStartNs = 0L
                    }
                }
                animator.updateBoneMatrices()
            }
            applyAudioJawDrive(elapsedSec)
        }

        if (renderer.beginFrame(sc, frameTimeNanos)) {
            renderer.render(view)
            renderer.endFrame()
        }
    }

    private fun applyAudioJawDrive(elapsedSec: Float) {
        val entity = jawEntity
        val base = jawBaseTransform ?: return
        if (entity == 0) return
        val offset = CharacterAnimationHelper.jawOpenOffset(charState, audioLevel, elapsedSec)
        if (charState != CharacterState.Listening && charState != CharacterState.Speaking) return
        val tm = engine.transformManager
        val inst = tm.getInstance(entity)
        if (inst != 0) {
            val modified = base.copyOf()
            modified[13] = base[13] + offset
            tm.setTransform(inst, modified)
        }
    }

    fun destroy() {
        if (destroyed) return
        destroyed = true
        choreographer.removeFrameCallback(frameCallback)
        frameScheduled = false
        runCatching {
            uiHelper.detach()
            displayHelper.detach()
            swapChain?.let { engine.destroySwapChain(it) }
            swapChain = null
            asset?.let {
                scene.removeEntities(it.entities)
                assetLoader.destroyAsset(it)
            }
            asset = null
            scene.removeEntity(keyLightEntity)
            scene.removeEntity(fillLightEntity)
            engine.destroyEntity(keyLightEntity)
            engine.destroyEntity(fillLightEntity)
            EntityManager.get().destroy(keyLightEntity)
            EntityManager.get().destroy(fillLightEntity)
            resourceLoader.destroy()
            assetLoader.destroy()
            materialProvider.destroyMaterials()
            materialProvider.destroy()
            engine.destroyRenderer(renderer)
            engine.destroyView(view)
            engine.destroyScene(scene)
            engine.destroyCameraComponent(cameraEntity)
            EntityManager.get().destroy(cameraEntity)
            engine.destroy()
        }.onFailure {
            AppLogger.w("FilamentChar", "Error during Filament teardown", it)
        }
        attachedView = null
    }

    private companion object {
        const val CROSS_FADE_SEC = 0.22f
        @Volatile
        private var utilsReady = false

        fun ensureUtilsInitialized() {
            if (!utilsReady) {
                synchronized(this) {
                    if (!utilsReady) {
                        Utils.init()
                        utilsReady = true
                    }
                }
            }
        }
    }
}
