package com.thecorner.data.local

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Vérifie que la migration 1 → 2 **conserve les données**.
 *
 * C'est le test qui donne sa valeur à la règle « aucune migration destructive » :
 * sans lui, rien ne garantirait qu'une évolution de schéma n'efface pas les
 * cartes de la famille. Il exige un appareil ou un émulateur.
 */
@RunWith(AndroidJUnit4::class)
class CornerDatabaseMigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        CornerDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory(),
    )

    @Test
    fun migration1To2PreserveLesCartes() {
        val dbName = "migration-test.db"

        helper.createDatabase(dbName, 1).use { db ->
            db.execSQL(
                """
                INSERT INTO gift_cards (
                    id, familyId, merchantName, merchantNameNormalized, merchantCategory,
                    cardName, originalAmountMinor, remainingBalanceMinor, currency,
                    validityRule, activationEpochDay, resolvedExpirationEpochDay,
                    validityDescription, purchaseEpochDay, ownerMemberId, notes,
                    imageReference, sourceType, status, syncState, version,
                    createdAt, updatedAt, archivedAt, lastUsedAt,
                    cardNumberCipher, pinCipher, qrCodeCipher, barcodeCipher
                ) VALUES (
                    'carte-1', 'famille-1', 'Carrefour', 'carrefour', 'SUPERMARKET',
                    NULL, 10000, 6500, 'EUR',
                    'FIXED_DATE:2027-12-31', NULL, 21184,
                    NULL, NULL, NULL, NULL,
                    NULL, 'MANUAL', 'ACTIVE', 'LOCAL_ONLY', 1,
                    1000, 1000, NULL, NULL,
                    NULL, NULL, NULL, NULL
                )
                """.trimIndent(),
            )
        }

        val migrated = helper.runMigrationsAndValidate(
            dbName,
            2,
            true,
            CornerDatabase.MIGRATION_1_2,
        )

        migrated.query("SELECT id, remainingBalanceMinor, barcodeFormat FROM gift_cards").use {
            assertThat(it.moveToFirst()).isTrue()
            assertThat(it.getString(0)).isEqualTo("carte-1")
            // La donnée métier est intacte…
            assertThat(it.getLong(1)).isEqualTo(6500L)
            // …et la nouvelle colonne existe, vide pour les fiches antérieures.
            assertThat(it.isNull(2)).isTrue()
            assertThat(it.count).isEqualTo(1)
        }
    }
}
