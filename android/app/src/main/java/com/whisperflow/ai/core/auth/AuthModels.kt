package com.whisperflow.ai.core.auth

import kotlinx.serialization.Serializable

@Serializable
data class AuthSession(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtEpochSec: Long,
    val userId: String,
    val email: String? = null,
) {
    fun isExpiringOrExpired(nowEpochSec: Long, leewaySeconds: Long = 60L): Boolean =
        expiresAtEpochSec <= nowEpochSec + leewaySeconds
}

interface AccessTokenProvider {
    suspend fun getValidAccessToken(forceRefresh: Boolean = false): String?
}

class AuthException(
    val isInvalidSession: Boolean = false,
    override val message: String,
    cause: Throwable? = null,
) : Exception(message, cause)
