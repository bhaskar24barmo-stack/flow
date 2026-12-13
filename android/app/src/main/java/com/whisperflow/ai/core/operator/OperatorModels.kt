package com.whisperflow.ai.core.operator

import kotlinx.serialization.Serializable

/** Strict whitelist of user-permitted phone operator action types. */
enum class OperatorActionType(val label: String) {
    OPEN_APP("Open App"),
    OPEN_SETTINGS("Open Settings"),
    SET_ALARM("Set Alarm"),
    SET_TIMER("Set Timer"),
    CREATE_REMINDER("Create Reminder"),
    DIAL_CALL("Start Call (Dialer)"),
    COMPOSE_MESSAGE("Compose Message"),
    MAP_SEARCH("Map Search"),
}

@Serializable
data class ParsedCommand(
    val action: OperatorActionType,
    val target: String = "",
    val message: String = "",
    val hour: Int? = null,
    val minute: Int? = null,
    val seconds: Int? = null,
    val label: String = "",
)

data class ValidatedAction(
    val command: ParsedCommand,
    val summary: String,
    val usedAiParser: Boolean,
)

object ActionWhitelistValidator {
    private val allowedSettingsKeys = setOf(
        "wifi",
        "bluetooth",
        "accessibility",
        "notifications",
        "battery",
        "display",
        "sound",
        "location",
        "security",
        "apps",
        "settings",
    )

    private val unsafeSchemeRegex = Regex("""(?i)\b(javascript|file|content|intent|android-app):""")
    private val phoneAllowedRegex = Regex("""[^0-9+*#,\-]""")

    fun validate(raw: ParsedCommand, usedAiParser: Boolean = false): Result<ValidatedAction> {
        val cleanTarget = sanitizeText(raw.target)
        val cleanMessage = sanitizeText(raw.message)
        val cleanLabel = sanitizeText(raw.label)

        if (unsafeSchemeRegex.containsMatchIn(cleanTarget) || unsafeSchemeRegex.containsMatchIn(cleanMessage)) {
            return Result.failure(IllegalArgumentException("Blocked unsafe URI scheme in command."))
        }

        val normalized = raw.copy(
            target = cleanTarget,
            message = cleanMessage,
            label = cleanLabel,
        )

        val summary = when (normalized.action) {
            OperatorActionType.OPEN_APP -> {
                if (normalized.target.isBlank()) {
                    return Result.failure(IllegalArgumentException("Specify which app to open."))
                }
                "Open app: ${normalized.target}"
            }

            OperatorActionType.OPEN_SETTINGS -> {
                val key = normalized.target.lowercase().trim().ifBlank { "settings" }
                val matched = allowedSettingsKeys.firstOrNull { key.contains(it) }
                    ?: return Result.failure(IllegalArgumentException("Settings page '$key' is not in the whitelist."))
                return Result.success(
                    ValidatedAction(
                        command = normalized.copy(target = matched),
                        summary = "Open $matched settings",
                        usedAiParser = usedAiParser,
                    )
                )
            }

            OperatorActionType.SET_ALARM -> {
                val h = normalized.hour ?: return Result.failure(IllegalArgumentException("Alarm hour is required."))
                val m = normalized.minute ?: 0
                if (h !in 0..23 || m !in 0..59) {
                    return Result.failure(IllegalArgumentException("Alarm time $h:$m is out of range."))
                }
                val hh = h.toString().padStart(2, '0')
                val mm = m.toString().padStart(2, '0')
                "Set alarm for $hh:$mm" + if (normalized.label.isNotBlank()) " (${normalized.label})" else ""
            }

            OperatorActionType.SET_TIMER -> {
                val sec = normalized.seconds ?: return Result.failure(IllegalArgumentException("Timer duration is required."))
                if (sec !in 1..86_400) {
                    return Result.failure(IllegalArgumentException("Timer must be between 1 second and 24 hours."))
                }
                "Set timer for ${formatDuration(sec)}" + if (normalized.label.isNotBlank()) " (${normalized.label})" else ""
            }

            OperatorActionType.CREATE_REMINDER -> {
                val title = normalized.label.ifBlank { normalized.message }.ifBlank { normalized.target }
                if (title.isBlank()) {
                    return Result.failure(IllegalArgumentException("Specify what to be reminded about."))
                }
                "Create reminder: $title"
            }

            OperatorActionType.DIAL_CALL -> {
                val digits = phoneAllowedRegex.replace(normalized.target, "")
                if (digits.length < 3) {
                    return Result.failure(IllegalArgumentException("Provide a valid phone number to dial."))
                }
                return Result.success(
                    ValidatedAction(
                        command = normalized.copy(target = digits),
                        summary = "Open dialer for $digits (you confirm before calling)",
                        usedAiParser = usedAiParser,
                    )
                )
            }

            OperatorActionType.COMPOSE_MESSAGE -> {
                if (normalized.target.isBlank() && normalized.message.isBlank()) {
                    return Result.failure(IllegalArgumentException("Provide a recipient or message body to compose."))
                }
                "Compose message" +
                    (if (normalized.target.isNotBlank()) " to ${normalized.target}" else "") +
                    (if (normalized.message.isNotBlank()) ": \"${normalized.message.take(60)}\"" else "") +
                    " (compose only, never auto-sent)"
            }

            OperatorActionType.MAP_SEARCH -> {
                val q = normalized.target.ifBlank { normalized.label }
                if (q.isBlank()) {
                    return Result.failure(IllegalArgumentException("Specify a place or address to search on Maps."))
                }
                return Result.success(
                    ValidatedAction(
                        command = normalized.copy(target = q),
                        summary = "Search Maps for: $q",
                        usedAiParser = usedAiParser,
                    )
                )
            }
        }

        return Result.success(
            ValidatedAction(
                command = normalized,
                summary = summary,
                usedAiParser = usedAiParser,
            )
        )
    }

    private fun sanitizeText(input: String): String =
        input.trim().replace(Regex("""[\r\n\u0000]"""), " ").take(240)

    private fun formatDuration(totalSec: Int): String {
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return buildList {
            if (h > 0) add("${h}h")
            if (m > 0) add("${m}m")
            if (s > 0 || isEmpty()) add("${s}s")
        }.joinToString(" ")
    }
}
