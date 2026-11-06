package com.thecorner.core.utils

import com.google.common.truth.Truth.assertThat
import com.thecorner.domain.model.ExpirationStatus
import com.thecorner.domain.model.IndeterminateReason
import com.thecorner.domain.model.ValidityRule
import org.junit.Test
import java.time.LocalDate

class ExpirationCalculatorTest {

    private val today = LocalDate.of(2026, 6, 15)

    @Test
    fun `date fixe future`() {
        val status = ExpirationCalculator.resolve(
            ValidityRule.FixedDate(LocalDate.of(2027, 12, 31)),
            activationDate = null,
            today = today,
        )
        assertThat(status).isInstanceOf(ExpirationStatus.ExpiresOn::class.java)
        assertThat((status as ExpirationStatus.ExpiresOn).daysRemaining).isEqualTo(564L)
    }

    @Test
    fun `une carte reste utilisable le jour meme de son expiration`() {
        val status = ExpirationCalculator.resolve(
            ValidityRule.FixedDate(today),
            activationDate = null,
            today = today,
        )
        assertThat(status).isInstanceOf(ExpirationStatus.ExpiresOn::class.java)
        assertThat((status as ExpirationStatus.ExpiresOn).daysRemaining).isEqualTo(0L)
        assertThat(status.isExpired).isFalse()
    }

    @Test
    fun `la carte est expiree le lendemain`() {
        val status = ExpirationCalculator.resolve(
            ValidityRule.FixedDate(today.minusDays(1)),
            activationDate = null,
            today = today,
        )
        assertThat(status).isInstanceOf(ExpirationStatus.Expired::class.java)
        assertThat((status as ExpirationStatus.Expired).daysSinceExpiration).isEqualTo(1L)
    }

    @Test
    fun `validite permanente`() {
        val status = ExpirationCalculator.resolve(
            ValidityRule.Permanent,
            activationDate = null,
            today = today,
        )
        assertThat(status).isEqualTo(ExpirationStatus.NeverExpires)
    }

    @Test
    fun `douze mois apres activation`() {
        val status = ExpirationCalculator.resolve(
            ValidityRule.MonthsAfterActivation(12),
            activationDate = LocalDate.of(2026, 1, 10),
            today = today,
        )
        assertThat(status).isInstanceOf(ExpirationStatus.ExpiresOn::class.java)
        assertThat((status as ExpirationStatus.ExpiresOn).date)
            .isEqualTo(LocalDate.of(2027, 1, 10))
    }

    @Test
    fun `sans date d'activation l'application ne devine pas`() {
        val status = ExpirationCalculator.resolve(
            ValidityRule.MonthsAfterActivation(12),
            activationDate = null,
            today = today,
        )
        assertThat(status).isEqualTo(
            ExpirationStatus.Indeterminate(IndeterminateReason.MISSING_ACTIVATION_DATE),
        )
        assertThat(status.isExpired).isFalse()
    }

    @Test
    fun `regle inconnue signalee comme indeterminee`() {
        val status = ExpirationCalculator.resolve(
            ValidityRule.Unknown,
            activationDate = LocalDate.of(2026, 1, 1),
            today = today,
        )
        assertThat(status).isEqualTo(
            ExpirationStatus.Indeterminate(IndeterminateReason.UNKNOWN_RULE),
        )
    }

    @Test
    fun `fin de mois geree correctement`() {
        // 31 janvier + 1 mois = 28 février (2027 n'est pas bissextile).
        val date = ExpirationCalculator.resolveDate(
            ValidityRule.MonthsAfterActivation(1),
            LocalDate.of(2027, 1, 31),
        )
        assertThat(date).isEqualTo(LocalDate.of(2027, 2, 28))
    }

    @Test
    fun `resolveDate renvoie null quand la date est inconnue`() {
        assertThat(ExpirationCalculator.resolveDate(ValidityRule.Permanent, null)).isNull()
        assertThat(ExpirationCalculator.resolveDate(ValidityRule.Unknown, null)).isNull()
        assertThat(
            ExpirationCalculator.resolveDate(ValidityRule.MonthsAfterActivation(6), null),
        ).isNull()
    }
}
