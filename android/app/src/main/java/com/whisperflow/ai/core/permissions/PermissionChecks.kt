package com.whisperflow.ai.core.permissions

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.speech.SpeechRecognizer
import android.view.inputmethod.InputMethodManager
import androidx.core.content.ContextCompat
import com.whisperflow.ai.service.accessibility.WhisperAccessibilityService
import com.whisperflow.ai.service.ime.WhisperInputMethodService

object PermissionChecks {
    fun micGranted(c: Context) =
        ContextCompat.checkSelfPermission(c, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun overlayGranted(c: Context) = Settings.canDrawOverlays(c)

    fun notificationsGranted(c: Context) =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun accessibilityEnabled(c: Context): Boolean {
        val enabled = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            ?: return false
        val cn = ComponentName(c, WhisperAccessibilityService::class.java)
        return enabled.split(':').any {
            it.equals(cn.flattenToString(), ignoreCase = true) ||
                it.equals(cn.flattenToShortString(), ignoreCase = true)
        }
    }

    fun accessibilityConnected(): Boolean = WhisperAccessibilityService.instance != null

    fun recognizerAvailable(c: Context): Boolean =
        runCatching { SpeechRecognizer.isRecognitionAvailable(c) }.getOrDefault(false)

    fun imeEnabled(c: Context): Boolean {
        val imm = c.getSystemService(InputMethodManager::class.java) ?: return false
        val cn = ComponentName(c, WhisperInputMethodService::class.java)
        return imm.enabledInputMethodList.any {
            it.component == cn ||
                (it.packageName == c.packageName && it.serviceName == WhisperInputMethodService::class.java.name)
        }
    }

    fun imeSelected(c: Context): Boolean {
        val current = Settings.Secure.getString(c.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            ?: return false
        val cn = ComponentName(c, WhisperInputMethodService::class.java)
        return current.equals(cn.flattenToString(), ignoreCase = true) ||
            current.equals(cn.flattenToShortString(), ignoreCase = true)
    }
}
