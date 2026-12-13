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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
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
 * Preserves the exact [state], [level], [walking], and [skin] inputs while switching between
 * Google Filament 3D GLB rendering and the lightweight Compose Canvas 2D renderer (with
 * automatic fallback to 2D if Filament initialization or GLB loading fails).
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
    onFallbackTo2d: (String) -> Unit = {},
) {
    val resolvedEntry = remember(characterEntry) {
        characterEntry ?: CharacterManifestLoader.defaultEntry
    }
    var filamentFailed by remember(resolvedEntry.file) { mutableStateOf(false) }

    if (use3d && !filamentFailed) {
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
 * Procedurally animated character (2D fallback). Drawn on a Compose Canvas so it is cheap enough
 * for an always-on overlay and requires zero GLES/GPU native assets.
 */
@Composable
private fun Character2dCanvas(
    state: CharacterState,
    level: Float,
    walking: Boolean,
    skin: Skin,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "character")
    val slow by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3200, easing = LinearEasing)), label = "slow"
    )
    val fast by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(700, easing = LinearEasing)), label = "fast"
    )
    val blinkCycle by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(4500, easing = LinearEasing)), label = "blink"
    )
    val smoothLevel by animateFloatAsState(level, tween(90), label = "level")
    val sleeping = state == CharacterState.Sleeping
    val scaleAnim by animateFloatAsState(if (sleeping) 0.72f else 1f, tween(400), label = "scale")
    val dim by animateFloatAsState(if (sleeping) 0.7f else 1f, tween(400), label = "dim")

    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize().graphicsLayer { alpha = dim }) {
            val s = size.minDimension
            val cx = size.width / 2f
            val breathe = sin(slow * TAU)
            val hop = if (walking) abs(sin(fast * PI.toFloat())) * s * 0.05f else 0f
            val bob = breathe * s * (if (sleeping) 0.008f else 0.014f) - hop

            withTransform({ scale(scaleAnim, scaleAnim, Offset(cx, s * 0.88f)) }) {
                val headC = Offset(cx, s * 0.36f + bob)
                val headR = s * 0.25f

                // Halo
                val haloR = s * 0.46f * (1f + if (state == CharacterState.Listening) smoothLevel * 0.25f else 0.03f * breathe)
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(skin.glow.copy(alpha = 0.55f), Color.Transparent),
                        center = Offset(cx, s * 0.5f), radius = haloR
                    ),
                    radius = haloR, center = Offset(cx, s * 0.5f)
                )

                // Listening rings
                if (state == CharacterState.Listening) {
                    for (i in 0..1) {
                        val p = (fast + i * 0.5f) % 1f
                        drawCircle(
                            color = skin.eye.copy(alpha = (1f - p) * 0.55f),
                            radius = headR * 1.15f + p * s * 0.16f * (0.5f + smoothLevel),
                            center = headC, style = Stroke(s * 0.012f)
                        )
                    }
                }

                // Feet
                val stride = if (walking) sin(fast * TAU) else 0f
                val liftL = max(0f, stride) * s * 0.04f
                val liftR = max(0f, -stride) * s * 0.04f
                val footW = s * 0.13f
                val footH = s * 0.065f
                drawOval(skin.secondary, Offset(cx - s * 0.17f, s * 0.86f - liftL), Size(footW, footH))
                drawOval(skin.secondary, Offset(cx + s * 0.04f, s * 0.86f - liftR), Size(footW, footH))

                // Torso
                val torsoTop = s * 0.58f + bob * 0.5f
                val torsoW = s * 0.36f
                val torsoH = s * 0.30f
                drawRoundRect(
                    brush = Brush.verticalGradient(listOf(skin.primary, skin.secondary), startY = torsoTop, endY = torsoTop + torsoH),
                    topLeft = Offset(cx - torsoW / 2f, torsoTop),
                    size = Size(torsoW, torsoH),
                    cornerRadius = CornerRadius(s * 0.12f)
                )
                val chestGlow = 0.6f + 0.4f * (if (state == CharacterState.Thinking) sin(fast * TAU) else breathe)
                drawCircle(skin.eye.copy(alpha = chestGlow), s * 0.028f, Offset(cx, torsoTop + torsoH * 0.38f))

                // Head
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(skin.primary, skin.secondary),
                        center = Offset(headC.x - headR * 0.3f, headC.y - headR * 0.4f), radius = headR * 1.5f
                    ),
                    radius = headR, center = headC
                )
                // Ears
                drawCircle(skin.glow, s * 0.03f, Offset(headC.x - headR * 1.02f, headC.y))
                drawCircle(skin.glow, s * 0.03f, Offset(headC.x + headR * 1.02f, headC.y))

                // Visor
                val visorW = headR * 1.55f
                val visorH = headR * 0.95f
                drawRoundRect(
                    color = Color(0xFF0B0614).copy(alpha = 0.88f),
                    topLeft = Offset(headC.x - visorW / 2f, headC.y - visorH * 0.62f),
                    size = Size(visorW, visorH),
                    cornerRadius = CornerRadius(visorH * 0.5f)
                )

                // Eyes
                val eyeOpen = when {
                    sleeping -> 0.08f
                    blinkCycle > 0.96f -> 0.1f
                    else -> 1f
                }
                val lookX = if (state == CharacterState.Thinking) sin(slow * TAU * 2f) * s * 0.02f else 0f
                val eyeW = s * 0.05f
                val eyeH = s * 0.065f * eyeOpen
                val eyeY = headC.y - visorH * 0.12f
                for (side in intArrayOf(-1, 1)) {
                    val ex = headC.x + side * s * 0.085f + lookX
                    drawOval(skin.eye, Offset(ex - eyeW / 2f, eyeY - eyeH / 2f), Size(eyeW, max(eyeH, s * 0.008f)))
                }

                // Mouth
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
                        color = skin.eye, startAngle = 20f, sweepAngle = 140f, useCenter = false,
                        topLeft = Offset(headC.x - mw, my - mw * 0.9f), size = Size(mw * 2f, mw * 1.4f),
                        style = Stroke(s * 0.011f, cap = StrokeCap.Round)
                    )
                } else {
                    drawLine(
                        skin.eye, Offset(headC.x - mw * 0.5f, my), Offset(headC.x + mw * 0.5f, my),
                        strokeWidth = s * 0.011f, cap = StrokeCap.Round
                    )
                }

                // Thinking: orbiting dots
                if (state == CharacterState.Thinking) {
                    for (i in 0..2) {
                        val a = slow * TAU * 2f + i * TAU / 3f
                        drawCircle(
                            skin.eye, s * 0.022f,
                            Offset(headC.x + cos(a) * headR * 1.35f, headC.y - headR * 0.2f + sin(a) * headR * 0.55f - headR * 0.55f)
                        )
                    }
                }
            }
        }

        // Visible privacy badge whenever the microphone is actively listening
        if (state == CharacterState.Listening) {
            ListeningMicBadge(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(2.dp),
            )
        }
    }
}
