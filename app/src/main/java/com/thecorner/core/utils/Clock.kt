package com.thecorner.core.utils

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Injectable time source.
 *
 * All business logic goes through this interface, so tests can freeze the date
 * and make expiration and archiving calculations deterministic.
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

/** Frozen clock, for tests. */
class FixedAppClock(
    private var instant: Instant,
    private val zoneId: ZoneId = ZoneId.of("Europe/Paris"),
) : AppClock {
    override fun now(): Instant = instant
    override fun zone(): ZoneId = zoneId
    fun advanceTo(newInstant: Instant) { instant = newInstant }
}
