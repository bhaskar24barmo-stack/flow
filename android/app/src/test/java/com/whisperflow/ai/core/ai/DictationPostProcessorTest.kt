package com.whisperflow.ai.core.ai

import com.whisperflow.ai.core.auth.AccessTokenProvider
import com.whisperflow.ai.core.auth.AppConfig
import com.whisperflow.ai.core.auth.AuthRepository
import com.whisperflow.ai.core.auth.AuthSession
import com.whisperflow.ai.core.auth.InMemoryTokenStore
import com.whisperflow.ai.core.auth.SupabaseAuthClient
import com.whisperflow.ai.core.translate.TranslationManager
import com.whisperflow.ai.model.AppSettings
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class DictationPostProcessorTest {

    private lateinit var server: MockWebServer
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun buildProcessor(signedIn: Boolean, backendConfigured: Boolean = true): DictationPostProcessor {
        val baseUrl = if (backendConfigured) server.url("/").toString().trimEnd('/') else ""
        val cfg = AppConfig(
            backendUrl = baseUrl,
            supabaseUrl = if (signedIn) baseUrl else "",
            supabaseAnonKey = if (signedIn) "anon" else "",
            googleWebClientId = "",
        )
        val initialSession = if (signedIn) {
            AuthSession(
                accessToken = "jwt-test",
                refreshToken = "refresh-test",
                expiresAtEpochSec = (System.currentTimeMillis() / 1000L) + 3600L,
                userId = "user-1",
                email = "user@example.com",
            )
        } else {
            null
        }
        val store = InMemoryTokenStore(initialSession)
        val http = OkHttpClient()
        val authRepo = AuthRepository(
            remote = SupabaseAuthClient(http, cfg, json),
            tokenStore = store,
            config = cfg,
        )
        val provider = BackendAiProvider(
            httpClient = http,
            config = cfg,
            tokenProvider = object : AccessTokenProvider {
                override suspend fun getValidAccessToken(forceRefresh: Boolean): String? =
                    if (signedIn) "jwt-test" else null
            },
            json = json,
        )
        val aiRepo = AiRepository(
            cloudProvider = provider,
            localModel = UnavailableLocalModel(),
            authRepository = authRepo,
            config = cfg,
        )
        return DictationPostProcessor(
            aiRepository = aiRepo,
            translationManager = TranslationManager(),
        )
    }

    @Test
    fun polishesSpeechWithOpenRouterModeWhenSignedIn() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"text":"Let's meet at 4 PM tomorrow."}""")
        )

        val processor = buildProcessor(signedIn = true)
        val result = processor.process(
            raw = "um let's meet at 3 actually 4 pm tomorrow",
            settings = AppSettings(aiPolishEnabled = true, translateEnabled = false),
        )

        assertTrue(result.usedAiPolish)
        assertEquals("Let's meet at 4 PM tomorrow.", result.finalText)
        val req = server.takeRequest()
        assertEquals("/api/v1/ai/rewrite", req.path)
        assertTrue(req.body.readUtf8().contains("\"mode\":\"polish\""))
    }

    @Test
    fun fallsBackToLocalWhisperFlowFormatWhenOffline() = runTest {
        val processor = buildProcessor(signedIn = false, backendConfigured = false)
        val result = processor.process(
            raw = "  um hello world  ",
            settings = AppSettings(aiPolishEnabled = true, translateEnabled = false),
        )

        assertFalse(result.usedAiPolish)
        assertEquals("Hello world", result.finalText)
        assertNotNull(result.aiStatusNote)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun polishesViaGuestClientHeaderWhenSignedOut() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"text":"Hello team, ready to start."}""")
        )

        val processor = buildProcessor(signedIn = false, backendConfigured = true)
        val result = processor.process(
            raw = "um hello team ready to start",
            settings = AppSettings(aiPolishEnabled = true, translateEnabled = false),
        )

        assertTrue(result.usedAiPolish)
        assertEquals("Hello team, ready to start.", result.finalText)
        val req = server.takeRequest()
        assertEquals("/api/v1/ai/rewrite", req.path)
        assertTrue(!req.getHeader("X-Flowba-Client").isNullOrBlank())
    }

    @Test
    fun keepsLocalCleanTextWhenBackendErrors() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(502)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"error":{"code":"PROVIDER_ERROR","message":"Upstream error"}}""")
        )

        val processor = buildProcessor(signedIn = true)
        val result = processor.process(
            raw = "send the deck to priya",
            settings = AppSettings(aiPolishEnabled = true, translateEnabled = false),
        )

        assertFalse(result.usedAiPolish)
        assertEquals("Send the deck to priya", result.finalText)
        assertNotNull(result.aiStatusNote)
    }
}
