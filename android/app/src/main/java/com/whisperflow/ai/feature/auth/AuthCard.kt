package com.whisperflow.ai.feature.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.whisperflow.ai.core.design.GlassCard

@Composable
fun AuthAccountCard(
    vm: AuthViewModel = hiltViewModel(),
    compactHeader: String = "Account & Cloud AI",
) {
    val context = LocalContext.current
    val state by vm.uiState.collectAsState()
    var showDeleteConfirm by remember { mutableStateOf(false) }

    GlassCard {
        Text(compactHeader, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))

        if (!state.isSupabaseConfigured) {
            Text(
                "Supabase keys are not set in android/local.properties. " +
                    "On-device dictation & ML Kit translation work offline without an account.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@GlassCard
        }

        val session = state.session
        if (session != null) {
            Text(
                text = "Signed in as ${session.email ?: session.userId}",
                style = MaterialTheme.typography.bodyMedium,
            )
            if (!state.isBackendConfigured) {
                Spacer(Modifier.height(4.dp))
                Text(
                    "Note: WHISPERFLOW_BACKEND_URL is not set in local.properties yet.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { vm.signOut() },
                    enabled = !state.isLoading,
                ) {
                    Text("Sign out")
                }
                TextButton(
                    onClick = { showDeleteConfirm = true },
                    enabled = !state.isLoading,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Text("Delete cloud data")
                }
            }
        } else {
            Text(
                "Sign in to unlock Cloud AI Chat and Rewrite. Dictation & ML Kit translation always work offline.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))

            OutlinedTextField(
                value = state.email,
                onValueChange = vm::onEmailChanged,
                label = { Text("Email address") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.isLoading,
            )
            Spacer(Modifier.height(8.dp))

            if (state.otpSent) {
                OutlinedTextField(
                    value = state.otpCode,
                    onValueChange = vm::onOtpCodeChanged,
                    label = { Text("Verification code (OTP)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.isLoading,
                )
                Spacer(Modifier.height(8.dp))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.otpSent) {
                    Button(
                        onClick = { vm.verifyEmailOtp() },
                        enabled = !state.isLoading && state.otpCode.isNotBlank(),
                    ) {
                        if (state.isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                        }
                        Text("Verify & Sign in")
                    }
                    TextButton(
                        onClick = { vm.sendEmailOtp() },
                        enabled = !state.isLoading,
                    ) {
                        Text("Resend")
                    }
                } else {
                    Button(
                        onClick = { vm.sendEmailOtp() },
                        enabled = !state.isLoading && state.email.isNotBlank(),
                    ) {
                        if (state.isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                        }
                        Text("Send email code")
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { vm.signInWithGoogle(context) },
                enabled = !state.isLoading,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Continue with Google")
            }
        }

        if (!state.statusMessage.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = state.statusMessage!!,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary,
            )
        }
        if (!state.errorMessage.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = state.errorMessage!!,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete cloud data?") },
            text = {
                Text(
                    "This permanently deletes your synced conversations, messages, and dictations from the cloud " +
                        "and signs you out. Local history on this device is kept until you clear it."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        vm.deleteCloudData()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Text("Delete & Sign out")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            },
        )
    }
}
