package com.whisperflow.ai.core.auth

import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

data class OAuthCallbackParams(
    val code: String? = null,
    val accessToken: String? = null,
    val refreshToken: String? = null,
    val expiresInSec: Long? = null,
    val errorDescription: String? = null,
)

/**
 * Pure-JVM PKCE and OAuth redirect parser used for Supabase Google OAuth via Custom Tabs.
 */
object PkceUtils {
    const val REDIRECT_URI = "com.whisperflow.ai://auth/callback"
    private val random = SecureRandom()

    fun generateCodeVerifier(): String {
        val bytes = ByteArray(32)
        random.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun generateCodeChallengeS256(codeVerifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(codeVerifier.toByteArray(Charsets.US_ASCII))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
    }

    fun buildGoogleAuthorizeUrl(
        supabaseUrl: String,
        codeChallenge: String,
        redirectUri: String = REDIRECT_URI,
    ): String {
        val base = supabaseUrl.trim().trimEnd('/')
        val encodedRedirect = URLEncoder.encode(redirectUri, Charsets.UTF_8.name())
        val encodedChallenge = URLEncoder.encode(codeChallenge, Charsets.UTF_8.name())
        return "$base/auth/v1/authorize?provider=google&redirect_to=$encodedRedirect" +
            "&code_challenge=$encodedChallenge&code_challenge_method=s256"
    }

    fun parseCallbackUri(uriString: String): OAuthCallbackParams {
        val queryPart = uriString.substringAfter('?', "")
            .substringBefore('#')
        val fragmentPart = uriString.substringAfter('#', "")
        val params = linkedMapOf<String, String>()
        parseKeyValues(queryPart, params)
        parseKeyValues(fragmentPart, params)

        return OAuthCallbackParams(
            code = params["code"],
            accessToken = params["access_token"],
            refreshToken = params["refresh_token"],
            expiresInSec = params["expires_in"]?.toLongOrNull(),
            errorDescription = params["error_description"] ?: params["error"],
        )
    }

    private fun parseKeyValues(raw: String, out: MutableMap<String, String>) {
        if (raw.isBlank()) return
        raw.split('&').forEach { pair ->
            if (pair.isBlank()) return@forEach
            val idx = pair.indexOf('=')
            val key = if (idx >= 0) pair.substring(0, idx) else pair
            val value = if (idx >= 0) pair.substring(idx + 1) else ""
            val decodedKey = URLDecoder.decode(key, Charsets.UTF_8.name())
            val decodedVal = URLDecoder.decode(value, Charsets.UTF_8.name())
            out[decodedKey] = decodedVal
        }
    }
}
