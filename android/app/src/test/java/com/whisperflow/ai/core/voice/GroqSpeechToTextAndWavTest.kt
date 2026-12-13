package com.whisperflow.ai.core.voice

import com.whisperflow.ai.core.auth.AccessTokenProvider
import com.whisperflow.ai.core.auth.AppConfig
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
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class GroqSpeechToTextAndWavTest {

    private lateinit var server: MockWebServer
    private val json = Json { ignoreUnknownKeys = true }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun makeClient(token: String? = "jwt-token"): BackendGroqSpeechToText {
        val baseUrl = server.url("/").toString().trimEnd('/')
        return BackendGroqSpeechToText(
            httpClient = OkHttpClient(),
            config = AppConfig(
                backendUrl = baseUrl,
                supabaseUrl = "https://example.supabase.co",
                supabaseAnonKey = "anon",
                googleWebClientId = "",
            ),
            tokenProvider = object : AccessTokenProvider {
                override suspend fun getValidAccessToken(forceRefresh: Boolean): String? = token
            },
            json = json,
        )
    }

    @Test
    fun wavHeaderHas16kHzMono16BitPcmFormat() {
        val header = WavAudioRecorder.buildWavHeader(pcmDataBytes = 32000)
        assertEquals(44, header.size)
        assertEquals("RIFF", String(header.copyOfRange(0, 4), Charsets.US_ASCII))
        assertEquals("WAVE", String(header.copyOfRange(8, 12), Charsets.US_ASCII))
        val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(1.toShort(), bb.getShort(20)) // PCM format
        assertEquals(1.toShort(), bb.getShort(22)) // mono
        assertEquals(16000, bb.getInt(24)) // 16 kHz sample rate
        assertEquals(16.toShort(), bb.getShort(34)) // 16-bit
        assertEquals(32000, bb.getInt(40)) // data size
    }

    @Test
    fun rejectsClipsShorterThanHalfSecond() {
        assertFalse(WavAudioRecorder.isClipLongEnough(durationMs = 450, pcmBytes = 14000))
        assertTrue(WavAudioRecorder.isClipLongEnough(durationMs = 550, pcmBytes = 16000))
    }

    @Test
    fun uploadsMultipartAndDeletesCachedAudioFileOnSuccess() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"text":"Hello from Groq Whisper"}""")
        )
        val tmp = File.createTempFile("flow_stt_test", ".wav")
        tmp.writeBytes(WavAudioRecorder.buildWavHeader(16) + ByteArray(16))

        val res = makeClient().transcribe(tmp, "te-IN")
        assertTrue(res.isSuccess)
        assertEquals("Hello from Groq Whisper", res.getOrThrow())
        assertFalse("Temp audio file must be deleted", tmp.exists())

        val req = server.takeRequest()
        assertEquals("/api/v1/stt", req.path)
        assertEquals("Bearer jwt-token", req.getHeader("Authorization"))
        val body = req.body.readUtf8()
        assertTrue(body.contains("whisper-large-v3-turbo"))
        assertTrue(body.contains("\"te\"") || body.contains("\r\n\r\nte\r\n"))
        assertTrue(body.contains("json"))
    }

    @Test
    fun maps429AndEmptyResultAndDeletesFileOnFailure() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(429)
                .setBody("""{"error":{"code":"RATE_LIMITED","message":"Rate limit"}}""")
        )
        val tmp1 = File.createTempFile("flow_stt_429", ".wav")
        tmp1.writeBytes(ByteArray(64))
        val r429 = makeClient().transcribe(tmp1, "en-IN")
        assertTrue(r429.isFailure)
        assertTrue(r429.exceptionOrNull() is SttError.RateLimited)
        assertFalse(tmp1.exists())

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"text":"   "}""")
        )
        val tmp2 = File.createTempFile("flow_stt_empty", ".wav")
        tmp2.writeBytes(ByteArray(64))
        val rEmpty = makeClient().transcribe(tmp2, "en-IN")
        assertTrue(rEmpty.isFailure)
        assertTrue(rEmpty.exceptionOrNull() is SttError.EmptyResult)
        assertFalse(tmp2.exists())
    }
}
