package com.whisperflow.ai.feature.chat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.whisperflow.ai.core.design.GlassCard
import com.whisperflow.ai.core.design.WfBlue
import com.whisperflow.ai.core.design.WfViolet
import com.whisperflow.ai.data.db.ChatMessageEntity
import com.whisperflow.ai.feature.auth.AuthAccountCard

@Composable
fun ChatScreen(
    vm: ChatViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val state by vm.uiState.collectAsState()
    var inputText by remember { mutableStateOf("") }
    var showConversationsMenu by remember { mutableStateOf(false) }
    var showAuthCard by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(state.messages.size, state.streamingReply.length) {
        val count = state.messages.size + if (state.streamingReply.isNotEmpty()) 1 else 0
        if (count > 0) {
            listState.animateScrollToItem(count - 1)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Header + conversation switcher + new chat
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(modifier = Modifier.weight(1f)) {
                val activeTitle = state.conversations
                    .firstOrNull { it.id == state.activeConversationId }
                    ?.title ?: "AI Assistant"
                OutlinedButton(
                    onClick = { showConversationsMenu = true },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = "$activeTitle ▾",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                DropdownMenu(
                    expanded = showConversationsMenu,
                    onDismissRequest = { showConversationsMenu = false },
                ) {
                    if (state.conversations.isEmpty()) {
                        DropdownMenuItem(
                            text = { Text("No saved chats yet") },
                            onClick = { showConversationsMenu = false },
                        )
                    } else {
                        state.conversations.forEach { conv ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        conv.title,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                trailingIcon = {
                                    IconButton(
                                        onClick = { vm.deleteConversation(conv.id) },
                                        modifier = Modifier.size(28.dp),
                                    ) {
                                        Icon(Icons.Filled.Delete, contentDescription = "Delete chat", modifier = Modifier.size(16.dp))
                                    }
                                },
                                onClick = {
                                    showConversationsMenu = false
                                    vm.selectConversation(conv.id)
                                },
                            )
                        }
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state.isSpeaking) {
                    TextButton(onClick = vm::stopSpeaking) {
                        Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Stop TTS")
                    }
                }
                if (state.conversations.isNotEmpty()) {
                    TextButton(onClick = vm::clearAllHistory) {
                        Text("Clear")
                    }
                }
                OutlinedButton(
                    onClick = vm::startNewConversation,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("New")
                }
            }
        }

        // Signed-out / Auth card prompt
        if (!state.isSignedIn || showAuthCard) {
            if (!state.isSignedIn && !showAuthCard) {
                GlassCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("Cloud AI requires sign-in", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Sign in to chat or rewrite. Dictation & on-device translation stay available offline.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        OutlinedButton(onClick = { showAuthCard = true }) {
                            Text("Sign in")
                        }
                    }
                }
            } else {
                AuthAccountCard(compactHeader = "Sign in to Cloud AI")
                if (state.isSignedIn) {
                    TextButton(onClick = { showAuthCard = false }) { Text("Hide account card") }
                }
            }
        }

        if (!state.statusBanner.isNullOrBlank()) {
            Text(
                text = state.statusBanner!!,
                style = MaterialTheme.typography.labelMedium,
                color = WfBlue,
            )
        }

        if (!state.errorMessage.isNullOrBlank()) {
            GlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = state.errorMessage!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = vm::clearMessages, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Filled.Close, contentDescription = "Dismiss", modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        // Messages list
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (state.messages.isEmpty() && state.streamingReply.isEmpty()) {
                item {
                    GlassCard {
                        Text("Ask WhisperFlow AI", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Draft replies, summarize dictated notes, or rewrite messages — then tap " +
                                "\"Insert into focused app\" or Copy.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Local model status: ${state.localModelInfo}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            items(state.messages, key = { it.id }) { msg ->
                ChatMessageBubble(
                    message = msg,
                    onCopy = {
                        copyToClipboard(context, msg.content)
                        Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
                    },
                    onSpeak = { vm.speakText(msg.content) },
                    onInsertIntoFocusedApp = { vm.insertIntoFocusedApp(msg.content) },
                )
            }

            if (state.isStreaming || state.streamingReply.isNotEmpty()) {
                item(key = "streaming") {
                    ChatMessageBubble(
                        message = ChatMessageEntity(
                            id = "streaming",
                            conversationId = state.activeConversationId.orEmpty(),
                            role = "assistant",
                            content = state.streamingReply.ifEmpty { "Thinking..." },
                            createdAt = 0L,
                        ),
                        isStreaming = true,
                        onCopy = {},
                        onSpeak = {},
                        onInsertIntoFocusedApp = {},
                    )
                }
            }
        }

        // Input row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = { Text("Ask anything...") },
                modifier = Modifier.weight(1f),
                maxLines = 4,
            )
            if (state.isStreaming) {
                IconButton(onClick = vm::cancelStreaming) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                }
            } else {
                IconButton(
                    onClick = {
                        val toSend = inputText.trim()
                        if (toSend.isNotEmpty()) {
                            inputText = ""
                            vm.sendMessage(toSend)
                        }
                    },
                    enabled = inputText.isNotBlank(),
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Send",
                        tint = if (inputText.isNotBlank()) WfBlue else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatMessageBubble(
    message: ChatMessageEntity,
    isStreaming: Boolean = false,
    onCopy: () -> Unit,
    onSpeak: () -> Unit,
    onInsertIntoFocusedApp: () -> Unit,
) {
    val isUser = message.role == "user"
    val shape = RoundedCornerShape(18.dp)
    val bgBrush = if (isUser) {
        Brush.linearGradient(listOf(WfViolet.copy(alpha = 0.55f), Color(0x663B1D7A)))
    } else {
        Brush.linearGradient(listOf(Color(0x22FFFFFF), Color(0x0DFFFFFF)))
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.9f)
                .clip(shape)
                .background(bgBrush)
                .border(
                    1.dp,
                    if (isUser) WfViolet.copy(alpha = 0.65f) else Color(0x33A78BFA),
                    shape,
                )
                .padding(12.dp),
        ) {
            Text(
                text = if (isUser) "You" else "WhisperFlow AI",
                style = MaterialTheme.typography.labelSmall,
                color = if (isUser) Color(0xFFD8B4FE) else WfBlue,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = message.content,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White,
            )
            if (!isUser && !isStreaming && message.content.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = onCopy,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.height(30.dp),
                    ) {
                        Text("Copy", style = MaterialTheme.typography.labelSmall)
                    }
                    TextButton(
                        onClick = onSpeak,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.height(30.dp),
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(2.dp))
                        Text("Speak", style = MaterialTheme.typography.labelSmall)
                    }
                    TextButton(
                        onClick = onInsertIntoFocusedApp,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.height(30.dp),
                    ) {
                        Text("Insert into focused app", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

private fun copyToClipboard(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java)
        ?.setPrimaryClip(ClipData.newPlainText("WhisperFlow AI", text))
}
