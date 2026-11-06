package com.thecorner.data.local.preferences

/**
 * Préférences de l'application.
 *
 * Aucune donnée confidentielle ici : DataStore n'est pas chiffré. Les identifiants
 * de carte ne transitent jamais par ce stockage.
 */
data class UserPreferences(
    /**
     * Identifiant de la famille. En phase locale, il est généré une fois sur
     * l'appareil ; il sera remplacé par l'identifiant partagé lors de l'activation
     * de la synchronisation familiale.
     */
    val familyId: String,
    /** Identifiant du membre utilisant cet appareil. */
    val memberId: String,
    val memberDisplayName: String = "",

    val notificationsEnabled: Boolean = true,
    /** Nombre de jours avant expiration déclenchant un rappel. */
    val expirationReminderDays: Int = DEFAULT_EXPIRATION_REMINDER_DAYS,
    val unusedCardReminderEnabled: Boolean = false,
    /** Nombre de jours d'inactivité avant rappel. */
    val unusedCardReminderDays: Int = DEFAULT_UNUSED_REMINDER_DAYS,

    /** Exiger une authentification avant d'afficher numéro, PIN ou code. */
    val requireAuthForSecrets: Boolean = true,
    /** Masquer le contenu de l'application dans le sélecteur d'applications. */
    val hideContentInRecents: Boolean = true,

    val onboardingCompleted: Boolean = false,
) {
    companion object {
        const val DEFAULT_EXPIRATION_REMINDER_DAYS = 30
        const val DEFAULT_UNUSED_REMINDER_DAYS = 180
        val ALLOWED_REMINDER_DAYS = listOf(7, 14, 30, 60, 90)
    }
}
