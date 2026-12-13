package com.whisperflow.ai.feature.screen

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.whisperflow.ai.core.ai.AiRepository
import com.whisperflow.ai.core.ai.ChatMessage
import com.whisperflow.ai.core.ai.ChatRole
import com.whisperflow.ai.core.ai.ChatStreamEvent
import com.whisperflow.ai.core.ai.RewriteMode
import com.whisperflow.ai.core.design.WhisperFlowTheme
import com.whisperflow.ai.core.diagnostics.AppLogger
import com.whisperflow.ai.core.screen.ScreenCaptureService
import com.whisperflow.ai.core.screen.ScreenCaptureStore
import com.whisperflow.ai.core.screen.ScreenSource
import com.whisperflow.ai.core.text.InsertResult
import com.whisperflow.ai.core.text.TextInserter
import com.whisperflow.ai.data.SettingsRepository
import com.whisperflow.ai.service.accessibility.WhisperAccessibilityService
import dagger.hilt.android.AndroidEntryPoint
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Translucent opt-in Screen Intelligence assistant.
 * Always requires explicit consent, shows a persistent "Screen shared" indicator, redacts
 * passwords/OTPs/blocklisted apps locally, and confirms before inserting any reply.
 */
@AndroidEntryPoint
class ScreenIntelligenceActivity : ComponentActivity() {

    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var aiRepository: AiRepository
    @Inject lateinit var textInserter: TextInserter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            WhisperFlowTheme {
                ScreenIntelligenceSheet(
                    settingsRepository = settingsRepository,
                    aiRepository = aiRepository,
                    onRequestScreenshotOcr = { launcher ->
                        val mgr = getSystemService(MediaProjectionManager::class.java)
                        launcher.launch(mgr.createScreenCaptureIntent())
                    },
                    onConfirmInsert = { text -> insertWithDelay(text) },
                    onClose = {
                        ScreenCaptureStore.clear()
                        finish()
                    },
                )
            }
        }
    }

    private fun insertWithDelay(text: String) {
        // Close activity first so the underlying app regains input focus before TextInserter acts.
        val handler = Handler(Looper.getMainLooper())
        moveTaskToBack(true)
        handler.postDelayed({
            lifecycleScope.launch {
                val cfg = runCatching { settingsRepository.settings.first() }.getOrNull()
                val outcome = textInserter.insert(
                    text = text,
                    blockedPackages = cfg?.blockedPackages ?: com.whisperflow.ai.core.text.Blocklist.DEFAULT_PACKAGES,
                    blocklistEnabled = cfg?.blocklistEnabled ?: true,
                )
                val msg = when (outcome.result) {
                    InsertResult.Inserted -> "Inserted reply"
                    InsertResult.CopiedToClipboard -> "Copied reply to clipboard"
                    InsertResult.ServiceDisabled -> "Accessibility off — copied to clipboard"
                    InsertResult.SensitiveField -> "Skipped password field"
                    InsertResult.BlockedApp -> "Skipped blocklisted app"
                    InsertResult.Error -> "Insertion error — check Diagnostics"
                }
                Toast.makeText(applicationContext, msg, Toast.LENGTH_SHORT).show()
                ScreenCaptureStore.clear()
                finish()
            }
        }, 280L)
    }

    companion object {
        fun launch(context: Context) {
            context.startActivity(
                Intent(context, ScreenIntelligenceActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScreenIntelligenceSheet(
    settingsRepository: SettingsRepository,
    aiRepository: AiRepository,
    onRequestScreenshotOcr: (androidx.activity.result.ActivityResultLauncher<Intent>) -> Unit,
    onConfirmInsert: (String) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by settingsRepository.settings.collectAsState(initial = com.whisperflow.ai.model.AppSettings())
    val snapshot by ScreenCaptureStore.snapshot.collectAsState()
    val screenShared by ScreenCaptureStore.isScreenShared.collectAsState()
    val captureError by ScreenCaptureStore.captureError.collectAsState()

    var question by remember { mutableStateOf("") }
    var aiOutput by remember { mutableStateOf("") }
    var aiBusy by remember { mutableStateOf(false) }
    var aiError by remember { mutableStateOf<String?>(null) }
    var pendingConfirmText by remember { mutableStateOf<String?>(null) }

    val projectionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK && res.data != null) {
            scope.launch {
                (context as? Activity)?.moveTaskToBack(true)
                delay(420)
                ScreenCaptureService.startCapture(context, res.resultCode, res.data!!)
                delay(900)
                ScreenIntelligenceActivity.launch(context)
            }
        } else {
            ScreenCaptureStore.publishError("Screen capture permission declined.")
        }
    }

    fun runPrompt(taskPrompt: String) {
        val snap = snapshot
        if (snap == null || snap.blocked || snap.text.isBlank()) {
            aiError = snap?.reason ?: "Capture or extract screen text first."
            return
        }
        val unavailable = aiRepository.unavailableReason()
        if (unavailable != null) {
            aiError = unavailable
            return
        }
        aiBusy = true
        aiError = null
        aiOutput = ""
        scope.launch {
            val fullPrompt = buildString {
                appendLine("Screen context (${snap.source.label}, sensitive fields redacted):")
                appendLine(snap.text.take(4000))
                appendLine()
                appendLine("User request: $taskPrompt")
                append("Be concise, helpful, and avoid inventing facts not visible on screen.")
            }
            var failed = false
            aiRepository.streamChat(
                messages = listOf(ChatMessage(role = ChatRole.USER, content = fullPrompt)),
                conversationId = null,
            ).collect { ev ->
                when (ev) {
                    is ChatStreamEvent.Delta -> aiOutput += ev.text
                    is ChatStreamEvent.Done -> Unit
                    is ChatStreamEvent.Error -> {
                        failed = true
                        aiError = ev.error.userMessage
                    }
                }
            }
            if (!failed && aiOutput.isBlank()) {
                aiRepository.rewrite(fullPrompt, RewriteMode.CUSTOM, taskPrompt)
                    .onSuccess { aiOutput = it }
                    .onFailure { aiError = it.message ?: "Screen analysis failed." }
            }
            aiBusy = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x9905030A))
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFA140C22), Color(0xFA1D1135))))
                .border(1.dp, Color(0x66A78BFA), RoundedCornerShape(24.dp))
                .padding(18.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Screen Intelligence", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                TextButton(onClick = onClose) { Text("Close") }
            }

            if (screenShared || snapshot != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0x333B82F6))
                        .border(1.dp, Color(0xFF60A5FA), RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFF60A5FA)))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Screen shared (on-demand only · nothing saved)",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                    )
                }
            }

            if (!settings.screenIntelligenceConsented) {
                Text(
                    "Before WhisperFlow reads anything from your screen:",
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    "• Accessibility mode reads visible text from the active app.\n" +
                        "• Screenshot OCR captures one frame on demand via MediaProjection and runs ML Kit OCR on-device.\n" +
                        "• Passwords, OTPs, payment numbers, and blocklisted apps are redacted or skipped locally before any Cloud AI request.\n" +
                        "• Nothing is captured in the background or stored unless you explicitly save or insert it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onClose, modifier = Modifier.weight(1f)) { Text("Decline") }
                    Button(
                        onClick = {
                            scope.launch {
                                settingsRepository.setScreenIntelligenceConsented(true)
                                AppLogger.i("ScreenIntel", "User granted opt-in screen intelligence consent")
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("I Understand & Opt In")
                    }
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            val a11y = WhisperAccessibilityService.instance
                            if (a11y == null) {
                                ScreenCaptureStore.publishError("Accessibility service is not connected.")
                            } else {
                                ScreenCaptureStore.setScreenShared(true)
                                val res = a11y.extractVisibleScreenText(
                                    blockedPackages = settings.blockedPackages,
                                    blocklistEnabled = settings.blocklistEnabled,
                                )
                                ScreenCaptureStore.publishSnapshot(res)
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Read A11y Text")
                    }
                    Button(
                        onClick = { onRequestScreenshotOcr(projectionLauncher) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Screenshot OCR")
                    }
                }

                if (captureError != null) {
                    Text(captureError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }

                snapshot?.let { snap ->
                    if (snap.blocked) {
                        Text(
                            snap.reason ?: "Blocked app skipped.",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    } else {
                        Text(
                            "Source: ${snap.source.label} · ${snap.redactedCount} sensitive item(s) redacted locally",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(max = 120.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0x55000000))
                                .padding(10.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            Text(
                                snap.text.ifBlank { "(No readable text detected on screen)" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            FilterChip(
                                selected = false,
                                onClick = { runPrompt("Summarize this screen clearly in 3-5 bullet points.") },
                                label = { Text("Summarize") },
                            )
                            FilterChip(
                                selected = false,
                                onClick = { runPrompt("Explain what this message or screen means in simple words.") },
                                label = { Text("Explain") },
                            )
                            FilterChip(
                                selected = false,
                                onClick = { runPrompt("Suggest 3 short, natural replies I could send.") },
                                label = { Text("Suggest replies") },
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = question,
                                onValueChange = { question = it },
                                label = { Text("Ask a question about this screen") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(8.dp))
                            Button(
                                onClick = {
                                    val q = question.trim()
                                    if (q.isNotEmpty()) runPrompt(q)
                                },
                                enabled = question.isNotBlank() && !aiBusy,
                            ) {
                                Text("Ask")
                            }
                        }
                    }
                }

                if (aiBusy) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("Analyzing screen...", style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (aiError != null) {
                    Text(aiError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                if (aiOutput.isNotBlank()) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 180.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0x66120A22))
                            .border(1.dp, Color(0x443B82F6), RoundedCornerShape(12.dp))
                            .padding(10.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        Text(aiOutput, style = MaterialTheme.typography.bodyMedium)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            context.getSystemService(ClipboardManager::class.java)
                                ?.setPrimaryClip(ClipData.newPlainText("WhisperFlow Screen AI", aiOutput))
                            Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                        }) {
                            Text("Copy")
                        }
                        Button(onClick = { pendingConfirmText = aiOutput }) {
                            Text("Insert into app")
                        }
                        TextButton(onClick = {
                            ScreenCaptureStore.clear()
                            aiOutput = ""
                        }) {
                            Text("Clear")
                        }
                    }
                }
            }
        }
    }

    pendingConfirmText?.let { textToInsert ->
        AlertDialog(
            onDismissRequest = { pendingConfirmText = null },
            title = { Text("Confirm insertion") },
            text = {
                Text(
                    "WhisperFlow never types or sends messages automatically.\n\nInsert this into the focused field?\n\n${textToInsert.take(300)}"
                )
            },
            confirmButton = {
                Button(onClick = {
                    pendingConfirmText = null
                    onConfirmInsert(textToInsert)
                }) {
                    Text("Confirm & Insert")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingConfirmText = null }) { Text("Cancel") }
            },
        )
    }
}
