package com.thecorner.core.security

/**
 * Masks sensitive data before anything is logged.
 *
 * Project rule: no card number, PIN or redeemable code content may ever appear
 * in logs, crash reports or error messages. The few characters kept visible
 * exist only so the user can identify a card in the UI ("•••• 1234").
 */
object LogRedactor {

    const val MASK = "••••"

    /** Fully masks a value, revealing only its approximate length. */
    fun redact(value: String?): String = when {
        value == null -> "null"
        value.isEmpty() -> "<empty>"
        else -> "<redacted:${value.length}>"
    }

    /**
     * Partial display for the UI: only the last [visibleSuffix] characters are
     * shown. If the value is too short, nothing is revealed.
     */
    fun maskKeepingSuffix(value: String?, visibleSuffix: Int = 4): String {
        if (value.isNullOrBlank()) return MASK
        val compact = value.filterNot { it.isWhitespace() }
        if (compact.length <= visibleSuffix + 2) return MASK
        return "$MASK ${compact.takeLast(visibleSuffix)}"
    }

    /** A PIN is never partially revealed. */
    fun maskPin(pin: String?): String = if (pin.isNullOrEmpty()) MASK else MASK
}
