package com.whisperflow.ai.core.permissions

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

data class OemGuidance(
    val manufacturerLabel: String,
    val steps: String,
    val hasDirectAutostartIntent: Boolean,
)

/**
 * Helpers for Android battery optimization exemption and OEM-specific autostart / background
 * restrictions (Xiaomi, Oppo, Vivo, Realme, OnePlus, Samsung).
 */
object OemSetupHelper {

    fun isIgnoringBatteryOptimizations(context: Context): Boolean = runCatching {
        val pm = context.getSystemService(PowerManager::class.java) ?: return false
        pm.isIgnoringBatteryOptimizations(context.packageName)
    }.getOrDefault(false)

    fun openIgnoreBatteryOptimizations(context: Context) {
        val pkgUri = Uri.parse("package:${context.packageName}")
        val candidates = listOf(
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkgUri),
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri),
        )
        launchFirstResolvable(context, candidates)
    }

    fun getGuidance(manufacturer: String = Build.MANUFACTURER): OemGuidance {
        val m = manufacturer.trim().lowercase()
        return when {
            m.contains("xiaomi") || m.contains("redmi") || m.contains("poco") -> OemGuidance(
                manufacturerLabel = "Xiaomi / MIUI / HyperOS",
                steps = "Enable Autostart, set Battery saver to No restrictions, and lock Flowba AI in Recents.",
                hasDirectAutostartIntent = true,
            )
            m.contains("oppo") || m.contains("realme") -> OemGuidance(
                manufacturerLabel = "Oppo / Realme (ColorOS)",
                steps = "Enable Auto-launch, allow Background activity, and allow Floating Windows.",
                hasDirectAutostartIntent = true,
            )
            m.contains("vivo") || m.contains("iqoo") -> OemGuidance(
                manufacturerLabel = "Vivo / iQOO (Funtouch / OriginOS)",
                steps = "Enable Autostart, allow Floating windows & High background power consumption.",
                hasDirectAutostartIntent = true,
            )
            m.contains("oneplus") -> OemGuidance(
                manufacturerLabel = "OnePlus (OxygenOS)",
                steps = "Allow Auto-launch and set Battery optimization to Don't optimize.",
                hasDirectAutostartIntent = true,
            )
            m.contains("samsung") -> OemGuidance(
                manufacturerLabel = "Samsung (One UI)",
                steps = "Set Battery to Unrestricted and remove Flowba AI from Sleeping / Deep sleeping apps.",
                hasDirectAutostartIntent = true,
            )
            else -> OemGuidance(
                manufacturerLabel = manufacturer.ifBlank { "Android" },
                steps = "Set App Battery usage to Unrestricted and allow background activity.",
                hasDirectAutostartIntent = false,
            )
        }
    }

    fun openOemBackgroundSettings(context: Context): Boolean {
        val m = Build.MANUFACTURER.trim().lowercase()
        val oemIntents = mutableListOf<Intent>()
        when {
            m.contains("xiaomi") || m.contains("redmi") || m.contains("poco") -> {
                oemIntents += Intent().setComponent(
                    ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")
                )
            }
            m.contains("oppo") || m.contains("realme") -> {
                oemIntents += Intent().setComponent(
                    ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity")
                )
                oemIntents += Intent().setComponent(
                    ComponentName("com.oplus.safecenter", "com.oplus.safecenter.permission.startup.StartupAppListActivity")
                )
            }
            m.contains("vivo") || m.contains("iqoo") -> {
                oemIntents += Intent().setComponent(
                    ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity")
                )
                oemIntents += Intent().setComponent(
                    ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity")
                )
            }
            m.contains("oneplus") -> {
                oemIntents += Intent().setComponent(
                    ComponentName("com.oneplus.security", "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity")
                )
            }
            m.contains("samsung") -> {
                oemIntents += Intent().setComponent(
                    ComponentName("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity")
                )
                oemIntents += Intent().setComponent(
                    ComponentName("com.samsung.android.sm", "com.samsung.android.sm.battery.ui.BatteryActivity")
                )
            }
        }
        oemIntents += Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        )
        return launchFirstResolvable(context, oemIntents)
    }

    private fun launchFirstResolvable(context: Context, intents: List<Intent>): Boolean {
        for (candidate in intents) {
            val intent = Intent(candidate).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val resolved = runCatching {
                intent.resolveActivity(context.packageManager) != null
            }.getOrDefault(false)
            if (resolved) {
                val launched = runCatching { context.startActivity(intent) }.isSuccess
                if (launched) return true
            }
        }
        return false
    }
}
