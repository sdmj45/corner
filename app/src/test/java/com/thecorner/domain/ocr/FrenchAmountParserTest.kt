package com.thecorner.domain.ocr

import com.google.common.truth.Truth.assertThat
import com.thecorner.core.utils.Money
import org.junit.Test

class FrenchAmountParserTest {

    @Test
    fun `formes courantes du montant en euros`() {
        val cases = mapOf(
            "50€" to "50.00",
            "50 €" to "50.00",
            "50,00 €" to "50.00",
            "50.00 EUR" to "50.00",
            "50 euros" to "50.00",
            "€ 50" to "50.00",
            "Valeur : 100,00 €" to "100.00",
            "Solde 42,5 €" to "42.50",
        )
        cases.forEach { (input, expected) ->
            assertThat(FrenchAmountParser.findFirst(input)?.money)
                .isEqualTo(Money.ofMajor(expected))
        }
    }

    @Test
    fun `separateur de milliers avec espace insecable`() {
        // Beaucoup de polices insèrent une espace fine insécable avant le symbole.
        assertThat(FrenchAmountParser.findFirst("1 234,56 €")?.money)
            .isEqualTo(Money.ofMajor("1234.56"))
        assertThat(FrenchAmountParser.findFirst("1 234,56 €")?.money)
            .isEqualTo(Money.ofMajor("1234.56"))
        assertThat(FrenchAmountParser.findFirst("1.234,56 €")?.money)
            .isEqualTo(Money.ofMajor("1234.56"))
    }

    /**
     * Point important : un nombre nu n'est jamais un montant. Sans cette règle,
     * un numéro de carte ou une date produirait un faux montant.
     */
    @Test
    fun `un nombre sans symbole monetaire n'est pas un montant`() {
        assertThat(FrenchAmountParser.findFirst("7083 4412 9981 2234")).isNull()
        assertThat(FrenchAmountParser.findFirst("31/12/2027")).isNull()
        assertThat(FrenchAmountParser.findFirst("Code PIN : 4821")).isNull()
        assertThat(FrenchAmountParser.findFirst("Ticket n° 00123")).isNull()
    }

    @Test
    fun `plusieurs montants sont rendus dans l'ordre du texte`() {
        val amounts = FrenchAmountParser.findAll("Valeur 150 € puis solde 42,50 €")
        assertThat(amounts.map { it.money }).containsExactly(
            Money.ofMajor("150.00"),
            Money.ofMajor("42.50"),
        ).inOrder()
    }

    /**
     * Régression : « Valeur » se termine par « eur ». Un motif de devise trop
     * permissif y voyait le code ISO EUR et fabriquait un montant fantôme —
     * sur un mot présent sur presque toutes les cartes cadeaux françaises.
     */
    @Test
    fun `le mot Valeur n'est pas pris pour le code monetaire EUR`() {
        val amounts = FrenchAmountParser.findAll("Valeur 150 €")
        assertThat(amounts.map { it.money }).containsExactly(Money.ofMajor("150.00"))

        // Et surtout, aucun montant ne doit être inventé quand il n'y en a pas.
        assertThat(FrenchAmountParser.findAll("Valeur : 12 mois")).isEmpty()
        assertThat(FrenchAmountParser.findAll("Valeur faciale indiquée au dos")).isEmpty()
    }

    @Test
    fun `la forme collee au code ISO reste reconnue`() {
        assertThat(FrenchAmountParser.findFirst("50EUR")?.money)
            .isEqualTo(Money.ofMajor("50.00"))
    }

    @Test
    fun `les centimes sur un seul chiffre sont completes`() {
        assertThat(FrenchAmountParser.findFirst("12,5 €")?.money)
            .isEqualTo(Money.ofMajor("12.50"))
    }
}
