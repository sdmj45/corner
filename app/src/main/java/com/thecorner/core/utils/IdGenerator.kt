package com.thecorner.core.utils

import java.util.UUID

/**
 * Injectable identifier generator.
 *
 * Identifiers are v4 UUIDs generated locally: they stay valid offline and make
 * synchronisation idempotent — sending the same record twice does not create a
 * duplicate.
 */
fun interface IdGenerator {
    fun newId(): String
}

object UuidGenerator : IdGenerator {
    override fun newId(): String = UUID.randomUUID().toString()
}
