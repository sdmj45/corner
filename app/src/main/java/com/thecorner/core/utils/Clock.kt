package com.thecorner.core.utils

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Source de temps injectable.
 *
 * Toute la logique métier passe par cette interface : les tests peuvent ainsi figer
 * la date, ce qui rend déterministes les calculs d'expiration et d'archivage.
 */
interface AppClock {
    fun now(): Instant
    fun zone(): ZoneId
    fun today(): LocalDate = LocalDate.ofInstant(now(), zone())
}

class SystemAppClock(private val zoneId: ZoneId = ZoneId.systemDefault()) : AppClock {
    override fun now(): Instant = Instant.now()
    override fun zone(): ZoneId = zoneId
}

/** Horloge figée, destinée aux tests. */
class FixedAppClock(
    private var instant: Instant,
    private val zoneId: ZoneId = ZoneId.of("Europe/Paris"),
) : AppClock {
    override fun now(): Instant = instant
    override fun zone(): ZoneId = zoneId
    fun advanceTo(newInstant: Instant) { instant = newInstant }
}
