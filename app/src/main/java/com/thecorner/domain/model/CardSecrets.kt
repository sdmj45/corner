package com.thecorner.domain.model

/**
 * Identifiants confidentiels en clair d'une carte.
 *
 * Cet objet n'est créé qu'en mémoire, pour une durée courte, au moment où
 * l'utilisateur demande explicitement à voir ou utiliser la carte.
 *
 * Interdits absolus sur ce type :
 * - ne jamais le journaliser (le [toString] est volontairement neutralisé) ;
 * - ne jamais le sérialiser vers le cloud sans chiffrement de bout en bout ;
 * - ne jamais l'envoyer à un service d'IA.
 */
data class CardSecrets(
    val giftCardId: String,
    val cardNumber: String? = null,
    val pin: String? = null,
    val qrCodeContent: String? = null,
    val barcodeContent: String? = null,
) {
    val availability: CredentialAvailability
        get() = CredentialAvailability(
            hasCardNumber = !cardNumber.isNullOrBlank(),
            hasPin = !pin.isNullOrBlank(),
            hasQrCode = !qrCodeContent.isNullOrBlank(),
            hasBarcode = !barcodeContent.isNullOrBlank(),
        )

    val isEmpty: Boolean get() = !availability.hasAny

    /** Neutralisé : empêche toute fuite accidentelle via un log ou un rapport de crash. */
    override fun toString(): String = "CardSecrets(giftCardId=$giftCardId, <redacted>)"
}
