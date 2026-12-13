package com.whisperflow.ai.feature.floating

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.whisperflow.ai.core.ai.RewriteMode
import com.whisperflow.ai.core.design.WfBlue
import com.whisperflow.ai.core.design.WfViolet
import com.whisperflow.ai.core.design.WhisperFlowTheme
import com.whisperflow.ai.model.Languages

private val BUBBLE_REWRITE_MODES = listOf(
    RewriteMode.POLISH,
    RewriteMode.GRAMMAR,
    RewriteMode.FORMAL,
    RewriteMode.CASUAL,
    RewriteMode.SHORTER,
    RewriteMode.LONGER,
)

/**
 * Compact floating glass preview bubble displayed near the character before insertion when
 * [com.whisperflow.ai.model.AppSettings.autoInsert] is false.
 *
 * Hosted in a `FLAG_NOT_FOCUSABLE` overlay window so the underlying target app keeps input focus
 * until the user taps Insert. Tapping Edit opens [BubbleEditActivity] for full keyboard focus.
 */
@Composable
fun BubbleView(
    draftText: String,
    speechLanguageTag: String,
    targetLanguageCode: String,
    isTranslating: Boolean,
    isRewriting: Boolean = false,
    statusMessage: String?,
    onSelectSpeechLanguage: (String) -> Unit,
    onInsert: () -> Unit,
    onEdit: () -> Unit,
    onTranslate: () -> Unit,
    onRewrite: (RewriteMode) -> Unit,
    onSummarize: () -> Unit = {},
    onClean: () -> Unit,
    onSpeak: (() -> Unit)? = null,
    onCancel: () -> Unit,
) {
    WhisperFlowTheme {
        var showLanguagePicker by remember { mutableStateOf(false) }
        var showRewriteModes by remember { mutableStateOf(false) }
        val activeLang = Languages.bySpeechTag(speechLanguageTag)
        val targetLangLabel = Languages.targets.firstOrNull { it.mlKitCode == targetLanguageCode }?.label
            ?: targetLanguageCode.uppercase()

        val shape = RoundedCornerShape(22.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(Brush.linearGradient(listOf(Color(0xF2150C24), Color(0xEC1E1136))))
                .border(1.dp, Color(0x66A78BFA), shape)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Header: title + quick language switch chip + close
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Flow Output",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onSpeak != null) {
                        IconButton(onClick = onSpeak, modifier = Modifier.size(28.dp)) {
                            Icon(
                                Icons.Filled.PlayArrow,
                                contentDescription = "Speak draft",
                                tint = WfBlue,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0x338B5CF6))
                            .border(1.dp, WfViolet.copy(alpha = 0.6f), RoundedCornerShape(999.dp))
                            .clickable {
                                showLanguagePicker = !showLanguagePicker
                                if (showLanguagePicker) showRewriteModes = false
                            }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "${activeLang.label} ▾",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    IconButton(onClick = onCancel, modifier = Modifier.size(28.dp)) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = "Cancel",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            // Inline language picker (avoids DropdownMenu popup focus issues inside non-focusable overlays)
            if (showLanguagePicker) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Languages.speech.forEach { opt ->
                        val selected = opt.speechTag == speechLanguageTag
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (selected) WfViolet else Color(0x22FFFFFF))
                                .border(
                                    1.dp,
                                    if (selected) WfBlue else Color(0x33FFFFFF),
                                    RoundedCornerShape(999.dp),
                                )
                                .clickable {
                                    onSelectSpeechLanguage(opt.speechTag)
                                    showLanguagePicker = false
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = opt.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                            )
                        }
                    }
                }
            }

            // Inline rewrite mode picker
            if (showRewriteModes) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    BUBBLE_REWRITE_MODES.forEach { mode ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color(0x338B5CF6))
                                .border(1.dp, WfViolet.copy(alpha = 0.7f), RoundedCornerShape(999.dp))
                                .clickable(enabled = !isRewriting) {
                                    showRewriteModes = false
                                    onRewrite(mode)
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                            )
                        }
                    }
                }
            }

            // Draft text preview
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp, max = 120.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0x660B0614))
                    .border(1.dp, Color(0x26FFFFFF), RoundedCornerShape(14.dp))
                    .padding(10.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = draftText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                )
            }

            if (!statusMessage.isNullOrBlank()) {
                Text(
                    text = statusMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = WfBlue,
                )
            }

            // Secondary actions: Edit, Translate, Rewrite, Clean
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = onEdit,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.height(34.dp),
                ) {
                    Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Edit", style = MaterialTheme.typography.labelMedium)
                }

                OutlinedButton(
                    onClick = onTranslate,
                    enabled = !isTranslating && !isRewriting,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.height(34.dp),
                ) {
                    if (isTranslating) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(4.dp))
                    }
                    Text("→ $targetLangLabel", style = MaterialTheme.typography.labelMedium)
                }

                OutlinedButton(
                    onClick = { onRewrite(RewriteMode.POLISH) },
                    enabled = !isRewriting && !isTranslating,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.height(34.dp),
                ) {
                    Text("AI Polish ✨", style = MaterialTheme.typography.labelMedium)
                }

                OutlinedButton(
                    onClick = {
                        showRewriteModes = !showRewriteModes
                        if (showRewriteModes) showLanguagePicker = false
                    },
                    enabled = !isRewriting && !isTranslating,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.height(34.dp),
                ) {
                    if (isRewriting) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(4.dp))
                    }
                    Text("Tone ▾", style = MaterialTheme.typography.labelMedium)
                }

                OutlinedButton(
                    onClick = onSummarize,
                    enabled = !isRewriting && !isTranslating,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.height(34.dp),
                ) {
                    Text("Summarize", style = MaterialTheme.typography.labelMedium)
                }

                OutlinedButton(
                    onClick = onClean,
                    enabled = !isRewriting,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.height(34.dp),
                ) {
                    Text("Clean", style = MaterialTheme.typography.labelMedium)
                }
            }

            // Primary actions: Cancel & Insert
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = onCancel,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier.height(36.dp),
                ) {
                    Text("Cancel")
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = onInsert,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    modifier = Modifier.height(36.dp),
                ) {
                    Icon(Icons.Filled.Done, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Insert")
                }
            }
        }
    }
}
