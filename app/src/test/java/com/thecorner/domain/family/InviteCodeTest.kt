package com.thecorner.domain.family

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom

class InviteCodeTest {

    @Test
    fun `a generated code has the expected length`() {
        assertEquals(InviteCode.LENGTH, InviteCode.generate().length)
    }

    @Test
    fun `generated codes avoid visually ambiguous letters`() {
        val forbidden = setOf('I', 'L', 'O', 'U')
        repeat(200) {
            val code = InviteCode.generate()
            assertTrue("« $code » contient un caractère ambigu", code.none { it in forbidden })
        }
    }

    @Test
    fun `two codes are not the same`() {
        assertNotEquals(InviteCode.generate(), InviteCode.generate())
    }

    @Test
    fun `codes are drawn from a strong source`() {
        // 1000 tirages sans collision : un générateur dégénéré échouerait ici.
        val seen = HashSet<String>()
        val random = SecureRandom()
        repeat(1_000) { seen += InviteCode.generate(random) }
        assertEquals(1_000, seen.size)
    }

    @Test
    fun `a generated code round-trips through formatting and normalization`() {
        repeat(100) {
            val code = InviteCode.generate()
            assertEquals(code, InviteCode.normalize(InviteCode.format(code)))
        }
    }

    @Test
    fun `formatting groups the code for reading aloud`() {
        val formatted = InviteCode.format("0123456789ABCDEFGHJKMNPQRS")
        assertEquals("01234-56789-ABCDE-FGHJK-MNPQR-S", formatted)
    }

    // --- Tolérance à la saisie ---

    @Test
    fun `lowercase input is accepted`() {
        val code = InviteCode.generate()
        assertEquals(code, InviteCode.normalize(code.lowercase()))
    }

    @Test
    fun `spaces and dashes are ignored`() {
        val code = InviteCode.generate()
        val messy = InviteCode.format(code).replace("-", " ")
        assertEquals(code, InviteCode.normalize(messy))
    }

    @Test
    fun `the letter O typed instead of zero is corrected`() {
        val typed = "O123456789ABCDEFGHJKMNPQRS"
        assertEquals("0123456789ABCDEFGHJKMNPQRS", InviteCode.normalize(typed))
    }

    @Test
    fun `the letters I and L typed instead of one are corrected`() {
        assertEquals("1123456789ABCDEFGHJKMNPQRS", InviteCode.normalize("I123456789ABCDEFGHJKMNPQRS"))
        assertEquals("1123456789ABCDEFGHJKMNPQRS", InviteCode.normalize("L123456789ABCDEFGHJKMNPQRS"))
    }

    @Test
    fun `a code of the wrong length is refused`() {
        assertNull(InviteCode.normalize("ABC"))
        assertNull(InviteCode.normalize("0123456789ABCDEFGHJKMNPQRSTVWX"))
    }

    @Test
    fun `a code with an impossible character is refused`() {
        assertNull(InviteCode.normalize("0123456789ABCDEFGHJKMNPQR!"))
    }

    @Test
    fun `an empty input is refused`() {
        assertNull(InviteCode.normalize(""))
        assertNull(InviteCode.normalize("   "))
    }

    @Test
    fun `a normalized code is a valid Firestore document id`() {
        // Le code sert d'identifiant de document : ni « / », ni « . », ni « .. ».
        repeat(100) {
            val code = InviteCode.generate()
            assertTrue(code.none { it == '/' })
            assertNotEquals(".", code)
            assertNotEquals("..", code)
            assertTrue(code.length <= 1500)
        }
    }
}
