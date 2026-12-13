package com.whisperflow.ai.core.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.whisperflow.ai.core.diagnostics.AppLogger
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Stores [AuthSession] encrypted with an AES-256-GCM key backed by `AndroidKeyStore`.
 * Falls back cleanly (clearing corrupted ciphertext) if an OEM keystore resets its keys.
 */
@Singleton
class SecureTokenStore @Inject constructor(
    @ApplicationContext context: Context,
    private val json: Json,
) : TokenStore {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    override fun readSession(): AuthSession? = synchronized(lock) {
        val encoded = prefs.getString(KEY_SESSION_BLOB, null) ?: return@synchronized null
        return@synchronized runCatching {
            val raw = Base64.decode(encoded, Base64.NO_WRAP)
            require(raw.size > 4) { "Corrupt encrypted blob" }
            val buf = ByteBuffer.wrap(raw)
            val ivLen = buf.int
            require(ivLen in 12..32 && raw.size > 4 + ivLen) { "Invalid IV length" }
            val iv = ByteArray(ivLen)
            buf.get(iv)
            val cipherText = ByteArray(buf.remaining())
            buf.get(cipherText)

            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            val plain = cipher.doFinal(cipherText).toString(Charsets.UTF_8)
            json.decodeFromString<AuthSession>(plain)
        }.onFailure { err ->
            AppLogger.w(TAG, "Failed to decrypt stored session; clearing", err)
            prefs.edit().remove(KEY_SESSION_BLOB).apply()
        }.getOrNull()
    }

    override fun saveSession(session: AuthSession) = synchronized(lock) {
        runCatching {
            val plain = json.encodeToString(session).toByteArray(Charsets.UTF_8)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
            val iv = cipher.iv
            val encrypted = cipher.doFinal(plain)
            val payload = ByteBuffer.allocate(4 + iv.size + encrypted.size)
                .putInt(iv.size)
                .put(iv)
                .put(encrypted)
                .array()
            val b64 = Base64.encodeToString(payload, Base64.NO_WRAP)
            prefs.edit().putString(KEY_SESSION_BLOB, b64).apply()
        }.onFailure { err ->
            AppLogger.e(TAG, "Failed to encrypt auth session", err)
        }
        Unit
    }

    override fun clear() = synchronized(lock) {
        prefs.edit()
            .remove(KEY_SESSION_BLOB)
            .remove(KEY_PKCE_VERIFIER)
            .apply()
    }

    override fun savePendingPkceVerifier(verifier: String?) = synchronized(lock) {
        if (verifier == null) {
            prefs.edit().remove(KEY_PKCE_VERIFIER).apply()
        } else {
            prefs.edit().putString(KEY_PKCE_VERIFIER, verifier).apply()
        }
    }

    override fun consumePendingPkceVerifier(): String? = synchronized(lock) {
        val v = prefs.getString(KEY_PKCE_VERIFIER, null)
        if (v != null) prefs.edit().remove(KEY_PKCE_VERIFIER).apply()
        v
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = (ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
        if (existing != null) return existing

        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGen.init(spec)
        return keyGen.generateKey()
    }

    private companion object {
        const val TAG = "SecureTokenStore"
        const val PREFS_NAME = "whisperflow_secure_auth"
        const val KEY_SESSION_BLOB = "session_blob_v1"
        const val KEY_PKCE_VERIFIER = "pending_pkce_verifier"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "whisperflow_auth_aes_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_BITS = 128
    }
}
