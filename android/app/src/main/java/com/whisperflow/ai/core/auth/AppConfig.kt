package com.whisperflow.ai.core.auth

/**
 * Runtime configuration populated from `BuildConfig` (which reads optional `local.properties`).
 * Never contains service-role keys or AI provider secrets.
 */
data class AppConfig(
    val backendUrl: String,
    val supabaseUrl: String,
    val supabaseAnonKey: String,
    val googleWebClientId: String,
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
