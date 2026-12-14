package com.whisperflow.ai.feature.floating

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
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
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private data class RadialToolNode(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val accent: Color,
    val active: Boolean? = null,
    val highlight: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * Circular radial tool wheel centered around the floating creature avatar.
 * Replaces rectangular stacked overlays with a single ergonomic round ring menu.
 */
@Composable
fun RadialControlRing(
    isSignedIn: Boolean = true,
    hasAccessibilityFeatures: Boolean = true,
    voiceRepliesEnabled: Boolean = true,
    roamingEnabled: Boolean = true,
    useGroqWhisper: Boolean = true,
    characterEntry: CharacterEntry = CharacterManifestLoader.defaultEntry,
    skin: Skin = Skins.get(1),
    onTalk: () -> Unit = {},
    onDictate: () -> Unit,
    onBullets: () -> Unit = {},
    onRewrite: () -> Unit,
    onTranslate: () -> Unit,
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
        var showingMore by remember { mutableStateOf(false) }
        var appeared by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { appeared = true }

        val popScale by animateFloatAsState(
            targetValue = if (appeared) 1f else 0.72f,
            animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMediumLow),
            label = "wheelPop",
        )
        val popAlpha by animateFloatAsState(
            targetValue = if (appeared) 1f else 0f,
            animationSpec = tween(180, easing = FastOutSlowInEasing),
            label = "wheelAlpha",
        )

        val primaryNodes = listOf(
            RadialToolNode("talk", "Talk", Icons.Filled.Call, WfViolet, highlight = true, onClick = onTalk),
            RadialToolNode("dictate", "Dictate", Icons.Filled.Edit, WfBlue, highlight = true, onClick = onDictate),
            RadialToolNode("bullets", "Bullets", Icons.AutoMirrored.Filled.List, skin.primary, onClick = onBullets),
            RadialToolNode("control", "Control", Icons.Filled.Build, Color(0xFFF472B6), onClick = onCommand),
            RadialToolNode("translate", "Translate", Icons.Filled.Share, Color(0xFF22D3EE), onClick = onTranslate),
            RadialToolNode("voice", if (voiceRepliesEnabled) "TTS On" else "TTS Off", Icons.Filled.PlayArrow, Color(0xFF34D399), active = voiceRepliesEnabled, onClick = onToggleVoiceReplies),
            RadialToolNode("tuck", "Tuck", Icons.Filled.KeyboardArrowDown, Color(0xFFCBD5E1), onClick = onMinimize),
            RadialToolNode("more", "Tools", Icons.Filled.MoreVert, skin.glow, onClick = { showingMore = true }),
        )

        val secondaryNodes = listOf(
            RadialToolNode("rewrite", "Rewrite", Icons.Filled.Refresh, skin.primary, onClick = onRewrite),
            RadialToolNode("summarize", "Summary", Icons.AutoMirrored.Filled.List, WfBlue, onClick = onSummarize),
            RadialToolNode("roam", if (roamingEnabled) "Roam On" else "Roam Off", Icons.Filled.Star, Color(0xFFFBBF24), active = roamingEnabled, onClick = onToggleRoam),
            RadialToolNode(
                "engine",
                if (useGroqWhisper) "Groq" else "Device",
                Icons.Filled.Refresh,
                Color(0xFF38BDF8),
                active = useGroqWhisper,
                onClick = onToggleSpeechEngine,
            ),
            RadialToolNode("studio", "Studio", Icons.Filled.Settings, skin.primary, onClick = onOpenApp),
            RadialToolNode("back", "Back", Icons.Filled.Close, Color(0xFFC4B5FD), onClick = { showingMore = false }),
        )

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
                    .size(282.dp)
                    .clip(CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                val density = LocalDensity.current
                val ringRadiusPx = with(density) { 98.dp.toPx() }

                // Holographic circular glass ring backdrop
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xEE120A24),
                                Color(0xE81A1034),
                                Color(0xB8090514),
                            ),
                            center = center,
                            radius = size.minDimension / 2f,
                        ),
                        radius = size.minDimension / 2f - 4f,
                        center = center,
                    )
                    drawCircle(
                        brush = Brush.linearGradient(
                            listOf(skin.glow.copy(alpha = 0.72f), WfBlue.copy(alpha = 0.6f))
                        ),
                        radius = size.minDimension / 2f - 5f,
                        center = center,
                        style = Stroke(width = 2.5f),
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = 0.10f),
                        radius = ringRadiusPx,
                        center = center,
                        style = Stroke(width = 2f),
                    )
                }

                // Active ring page (Main or Tools)
                AnimatedContent(
                    targetState = showingMore,
                    transitionSpec = {
                        fadeIn(tween(150)) togetherWith fadeOut(tween(120))
                    },
                    label = "radialPage",
                ) { isMorePage ->
                    val items = if (isMorePage) secondaryNodes else primaryNodes
                    val startAngleDeg = -90.0
                    val stepDeg = 360.0 / items.size

                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        items.forEachIndexed { idx, node ->
                            val rad = (startAngleDeg + idx * stepDeg) * PI / 180.0
                            val dx = (cos(rad) * ringRadiusPx).roundToInt()
                            val dy = (sin(rad) * ringRadiusPx).roundToInt()
                            RadialNodeButton(
                                node = node,
                                modifier = Modifier.offset { IntOffset(dx, dy) },
                            )
                        }
                    }
                }

                // Center creature hub (taps close the ring cleanly)
                Column(
                    modifier = Modifier
                        .size(84.dp)
                        .clip(CircleShape)
                        .background(Brush.radialGradient(listOf(Color(0xF51A1033), Color(0xF50B0614))))
                        .border(1.5.dp, skin.primary.copy(alpha = 0.78f), CircleShape)
                        .clickable { onDismiss() }
                        .padding(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(Modifier.size(46.dp)) {
                        CharacterView(
                            state = CharacterState.Idle,
                            level = 0f,
                            walking = false,
                            skin = skin,
                            use3d = false,
                            characterEntry = characterEntry,
                        )
                    }
                    Text(
                        text = "Close",
                        color = Color(0xFFD8D0F0),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun RadialNodeButton(
    node: RadialToolNode,
    modifier: Modifier = Modifier,
) {
    val bgBrush = when {
        node.highlight -> Brush.linearGradient(
            listOf(node.accent.copy(alpha = 0.92f), node.accent.copy(alpha = 0.64f))
        )
        node.active == true -> Brush.linearGradient(
            listOf(Color(0x5522D3EE), Color(0x4434D399))
        )
        else -> Brush.linearGradient(
            listOf(Color(0xE01A1132), Color(0xE0110B20))
        )
    }

    val borderColor = when {
        node.highlight -> Color.White.copy(alpha = 0.55f)
        node.active == true -> Color(0xFF34D399)
        node.active == false -> Color(0x44FFFFFF)
        else -> node.accent.copy(alpha = 0.65f)
    }

    Column(
        modifier = modifier
            .size(58.dp)
            .clip(CircleShape)
            .background(bgBrush)
            .border(1.2.dp, borderColor, CircleShape)
            .clickable(onClick = node.onClick)
            .padding(horizontal = 3.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = node.icon,
            contentDescription = node.label,
            tint = if (node.highlight && node.accent == WfBlue) Color(0xFF071124) else Color.White,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = node.label,
            fontSize = 9.sp,
            lineHeight = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (node.highlight && node.accent == WfBlue) Color(0xFF071124) else Color.White,
            maxLines = 1,
            overflow = TextOverflow.Clip,
        )
    }
}
