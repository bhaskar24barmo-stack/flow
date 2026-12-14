package com.whisperflow.ai.feature.floating

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whisperflow.ai.core.design.Skin
import com.whisperflow.ai.model.CharacterState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

private val TAU = (2 * PI).toFloat()

/**
 * Contract wrapper for the floating character renderer.
 * Preserves [state], [level], [walking], and [skin] inputs while supporting
 * customizable creature archetypes (Mochi Jelly, Neko Cat, Kitsune Fox, Night Owl, and
 * Filament 3D / 2D Flowba Orb).
 */
@Composable
fun CharacterView(
    state: CharacterState,
    level: Float,
    walking: Boolean,
    skin: Skin,
    modifier: Modifier = Modifier,
    use3d: Boolean = false,
    characterEntry: CharacterEntry? = null,
    screenOff: Boolean = false,
    activity: CharacterActivity = CharacterActivity.AUTO,
    onFallbackTo2d: (String) -> Unit = {},
) {
    val resolvedEntry = remember(characterEntry) {
        characterEntry ?: CharacterManifestLoader.defaultEntry
    }
    val archetype = remember(resolvedEntry.archetype) {
        CreatureArchetype.fromKey(resolvedEntry.archetype)
    }
    var filamentFailed by remember(resolvedEntry.file) { mutableStateOf(false) }

    if (use3d && archetype == CreatureArchetype.ORB && !filamentFailed) {
        Box(modifier = modifier.fillMaxSize()) {
            FilamentCharacterView(
                state = state,
                level = level,
                walking = walking,
                skin = skin,
                characterEntry = resolvedEntry,
                screenOff = screenOff,
                onFallback = { reason ->
                    filamentFailed = true
                    onFallbackTo2d(reason)
                },
                modifier = Modifier.fillMaxSize(),
            )
            if (state == CharacterState.Listening) {
                ListeningMicBadge(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(2.dp),
                )
            }
        }
        return
    }

    Character2dCanvas(
        state = state,
        level = level,
        walking = walking,
        skin = skin,
        archetype = archetype,
        activity = activity,
        modifier = modifier,
    )
}

@Composable
private fun ListeningMicBadge(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "micBadge")
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(700, easing = LinearEasing)),
        label = "pulse",
    )
    val dotAlpha = 0.45f + 0.55f * abs(sin(pulse * TAU))
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(Color(0xE6140A24))
            .border(1.dp, Color(0xFFFF4D6D), RoundedCornerShape(999.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(Color(0xFFFF3B5C).copy(alpha = dotAlpha))
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = "MIC",
            color = Color.White,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.5.sp,
        )
    }
}

/**
 * Procedurally animated creature renderer (`JELLY`, `CAT`, `FOX`, `OWL`, `ORB`).
 */
@Composable
private fun Character2dCanvas(
    state: CharacterState,
    level: Float,
    walking: Boolean,
    skin: Skin,
    archetype: CreatureArchetype,
    activity: CharacterActivity = CharacterActivity.AUTO,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "creature")
    val slow by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3400, easing = LinearEasing)),
        label = "slow",
    )
    val fast by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(680, easing = LinearEasing)),
        label = "fast",
    )
    val activityCycle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(14000, easing = LinearEasing)),
        label = "activityCycle",
    )
    val blinkCycle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing)),
        label = "blink",
    )
    val smoothLevel by animateFloatAsState(level, tween(85), label = "level")
    val sleeping = state == CharacterState.Sleeping
    val resolvedActivity = when {
        walking -> CharacterActivity.RUN
        activity != CharacterActivity.AUTO -> activity
        state != CharacterState.Idle -> CharacterActivity.STAND
        activityCycle < 0.34f -> CharacterActivity.STAND
        activityCycle < 0.70f -> CharacterActivity.SIT
        activityCycle < 0.86f -> CharacterActivity.WAVE
        else -> CharacterActivity.HOP
    }
    val scaleAnim by animateFloatAsState(if (sleeping) 0.78f else 1f, tween(380), label = "scale")
    val dim by animateFloatAsState(if (sleeping) 0.74f else 1f, tween(380), label = "dim")

    Box(modifier = modifier.fillMaxSize()) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = dim }
        ) {
            val s = size.minDimension
            val cx = size.width / 2f
            val cy = size.height / 2f
            val breathe = sin(slow * TAU)
            val isRunning = resolvedActivity == CharacterActivity.RUN
            val isSitting = resolvedActivity == CharacterActivity.SIT
            val isHopping = resolvedActivity == CharacterActivity.HOP
            val hop = when {
                isRunning -> abs(sin(fast * PI.toFloat())) * s * 0.075f
                isHopping -> abs(sin(fast * TAU)) * s * 0.09f
                else -> 0f
            }
            val sitDrop = if (isSitting) s * 0.085f else 0f
            val bob = breathe * s * (if (sleeping) 0.008f else 0.018f) - hop + sitDrop

            // Soft squish-and-stretch factor stronger for Jelly & while hopping/speaking
            val baseSquish = when {
                isRunning || isHopping -> sin(fast * TAU) * 0.07f
                isSitting -> 0.06f + breathe * 0.015f
                state == CharacterState.Listening -> smoothLevel * 0.08f
                state == CharacterState.Speaking -> abs(sin(fast * TAU)) * 0.06f
                else -> breathe * 0.032f
            }
            val squishStrength = when (archetype) {
                CreatureArchetype.JELLY -> 1.35f
                CreatureArchetype.BOY, CreatureArchetype.GIRL -> 0.42f
                else -> 0.75f
            }
            val sx = 1f + baseSquish * squishStrength
            val sy = 1f - baseSquish * squishStrength * 0.85f

            withTransform({
                scale(scaleAnim, scaleAnim, Offset(cx, s * 0.86f))
            }) {
                // Soft ambient glow halo
                val haloR = s * 0.48f * (1f + if (state == CharacterState.Listening) smoothLevel * 0.25f else 0.04f * breathe)
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(skin.glow.copy(alpha = 0.52f), Color.Transparent),
                        center = Offset(cx, cy),
                        radius = haloR,
                    ),
                    radius = haloR,
                    center = Offset(cx, cy),
                )

                // Acoustic listening pulse rings
                if (state == CharacterState.Listening) {
                    for (i in 0..1) {
                        val p = (fast + i * 0.5f) % 1f
                        drawCircle(
                            color = skin.eye.copy(alpha = (1f - p) * 0.62f),
                            radius = s * 0.34f + p * s * 0.16f * (0.55f + smoothLevel),
                            center = Offset(cx, cy + bob * 0.4f),
                            style = Stroke(s * 0.014f),
                        )
                    }
                }

                // Ground drop shadow
                drawOval(
                    color = Color.Black.copy(alpha = 0.28f),
                    topLeft = Offset(cx - s * 0.24f, s * 0.86f),
                    size = Size(s * 0.48f, s * 0.08f),
                )

                withTransform({
                    scale(sx, sy, Offset(cx, s * 0.84f))
                    translate(left = 0f, top = bob)
                }) {
                    when (archetype) {
                        CreatureArchetype.BOY -> drawHumanCharacter(
                            s = s,
                            cx = cx,
                            slow = slow,
                            fast = fast,
                            blinkCycle = blinkCycle,
                            state = state,
                            smoothLevel = smoothLevel,
                            activity = resolvedActivity,
                            skin = skin,
                            isGirl = false,
                        )
                        CreatureArchetype.GIRL -> drawHumanCharacter(
                            s = s,
                            cx = cx,
                            slow = slow,
                            fast = fast,
                            blinkCycle = blinkCycle,
                            state = state,
                            smoothLevel = smoothLevel,
                            activity = resolvedActivity,
                            skin = skin,
                            isGirl = true,
                        )
                        CreatureArchetype.JELLY -> drawJellyCreature(
                            s = s,
                            cx = cx,
                            slow = slow,
                            fast = fast,
                            blinkCycle = blinkCycle,
                            state = state,
                            smoothLevel = smoothLevel,
                            walking = walking,
                            skin = skin,
                        )
                        CreatureArchetype.CAT -> drawCatOrFoxCreature(
                            s = s,
                            cx = cx,
                            slow = slow,
                            fast = fast,
                            blinkCycle = blinkCycle,
                            state = state,
                            smoothLevel = smoothLevel,
                            walking = walking,
                            skin = skin,
                            isFox = false,
                        )
                        CreatureArchetype.FOX -> drawCatOrFoxCreature(
                            s = s,
                            cx = cx,
                            slow = slow,
                            fast = fast,
                            blinkCycle = blinkCycle,
                            state = state,
                            smoothLevel = smoothLevel,
                            walking = walking,
                            skin = skin,
                            isFox = true,
                        )
                        CreatureArchetype.OWL -> drawOwlCreature(
                            s = s,
                            cx = cx,
                            slow = slow,
                            fast = fast,
                            blinkCycle = blinkCycle,
                            state = state,
                            smoothLevel = smoothLevel,
                            walking = walking,
                            skin = skin,
                        )
                        CreatureArchetype.ORB -> drawOrbCreature(
                            s = s,
                            cx = cx,
                            slow = slow,
                            fast = fast,
                            blinkCycle = blinkCycle,
                            state = state,
                            smoothLevel = smoothLevel,
                            walking = walking,
                            skin = skin,
                        )
                    }
                }

                // Thinking orbiting energy droplets
                if (state == CharacterState.Thinking) {
                    for (i in 0..2) {
                        val a = slow * TAU * 2f + i * TAU / 3f
                        drawCircle(
                            color = skin.eye,
                            radius = s * 0.025f,
                            center = Offset(
                                cx + cos(a) * s * 0.38f,
                                s * 0.16f + sin(a) * s * 0.08f,
                            ),
                        )
                    }
                }

                // Sleeping floating sleep bubbles
                if (sleeping) {
                    for (i in 0..1) {
                        val rise = (slow + i * 0.45f) % 1f
                        drawCircle(
                            color = skin.eye.copy(alpha = (1f - rise) * 0.7f),
                            radius = s * (0.018f + i * 0.01f),
                            center = Offset(cx + s * (0.2f + i * 0.08f), s * 0.34f - rise * s * 0.16f),
                        )
                    }
                }
            }
        }

        // Visible privacy badge whenever microphone is actively capturing
        if (state == CharacterState.Listening) {
            ListeningMicBadge(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(2.dp),
            )
        }
    }
}

private fun DrawScope.drawJellyCreature(
    s: Float,
    cx: Float,
    slow: Float,
    fast: Float,
    blinkCycle: Float,
    state: CharacterState,
    smoothLevel: Float,
    walking: Boolean,
    skin: Skin,
) {
    val wobble = sin(fast * TAU) * s * (if (walking || state == CharacterState.Speaking) 0.022f else 0.008f)

    // Bouncy jelly sprouts / droplets on top
    val bobL = sin(slow * TAU) * s * 0.02f
    val bobR = cos(slow * TAU) * s * 0.02f
    drawCircle(skin.primary.copy(alpha = 0.88f), s * 0.055f, Offset(cx - s * 0.16f, s * 0.19f + bobL))
    drawCircle(Color.White.copy(alpha = 0.45f), s * 0.018f, Offset(cx - s * 0.175f, s * 0.175f + bobL))
    drawCircle(skin.glow.copy(alpha = 0.88f), s * 0.044f, Offset(cx + s * 0.17f, s * 0.21f + bobR))
    drawCircle(Color.White.copy(alpha = 0.45f), s * 0.014f, Offset(cx + s * 0.158f, s * 0.198f + bobR))

    // Translucent scalloped jelly dome path
    val top = s * 0.22f
    val bottom = s * 0.80f
    val left = cx - s * 0.31f - wobble * 0.4f
    val right = cx + s * 0.31f + wobble * 0.4f

    val jellyPath = Path().apply {
        moveTo(cx, top)
        cubicTo(
            cx + s * 0.24f, top,
            right + s * 0.03f, s * 0.38f,
            right, s * 0.65f,
        )
        cubicTo(
            right - s * 0.01f, s * 0.79f,
            cx + s * 0.18f, bottom + wobble * 0.4f,
            cx + s * 0.11f, bottom - s * 0.02f,
        )
        cubicTo(
            cx + s * 0.05f, bottom - s * 0.05f,
            cx - s * 0.05f, bottom - s * 0.05f,
            cx - s * 0.11f, bottom - s * 0.02f,
        )
        cubicTo(
            cx - s * 0.18f, bottom - wobble * 0.4f,
            left + s * 0.01f, s * 0.79f,
            left, s * 0.65f,
        )
        cubicTo(
            left - s * 0.03f, s * 0.38f,
            cx - s * 0.24f, top,
            cx, top,
        )
        close()
    }

    drawPath(
        path = jellyPath,
        brush = Brush.radialGradient(
            colors = listOf(
                skin.eye.copy(alpha = 0.90f),
                skin.primary.copy(alpha = 0.86f),
                skin.secondary.copy(alpha = 0.94f),
            ),
            center = Offset(cx - s * 0.09f, s * 0.36f),
            radius = s * 0.48f,
        ),
    )
    drawPath(
        path = jellyPath,
        color = Color.White.copy(alpha = 0.42f),
        style = Stroke(width = s * 0.018f, join = StrokeJoin.Round),
    )

    // Glossy specular jelly highlights
    rotate(degrees = -18f, pivot = Offset(cx - s * 0.12f, s * 0.36f)) {
        drawOval(
            color = Color.White.copy(alpha = 0.52f),
            topLeft = Offset(cx - s * 0.20f, s * 0.31f),
            size = Size(s * 0.16f, s * 0.075f),
        )
    }
    drawCircle(
        color = Color.White.copy(alpha = 0.38f),
        radius = s * 0.022f,
        center = Offset(cx - s * 0.02f, s * 0.30f),
    )

    // Tiny wobbling foot droplets when walking
    if (walking) {
        val dropOffset = sin(fast * TAU) * s * 0.025f
        drawCircle(skin.primary.copy(alpha = 0.8f), s * 0.035f, Offset(cx - s * 0.14f, s * 0.83f + dropOffset))
        drawCircle(skin.primary.copy(alpha = 0.8f), s * 0.035f, Offset(cx + s * 0.14f, s * 0.83f - dropOffset))
    }

    drawKawaiiFace(
        s = s,
        cx = cx,
        faceY = s * 0.55f,
        slow = slow,
        fast = fast,
        blinkCycle = blinkCycle,
        state = state,
        smoothLevel = smoothLevel,
        skin = skin,
        catMouth = false,
    )
}

private fun DrawScope.drawCatOrFoxCreature(
    s: Float,
    cx: Float,
    slow: Float,
    fast: Float,
    blinkCycle: Float,
    state: CharacterState,
    smoothLevel: Float,
    walking: Boolean,
    skin: Skin,
    isFox: Boolean,
) {
    // Swishing tail behind body
    val tailWag = sin((if (walking || state == CharacterState.Speaking) fast else slow) * TAU) * s * 0.06f
    val tailPath = Path().apply {
        moveTo(cx + s * 0.24f, s * 0.68f)
        cubicTo(
            cx + s * 0.44f, s * 0.64f + tailWag,
            cx + s * 0.47f, s * 0.36f + tailWag,
            cx + s * 0.34f, s * 0.34f + tailWag * 0.6f,
        )
    }
    drawPath(
        path = tailPath,
        color = skin.primary,
        style = Stroke(width = s * (if (isFox) 0.105f else 0.068f), cap = StrokeCap.Round),
    )
    if (isFox) {
        drawCircle(
            color = skin.eye,
            radius = s * 0.048f,
            center = Offset(cx + s * 0.34f, s * 0.34f + tailWag * 0.6f),
        )
    }

    // Pointed triangular ears with gentle twitch
    val earFlick = if (blinkCycle > 0.92f) s * 0.02f else 0f
    for (side in intArrayOf(-1, 1)) {
        val outerEar = Path().apply {
            moveTo(cx + side * s * 0.25f, s * 0.40f)
            lineTo(cx + side * s * (if (isFox) 0.31f else 0.28f), s * 0.13f + (if (side == 1) earFlick else 0f))
            lineTo(cx + side * s * 0.07f, s * 0.26f)
            close()
        }
        drawPath(outerEar, brush = Brush.linearGradient(listOf(skin.primary, skin.secondary)))
        drawPath(outerEar, color = Color.White.copy(alpha = 0.32f), style = Stroke(s * 0.014f, join = StrokeJoin.Round))

        val innerEar = Path().apply {
            moveTo(cx + side * s * 0.21f, s * 0.36f)
            lineTo(cx + side * s * 0.25f, s * 0.20f + (if (side == 1) earFlick else 0f))
            lineTo(cx + side * s * 0.11f, s * 0.28f)
            close()
        }
        drawPath(innerEar, color = if (isFox) skin.eye.copy(alpha = 0.85f) else skin.accent.copy(alpha = 0.78f))
    }

    // Little paws along bottom
    val stride = if (walking) sin(fast * TAU) * s * 0.035f else 0f
    drawOval(skin.secondary, Offset(cx - s * 0.18f, s * 0.77f - max(0f, stride)), Size(s * 0.12f, s * 0.07f))
    drawOval(skin.secondary, Offset(cx + s * 0.06f, s * 0.77f - max(0f, -stride)), Size(s * 0.12f, s * 0.07f))

    // Round soft kitty/fox body-head silhouette
    drawRoundRect(
        brush = Brush.radialGradient(
            colors = listOf(skin.eye.copy(alpha = 0.35f), skin.primary, skin.secondary),
            center = Offset(cx - s * 0.10f, s * 0.38f),
            radius = s * 0.45f,
        ),
        topLeft = Offset(cx - s * 0.29f, s * 0.24f),
        size = Size(s * 0.58f, s * 0.56f),
        cornerRadius = CornerRadius(s * 0.27f, s * 0.27f),
    )
    drawRoundRect(
        color = Color.White.copy(alpha = 0.32f),
        topLeft = Offset(cx - s * 0.29f, s * 0.24f),
        size = Size(s * 0.58f, s * 0.56f),
        cornerRadius = CornerRadius(s * 0.27f, s * 0.27f),
        style = Stroke(width = s * 0.016f),
    )

    // Fox cream muzzle puff or Cat whiskers
    if (isFox) {
        drawOval(
            color = skin.eye.copy(alpha = 0.78f),
            topLeft = Offset(cx - s * 0.16f, s * 0.54f),
            size = Size(s * 0.32f, s * 0.20f),
        )
    } else {
        for (side in intArrayOf(-1, 1)) {
            drawLine(
                color = Color.White.copy(alpha = 0.62f),
                start = Offset(cx + side * s * 0.19f, s * 0.54f),
                end = Offset(cx + side * s * 0.34f, s * 0.51f),
                strokeWidth = s * 0.012f,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = Color.White.copy(alpha = 0.62f),
                start = Offset(cx + side * s * 0.19f, s * 0.59f),
                end = Offset(cx + side * s * 0.35f, s * 0.60f),
                strokeWidth = s * 0.012f,
                cap = StrokeCap.Round,
            )
        }
    }

    drawKawaiiFace(
        s = s,
        cx = cx,
        faceY = s * 0.53f,
        slow = slow,
        fast = fast,
        blinkCycle = blinkCycle,
        state = state,
        smoothLevel = smoothLevel,
        skin = skin,
        catMouth = true,
    )
}

private fun DrawScope.drawOwlCreature(
    s: Float,
    cx: Float,
    slow: Float,
    fast: Float,
    blinkCycle: Float,
    state: CharacterState,
    smoothLevel: Float,
    walking: Boolean,
    skin: Skin,
) {
    // Flapping wing scallops
    val flap = if (walking || state == CharacterState.Speaking) sin(fast * TAU) * 14f else sin(slow * TAU) * 4f
    for (side in intArrayOf(-1, 1)) {
        rotate(degrees = side * flap, pivot = Offset(cx + side * s * 0.26f, s * 0.50f)) {
            drawOval(
                color = skin.secondary,
                topLeft = Offset(cx + (if (side < 0) -s * 0.37f else s * 0.23f), s * 0.44f),
                size = Size(s * 0.14f, s * 0.26f),
            )
        }
    }

    // Owl brow tufts
    for (side in intArrayOf(-1, 1)) {
        val tuft = Path().apply {
            moveTo(cx + side * s * 0.24f, s * 0.30f)
            lineTo(cx + side * s * 0.30f, s * 0.16f)
            lineTo(cx + side * s * 0.10f, s * 0.25f)
            close()
        }
        drawPath(tuft, color = skin.glow)
    }

    // Plump oval body
    drawOval(
        brush = Brush.radialGradient(
            listOf(skin.primary, skin.secondary),
            center = Offset(cx, s * 0.42f),
            radius = s * 0.44f,
        ),
        topLeft = Offset(cx - s * 0.28f, s * 0.22f),
        size = Size(s * 0.56f, s * 0.59f),
    )
    drawOval(
        color = skin.eye.copy(alpha = 0.25f),
        topLeft = Offset(cx - s * 0.17f, s * 0.54f),
        size = Size(s * 0.34f, s * 0.24f),
    )

    // Big luminous owl eyes & golden beak
    val sleeping = state == CharacterState.Sleeping
    val open = if (sleeping) 0.1f else if (blinkCycle > 0.96f) 0.12f else 1f
    val lookX = if (state == CharacterState.Thinking) sin(slow * TAU * 2f) * s * 0.02f else 0f
    for (side in intArrayOf(-1, 1)) {
        val ex = cx + side * s * 0.105f
        drawCircle(skin.eye.copy(alpha = 0.92f), s * 0.095f, Offset(ex, s * 0.44f))
        drawOval(
            color = Color(0xFF0B0614),
            topLeft = Offset(ex + lookX - s * 0.048f, s * 0.44f - s * 0.055f * open),
            size = Size(s * 0.096f, max(s * 0.11f * open, s * 0.012f)),
        )
        if (open > 0.4f) {
            drawCircle(Color.White, s * 0.018f, Offset(ex + lookX - s * 0.015f, s * 0.42f))
        }
    }

    // Animated beak
    val beakOpen = when (state) {
        CharacterState.Speaking -> s * (0.016f + 0.03f * abs(sin(fast * TAU)))
        CharacterState.Listening -> s * (0.016f + 0.03f * smoothLevel)
        else -> s * 0.012f
    }
    drawOval(
        color = Color(0xFFFBBF24),
        topLeft = Offset(cx - s * 0.036f, s * 0.51f),
        size = Size(s * 0.072f, s * 0.045f + beakOpen),
    )
}

private fun DrawScope.drawHumanCharacter(
    s: Float,
    cx: Float,
    slow: Float,
    fast: Float,
    blinkCycle: Float,
    state: CharacterState,
    smoothLevel: Float,
    activity: CharacterActivity,
    skin: Skin,
    isGirl: Boolean,
) {
    val isSitting = activity == CharacterActivity.SIT
    val isRunning = activity == CharacterActivity.RUN
    val isWaving = activity == CharacterActivity.WAVE && state == CharacterState.Idle
    val breathe = sin(slow * TAU)
    val runWave = sin(fast * TAU)
    val lean = if (isRunning) 8f else if (state == CharacterState.Thinking) -5f else 0f

    val skinTone = if (isGirl) Color(0xFFFFDFC8) else Color(0xFFF9D3B8)
    val hairColor = if (isGirl) Color(0xFF2D193C) else Color(0xFF1A162D)
    val hairHighlight = if (isGirl) skin.accent else skin.eye
    val shoeColor = Color(0xFFF1F5F9)
    val pantsColor = if (isGirl) Color(0xFF2A1D47) else Color(0xFF1E293B)

    withTransform({
        rotate(lean, pivot = Offset(cx, s * 0.78f))
    }) {
        // Long back hair layer for Girl
        if (isGirl) {
            drawRoundRect(
                color = hairColor,
                topLeft = Offset(cx - s * 0.24f, s * 0.22f),
                size = Size(s * 0.48f, s * 0.40f),
                cornerRadius = CornerRadius(s * 0.20f),
            )
            // Twin side hair tails swinging gently
            val swing = sin(fast * TAU) * s * (if (isRunning) 0.045f else 0.015f)
            drawOval(
                color = hairColor,
                topLeft = Offset(cx - s * 0.30f + swing * 0.4f, s * 0.29f),
                size = Size(s * 0.12f, s * 0.24f),
            )
            drawOval(
                color = hairColor,
                topLeft = Offset(cx + s * 0.18f + swing * 0.4f, s * 0.29f),
                size = Size(s * 0.12f, s * 0.24f),
            )
        }

        // Legs + sneakers (animated Sit bent knees vs Running stride vs Standing)
        val hipY = s * 0.70f
        if (isSitting) {
            // Cozy seated legs sticking slightly forward with gentle foot tap
            val footTap = sin(fast * TAU) * s * 0.012f
            for (side in intArrayOf(-1, 1)) {
                val lx = cx + side * s * 0.075f
                drawLine(
                    color = pantsColor,
                    start = Offset(lx, hipY),
                    end = Offset(lx + side * s * 0.03f, hipY + s * 0.07f),
                    strokeWidth = s * 0.075f,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = pantsColor,
                    start = Offset(lx + side * s * 0.03f, hipY + s * 0.07f),
                    end = Offset(lx + side * s * 0.085f, hipY + s * 0.11f + footTap * side),
                    strokeWidth = s * 0.068f,
                    cap = StrokeCap.Round,
                )
                drawOval(
                    color = shoeColor,
                    topLeft = Offset(lx + side * s * 0.055f - s * 0.045f, hipY + s * 0.088f + footTap * side),
                    size = Size(s * 0.10f, s * 0.055f),
                )
            }
        } else {
            val strideL = if (isRunning) runWave * s * 0.095f else 0f
            val strideR = if (isRunning) -runWave * s * 0.095f else 0f
            val liftL = if (isRunning) max(0f, -runWave) * s * 0.055f else 0f
            val liftR = if (isRunning) max(0f, runWave) * s * 0.055f else 0f
            drawLine(
                color = pantsColor,
                start = Offset(cx - s * 0.065f, hipY),
                end = Offset(cx - s * 0.075f + strideL, s * 0.84f - liftL),
                strokeWidth = s * 0.075f,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = pantsColor,
                start = Offset(cx + s * 0.065f, hipY),
                end = Offset(cx + s * 0.075f + strideR, s * 0.84f - liftR),
                strokeWidth = s * 0.075f,
                cap = StrokeCap.Round,
            )
            drawOval(
                color = shoeColor,
                topLeft = Offset(cx - s * 0.125f + strideL, s * 0.815f - liftL),
                size = Size(s * 0.105f, s * 0.055f),
            )
            drawOval(
                color = shoeColor,
                topLeft = Offset(cx + s * 0.02f + strideR, s * 0.815f - liftR),
                size = Size(s * 0.105f, s * 0.055f),
            )
            if (isRunning) {
                // Playful sprint dust puffs
                drawCircle(
                    color = skin.eye.copy(alpha = 0.35f),
                    radius = s * 0.028f,
                    center = Offset(cx - s * 0.25f, s * 0.84f),
                )
                drawCircle(
                    color = skin.glow.copy(alpha = 0.28f),
                    radius = s * 0.018f,
                    center = Offset(cx - s * 0.32f, s * 0.80f),
                )
            }
        }

        // Back arm + front arm
        val armLTarget = when {
            isRunning -> Offset(cx - s * 0.24f - runWave * s * 0.07f, s * 0.64f + runWave * s * 0.05f)
            isSitting -> Offset(cx - s * 0.18f, s * 0.69f)
            state == CharacterState.Speaking -> Offset(cx - s * 0.23f, s * 0.56f + breathe * s * 0.03f)
            else -> Offset(cx - s * 0.21f, s * 0.67f + breathe * s * 0.015f)
        }
        val armRTarget = when {
            isWaving -> Offset(cx + s * 0.27f + sin(fast * TAU) * s * 0.05f, s * 0.43f + cos(fast * TAU) * s * 0.03f)
            isRunning -> Offset(cx + s * 0.24f + runWave * s * 0.07f, s * 0.64f - runWave * s * 0.05f)
            isSitting -> Offset(cx + s * 0.18f, s * 0.69f)
            state == CharacterState.Listening -> Offset(cx + s * 0.25f, s * 0.50f)
            state == CharacterState.Speaking -> Offset(cx + s * 0.23f, s * 0.54f - breathe * s * 0.03f)
            else -> Offset(cx + s * 0.21f, s * 0.67f + breathe * s * 0.015f)
        }
        drawLine(skin.secondary, Offset(cx - s * 0.13f, s * 0.54f), armLTarget, strokeWidth = s * 0.068f, cap = StrokeCap.Round)
        drawCircle(skinTone, s * 0.032f, armLTarget)
        drawLine(skin.primary, Offset(cx + s * 0.13f, s * 0.54f), armRTarget, strokeWidth = s * 0.068f, cap = StrokeCap.Round)
        drawCircle(skinTone, s * 0.032f, armRTarget)

        // Hoodie / tunic body
        drawRoundRect(
            brush = Brush.verticalGradient(listOf(skin.primary, skin.secondary), startY = s * 0.50f, endY = s * 0.74f),
            topLeft = Offset(cx - s * (if (isGirl) 0.165f else 0.155f), s * 0.50f),
            size = Size(s * (if (isGirl) 0.33f else 0.31f), s * 0.23f),
            cornerRadius = CornerRadius(s * 0.10f),
        )
        // Collar / hoodie detail
        drawRoundRect(
            color = Color.White.copy(alpha = 0.25f),
            topLeft = Offset(cx - s * 0.08f, s * 0.515f),
            size = Size(s * 0.16f, s * 0.04f),
            cornerRadius = CornerRadius(s * 0.02f),
        )
        drawCircle(skin.eye.copy(alpha = 0.85f), s * 0.022f, Offset(cx, s * 0.615f))

        // Stylized Head
        val headC = Offset(cx, s * 0.345f)
        val headR = s * 0.205f
        drawCircle(color = skinTone, radius = headR, center = headC)
        drawCircle(color = skinTone, radius = s * 0.042f, center = Offset(headC.x - headR * 0.96f, headC.y + s * 0.02f))
        drawCircle(color = skinTone, radius = s * 0.042f, center = Offset(headC.x + headR * 0.96f, headC.y + s * 0.02f))

        // Layered Hair Crown + Bangs
        drawArc(
            color = hairColor,
            startAngle = 185f,
            sweepAngle = 170f,
            useCenter = true,
            topLeft = Offset(headC.x - headR * 1.07f, headC.y - headR * 1.12f),
            size = Size(headR * 2.14f, headR * 1.55f),
        )
        if (isGirl) {
            // Girl bangs + glowing twin ribbons
            drawOval(hairColor, Offset(headC.x - headR * 0.98f, headC.y - headR * 0.82f), Size(headR * 0.95f, headR * 0.58f))
            drawOval(hairColor, Offset(headC.x - headR * 0.05f, headC.y - headR * 0.82f), Size(headR * 1.02f, headR * 0.58f))
            drawCircle(hairHighlight, s * 0.042f, Offset(headC.x - headR * 0.92f, headC.y - headR * 0.45f))
            drawCircle(hairHighlight, s * 0.042f, Offset(headC.x + headR * 0.92f, headC.y - headR * 0.45f))
        } else {
            // Boy playful tousled spikes + headband accent
            val spikePath = Path().apply {
                moveTo(headC.x - headR * 0.95f, headC.y - headR * 0.35f)
                lineTo(headC.x - headR * 0.55f, headC.y - headR * 1.25f)
                lineTo(headC.x - headR * 0.10f, headC.y - headR * 0.85f)
                lineTo(headC.x + headR * 0.25f, headC.y - headR * 1.28f)
                lineTo(headC.x + headR * 0.65f, headC.y - headR * 0.80f)
                lineTo(headC.x + headR * 0.96f, headC.y - headR * 0.35f)
                close()
            }
            drawPath(spikePath, color = hairColor)
            drawArc(
                color = hairHighlight.copy(alpha = 0.85f),
                startAngle = 205f,
                sweepAngle = 130f,
                useCenter = false,
                topLeft = Offset(headC.x - headR * 0.98f, headC.y - headR * 0.88f),
                size = Size(headR * 1.96f, headR * 1.10f),
                style = Stroke(width = s * 0.022f, cap = StrokeCap.Round),
            )
        }

        // Expressive eyes + blush + talking mouth
        drawKawaiiFace(
            s = s * 0.92f,
            cx = headC.x,
            faceY = headC.y + s * 0.035f,
            slow = slow,
            fast = fast,
            blinkCycle = blinkCycle,
            state = state,
            smoothLevel = smoothLevel,
            skin = skin,
            catMouth = false,
        )
    }
}

private fun DrawScope.drawOrbCreature(
    s: Float,
    cx: Float,
    slow: Float,
    fast: Float,
    blinkCycle: Float,
    state: CharacterState,
    smoothLevel: Float,
    walking: Boolean,
    skin: Skin,
) {
    val headC = Offset(cx, s * 0.36f)
    val headR = s * 0.25f
    val breathe = sin(slow * TAU)

    // Feet
    val stride = if (walking) sin(fast * TAU) else 0f
    drawOval(skin.secondary, Offset(cx - s * 0.17f, s * 0.82f - max(0f, stride) * s * 0.04f), Size(s * 0.13f, s * 0.065f))
    drawOval(skin.secondary, Offset(cx + s * 0.04f, s * 0.82f - max(0f, -stride) * s * 0.04f), Size(s * 0.13f, s * 0.065f))

    // Torso
    drawRoundRect(
        brush = Brush.verticalGradient(listOf(skin.primary, skin.secondary), startY = s * 0.56f, endY = s * 0.84f),
        topLeft = Offset(cx - s * 0.18f, s * 0.56f),
        size = Size(s * 0.36f, s * 0.28f),
        cornerRadius = CornerRadius(s * 0.12f),
    )
    drawCircle(skin.eye.copy(alpha = 0.65f + 0.3f * breathe), s * 0.026f, Offset(cx, s * 0.67f))

    // Head + ears
    drawCircle(
        brush = Brush.radialGradient(listOf(skin.primary, skin.secondary), center = Offset(headC.x - headR * 0.3f, headC.y - headR * 0.4f), radius = headR * 1.5f),
        radius = headR,
        center = headC,
    )
    drawCircle(skin.glow, s * 0.03f, Offset(headC.x - headR * 1.02f, headC.y))
    drawCircle(skin.glow, s * 0.03f, Offset(headC.x + headR * 1.02f, headC.y))

    // Visor
    val visorW = headR * 1.55f
    val visorH = headR * 0.95f
    drawRoundRect(
        color = Color(0xFF0B0614).copy(alpha = 0.88f),
        topLeft = Offset(headC.x - visorW / 2f, headC.y - visorH * 0.62f),
        size = Size(visorW, visorH),
        cornerRadius = CornerRadius(visorH * 0.5f),
    )

    val eyeOpen = when {
        state == CharacterState.Sleeping -> 0.08f
        blinkCycle > 0.96f -> 0.1f
        else -> 1f
    }
    val lookX = if (state == CharacterState.Thinking) sin(slow * TAU * 2f) * s * 0.02f else 0f
    val eyeY = headC.y - visorH * 0.12f
    for (side in intArrayOf(-1, 1)) {
        val ex = headC.x + side * s * 0.085f + lookX
        drawOval(skin.eye, Offset(ex - s * 0.025f, eyeY - s * 0.032f * eyeOpen), Size(s * 0.05f, max(s * 0.065f * eyeOpen, s * 0.008f)))
    }

    val my = headC.y + visorH * 0.22f
    val mw = s * 0.05f
    val open = when (state) {
        CharacterState.Speaking -> s * (0.012f + 0.035f * abs(sin(fast * TAU)))
        CharacterState.Listening -> s * (0.012f + 0.04f * smoothLevel)
        else -> 0f
    }
    if (open > s * 0.016f) {
        drawOval(skin.eye, Offset(headC.x - mw / 2f, my - open / 2f), Size(mw, open))
    } else if (state == CharacterState.Idle) {
        drawArc(
            color = skin.eye,
            startAngle = 20f,
            sweepAngle = 140f,
            useCenter = false,
            topLeft = Offset(headC.x - mw, my - mw * 0.9f),
            size = Size(mw * 2f, mw * 1.4f),
            style = Stroke(s * 0.011f, cap = StrokeCap.Round),
        )
    } else {
        drawLine(skin.eye, Offset(headC.x - mw * 0.5f, my), Offset(headC.x + mw * 0.5f, my), strokeWidth = s * 0.011f, cap = StrokeCap.Round)
    }
}

private fun DrawScope.drawKawaiiFace(
    s: Float,
    cx: Float,
    faceY: Float,
    slow: Float,
    fast: Float,
    blinkCycle: Float,
    state: CharacterState,
    smoothLevel: Float,
    skin: Skin,
    catMouth: Boolean,
) {
    val sleeping = state == CharacterState.Sleeping
    val eyeOpen = when {
        sleeping -> 0.1f
        blinkCycle > 0.96f -> 0.12f
        else -> 1f
    }
    val lookX = if (state == CharacterState.Thinking) sin(slow * TAU * 2f) * s * 0.024f else 0f
    val eyeY = faceY - s * 0.04f

    // Blush cheeks
    drawOval(
        color = skin.accent.copy(alpha = 0.45f),
        topLeft = Offset(cx - s * 0.19f, faceY + s * 0.018f),
        size = Size(s * 0.075f, s * 0.04f),
    )
    drawOval(
        color = skin.accent.copy(alpha = 0.45f),
        topLeft = Offset(cx + s * 0.115f, faceY + s * 0.018f),
        size = Size(s * 0.075f, s * 0.04f),
    )

    // Sparkling dark eyes
    val eyeW = s * 0.068f
    val eyeH = s * 0.088f * eyeOpen
    for (side in intArrayOf(-1, 1)) {
        val ex = cx + side * s * 0.095f + lookX
        drawOval(
            color = Color(0xFF0A0614),
            topLeft = Offset(ex - eyeW / 2f, eyeY - eyeH / 2f),
            size = Size(eyeW, max(eyeH, s * 0.01f)),
        )
        if (eyeOpen > 0.5f) {
            drawCircle(
                color = Color.White,
                radius = s * 0.016f,
                center = Offset(ex - eyeW * 0.14f, eyeY - eyeH * 0.16f),
            )
        }
    }

    // Mouth / nose
    val mouthY = faceY + s * 0.045f
    if (catMouth) {
        drawCircle(color = skin.accent.copy(alpha = 0.9f), radius = s * 0.016f, center = Offset(cx, mouthY - s * 0.022f))
    }

    val open = when (state) {
        CharacterState.Speaking -> s * (0.018f + 0.042f * abs(sin(fast * TAU)))
        CharacterState.Listening -> s * (0.018f + 0.044f * smoothLevel)
        else -> 0f
    }

    if (open > s * 0.018f) {
        drawOval(
            color = Color(0xFF0A0614),
            topLeft = Offset(cx - s * 0.038f, mouthY - s * 0.008f),
            size = Size(s * 0.076f, open),
        )
        drawOval(
            color = skin.accent.copy(alpha = 0.85f),
            topLeft = Offset(cx - s * 0.024f, mouthY + open * 0.35f),
            size = Size(s * 0.048f, open * 0.45f),
        )
    } else if (sleeping) {
        drawLine(Color(0xFF0A0614), Offset(cx - s * 0.025f, mouthY), Offset(cx + s * 0.025f, mouthY), strokeWidth = s * 0.012f, cap = StrokeCap.Round)
    } else if (catMouth) {
        val mPath = Path().apply {
            moveTo(cx - s * 0.048f, mouthY - s * 0.004f)
            quadraticTo(cx - s * 0.024f, mouthY + s * 0.028f, cx, mouthY)
            quadraticTo(cx + s * 0.024f, mouthY + s * 0.028f, cx + s * 0.048f, mouthY - s * 0.004f)
        }
        drawPath(mPath, color = Color(0xFF0A0614), style = Stroke(width = s * 0.013f, cap = StrokeCap.Round))
    } else {
        drawArc(
            color = Color(0xFF0A0614),
            startAngle = 15f,
            sweepAngle = 150f,
            useCenter = false,
            topLeft = Offset(cx - s * 0.045f, mouthY - s * 0.02f),
            size = Size(s * 0.09f, s * 0.055f),
            style = Stroke(width = s * 0.013f, cap = StrokeCap.Round),
        )
    }
}
