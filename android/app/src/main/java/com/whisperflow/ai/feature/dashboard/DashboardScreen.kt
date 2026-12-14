package com.whisperflow.ai.feature.dashboard

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.whisperflow.ai.BuildConfig
import com.whisperflow.ai.core.design.GlassCard
import com.whisperflow.ai.core.design.Skins
import com.whisperflow.ai.core.permissions.OemSetupHelper
import com.whisperflow.ai.core.permissions.PermissionChecks
import com.whisperflow.ai.feature.floating.CharacterActivity
import com.whisperflow.ai.feature.floating.CharacterManifestLoader
import com.whisperflow.ai.feature.floating.CharacterView
import com.whisperflow.ai.feature.operator.PhoneOperatorActivity
import com.whisperflow.ai.feature.settings.SettingsViewModel
import com.whisperflow.ai.model.CharacterState
import com.whisperflow.ai.service.overlay.OverlayService

private data class SetupStep(
    val title: String,
    val description: String,
    val done: Boolean,
    val actionLabel: String,
    val action: () -> Unit,
)

@Composable
fun DashboardScreen(
    settingsVm: SettingsViewModel = hiltViewModel(),
    onOpenSettings: () -> Unit = {},
    onOpenChat: () -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var refresh by remember { mutableIntStateOf(0) }
    var showA11yDisclosure by remember { mutableStateOf(false) }
    var testText by remember { mutableStateOf("") }
    var previewMode by remember { mutableIntStateOf(0) } // 0=Idle, 1=Listen, 2=Speak, 3=Walk
    var setupExpanded by remember(refresh) {
        mutableStateOf(!(PermissionChecks.micGranted(context) && PermissionChecks.overlayGranted(context)))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }

    val running by OverlayService.isRunning.collectAsState()
    val settings by settingsVm.settings.collectAsState()
    val aiActive = BuildConfig.WHISPERFLOW_BACKEND_URL.isNotBlank() && settings.aiPolishEnabled
    val characterEntries = remember(context) { CharacterManifestLoader.loadFromAssets(context) }
    val selectedEntry = remember(characterEntries, settings.selectedCharacterId) {
        CharacterManifestLoader.findById(characterEntries, settings.selectedCharacterId)
    }

    val mic = remember(refresh) { PermissionChecks.micGranted(context) }
    val overlay = remember(refresh) { PermissionChecks.overlayGranted(context) }
    val a11y = remember(refresh) { PermissionChecks.accessibilityEnabled(context) }
    val notif = remember(refresh) { PermissionChecks.notificationsGranted(context) }
    val batteryIgnored = remember(refresh) { OemSetupHelper.isIgnoringBatteryOptimizations(context) }
    val oemGuidance = remember { OemSetupHelper.getGuidance() }
    val imeEnabled = remember(refresh) { PermissionChecks.imeEnabled(context) }
    val imeSelected = remember(refresh) { PermissionChecks.imeSelected(context) }
    val wasKilledExternally = !running && settings.overlayExpectedRunning && settings.overlayHeartbeatMs > 0L

    val steps = buildList {
        add(SetupStep("1. Display over other apps", "Lets the Flowba AI avatar float over every app.", overlay, "Allow") {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
            )
        })
        add(SetupStep("2. Microphone", "Needed for hold-to-talk & voice conversation.", mic, "Allow") {
            micLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
        })
        if (BuildConfig.HAS_ACCESSIBILITY_FEATURES) {
            add(SetupStep("3. Accessibility (typing)", "Lets Flowba AI type directly into WhatsApp, Chrome, and other apps (password fields skipped).", a11y, "Enable") {
                showA11yDisclosure = true
            })
        }
        add(SetupStep("4. Ignore battery optimization", "Keeps your floating avatar alive across standby & app switches.", batteryIgnored, "Allow") {
            OemSetupHelper.openIgnoreBatteryOptimizations(context)
        })
        add(SetupStep("5. OEM Autostart (${oemGuidance.manufacturerLabel})", oemGuidance.steps, false, "Open settings") {
            OemSetupHelper.openOemBackgroundSettings(context)
        })
        add(SetupStep("Notifications", "Shows persistent Pause / Open controls while Flowba AI is active.", notif, "Allow") {
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                notifLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        })
    }

    val previewCharState = when {
        previewMode == 4 -> CharacterState.Listening
        previewMode == 5 -> CharacterState.Speaking
        else -> CharacterState.Idle
    }
    val previewActivity = when (previewMode) {
        1 -> CharacterActivity.SIT
        2 -> CharacterActivity.RUN
        3 -> CharacterActivity.WAVE
        else -> CharacterActivity.STAND
    }
    val previewWalking = previewMode == 2
    val previewLevel = if (previewMode == 4 || previewMode == 5) 0.72f else 0f

    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        GlassCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(98.dp)) {
                    CharacterView(
                        state = previewCharState,
                        level = previewLevel,
                        walking = previewWalking,
                        skin = Skins.get(settings.skin),
                        use3d = settings.renderer3dEnabled,
                        characterEntry = selectedEntry,
                        activity = previewActivity,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Flowba AI · ${selectedEntry.name}", style = MaterialTheme.typography.titleLarge)
                    Text(
                        if (running) "Floating cleanly — tap creature for Control Dock, hold to talk."
                        else "Customize your creature below, then summon it.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf("Idle", "Sit", "Run", "Wave", "Listen", "Speak").forEachIndexed { idx, label ->
                            val selected = previewMode == idx
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                                        else Color(0x18FFFFFF)
                                    )
                                    .border(
                                        1.dp,
                                        if (selected) MaterialTheme.colorScheme.primary else Color(0x33FFFFFF),
                                        RoundedCornerShape(999.dp),
                                    )
                                    .clickable { previewMode = idx }
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            ) {
                                Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Text("Choose Companion", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(end = 4.dp),
            ) {
                items(characterEntries, key = { it.id }) { entry ->
                    val chosen = entry.id == settings.selectedCharacterId
                    Column(
                        modifier = Modifier
                            .width(86.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (chosen) MaterialTheme.colorScheme.primary.copy(alpha = 0.20f) else Color(0x14FFFFFF))
                            .border(
                                width = if (chosen) 2.dp else 1.dp,
                                color = if (chosen) MaterialTheme.colorScheme.primary else Color(0x28FFFFFF),
                                shape = RoundedCornerShape(14.dp),
                            )
                            .clickable {
                                settingsVm.save(settings.copy(selectedCharacterId = entry.id, skin = entry.skinIndex))
                            }
                            .padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.size(46.dp)) {
                            CharacterView(
                                state = CharacterState.Idle,
                                level = 0f,
                                walking = false,
                                skin = Skins.get(if (chosen) settings.skin else entry.skinIndex),
                                use3d = false,
                                characterEntry = entry,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = entry.name,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Text("Color Style", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Skins.all.forEachIndexed { idx, skin ->
                    Box(
                        Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(skin.primary)
                            .border(if (idx == settings.skin) 2.5.dp else 1.dp, if (idx == settings.skin) Color.White else Color(0x44FFFFFF), CircleShape)
                            .clickable { settingsVm.save(settings.copy(skin = idx)) }
                    )
                }
            }
        }

        val ready = mic && overlay
        if (wasKilledExternally && ready) {
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Assistant was stopped", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Android Force-stop or aggressive battery saver closed the floating avatar. Tap below to restart it.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Button(onClick = { OverlayService.start(context) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Tap to restart your assistant")
                }
            }
        }

        if (running) {
            OutlinedButton(onClick = { OverlayService.stop(context) }, modifier = Modifier.fillMaxWidth()) {
                Text("Stop Flowba overlay")
            }
        } else {
            Button(onClick = { OverlayService.start(context) }, enabled = ready, modifier = Modifier.fillMaxWidth()) {
                Text(if (ready) "Show Flowba creature on screen" else "Grant overlay + microphone below")
            }
        }

        // Visual How-To-Use Quick Guide so controls feel crystal clear
        GlassCard {
            Text("How Flowba Works", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GuideTile(
                    title = "Tap Character",
                    detail = "Opens half-circle spin wheel",
                    modifier = Modifier.weight(1f),
                )
                GuideTile(
                    title = "Hold Creature",
                    detail = "Speak & release to type",
                    modifier = Modifier.weight(1f),
                )
                GuideTile(
                    title = "Talk 1-to-1",
                    detail = "Auto-sends & replies aloud",
                    modifier = Modifier.weight(1f),
                )
            }
        }

        GlassCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (aiActive) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                    contentDescription = null,
                    tint = if (aiActive) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Flowba Voice & AI Engine", style = MaterialTheme.typography.titleMedium)
                    Text(
                        when {
                            BuildConfig.WHISPERFLOW_BACKEND_URL.isBlank() -> "Offline WhisperFlow formatting + phone control active."
                            settings.aiPolishEnabled -> "Always ready: 1-to-1 Talk, direct chat typing, bullet polish & phone control."
                            else -> "Direct speech mode active. Turn on Auto AI Polish anytime."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { settingsVm.save(settings.copy(aiPolishEnabled = !settings.aiPolishEnabled)) }) {
                    Text(if (settings.aiPolishEnabled) "AI Polish: ON" else "Enable Polish")
                }
                Button(onClick = onOpenChat) {
                    Text("Open Talk")
                }
                OutlinedButton(onClick = onOpenSettings) {
                    Text("Settings")
                }
            }
        }

        GlassCard {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { setupExpanded = !setupExpanded },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        if (ready) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                        contentDescription = null,
                        tint = if (ready) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            if (ready) "Device Setup Ready" else "Device Setup Required",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            if (setupExpanded) "Tap to collapse checklist" else "All core permissions active · Tap to review battery & OEM tips",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    if (setupExpanded) "Hide" else "Review",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            if (setupExpanded) {
                Spacer(Modifier.height(8.dp))
                steps.forEach { step ->
                    Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (step.done) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                            contentDescription = null,
                            tint = if (step.done) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(step.title, style = MaterialTheme.typography.bodyLarge)
                            Text(step.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (!step.done) {
                            TextButton(onClick = step.action) { Text(step.actionLabel) }
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    if (BuildConfig.HAS_ACCESSIBILITY_FEATURES) {
                        "If the Accessibility switch is greyed out (sideloaded app, Android 13+): " +
                            "Settings > Apps > Flowba AI > ⋮ > Allow restricted settings, then try again."
                    } else {
                        "Sideload Edition (Play Protect safe): Accessibility Service is omitted for friction-free browser installs. " +
                            "Dictation copies automatically to clipboard, or enable Flowba Voice Keyboard below for 1-tap direct typing."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { openBatterySettings(context) }) { Text("Battery: allow background running") }
            }
        }

        GlassCard {
            Text("Try it here", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = testText,
                onValueChange = { testText = it },
                label = { Text("Tap here, then hold Flowba creature to speak") },
                modifier = Modifier.fillMaxWidth()
            )
        }

        GlassCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (imeEnabled) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                    contentDescription = null,
                    tint = if (imeEnabled) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Fallback Keyboard (IME)", style = MaterialTheme.typography.titleMedium)
                    Text(
                        when {
                            imeSelected -> "WhisperFlow Voice Keyboard is enabled and currently active."
                            imeEnabled -> "Enabled! Switch to it whenever an app blocks accessibility typing."
                            else -> "Optional backup keyboard that types directly into any app without Accessibility."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    runCatching { context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
                }) {
                    Text(if (imeEnabled) "Keyboard settings" else "Enable keyboard")
                }
                Button(
                    onClick = {
                        context.getSystemService(InputMethodManager::class.java)?.showInputMethodPicker()
                    },
                    enabled = imeEnabled,
                ) {
                    Text("Switch keyboard")
                }
            }
        }

        GlassCard {
            Text("Assistant Tools", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onOpenChat,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("1-to-1 Talk")
                }
                Button(
                    onClick = { PhoneOperatorActivity.launch(context) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Phone Control")
                }
            }
        }

        GlassCard {
            Text("Try it here", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = testText,
                onValueChange = { testText = it },
                label = { Text("Tap here, then tap Flow on screen and speak") },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

        if (showA11yDisclosure) {
        AlertDialog(
            onDismissRequest = { showA11yDisclosure = false },
            title = { Text("Accessibility access") },
            text = {
                Text(
                    "Flowba AI uses Android's Accessibility service only to type the words you dictate " +
                        "into the text field you are using. It acts only when you hold or trigger the floating creature, " +
                        "never reads or types into password fields, and does not collect or send screen content."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showA11yDisclosure = false
                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }) { Text("Continue") }
            },
            dismissButton = { TextButton(onClick = { showA11yDisclosure = false }) { Text("Cancel") } }
        )
    }
}

private fun openBatterySettings(context: Context) {
    runCatching {
        context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
    }
}

@Composable
private fun GuideTile(
    title: String,
    detail: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0x16FFFFFF))
            .border(1.dp, Color(0x28FFFFFF), RoundedCornerShape(12.dp))
            .padding(9.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(title, style = MaterialTheme.typography.labelMedium, color = Color.White)
        Text(detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
