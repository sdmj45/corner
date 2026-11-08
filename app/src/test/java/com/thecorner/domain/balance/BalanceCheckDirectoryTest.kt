package com.thecorner.domain.balance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BalanceCheckDirectoryTest {

    @Test
    fun `finds the page for a known merchant`() {
        assertEquals(
            "https://www.decathlon.fr/giftcard",
            BalanceCheckDirectory.forMerchant("Decathlon")?.url,
        )
    }

    @Test
    fun `matching ignores case and accents`() {
        assertEquals(
            BalanceCheckDirectory.forMerchant("Decathlon")?.url,
            BalanceCheckDirectory.forMerchant("DÉCATHLON")?.url,
        )
    }

    @Test
    fun `a longer merchant name is not shadowed by a shorter key`() {
        assertEquals(
            "https://www.leroymerlin.fr/cartes-cadeaux/consultation.html",
            BalanceCheckDirectory.forMerchant("Leroy Merlin Lille")?.url,
        )
    }

    @Test
    fun `an unknown merchant yields nothing rather than a guess`() {
        // The honest answer. A wrong address sends the user to a page that
        // asks for a card number and has nothing to do with their card.
        assertNull(BalanceCheckDirectory.forMerchant("Boulangerie du coin"))
        assertNull(BalanceCheckDirectory.forMerchant(""))
    }

    @Test
    fun `a page needing a merchant account is flagged as such`() {
        // IKEA puts the balance behind its own login, so filling in a card
        // number and PIN would not be enough and the app must say so.
        assertTrue(BalanceCheckDirectory.forMerchant("IKEA")!!.needsAccount)
    }

    @Test
    fun `every address is an https url`() {
        BalanceCheckDirectory.knownMerchants.forEach { merchant ->
            val site = BalanceCheckDirectory.forMerchant(merchant)!!
            assertTrue("$merchant: ${site.url}", site.url.startsWith("https://"))
        }
    }
}
