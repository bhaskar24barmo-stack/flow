package com.whisperflow.ai.feature.diagnostics

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.whisperflow.ai.core.design.GlassCard
import com.whisperflow.ai.core.design.WfBlue
import com.whisperflow.ai.core.diagnostics.AppLogger
import com.whisperflow.ai.core.diagnostics.DiagnosticLevel
import com.whisperflow.ai.core.permissions.PermissionChecks
import com.whisperflow.ai.service.overlay.OverlayService
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DiagnosticsScreen(vm: DiagnosticsViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var refresh by remember { mutableIntStateOf(0) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val session by vm.authRepository.session.collectAsState()
    val overlayRunning by OverlayService.isRunning.collectAsState()
    val lastOutcome by AppLogger.lastOutcome.collectAsState()
    val lastSpeechError by AppLogger.lastSpeechError.collectAsState()
    val events by AppLogger.buffer.events.collectAsState()

    val mic = remember(refresh) { PermissionChecks.micGranted(context) }
    val overlay = remember(refresh) { PermissionChecks.overlayGranted(context) }
    val a11yEnabled = remember(refresh) { PermissionChecks.accessibilityEnabled(context) }
    val a11yConnected = remember(refresh, overlayRunning, lastOutcome) { PermissionChecks.accessibilityConnected() }
    val notif = remember(refresh) { PermissionChecks.notificationsGranted(context) }
    val recognizerReady = remember(refresh) { PermissionChecks.recognizerAvailable(context) }
    val imeEnabled = remember(refresh) { PermissionChecks.imeEnabled(context) }
    val imeSelected = remember(refresh) { PermissionChecks.imeSelected(context) }

    var testFieldText by remember { mutableStateOf("") }
    val testOutcome by vm.testOutcome.collectAsState()
    val testFocusRequester = remember { FocusRequester() }

    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Diagnostics", style = MaterialTheme.typography.headlineSmall)
            IconButton(onClick = { refresh++ }) {
                Icon(Icons.Filled.Refresh, contentDescription = "Refresh status")
            }
        }

        if (lastSpeechError != null) {
            val err = lastSpeechError!!
            GlassCard {
                Text(
                    "Last Speech Error: ${err.error.name}",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                Spacer(Modifier.height(4.dp))
                Text(err.error.userMessage, style = MaterialTheme.typography.bodySmall)
                if (!err.detail.isNullOrBlank()) {
                    Text(
                        err.detail,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (err.needsForegroundRecovery && mic && overlay) {
                        Button(onClick = {
                            OverlayService.stop(context)
                            OverlayService.start(context)
                            AppLogger.clearSpeechError()
                            refresh++
                        }) {
                            Text("Re-arm mic service")
                        }
                    }
                    TextButton(onClick = { AppLogger.clearSpeechError() }) {
                        Text("Dismiss")
                    }
                }
            }
        }

        GlassCard {
            Text("Live Health", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            StatusRow(
                "Distribution edition",
                if (com.whisperflow.ai.BuildConfig.HAS_ACCESSIBILITY_FEATURES) "Full (Accessibility + Screen AI)" else "Sideload (Play Protect safe)",
                true,
            )
            StatusRow("Microphone permission", if (mic) "Granted" else "Missing", mic)
            StatusRow("Overlay permission", if (overlay) "Granted" else "Missing", overlay)
            StatusRow(
                "Accessibility service",
                when {
                    !com.whisperflow.ai.BuildConfig.HAS_ACCESSIBILITY_FEATURES -> "Not included (Sideload edition)"
                    a11yEnabled && a11yConnected -> "Enabled & connected"
                    a11yEnabled -> "Enabled (instance null — toggle off/on)"
                    else -> "Disabled"
                },
                if (!com.whisperflow.ai.BuildConfig.HAS_ACCESSIBILITY_FEATURES) true else (a11yEnabled && a11yConnected),
            )
            StatusRow("Notifications permission", if (notif) "Granted" else "Missing", notif)
            StatusRow("OverlayService running", if (overlayRunning) "Running" else "Stopped", overlayRunning)
            StatusRow(
                "SpeechRecognizer available",
                if (recognizerReady) "Available" else "Unavailable on device",
                recognizerReady,
            )
            StatusRow(
                "Fallback Keyboard (IME)",
                when {
                    imeSelected -> "Enabled & active"
                    imeEnabled -> "Enabled (not selected)"
                    else -> "Not enabled"
                },
                imeEnabled,
            )
            StatusRow(
                "Cloud AI & Auth",
                when {
                    !vm.authRepository.isBackendConfigured -> "Backend URL not configured"
                    session == null -> "Signed out"
                    else -> "Ready (${session?.email ?: "signed in"})"
                },
                vm.aiRepository.isCloudReady(),
            )
            StatusRow(
                "On-device LLM",
                vm.aiRepository.localModel.modelName,
                vm.aiRepository.localModel.isAvailable,
            )
        }

        GlassCard {
            Text("Last Dictation Outcome", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            val outcome = lastOutcome
            if (outcome == null) {
                Text(
                    "No dictation recorded in this session yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                val time = DateFormat.getTimeInstance(DateFormat.MEDIUM).format(Date(outcome.timestampMs))
                Text("Result: ${outcome.result}", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Method: ${outcome.method} · Package: ${outcome.packageName ?: "none"} · $time",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!outcome.detail.isNullOrBlank()) {
                    Text(
                        "Detail: ${outcome.detail}",
                        style = MaterialTheme.typography.labelSmall,
                        color = WfBlue,
                    )
                }
            }
        }

        GlassCard {
            Text("Test Insertion", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Text(
                if (com.whisperflow.ai.BuildConfig.HAS_ACCESSIBILITY_FEATURES) {
                    "Verifies the 3-step insertion chain (SetText → Clipboard+Paste → Clipboard-only) against a live input field."
                } else {
                    "Sideload edition: copies recognized text to clipboard immediately. Switch to WhisperFlow Voice Keyboard (IME) for direct typing."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = testFieldText,
                onValueChange = { testFieldText = it },
                label = { Text("Diagnostic target field") },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(testFocusRequester),
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    testFocusRequester.requestFocus()
                    vm.runInsertionTest { refresh++ }
                }) {
                    Text("Test insertion")
                }
                OutlinedButton(onClick = {
                    testFieldText = ""
                    vm.clearTestOutcome()
                }) {
                    Text("Reset")
                }
            }
            testOutcome?.let { out ->
                Spacer(Modifier.height(8.dp))
                Text(
                    "Test result: ${out.result} via ${out.method}" +
                        (out.detail?.let { " ($it)" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (out.wasInserted) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                )
            }
        }

        GlassCard {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Diagnostic Events (${events.size})", style = MaterialTheme.typography.titleMedium)
                Row {
                    TextButton(onClick = {
                        val report = AppLogger.formatDebugReport(
                            micGranted = mic,
                            overlayGranted = overlay,
                            a11yEnabled = a11yEnabled,
                            a11yConnected = a11yConnected,
                            notificationsGranted = notif,
                            overlayRunning = overlayRunning,
                            recognizerAvailable = recognizerReady,
                            imeEnabled = imeEnabled,
                            imeSelected = imeSelected,
                        )
                        copyToClipboard(context, report)
                        Toast.makeText(context, "Debug info copied (user speech redacted)", Toast.LENGTH_SHORT).show()
                    }) {
                        Text("Copy debug info")
                    }
                    TextButton(onClick = { AppLogger.buffer.clear() }) {
                        Text("Clear")
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            if (events.isEmpty()) {
                Text(
                    "No diagnostic events yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0x660B0614))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    events.asReversed().take(30).forEach { ev ->
                        val dotColor = when (ev.level) {
                            DiagnosticLevel.ERROR -> MaterialTheme.colorScheme.error
                            DiagnosticLevel.WARN -> Color(0xFFFBBF24)
                            DiagnosticLevel.INFO -> WfBlue
                            DiagnosticLevel.DEBUG -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Row(verticalAlignment = Alignment.Top) {
                            Box(
                                Modifier
                                    .padding(top = 5.dp)
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "${fmt.format(Date(ev.timestampMs))} [${ev.tag}] ${ev.message}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusRow(label: String, value: String, ok: Boolean) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (ok) Icons.Filled.CheckCircle else Icons.Filled.Warning,
            contentDescription = null,
            tint = if (ok) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(
            value,
            style = MaterialTheme.typography.labelSmall,
            color = if (ok) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun copyToClipboard(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java)
        ?.setPrimaryClip(ClipData.newPlainText("WhisperFlow Debug Info", text))
}
