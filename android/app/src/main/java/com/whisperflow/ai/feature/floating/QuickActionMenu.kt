package com.whisperflow.ai.feature.floating

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whisperflow.ai.core.design.Skin
import com.whisperflow.ai.core.design.Skins
import com.whisperflow.ai.core.design.WfBlue
import com.whisperflow.ai.core.design.WfViolet
import com.whisperflow.ai.core.design.WhisperFlowTheme
import com.whisperflow.ai.model.CharacterState

/**
 * Refined, non-clingy frosted floating Control Panel displayed cleanly on tap of the creature.
 */
@Composable
fun QuickActionMenu(
    isSignedIn: Boolean,
    hasAccessibilityFeatures: Boolean = true,
    voiceRepliesEnabled: Boolean = true,
    roamingEnabled: Boolean = true,
    useGroqWhisper: Boolean = true,
    characterEntry: CharacterEntry = CharacterManifestLoader.defaultEntry,
    skin: Skin = Skins.get(1),
    onTalk: () -> Unit = {},
    onDictate: () -> Unit,
    onRewrite: () -> Unit,
    onTranslate: () -> Unit,
    onSummarize: () -> Unit = {},
    onScreenAi: () -> Unit,
    onCommand: () -> Unit,
    onToggleVoiceReplies: () -> Unit = {},
    onToggleRoam: () -> Unit = {},
    onToggleSpeechEngine: () -> Unit = {},
    onMinimize: () -> Unit = {},
    onOpenApp: () -> Unit,
    onDismiss: () -> Unit,
) {
    WhisperFlowTheme {
        val shape = RoundedCornerShape(24.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(Brush.linearGradient(listOf(Color(0xF511091F), Color(0xF21D1138))))
                .border(1.dp, Brush.linearGradient(listOf(skin.glow.copy(alpha = 0.7f), WfBlue.copy(alpha = 0.55f))), shape)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Top bar: mini creature + Flowba Control title + Edge Tuck + Close
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.size(34.dp)) {
                    CharacterView(
                        state = CharacterState.Idle,
                        level = 0f,
                        walking = false,
                        skin = skin,
                        use3d = false,
                        characterEntry = characterEntry,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${characterEntry.name} · Control",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (isSignedIn) {
                            if (useGroqWhisper) "Groq + OpenRouter ready" else "Device STT + OpenRouter AI"
                        } else {
                            "Offline / Device mode · Sign in for Cloud AI"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFC4B5FD),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0x22FFFFFF))
                        .clickable { onMinimize() }
                        .padding(horizontal = 9.dp, vertical = 5.dp),
                ) {
                    Text("Tuck", fontSize = 10.sp, color = Color.White, fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.width(4.dp))
                IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "Close control panel",
                        tint = Color(0xFFB8A9D9),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            // Primary Voice Row: Talk 1-to-1 & Dictate
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onTalk,
                    colors = ButtonDefaults.buttonColors(containerColor = WfViolet),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp),
                ) {
                    Text("Talk 1-to-1", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                }
                Button(
                    onClick = onDictate,
                    colors = ButtonDefaults.buttonColors(containerColor = WfBlue, contentColor = Color(0xFF071124)),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp),
                ) {
                    Text("Dictate", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
            }

            // Smart Text & Operator Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                OutlinedButton(
                    onClick = onRewrite,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    modifier = Modifier.weight(1f).height(34.dp),
                ) {
                    Text("Rewrite", fontSize = 11.sp, maxLines = 1)
                }
                OutlinedButton(
                    onClick = onTranslate,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    modifier = Modifier.weight(1f).height(34.dp),
                ) {
                    Text("Translate", fontSize = 11.sp, maxLines = 1)
                }
                OutlinedButton(
                    onClick = onSummarize,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                    modifier = Modifier.weight(1f).height(34.dp),
                ) {
                    Text("Summarize", fontSize = 11.sp, maxLines = 1)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (hasAccessibilityFeatures) {
                    OutlinedButton(
                        onClick = onScreenAi,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.weight(1f).height(34.dp),
                    ) {
                        Text("Screen AI", fontSize = 11.sp, maxLines = 1)
                    }
                }
                OutlinedButton(
                    onClick = onCommand,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.weight(1f).height(34.dp),
                ) {
                    Text("Command", fontSize = 11.sp, maxLines = 1)
                }
                OutlinedButton(
                    onClick = onOpenApp,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.weight(1f).height(34.dp),
                ) {
                    Text("Studio", fontSize = 11.sp, maxLines = 1)
                }
            }

            // Quick Inline Toggles Row (effortless one-tap control)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ControlChip(
                    label = if (voiceRepliesEnabled) "Voice: ON" else "Voice: OFF",
                    active = voiceRepliesEnabled,
                    onClick = onToggleVoiceReplies,
                    modifier = Modifier.weight(1f),
                )
                ControlChip(
                    label = if (roamingEnabled) "Roam: ON" else "Roam: OFF",
                    active = roamingEnabled,
                    onClick = onToggleRoam,
                    modifier = Modifier.weight(1f),
                )
                ControlChip(
                    label = if (useGroqWhisper) "STT: Groq" else "STT: Device",
                    active = useGroqWhisper,
                    onClick = onToggleSpeechEngine,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun ControlChip(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg = if (active) Color(0x2E38BDF8) else Color(0x16FFFFFF)
    val border = if (active) Color(0x8838BDF8) else Color(0x33FFFFFF)
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(999.dp))
            .clickable { onClick() }
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(if (active) Color(0xFF34D399) else Color(0xFF9CA3AF))
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
