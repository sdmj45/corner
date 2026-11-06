package com.thecorner.domain.family

import java.security.SecureRandom

/**
 * Generates and normalises family invitation codes.
 *
 * ## Why not hexadecimal
 *
 * A code gets read aloud or copied by hand. The alphabet used is Crockford
 * base32, which excludes `I`, `L`, `O` and `U`: the first three are confused
 * with `1` and `0`, and the last is dropped to avoid forming unintended words.
 * On input, the usual confusions are silently corrected rather than rejected —
 * a code refused because the user typed `O` instead of `0` would be
 * incomprehensible to them.
 *
 * ## Entropy
 *
 * [LENGTH] characters over a 32-symbol alphabet give 130 bits, beyond the 128
 * targeted. That is what makes enumeration pointless — and it is necessary,
 * because the security rules let any account read an invitation whose exact
 * identifier it knows. The `allow list: if false` rule separately forbids
 * walking the collection.
 */
object InviteCode {

    /** Crockford base32: digits then letters, without I, L, O or U. */
    private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"

    /** 26 characters x 5 bits = 130 bits. */
    const val LENGTH = 26

    private const val GROUP_SIZE = 5

    fun generate(random: SecureRandom = SecureRandom()): String =
        buildString(LENGTH) {
            repeat(LENGTH) { append(ALPHABET[random.nextInt(ALPHABET.length)]) }
        }

    /** Splits into groups, for display and for reading aloud. */
    fun format(code: String): String =
        code.chunked(GROUP_SIZE).joinToString("-")

    /**
     * Reduces user input to its canonical form.
     *
     * Tolerates spaces, dashes, letter case and the usual visual confusions.
     * Returns null when the result is not a plausible code: there is no point
     * querying the server in that case.
     */
    fun normalize(input: String): String? {
        val cleaned = buildString(input.length) {
            for (raw in input.uppercase()) {
                when (raw) {
                    ' ', '-', ' ', ' ', '_', '.' -> Unit
                    'O' -> append('0')
                    'I', 'L' -> append('1')
                    'U' -> append('V')
                    else -> if (raw in ALPHABET) append(raw) else return null
                }
            }
        }
        return cleaned.takeIf { it.length == LENGTH }
    }
}
