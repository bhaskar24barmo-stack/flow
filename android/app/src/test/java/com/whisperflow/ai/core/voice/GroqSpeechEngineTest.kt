package com.whisperflow.ai.core.voice

import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class GroqSpeechEngineTest {

    private class FakeRecorder(var nextStopResult: RecordingResult) : AudioCapturePort {
        var started = false
        var cancelled = false
        override fun start(onLevel: (Float) -> Unit, onError: (String) -> Unit): Boolean {
            started = true
            onLevel(0.6f)
            return true
        }

        override fun stop(): RecordingResult = nextStopResult
        override fun cancel() {
            cancelled = true
        }
    }

    private class FakeFallbackEngine : SpeechEngine {
        var startCount = 0
        var stopCount = 0
        override fun start(languageTag: String, listener: SpeechEngine.Listener) {
            startCount++
        }

        override fun stopAndFinalize() {
            stopCount++
        }

        override fun cancel() = Unit
        override fun release() = Unit
    }

    @Test
    fun fallsBackAutomaticallyToDeviceEngineWhenOffline() = runTest {
        val fallback = FakeFallbackEngine()
        val recorder = FakeRecorder(RecordingResult.TooShort(100))
        val engine = GroqSpeechEngine(
            recorder = recorder,
            speechToText = object : SpeechToText {
                override suspend fun transcribe(file: File, language: String?) = Result.success("unused")
            },
            fallbackEngine = fallback,
            scope = this,
            shouldUseCloud = { true },
            isOnline = { false },
        )

        engine.start("hi-IN", object : SpeechEngine.Listener {
            override fun onFinal(text: String) = Unit
            override fun onError(error: SpeechError) = Unit
        })

        assertEquals(1, fallback.startCount)
        assertFalse(recorder.started)
    }

    @Test
    fun ignoresClipsShorterThanHalfSecondWithoutUploading() = runTest {
        val fallback = FakeFallbackEngine()
        val recorder = FakeRecorder(RecordingResult.TooShort(300))
        var sttCalled = false
        var seenError: SpeechError? = null

        val engine = GroqSpeechEngine(
            recorder = recorder,
            speechToText = object : SpeechToText {
                override suspend fun transcribe(file: File, language: String?): Result<String> {
                    sttCalled = true
                    return Result.success("should not run")
                }
            },
            fallbackEngine = fallback,
            scope = this,
            shouldUseCloud = { true },
            isOnline = { true },
        )

        engine.start("en-IN", object : SpeechEngine.Listener {
            override fun onFinal(text: String) = Unit
            override fun onError(error: SpeechError) {
                seenError = error
            }
        })
        engine.stopAndFinalize()

        assertFalse(sttCalled)
        assertEquals(SpeechError.ClipTooShort, seenError)
    }

    @Test
    fun recordsAndUploadsViaGroqSpeechToTextAndMaps429RateLimit() {
        val dispatcher = StandardTestDispatcher()
        val scope = TestScope(dispatcher)
        val tmp = File.createTempFile("groq_engine_test", ".wav")
        tmp.writeBytes(ByteArray(32))

        val recorder = FakeRecorder(RecordingResult.Recorded(tmp, 1200))
        var finalResult: String? = null
        var seenError: SpeechError? = null

        val engineSuccess = GroqSpeechEngine(
            recorder = recorder,
            speechToText = object : SpeechToText {
                override suspend fun transcribe(file: File, language: String?): Result<String> {
                    assertEquals("bn-IN", language)
                    return Result.success("Transcribed Bengali text")
                }
            },
            fallbackEngine = FakeFallbackEngine(),
            scope = scope,
            shouldUseCloud = { true },
            isOnline = { true },
        )

        engineSuccess.start("bn-IN", object : SpeechEngine.Listener {
            override fun onFinal(text: String) {
                finalResult = text
            }
            override fun onError(error: SpeechError) {
                seenError = error
            }
        })
        engineSuccess.stopAndFinalize()
        scope.advanceUntilIdle()

        assertEquals("Transcribed Bengali text", finalResult)
        assertEquals(null, seenError)

        val engine429 = GroqSpeechEngine(
            recorder = recorder,
            speechToText = object : SpeechToText {
                override suspend fun transcribe(file: File, language: String?): Result<String> =
                    Result.failure(SttError.RateLimited)
            },
            fallbackEngine = FakeFallbackEngine(),
            scope = scope,
            shouldUseCloud = { true },
            isOnline = { true },
        )

        engine429.start("en-IN", object : SpeechEngine.Listener {
            override fun onFinal(text: String) = Unit
            override fun onError(error: SpeechError) {
                seenError = error
            }
        })
        engine429.stopAndFinalize()
        scope.advanceUntilIdle()

        assertEquals(SpeechError.RateLimited, seenError)
        assertTrue(tmp.delete() || !tmp.exists())
    }

    @Test
    fun fallsBackToDeviceEngineAfterCloudServerErrorCooldown() {
        val dispatcher = StandardTestDispatcher()
        val scope = TestScope(dispatcher)
        val tmp = File.createTempFile("groq_cooldown_test", ".wav").apply { writeBytes(ByteArray(32)) }
        val recorder = FakeRecorder(RecordingResult.Recorded(tmp, 1200))
        val fallback = FakeFallbackEngine()
        var seenError: SpeechError? = null

        val engine = GroqSpeechEngine(
            recorder = recorder,
            speechToText = object : SpeechToText {
                override suspend fun transcribe(file: File, language: String?): Result<String> =
                    Result.failure(SttError.ServerError("missing key"))
            },
            fallbackEngine = fallback,
            scope = scope,
            shouldUseCloud = { true },
            isOnline = { true },
        )

        engine.start("en-IN", object : SpeechEngine.Listener {
            override fun onFinal(text: String) = Unit
            override fun onError(error: SpeechError) {
                seenError = error
            }
        })
        engine.stopAndFinalize()
        scope.advanceUntilIdle()

        assertEquals(SpeechError.Other, seenError)
        // Next turn automatically routes straight to device SpeechRecognizer during cooldown
        engine.start("en-IN", object : SpeechEngine.Listener {
            override fun onFinal(text: String) = Unit
            override fun onError(error: SpeechError) = Unit
        })
        assertEquals(1, fallback.startCount)
        assertTrue(tmp.delete() || !tmp.exists())
    }
}
