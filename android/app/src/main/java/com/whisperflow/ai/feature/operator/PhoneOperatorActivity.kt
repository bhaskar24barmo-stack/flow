package com.whisperflow.ai.feature.operator

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.core.content.ContextCompat
import com.whisperflow.ai.core.design.WhisperFlowTheme
import com.whisperflow.ai.core.operator.CommandParser
import com.whisperflow.ai.core.operator.IntentActionExecutor
import com.whisperflow.ai.core.operator.OperatorActionType
import com.whisperflow.ai.core.operator.ValidatedAction
import com.whisperflow.ai.core.voice.AndroidSpeechEngine
import com.whisperflow.ai.core.voice.SpeechEngine
import com.whisperflow.ai.core.voice.SpeechError
import com.whisperflow.ai.data.SettingsRepository
import com.whisperflow.ai.data.db.OperatorLogDao
import com.whisperflow.ai.data.db.OperatorLogEntity
import com.whisperflow.ai.model.AppSettings
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import javax.inject.Inject

/**
 * Confirmation-gated Phone Operator screen.
 * Parses voice or typed commands into a strictly whitelisted action, always requires explicit
 * user confirmation before running, and persists an inspectable local action log.
 */
@AndroidEntryPoint
class PhoneOperatorActivity : ComponentActivity() {

    @Inject lateinit var commandParser: CommandParser
    @Inject lateinit var executor: IntentActionExecutor
    @Inject lateinit var operatorLogDao: OperatorLogDao
    @Inject lateinit var settingsRepository: SettingsRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            WhisperFlowTheme {
                PhoneOperatorSheet(
                    commandParser = commandParser,
                    executor = executor,
                    operatorLogDao = operatorLogDao,
                    settingsRepository = settingsRepository,
                    onClose = { finish() },
                )
            }
        }
    }

    companion object {
        fun launch(context: Context) {
            context.startActivity(
                Intent(context, PhoneOperatorActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
        }
    }
}

@Composable
private fun PhoneOperatorSheet(
    commandParser: CommandParser,
    executor: IntentActionExecutor,
    operatorLogDao: OperatorLogDao,
    settingsRepository: SettingsRepository,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by settingsRepository.settings.collectAsState(initial = AppSettings())
    val logs by operatorLogDao.observeRecent().collectAsState(initial = emptyList())

    var commandText by remember { mutableStateOf("") }
    var parsing by remember { mutableStateOf(false) }
    var listening by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var pendingAction by remember { mutableStateOf<Pair<String, ValidatedAction>?>(null) }

    val speechEngine = remember { AndroidSpeechEngine(context.applicationContext) }
    DisposableEffect(Unit) {
        onDispose { speechEngine.release() }
    }

    fun parseCommand(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return
        parsing = true
        statusMessage = null
        pendingAction = null
        scope.launch {
            commandParser.parse(trimmed)
                .onSuccess { validated ->
                    val needsConfirm = validated.command.action == OperatorActionType.DIAL_CALL ||
                        validated.command.action == OperatorActionType.COMPOSE_MESSAGE
                    if (needsConfirm) {
                        pendingAction = trimmed to validated
                        operatorLogDao.insert(
                            OperatorLogEntity(
                                createdAt = System.currentTimeMillis(),
                                rawCommand = trimmed,
                                actionType = validated.command.action.name,
                                summary = validated.summary,
                                status = "PROPOSED",
                                detail = "Awaiting user confirmation",
                            )
                        )
                    } else {
                        val execResult = executor.execute(validated, settings.operatorA11yFallbackConsented)
                        statusMessage = execResult.detail
                        operatorLogDao.insert(
                            OperatorLogEntity(
                                createdAt = System.currentTimeMillis(),
                                rawCommand = trimmed,
                                actionType = validated.command.action.name,
                                summary = validated.summary,
                                status = if (execResult.success) "EXECUTED" else "FAILED",
                                detail = execResult.detail,
                            )
                        )
                    }
                }
                .onFailure { err ->
                    statusMessage = err.message ?: "Command not allowed."
                    operatorLogDao.insert(
                        OperatorLogEntity(
                            createdAt = System.currentTimeMillis(),
                            rawCommand = trimmed,
                            actionType = "REJECTED",
                            summary = trimmed.take(80),
                            status = "FAILED",
                            detail = err.message ?: "Rejected by whitelist",
                        )
                    )
                }
            parsing = false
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
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text("Phone Control", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "Instant app launch (no permission nag) · Calls & SMS always ask first",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = onClose) { Text("Close") }
            }

            OutlinedTextField(
                value = commandText,
                onValueChange = { commandText = it },
                label = { Text("Command (e.g. 'Set timer for 5 minutes', 'Open Wi-Fi settings')") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        if (listening) {
                            listening = false
                            speechEngine.stopAndFinalize()
                        } else {
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
                                != PackageManager.PERMISSION_GRANTED
                            ) {
                                statusMessage = "Grant Microphone permission in Home first."
                                return@OutlinedButton
                            }
                            listening = true
                            statusMessage = "Listening for command..."
                            speechEngine.start(settings.speechLanguage, object : SpeechEngine.Listener {
                                override fun onPartial(text: String) {
                                    commandText = text
                                }

                                override fun onFinal(text: String) {
                                    listening = false
                                    commandText = text
                                    parseCommand(text)
                                }

                                override fun onError(error: SpeechError) {
                                    listening = false
                                    statusMessage = error.userMessage
                                }
                            })
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(if (listening) "Stop mic" else "Speak command")
                }

                Button(
                    onClick = { parseCommand(commandText) },
                    enabled = commandText.isNotBlank() && !parsing,
                    modifier = Modifier.weight(1f),
                ) {
                    if (parsing) {
                        CircularProgressIndicator(Modifier.height(16.dp).width(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Preview Action")
                    }
                }
            }

            statusMessage?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
            }

            pendingAction?.let { (raw, validated) ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0x333B82F6))
                        .border(1.dp, Color(0xFF60A5FA), RoundedCornerShape(16.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("Confirm Action", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(validated.summary, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Type: ${validated.command.action.label} · Parser: ${if (validated.usedAiParser) "Cloud AI + Whitelist" else "Local"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                pendingAction = null
                                scope.launch {
                                    operatorLogDao.insert(
                                        OperatorLogEntity(
                                            createdAt = System.currentTimeMillis(),
                                            rawCommand = raw,
                                            actionType = validated.command.action.name,
                                            summary = validated.summary,
                                            status = "CANCELLED",
                                            detail = "Cancelled by user",
                                        )
                                    )
                                }
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Cancel")
                        }
                        Button(
                            onClick = {
                                pendingAction = null
                                val execResult = executor.execute(validated, settings.operatorA11yFallbackConsented)
                                statusMessage = execResult.detail
                                scope.launch {
                                    operatorLogDao.insert(
                                        OperatorLogEntity(
                                            createdAt = System.currentTimeMillis(),
                                            rawCommand = raw,
                                            actionType = validated.command.action.name,
                                            summary = validated.summary,
                                            status = if (execResult.success) "CONFIRMED" else "FAILED",
                                            detail = execResult.detail,
                                        )
                                    )
                                }
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Confirm & Run")
                        }
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Action Log", style = MaterialTheme.typography.titleSmall)
                if (logs.isNotEmpty()) {
                    TextButton(onClick = { scope.launch { operatorLogDao.clear() } }) {
                        Text("Clear log")
                    }
                }
            }

            if (logs.isEmpty()) {
                Text(
                    "No commands run yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 200.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(logs, key = { it.id }) { item ->
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0x44000000))
                                .padding(8.dp)
                        ) {
                            Text(
                                "[${item.status}] ${item.summary}",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                "${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(item.createdAt))} · ${item.detail}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(0.dp))
        }
    }
}
