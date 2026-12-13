package com.whisperflow.ai.core.auth

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

interface AuthRemoteClient {
    suspend fun sendEmailOtp(email: String): Result<Unit>
    suspend fun verifyEmailOtp(email: String, token: String): Result<AuthSession>
    suspend fun signInWithGoogleIdToken(idToken: String): Result<AuthSession>
    suspend fun exchangePkceCode(authCode: String, codeVerifier: String): Result<AuthSession>
    suspend fun refreshSession(refreshToken: String): Result<AuthSession>
    suspend fun fetchUser(accessToken: String): Result<Pair<String, String?>>
    suspend fun signOut(accessToken: String): Result<Unit>
    suspend fun deleteMyData(accessToken: String): Result<Unit>
    suspend fun deleteAccountOnBackend(accessToken: String): Result<Unit> = deleteMyData(accessToken)
    suspend fun exportMyData(accessToken: String): Result<String> = Result.failure(UnsupportedOperationException("Export not implemented"))
}

@Serializable
private data class OtpRequest(
    val email: String,
    @SerialName("create_user") val createUser: Boolean = true,
)

@Serializable
private data class VerifyOtpRequest(
    val email: String,
    val token: String,
    val type: String = "email",
)

@Serializable
private data class RefreshTokenRequest(
    @SerialName("refresh_token") val refreshToken: String,
)

@Serializable
private data class IdTokenRequest(
    val provider: String,
    @SerialName("id_token") val idToken: String,
)

@Serializable
private data class PkceTokenRequest(
    @SerialName("auth_code") val authCode: String,
    @SerialName("code_verifier") val codeVerifier: String,
)

@Serializable
private data class SupabaseUserDto(
    val id: String,
    val email: String? = null,
)

@Serializable
private data class SupabaseTokenResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("expires_in") val expiresIn: Long = 3600L,
    @SerialName("expires_at") val expiresAt: Long? = null,
    val user: SupabaseUserDto? = null,
)

@Serializable
private data class SupabaseErrorResponse(
    val error: String? = null,
    @SerialName("error_description") val errorDescription: String? = null,
    val msg: String? = null,
    val message: String? = null,
) {
    fun bestMessage(): String? = errorDescription ?: message ?: msg ?: error
}

@Singleton
class SupabaseAuthClient @Inject constructor(
    private val httpClient: OkHttpClient,
    private val config: AppConfig,
    private val json: Json,
    private val clockEpochSec: () -> Long = { System.currentTimeMillis() / 1000L },
) : AuthRemoteClient {

    override suspend fun sendEmailOtp(email: String): Result<Unit> = executeEmptyPost(
        path = "/auth/v1/otp",
        bodyJson = json.encodeToString(OtpRequest(email = email.trim())),
    )

    override suspend fun verifyEmailOtp(email: String, token: String): Result<AuthSession> =
        executeTokenPost(
            path = "/auth/v1/verify",
            bodyJson = json.encodeToString(VerifyOtpRequest(email = email.trim(), token = token.trim())),
        )

    override suspend fun signInWithGoogleIdToken(idToken: String): Result<AuthSession> =
        executeTokenPost(
            path = "/auth/v1/token?grant_type=id_token",
            bodyJson = json.encodeToString(IdTokenRequest(provider = "google", idToken = idToken)),
        )

    override suspend fun exchangePkceCode(authCode: String, codeVerifier: String): Result<AuthSession> =
        executeTokenPost(
            path = "/auth/v1/token?grant_type=pkce",
            bodyJson = json.encodeToString(PkceTokenRequest(authCode = authCode, codeVerifier = codeVerifier)),
        )

    override suspend fun refreshSession(refreshToken: String): Result<AuthSession> =
        executeTokenPost(
            path = "/auth/v1/token?grant_type=refresh_token",
            bodyJson = json.encodeToString(RefreshTokenRequest(refreshToken = refreshToken)),
        )

    override suspend fun fetchUser(accessToken: String): Result<Pair<String, String?>> =
        withContext(Dispatchers.IO) {
            if (!config.isSupabaseConfigured) {
                return@withContext Result.failure(AuthException(message = "Supabase auth is not configured."))
            }
            val request = Request.Builder()
                .url("${config.normalizedSupabaseUrl}/auth/v1/user")
                .addHeader("apikey", config.supabaseAnonKey)
                .addHeader("Authorization", "Bearer $accessToken")
                .get()
                .build()
            runCatching {
                httpClient.newCall(request).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        throw mapHttpError(resp.code, raw)
                    }
                    val user = json.decodeFromString<SupabaseUserDto>(raw)
                    user.id to user.email
                }
            }
        }

    override suspend fun signOut(accessToken: String): Result<Unit> = executeEmptyPost(
        path = "/auth/v1/logout",
        bodyJson = "{}",
        bearerToken = accessToken,
    )

    override suspend fun deleteMyData(accessToken: String): Result<Unit> = executeEmptyPost(
        path = "/rest/v1/rpc/delete_my_data",
        bodyJson = "{}",
        bearerToken = accessToken,
    )

    override suspend fun deleteAccountOnBackend(accessToken: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (!config.isBackendConfigured) {
            return@withContext deleteMyData(accessToken)
        }
        val request = Request.Builder()
            .url("${config.normalizedBackendUrl}/api/v1/account")
            .addHeader("Authorization", "Bearer $accessToken")
            .delete()
            .build()
        runCatching {
            httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val raw = resp.body?.string().orEmpty()
                    throw mapHttpError(resp.code, raw)
                }
            }
        }
    }

    override suspend fun exportMyData(accessToken: String): Result<String> = withContext(Dispatchers.IO) {
        if (!config.isSupabaseConfigured) {
            return@withContext Result.failure(AuthException(message = "Supabase is not configured."))
        }
        val request = Request.Builder()
            .url("${config.normalizedSupabaseUrl}/rest/v1/rpc/export_my_data")
            .addHeader("apikey", config.supabaseAnonKey)
            .addHeader("Authorization", "Bearer $accessToken")
            .addHeader("Content-Type", "application/json")
            .post("{}".toRequestBody(JSON_MEDIA_TYPE))
            .build()
        runCatching {
            httpClient.newCall(request).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw mapHttpError(resp.code, raw)
                }
                raw
            }
        }
    }

    private suspend fun executeEmptyPost(
        path: String,
        bodyJson: String,
        bearerToken: String? = null,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!config.isSupabaseConfigured) {
            return@withContext Result.failure(
                AuthException(message = "Supabase URL & anon key are not configured in local.properties.")
            )
        }
        val builder = Request.Builder()
            .url("${config.normalizedSupabaseUrl}$path")
            .addHeader("apikey", config.supabaseAnonKey)
            .addHeader("Content-Type", "application/json")
            .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
        if (!bearerToken.isNullOrBlank()) {
            builder.addHeader("Authorization", "Bearer $bearerToken")
        }
        runCatching {
            httpClient.newCall(builder.build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val raw = resp.body?.string().orEmpty()
                    throw mapHttpError(resp.code, raw)
                }
            }
        }
    }

    private suspend fun executeTokenPost(
        path: String,
        bodyJson: String,
    ): Result<AuthSession> = withContext(Dispatchers.IO) {
        if (!config.isSupabaseConfigured) {
            return@withContext Result.failure(
                AuthException(message = "Supabase URL & anon key are not configured in local.properties.")
            )
        }
        val request = Request.Builder()
            .url("${config.normalizedSupabaseUrl}$path")
            .addHeader("apikey", config.supabaseAnonKey)
            .addHeader("Content-Type", "application/json")
            .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        runCatching {
            httpClient.newCall(request).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw mapHttpError(resp.code, raw)
                }
                val parsed = json.decodeFromString<SupabaseTokenResponse>(raw)
                val now = clockEpochSec()
                val expiresAt = parsed.expiresAt ?: (now + parsed.expiresIn)
                AuthSession(
                    accessToken = parsed.accessToken,
                    refreshToken = parsed.refreshToken,
                    expiresAtEpochSec = expiresAt,
                    userId = parsed.user?.id.orEmpty(),
                    email = parsed.user?.email,
                )
            }
        }
    }

    private fun mapHttpError(code: Int, rawBody: String): AuthException {
        val parsedMsg = runCatching {
            json.decodeFromString<SupabaseErrorResponse>(rawBody).bestMessage()
        }.getOrNull()
        val isInvalid = code in setOf(400, 401, 403)
        val message = parsedMsg ?: when (code) {
            401, 403 -> "Session expired or unauthorized. Please sign in again."
            429 -> "Too many auth requests. Please wait a moment and try again."
            else -> "Auth request failed (HTTP $code)."
        }
        return AuthException(isInvalidSession = isInvalid, message = message)
    }

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
