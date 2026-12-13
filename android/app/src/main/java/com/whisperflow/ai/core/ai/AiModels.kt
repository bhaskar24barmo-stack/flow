package com.whisperflow.ai.core.ai

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class ChatRole {
    @SerialName("user")
    USER,

    @SerialName("assistant")
    ASSISTANT,

    @SerialName("system")
    SYSTEM,
}

@Serializable
data class ChatMessage(
    val role: ChatRole,
    val content: String,
)

@Serializable
enum class RewriteMode(val wireName: String, val label: String) {
    @SerialName("grammar")
    GRAMMAR("grammar", "Grammar"),

    @SerialName("formal")
    FORMAL("formal", "Formal"),

    @SerialName("casual")
    CASUAL("casual", "Casual"),

    @SerialName("shorter")
    SHORTER("shorter", "Shorter"),

    @SerialName("longer")
    LONGER("longer", "Longer"),

    @SerialName("polish")
    POLISH("polish", "AI Polish"),

    @SerialName("custom")
    CUSTOM("custom", "Custom"),
}

sealed interface ChatStreamEvent {
    data class Delta(val text: String) : ChatStreamEvent
    data class Done(
        val requestId: String? = null,
        val model: String? = null,
        val tokensIn: Int = 0,
        val tokensOut: Int = 0,
    ) : ChatStreamEvent

    data class Error(val error: AiError) : ChatStreamEvent
}

sealed class AiError(val userMessage: String) {
    data object Unauthorized : AiError("Sign in to use Cloud AI.")
    data object QuotaExceeded : AiError("Daily Cloud AI quota reached. Try again tomorrow.")
    data class RateLimited(val retryAfterSeconds: Int? = null) :
        AiError(
            if (retryAfterSeconds != null && retryAfterSeconds > 0) {
                "Rate limited — wait ${retryAfterSeconds}s and retry."
            } else {
                "Too many requests. Please try again shortly."
            }
        )

    data object Offline : AiError("You appear to be offline. Dictation & on-device translation still work.")
    data object NotConfigured : AiError("Cloud backend URL is not configured in local.properties.")
    data class ServerError(val detail: String? = null) :
        AiError(detail?.takeIf { it.isNotBlank() } ?: "Cloud AI failed. Please try again.")
}

class AiException(val error: AiError) : Exception(error.userMessage)
