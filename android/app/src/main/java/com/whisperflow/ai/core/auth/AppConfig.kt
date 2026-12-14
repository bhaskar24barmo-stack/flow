package com.whisperflow.ai.core.auth

/**
 * Runtime configuration populated from `BuildConfig` and local device client ID.
 * Never contains service-role keys or AI provider secrets.
 */
data class AppConfig(
    val backendUrl: String,
    val supabaseUrl: String,
    val supabaseAnonKey: String,
    val googleWebClientId: String,
    val guestClientId: String = "flowba-android-guest",
) {
    val isBackendConfigured: Boolean
        get() = backendUrl.isNotBlank()

    val isSupabaseConfigured: Boolean
        get() = supabaseUrl.isNotBlank() && supabaseAnonKey.isNotBlank()

    val normalizedBackendUrl: String
        get() = backendUrl.trim().trimEnd('/')

    val normalizedSupabaseUrl: String
        get() = supabaseUrl.trim().trimEnd('/')
}
