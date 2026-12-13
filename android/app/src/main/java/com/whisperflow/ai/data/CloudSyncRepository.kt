package com.whisperflow.ai.data

import com.whisperflow.ai.core.auth.AppConfig
import com.whisperflow.ai.core.auth.AuthRepository
import com.whisperflow.ai.core.diagnostics.AppLogger
import com.whisperflow.ai.data.db.ChatMessageEntity
import com.whisperflow.ai.data.db.ConversationEntity
import com.whisperflow.ai.data.db.DictationEntity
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
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
private data class CloudConversationRow(
    val id: String,
    @SerialName("user_id") val userId: String,
    val title: String,
)

@Serializable
private data class CloudMessageRow(
    val id: String,
    @SerialName("conversation_id") val conversationId: String,
    @SerialName("user_id") val userId: String,
    val role: String,
    val content: String,
)

@Serializable
private data class CloudDictationRow(
    @SerialName("user_id") val userId: String,
    @SerialName("original_text") val originalText: String,
    @SerialName("final_text") val finalText: String,
    @SerialName("speech_language") val speechLanguage: String,
    @SerialName("translated_to") val translatedTo: String? = null,
)

@Serializable
private data class CloudProfileSyncPatch(
    @SerialName("cloud_sync_enabled") val cloudSyncEnabled: Boolean,
)

interface CloudSyncPort {
    suspend fun syncProfilePreference(enabled: Boolean)
    suspend fun syncConversationAndMessages(
        conversation: ConversationEntity,
        messages: List<ChatMessageEntity>,
    )
    suspend fun syncDictationIfOptedIn(entity: DictationEntity, cloudSyncEnabled: Boolean)
}

/**
 * Optional opt-in cloud sync to Supabase Postgres (RLS-enforced per authenticated user).
 * Never runs unless `AppSettings.cloudSyncEnabled` is explicitly enabled AND user is signed in.
 */
@Singleton
class CloudSyncRepository @Inject constructor(
    private val httpClient: OkHttpClient,
    private val config: AppConfig,
    private val authRepository: AuthRepository,
    private val json: Json,
) : CloudSyncPort {

    override suspend fun syncProfilePreference(enabled: Boolean) {
        val session = authRepository.session.value ?: return
        if (!config.isSupabaseConfigured || session.userId.isBlank()) return
        val token = authRepository.getValidAccessToken() ?: return
        postJson(
            url = "${config.normalizedSupabaseUrl}/rest/v1/profiles?id=eq.${session.userId}",
            method = "PATCH",
            token = token,
            bodyJson = json.encodeToString(CloudProfileSyncPatch(cloudSyncEnabled = enabled)),
            prefer = "return=minimal",
        )
    }

    override suspend fun syncConversationAndMessages(
        conversation: ConversationEntity,
        messages: List<ChatMessageEntity>,
    ) {
        val session = authRepository.session.value ?: return
        if (!config.isSupabaseConfigured || session.userId.isBlank()) return
        val token = authRepository.getValidAccessToken() ?: return

        postJson(
            url = "${config.normalizedSupabaseUrl}/rest/v1/conversations",
            method = "POST",
            token = token,
            bodyJson = json.encodeToString(
                CloudConversationRow(
                    id = conversation.id,
                    userId = session.userId,
                    title = conversation.title,
                )
            ),
            prefer = "resolution=merge-duplicates,return=minimal",
        )

        if (messages.isNotEmpty()) {
            val rows = messages.map {
                CloudMessageRow(
                    id = it.id,
                    conversationId = it.conversationId,
                    userId = session.userId,
                    role = it.role,
                    content = it.content,
                )
            }
            postJson(
                url = "${config.normalizedSupabaseUrl}/rest/v1/messages",
                method = "POST",
                token = token,
                bodyJson = json.encodeToString(rows),
                prefer = "resolution=merge-duplicates,return=minimal",
            )
        }
    }

    override suspend fun syncDictationIfOptedIn(entity: DictationEntity, cloudSyncEnabled: Boolean) {
        if (!cloudSyncEnabled) return
        val session = authRepository.session.value ?: return
        if (!config.isSupabaseConfigured || session.userId.isBlank()) return
        val token = authRepository.getValidAccessToken() ?: return

        postJson(
            url = "${config.normalizedSupabaseUrl}/rest/v1/dictations",
            method = "POST",
            token = token,
            bodyJson = json.encodeToString(
                CloudDictationRow(
                    userId = session.userId,
                    originalText = entity.originalText,
                    finalText = entity.finalText,
                    speechLanguage = entity.speechLanguage,
                    translatedTo = entity.translatedTo,
                )
            ),
            prefer = "return=minimal",
        )
    }

    private suspend fun postJson(
        url: String,
        method: String,
        token: String,
        bodyJson: String,
        prefer: String,
    ) = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url(url)
                .addHeader("apikey", config.supabaseAnonKey)
                .addHeader("Authorization", "Bearer $token")
                .addHeader("Content-Type", "application/json")
                .addHeader("Prefer", prefer)
                .method(method, bodyJson.toRequestBody(JSON_MEDIA_TYPE))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    AppLogger.w(TAG, "Cloud sync $method failed with HTTP ${resp.code}")
                }
            }
        }.onFailure { err ->
            AppLogger.w(TAG, "Cloud sync skipped/failed", err)
        }
    }

    private companion object {
        const val TAG = "CloudSyncRepository"
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
