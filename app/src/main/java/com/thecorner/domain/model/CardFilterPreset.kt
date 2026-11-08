package com.thecorner.domain.model

import java.time.LocalDate

/**
 * The filters the home screen's counters stand for.
 *
 * Each tile shows a number; tapping one has to show exactly the cards that
 * were counted. They all used to open the unfiltered list, so "expired: 1"
 * led to every card the user owns — a count that cannot be checked is worse
 * than no count.
 */
enum class CardFilterPreset {
    ALL,
    ACTIVE,
    EXPIRING_SOON,
    EXPIRED,
    EMPTY,
    ARCHIVED,
    ;

    /**
     * The query behind the tile.
     *
     * @param expiringWindowDays must match the window the counter used, or
     *   the list will disagree with the number that opened it.
     */
    fun toQuery(today: LocalDate, expiringWindowDays: Long = 30L): GiftCardQuery = when (this) {
        ALL -> GiftCardQuery(scope = CardScope.ALL)

        ACTIVE -> GiftCardQuery(
            scope = CardScope.LIVE,
            statuses = setOf(CardStatus.ACTIVE),
        )

        EXPIRING_SOON -> GiftCardQuery(
            scope = CardScope.LIVE,
            expiringBefore = today.plusDays(expiringWindowDays),
        )

        // Expired and emptied cards are archived-like, so a LIVE scope would
        // show none of them however the status filter is set.
        EXPIRED -> GiftCardQuery(
            scope = CardScope.ALL,
            statuses = setOf(CardStatus.EXPIRED),
        )

        EMPTY -> GiftCardQuery(
            scope = CardScope.ALL,
            statuses = setOf(CardStatus.EMPTY),
        )

        ARCHIVED -> GiftCardQuery(scope = CardScope.ARCHIVED)
    }

    companion object {
        fun fromRoute(raw: String?): CardFilterPreset =
            entries.firstOrNull { it.name == raw } ?: ALL
    }
}
