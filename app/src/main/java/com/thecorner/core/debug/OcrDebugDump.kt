package com.thecorner.core.debug

/**
 * The recognised text, with credentials removed, for reporting a parsing bug.
 *
 * ## Why this exists
 *
 * A voucher that parses wrongly is almost never wrong for the reason it
 * looks. The same Bricomarché card was read wrongly three times running,
 * each time because the real line breaks differed from the ones assumed when
 * writing the fix. Guessing the input costs a build and a round trip per
 * attempt; seeing it ends the guessing.
 *
 * ## Why the structure is kept and the numbers are not
 *
 * What a parser bug needs is the shape: which words share a line, where the
 * text wraps, what sits next to an amount. What it must never carry is the
 * card number or the PIN, because this text is meant to be copied into a
 * message.
 *
 * So long digit runs become a count of digits, and short runs are masked on
 * lines that announce a PIN. Amounts and dates stay readable: they are the
 * values being diagnosed, and neither can be redeemed.
 */
object OcrDebugDump {

    /** Ten digits or more is a card number, never an amount or a date. */
    private val longDigitRun = Regex("""\d[\d   .\-]{9,}\d""")

    /** Lines that announce a secret; short digit runs on them are masked too. */
    private val pinLine = Regex("""\bpin\b|code\s+confidentiel|cryptogramme""", RegexOption.IGNORE_CASE)

    private val shortDigitRun = Regex("""\d{3,8}""")

    fun render(lines: List<String>): String =
        lines.mapIndexed { index, line -> "%2d | %s".format(index, redact(line)) }
            .joinToString("\n")

    fun redact(line: String): String {
        val withoutCardNumbers = longDigitRun.replace(line) { match ->
            val digits = match.value.count(Char::isDigit)
            "<$digits chiffres>"
        }
        return if (pinLine.containsMatchIn(withoutCardNumbers)) {
            shortDigitRun.replace(withoutCardNumbers, "<pin>")
        } else {
            withoutCardNumbers
        }
    }
}
