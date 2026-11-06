package com.thecorner.data.local.dao

import com.google.common.truth.Truth.assertThat
import com.thecorner.domain.model.CardScope
import com.thecorner.domain.model.CardStatus
import com.thecorner.domain.model.GiftCardQuery
import com.thecorner.domain.model.GiftCardSort
import com.thecorner.domain.model.MerchantCategory
import org.junit.Test
import java.time.LocalDate

/**
 * Vérifie que la requête SQL générée est correcte **et paramétrée**.
 *
 * Le point le plus important est l'absence totale de concaténation de texte
 * utilisateur dans le SQL : toute valeur saisie doit se retrouver dans les
 * arguments liés, jamais dans la chaîne de requête.
 */
class GiftCardQueryBuilderTest {

    @Test
    fun `portee active par defaut`() {
        val query = GiftCardQueryBuilder.build(GiftCardQuery())
        assertThat(query.sql).contains("status IN ('ACTIVE', 'INACTIVE')")
    }

    @Test
    fun `portee archivee`() {
        val query = GiftCardQueryBuilder.build(GiftCardQuery(scope = CardScope.ARCHIVED))
        assertThat(query.sql).contains("status IN ('ARCHIVED', 'EXPIRED', 'EMPTY')")
    }

    @Test
    fun `portee complete sans clause de statut`() {
        val query = GiftCardQueryBuilder.build(GiftCardQuery(scope = CardScope.ALL))
        assertThat(query.sql).doesNotContain("WHERE")
    }

    @Test
    fun `la recherche utilisateur passe par des parametres lies`() {
        val malicious = "'; DROP TABLE gift_cards; --"
        val query = GiftCardQueryBuilder.build(GiftCardQuery(searchText = malicious))

        assertThat(query.sql).doesNotContain("DROP TABLE")
        assertThat(query.sql).contains("merchantNameNormalized LIKE ?")
        assertThat(query.argCount).isEqualTo(3)
    }

    @Test
    fun `la recherche est normalisee sans accent ni casse`() {
        val captured = CapturingBindProgram()
        GiftCardQueryBuilder.build(GiftCardQuery(searchText = "DÉcathlon")).bindTo(captured)
        assertThat(captured.strings).containsExactly(
            "%decathlon%",
            "%decathlon%",
            "%decathlon%",
        )
    }

    @Test
    fun `filtres combines`() {
        val query = GiftCardQueryBuilder.build(
            GiftCardQuery(
                searchText = "fnac",
                categories = setOf(MerchantCategory.CULTURE, MerchantCategory.ONLINE),
                ownerMemberIds = setOf("membre-1"),
                statuses = setOf(CardStatus.ACTIVE),
                expiringBefore = LocalDate.of(2026, 12, 31),
                onlyWithBalance = true,
            ),
        )
        // 3 (recherche) + 2 (catégories) + 1 (propriétaire) + 1 (statut) + 1 (date)
        assertThat(query.argCount).isEqualTo(8)
        assertThat(query.sql).contains("remainingBalanceMinor > 0")
        assertThat(query.sql).contains("resolvedExpirationEpochDay <= ?")
    }

    @Test
    fun `les cartes sans date d'expiration connue passent en dernier`() {
        val query = GiftCardQueryBuilder.build(
            GiftCardQuery(sort = GiftCardSort.EXPIRATION_SOONEST),
        )
        assertThat(query.sql).contains("resolvedExpirationEpochDay IS NULL ASC")
    }

    @Test
    fun `chaque critere de tri produit une clause`() {
        GiftCardSort.entries.forEach { sort ->
            val query = GiftCardQueryBuilder.build(GiftCardQuery(sort = sort))
            assertThat(query.sql).contains("ORDER BY")
        }
    }

    /** Capture les valeurs liées, pour vérifier qu'elles sont bien normalisées. */
    private class CapturingBindProgram : androidx.sqlite.db.SupportSQLiteProgram {
        val strings = mutableListOf<String>()
        override fun bindNull(index: Int) = Unit
        override fun bindLong(index: Int, value: Long) = Unit
        override fun bindDouble(index: Int, value: Double) = Unit
        override fun bindString(index: Int, value: String) { strings += value }
        override fun bindBlob(index: Int, value: ByteArray) = Unit
        override fun clearBindings() = strings.clear()
        override fun close() = Unit
    }
}
