package com.thecorner.domain.balance

import com.thecorner.core.utils.TextNormalizer

/**
 * Where a given merchant lets a cardholder read their own balance.
 *
 * @property url the merchant's own page. Never an aggregator, never a
 *   reverse-engineered endpoint.
 * @property needsAccount true when the page requires signing in to the
 *   merchant's account, so filling in a card number and PIN is not enough.
 * @property knownCaptcha true when the page is known to put a human check in
 *   front of the form. Not an obstacle to work around — it is the reason the
 *   person has to be present, and it is recorded so the app can say so before
 *   opening the page.
 */
data class BalanceCheckSite(
    val url: String,
    val needsAccount: Boolean = false,
    val knownCaptcha: Boolean = false,
)

/**
 * Official balance-check pages, by merchant.
 *
 * ## What belongs here, and what does not
 *
 * Only addresses published by the merchant or its issuer: printed on the card,
 * or on the merchant's own domain. No aggregator sites, and above all no
 * private endpoints discovered by watching what a page does — those are
 * undocumented, change without notice, and are usually forbidden by the terms
 * the cardholder accepted. Code built on a guessed endpoint works today and
 * returns wrong figures tomorrow, silently, which is worse than offering
 * nothing.
 *
 * ## Why this is only a starting point
 *
 * These addresses move. The entries below are defaults, not truth: the app
 * opens the page and the person sees what loads, so a stale address costs a
 * wasted tap rather than a wrong balance. Nothing here is ever parsed
 * automatically into a balance.
 */
object BalanceCheckDirectory {

    private val sites: Map<String, BalanceCheckSite> = mapOf(
        // Printed in the card's own terms: "Le solde ... peuvent vous etre
        // communiques ... sur https://www.decathlon.fr/giftcard".
        "decathlon" to BalanceCheckSite("https://www.decathlon.fr/giftcard"),

        // Supplied by the cardholder. An automated fetch of it answers 403,
        // which tells us the page expects a real browser — exactly the case
        // this feature is built for.
        "carrefour" to BalanceCheckSite(
            url = "https://www.carrefour.fr/services/cartes-cadeaux/solde",
            knownCaptcha = true,
        ),

        "auchan" to BalanceCheckSite("https://carte-cadeau.auchan.fr/query"),
        "bricomarche" to BalanceCheckSite(
            "https://www.bricomarche.com/services/cartecadeau/consulter-mon-solde",
        ),

        // The French service page, not a guessed balance path. Other
        // countries expose .../gift-card/check-your-balance.html, but no
        // search result confirms it for fr_FR, and a 404 helps nobody.
        "h&m" to BalanceCheckSite("https://www2.hm.com/fr_fr/service-clients/gift-card.html"),
        "h & m" to BalanceCheckSite("https://www2.hm.com/fr_fr/service-clients/gift-card.html"),
        "hm" to BalanceCheckSite("https://www2.hm.com/fr_fr/service-clients/gift-card.html"),

        "fnac" to BalanceCheckSite("https://www.fnac.com/giftcard"),
        "darty" to BalanceCheckSite("https://cadeau.darty-services.com/"),
        "leroy merlin" to BalanceCheckSite(
            "https://www.leroymerlin.fr/cartes-cadeaux/consultation.html",
        ),
        "illicado" to BalanceCheckSite("https://www.illicado.com/consultation-solde-carte"),

        // IKEA puts the balance behind an IKEA account, so a card number and
        // PIN alone will not get there. Recorded so the app can say that
        // rather than opening a page the person cannot use.
        "ikea" to BalanceCheckSite(
            url = "https://www.ikea.com/fr/fr/customer-service/payment-options/gift-cards/",
            needsAccount = true,
        ),
    )

    /**
     * @param merchantName as stored on the card.
     * @return the site, or null when none is known. Null is an ordinary
     *   answer: most merchants have no such page, and inventing one would be
     *   worse than admitting it.
     */
    fun forMerchant(merchantName: String): BalanceCheckSite? {
        val normalized = TextNormalizer.normalizeCollapsed(merchantName)
        if (normalized.isBlank()) return null
        // Longest key first, so "leroy merlin" is not shadowed by a shorter
        // key that happens to be contained in it.
        return sites.entries
            .sortedByDescending { it.key.length }
            .firstOrNull { normalized.contains(it.key) }
            ?.value
    }

    /** Merchants with a known page, for documentation and tests. */
    val knownMerchants: Set<String> get() = sites.keys
}
