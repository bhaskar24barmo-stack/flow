package com.whisperflow.ai.feature.settings

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.whisperflow.ai.core.design.GlassCard
import com.whisperflow.ai.core.design.Skins
import com.whisperflow.ai.core.diagnostics.CrashReporter
import com.whisperflow.ai.core.text.Blocklist
import com.whisperflow.ai.feature.auth.AuthAccountCard
import com.whisperflow.ai.feature.floating.CharacterManifestLoader
import com.whisperflow.ai.feature.floating.CharacterView
import com.whisperflow.ai.model.CharacterState
import com.whisperflow.ai.model.Languages

private data class InstalledAppInfo(val label: String, val packageName: String)

@Composable
fun SettingsScreen(vm: SettingsViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val s by vm.settings.collectAsState()
    val dataStatus by vm.dataStatus.collectAsState()
    val ttsVoices by vm.availableVoices.collectAsState()
    val characterEntries = remember(context) { CharacterManifestLoader.loadFromAssets(context) }
    var sizeDraft by remember(s.characterSizeDp) { mutableFloatStateOf(s.characterSizeDp.toFloat()) }
    var opacityDraft by remember(s.avatarOpacity) { mutableFloatStateOf(s.avatarOpacity) }
    var ttsSpeedDraft by remember(s.ttsSpeed) { mutableFloatStateOf(s.ttsSpeed) }
    var customPkg by remember { mutableStateOf("") }
    var pkgError by remember { mutableStateOf<String?>(null) }
    var showAppPicker by remember { mutableStateOf(false) }
    var showWipeConfirm by remember { mutableStateOf(false) }
    var showOemGuide by remember { mutableStateOf(false) }
    var crashLogDialogText by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineSmall)

        AuthAccountCard()

        GlassCard {
            Text("Cloud AI & Voice Replies", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("Speak AI replies aloud (TTS)")
                    Text(
                        "Reads Cloud AI chat & rewrite replies aloud while the character animates Speaking.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = s.voiceRepliesEnabled,
                    onCheckedChange = { vm.save(s.copy(voiceRepliesEnabled = it)) },
                )
            }
            Spacer(Modifier.height(8.dp))
            DropdownSetting(
                label = "TTS language",
                options = listOf(
                    "English (India)" to "en-IN",
                    "English (US)" to "en-US",
                    "Hindi" to "hi-IN",
                ),
                selected = s.ttsLanguageTag,
                onSelect = { vm.save(s.copy(ttsLanguageTag = it)) }
            )
            Spacer(Modifier.height(6.dp))
            val voiceOptions = listOf("System Default" to "") + ttsVoices.map { it to it }
            DropdownSetting(
                label = "TTS voice",
                options = voiceOptions,
                selected = s.ttsVoiceName,
                onSelect = { vm.save(s.copy(ttsVoiceName = it)) }
            )
            Spacer(Modifier.height(6.dp))
            Text("TTS speed: ${"%.2f".format(ttsSpeedDraft)}x")
            Slider(
                value = ttsSpeedDraft,
                onValueChange = { ttsSpeedDraft = it },
                onValueChangeFinished = { vm.save(s.copy(ttsSpeed = ttsSpeedDraft.coerceIn(0.75f, 1.5f))) },
                valueRange = 0.75f..1.5f
            )
            Spacer(Modifier.height(6.dp))
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("Hands-free Talk mode")
                    Text(
                        "Off by default. When on during Talk mode, re-arms the mic after each reply with a visible mic indicator & 1-tap Stop.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = s.handsFreeTalkEnabled,
                    onCheckedChange = { vm.save(s.copy(handsFreeTalkEnabled = it)) },
                )
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = vm::clearConversationHistory) {
                Text("Clear conversation history")
            }
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("Cloud sync (opt-in)")
                    Text(
                        "Off by default. When on and signed in, conversations and dictations sync to your Supabase account.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = s.cloudSyncEnabled,
                    onCheckedChange = { vm.save(s.copy(cloudSyncEnabled = it)) },
                )
            }
        }

        GlassCard {
            Text("Voice & Dictation", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            DropdownSetting(
                label = "I speak",
                options = Languages.speech.map { it.label to it.speechTag },
                selected = s.speechLanguage,
                onSelect = { vm.save(s.copy(speechLanguage = it)) }
            )
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("Auto-insert without preview")
                    Text(
                        "Off: shows an editable preview bubble first. On: types immediately on release.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = s.autoInsert, onCheckedChange = { vm.save(s.copy(autoInsert = it)) })
            }
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("Auto AI Polish (OpenRouter)")
                    Text(
                        "Removes filler words (um, uh), fixes punctuation & formatting, and handles spoken self-corrections automatically.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = s.aiPolishEnabled, onCheckedChange = { vm.save(s.copy(aiPolishEnabled = it)) })
            }
            Spacer(Modifier.height(8.dp))
            DropdownSetting(
                label = "Speech engine",
                options = listOf("Cloud (Groq)" to "cloud", "Device" to "device"),
                selected = if (s.useGroqWhisper) "cloud" else "device",
                onSelect = { vm.save(s.copy(useGroqWhisper = it == "cloud")) }
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Cloud (Groq) records 16 kHz mono audio and uses whisper-large-v3-turbo via our backend; falls back automatically to Device when offline.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        GlassCard {
            Text("Translation", style = MaterialTheme.typography.titleMedium)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Translate before inserting")
                Switch(checked = s.translateEnabled, onCheckedChange = { vm.save(s.copy(translateEnabled = it)) })
            }
            if (s.translateEnabled) {
                Spacer(Modifier.height(8.dp))
                DropdownSetting(
                    label = "Translate into",
                    options = Languages.targets.map { it.label to it.mlKitCode },
                    selected = s.targetLanguage,
                    onSelect = { vm.save(s.copy(targetLanguage = it)) }
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Language models (about 30 MB each) download once, then work offline.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        GlassCard {
            Text("Character", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Text("Color Palette")
            Row(
                Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Skins.all.forEachIndexed { i, skin ->
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(skin.primary)
                            .border(if (i == s.skin) 3.dp else 1.dp, if (i == s.skin) Color.White else Color(0x44FFFFFF), CircleShape)
                            .clickable { vm.save(s.copy(skin = i)) }
                    )
                }
            }
            Text("Size: ${sizeDraft.toInt()} dp")
            Slider(
                value = sizeDraft,
                onValueChange = { sizeDraft = it },
                onValueChangeFinished = { vm.save(s.copy(characterSizeDp = sizeDraft.toInt().coerceIn(70, 150))) },
                valueRange = 70f..150f
            )
            Text("Opacity: ${(opacityDraft * 100).toInt()}%")
            Slider(
                value = opacityDraft,
                onValueChange = { opacityDraft = it },
                onValueChangeFinished = { vm.save(s.copy(avatarOpacity = opacityDraft.coerceIn(0.35f, 1f))) },
                valueRange = 0.35f..1.0f
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Roam around the screen")
                Switch(checked = s.roamingEnabled, onCheckedChange = { vm.save(s.copy(roamingEnabled = it)) })
            }
            if (s.roamingEnabled) {
                Spacer(Modifier.height(6.dp))
                DropdownSetting(
                    label = "Roaming behavior",
                    options = listOf(
                        "Playful (Edges & Corners)" to "playful",
                        "Calm (Side Edges Only)" to "calm",
                    ),
                    selected = s.roamStyle,
                    onSelect = { vm.save(s.copy(roamStyle = it)) },
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("3D Character (Filament)")
                    Text(
                        "Renders GLB models with automatic 2D fallback on unsupported GPUs.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = s.renderer3dEnabled, onCheckedChange = { vm.save(s.copy(renderer3dEnabled = it)) })
            }
            Spacer(Modifier.height(8.dp))
            Text("Character Picker", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            characterEntries.forEach { entry ->
                val selected = entry.id == s.selectedCharacterId
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .border(
                            width = if (selected) 2.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary else Color(0x33FFFFFF),
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                        )
                        .clickable { vm.save(s.copy(selectedCharacterId = entry.id, skin = entry.skinIndex)) }
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(48.dp)) {
                        CharacterView(
                            state = CharacterState.Idle,
                            level = 0f,
                            walking = false,
                            skin = Skins.get(entry.skinIndex),
                            use3d = false,
                            characterEntry = entry,
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(entry.name, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            entry.description.ifBlank { entry.file },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        if (selected) "Selected" else "Use",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        GlassCard {
            Text("Intelligence, Privacy & Data", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            if (com.whisperflow.ai.BuildConfig.HAS_ACCESSIBILITY_FEATURES) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("Screen Intelligence consent")
                        Text(
                            "Off until you opt in. Redacts passwords/OTPs before AI analysis.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = s.screenIntelligenceConsented,
                        onCheckedChange = { vm.save(s.copy(screenIntelligenceConsented = it)) },
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("Operator Accessibility fallback")
                        Text(
                            "Only used if no official Android Intent exists (still asks confirmation).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = s.operatorA11yFallbackConsented,
                        onCheckedChange = { vm.save(s.copy(operatorA11yFallbackConsented = it)) },
                    )
                }
                Spacer(Modifier.height(6.dp))
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("Opt-in crash reporting (local)")
                    Text(
                        "Off by default. Saves redacted stack traces locally without user speech.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = s.crashReportingEnabled,
                    onCheckedChange = { vm.save(s.copy(crashReportingEnabled = it)) },
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    vm.exportAllData { json ->
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "application/json"
                            putExtra(Intent.EXTRA_SUBJECT, "WhisperFlow AI Data Export")
                            putExtra(Intent.EXTRA_TEXT, json)
                        }
                        runCatching {
                            context.startActivity(Intent.createChooser(sendIntent, "Export WhisperFlow Data"))
                        }
                    }
                }) {
                    Text("Export JSON")
                }
                OutlinedButton(onClick = { showWipeConfirm = true }) {
                    Text("Delete local data")
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { showOemGuide = true }) {
                    Text("OEM Battery & Autostart Guide")
                }
                TextButton(onClick = {
                    val logs = CrashReporter.readReports(context)
                    crashLogDialogText = logs.ifBlank { "No crash reports recorded." }
                }) {
                    Text("View crash log")
                }
            }
            dataStatus?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
            }
        }

        GlassCard {
            Text("Per-App Blocklist", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("Enforce blocklist")
                    Text(
                        "WhisperFlow skips blocked banking and password apps before reading or typing anything.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = s.blocklistEnabled, onCheckedChange = { vm.save(s.copy(blocklistEnabled = it)) })
            }

            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = customPkg,
                    onValueChange = {
                        customPkg = it
                        pkgError = null
                    },
                    label = { Text("Package ID (e.g. com.bank.app)") },
                    singleLine = true,
                    isError = pkgError != null,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Button(onClick = {
                    val updated = Blocklist.addPackage(s.blockedPackages, customPkg)
                    if (updated == null) {
                        pkgError = "Enter a valid package ID (e.g. com.example.app)"
                    } else {
                        vm.save(s.copy(blockedPackages = updated))
                        customPkg = ""
                        pkgError = null
                    }
                }) {
                    Text("Add")
                }
            }
            if (pkgError != null) {
                Text(pkgError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
            }

            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { showAppPicker = true }) {
                    Text("Pick installed app")
                }
                TextButton(onClick = { vm.save(s.copy(blockedPackages = Blocklist.DEFAULT_PACKAGES)) }) {
                    Text("Reset defaults")
                }
            }

            Spacer(Modifier.height(8.dp))
            if (s.blockedPackages.isEmpty()) {
                Text(
                    "No apps blocked.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                val sorted = remember(s.blockedPackages) { s.blockedPackages.sorted() }
                sorted.forEach { pkg ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(pkg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        IconButton(
                            onClick = { vm.save(s.copy(blockedPackages = Blocklist.removePackage(s.blockedPackages, pkg))) },
                            modifier = Modifier.size(30.dp),
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Remove $pkg", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }

    if (showAppPicker) {
        val installedApps = remember(context) { loadLaunchableApps(context) }
        var query by remember { mutableStateOf("") }
        val filtered = remember(installedApps, query) {
            val q = query.trim().lowercase()
            if (q.isEmpty()) installedApps
            else installedApps.filter { it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q) }
        }
        AlertDialog(
            onDismissRequest = { showAppPicker = false },
            title = { Text("Block an installed app") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text("Search apps") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    LazyColumn(modifier = Modifier.heightIn(max = 300.dp)) {
                        items(filtered, key = { it.packageName }) { app ->
                            val already = Blocklist.isBlocked(app.packageName, s.blockedPackages, enabled = true)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val next = if (already) {
                                            Blocklist.removePackage(s.blockedPackages, app.packageName)
                                        } else {
                                            s.blockedPackages + app.packageName.lowercase()
                                        }
                                        vm.save(s.copy(blockedPackages = next))
                                    }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(app.label, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        app.packageName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Text(
                                    if (already) "Blocked" else "Add",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (already) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAppPicker = false }) { Text("Done") }
            },
        )
    }

    if (showWipeConfirm) {
        AlertDialog(
            onDismissRequest = { showWipeConfirm = false },
            title = { Text("Delete all local data?") },
            text = { Text("This clears all on-device dictations, chat conversations, operator action logs, and local crash reports.") },
            confirmButton = {
                Button(onClick = {
                    showWipeConfirm = false
                    vm.wipeAllLocalData()
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { showWipeConfirm = false }) { Text("Cancel") }
            },
        )
    }

    if (showOemGuide) {
        AlertDialog(
            onDismissRequest = { showOemGuide = false },
            title = { Text("OEM Battery & Autostart Guide") },
            text = {
                Text(
                    "Android 10–15 OEM tips so the floating assistant is not killed in the background:\n\n" +
                        "• Samsung (One UI): Settings > Apps > WhisperFlow AI > Battery > Unrestricted (exclude from Sleeping apps).\n" +
                        "• Xiaomi (MIUI / HyperOS): App info > Battery saver = No restrictions, enable Autostart, and allow 'Display pop-up windows while running in background'.\n" +
                        "• Oppo / Realme / Vivo: App info > Battery usage > Allow background activity & Auto-launch, and lock WhisperFlow in Recents.\n" +
                        "• Android 13+ sideloads: App info > ⋮ > Allow restricted settings before turning on Accessibility."
                )
            },
            confirmButton = {
                TextButton(onClick = { showOemGuide = false }) { Text("Got it") }
            },
        )
    }

    crashLogDialogText?.let { logContent ->
        AlertDialog(
            onDismissRequest = { crashLogDialogText = null },
            title = { Text("Local Crash Log") },
            text = {
                Box(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
                    Text(logContent, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = { crashLogDialogText = null }) { Text("Close") }
            },
            dismissButton = {
                TextButton(onClick = {
                    CrashReporter.clearReports(context)
                    crashLogDialogText = null
                }) { Text("Clear") }
            },
        )
    }
}

private fun loadLaunchableApps(context: android.content.Context): List<InstalledAppInfo> {
    val pm = context.packageManager
    val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return runCatching {
        pm.queryIntentActivities(launcherIntent, 0)
            .mapNotNull { ri ->
                val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg == context.packageName) return@mapNotNull null
                val label = ri.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
                InstalledAppInfo(label = label, packageName = pkg)
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }.getOrDefault(emptyList())
}

@Composable
private fun DropdownSetting(
    label: String,
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val current = options.firstOrNull { it.second == selected }?.first ?: selected
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label)
        Box {
            OutlinedButton(onClick = { expanded = true }) { Text(current) }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { (name, value) ->
                    DropdownMenuItem(text = { Text(name) }, onClick = {
                        expanded = false
                        onSelect(value)
                    })
                }
            }
        }
    }
}
