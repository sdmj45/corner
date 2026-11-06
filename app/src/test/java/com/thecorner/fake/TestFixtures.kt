package com.thecorner.fake

import com.thecorner.core.utils.FixedAppClock
import com.thecorner.core.utils.IdGenerator
import com.thecorner.core.utils.Money
import com.thecorner.domain.model.GiftCard
import com.thecorner.domain.model.MerchantCategory
import com.thecorner.domain.model.ValidityRule
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Générateur d'identifiants déterministe : les tests restent reproductibles. */
class SequentialIdGenerator(private val prefix: String = "id") : IdGenerator {
    private var counter = 0
    override fun newId(): String = "$prefix-${++counter}"
}

object TestFixtures {

    val PARIS: ZoneId = ZoneId.of("Europe/Paris")
    const val FAMILY_ID = "family-test"

    /** 15 juin 2026, 10 h 00, heure de Paris. */
    val NOW: Instant = LocalDate.of(2026, 6, 15)
        .atTime(10, 0)
        .atZone(PARIS)
        .toInstant()

    fun clock(instant: Instant = NOW) = FixedAppClock(instant, PARIS)

    fun card(
        id: String = "card-1",
        merchantName: String = "Carrefour",
        originalMinor: Long = 10_000L,
        remainingMinor: Long = 10_000L,
        validityRule: ValidityRule = ValidityRule.Unknown,
        activationDate: LocalDate? = null,
        status: com.thecorner.domain.model.CardStatus =
            com.thecorner.domain.model.CardStatus.ACTIVE,
        category: MerchantCategory = MerchantCategory.SUPERMARKET,
        createdAt: Instant = NOW,
    ) = GiftCard(
        id = id,
        familyId = FAMILY_ID,
        merchantName = merchantName,
        merchantCategory = category,
        originalAmount = Money.ofMinor(originalMinor),
        remainingBalance = Money.ofMinor(remainingMinor),
        validityRule = validityRule,
        activationDate = activationDate,
        status = status,
        createdAt = createdAt,
        updatedAt = createdAt,
    )

    fun euros(major: String): Money = Money.ofMajor(major)
}
