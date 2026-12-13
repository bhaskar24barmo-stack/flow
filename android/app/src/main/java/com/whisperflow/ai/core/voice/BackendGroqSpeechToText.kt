package com.whisperflow.ai.core.voice

import com.whisperflow.ai.core.auth.AccessTokenProvider
import com.whisperflow.ai.core.auth.AppConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
private data class TranscriptionResponse(
    val text: String = "",
)

@Serializable
private data class TranscriptionErrorEnvelope(
    val error: TranscriptionErrorDetail? = null,
)

@Serializable
private data class TranscriptionErrorDetail(
    val code: String? = null,
    val message: String? = null,
)

/**
 * [SpeechToText] implementation targeting our Vercel backend proxy (`/api/v1/audio/transcriptions`),
 * which holds `GROQ_API_KEY` server-side and forwards multipart uploads (`model=whisper-large-v3-turbo`,
 * optional `language`, `response_format=json`) to Groq.
 *
 * Always runs on [Dispatchers.IO], enforces 30-second timeouts, and deletes [file] afterwards.
 */
@Singleton
class BackendGroqSpeechToText @Inject constructor(
    httpClient: OkHttpClient,
    private val config: AppConfig,
    private val tokenProvider: AccessTokenProvider,
    private val json: Json,
) : SpeechToText {

    private val sttClient: OkHttpClient = httpClient.newBuilder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    override suspend fun transcribe(file: File, language: String?): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                if (!config.isBackendConfigured) {
                    return@withContext Result.failure(SttError.NotConfigured)
                }
                if (!file.exists() || file.length() <= 0L) {
                    return@withContext Result.failure(SttError.EmptyResult)
                }

                val token = tokenProvider.getValidAccessToken(forceRefresh = false)
                if (token.isNullOrBlank()) {
                    return@withContext Result.failure(SttError.Unauthorized)
                }

                val langCode = normalizeLanguageCode(language)
                var response = executeMultipart(file, langCode, token)
                if (response.code == 401) {
                    response.close()
                    val refreshed = tokenProvider.getValidAccessToken(forceRefresh = true)
                    if (refreshed.isNullOrBlank()) {
                        return@withContext Result.failure(SttError.Unauthorized)
                    }
                    response = executeMultipart(file, langCode, refreshed)
                }

                response.use { res ->
                    val raw = res.body?.string().orEmpty()
                    if (!res.isSuccessful) {
                        return@withContext Result.failure(mapHttpError(res.code, raw))
                    }
                    val parsed = runCatching {
                        json.decodeFromString(TranscriptionResponse.serializer(), raw)
                    }.getOrElse {
                        return@withContext Result.failure(SttError.ServerError("Invalid transcription response."))
                    }
                    val text = parsed.text.trim()
                    if (text.isEmpty()) {
                        Result.failure(SttError.EmptyResult)
                    } else {
                        Result.success(text)
                    }
                }
            } catch (e: SocketTimeoutException) {
                Result.failure(SttError.Timeout)
            } catch (e: UnknownHostException) {
                Result.failure(SttError.NoInternet)
            } catch (e: ConnectException) {
                Result.failure(SttError.NoInternet)
            } catch (e: IOException) {
                val msg = e.message.orEmpty()
                if (msg.contains("Unable to resolve host", ignoreCase = true) ||
                    msg.contains("Network is unreachable", ignoreCase = true)
                ) {
                    Result.failure(SttError.NoInternet)
                } else {
                    Result.failure(SttError.ServerError(e.message))
                }
            } catch (e: Exception) {
                Result.failure(SttError.ServerError(e.message))
            } finally {
                runCatching {
                    if (file.exists()) file.delete()
                }
            }
        }

    private fun executeMultipart(file: File, langCode: String?, token: String): okhttp3.Response {
        val mediaType = (if (file.name.endsWith(".m4a")) "audio/mp4" else "audio/wav").toMediaType()
        val multipart = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("file", file.name, file.asRequestBody(mediaType))
            .addFormDataPart("model", MODEL_WHISPER_TURBO)
            .addFormDataPart("response_format", "json")
            .apply {
                if (!langCode.isNullOrBlank()) {
                    addFormDataPart("language", langCode)
                }
            }
            .build()

        val request = Request.Builder()
            .url("${config.backendUrl}/api/v1/stt")
            .header("Authorization", "Bearer $token")
            .post(multipart)
            .build()

        return sttClient.newCall(request).execute()
    }

    private fun mapHttpError(code: Int, rawBody: String): SttError {
        val detail = runCatching {
            json.decodeFromString(TranscriptionErrorEnvelope.serializer(), rawBody).error
        }.getOrNull()
        val msg = detail?.message.orEmpty()

        return when {
            code == 401 -> SttError.Unauthorized
            code == 429 || detail?.code == "RATE_LIMITED" || detail?.code == "QUOTA_EXCEEDED" ->
                SttError.RateLimited
            msg.contains("GROQ_API_KEY", ignoreCase = true) ||
                msg.contains("invalid api key", ignoreCase = true) ||
                msg.contains("rejected the configured", ignoreCase = true) ->
                SttError.InvalidKey
            code == 504 || detail?.code == "PROVIDER_TIMEOUT" -> SttError.Timeout
            else -> SttError.ServerError(msg.ifBlank { "Speech error ($code)" })
        }
    }

    companion object {
        const val MODEL_WHISPER_TURBO = "whisper-large-v3-turbo"

        fun normalizeLanguageCode(tag: String?): String? {
            if (tag.isNullOrBlank() || tag.equals("auto", ignoreCase = true)) return null
            val code = tag.trim().lowercase().split('-', '_').firstOrNull()?.trim() ?: return null
            return if (code.length in 2..3 && code.all { it.isLetter() }) code else null
        }
    }
}
