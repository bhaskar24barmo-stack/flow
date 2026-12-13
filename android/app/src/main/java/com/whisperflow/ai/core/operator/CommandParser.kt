package com.whisperflow.ai.core.operator

import com.whisperflow.ai.core.ai.AiRepository
import com.whisperflow.ai.core.ai.RewriteMode
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CommandParser @Inject constructor(
    private val aiRepository: AiRepository,
    private val json: Json,
) {
    /**
     * Parses spoken/typed commands into a strictly whitelisted [ValidatedAction].
     * Uses fast deterministic local parsing first, falling back to Cloud AI structured parsing
     * when online & signed in, always validating output with [ActionWhitelistValidator].
     */
    suspend fun parse(utterance: String): Result<ValidatedAction> {
        val cleaned = utterance.trim()
        if (cleaned.isEmpty()) {
            return Result.failure(IllegalArgumentException("Speak or enter a command first."))
        }

        parseLocal(cleaned)?.let { localCmd ->
            return ActionWhitelistValidator.validate(localCmd, usedAiParser = false)
        }

        if (!aiRepository.isCloudReady()) {
            return Result.failure(
                IllegalArgumentException(
                    "Couldn't match command locally. Try 'open WhatsApp', 'set timer for 5 minutes', " +
                        "'set alarm for 7:30', 'search maps for coffee', or sign in for Cloud AI parsing."
                )
            )
        }

        val instruction = """
            Convert the user's phone voice command into ONE JSON object only (no markdown, no explanation).
            Allowed "action" values ONLY: OPEN_APP, OPEN_SETTINGS, SET_ALARM, SET_TIMER, CREATE_REMINDER, DIAL_CALL, COMPOSE_MESSAGE, MAP_SEARCH.
            Schema: {"action":"...","target":"...","message":"...","hour":null,"minute":null,"seconds":null,"label":"..."}
            Never auto-send messages; COMPOSE_MESSAGE only prepares text. If unsupported, return {"action":"OPEN_SETTINGS","target":"invalid"}.
        """.trimIndent()

        val aiResult = aiRepository.rewrite(cleaned, RewriteMode.CUSTOM, instruction)
        return aiResult.fold(
            onSuccess = { raw ->
                parseAiJson(raw).flatMap { cmd ->
                    ActionWhitelistValidator.validate(cmd, usedAiParser = true)
                }
            },
            onFailure = { err -> Result.failure(err) },
        )
    }

    internal fun parseAiJson(raw: String): Result<ParsedCommand> = runCatching {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) {
            throw IllegalArgumentException("AI parser did not return structured JSON.")
        }
        val slice = raw.substring(start, end + 1)
        json.decodeFromString<ParsedCommand>(slice)
    }

    companion object {
        private val alarmRegex = Regex("""(?i)\b(?:set\s+)?alarm\s+(?:for\s+)?(\d{1,2})(?::(\d{2}))?\s*(am|pm)?\b""")
        private val timerRegex = Regex("""(?i)\b(?:set\s+)?timer\s+(?:for\s+)?(\d+)\s*(seconds?|secs?|s|minutes?|mins?|m|hours?|hrs?|h)\b""")
        private val reminderRegex = Regex("""(?i)^(?:remind me to|create (?:a )?reminder(?: to)?)\s+(.+)$""")
        private val callRegex = Regex("""(?i)^(?:call|dial)\s+([0-9+\-*#\s]{3,})$""")
        private val composeRegex = Regex("""(?i)^(?:text|message|sms|send message to)\s+([^\s:]+)(?:\s+(?:saying|that|:)\s+(.+))?$""")
        private val mapRegex = Regex("""(?i)^(?:search maps?(?: for)?|directions? to|navigate to|find on maps?)\s+(.+)$""")
        private val settingsRegex = Regex("""(?i)^(?:open\s+)?(wifi|wi-fi|bluetooth|accessibility|notifications?|battery|display|sound|location|security|apps?)\s+settings$|^open settings$""")
        private val openAppRegex = Regex("""(?i)^(?:open|launch|start)\s+(.+)$""")

        fun parseLocal(utterance: String): ParsedCommand? {
            val text = utterance.trim()

            alarmRegex.find(text)?.let { m ->
                var hour = m.groupValues[1].toIntOrNull() ?: return null
                val minute = m.groupValues[2].toIntOrNull() ?: 0
                val ampm = m.groupValues[3].lowercase()
                if (ampm == "pm" && hour in 1..11) hour += 12
                if (ampm == "am" && hour == 12) hour = 0
                return ParsedCommand(
                    action = OperatorActionType.SET_ALARM,
                    hour = hour,
                    minute = minute,
                    label = "WhisperFlow Alarm",
                )
            }

            timerRegex.find(text)?.let { m ->
                val amount = m.groupValues[1].toIntOrNull() ?: return null
                val unit = m.groupValues[2].lowercase()
                val multiplier = when {
                    unit.startsWith("h") -> 3600
                    unit.startsWith("m") -> 60
                    else -> 1
                }
                return ParsedCommand(
                    action = OperatorActionType.SET_TIMER,
                    seconds = amount * multiplier,
                    label = "WhisperFlow Timer",
                )
            }

            reminderRegex.find(text)?.let { m ->
                return ParsedCommand(
                    action = OperatorActionType.CREATE_REMINDER,
                    label = m.groupValues[1].trim(),
                )
            }

            callRegex.find(text)?.let { m ->
                return ParsedCommand(
                    action = OperatorActionType.DIAL_CALL,
                    target = m.groupValues[1].trim(),
                )
            }

            composeRegex.find(text)?.let { m ->
                return ParsedCommand(
                    action = OperatorActionType.COMPOSE_MESSAGE,
                    target = m.groupValues[1].trim(),
                    message = m.groupValues[2].trim(),
                )
            }

            mapRegex.find(text)?.let { m ->
                return ParsedCommand(
                    action = OperatorActionType.MAP_SEARCH,
                    target = m.groupValues[1].trim(),
                )
            }

            settingsRegex.find(text)?.let { m ->
                val rawKey = m.groupValues[1].lowercase().replace("-", "")
                val key = when {
                    rawKey.startsWith("notification") -> "notifications"
                    rawKey.startsWith("app") -> "apps"
                    rawKey.isBlank() -> "settings"
                    else -> rawKey
                }
                return ParsedCommand(
                    action = OperatorActionType.OPEN_SETTINGS,
                    target = key,
                )
            }

            openAppRegex.find(text)?.let { m ->
                val app = m.groupValues[1].trim()
                if (app.isNotEmpty()) {
                    return ParsedCommand(
                        action = OperatorActionType.OPEN_APP,
                        target = app,
                    )
                }
            }

            return null
        }
    }
}

private inline fun <T, R> Result<T>.flatMap(transform: (T) -> Result<R>): Result<R> =
    fold(onSuccess = transform, onFailure = { Result.failure(it) })
