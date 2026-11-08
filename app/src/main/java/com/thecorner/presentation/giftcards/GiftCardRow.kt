@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.thecorner.presentation.giftcards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.thecorner.domain.model.CardStatus
import com.thecorner.domain.model.ExpirationStatus
import com.thecorner.domain.model.GiftCard
import com.thecorner.presentation.common.BalanceBar
import com.thecorner.presentation.common.HorizontalSpacer
import com.thecorner.presentation.common.MerchantAvatar
import com.thecorner.presentation.common.MoneyText
import com.thecorner.presentation.common.StatusChip
import com.thecorner.presentation.common.VerticalSpacer
import com.thecorner.presentation.common.display
import com.thecorner.presentation.common.label
import com.thecorner.presentation.theme.CornerAmber
import com.thecorner.presentation.theme.CornerRed
import java.time.LocalDate

/**
 * Ligne de carte dans une liste.
 *
 * Hiérarchie visuelle : marchand → solde → échéance. C'est l'ordre dans lequel on
 * cherche l'information devant une caisse. La jauge donne instantanément la part
 * consommée sans lire les chiffres.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GiftCardRow(
    card: GiftCard,
    today: LocalDate,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    selectable: Boolean = false,
    selected: Boolean = false,
) {
    val expiration = card.expirationStatus(today)
    val accent = expirationAccent(expiration, card.status)

    // The non-clickable Card overload throughout, with every gesture on the
    // modifier. Card's own onClick would swallow the press before
    // combinedClickable ever saw it, and a long press would never arrive.
    Card(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick ?: {}),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surface
            },
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (selectable) {
                    // Shown rather than only tinting the card: a colour alone
                    // is not a state anyone can read reliably.
                    Checkbox(checked = selected, onCheckedChange = { onClick() })
                    HorizontalSpacer(4)
                }
                MerchantAvatar(card.merchantName)
                HorizontalSpacer(12)

                Column(Modifier.weight(1f)) {
                    Text(
                        text = card.merchantName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    card.cardName?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                HorizontalSpacer(8)
                Column(horizontalAlignment = Alignment.End) {
                    MoneyText(
                        text = card.remainingBalance.display(),
                        color = if (card.remainingBalance.isZero) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                    // La valeur d'origine est rappelée discrètement : elle ne doit
                    // jamais être confondue avec le solde restant.
                    if (card.originalAmount != card.remainingBalance) {
                        Text(
                            text = "/ ${card.originalAmount.display()}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }

            VerticalSpacer(10)
            BalanceBar(
                ratio = card.remainingRatio,
                color = accent ?: MaterialTheme.colorScheme.primary,
            )
            VerticalSpacer(8)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (card.status != CardStatus.ACTIVE) {
                    StatusChip(
                        text = card.status.label(),
                        containerColor = statusContainer(card.status),
                        contentColor = statusContent(card.status),
                    )
                }
                Text(
                    text = expiration.label(),
                    style = MaterialTheme.typography.bodySmall,
                    color = accent ?: MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Couleur d'alerte : ambre pour « bientôt », rouge pour « trop tard ». */
@Composable
private fun expirationAccent(expiration: ExpirationStatus, status: CardStatus): Color? = when {
    status == CardStatus.EXPIRED || expiration is ExpirationStatus.Expired -> CornerRed
    expiration is ExpirationStatus.ExpiresOn && expiration.isWithin(30) -> CornerAmber
    expiration is ExpirationStatus.Indeterminate -> CornerAmber
    else -> null
}

@Composable
private fun statusContainer(status: CardStatus): Color = when (status) {
    CardStatus.EXPIRED -> CornerRed.copy(alpha = 0.14f)
    CardStatus.EMPTY, CardStatus.ARCHIVED -> MaterialTheme.colorScheme.surfaceVariant
    CardStatus.INACTIVE -> CornerAmber.copy(alpha = 0.14f)
    CardStatus.ACTIVE -> MaterialTheme.colorScheme.primaryContainer
}

@Composable
private fun statusContent(status: CardStatus): Color = when (status) {
    CardStatus.EXPIRED -> CornerRed
    CardStatus.INACTIVE -> CornerAmber
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}
