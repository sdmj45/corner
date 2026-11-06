package com.thecorner.presentation.common

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.thecorner.R
import com.thecorner.core.utils.DomainError
import com.thecorner.core.utils.Money
import com.thecorner.domain.model.CardStatus
import com.thecorner.domain.model.ExpirationStatus
import com.thecorner.domain.model.IndeterminateReason
import com.thecorner.domain.model.MerchantCategory
import com.thecorner.domain.model.TransactionSource
import com.thecorner.domain.model.TransactionType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Formatage pour l'affichage.
 *
 * Le formatage dépend de la locale active : les montants et les dates suivent
 * automatiquement la langue choisie par l'utilisateur dans le système.
 */
object Formatters {

    fun dateFormatter(locale: Locale): DateTimeFormatter =
        DateTimeFormatter.ofPattern(
            if (locale.language == "zh") "yyyy/MM/dd" else "dd/MM/yyyy",
            locale,
        )

    fun formatDate(date: LocalDate, locale: Locale): String =
        date.format(dateFormatter(locale))

    fun formatInstant(instant: Instant, locale: Locale, zone: ZoneId): String =
        LocalDate.ofInstant(instant, zone).format(dateFormatter(locale))

    fun formatMoney(money: Money, locale: Locale): String = money.format(locale)
}

@Composable
fun rememberAppLocale(): Locale {
    val configuration = LocalConfiguration.current
    return configuration.locales[0] ?: Locale.FRANCE
}

@Composable
fun Money.display(): String = Formatters.formatMoney(this, rememberAppLocale())

@Composable
fun LocalDate.display(): String = Formatters.formatDate(this, rememberAppLocale())

@Composable
fun Instant.displayDate(zone: ZoneId = ZoneId.systemDefault()): String =
    Formatters.formatInstant(this, rememberAppLocale(), zone)

@Composable
fun ExpirationStatus.label(): String = when (this) {
    ExpirationStatus.NeverExpires -> stringResource(R.string.expiration_never)

    is ExpirationStatus.Indeterminate -> when (reason) {
        IndeterminateReason.MISSING_ACTIVATION_DATE ->
            stringResource(R.string.expiration_missing_activation)

        IndeterminateReason.UNKNOWN_RULE -> stringResource(R.string.expiration_unknown)
    }

    is ExpirationStatus.ExpiresOn -> when {
        daysRemaining == 0L -> stringResource(R.string.expiration_today)
        daysRemaining <= 30L -> pluralStringResource(
            R.plurals.expiration_in_days,
            daysRemaining.toInt(),
            daysRemaining.toInt(),
        )
        else -> stringResource(R.string.expiration_on, date.display())
    }

    is ExpirationStatus.Expired -> stringResource(R.string.expiration_passed, date.display())
}

@Composable
fun CardStatus.label(): String = stringResource(
    when (this) {
        CardStatus.ACTIVE -> R.string.status_active
        CardStatus.EXPIRED -> R.string.status_expired
        CardStatus.EMPTY -> R.string.status_empty
        CardStatus.ARCHIVED -> R.string.status_archived
        CardStatus.INACTIVE -> R.string.status_inactive
    },
)

@Composable
fun MerchantCategory.label(): String = stringResource(categoryStringRes())

fun MerchantCategory.categoryStringRes(): Int = when (this) {
    MerchantCategory.SUPERMARKET -> R.string.category_supermarket
    MerchantCategory.RESTAURANT -> R.string.category_restaurant
    MerchantCategory.FASHION -> R.string.category_fashion
    MerchantCategory.ELECTRONICS -> R.string.category_electronics
    MerchantCategory.CULTURE -> R.string.category_culture
    MerchantCategory.SPORT -> R.string.category_sport
    MerchantCategory.HOME -> R.string.category_home
    MerchantCategory.BEAUTY -> R.string.category_beauty
    MerchantCategory.TRAVEL -> R.string.category_travel
    MerchantCategory.ONLINE -> R.string.category_online
    MerchantCategory.MULTI_BRAND -> R.string.category_multi_brand
    MerchantCategory.OTHER -> R.string.category_other
}

@Composable
fun TransactionType.label(): String = stringResource(
    when (this) {
        TransactionType.INITIAL -> R.string.history_type_initial
        TransactionType.USAGE -> R.string.history_type_usage
        TransactionType.RELOAD -> R.string.history_type_reload
        TransactionType.CORRECTION -> R.string.history_type_correction
        TransactionType.MERCHANT_CONFIRMATION -> R.string.history_type_merchant
        TransactionType.DEPLETION -> R.string.history_type_depletion
    },
)

@Composable
fun TransactionSource.label(): String = stringResource(
    when (this) {
        TransactionSource.MANUAL -> R.string.history_source_manual
        TransactionSource.OCR -> R.string.history_source_ocr
        TransactionSource.MERCHANT_CHECK -> R.string.history_source_merchant
        TransactionSource.FAMILY_SYNC -> R.string.history_source_sync
        TransactionSource.IMPORT -> R.string.history_source_import
        TransactionSource.SYSTEM -> R.string.history_source_system
    },
)

/**
 * Traduction d'une erreur métier en message utilisateur.
 *
 * Aucun message ne contient de donnée confidentielle, et aucune trace technique
 * n'est exposée à l'utilisateur.
 */
fun DomainError.messageRes(): Int = when (this) {
    DomainError.CardNotFound -> R.string.error_card_not_found
    DomainError.TransactionNotFound -> R.string.error_generic
    DomainError.MerchantNameRequired -> R.string.error_merchant_required
    DomainError.InvalidAmount -> R.string.error_invalid_amount
    DomainError.NegativeBalance -> R.string.error_negative_balance
    is DomainError.BalanceAboveOriginal -> R.string.error_balance_above_original
    DomainError.CurrencyMismatch -> R.string.error_currency_mismatch
    DomainError.UnchangedBalance -> R.string.error_unchanged_balance
    DomainError.CardAlreadyArchived -> R.string.error_already_archived
    DomainError.CardNotArchived -> R.string.error_not_archived
    DomainError.ActivationDateRequired -> R.string.error_activation_required
    DomainError.InvalidValidityRule -> R.string.error_invalid_date
    DomainError.ImageUnreadable -> R.string.scan_image_unreadable
    DomainError.NothingRecognized -> R.string.scan_nothing_found_body
    DomainError.CameraPermissionDenied -> R.string.camera_permission_denied
    DomainError.CaptureFailed -> R.string.camera_capture_failed
    is DomainError.Unexpected -> R.string.error_generic
}

fun DomainError.message(context: Context): String = context.getString(messageRes())

@Composable
fun DomainError.message(): String = stringResource(messageRes())

@Composable
fun stringResourceOf(resId: Int): String = stringResource(resId)

@Composable
fun currentContext(): Context = LocalContext.current
