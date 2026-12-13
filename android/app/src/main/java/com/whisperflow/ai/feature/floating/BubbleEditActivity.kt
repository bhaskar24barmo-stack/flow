package com.whisperflow.ai.feature.floating

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.whisperflow.ai.core.design.WhisperFlowTheme
import com.whisperflow.ai.core.text.TextCleaner
import com.whisperflow.ai.service.overlay.OverlayService
import dagger.hilt.android.AndroidEntryPoint

/**
 * Lightweight translucent dialog-style Activity for editing a dictated draft with the system IME.
 *
 * Why a separate Activity instead of editing directly inside the floating overlay?
 * Android's `TYPE_APPLICATION_OVERLAY` windows with `FLAG_NOT_FOCUSABLE` cannot bind an IME
 * keyboard, and toggling focusability on an overlay window is unreliable across OEMs and steals
 * target-app focus. Launching a translucent `adjustResize` Activity cleanly hands keyboard focus
 * to the user, then sends the edited text back to [OverlayService].
 */
@AndroidEntryPoint
class BubbleEditActivity : ComponentActivity() {

    private var dispatchedResult = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val initialText = intent.getStringExtra(EXTRA_TEXT).orEmpty()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                restoreBubbleAndFinish()
            }
        })

        setContent {
            WhisperFlowTheme {
                var text by remember { mutableStateOf(initialText) }
                val focusRequester = remember { FocusRequester() }

                LaunchedEffect(Unit) {
                    focusRequester.requestFocus()
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0x99000000))
                        .imePadding()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { restoreBubbleAndFinish() }
                        .padding(16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    val shape = RoundedCornerShape(24.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(Brush.linearGradient(listOf(Color(0xFF150C24), Color(0xFF21123D))))
                            .border(1.dp, Color(0x66A78BFA), shape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {}
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text("Edit dictation", style = MaterialTheme.typography.titleMedium)

                        OutlinedTextField(
                            value = text,
                            onValueChange = { text = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester),
                            minLines = 3,
                            maxLines = 8,
                            label = { Text("Dictated text") },
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedButton(onClick = { text = TextCleaner.clean(text) }) {
                                Text("Clean")
                            }
                            TextButton(onClick = { restoreBubbleAndFinish() }) {
                                Text("Cancel")
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            OutlinedButton(
                                onClick = { sendResultAndFinish(text, insertNow = false) },
                                enabled = text.isNotBlank(),
                            ) {
                                Text("Update bubble")
                            }
                            Spacer(Modifier.width(8.dp))
                            Button(
                                onClick = { sendResultAndFinish(text, insertNow = true) },
                                enabled = text.isNotBlank(),
                            ) {
                                Text("Insert now")
                            }
                        }
                    }
                }
            }
        }
    }

    private fun sendResultAndFinish(text: String, insertNow: Boolean) {
        dispatchedResult = true
        OverlayService.deliverBubbleEditResult(this, text, insertNow)
        finish()
    }

    private fun restoreBubbleAndFinish() {
        if (!dispatchedResult) {
            dispatchedResult = true
            OverlayService.restoreBubble(this)
        }
        finish()
    }

    companion object {
        const val EXTRA_TEXT = "extra_text"

        fun launch(context: Context, text: String) {
            val intent = Intent(context, BubbleEditActivity::class.java)
                .putExtra(EXTRA_TEXT, text)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            context.startActivity(intent)
        }
    }
}
