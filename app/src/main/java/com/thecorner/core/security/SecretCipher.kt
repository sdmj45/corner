package com.thecorner.core.security

/** Levée lorsqu'un déchiffrement échoue (clé absente, données altérées, format inconnu). */
class SecretCipherException(message: String, cause: Throwable? = null) :
    Exception(message, cause)

/**
 * Chiffrement symétrique des identifiants confidentiels.
 *
 * Contrat :
 * - [encrypt] produit une enveloppe autoportante (version + nonce + texte chiffré) ;
 * - chaque appel utilise un nonce aléatoire distinct, donc deux chiffrements de la
 *   même valeur produisent des enveloppes différentes ;
 * - l'algorithme est authentifié (AES-GCM) : toute altération du stockage est
 *   détectée au déchiffrement au lieu de produire des octets arbitraires ;
 * - la clé ne quitte jamais le magasin de clés et n'est pas exportable.
 *
 * L'interface est volontairement indépendante d'Android afin que la couche données
 * soit testable sur JVM et que la clé puisse plus tard devenir une clé *familiale*
 * partagée (synchronisation chiffrée de bout en bout) sans modifier les appelants.
 */
interface SecretCipher {

    /** Chiffre une valeur en clair. Retourne l'enveloppe à stocker. */
    fun encrypt(plaintext: String): String

    /** Déchiffre une enveloppe produite par [encrypt]. */
    fun decrypt(envelope: String): String

    fun encryptOrNull(plaintext: String?): String? =
        plaintext?.takeIf { it.isNotEmpty() }?.let(::encrypt)

    fun decryptOrNull(envelope: String?): String? =
        envelope?.takeIf { it.isNotEmpty() }?.let(::decrypt)

    companion object {
        /** Préfixe de version : permet une rotation d'algorithme sans perte de données. */
        const val ENVELOPE_VERSION = "v1"
        const val ENVELOPE_SEPARATOR = "."
    }
}
