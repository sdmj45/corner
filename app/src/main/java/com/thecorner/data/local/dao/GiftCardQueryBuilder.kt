package com.thecorner.data.local.dao

import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteQuery
import com.thecorner.core.utils.TextNormalizer
import com.thecorner.domain.model.CardScope
import com.thecorner.domain.model.CardStatus
import com.thecorner.domain.model.GiftCardQuery
import com.thecorner.domain.model.GiftCardSort

/**
 * Traduit une [GiftCardQuery] du domaine en requête SQL paramétrée.
 *
 * Toutes les valeurs fournies par l'utilisateur passent par des paramètres liés
 * (`?`) : aucune concaténation de chaîne utilisateur dans le SQL, donc pas
 * d'injection possible. Seules des constantes internes (noms de colonnes, sens de
 * tri) sont interpolées, et elles proviennent exclusivement d'énumérations.
 */
object GiftCardQueryBuilder {

    fun build(query: GiftCardQuery): SupportSQLiteQuery {
        val conditions = mutableListOf<String>()
        val args = mutableListOf<Any>()

        when (query.scope) {
            CardScope.LIVE -> conditions += "status IN ('ACTIVE', 'INACTIVE')"
            CardScope.ARCHIVED -> conditions += "status IN ('ARCHIVED', 'EXPIRED', 'EMPTY')"
            CardScope.ALL -> Unit
        }

        if (query.statuses.isNotEmpty()) {
            conditions += "status IN (${placeholders(query.statuses.size)})"
            args.addAll(query.statuses.map(CardStatus::name))
        }

        query.searchText?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
            val needle = "%${TextNormalizer.normalize(raw)}%"
            conditions += """
                (merchantNameNormalized LIKE ?
                 OR LOWER(COALESCE(cardName, '')) LIKE ?
                 OR LOWER(COALESCE(notes, '')) LIKE ?)
            """.trimIndent()
            repeat(3) { args.add(needle) }
        }

        if (query.categories.isNotEmpty()) {
            conditions += "merchantCategory IN (${placeholders(query.categories.size)})"
            args.addAll(query.categories.map { it.name })
        }

        if (query.ownerMemberIds.isNotEmpty()) {
            conditions += "ownerMemberId IN (${placeholders(query.ownerMemberIds.size)})"
            args.addAll(query.ownerMemberIds)
        }

        query.expiringBefore?.let { date ->
            // Les cartes sans date résolue sont exclues : on ne peut pas affirmer
            // qu'elles expirent avant une date donnée.
            conditions += "resolvedExpirationEpochDay IS NOT NULL AND resolvedExpirationEpochDay <= ?"
            args.add(date.toEpochDay())
        }

        if (query.onlyWithBalance) {
            conditions += "remainingBalanceMinor > 0"
        }

        val where = if (conditions.isEmpty()) "" else "WHERE " + conditions.joinToString(" AND ")
        val sql = "SELECT * FROM gift_cards $where ORDER BY ${orderBy(query.sort)}"

        return SimpleSQLiteQuery(sql, args.toTypedArray())
    }

    private fun placeholders(count: Int): String = List(count) { "?" }.joinToString(", ")

    private fun orderBy(sort: GiftCardSort): String = when (sort) {
        // Les cartes sans date d'expiration connue passent en dernier.
        GiftCardSort.EXPIRATION_SOONEST ->
            "resolvedExpirationEpochDay IS NULL ASC, resolvedExpirationEpochDay ASC, merchantNameNormalized ASC"

        GiftCardSort.BALANCE_DESC -> "remainingBalanceMinor DESC, merchantNameNormalized ASC"
        GiftCardSort.BALANCE_ASC -> "remainingBalanceMinor ASC, merchantNameNormalized ASC"
        GiftCardSort.CREATED_DESC -> "createdAt DESC"
        GiftCardSort.CREATED_ASC -> "createdAt ASC"
        GiftCardSort.MERCHANT_ASC -> "merchantNameNormalized ASC, createdAt DESC"
        GiftCardSort.LAST_USED_DESC -> "lastUsedAt IS NULL ASC, lastUsedAt DESC, createdAt DESC"
    }
}
