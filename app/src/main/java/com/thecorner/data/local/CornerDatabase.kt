package com.thecorner.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.thecorner.data.local.dao.CardTombstoneDao
import com.thecorner.data.local.entity.CardTombstoneEntity
import com.thecorner.data.local.dao.GiftCardDao
import com.thecorner.data.local.dao.GiftCardTransactionDao
import com.thecorner.data.local.entity.GiftCardEntity
import com.thecorner.data.local.entity.GiftCardTransactionEntity

/**
 * Base de données locale — source de vérité de l'application.
 *
 * L'application fonctionne intégralement sur cette base : consultation, création,
 * modification, calcul des soldes, dates d'expiration, archivage et recherche sont
 * possibles sans aucun réseau. La synchronisation cloud, quand elle sera activée,
 * viendra alimenter cette base, jamais la remplacer.
 *
 * `exportSchema = true` : les schémas JSON sont versionnés dans `app/schemas/`,
 * ce qui permet d'écrire de vrais tests de migration plutôt que de détruire les
 * données des utilisateurs à chaque évolution.
 */
@Database(
    entities = [
        GiftCardEntity::class,
        GiftCardTransactionEntity::class,
        CardTombstoneEntity::class,
    ],
    version = 4,
    exportSchema = true,
)
abstract class CornerDatabase : RoomDatabase() {

    abstract fun giftCardDao(): GiftCardDao

    abstract fun giftCardTransactionDao(): GiftCardTransactionDao

    abstract fun cardTombstoneDao(): CardTombstoneDao

    companion object {
        const val DATABASE_NAME = "the_corner.db"

        /**
         * Ajout de la symbologie du code-barres (phase 2).
         *
         * Migration explicite plutôt que reconstruction destructive : perdre les
         * cartes de la famille à chaque évolution du schéma serait inacceptable.
         * La colonne est nullable, les fiches existantes restent donc valides en
         * l'état et la symbologie sera déduite du contenu à l'affichage.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE gift_cards ADD COLUMN barcodeFormat TEXT")
            }
        }

        /**
         * Phase 4: records who entered each ledger row.
         *
         * Nullable, so existing rows stay valid: they were written before this
         * device belonged to a family, and nobody can now say which member
         * made them. Inventing an author would be worse than admitting none.
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE gift_card_transactions ADD COLUMN recordedBy TEXT")
            }
        }

        /**
         * Phase 4: deletions that propagate.
         *
         * A deleted card used to come back on the next download, because the
         * other members had no way of learning it was gone. The tombstone
         * carries that fact and nothing else.
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS card_tombstones (
                        cardId TEXT NOT NULL PRIMARY KEY,
                        familyId TEXT NOT NULL,
                        deletedAt INTEGER NOT NULL,
                        deletedBy TEXT,
                        syncState TEXT NOT NULL
                    )
                    """.trimIndent(),
                )
            }
        }

        val ALL_MIGRATIONS = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
    }
}
