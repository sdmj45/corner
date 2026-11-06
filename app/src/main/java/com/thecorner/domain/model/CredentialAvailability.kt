package com.thecorner.domain.model

/**
 * Indique quels identifiants confidentiels existent pour une carte, **sans jamais
 * transporter leur valeur**.
 *
 * Séparation stricte voulue par le modèle de sécurité :
 * - les métadonnées publiques (marchand, montants, dates) circulent librement dans
 *   l'application et peuvent être affichées, triées, agrégées ;
 * - les identifiants confidentiels (numéro, PIN, contenu QR/code-barres) ne sortent
 *   du stockage chiffré que via [com.thecorner.domain.repository.CardSecretsRepository],
 *   sur demande explicite et après authentification biométrique.
 */
data class CredentialAvailability(
    val hasCardNumber: Boolean = false,
    val hasPin: Boolean = false,
    val hasQrCode: Boolean = false,
    val hasBarcode: Boolean = false,
) {
    val hasAny: Boolean
        get() = hasCardNumber || hasPin || hasQrCode || hasBarcode

    val hasScannableCode: Boolean
        get() = hasQrCode || hasBarcode

    companion object {
        val NONE = CredentialAvailability()
    }
}
