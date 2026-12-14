package com.whisperflow.ai.feature.floating

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whisperflow.ai.core.design.Skin
import com.whisperflow.ai.core.design.Skins
import com.whisperflow.ai.core.design.WfBlue
import com.whisperflow.ai.core.design.WfViolet
import com.whisperflow.ai.core.design.WhisperFlowTheme
import com.whisperflow.ai.model.CharacterState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private data class HalfWheelTool(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val tint: Color,
    val highlight: Boolean = false,
    val active: Boolean = false,
    val onClick: () -> Unit,
)

private fun normalizeSignedDeg(angle: Float): Float {
    var a = angle % 360f
    if (a > 180f) a -= 360f
    if (a < -180f) a += 360f
    return a
}

/**
 * Rotatable half-circle floating control dock hugging the active character edge.
 * Dragging along the semi-circle spins additional tools smoothly into view without
 * covering the whole screen.
 */
@Composable
fun RadialControlRing(
    isSignedIn: Boolean = true,
    hasAccessibilityFeatures: Boolean = true,
    voiceRepliesEnabled: Boolean = true,
    roamingEnabled: Boolean = true,
    useGroqWhisper: Boolean = true,
    anchoredRightEdge: Boolean = true,
    characterEntry: CharacterEntry = CharacterManifestLoader.defaultEntry,
    skin: Skin = Skins.get(1),
    onTalk: () -> Unit = {},
    onDictate: () -> Unit,
    onBullets: () -> Unit = {},
    onRewrite: () -> Unit,
    onTranslate: () -> Unit = {},
    onSummarize: () -> Unit = {},
    onScreenAi: () -> Unit = {},
    onCommand: () -> Unit,
    onToggleVoiceReplies: () -> Unit = {},
    onToggleRoam: () -> Unit = {},
    onToggleSpeechEngine: () -> Unit = {},
    onMinimize: () -> Unit = {},
    onOpenApp: () -> Unit,
    onDismiss: () -> Unit,
) {
    WhisperFlowTheme {
        var appeared by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { appeared = true }

        val popScale by animateFloatAsState(
            targetValue = if (appeared) 1f else 0.78f,
            animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow),
            label = "halfWheelPop",
        )
        val popAlpha by animateFloatAsState(
            targetValue = if (appeared) 1f else 0f,
            animationSpec = tween(170, easing = FastOutSlowInEasing),
            label = "halfWheelAlpha",
        )

        var spinOffsetDeg by remember { mutableFloatStateOf(0f) }

        val tools = listOf(
            HalfWheelTool("talk", "Talk", Icons.Filled.Call, WfViolet, highlight = true, onClick = onTalk),
            HalfWheelTool("dictate", "Dictate", Icons.Filled.Edit, WfBlue, highlight = true, onClick = onDictate),
            HalfWheelTool("control", "Control", Icons.Filled.Build, Color(0xFFF472B6), onClick = onCommand),
            HalfWheelTool("polish", "Polish", Icons.Filled.Refresh, skin.primary, onClick = onRewrite),
            HalfWheelTool("voice", if (voiceRepliesEnabled) "Voice" else "Muted", Icons.Filled.PlayArrow, Color(0xFF34D399), active = voiceRepliesEnabled, onClick = onToggleVoiceReplies),
            HalfWheelTool("engine", if (useGroqWhisper) "Groq" else "Device", Icons.Filled.Refresh, Color(0xFF38BDF8), active = useGroqWhisper, onClick = onToggleSpeechEngine),
            HalfWheelTool("studio", "App", Icons.Filled.Settings, skin.glow, onClick = onOpenApp),
            HalfWheelTool("tuck", "Hide", Icons.Filled.KeyboardArrowDown, Color(0xFFCBD5E1), onClick = onMinimize),
        )

        val density = LocalDensity.current
        val boxW = 224.dp
        val boxH = 292.dp
        val arcRadiusPx = with(density) { 108.dp.toPx() }
        val backdropRadiusPx = with(density) { 148.dp.toPx() }
        val nodeSizeDp = 50.dp
        val nodeSizePx = with(density) { nodeSizeDp.toPx() }
        val hubSizeDp = 74.dp
        val hubSizePx = with(density) { hubSizeDp.toPx() }

        // If docked on the right screen edge, open half-circle toward the left (centerDeg = 180).
        // If docked on the left screen edge, open half-circle toward the right (centerDeg = 0).
        val midArcDeg = if (anchoredRightEdge) 180f else 0f
        val startSweepDeg = if (anchoredRightEdge) 90f else -90f
        val stepDeg = 38f

        Box(
            modifier = Modifier
                .fillMaxSize()
                .scale(popScale)
                .alpha(popAlpha)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(width = boxW, height = boxH)
                    .pointerInput(anchoredRightEdge) {
                        val hubCenter = Offset(
                            x = if (anchoredRightEdge) size.width - hubSizePx / 2f - 6f else hubSizePx / 2f + 6f,
                            y = size.height / 2f,
                        )
                        detectDragGestures { change, _ ->
                            val prev = change.previousPosition - hubCenter
                            val curr = change.position - hubCenter
                            if (prev.getDistance() > 20f && curr.getDistance() > 20f) {
                                val aPrev = (atan2(prev.y, prev.x) * 180f / PI.toFloat())
                                val aCurr = (atan2(curr.y, curr.x) * 180f / PI.toFloat())
                                val delta = normalizeSignedDeg(aCurr - aPrev)
                                spinOffsetDeg = (spinOffsetDeg + delta) % (tools.size * stepDeg)
                                change.consume()
                            }
                        }
                    },
            ) {
                val widthPx = with(density) { boxW.toPx() }
                val heightPx = with(density) { boxH.toPx() }
                val hubCenterX = if (anchoredRightEdge) widthPx - hubSizePx / 2f - 6f else hubSizePx / 2f + 6f
                val hubCenterY = heightPx / 2f
                val hubCenter = Offset(hubCenterX, hubCenterY)

                Canvas(modifier = Modifier.fillMaxSize()) {
                    val sectorRectTopLeft = Offset(hubCenter.x - backdropRadiusPx, hubCenter.y - backdropRadiusPx)
                    val sectorRectSize = Size(backdropRadiusPx * 2f, backdropRadiusPx * 2f)

                    // Semi-circle translucent glass backdrop curving only to one side
                    val arcPath = Path().apply {
                        moveTo(hubCenter.x, hubCenter.y)
                        arcTo(
                            rect = androidx.compose.ui.geometry.Rect(sectorRectTopLeft, sectorRectSize),
                            startAngleDegrees = startSweepDeg,
                            sweepAngleDegrees = 180f,
                            forceMoveTo = false,
                        )
                        close()
                    }
                    drawPath(
                        path = arcPath,
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xF218102C),
                                Color(0xE8130B24),
                                Color(0xBD090514),
                            ),
                            center = hubCenter,
                            radius = backdropRadiusPx,
                        ),
                    )

                    // Glowing semi-circle outer rim + subtle rotary tick track
                    drawArc(
                        brush = Brush.linearGradient(listOf(skin.primary.copy(alpha = 0.85f), WfBlue.copy(alpha = 0.8f))),
                        startAngle = startSweepDeg,
                        sweepAngle = 180f,
                        useCenter = false,
                        topLeft = sectorRectTopLeft,
                        size = sectorRectSize,
                        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
                    )
                    drawArc(
                        color = Color(0x36FFFFFF),
                        startAngle = startSweepDeg + 10f,
                        sweepAngle = 160f,
                        useCenter = false,
                        topLeft = Offset(hubCenter.x - arcRadiusPx, hubCenter.y - arcRadiusPx),
                        size = Size(arcRadiusPx * 2f, arcRadiusPx * 2f),
                        style = Stroke(width = 1.dp.toPx()),
                    )
                }

                // Distribute tools along a 304-deg virtual ring; show those passing through the ~176-deg half-circle
                val totalSpan = tools.size * stepDeg
                tools.forEachIndexed { index, tool ->
                    // Position centered around 0 offset relative to midArcDeg (-2..+2 for first 5 tools)
                    val centeredIdx = index - 2
                    val rawOffset = centeredIdx * stepDeg + spinOffsetDeg
                    var relAngle = rawOffset % totalSpan
                    if (relAngle > totalSpan / 2f) relAngle -= totalSpan
                    if (relAngle < -totalSpan / 2f) relAngle += totalSpan

                    val absRel = abs(relAngle)
                    if (absRel <= 86f) {
                        val visibility = (1f - ((absRel - 68f).coerceAtLeast(0f) / 18f)).coerceIn(0f, 1f)
                        val worldDeg = midArcDeg + relAngle
                        val rad = (worldDeg * PI / 180.0).toFloat()
                        val nx = hubCenterX + arcRadiusPx * cos(rad) - nodeSizePx / 2f
                        val ny = hubCenterY + arcRadiusPx * sin(rad) - nodeSizePx / 2f
                        val nodeScale = (0.86f + 0.14f * (1f - (absRel / 90f))).coerceIn(0.84f, 1f)

                        HalfCircleToolButton(
                            tool = tool,
                            modifier = Modifier
                                .offset { IntOffset(nx.roundToInt(), ny.roundToInt()) }
                                .size(nodeSizeDp)
                                .scale(nodeScale)
                                .alpha(visibility),
                        )
                    }
                }

                // Anchored Character Hub on the outer edge of the half-circle (tap = close)
                Column(
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                (hubCenterX - hubSizePx / 2f).roundToInt(),
                                (hubCenterY - hubSizePx / 2f).roundToInt(),
                            )
                        }
                        .size(hubSizeDp)
                        .clip(CircleShape)
                        .background(Brush.radialGradient(listOf(Color(0xF51D1238), Color(0xF50B0614))))
                        .border(1.5.dp, skin.primary.copy(alpha = 0.85f), CircleShape)
                        .clickable { onDismiss() }
                        .padding(3.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(Modifier.size(44.dp)) {
                        CharacterView(
                            state = CharacterState.Idle,
                            level = 0f,
                            walking = false,
                            skin = skin,
                            use3d = false,
                            characterEntry = characterEntry,
                            activity = CharacterActivity.WAVE,
                        )
                    }
                    Text(
                        text = "Spin ↻",
                        color = Color(0xFFD8D0F0),
                        fontSize = 8.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun HalfCircleToolButton(
    tool: HalfWheelTool,
    modifier: Modifier = Modifier,
) {
    val bgBrush = when {
        tool.highlight -> Brush.linearGradient(listOf(tool.tint, tool.tint.copy(alpha = 0.72f)))
        tool.active -> Brush.linearGradient(listOf(Color(0xD9271A4B), Color(0xD91A1134)))
        else -> Brush.linearGradient(listOf(Color(0xD9160E2B), Color(0xD90E081D)))
    }
    val borderColor = when {
        tool.highlight -> Color.White.copy(alpha = 0.55f)
        tool.active -> tool.tint
        else -> tool.tint.copy(alpha = 0.55f)
    }

    Column(
        modifier = modifier
            .clip(CircleShape)
            .background(bgBrush)
            .border(1.2.dp, borderColor, CircleShape)
            .clickable { tool.onClick() }
            .padding(2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = tool.icon,
            contentDescription = tool.label,
            tint = if (tool.highlight) Color.White else tool.tint,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = tool.label,
            color = Color.White,
            fontSize = 8.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Clip,
        )
    }
}
