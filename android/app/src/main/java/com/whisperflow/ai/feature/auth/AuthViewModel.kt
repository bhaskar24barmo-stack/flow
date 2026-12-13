package com.whisperflow.ai.feature.auth

import android.content.Context
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.whisperflow.ai.core.auth.AuthRepository
import com.whisperflow.ai.core.auth.AuthSession
import com.whisperflow.ai.core.diagnostics.AppLogger
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AuthUiState(
    val session: AuthSession? = null,
    val email: String = "",
    val otpCode: String = "",
    val otpSent: Boolean = false,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
    val isSupabaseConfigured: Boolean = false,
    val isBackendConfigured: Boolean = false,
)

@HiltViewModel
class AuthViewModel @Inject constructor(
    private val authRepository: AuthRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        AuthUiState(
            session = authRepository.session.value,
            isSupabaseConfigured = authRepository.isSupabaseConfigured,
            isBackendConfigured = authRepository.isBackendConfigured,
        )
    )
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            authRepository.session.collect { session ->
                _uiState.update { it.copy(session = session) }
            }
        }
    }

    fun onEmailChanged(email: String) {
        _uiState.update { it.copy(email = email, errorMessage = null) }
    }

    fun onOtpCodeChanged(code: String) {
        _uiState.update { it.copy(otpCode = code, errorMessage = null) }
    }

    fun sendEmailOtp() {
        val email = _uiState.value.email.trim()
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, statusMessage = null) }
            authRepository.sendEmailOtp(email)
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            otpSent = true,
                            statusMessage = "6-digit code sent to $email",
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isLoading = false, errorMessage = err.message ?: "Failed to send OTP")
                    }
                }
        }
    }

    fun verifyEmailOtp() {
        val state = _uiState.value
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, statusMessage = null) }
            authRepository.verifyEmailOtp(state.email, state.otpCode)
                .onSuccess { session ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            otpCode = "",
                            otpSent = false,
                            statusMessage = "Signed in as ${session.email ?: "user"}",
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isLoading = false, errorMessage = err.message ?: "Invalid verification code")
                    }
                }
        }
    }

    fun signInWithGoogle(activityContext: Context) {
        val webClientId = authRepository.googleWebClientId
        if (webClientId.isBlank()) {
            launchGoogleOAuthCustomTab(activityContext)
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, statusMessage = null) }
            try {
                val credentialManager = CredentialManager.create(activityContext)
                val googleIdOption = GetGoogleIdOption.Builder()
                    .setFilterByAuthorizedAccounts(false)
                    .setServerClientId(webClientId)
                    .build()
                val request = GetCredentialRequest.Builder()
                    .addCredentialOption(googleIdOption)
                    .build()
                val result = credentialManager.getCredential(activityContext, request)
                val cred = result.credential
                if (cred is CustomCredential && cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    val googleCred = GoogleIdTokenCredential.createFrom(cred.data)
                    authRepository.signInWithGoogleIdToken(googleCred.idToken)
                        .onSuccess { session ->
                            _uiState.update {
                                it.copy(
                                    isLoading = false,
                                    statusMessage = "Signed in as ${session.email ?: "Google user"}",
                                )
                            }
                        }
                        .onFailure { err ->
                            _uiState.update {
                                it.copy(isLoading = false, errorMessage = err.message ?: "Google sign-in failed")
                            }
                        }
                } else {
                    _uiState.update { it.copy(isLoading = false) }
                    launchGoogleOAuthCustomTab(activityContext)
                }
            } catch (_: GetCredentialCancellationException) {
                _uiState.update { it.copy(isLoading = false) }
            } catch (e: GetCredentialException) {
                AppLogger.w(TAG, "CredentialManager failed; falling back to Supabase OAuth PKCE", e)
                _uiState.update { it.copy(isLoading = false) }
                launchGoogleOAuthCustomTab(activityContext)
            }
        }
    }

    fun handleOAuthCallback(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, statusMessage = null) }
            authRepository.handleOAuthCallbackUri(uri.toString())
                .onSuccess { session ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            statusMessage = "Signed in as ${session.email ?: "user"}",
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isLoading = false, errorMessage = err.message ?: "OAuth sign-in failed")
                    }
                }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, statusMessage = null) }
            authRepository.signOut()
            _uiState.update {
                it.copy(
                    isLoading = false,
                    otpSent = false,
                    otpCode = "",
                    statusMessage = "Signed out",
                )
            }
        }
    }

    fun deleteCloudData() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, statusMessage = null) }
            authRepository.deleteCloudDataAndSignOut()
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            otpSent = false,
                            otpCode = "",
                            statusMessage = "Cloud data deleted and signed out.",
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = err.message ?: "Could not delete cloud data.",
                        )
                    }
                }
        }
    }

    private fun launchGoogleOAuthCustomTab(context: Context) {
        authRepository.prepareGoogleOAuthUrl()
            .onSuccess { url ->
                runCatching {
                    CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse(url))
                }.onFailure { err ->
                    _uiState.update {
                        it.copy(errorMessage = err.message ?: "Could not open browser for Google sign-in.")
                    }
                }
            }
            .onFailure { err ->
                _uiState.update {
                    it.copy(errorMessage = err.message ?: "Supabase auth is not configured.")
                }
            }
    }

    private companion object {
        const val TAG = "AuthViewModel"
    }
}
