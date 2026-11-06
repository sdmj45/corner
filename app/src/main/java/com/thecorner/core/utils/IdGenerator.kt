package com.thecorner.core.utils

import java.util.UUID

/**
 * Générateur d'identifiants injectable.
 *
 * Les identifiants sont des UUID v4 générés localement : ils restent valables hors
 * ligne et permettent une synchronisation idempotente (un même enregistrement envoyé
 * deux fois ne crée pas de doublon).
 */
fun interface IdGenerator {
    fun newId(): String
}

object UuidGenerator : IdGenerator {
    override fun newId(): String = UUID.randomUUID().toString()
}
