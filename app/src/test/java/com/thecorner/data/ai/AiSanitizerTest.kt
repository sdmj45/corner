package com.thecorner.data.ai

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Dernier filtre avant un envoi réseau.
 *
 * Par construction l'assistant ne reçoit que la question tapée par
 * l'utilisateur. Mais rien n'empêche d'y coller un numéro de carte, et une
 * protection qui dépend de la discipline de l'utilisateur n'en est pas une.
 */
class AiSanitizerTest {

    @Test
    fun `un numero de carte colle dans la question est masque`() {
        val sanitized = AiSanitizer.sanitize(
            "Combien reste-t-il sur la carte 50320004318075588744847 ?",
        )
        assertThat(sanitized).doesNotContain("50320004318075588744847")
        assertThat(sanitized).contains("[masqué]")
    }

    @Test
    fun `un numero espace est masque aussi`() {
        val sanitized = AiSanitizer.sanitize("Ma carte 7083 4412 9981 2234 expire quand ?")
        assertThat(sanitized).doesNotContain("7083")
        assertThat(sanitized).doesNotContain("2234")
    }

    @Test
    fun `un PIN etiquete est masque mais son etiquette reste`() {
        val sanitized = AiSanitizer.sanitize("PIN : 0501")
        assertThat(sanitized).doesNotContain("0501")
        assertThat(sanitized).contains("PIN")
    }

    @Test
    fun `une cle d'API collee par erreur est masquee`() {
        val sanitized = AiSanitizer.sanitize("ma cle est AIzaSyB1234567890abcdefGHIJ")
        assertThat(sanitized).doesNotContain("AIzaSy")
    }

    /** Un QR code de carte cadeau est souvent une URL, et elle est redimable. */
    @Test
    fun `une URL est masquee`() {
        val sanitized = AiSanitizer.sanitize("regarde https://exemple.test/bon/abc123")
        assertThat(sanitized).doesNotContain("exemple.test")
    }

    /** Une question normale doit traverser le filtre intacte. */
    @Test
    fun `une question ordinaire n'est pas alteree`() {
        val question = "Quelles cartes expirent dans les 30 jours ?"
        assertThat(AiSanitizer.sanitize(question)).isEqualTo(question)
        assertThat(AiSanitizer.wasRedacted(question, AiSanitizer.sanitize(question))).isFalse()
    }

    @Test
    fun `les petits nombres utiles sont conserves`() {
        val question = "Quelles cartes ont plus de 20 euros et expirent en 2027 ?"
        val sanitized = AiSanitizer.sanitize(question)
        assertThat(sanitized).contains("20")
        assertThat(sanitized).contains("2027")
    }
}
