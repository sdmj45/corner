package com.thecorner.presentation.giftcards

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thecorner.R
import com.thecorner.domain.model.MerchantCategory
import com.thecorner.domain.model.ocr.ExtractableField
import com.thecorner.presentation.common.FullScreenLoader
import com.thecorner.presentation.common.SectionHeader
import com.thecorner.presentation.theme.CornerAmber
import com.thecorner.presentation.common.VerticalSpacer
import com.thecorner.presentation.common.label
import com.thecorner.presentation.common.message

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CardEditScreen(
    onDone: () -> Unit,
    viewModel: CardEditViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(state.saved) { if (state.saved) onDone() }
    LaunchedEffect(state.error) {
        state.error?.let { snackbarHostState.showSnackbar(it.message(context)) }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(
                            if (state.isNewCard) {
                                R.string.edit_title_new
                            } else {
                                R.string.edit_title_existing
                            },
                        ),
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onDone) {
                        Icon(
                            Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.action_cancel),
                        )
                    }
                },
            )
        },
    ) { padding ->
        if (state.isLoading) {
            FullScreenLoader(Modifier.padding(padding))
            return@Scaffold
        }

        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 16.dp),
        ) {
            if (state.prefilledFromScan) {
                VerticalSpacer(12)
                ScanReviewBanner(state)
                VerticalSpacer(4)
            }

            OutlinedTextField(
                value = state.merchantName,
                onValueChange = viewModel::onMerchantChange,
                label = { Text(stringResource(R.string.edit_merchant)) },
                placeholder = { Text(stringResource(R.string.edit_merchant_hint)) },
                isError = state.fieldError == FieldError.MERCHANT,
                supportingText = if (state.fieldError == FieldError.MERCHANT) {
                    { Text(stringResource(R.string.error_merchant_required)) }
                } else {
                    null
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            VerticalSpacer(12)
            OutlinedTextField(
                value = state.cardName,
                onValueChange = viewModel::onCardNameChange,
                label = { Text(stringResource(R.string.edit_card_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            VerticalSpacer(12)
            SectionHeader(title = stringResource(R.string.detail_category))
            LazyRow(horizontalArrangement = androidx.compose.foundation.layout.Arrangement
                .spacedBy(8.dp)) {
                items(MerchantCategory.entries) { category ->
                    FilterChip(
                        selected = state.category == category,
                        onClick = { viewModel.onCategoryChange(category) },
                        label = { Text(category.label()) },
                    )
                }
            }

            VerticalSpacer(16)
            OutlinedTextField(
                value = state.originalAmountText,
                onValueChange = viewModel::onOriginalAmountChange,
                label = { Text(stringResource(R.string.edit_original_amount)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                isError = state.fieldError == FieldError.ORIGINAL_AMOUNT,
                supportingText = if (state.fieldError == FieldError.ORIGINAL_AMOUNT) {
                    { Text(stringResource(R.string.error_invalid_amount)) }
                } else {
                    null
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            if (state.isNewCard) {
                VerticalSpacer(12)
                OutlinedTextField(
                    value = state.remainingBalanceText,
                    onValueChange = viewModel::onRemainingBalanceChange,
                    label = { Text(stringResource(R.string.edit_remaining_balance)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    isError = state.fieldError == FieldError.REMAINING_BALANCE,
                    supportingText = if (state.fieldError == FieldError.REMAINING_BALANCE) {
                        { Text(stringResource(R.string.error_balance_above_original)) }
                    } else {
                        null
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            VerticalSpacer(20)
            ValiditySection(state = state, viewModel = viewModel)

            VerticalSpacer(20)
            SectionHeader(title = stringResource(R.string.edit_secrets_section))
            Text(
                text = stringResource(R.string.edit_secrets_notice),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.hasExistingSecrets) {
                VerticalSpacer(4)
                Text(
                    text = stringResource(R.string.edit_secrets_unchanged),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            VerticalSpacer(12)
            OutlinedTextField(
                value = state.cardNumber,
                onValueChange = viewModel::onCardNumberChange,
                label = { Text(stringResource(R.string.edit_card_number)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            VerticalSpacer(12)
            OutlinedTextField(
                value = state.pin,
                onValueChange = viewModel::onPinChange,
                label = { Text(stringResource(R.string.edit_pin)) },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            VerticalSpacer(16)
            OutlinedTextField(
                value = state.notes,
                onValueChange = viewModel::onNotesChange,
                label = { Text(stringResource(R.string.edit_notes)) },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )

            VerticalSpacer(24)
            Button(
                onClick = viewModel::save,
                enabled = !state.saving,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (state.saving) {
                    CircularProgressIndicator(Modifier.padding(end = 8.dp))
                }
                Text(stringResource(R.string.action_save))
            }
            VerticalSpacer(32)
        }
    }
}

/**
 * Choix de la règle de validité.
 *
 * « Je ne sais pas encore » est un choix de premier rang, et non un oubli :
 * l'application préfère une information absente et signalée à une date inventée.
 */
@Composable
private fun ValiditySection(state: CardEditUiState, viewModel: CardEditViewModel) {
    Column {
        SectionHeader(title = stringResource(R.string.edit_validity_section))

        val options = listOf(
            ValidityChoice.FIXED_DATE to R.string.edit_validity_fixed,
            ValidityChoice.MONTHS_AFTER_ACTIVATION to R.string.edit_validity_months,
            ValidityChoice.PERMANENT to R.string.edit_validity_permanent,
            ValidityChoice.UNKNOWN to R.string.edit_validity_unknown,
        )
        options.forEach { (choice, labelRes) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                RadioButton(
                    selected = state.validityChoice == choice,
                    onClick = { viewModel.onValidityChoiceChange(choice) },
                )
                Text(stringResource(labelRes))
            }
        }

        when (state.validityChoice) {
            ValidityChoice.FIXED_DATE -> {
                VerticalSpacer(8)
                OutlinedTextField(
                    value = state.expirationDateText,
                    onValueChange = viewModel::onExpirationDateChange,
                    label = { Text(stringResource(R.string.edit_expiration_date)) },
                    placeholder = { Text(stringResource(R.string.edit_date_format_hint)) },
                    isError = state.fieldError == FieldError.EXPIRATION_DATE,
                    supportingText = if (state.fieldError == FieldError.EXPIRATION_DATE) {
                        { Text(stringResource(R.string.error_invalid_date)) }
                    } else {
                        null
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            ValidityChoice.MONTHS_AFTER_ACTIVATION -> {
                VerticalSpacer(8)
                OutlinedTextField(
                    value = state.monthsText,
                    onValueChange = viewModel::onMonthsChange,
                    label = { Text(stringResource(R.string.edit_validity_months_label)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = state.fieldError == FieldError.MONTHS,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                VerticalSpacer(8)
                OutlinedTextField(
                    value = state.activationDateText,
                    onValueChange = viewModel::onActivationDateChange,
                    label = { Text(stringResource(R.string.detail_activation_date)) },
                    placeholder = { Text(stringResource(R.string.edit_date_format_hint)) },
                    isError = state.fieldError == FieldError.ACTIVATION_DATE,
                    supportingText = {
                        Text(stringResource(R.string.error_activation_required))
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            ValidityChoice.PERMANENT, ValidityChoice.UNKNOWN -> Unit
        }
    }
}


/**
 * Bandeau de relecture après une analyse d'image.
 *
 * Il dit trois choses, dans cet ordre d'importance : la saisie vient d'une
 * reconnaissance et peut donc être fausse ; voici ce qu'il reste à compléter ;
 * voici les valeurs sur lesquelles la reconnaissance hésitait.
 */
@Composable
private fun ScanReviewBanner(state: CardEditUiState) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.review_banner_title),
                style = MaterialTheme.typography.titleMedium,
            )
            VerticalSpacer(4)
            Text(
                text = stringResource(R.string.review_banner_body),
                style = MaterialTheme.typography.bodySmall,
            )

            if (state.missingFields.isNotEmpty()) {
                val labels = state.missingFields.map { stringResource(it.labelRes()) }
                VerticalSpacer(10)
                Text(
                    text = stringResource(R.string.review_missing_title) + " : " +
                        labels.joinToString(", "),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (state.uncertainFields.isNotEmpty()) {
                val labels = state.uncertainFields.map { stringResource(it.labelRes()) }
                VerticalSpacer(6)
                Text(
                    text = stringResource(R.string.review_low_confidence) + " : " +
                        labels.joinToString(", "),
                    style = MaterialTheme.typography.bodySmall,
                    color = CornerAmber,
                )
            }
            if (state.scannedCodeDetected) {
                VerticalSpacer(6)
                Text(
                    text = stringResource(R.string.review_code_detected),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

private fun ExtractableField.labelRes(): Int = when (this) {
    ExtractableField.MERCHANT -> R.string.review_field_merchant
    ExtractableField.AMOUNT -> R.string.review_field_amount
    ExtractableField.EXPIRATION -> R.string.review_field_expiration
    ExtractableField.CARD_NUMBER -> R.string.review_field_card_number
    ExtractableField.PIN -> R.string.detail_pin
}
