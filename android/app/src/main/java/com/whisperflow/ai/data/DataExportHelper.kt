package com.whisperflow.ai.data

import com.whisperflow.ai.core.auth.AuthRepository
import com.whisperflow.ai.data.db.ChatDao
import com.whisperflow.ai.data.db.DictationDao
import com.whisperflow.ai.data.db.OperatorLogDao
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class LocalDataExport(
    val exportedAtEpochMs: Long,
    val appVersion: String,
    val dictationsCount: Int,
    val conversationsCount: Int,
    val operatorLogsCount: Int,
    val dictations: List<ExportDictation>,
    val conversations: List<ExportConversation>,
    val operatorLogs: List<ExportOperatorLog>,
    val cloudExportJson: String? = null,
)

@Serializable
data class ExportDictation(
    val createdAt: Long,
    val originalText: String,
    val finalText: String,
    val speechLanguage: String,
    val translatedTo: String?,
    val targetPackage: String?,
    val inserted: Boolean,
)

@Serializable
data class ExportConversation(
    val id: String,
    val title: String,
    val createdAt: Long,
    val messages: List<ExportMessage>,
)

@Serializable
data class ExportMessage(
    val role: String,
    val content: String,
    val createdAt: Long,
)

@Serializable
data class ExportOperatorLog(
    val createdAt: Long,
    val actionType: String,
    val summary: String,
    val status: String,
    val detail: String,
)

@Singleton
class DataExportHelper @Inject constructor(
    private val dictationDao: DictationDao,
    private val chatDao: ChatDao,
    private val operatorLogDao: OperatorLogDao,
    private val authRepository: AuthRepository,
    private val json: Json,
) {
    suspend fun exportJson(appVersion: String): String {
        val dictations = dictationDao.observeAll().first().map {
            ExportDictation(
                createdAt = it.createdAt,
                originalText = it.originalText,
                finalText = it.finalText,
                speechLanguage = it.speechLanguage,
                translatedTo = it.translatedTo,
                targetPackage = it.targetPackage,
                inserted = it.inserted,
            )
        }
        val conversations = chatDao.observeConversations().first().map { conv ->
            val msgs = chatDao.getMessagesOnce(conv.id).map { m ->
                ExportMessage(role = m.role, content = m.content, createdAt = m.createdAt)
            }
            ExportConversation(id = conv.id, title = conv.title, createdAt = conv.createdAt, messages = msgs)
        }
        val logs = operatorLogDao.getAllOnce().map {
            ExportOperatorLog(
                createdAt = it.createdAt,
                actionType = it.actionType,
                summary = it.summary,
                status = it.status,
                detail = it.detail,
            )
        }
        val cloudJson = authRepository.exportCloudData().getOrNull()
        val payload = LocalDataExport(
            exportedAtEpochMs = System.currentTimeMillis(),
            appVersion = appVersion,
            dictationsCount = dictations.size,
            conversationsCount = conversations.size,
            operatorLogsCount = logs.size,
            dictations = dictations,
            conversations = conversations,
            operatorLogs = logs,
            cloudExportJson = cloudJson,
        )
        return json.encodeToString(payload)
    }

    suspend fun wipeAllLocalData() {
        dictationDao.clear()
        chatDao.clearAllConversations()
        operatorLogDao.clear()
    }
}
