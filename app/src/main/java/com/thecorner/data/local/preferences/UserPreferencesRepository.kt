package com.thecorner.data.local.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.thecorner.core.utils.IdGenerator
import com.thecorner.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(
    name = "corner_preferences",
)

@Singleton
class UserPreferencesRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val idGenerator: IdGenerator,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    private object Keys {
        val FAMILY_ID = stringPreferencesKey("family_id")
        val MEMBER_ID = stringPreferencesKey("member_id")
        val MEMBER_NAME = stringPreferencesKey("member_display_name")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val EXPIRATION_REMINDER_DAYS = intPreferencesKey("expiration_reminder_days")
        val UNUSED_REMINDER_ENABLED = booleanPreferencesKey("unused_reminder_enabled")
        val UNUSED_REMINDER_DAYS = intPreferencesKey("unused_reminder_days")
        val REQUIRE_AUTH_FOR_SECRETS = booleanPreferencesKey("require_auth_for_secrets")
        val HIDE_CONTENT_IN_RECENTS = booleanPreferencesKey("hide_content_in_recents")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val AI_ENABLED = booleanPreferencesKey("ai_enabled")
        val AI_MODEL = stringPreferencesKey("ai_model")

        // Clé familiale scellée par le magasin de clés de l'appareil. Ce qui
        // est stocké ici est une enveloppe chiffrée, jamais la clé elle-même.
        val FAMILY_KEY_ENVELOPE = stringPreferencesKey("family_key_envelope")

        // Famille à laquelle l'enveloppe appartient : empêche d'appliquer la
        // clé d'une famille aux données d'une autre après un changement.
        val FAMILY_KEY_OWNER = stringPreferencesKey("family_key_owner")

        // The family we belong to, kept locally so the screens can render it
        // with no network. None of it is secret: a salt, an iteration count
        // and a verifier are published parameters.
        val FAMILY_NAME = stringPreferencesKey("family_name")
        val FAMILY_CREATED_BY = stringPreferencesKey("family_created_by")
        val FAMILY_CREATED_AT = stringPreferencesKey("family_created_at")
        val FAMILY_SALT = stringPreferencesKey("family_salt")
        val FAMILY_ITERATIONS = intPreferencesKey("family_iterations")
        val FAMILY_VERIFIER = stringPreferencesKey("family_verifier")
    }

    val preferences: Flow<UserPreferences> = context.dataStore.data.map(::toPreferences)

    /**
     * Lit les préférences en garantissant qu'un identifiant de famille et de membre
     * existent. Ils sont créés une seule fois, au premier lancement, et restent
     * valables hors ligne.
     */
    suspend fun current(): UserPreferences = withContext(ioDispatcher) {
        val existing = context.dataStore.data.first()
        if (existing[Keys.FAMILY_ID] == null || existing[Keys.MEMBER_ID] == null) {
            context.dataStore.edit { prefs ->
                if (prefs[Keys.FAMILY_ID] == null) prefs[Keys.FAMILY_ID] = idGenerator.newId()
                if (prefs[Keys.MEMBER_ID] == null) prefs[Keys.MEMBER_ID] = idGenerator.newId()
            }
        }
        toPreferences(context.dataStore.data.first())
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) = edit {
        it[Keys.NOTIFICATIONS_ENABLED] = enabled
    }

    suspend fun setExpirationReminderDays(days: Int) = edit {
        it[Keys.EXPIRATION_REMINDER_DAYS] =
            days.coerceIn(1, 365)
    }

    suspend fun setUnusedCardReminderEnabled(enabled: Boolean) = edit {
        it[Keys.UNUSED_REMINDER_ENABLED] = enabled
    }

    suspend fun setUnusedCardReminderDays(days: Int) = edit {
        it[Keys.UNUSED_REMINDER_DAYS] = days.coerceIn(30, 1095)
    }

    suspend fun setRequireAuthForSecrets(required: Boolean) = edit {
        it[Keys.REQUIRE_AUTH_FOR_SECRETS] = required
    }

    suspend fun setHideContentInRecents(hide: Boolean) = edit {
        it[Keys.HIDE_CONTENT_IN_RECENTS] = hide
    }

    suspend fun setMemberDisplayName(name: String) = edit {
        it[Keys.MEMBER_NAME] = name.trim().take(40)
    }

    suspend fun setOnboardingCompleted(completed: Boolean) = edit {
        it[Keys.ONBOARDING_COMPLETED] = completed
    }

    suspend fun setAiEnabled(enabled: Boolean) = edit { it[Keys.AI_ENABLED] = enabled }

    /**
     * Enregistre l'identifiant du modèle, en le ramenant à la forme attendue
     * par l'API.
     *
     * Le site de Google affiche « Gemini 2.0 Flash » alors que l'API attend
     * « gemini-2.0-flash ». Recopier le nom affiché est l'erreur naturelle, et
     * elle produit un 404 déroutant. On normalise donc au lieu de reprocher.
     */
    suspend fun setAiModel(model: String) = edit {
        it[Keys.AI_MODEL] = normalizeModelName(model)
    }

    private fun normalizeModelName(raw: String): String = raw
        .trim()
        .removePrefix("models/")
        .lowercase(java.util.Locale.ROOT)
        .replace(Regex("\\s+"), "-")
        .take(80)

    // --- Clé familiale scellée (phase 4) ---
    //
    // Volontairement hors de [UserPreferences] : ces valeurs ne sont pas des
    // préférences d'affichage, et rien ne doit les exposer par inadvertance à
    // la couche présentation.

    /** Enveloppe chiffrée de la clé familiale, ou null si l'appareil est verrouillé. */
    suspend fun sealedFamilyKey(): SealedFamilyKey? = withContext(ioDispatcher) {
        val prefs = context.dataStore.data.first()
        val envelope = prefs[Keys.FAMILY_KEY_ENVELOPE] ?: return@withContext null
        val owner = prefs[Keys.FAMILY_KEY_OWNER] ?: return@withContext null
        SealedFamilyKey(envelope = envelope, familyId = owner)
    }

    suspend fun storeSealedFamilyKey(sealed: SealedFamilyKey) = edit {
        it[Keys.FAMILY_KEY_ENVELOPE] = sealed.envelope
        it[Keys.FAMILY_KEY_OWNER] = sealed.familyId
    }

    suspend fun clearSealedFamilyKey() = edit {
        it.remove(Keys.FAMILY_KEY_ENVELOPE)
        it.remove(Keys.FAMILY_KEY_OWNER)
    }

    suspend fun setFamilyId(familyId: String) = edit { it[Keys.FAMILY_ID] = familyId }

    suspend fun setMemberId(memberId: String) = edit { it[Keys.MEMBER_ID] = memberId }

    // --- Joined family, cached locally (phase 4) ---

    /**
     * The family this device belongs to, read from local storage.
     *
     * Deliberately not read from the server: a member must still see their
     * family, their cards and their balances with no connectivity at all.
     */
    val localFamily: Flow<LocalFamilyRecord?> = context.dataStore.data.map { prefs ->
        val id = prefs[Keys.FAMILY_ID]?.takeIf { it.isNotBlank() } ?: return@map null
        val salt = prefs[Keys.FAMILY_SALT] ?: return@map null
        val iterations = prefs[Keys.FAMILY_ITERATIONS] ?: return@map null
        val verifier = prefs[Keys.FAMILY_VERIFIER] ?: return@map null
        LocalFamilyRecord(
            id = id,
            name = prefs[Keys.FAMILY_NAME].orEmpty(),
            createdBy = prefs[Keys.FAMILY_CREATED_BY].orEmpty(),
            createdAtEpochSeconds = prefs[Keys.FAMILY_CREATED_AT]?.toLongOrNull() ?: 0L,
            saltBase64 = salt,
            iterations = iterations,
            verifier = verifier,
        )
    }

    suspend fun storeLocalFamily(record: LocalFamilyRecord) = edit {
        it[Keys.FAMILY_ID] = record.id
        it[Keys.FAMILY_NAME] = record.name
        it[Keys.FAMILY_CREATED_BY] = record.createdBy
        it[Keys.FAMILY_CREATED_AT] = record.createdAtEpochSeconds.toString()
        it[Keys.FAMILY_SALT] = record.saltBase64
        it[Keys.FAMILY_ITERATIONS] = record.iterations
        it[Keys.FAMILY_VERIFIER] = record.verifier
    }

    /**
     * Detaches this device from its family.
     *
     * Keeps [Keys.FAMILY_ID] as it stands: the local cards carry it, and
     * clearing it would orphan every one of them. Leaving a family stops the
     * sharing, it never removes a card.
     */
    suspend fun clearLocalFamily() = edit {
        it.remove(Keys.FAMILY_NAME)
        it.remove(Keys.FAMILY_CREATED_BY)
        it.remove(Keys.FAMILY_CREATED_AT)
        it.remove(Keys.FAMILY_SALT)
        it.remove(Keys.FAMILY_ITERATIONS)
        it.remove(Keys.FAMILY_VERIFIER)
    }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        withContext(ioDispatcher) { context.dataStore.edit(block) }
    }

    private fun toPreferences(prefs: Preferences) = UserPreferences(
        familyId = prefs[Keys.FAMILY_ID].orEmpty(),
        memberId = prefs[Keys.MEMBER_ID].orEmpty(),
        memberDisplayName = prefs[Keys.MEMBER_NAME].orEmpty(),
        notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: true,
        expirationReminderDays = prefs[Keys.EXPIRATION_REMINDER_DAYS]
            ?: UserPreferences.DEFAULT_EXPIRATION_REMINDER_DAYS,
        unusedCardReminderEnabled = prefs[Keys.UNUSED_REMINDER_ENABLED] ?: false,
        unusedCardReminderDays = prefs[Keys.UNUSED_REMINDER_DAYS]
            ?: UserPreferences.DEFAULT_UNUSED_REMINDER_DAYS,
        requireAuthForSecrets = prefs[Keys.REQUIRE_AUTH_FOR_SECRETS] ?: true,
        hideContentInRecents = prefs[Keys.HIDE_CONTENT_IN_RECENTS] ?: true,
        onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
        aiEnabled = prefs[Keys.AI_ENABLED] ?: false,
        aiModel = prefs[Keys.AI_MODEL].orEmpty(),
    )
}

/**
 * Clé familiale telle qu'elle est conservée au repos : chiffrée par le magasin
 * de clés de l'appareil, accompagnée de la famille à laquelle elle appartient.
 *
 * Deux protections se superposent volontairement. La phrase secrète protège
 * les données vis-à-vis du serveur ; le magasin de clés les protège vis-à-vis
 * de quiconque obtiendrait le fichier de préférences de l'appareil. Perdre
 * l'une ne suffit pas à lire les cartes.
 */
data class SealedFamilyKey(
    val envelope: String,
    val familyId: String,
)

/**
 * The joined family, as held on this device.
 *
 * Flat rather than nested so it maps directly onto DataStore, which stores
 * scalars only.
 */
data class LocalFamilyRecord(
    val id: String,
    val name: String,
    val createdBy: String,
    val createdAtEpochSeconds: Long,
    val saltBase64: String,
    val iterations: Int,
    val verifier: String,
)
