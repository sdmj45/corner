package com.thecorner.presentation.giftcards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.thecorner.R
import com.thecorner.core.utils.Money
import com.thecorner.domain.model.GiftCard
import com.thecorner.presentation.common.VerticalSpacer
import com.thecorner.presentation.common.display
import com.thecorner.presentation.theme.CornerAmber

/**
 * Saisie d'un nouveau solde.
 *
 * L'utilisateur saisit le solde **constaté** sur le ticket ou l'application du
 * marchand ; l'application en déduit et affiche immédiatement le montant utilisé.
 * Cette lecture en temps réel évite les erreurs de saisie : si l'aperçu annonce
 * « montant utilisé : 350 € » au lieu de 35 €, l'erreur saute aux yeux avant
 * l'enregistrement.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateBalanceSheet(
    card: GiftCard,
    onDismiss: () -> Unit,
    onSubmit: (newBalance: Money, description: String?) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var rawAmount by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }

    val parsed = remember(rawAmount) {
        Money.parseUserInput(rawAmount, card.remainingBalance.currency)
    }
    val isValid = parsed != null &&
        !parsed.isNegative &&
        parsed != card.remainingBalance
    val delta = parsed?.let { card.remainingBalance - it }
    val willBeEmpty = parsed?.isZero == true

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
        ) {
            Text(
                text = stringResource(R.string.balance_sheet_title),
                style = MaterialTheme.typography.titleLarge,
            )
            VerticalSpacer(16)

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    stringResource(R.string.balance_previous),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    card.remainingBalance.display(),
                    style = MaterialTheme.typography.titleMedium,
                )
            }

            VerticalSpacer(16)
            OutlinedTextField(
                value = rawAmount,
                onValueChange = { rawAmount = it },
                label = { Text(stringResource(R.string.balance_new)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                isError = rawAmount.isNotBlank() && parsed == null,
                supportingText = if (rawAmount.isNotBlank() && parsed == null) {
                    { Text(stringResource(R.string.error_invalid_amount)) }
                } else {
                    null
                },
                modifier = Modifier.fillMaxWidth(),
            )

            if (delta != null && !delta.isZero) {
                VerticalSpacer(12)
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (delta.isPositive) {
                            stringResource(R.string.balance_amount_used)
                        } else {
                            stringResource(R.string.balance_amount_added)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = delta.abs().display(),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }

            if (willBeEmpty) {
                VerticalSpacer(12)
                Text(
                    text = stringResource(R.string.balance_will_mark_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = CornerAmber,
                )
            }

            VerticalSpacer(16)
            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text(stringResource(R.string.balance_description)) },
                placeholder = { Text(stringResource(R.string.balance_description_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            VerticalSpacer(24)
            Button(
                onClick = { parsed?.let { onSubmit(it, description) } },
                enabled = isValid,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.action_save)) }
        }
    }
}
