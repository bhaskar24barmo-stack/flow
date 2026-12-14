package com.whisperflow.ai.feature.floating

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
 * Non-clingy organic floating creature overlay.
 *
 * When idle or roaming, only the translucent creature floats cleanly with zero heavy bar clutter.
 * While actively listening, transcribing, speaking, or reporting status, a crisp mini status chip
 * fades in gently beneath the creature's chin.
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
        val activeNow =
            flowStatus != FlowStatus.Idle ||
                state == CharacterState.Listening ||
                state == CharacterState.Thinking ||
                state == CharacterState.Speaking

        val effectiveAlpha = if (activeNow) 1f else opacity.coerceIn(0.35f, 1f)

        if (minimized) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(effectiveAlpha)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xDA0F0A1E), Color(0xDA1C1238))))
                    .border(1.2.dp, Brush.verticalGradient(listOf(skin.glow, WfBlue)), RoundedCornerShape(999.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(skin.primary)
                )
            }
            return@WhisperFlowTheme
        }

        val statusChipText = when {
            flowStatus == FlowStatus.Error -> "Retry"
            flowStatus == FlowStatus.Done -> "Ready ✓"
            flowStatus == FlowStatus.Transcribing -> "Whisper…"
            state == CharacterState.Listening -> "Listening"
            state == CharacterState.Thinking -> "Thinking"
            state == CharacterState.Speaking -> "Speaking"
            else -> null
        }

        val statusBorderColor = when {
            flowStatus == FlowStatus.Error -> Color(0xFFFF6B8A)
            flowStatus == FlowStatus.Done -> Color(0xFF34D399)
            state == CharacterState.Listening -> Color(0xFFFF4D6D)
            state == CharacterState.Speaking -> Color(0xFF34D399)
            else -> skin.glow
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .alpha(effectiveAlpha),
            contentAlignment = Alignment.Center,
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
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = if (statusChipText != null) 8.dp else 0.dp),
            )

            AnimatedVisibility(
                visible = statusChipText != null,
                enter = fadeIn(tween(140)),
                exit = fadeOut(tween(180)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 1.dp),
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xEB0B0614))
                        .border(1.dp, statusBorderColor, RoundedCornerShape(999.dp))
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = statusChipText.orEmpty(),
                        color = if (aiReady && state == CharacterState.Thinking) WfBlue else Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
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
    pendingActionLabel: String? = null,
    onConfirmAction: () -> Unit = {},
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

            if (!pendingActionLabel.isNullOrBlank()) {
                Button(
                    onClick = onConfirmAction,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.fillMaxWidth().height(36.dp),
                ) {
                    Text(pendingActionLabel, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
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
                        Text(if (isListening) "Send Now" else "Speak", style = MaterialTheme.typography.labelSmall)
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
