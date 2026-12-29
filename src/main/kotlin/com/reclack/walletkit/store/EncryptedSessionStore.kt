package com.reclack.walletkit.store

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.reclack.walletkit.model.Tokens
import kotlinx.serialization.json.Json

/**
 * Preferences encrypted with a key held in the Android keystore.
 *
 * A refresh token is a credential with a long life, so it belongs nowhere else:
 * not in plain preferences, not in a file, never in a log.
 */
class EncryptedSessionStore(
    context: Context,
    fileName: String = "reclack.session",
    private val key: String = "session",
) : SessionStore {

    private val json = Json { ignoreUnknownKeys = true }

    private val preferences = EncryptedSharedPreferences.create(
        context.applicationContext,
        fileName,
        MasterKey.Builder(context.applicationContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    override fun read(): Tokens? {
        val raw = preferences.getString(key, null) ?: return null
        return try {
            json.decodeFromString(Tokens.serializer(), raw)
        } catch (_: Exception) {
            // Unreadable is the same as absent, and keeping it would fail every
            // launch: the person signs in again once.
            clear()
            null
        }
    }

    override fun write(tokens: Tokens) {
        preferences.edit()
            .putString(key, json.encodeToString(Tokens.serializer(), tokens))
            .apply()
    }

    override fun clear() {
        preferences.edit().remove(key).apply()
    }
}
