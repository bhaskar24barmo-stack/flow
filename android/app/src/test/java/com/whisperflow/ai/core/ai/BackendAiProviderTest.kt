package com.whisperflow.ai.core.ai

import com.whisperflow.ai.core.auth.AccessTokenProvider
import com.whisperflow.ai.core.auth.AppConfig
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class BackendAiProviderTest {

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

    private fun makeProvider(
        baseUrl: String = server.url("/").toString().trimEnd('/'),
        tokenProvider: AccessTokenProvider = FakeTokenProvider(),
    ): BackendAiProvider = BackendAiProvider(
        httpClient = OkHttpClient(),
        config = AppConfig(
            backendUrl = baseUrl,
            supabaseUrl = "https://example.supabase.co",
            supabaseAnonKey = "anon-key",
            googleWebClientId = "",
        ),
        tokenProvider = tokenProvider,
        json = json,
    )

    @Test
    fun streamChatParsesSseDeltasAndDoneFrame() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody(
                    "event: delta\n" +
                        "data: {\"text\":\"Hello \"}\n\n" +
                        "event: delta\n" +
                        "data: {\"text\":\"world!\"}\n\n" +
                        "event: done\n" +
                        "data: {\"requestId\":\"req-1\",\"model\":\"gpt-4o-mini\",\"tokensIn\":5,\"tokensOut\":2}\n\n"
                )
        )

        val provider = makeProvider()
        val events = provider.streamChat(
            messages = listOf(ChatMessage(ChatRole.USER, "Hi")),
            conversationId = "11111111-1111-1111-1111-111111111111",
        ).toList()

        assertEquals(3, events.size)
        assertEquals(ChatStreamEvent.Delta("Hello "), events[0])
        assertEquals(ChatStreamEvent.Delta("world!"), events[1])
        val done = events[2] as ChatStreamEvent.Done
        assertEquals("req-1", done.requestId)
        assertEquals("gpt-4o-mini", done.model)
        assertEquals(5, done.tokensIn)
        assertEquals(2, done.tokensOut)

        val recorded = server.takeRequest()
        assertEquals("/api/v1/ai/chat", recorded.path)
        assertEquals("Bearer token-1", recorded.getHeader("Authorization"))
        assertEquals("text/event-stream", recorded.getHeader("Accept"))
    }

    @Test
    fun streamChatMapsSseErrorFrameToQuotaExceeded() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody(
                    "event: error\n" +
                        "data: {\"code\":\"QUOTA_EXCEEDED\",\"message\":\"Quota full\",\"requestId\":\"r1\"}\n\n"
                )
        )

        val events = makeProvider().streamChat(listOf(ChatMessage(ChatRole.USER, "Hi"))).toList()
        assertEquals(1, events.size)
        val err = (events.first() as ChatStreamEvent.Error).error
        assertTrue(err is AiError.QuotaExceeded)
    }

    @Test
    fun rewriteRetriesOnceOn401AfterRefreshingToken() = runTest {
        val tokens = FakeTokenProvider(initialToken = "expired-tok", refreshedToken = "fresh-tok")
        server.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setBody("{\"error\":{\"code\":\"UNAUTHORIZED\",\"message\":\"Expired\",\"requestId\":\"1\"}}")
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("{\"text\":\"Polished text.\",\"mode\":\"grammar\",\"model\":\"gpt\",\"usage\":{\"tokensIn\":3,\"tokensOut\":3},\"requestId\":\"2\"}")
        )

        val result = makeProvider(tokenProvider = tokens).rewrite("raw text", RewriteMode.GRAMMAR)
        assertTrue(result.isSuccess)
        assertEquals("Polished text.", result.getOrNull())
        assertEquals(1, tokens.forceRefreshCount)

        val firstReq = server.takeRequest()
        val secondReq = server.takeRequest()
        assertEquals("Bearer expired-tok", firstReq.getHeader("Authorization"))
        assertEquals("Bearer fresh-tok", secondReq.getHeader("Authorization"))
    }

    @Test
    fun summarizeAndTranslateDecodeExpectedPayloads() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody("{\"summary\":\"Short summary\"}"))
        server.enqueue(MockResponse().setResponseCode(200).setBody("{\"translatedText\":\"नमस्ते\"}"))

        val provider = makeProvider()
        val sum = provider.summarize("Long text here")
        val tr = provider.translate("Hello", "en", "hi")

        assertEquals("Short summary", sum.getOrNull())
        assertEquals("नमस्ते", tr.getOrNull())
    }

    @Test
    fun mapsRateLimitAndUnconfiguredAndOfflineErrorsCleanly() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(429)
                .setHeader("Retry-After", "45")
                .setBody("{\"error\":{\"code\":\"RATE_LIMITED\",\"message\":\"Slow down\"}}")
        )

        val rateErr = makeProvider().rewrite("hello", RewriteMode.CASUAL).exceptionOrNull() as AiException
        assertEquals(AiError.RateLimited(45), rateErr.error)

        val notConfigured = makeProvider(baseUrl = "").rewrite("hello", RewriteMode.FORMAL).exceptionOrNull() as AiException
        assertEquals(AiError.NotConfigured, notConfigured.error)

        server.shutdown()
        val offline = makeProvider(baseUrl = "http://127.0.0.1:${server.port}").rewrite("hello", RewriteMode.SHORTER).exceptionOrNull() as AiException
        assertEquals(AiError.Offline, offline.error)
    }

    @Test
    fun unavailableLocalModelIsHonest() = runTest {
        val local = UnavailableLocalModel()
        assertFalse(local.isAvailable)
        assertTrue(local.generate("hi").isFailure)
    }

    @Test
    fun smartLocalModelFormatsOfflineTranscriptsAndPasswordlessHeaderIsSent() = runTest {
        val local = SmartLocalModel()
        assertTrue(local.isAvailable)
        val formatted = local.generate("um first send notes second call Maya").getOrThrow()
        assertEquals("• Send notes\n• Call Maya", formatted)

        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"text":"Clean result."}"""))
        val guestTokens = FakeTokenProvider(initialToken = null, refreshedToken = null)
        val res = makeProvider(tokenProvider = guestTokens).rewrite("clean result", RewriteMode.POLISH)
        assertEquals("Clean result.", res.getOrNull())
        val req = server.takeRequest()
        assertEquals(null, req.getHeader("Authorization"))
        assertEquals("flowba-android-guest", req.getHeader("X-Flowba-Client"))
    }

    private class FakeTokenProvider(
        private val initialToken: String? = "token-1",
        private val refreshedToken: String? = "token-2",
    ) : AccessTokenProvider {
        var forceRefreshCount = 0

        override suspend fun getValidAccessToken(forceRefresh: Boolean): String? {
            if (forceRefresh) {
                forceRefreshCount++
                return refreshedToken
            }
            return initialToken
        }
    }
}
