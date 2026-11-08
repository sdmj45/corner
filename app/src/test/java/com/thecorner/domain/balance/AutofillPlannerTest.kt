package com.thecorner.domain.balance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What may and may not receive a card number.
 *
 * The failure that matters here is not "did not fill in". It is "filled the
 * wrong box": a card number typed into a search field becomes a credential in
 * someone's log. Every refusal below is therefore a success.
 */
class AutofillPlannerTest {

    private fun field(
        index: Int,
        type: String = "text",
        name: String = "",
        placeholder: String = "",
        label: String = "",
        maxLength: Int = -1,
    ) = FormField(index, type, name, "", placeholder, label, maxLength)

    @Test
    fun `fills a plainly named pair`() {
        val plan = AutofillPlanner.plan(
            listOf(
                field(0, name = "numeroCarte", maxLength = 19),
                field(1, name = "codePin", maxLength = 4),
            ),
        )
        assertEquals(0, plan.cardNumberIndex)
        assertEquals(1, plan.pinIndex)
    }

    @Test
    fun `recognises a field by its visible label alone`() {
        val plan = AutofillPlanner.plan(
            listOf(field(0, label = "Numéro de votre bon d'achat", maxLength = 19)),
        )
        assertEquals(0, plan.cardNumberIndex)
    }

    @Test
    fun `recognises a card field by length when nothing names it`() {
        val plan = AutofillPlanner.plan(listOf(field(0, maxLength = 19)))
        assertEquals(0, plan.cardNumberIndex)
    }

    // --- Refusals ---

    @Test
    fun `never fills a search box`() {
        // The one that would hurt: search terms get logged.
        val plan = AutofillPlanner.plan(
            listOf(field(0, type = "search", name = "q"), field(1, name = "recherche")),
        )
        assertTrue(plan.fillsNothing)
    }

    @Test
    fun `a postcode field is not a PIN`() {
        val plan = AutofillPlanner.plan(
            listOf(field(0, name = "codePostal", maxLength = 5)),
        )
        assertNull(plan.pinIndex)
    }

    @Test
    fun `a promo code field is not a PIN`() {
        val plan = AutofillPlanner.plan(listOf(field(0, name = "code_promo", maxLength = 8)))
        assertTrue(plan.fillsNothing)
    }

    @Test
    fun `a newsletter box never receives a card number`() {
        val plan = AutofillPlanner.plan(
            listOf(field(0, type = "email", name = "newsletter_email", maxLength = 60)),
        )
        assertTrue(plan.fillsNothing)
    }

    @Test
    fun `a captcha field is left alone`() {
        val plan = AutofillPlanner.plan(listOf(field(0, name = "captcha_response")))
        assertTrue(plan.fillsNothing)
    }

    @Test
    fun `two equally plausible card fields means filling neither`() {
        // A coin toss with a credential is not an improvement on typing it.
        val plan = AutofillPlanner.plan(
            listOf(
                field(0, name = "numeroCarte1", maxLength = 19),
                field(1, name = "numeroCarte2", maxLength = 19),
            ),
        )
        assertNull(plan.cardNumberIndex)
    }

    @Test
    fun `the same field is never used for both values`() {
        val plan = AutofillPlanner.plan(listOf(field(0, name = "cardPin", maxLength = 4)))
        assertTrue(plan.cardNumberIndex == null || plan.cardNumberIndex != plan.pinIndex)
    }

    @Test
    fun `hidden fields are ignored`() {
        val plan = AutofillPlanner.plan(
            listOf(
                field(0, type = "hidden", name = "numeroCarte", maxLength = 19),
                field(1, name = "numeroCarte", maxLength = 19),
            ),
        )
        assertEquals(1, plan.cardNumberIndex)
    }

    @Test
    fun `an empty page fills nothing`() {
        assertTrue(AutofillPlanner.plan(emptyList()).fillsNothing)
    }
}
