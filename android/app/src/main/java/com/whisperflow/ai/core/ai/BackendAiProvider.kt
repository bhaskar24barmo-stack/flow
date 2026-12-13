package com.whisperflow.ai.core.ai

import com.whisperflow.ai.core.auth.AccessTokenProvider
import com.whisperflow.ai.core.auth.AppConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
private data class ChatApiRequest(
    val messages: List<ChatMessage>,
    val conversationId: String? = null,
    val voiceMode: Boolean? = null,
)

@Serializable
private data class RewriteApiRequest(
    val text: String,
    val mode: RewriteMode,
    val instruction: String? = null,
)

@Serializable
private data class RewriteApiResponse(
    val text: String,
)

@Serializable
private data class SummarizeApiRequest(
    val text: String,
)

@Serializable
private data class SummarizeApiResponse(
    val summary: String,
)

@Serializable
private data class TranslateApiRequest(
    val text: String,
    val source: String? = null,
    val target: String,
)

@Serializable
private data class TranslateApiResponse(
    val translatedText: String,
)

@Serializable
private data class BackendErrorEnvelope(
    val error: BackendErrorDetail? = null,
)

@Serializable
private data class BackendErrorDetail(
    val code: String? = null,
    val message: String? = null,
    val requestId: String? = null,
)

@Serializable
private data class SseDeltaPayload(
    val text: String = "",
)

@Serializable
private data class SseDonePayload(
    val requestId: String? = null,
    val model: String? = null,
    val tokensIn: Int = 0,
    val tokensOut: Int = 0,
)

@Singleton
class BackendAiProvider @Inject constructor(
    private val httpClient: OkHttpClient,
    private val config: AppConfig,
    private val tokenProvider: AccessTokenProvider,
    private val json: Json,
) : AiProvider {

    override fun streamChat(
        messages: List<ChatMessage>,
        conversationId: String?,
    ): Flow<ChatStreamEvent> = streamChat(messages, conversationId, voiceMode = false)

    override fun streamChat(
        messages: List<ChatMessage>,
        conversationId: String?,
        voiceMode: Boolean,
    ): Flow<ChatStreamEvent> = flow {
        if (!config.isBackendConfigured) {
            emit(ChatStreamEvent.Error(AiError.NotConfigured))
            return@flow
        }
        val initialToken = tokenProvider.getValidAccessToken(forceRefresh = false)
        if (initialToken.isNullOrBlank()) {
            emit(ChatStreamEvent.Error(AiError.Unauthorized))
            return@flow
        }

        val bodyJson = json.encodeToString(
            ChatApiRequest(
                messages = messages,
                conversationId = conversationId?.takeIf { UUID_REGEX.matches(it) },
                voiceMode = if (voiceMode) true else null,
            )
        )

        var response: Response? = null
        try {
            response = executePost("/api/v1/ai/chat", bodyJson, initialToken, acceptSse = true)
            if (response.code == 401) {
                response.close()
                val refreshed = tokenProvider.getValidAccessToken(forceRefresh = true)
                if (refreshed.isNullOrBlank()) {
                    emit(ChatStreamEvent.Error(AiError.Unauthorized))
                    return@flow
                }
                response = executePost("/api/v1/ai/chat", bodyJson, refreshed, acceptSse = true)
            }

            if (!response.isSuccessful) {
                val rawErr = response.body?.string().orEmpty()
                val retryAfter = response.header("Retry-After")?.toIntOrNull()
                emit(ChatStreamEvent.Error(mapHttpError(response.code, rawErr, retryAfter)))
                return@flow
            }

            val source = response.body?.source()
            if (source == null) {
                emit(ChatStreamEvent.Error(AiError.ServerError("Empty response stream.")))
                return@flow
            }

            var receivedTerminal = false
            var currentEvent: String? = null
            val dataLines = mutableListOf<String>()

            suspend fun emitFrameIfAny() {
                if (dataLines.isEmpty()) {
                    currentEvent = null
                    return
                }
                val frame = SseFrame(currentEvent, dataLines.joinToString("\n"))
                dataLines.clear()
                currentEvent = null

                val event = handleSseFrame(frame)
                if (event != null) {
                    if (event is ChatStreamEvent.Done || event is ChatStreamEvent.Error) {
                        receivedTerminal = true
                    }
                    emit(event)
                }
            }

            while (!source.exhausted()) {
                val rawLine = source.readUtf8Line() ?: break
                val line = rawLine.trimEnd('\r')
                when {
                    line.isEmpty() -> emitFrameIfAny()
                    line.startsWith(":") -> Unit
                    line.startsWith("event:") -> currentEvent = line.substring(6).trim()
                    line.startsWith("data:") -> {
                        val payload = line.substring(5).let { if (it.startsWith(" ")) it.substring(1) else it }
                        dataLines.add(payload)
                    }
                }
            }
            emitFrameIfAny()
            if (!receivedTerminal) {
                emit(ChatStreamEvent.Done())
            }
        } catch (e: IOException) {
            emit(ChatStreamEvent.Error(AiError.Offline))
        } catch (e: Exception) {
            emit(ChatStreamEvent.Error(AiError.ServerError(e.message)))
        } finally {
            response?.close()
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun rewrite(
        text: String,
        mode: RewriteMode,
        instruction: String?,
    ): Result<String> {
        val body = json.encodeToString(
            RewriteApiRequest(
                text = text.trim(),
                mode = mode,
                instruction = instruction?.trim()?.takeIf { it.isNotEmpty() },
            )
        )
        return executeUnary("/api/v1/ai/rewrite", body) { raw ->
            json.decodeFromString<RewriteApiResponse>(raw).text
        }
    }

    override suspend fun summarize(text: String): Result<String> {
        val body = json.encodeToString(SummarizeApiRequest(text = text.trim()))
        return executeUnary("/api/v1/ai/summarize", body) { raw ->
            json.decodeFromString<SummarizeApiResponse>(raw).summary
        }
    }

    override suspend fun translate(
        text: String,
        source: String?,
        target: String,
    ): Result<String> {
        val body = json.encodeToString(
            TranslateApiRequest(
                text = text.trim(),
                source = source?.trim()?.takeIf { it.isNotEmpty() },
                target = target.trim(),
            )
        )
        return executeUnary("/api/v1/ai/translate", body) { raw ->
            json.decodeFromString<TranslateApiResponse>(raw).translatedText
        }
    }

    private suspend fun <T> executeUnary(
        path: String,
        bodyJson: String,
        decode: (String) -> T,
    ): Result<T> = withContext(Dispatchers.IO) {
        if (!config.isBackendConfigured) {
            return@withContext Result.failure(AiException(AiError.NotConfigured))
        }
        val token = tokenProvider.getValidAccessToken(forceRefresh = false)
            ?: return@withContext Result.failure(AiException(AiError.Unauthorized))

        try {
            var response = executePost(path, bodyJson, token, acceptSse = false)
            if (response.code == 401) {
                response.close()
                val refreshed = tokenProvider.getValidAccessToken(forceRefresh = true)
                    ?: return@withContext Result.failure(AiException(AiError.Unauthorized))
                response = executePost(path, bodyJson, refreshed, acceptSse = false)
            }
            response.use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val retryAfter = resp.header("Retry-After")?.toIntOrNull()
                    return@withContext Result.failure(AiException(mapHttpError(resp.code, raw, retryAfter)))
                }
                Result.success(decode(raw))
            }
        } catch (_: IOException) {
            Result.failure(AiException(AiError.Offline))
        } catch (e: AiException) {
            Result.failure(e)
        } catch (e: Exception) {
            Result.failure(AiException(AiError.ServerError(e.message)))
        }
    }

    private fun executePost(
        path: String,
        bodyJson: String,
        bearerToken: String,
        acceptSse: Boolean,
    ): Response {
        val builder = Request.Builder()
            .url("${config.normalizedBackendUrl}$path")
            .addHeader("Authorization", "Bearer $bearerToken")
            .addHeader("Content-Type", "application/json")
        if (acceptSse) {
            builder.addHeader("Accept", "text/event-stream")
        }
        builder.post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
        return httpClient.newCall(builder.build()).execute()
    }

    internal fun handleSseFrame(frame: SseFrame): ChatStreamEvent? {
        val data = frame.data.trim()
        if (data.isEmpty()) return null
        if (data == "[DONE]") return ChatStreamEvent.Done()

        return when (frame.event?.lowercase()) {
            "delta" -> {
                val delta = runCatching { json.decodeFromString<SseDeltaPayload>(data).text }.getOrNull()
                delta?.let { ChatStreamEvent.Delta(it) }
            }

            "done" -> {
                val done = runCatching { json.decodeFromString<SseDonePayload>(data) }.getOrNull()
                if (done != null) {
                    ChatStreamEvent.Done(
                        requestId = done.requestId,
                        model = done.model,
                        tokensIn = done.tokensIn,
                        tokensOut = done.tokensOut,
                    )
                } else {
                    ChatStreamEvent.Done()
                }
            }

            "error" -> {
                val err = runCatching { json.decodeFromString<BackendErrorDetail>(data) }.getOrNull()
                ChatStreamEvent.Error(mapCodeToError(err?.code, err?.message, statusCode = 502, retryAfter = null))
            }

            else -> {
                // Fallback if server omits `event:` header and sends delta JSON directly
                runCatching { json.decodeFromString<SseDeltaPayload>(data).text }
                    .getOrNull()
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { ChatStreamEvent.Delta(it) }
            }
        }
    }

    internal fun mapHttpError(statusCode: Int, rawBody: String, retryAfter: Int?): AiError {
        val detail = runCatching {
            json.decodeFromString<BackendErrorEnvelope>(rawBody).error
        }.getOrNull()
        return mapCodeToError(detail?.code, detail?.message, statusCode, retryAfter)
    }

    private fun mapCodeToError(
        code: String?,
        message: String?,
        statusCode: Int,
        retryAfter: Int?,
    ): AiError {
        return when {
            code == "UNAUTHORIZED" || statusCode == 401 -> AiError.Unauthorized
            code == "QUOTA_EXCEEDED" || statusCode == 402 -> AiError.QuotaExceeded
            code == "RATE_LIMITED" || statusCode == 429 -> AiError.RateLimited(retryAfter)
            code == "CONFIG_ERROR" && message?.contains("not configured", ignoreCase = true) == true ->
                AiError.ServerError(message)
            statusCode == 403 && code == "FORBIDDEN" -> AiError.ServerError(message)
            else -> AiError.ServerError(message ?: "Cloud AI request failed (HTTP $statusCode).")
        }
    }

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        val UUID_REGEX = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")
    }
}
