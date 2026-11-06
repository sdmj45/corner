package com.thecorner.data.ai

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.thecorner.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Conservation de la clé d'API Gemini fournie par l'utilisateur.
 *
 * Le cahier des charges interdit d'embarquer une clé dans l'APK, de la coder en
 * dur ou de l'exposer dans Git. Une clé **saisie par l'utilisateur à
 * l'exécution** ne tombe sous aucune de ces interdictions : ce n'est pas un
 * secret distribué avec l'application, c'est l'identifiant personnel de son
 * propriétaire, au même titre qu'un mot de passe.
 *
 * Elle est stockée dans un fichier chiffré par une clé maîtresse du Android
 * Keystore. Elle ne part jamais ailleurs que vers l'API Google, et n'est pas
 * incluse dans les sauvegardes (`allowBackup=false`).
 */
@Singleton
class AiKeyStore @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {

    private val preferences: SharedPreferences by lazy {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()

        EncryptedSharedPreferences.create(
            context,
            FILE_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    suspend fun hasKey(): Boolean = withContext(ioDispatcher) {
        !preferences.getString(KEY_API, null).isNullOrBlank()
    }

    suspend fun read(): String? = withContext(ioDispatcher) {
        preferences.getString(KEY_API, null)?.takeIf { it.isNotBlank() }
    }

    suspend fun store(apiKey: String) = withContext(ioDispatcher) {
        preferences.edit().putString(KEY_API, apiKey.trim()).apply()
    }

    suspend fun clear() = withContext(ioDispatcher) {
        preferences.edit().remove(KEY_API).apply()
    }

    /**
     * Aperçu non réversible, pour que l'utilisateur reconnaisse sa clé sans
     * qu'elle soit lisible à l'écran.
     */
    suspend fun maskedPreview(): String? = withContext(ioDispatcher) {
        val key = preferences.getString(KEY_API, null)?.takeIf { it.isNotBlank() }
            ?: return@withContext null
        if (key.length <= 8) "••••" else "${key.take(4)}••••${key.takeLast(4)}"
    }

    private companion object {
        const val FILE_NAME = "corner_ai_credentials"
        const val KEY_API = "gemini_api_key"
    }
}
