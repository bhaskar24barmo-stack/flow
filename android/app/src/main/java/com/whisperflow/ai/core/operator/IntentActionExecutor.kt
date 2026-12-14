package com.whisperflow.ai.core.operator

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.Settings
import com.whisperflow.ai.core.diagnostics.AppLogger
import com.whisperflow.ai.service.accessibility.WhisperAccessibilityService
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

data class ActionExecutionResult(
    val success: Boolean,
    val detail: String,
    val usedAccessibilityFallback: Boolean = false,
)

/**
 * Executes strictly whitelisted, user-confirmed commands using official Android Intents first.
 * Never auto-sends SMS/calls; AccessibilityService is only used as a consented fallback when
 * no official Intent exists (e.g., opening notifications shade if requested).
 */
@Singleton
class IntentActionExecutor @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun execute(
        validated: ValidatedAction,
        accessibilityFallbackConsented: Boolean,
    ): ActionExecutionResult {
        val cmd = validated.command
        return when (cmd.action) {
            OperatorActionType.OPEN_APP -> launchAppByNameOrPackage(cmd.target)
            OperatorActionType.OPEN_SETTINGS -> openSettings(cmd.target, accessibilityFallbackConsented)
            OperatorActionType.SET_ALARM -> setAlarm(cmd)
            OperatorActionType.SET_TIMER -> setTimer(cmd)
            OperatorActionType.CREATE_REMINDER -> createReminder(cmd)
            OperatorActionType.DIAL_CALL -> dialPhone(cmd.target)
            OperatorActionType.COMPOSE_MESSAGE -> composeMessage(cmd.target, cmd.message)
            OperatorActionType.MAP_SEARCH -> searchMaps(cmd.target)
        }
    }

    private fun launchAppByNameOrPackage(query: String): ActionExecutionResult {
        val pm = context.packageManager
        val raw = query.trim().trim('"', '\'')
        pm.getLaunchIntentForPackage(raw)?.let { intent ->
            return startActivityIntent(intent, "Opened $raw")
        }

        val normalized = SPOKEN_APP_ALIASES[raw.lowercase()] ?: raw.lowercase()
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val candidates = runCatching { pm.queryIntentActivities(launcher, 0) }.getOrNull().orEmpty()
        val match = candidates
            .mapNotNull { ri ->
                val pkg = ri.activityInfo?.packageName?.lowercase().orEmpty()
                val label = ri.loadLabel(pm)?.toString().orEmpty()
                val labelLower = label.lowercase()
                val score = when {
                    labelLower == normalized || pkg == normalized -> 100
                    labelLower.startsWith(normalized) -> 80
                    labelLower.contains(normalized) -> 60
                    pkg.contains(normalized) -> 40
                    normalized.contains(labelLower) && labelLower.length >= 3 -> 25
                    else -> 0
                }
                if (score > 0) score to ri else null
            }
            .maxByOrNull { it.first }
            ?.second

        val pkg = match?.activityInfo?.packageName
            ?: return ActionExecutionResult(false, "App '$query' not found on device.")
        val intent = pm.getLaunchIntentForPackage(pkg)
            ?: return ActionExecutionResult(false, "App '$query' has no launcher activity.")
        return startActivityIntent(intent, "Opened ${match.loadLabel(pm)}")
    }

    private fun openSettings(key: String, a11yConsented: Boolean): ActionExecutionResult {
        val action = when (key) {
            "wifi" -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "accessibility" -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            "notifications" -> Settings.ACTION_APP_NOTIFICATION_SETTINGS
            "battery" -> Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS
            "display" -> Settings.ACTION_DISPLAY_SETTINGS
            "sound" -> Settings.ACTION_SOUND_SETTINGS
            "location" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            "security" -> Settings.ACTION_SECURITY_SETTINGS
            "apps" -> Settings.ACTION_APPLICATION_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        val intent = Intent(action).apply {
            if (action == Settings.ACTION_APP_NOTIFICATION_SETTINGS) {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
        }
        val res = startActivityIntent(intent, "Opened $key settings")
        if (!res.success && key == "notifications" && a11yConsented) {
            val a11y = WhisperAccessibilityService.instance
            if (a11y != null && a11y.performGlobalAction(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)) {
                return ActionExecutionResult(true, "Opened notifications via consented Accessibility", usedAccessibilityFallback = true)
            }
        }
        return res
    }

    private fun setAlarm(cmd: ParsedCommand): ActionExecutionResult {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, cmd.hour ?: 8)
            putExtra(AlarmClock.EXTRA_MINUTES, cmd.minute ?: 0)
            putExtra(AlarmClock.EXTRA_MESSAGE, cmd.label.ifBlank { "WhisperFlow Alarm" })
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        return startActivityIntent(intent, "Opened Clock to confirm alarm")
    }

    private fun setTimer(cmd: ParsedCommand): ActionExecutionResult {
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, cmd.seconds ?: 60)
            putExtra(AlarmClock.EXTRA_MESSAGE, cmd.label.ifBlank { "WhisperFlow Timer" })
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        return startActivityIntent(intent, "Opened Clock to start timer")
    }

    private fun createReminder(cmd: ParsedCommand): ActionExecutionResult {
        val title = cmd.label.ifBlank { cmd.message }.ifBlank { cmd.target }
        val startMs = System.currentTimeMillis() + 3_600_000L
        val calIntent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, title)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMs)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, startMs + 1_800_000L)
        }
        return startActivityIntent(calIntent, "Opened Calendar event composer")
    }

    private fun dialPhone(number: String): ActionExecutionResult {
        // ACTION_DIAL opens the dialer without placing the call automatically.
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(number)}"))
        return startActivityIntent(intent, "Opened phone dialer for $number")
    }

    private fun composeMessage(recipient: String, body: String): ActionExecutionResult {
        // ACTION_SENDTO opens the messaging app in compose mode only; never auto-sends.
        val uri = if (recipient.isNotBlank()) {
            Uri.parse("smsto:${Uri.encode(recipient)}")
        } else {
            Uri.parse("smsto:")
        }
        val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
            if (body.isNotBlank()) putExtra("sms_body", body)
        }
        return startActivityIntent(intent, "Opened message composer")
    }

    private fun searchMaps(query: String): ActionExecutionResult {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(query)}"))
        return startActivityIntent(intent, "Opened Maps search for $query")
    }

    private fun startActivityIntent(intent: Intent, successMessage: String): ActionExecutionResult = try {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        AppLogger.i(TAG, successMessage)
        ActionExecutionResult(true, successMessage)
    } catch (e: Exception) {
        AppLogger.w(TAG, "Intent launch failed: ${intent.action}", e)
        ActionExecutionResult(false, "No app on this device can handle that command.")
    }

    private companion object {
        const val TAG = "IntentExecutor"
        val SPOKEN_APP_ALIASES = mapOf(
            "wa" to "whatsapp",
            "whats app" to "whatsapp",
            "yt" to "youtube",
            "insta" to "instagram",
            "ig" to "instagram",
            "calc" to "calculator",
            "cam" to "camera",
            "msgs" to "messages",
            "sms" to "messages",
            "gm" to "gmail",
            "mail" to "gmail",
            "gmaps" to "maps",
            "google maps" to "maps",
            "tg" to "telegram",
            "tele" to "telegram",
            "x" to "twitter",
            "browser" to "chrome",
            "music" to "spotify",
        )
    }
}
