package com.thecorner.domain.balance

/**
 * An input field as the page describes itself.
 *
 * Everything here is read from the page; nothing is positional. A rule based
 * on "the second box" breaks the day the site adds a field, and breaks
 * silently.
 */
data class FormField(
    val index: Int,
    val type: String,
    val name: String = "",
    val id: String = "",
    val placeholder: String = "",
    val label: String = "",
    val maxLength: Int = -1,
) {
    /** Everything the page says about this field, lowercased. */
    val hints: String get() = listOf(name, id, placeholder, label).joinToString(" ").lowercase()
}

/** Which field receives what. A null index means: fill nothing there. */
data class AutofillPlan(
    val cardNumberIndex: Int? = null,
    val pinIndex: Int? = null,
) {
    val fillsNothing: Boolean get() = cardNumberIndex == null && pinIndex == null
}

/**
 * Decides which field on a merchant's page should receive the card number
 * and which the PIN.
 *
 * ## Why this is a guess, and why that is acceptable
 *
 * These merchants publish no form contract, and their markup changes. The
 * alternative — a hard-coded selector per site — fails silently the day a
 * site is redesigned and starts typing a card number into whatever now sits
 * in that position.
 *
 * So the decision is made from what the page says about each field, and it
 * refuses when the page is unclear. **Filling nothing is always an acceptable
 * outcome**: the values stay on the clipboard and the person pastes them.
 * Filling the wrong box is not acceptable — a card number typed into a search
 * field is a credential handed to a log.
 *
 * ## The traps this has to avoid
 *
 * French forms are full of fields whose names look right and are not:
 * "code postal" is not a PIN, "code promo" is not a PIN, and a newsletter
 * box will happily accept nineteen digits. Those are excluded by name.
 */
object AutofillPlanner {

    /** Field types that can never hold a credential we are filling. */
    private val EXCLUDED_TYPES = setOf(
        "hidden", "submit", "button", "checkbox", "radio", "file", "email", "search",
    )

    /** Names that look like a match but are something else entirely. */
    private val TRAPS = listOf(
        "postal", "promo", "promotion", "newsletter", "email", "mail",
        "recherche", "search", "quantite", "quantity", "captcha",
    )

    private val CARD_HINTS = listOf(
        "numero", "number", "carte", "card", "bon", "cheque", "gift", "cadeau",
    )

    private val PIN_HINTS = listOf(
        "pin", "crypto", "cryptogramme", "confidentiel", "secret", "securite", "security", "cvv",
    )

    /** A PIN is short; a card number is not. */
    private const val PIN_MAX_LENGTH = 8
    private const val CARD_MIN_LENGTH = 10

    fun plan(fields: List<FormField>): AutofillPlan {
        val usable = fields.filter { field ->
            field.type.lowercase() !in EXCLUDED_TYPES &&
                TRAPS.none { field.hints.contains(it) }
        }
        if (usable.isEmpty()) return AutofillPlan()

        val pin = uniqueMatch(usable) { field ->
            PIN_HINTS.any { field.hints.contains(it) } &&
                (field.maxLength in 1..PIN_MAX_LENGTH || field.maxLength == -1)
        }

        val card = uniqueMatch(usable.filter { it.index != pin?.index }) { field ->
            CARD_HINTS.any { field.hints.contains(it) } ||
                field.maxLength >= CARD_MIN_LENGTH
        }

        return AutofillPlan(cardNumberIndex = card?.index, pinIndex = pin?.index)
    }

    /**
     * A match only counts when it is the only one.
     *
     * Two plausible fields means the page is not telling us enough, and
     * picking one would be a coin toss with a credential.
     */
    private inline fun uniqueMatch(
        fields: List<FormField>,
        predicate: (FormField) -> Boolean,
    ): FormField? = fields.filter(predicate).singleOrNull()
}
