package dev.spojka.transit.billing

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.spojka.transit.R
import dev.spojka.transit.core.model.EntitlementSnapshot
import dev.spojka.transit.core.model.SpojkaPlusProduct

/**
 * Subtle, non-intrusive entry card placed in the **More → Overview** hub.
 */
@Composable
fun SpojkaPlusEntryCard(
    snapshot: EntitlementSnapshot,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isSupporter = snapshot.storedTier.hasPaidPlusAccess
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = if (isSupporter) Icons.Rounded.Favorite else Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(
                        if (isSupporter) R.string.spojka_plus_card_title_active
                        else R.string.spojka_plus_card_title
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stringResource(
                        if (isSupporter) R.string.spojka_plus_card_subtitle_active
                        else R.string.spojka_plus_card_subtitle
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * Material 3 dialog presenting the Spojka+ freemium model & voluntary support tiers.
 *
 * When Google Play Billing is not yet connected ([SpojkaPlusUiState.isStoreAvailable] == `false`),
 * the dialog cleanly communicates that Google Play billing is being prepared and that all
 * features are currently unlocked for free.
 */
@Composable
fun SpojkaPlusDialog(
    uiState: SpojkaPlusUiState,
    snapshot: EntitlementSnapshot,
    onSelectProduct: (SpojkaPlusProduct) -> Unit,
    onRestorePurchases: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (!uiState.isSheetVisible) return

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = {
            Text(
                text = stringResource(R.string.spojka_plus_dialog_title),
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.spojka_plus_promise),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (!uiState.isStoreAvailable) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                    ) {
                        Text(
                            text = stringResource(R.string.spojka_plus_prelaunch_notice),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                SpojkaPlusFeatureRow(
                    icon = Icons.Rounded.Widgets,
                    text = stringResource(R.string.spojka_plus_feat_widgets),
                )
                SpojkaPlusFeatureRow(
                    icon = Icons.Rounded.NotificationsActive,
                    text = stringResource(R.string.spojka_plus_feat_alerts),
                )
                SpojkaPlusFeatureRow(
                    icon = Icons.Rounded.Star,
                    text = stringResource(R.string.spojka_plus_feat_favorites),
                )
                SpojkaPlusFeatureRow(
                    icon = Icons.Rounded.Palette,
                    text = stringResource(R.string.spojka_plus_feat_themes),
                )

                Spacer(modifier = Modifier.height(4.dp))

                uiState.offers.forEach { offer ->
                    val label = when (offer.product) {
                        SpojkaPlusProduct.ANNUAL_SUBSCRIPTION ->
                            stringResource(R.string.spojka_plus_plan_annual, offer.formattedPrice)
                        SpojkaPlusProduct.LIFETIME_UNLOCK ->
                            stringResource(R.string.spojka_plus_plan_lifetime, offer.formattedPrice)
                        SpojkaPlusProduct.SUPPORTER_COFFEE ->
                            stringResource(R.string.spojka_plus_plan_coffee, offer.formattedPrice)
                    }
                    if (offer.product == SpojkaPlusProduct.ANNUAL_SUBSCRIPTION) {
                        Button(
                            onClick = { onSelectProduct(offer.product) },
                            enabled = offer.isAvailable && !uiState.isProcessingPurchase,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Text(text = label, fontWeight = FontWeight.SemiBold)
                        }
                    } else {
                        OutlinedButton(
                            onClick = { onSelectProduct(offer.product) },
                            enabled = offer.isAvailable && !uiState.isProcessingPurchase,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Text(text = label)
                        }
                    }
                }

                if (snapshot.storedTier.hasPaidPlusAccess) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.spojka_plus_active_badge),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.spojka_plus_close))
            }
        },
        dismissButton = {
            if (uiState.isStoreAvailable) {
                TextButton(
                    onClick = onRestorePurchases,
                    enabled = !uiState.isProcessingPurchase,
                ) {
                    Text(stringResource(R.string.spojka_plus_restore))
                }
            }
        },
    )
}

@Composable
private fun SpojkaPlusFeatureRow(
    icon: ImageVector,
    text: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
