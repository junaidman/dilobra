package com.duckduckgo.history.impl.store

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import logcat.LogPriority.WARN
import logcat.asLog
import logcat.logcat
import java.security.SecureRandom

object EncryptedHistoryKeyManager {

    private const val ENCRYPTED_PREFS_NAME = "com.dilobra.history.secure"
    private const val KEY_DB_PASSPHRASE = "history_db_passphrase_v1"
    private const val PASSPHRASE_BYTE_LENGTH = 32
    const val LEGACY_DB_NAME = "history.db"
    const val ENCRYPTED_DB_NAME = "history_encrypted.db"

    @Synchronized
    fun createEncryptedPrefs(context: Context): SharedPreferences {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            context,
            ENCRYPTED_PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    @Synchronized
    fun getOrCreateDatabasePassphrase(context: Context): ByteArray {
        val prefs = createEncryptedPrefs(context)
        val existing = prefs.getString(KEY_DB_PASSPHRASE, null)
        if (!existing.isNullOrBlank()) {
            return Base64.decode(existing, Base64.NO_WRAP)
        }
        val keyBytes = ByteArray(PASSPHRASE_BYTE_LENGTH).also { SecureRandom().nextBytes(it) }
        val encoded = Base64.encodeToString(keyBytes, Base64.NO_WRAP)
        prefs.edit(commit = true) {
            putString(KEY_DB_PASSPHRASE, encoded)
        }
        return keyBytes
    }

    fun deleteLegacyUnencryptedDatabase(context: Context) {
        val dbFile = context.getDatabasePath(LEGACY_DB_NAME)
        if (dbFile.exists()) {
            runCatching {
                context.deleteDatabase(LEGACY_DB_NAME)
            }.onFailure {
                logcat(WARN) { "Could not delete legacy history.db: ${it.asLog()}" }
            }
        }
        listOf("-wal", "-shm", "-journal").forEach { suffix ->
            val extra = java.io.File("${dbFile.absolutePath}$suffix")
            if (extra.exists()) {
                runCatching { extra.delete() }
            }
        }
    }
}
