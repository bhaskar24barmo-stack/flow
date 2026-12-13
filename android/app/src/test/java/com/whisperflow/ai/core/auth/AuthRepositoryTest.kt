package com.whisperflow.ai.core.auth

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthRepositoryTest {

    private val config = AppConfig(
        backendUrl = "https://api.example.com",
        supabaseUrl = "https://proj.supabase.co",
        supabaseAnonKey = "anon-key",
        googleWebClientId = "",
    )

    @Test
    fun verifyEmailOtpPersistsSessionAndSignOutClearsIt() = runTest {
        val store = InMemoryTokenStore()
        val remote = FakeAuthRemoteClient()
        val repo = AuthRepository(remote, store, config, clockEpochSec = { 1_000L })

        assertTrue(repo.sendEmailOtp("user@example.com").isSuccess)
        val res = repo.verifyEmailOtp("user@example.com", "123456")
        assertTrue(res.isSuccess)
        assertEquals("user@example.com", repo.session.value?.email)
        assertEquals("access-initial", store.readSession()?.accessToken)

        repo.signOut()
        assertNull(repo.session.value)
        assertNull(store.readSession())
        assertEquals(1, remote.signOutCalls)
    }

    @Test
    fun getValidAccessTokenPerformsSingleFlightRefreshWhenExpiring() = runTest {
        val expiring = AuthSession(
            accessToken = "old-access",
            refreshToken = "refresh-1",
            expiresAtEpochSec = 1_020L, // within 60s leeway when clock is 1_000L
            userId = "user-1",
            email = "user@example.com",
        )
        val store = InMemoryTokenStore(expiring)
        val remote = FakeAuthRemoteClient(refreshDelayMs = 50L)
        val repo = AuthRepository(remote, store, config, clockEpochSec = { 1_000L })

        val tokens = listOf(
            async { repo.getValidAccessToken() },
            async { repo.getValidAccessToken() },
            async { repo.getValidAccessToken() },
        ).awaitAll()

        assertEquals(listOf("refreshed-access", "refreshed-access", "refreshed-access"), tokens)
        assertEquals(1, remote.refreshCalls)
        assertEquals("refreshed-access", store.readSession()?.accessToken)
    }

    @Test
    fun invalidRefreshTokenClearsLocalSession() = runTest {
        val expired = AuthSession(
            accessToken = "old-access",
            refreshToken = "bad-refresh",
            expiresAtEpochSec = 500L,
            userId = "user-1",
            email = "user@example.com",
        )
        val store = InMemoryTokenStore(expired)
        val remote = FakeAuthRemoteClient(
            refreshResult = Result.failure(AuthException(isInvalidSession = true, message = "Invalid refresh token"))
        )
        val repo = AuthRepository(remote, store, config, clockEpochSec = { 1_000L })

        val token = repo.getValidAccessToken()
        assertNull(token)
        assertNull(repo.session.value)
        assertNull(store.readSession())
    }

    @Test
    fun pkceOAuthFlowExchangesCodeAndPersistsSession() = runTest {
        val store = InMemoryTokenStore()
        val remote = FakeAuthRemoteClient()
        val repo = AuthRepository(remote, store, config, clockEpochSec = { 1_000L })

        val url = repo.prepareGoogleOAuthUrl().getOrThrow()
        assertTrue(url.contains("/auth/v1/authorize"))
        assertTrue(url.contains("code_challenge_method=s256"))

        val callback = repo.handleOAuthCallbackUri("com.whisperflow.ai://auth/callback?code=auth-code-99")
        assertTrue(callback.isSuccess)
        assertEquals("pkce-access", repo.session.value?.accessToken)
        assertEquals("auth-code-99", remote.lastPkceCode)
    }

    @Test
    fun pkceUtilsGeneratesValidChallengeAndParsesFragmentTokens() {
        val v1 = PkceUtils.generateCodeVerifier()
        val v2 = PkceUtils.generateCodeVerifier()
        assertNotEquals(v1, v2)
        val challenge = PkceUtils.generateCodeChallengeS256(v1)
        assertTrue(challenge.isNotBlank())
        assertFalse(challenge.contains('='))

        val parsed = PkceUtils.parseCallbackUri(
            "com.whisperflow.ai://auth/callback#access_token=abc&refresh_token=def&expires_in=3600"
        )
        assertEquals("abc", parsed.accessToken)
        assertEquals("def", parsed.refreshToken)
        assertEquals(3600L, parsed.expiresInSec)
    }

    @Test
    fun deleteCloudDataCallsRpcAndSignsOut() = runTest {
        val session = AuthSession("tok", "ref", 5_000L, "u1", "a@b.com")
        val store = InMemoryTokenStore(session)
        val remote = FakeAuthRemoteClient()
        val repo = AuthRepository(remote, store, config, clockEpochSec = { 1_000L })

        val res = repo.deleteCloudDataAndSignOut()
        assertTrue(res.isSuccess)
        assertEquals(1, remote.deleteAccountCalls)
        assertNull(repo.session.value)
    }

    private fun assertFalse(condition: Boolean) = org.junit.Assert.assertFalse(condition)

    private class FakeAuthRemoteClient(
        private val refreshDelayMs: Long = 0L,
        private val refreshResult: Result<AuthSession>? = null,
    ) : AuthRemoteClient {
        var refreshCalls = 0
        var signOutCalls = 0
        var deleteMyDataCalls = 0
        var deleteAccountCalls = 0
        var lastPkceCode: String? = null

        override suspend fun sendEmailOtp(email: String) = Result.success(Unit)

        override suspend fun verifyEmailOtp(email: String, token: String) = Result.success(
            AuthSession("access-initial", "refresh-initial", 4_600L, "user-1", email)
        )

        override suspend fun signInWithGoogleIdToken(idToken: String) = Result.success(
            AuthSession("google-access", "google-refresh", 4_600L, "user-1", "g@example.com")
        )

        override suspend fun exchangePkceCode(authCode: String, codeVerifier: String): Result<AuthSession> {
            lastPkceCode = authCode
            return Result.success(AuthSession("pkce-access", "pkce-refresh", 4_600L, "user-1", "g@example.com"))
        }

        override suspend fun refreshSession(refreshToken: String): Result<AuthSession> {
            refreshCalls++
            if (refreshDelayMs > 0) delay(refreshDelayMs)
            return refreshResult ?: Result.success(
                AuthSession("refreshed-access", "refreshed-refresh", 4_600L, "user-1", "user@example.com")
            )
        }

        override suspend fun fetchUser(accessToken: String) = Result.success("user-1" to "user@example.com")

        override suspend fun signOut(accessToken: String): Result<Unit> {
            signOutCalls++
            return Result.success(Unit)
        }

        override suspend fun deleteMyData(accessToken: String): Result<Unit> {
            deleteMyDataCalls++
            return Result.success(Unit)
        }

        override suspend fun deleteAccountOnBackend(accessToken: String): Result<Unit> {
            deleteAccountCalls++
            return Result.success(Unit)
        }
    }
}
