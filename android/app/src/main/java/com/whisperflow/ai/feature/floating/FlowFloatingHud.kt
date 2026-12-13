package com.whisperflow.ai.feature.floating

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whisperflow.ai.core.design.Skin
import com.whisperflow.ai.core.design.WfBlue
import com.whisperflow.ai.core.design.WfViolet
import com.whisperflow.ai.core.design.WhisperFlowTheme
import com.whisperflow.ai.model.CharacterState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

private val HUD_TAU = (2 * PI).toFloat()

enum class FlowStatus {
    Idle,
    Listening,
    Transcribing,
    Done,
    Error,
}

/**
 * Sleek Flow floating capsule shown over any app.
 */
@Composable
fun FlowFloatingPill(
    state: CharacterState,
    flowStatus: FlowStatus = FlowStatus.Idle,
    level: Float,
    walking: Boolean,
    skin: Skin,
    use3d: Boolean,
    characterEntry: CharacterEntry?,
    screenOff: Boolean,
    aiReady: Boolean,
    opacity: Float = 0.95f,
    minimized: Boolean = false,
    onFallbackTo2d: (String) -> Unit,
) {
    WhisperFlowTheme {
        val effectiveAlpha = if (
            flowStatus == FlowStatus.Listening ||
            flowStatus == FlowStatus.Transcribing ||
            flowStatus == FlowStatus.Error ||
            state == CharacterState.Listening ||
            state == CharacterState.Speaking
        ) 1f else opacity.coerceIn(0.35f, 1f)

        if (minimized) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(effectiveAlpha)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Brush.linearGradient(listOf(Color(0xEB0B0614), Color(0xEB1A0B33))))
                    .border(1.5.dp, Brush.linearGradient(listOf(WfViolet, WfBlue)), RoundedCornerShape(999.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text("✦", color = WfBlue, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
            return@WhisperFlowTheme
        }
        val transition = rememberInfiniteTransition(label = "flowPill")
        val pulse by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)),
            label = "pillPulse",
        )
        val listeningWave = 0.45f + 0.55f * abs(sin(pulse * HUD_TAU))

        val borderBrush = when {
            flowStatus == FlowStatus.Error -> Brush.linearGradient(listOf(Color(0xFFFF6B8A), Color(0xFFFB7185)))
            flowStatus == FlowStatus.Done -> Brush.linearGradient(listOf(Color(0xFF34D399), WfBlue))
            flowStatus == FlowStatus.Transcribing || state == CharacterState.Thinking ->
                Brush.linearGradient(listOf(WfViolet, WfBlue))
            flowStatus == FlowStatus.Listening || state == CharacterState.Listening ->
                Brush.linearGradient(listOf(WfBlue.copy(alpha = 0.95f), Color(0xFFFF4D6D).copy(alpha = listeningWave)))
            state == CharacterState.Speaking -> Brush.linearGradient(listOf(WfBlue, Color(0xFF34D399)))
            else -> Brush.linearGradient(listOf(Color(0x88A78BFA), Color(0x5538BDF8)))
        }

        val bgBrush = when {
            flowStatus == FlowStatus.Error -> Brush.linearGradient(listOf(Color(0xF5280B18), Color(0xF51B0B24)))
            flowStatus == FlowStatus.Done -> Brush.linearGradient(listOf(Color(0xF50B241E), Color(0xF5111B33)))
            flowStatus == FlowStatus.Listening || state == CharacterState.Listening ->
                Brush.linearGradient(listOf(Color(0xF5111B33), Color(0xF5240E38)))
            flowStatus == FlowStatus.Transcribing || state == CharacterState.Thinking ->
                Brush.linearGradient(listOf(Color(0xF5180E30), Color(0xF5121B36)))
            else -> Brush.linearGradient(listOf(Color(0xEB0B0614), Color(0xEB1A0B33)))
        }

        val primaryLabel = when {
            flowStatus == FlowStatus.Error -> "Error"
            flowStatus == FlowStatus.Done -> "Done ✓"
            flowStatus == FlowStatus.Transcribing -> "Transcribing"
            state == CharacterState.Listening -> "Listening"
            state == CharacterState.Thinking -> "AI Polish"
            state == CharacterState.Speaking -> "Speaking"
            else -> "Flow"
        }

        val secondaryLabel = when {
            flowStatus == FlowStatus.Error -> "Tap to retry"
            flowStatus == FlowStatus.Done -> "Text ready"
            flowStatus == FlowStatus.Transcribing -> "Whisper AI…"
            state == CharacterState.Listening -> "Tap to stop"
            state == CharacterState.Thinking -> "Refining…"
            state == CharacterState.Speaking -> "Tap to stop"
            state == CharacterState.Sleeping -> "Tap to wake"
            aiReady -> "Tap to speak · AI"
            else -> "Tap to speak"
        }

        val shape = RoundedCornerShape(999.dp)
        Row(
            modifier = Modifier
                .fillMaxSize()
                .alpha(effectiveAlpha)
                .clip(shape)
                .background(bgBrush)
                .border(1.5.dp, borderBrush, shape)
                .padding(start = 6.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color(0x28FFFFFF))
            ) {
                CharacterView(
                    state = state,
                    level = level,
                    walking = walking,
                    skin = skin,
                    use3d = use3d,
                    characterEntry = characterEntry,
                    screenOff = screenOff,
                    onFallbackTo2d = onFallbackTo2d,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            Spacer(Modifier.width(8.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = primaryLabel,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                    if (aiReady || state == CharacterState.Listening || flowStatus == FlowStatus.Error || flowStatus == FlowStatus.Done) {
                        Spacer(Modifier.width(5.dp))
                        Box(
                            Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        flowStatus == FlowStatus.Error -> Color(0xFFFF6B8A)
                                        flowStatus == FlowStatus.Done -> Color(0xFF34D399)
                                        state == CharacterState.Listening -> Color(0xFFFF4D6D).copy(alpha = listeningWave)
                                        aiReady -> Color(0xFF34D399)
                                        else -> WfBlue
                                    }
                                )
                        )
                    }
                }
                Text(
                    text = secondaryLabel,
                    color = when {
                        flowStatus == FlowStatus.Error -> Color(0xFFFFA5B8)
                        flowStatus == FlowStatus.Done -> Color(0xFF6EE7B7)
                        state == CharacterState.Listening -> WfBlue
                        else -> Color(0xFFB8A9D9)
                    },
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Box(
                Modifier
                    .width(1.dp)
                    .height(22.dp)
                    .background(Color(0x33FFFFFF))
            )
            Box(
                modifier = Modifier.size(30.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = "Quick actions",
                    tint = Color(0xFFDCD3F5),
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

/**
 * Real-time non-focusable glass transcript HUD displayed while recording,
 * transcribing with Groq Whisper, AI polishing, or reporting errors.
 */
@Composable
fun LiveTranscriptPill(
    state: CharacterState,
    flowStatus: FlowStatus = FlowStatus.Idle,
    partialText: String,
    stageMessage: String,
    languageLabel: String,
    level: Float,
    aiReady: Boolean,
) {
    WhisperFlowTheme {
        val transition = rememberInfiniteTransition(label = "liveEq")
        val phase by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(750, easing = LinearEasing)),
            label = "eqPhase",
        )

        val borderBrush = when (flowStatus) {
            FlowStatus.Error -> Brush.linearGradient(listOf(Color(0xFFFF6B8A), Color(0xFFFB7185)))
            FlowStatus.Done -> Brush.linearGradient(listOf(Color(0xFF34D399), WfBlue))
            else -> Brush.linearGradient(listOf(WfBlue.copy(alpha = 0.7f), WfViolet.copy(alpha = 0.7f)))
        }

        val shape = RoundedCornerShape(18.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(Brush.linearGradient(listOf(Color(0xF20D0819), Color(0xF21B1136))))
                .border(1.dp, borderBrush, shape)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    if (flowStatus == FlowStatus.Listening || flowStatus == FlowStatus.Transcribing || state == CharacterState.Listening || state == CharacterState.Thinking) {
                        val baseAmp = if (state == CharacterState.Listening) level.coerceIn(0.15f, 1f) else 0.35f
                        listOf(0.0f, 0.22f, 0.44f, 0.66f, 0.88f).forEach { offset ->
                            val wave = abs(sin((phase + offset) * HUD_TAU))
                            val barH = (6f + 12f * baseAmp * wave).dp
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(barH)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (state == CharacterState.Thinking) WfViolet else WfBlue)
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        text = stageMessage,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = when (flowStatus) {
                            FlowStatus.Error -> Color(0xFFFF8FA3)
                            FlowStatus.Done -> Color(0xFF6EE7B7)
                            FlowStatus.Transcribing -> Color(0xFFC4B5FD)
                            else -> WfBlue
                        },
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (aiReady) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color(0x2834D399))
                                .border(1.dp, Color(0x6634D399), RoundedCornerShape(999.dp))
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text("Groq + AI", fontSize = 9.sp, color = Color(0xFF6EE7B7), fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0x26FFFFFF))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(languageLabel, fontSize = 9.sp, color = Color(0xFFE9E2FF))
                    }
                }
            }

            Text(
                text = partialText.ifBlank {
                    when {
                        flowStatus == FlowStatus.Transcribing -> "Uploading 16 kHz audio & polishing…"
                        state == CharacterState.Thinking -> "Improving clarity, punctuation & tone…"
                        else -> "Speak naturally — release or tap to transcribe…"
                    }
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (partialText.isBlank()) Color(0xFF9F91C7) else Color.White,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Compact floating voice-conversation ("Talk mode") bubble displayed beside the avatar
 * while listening, streaming AI replies, and speaking via Text-to-Speech.
 */
@Composable
fun TalkReplyBubble(
    userPrompt: String,
    replyText: String,
    statusMessage: String,
    isListening: Boolean,
    isThinking: Boolean,
    isSpeaking: Boolean,
    handsFreeEnabled: Boolean,
    onSpeakAgain: () -> Unit,
    onStopVoice: () -> Unit,
    onToggleHandsFree: () -> Unit,
    onCloseTalk: () -> Unit,
) {
    WhisperFlowTheme {
        val shape = RoundedCornerShape(20.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(Brush.linearGradient(listOf(Color(0xF5110920), Color(0xF51F123A))))
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        if (isListening && handsFreeEnabled) listOf(Color(0xFFFF4D6D), WfBlue)
                        else listOf(WfViolet.copy(alpha = 0.8f), WfBlue.copy(alpha = 0.7f))
                    ),
                    shape = shape,
                )
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "Flowba Talk",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    if (handsFreeEnabled) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (isListening) Color(0x44FF4D6D) else Color(0x2838BDF8))
                                .border(1.dp, if (isListening) Color(0xFFFF4D6D) else WfBlue, RoundedCornerShape(999.dp))
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = if (isListening) "MIC ON · Hands-free" else "Hands-free",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                            )
                        }
                    }
                }
                IconButton(onClick = onCloseTalk, modifier = Modifier.size(26.dp)) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "Exit Talk mode",
                        tint = Color(0xFFB8A9D9),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            if (userPrompt.isNotBlank()) {
                Text(
                    text = "You: $userPrompt",
                    style = MaterialTheme.typography.labelSmall,
                    color = WfBlue,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 42.dp, max = 140.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0x660B0614))
                    .border(1.dp, Color(0x24FFFFFF), RoundedCornerShape(12.dp))
                    .padding(10.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = replyText.ifBlank {
                        when {
                            isListening -> "Listening… speak naturally"
                            isThinking -> "Flowba is thinking…"
                            else -> "Hold the avatar to talk 1-to-1 with Flowba."
                        }
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (replyText.isBlank()) Color(0xFFB8A9D9) else Color.White,
                )
            }

            if (statusMessage.isNotBlank()) {
                Text(
                    text = statusMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFC4B5FD),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isSpeaking) {
                    Button(
                        onClick = onStopVoice,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(32.dp),
                    ) {
                        Text("Stop Voice", style = MaterialTheme.typography.labelSmall)
                    }
                } else {
                    Button(
                        onClick = onSpeakAgain,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(32.dp),
                    ) {
                        Text(if (isListening) "Stop Mic" else "Speak", style = MaterialTheme.typography.labelSmall)
                    }
                }
                OutlinedButton(
                    onClick = onToggleHandsFree,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier.height(32.dp),
                ) {
                    Text(
                        if (handsFreeEnabled) "Hands-free ON" else "Hands-free OFF",
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                Spacer(Modifier.weight(1f))
                TextButton(
                    onClick = onCloseTalk,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier.height(32.dp),
                ) {
                    Text("End", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}
