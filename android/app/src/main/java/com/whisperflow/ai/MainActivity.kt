package com.whisperflow.ai

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MailOutline
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import com.whisperflow.ai.core.design.WfBlack
import com.whisperflow.ai.core.design.WfPurple
import com.whisperflow.ai.core.design.WhisperFlowTheme
import com.whisperflow.ai.feature.auth.AuthViewModel
import com.whisperflow.ai.feature.chat.ChatScreen
import com.whisperflow.ai.feature.dashboard.DashboardScreen
import com.whisperflow.ai.feature.diagnostics.DiagnosticsScreen
import com.whisperflow.ai.feature.history.HistoryScreen
import com.whisperflow.ai.feature.settings.SettingsScreen
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val authViewModel: AuthViewModel by viewModels()

    private var openDiagnosticsSignal by mutableIntStateOf(0)
    private var openChatSignal by mutableIntStateOf(0)
    private var openSettingsSignal by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)
        setContent {
            WhisperFlowTheme {
                AppRoot(
                    openDiagnosticsSignal = openDiagnosticsSignal,
                    openChatSignal = openChatSignal,
                    openSettingsSignal = openSettingsSignal,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        val data: Uri? = intent.data
        if (data != null && data.scheme == "com.whisperflow.ai" && data.host == "auth") {
            authViewModel.handleOAuthCallback(data)
            openSettingsSignal++
            return
        }
        when {
            intent.getBooleanExtra(EXTRA_OPEN_DIAGNOSTICS, false) -> openDiagnosticsSignal++
            intent.getBooleanExtra(EXTRA_OPEN_CHAT, false) -> openChatSignal++
            intent.getBooleanExtra(EXTRA_OPEN_AUTH, false) -> openSettingsSignal++
        }
    }

    companion object {
        const val EXTRA_OPEN_DIAGNOSTICS = "extra_open_diagnostics"
        const val EXTRA_OPEN_CHAT = "extra_open_chat"
        const val EXTRA_OPEN_AUTH = "extra_open_auth"
    }
}

@Composable
private fun AppRoot(
    openDiagnosticsSignal: Int = 0,
    openChatSignal: Int = 0,
    openSettingsSignal: Int = 0,
) {
    var tab by rememberSaveable {
        mutableIntStateOf(
            when {
                openDiagnosticsSignal > 0 -> 4
                openChatSignal > 0 -> 1
                openSettingsSignal > 0 -> 3
                else -> 0
            }
        )
    }
    LaunchedEffect(openDiagnosticsSignal) { if (openDiagnosticsSignal > 0) tab = 4 }
    LaunchedEffect(openChatSignal) { if (openChatSignal > 0) tab = 1 }
    LaunchedEffect(openSettingsSignal) { if (openSettingsSignal > 0) tab = 3 }

    Scaffold(
        containerColor = Color.Transparent,
        modifier = Modifier.background(Brush.verticalGradient(listOf(WfBlack, WfPurple))),
        bottomBar = {
            NavigationBar(containerColor = Color(0xFF150C24)) {
                NavigationBarItem(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    icon = { Icon(Icons.Filled.Home, null) },
                    label = { Text("Home", maxLines = 1, softWrap = false, fontSize = 11.sp) },
                )
                NavigationBarItem(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    icon = { Icon(Icons.Filled.MailOutline, null) },
                    label = { Text("Chat", maxLines = 1, softWrap = false, fontSize = 11.sp) },
                )
                NavigationBarItem(
                    selected = tab == 2,
                    onClick = { tab = 2 },
                    icon = { Icon(Icons.AutoMirrored.Filled.List, null) },
                    label = { Text("History", maxLines = 1, softWrap = false, fontSize = 11.sp) },
                )
                NavigationBarItem(
                    selected = tab == 3,
                    onClick = { tab = 3 },
                    icon = { Icon(Icons.Filled.Settings, null) },
                    label = { Text("Settings", maxLines = 1, softWrap = false, fontSize = 11.sp) },
                )
                NavigationBarItem(
                    selected = tab == 4,
                    onClick = { tab = 4 },
                    icon = { Icon(Icons.Filled.Info, null) },
                    label = { Text("Status", maxLines = 1, softWrap = false, fontSize = 11.sp) },
                )
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding)) {
            when (tab) {
                0 -> DashboardScreen(
                    onOpenSettings = { tab = 3 },
                    onOpenChat = { tab = 1 },
                )
                1 -> ChatScreen()
                2 -> HistoryScreen()
                3 -> SettingsScreen()
                else -> DiagnosticsScreen()
            }
        }
    }
}
