package com.whisperflow.ai.feature.history

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.whisperflow.ai.core.design.GlassCard
import java.text.DateFormat
import java.util.Date

@Composable
fun HistoryScreen(vm: HistoryViewModel = hiltViewModel()) {
    val items by vm.items.collectAsState()
    val context = LocalContext.current

    if (items.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                "No dictations yet.\nHold the floating assistant and speak.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(32.dp)
            )
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("History", style = MaterialTheme.typography.headlineSmall)
                TextButton(onClick = { vm.clear() }) { Text("Clear all") }
            }
        }
        items(items, key = { it.id }) { d ->
            GlassCard {
                Text(d.finalText, style = MaterialTheme.typography.bodyLarge)
                if (d.translatedTo != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Original: ${d.originalText}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(6.dp))
                val meta = buildString {
                    append(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(d.createdAt)))
                    append(" · ").append(d.speechLanguage)
                    d.translatedTo?.let { append(" → ").append(it) }
                    d.targetPackage?.let { append(" · ").append(it) }
                    if (!d.inserted) append(" · not inserted")
                }
                Text(meta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row {
                    TextButton(onClick = { copy(context, d.finalText) }) { Text("Copy") }
                    TextButton(onClick = { vm.delete(d.id) }) { Text("Delete") }
                }
            }
        }
    }
}

private fun copy(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java)
        ?.setPrimaryClip(ClipData.newPlainText("WhisperFlow", text))
}
