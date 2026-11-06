package com.thecorner.presentation.transactions

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.thecorner.R
import com.thecorner.domain.model.GiftCardTransaction
import com.thecorner.presentation.common.StatusChip
import com.thecorner.presentation.common.display
import com.thecorner.presentation.common.displayDate
import com.thecorner.presentation.common.label
import com.thecorner.presentation.theme.CornerAmber

/**
 * Ligne d'historique.
 *
 * Le signe est explicite (− pour une dépense, + pour un crédit) et le solde
 * résultant est rappelé : on peut ainsi reconstituer visuellement toute la vie de
 * la carte en parcourant la liste.
 */
@Composable
fun TransactionRow(
    transaction: GiftCardTransaction,
    modifier: Modifier = Modifier,
    merchantName: String? = null,
) {
    val delta = transaction.delta
    val isDebit = delta.isNegative

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = merchantName?.takeIf { it.isNotBlank() } ?: transaction.type.label(),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = buildString {
                    if (merchantName != null) {
                        append(transaction.type.label())
                        append(" · ")
                    }
                    append(transaction.occurredAt.displayDate())
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            transaction.description?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!transaction.confirmed) {
                StatusChip(
                    text = androidx.compose.ui.res.stringResource(R.string.history_unconfirmed),
                    containerColor = CornerAmber.copy(alpha = 0.14f),
                    contentColor = CornerAmber,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }

        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = (if (isDebit) "− " else "+ ") + delta.abs().display(),
                style = MaterialTheme.typography.titleMedium,
                color = if (isDebit) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.primary
                },
            )
            Text(
                text = transaction.newBalance.display(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
