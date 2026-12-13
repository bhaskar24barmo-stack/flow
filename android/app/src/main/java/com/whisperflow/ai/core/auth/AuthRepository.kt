package com.whisperflow.ai.core.auth

import com.whisperflow.ai.core.diagnostics.AppLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Owns the user's Supabase session, Keystore-encrypted persistence, PKCE Google OAuth state,
 * and single-flight access-token refresh.
 */
@Singleton
class AuthRepository @Inject constructor(
    private val remote: AuthRemoteClient,
    private val tokenStore: TokenStore,
    private val config: AppConfig,
    private val clockEpochSec: () -> Long = { System.currentTimeMillis() / 1000L },
) : AccessTokenProvider {

    private val refreshMutex = Mutex()
    private val _session = MutableStateFlow(tokenStore.readSession())
    val session: StateFlow<AuthSession?> = _session.asStateFlow()

    val isSupabaseConfigured: Boolean
        get() = config.isSupabaseConfigured

    val isBackendConfigured: Boolean
        get() = config.isBackendConfigured

    val googleWebClientId: String
        get() = config.googleWebClientId

    suspend fun sendEmailOtp(email: String): Result<Unit> {
        val trimmed = email.trim()
        if (trimmed.isBlank() || !trimmed.contains('@')) {
            return Result.failure(AuthException(message = "Enter a valid email address."))
        }
        return remote.sendEmailOtp(trimmed)
    }

    suspend fun verifyEmailOtp(email: String, code: String): Result<AuthSession> {
        val trimmedEmail = email.trim()
        val trimmedCode = code.trim()
        if (trimmedEmail.isBlank() || trimmedCode.length < 4) {
            return Result.failure(AuthException(message = "Enter the verification code sent to your email."))
        }
        return remote.verifyEmailOtp(trimmedEmail, trimmedCode).onSuccess { persistSession(it) }
    }

    suspend fun signInWithGoogleIdToken(idToken: String): Result<AuthSession> {
        if (idToken.isBlank()) {
            return Result.failure(AuthException(message = "Google ID token was empty."))
        }
        return remote.signInWithGoogleIdToken(idToken).onSuccess { persistSession(it) }
    }

    fun prepareGoogleOAuthUrl(): Result<String> {
        if (!config.isSupabaseConfigured) {
            return Result.failure(AuthException(message = "Supabase URL & anon key are not configured in local.properties."))
        }
        val verifier = PkceUtils.generateCodeVerifier()
        val challenge = PkceUtils.generateCodeChallengeS256(verifier)
        tokenStore.savePendingPkceVerifier(verifier)
        return Result.success(PkceUtils.buildGoogleAuthorizeUrl(config.normalizedSupabaseUrl, challenge))
    }

    suspend fun handleOAuthCallbackUri(uriString: String): Result<AuthSession> {
        val parsed = PkceUtils.parseCallbackUri(uriString)
        if (!parsed.errorDescription.isNullOrBlank()) {
            tokenStore.consumePendingPkceVerifier()
            return Result.failure(AuthException(message = parsed.errorDescription))
        }
        val code = parsed.code
        if (!code.isNullOrBlank()) {
            val verifier = tokenStore.consumePendingPkceVerifier()
                ?: return Result.failure(AuthException(message = "OAuth session expired. Please try Google sign-in again."))
            return remote.exchangePkceCode(code, verifier).onSuccess { persistSession(it) }
        }
        val access = parsed.accessToken
        val refresh = parsed.refreshToken
        if (!access.isNullOrBlank() && !refresh.isNullOrBlank()) {
            tokenStore.consumePendingPkceVerifier()
            val userInfo = remote.fetchUser(access).getOrNull()
            val newSession = AuthSession(
                accessToken = access,
                refreshToken = refresh,
                expiresAtEpochSec = clockEpochSec() + (parsed.expiresInSec ?: 3600L),
                userId = userInfo?.first.orEmpty(),
                email = userInfo?.second,
            )
            persistSession(newSession)
            return Result.success(newSession)
        }
        return Result.failure(AuthException(message = "OAuth redirect did not contain an auth code or session."))
    }

    override suspend fun getValidAccessToken(forceRefresh: Boolean): String? {
        val current = _session.value ?: return null
        val now = clockEpochSec()
        if (!forceRefresh && !current.isExpiringOrExpired(now)) {
            return current.accessToken
        }

        return refreshMutex.withLock {
            val latest = _session.value ?: return@withLock null
            val currentNow = clockEpochSec()
            if (!forceRefresh && !latest.isExpiringOrExpired(currentNow)) {
                return@withLock latest.accessToken
            }
            if (latest.refreshToken.isBlank()) {
                clearLocalSession()
                return@withLock null
            }

            val refreshed = remote.refreshSession(latest.refreshToken)
            refreshed.fold(
                onSuccess = { next ->
                    val merged = next.copy(
                        userId = next.userId.ifBlank { latest.userId },
                        email = next.email ?: latest.email,
                    )
                    persistSession(merged)
                    merged.accessToken
                },
                onFailure = { err ->
                    AppLogger.w(TAG, "Token refresh failed", err)
                    if ((err as? AuthException)?.isInvalidSession == true) {
                        clearLocalSession()
                    }
                    null
                },
            )
        }
    }

    suspend fun signOut(): Result<Unit> {
        val token = _session.value?.accessToken
        clearLocalSession()
        if (!token.isNullOrBlank() && config.isSupabaseConfigured) {
            remote.signOut(token).onFailure {
                AppLogger.w(TAG, "Remote signOut returned error (local session cleared)", it)
            }
        }
        return Result.success(Unit)
    }

    suspend fun exportCloudData(): Result<String> {
        val token = getValidAccessToken(forceRefresh = false)
            ?: return Result.failure(AuthException(isInvalidSession = true, message = "Sign in to export cloud data."))
        return remote.exportMyData(token)
    }

    suspend fun deleteCloudDataAndSignOut(): Result<Unit> {
        val token = getValidAccessToken(forceRefresh = false)
            ?: return Result.failure(AuthException(isInvalidSession = true, message = "Sign in before deleting cloud data."))
        val result = if (config.isBackendConfigured) {
            remote.deleteAccountOnBackend(token)
        } else {
            remote.deleteMyData(token)
        }
        return result.fold(
            onSuccess = {
                clearLocalSession()
                Result.success(Unit)
            },
            onFailure = { err ->
                Result.failure(err)
            },
        )
    }

    private fun persistSession(session: AuthSession) {
        tokenStore.saveSession(session)
        _session.value = session
    }

    private fun clearLocalSession() {
        tokenStore.clear()
        _session.value = null
    }

    private companion object {
        const val TAG = "AuthRepository"
    }
}
