package com.whisperflow.ai.service.overlay

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.whisperflow.ai.MainActivity
import com.whisperflow.ai.core.diagnostics.AppLogger
import com.whisperflow.ai.core.permissions.PermissionChecks
import com.whisperflow.ai.data.SettingsRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Restarts [OverlayService] after device reboot or app update if the user previously
 * enabled the always-on floating companion. If Android 14+ restricts starting a microphone
 * foreground service from boot, posts a one-tap notification to re-arm it.
 */
@AndroidEntryPoint
class BootReceiver : BroadcastReceiver() {

    @Inject lateinit var settingsRepository: SettingsRepository

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val settings = settingsRepository.settings.first()
                if (!settings.overlayDesiredEnabled) return@launch
                if (!PermissionChecks.micGranted(appContext) || !PermissionChecks.overlayGranted(appContext)) {
                    AppLogger.w(TAG, "Skipping boot restart: missing mic or overlay permission")
                    return@launch
                }
                runCatching {
                    OverlayService.start(appContext)
                    AppLogger.i(TAG, "Restarted OverlayService after $action")
                }.onFailure { err ->
                    AppLogger.w(TAG, "OS blocked OverlayService boot start; posting tap-to-restart notice", err)
                    postRestartNotification(appContext)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun postRestartNotification(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(RECOVERY_CHANNEL_ID, "Assistant Recovery", NotificationManager.IMPORTANCE_HIGH)
        )
        val openIntent = PendingIntent.getActivity(
            context,
            3,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, RECOVERY_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Tap to restart Flowba AI")
            .setContentText("Your phone restarted. Tap to bring back your floating assistant.")
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .build()
        nm.notify(RECOVERY_NOTIFICATION_ID, notification)
    }

    private companion object {
        const val TAG = "BootReceiver"
        const val RECOVERY_CHANNEL_ID = "whisperflow_recovery"
        const val RECOVERY_NOTIFICATION_ID = 1003
    }
}
