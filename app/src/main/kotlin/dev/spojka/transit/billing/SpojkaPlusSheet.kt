package dev.spojka.transit.billing

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
 * Modern Material 3 ModalBottomSheet paywall presenting Spojka+ benefits & selectable plan cards.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpojkaPlusDialog(
    uiState: SpojkaPlusUiState,
    snapshot: EntitlementSnapshot,
    onSelectProduct: (SpojkaPlusProduct) -> Unit,
    onRestorePurchases: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (!uiState.isSheetVisible) return

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val mainOffers = remember(uiState.offers) {
        val lifetime = uiState.offers.firstOrNull { it.product == SpojkaPlusProduct.LIFETIME_UNLOCK }
        val annual = uiState.offers.firstOrNull { it.product == SpojkaPlusProduct.ANNUAL_SUBSCRIPTION }
        listOfNotNull(lifetime, annual)
    }
    val coffeeOffer = remember(uiState.offers) {
        uiState.offers.firstOrNull { it.product == SpojkaPlusProduct.SUPPORTER_COFFEE }
    }
    var selectedProduct by remember(mainOffers) {
        mutableStateOf(
            mainOffers.firstOrNull { it.product == SpojkaPlusProduct.LIFETIME_UNLOCK }?.product
                ?: mainOffers.firstOrNull()?.product
                ?: SpojkaPlusProduct.ANNUAL_SUBSCRIPTION,
        )
    }
    val selectedOffer = mainOffers.firstOrNull { it.product == selectedProduct } ?: mainOffers.firstOrNull()
    val isActive = snapshot.storedTier.hasPaidPlusAccess

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding(),
        ) {
            // 1. Hero header with subtle gradient glow and top-right close button
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0.0f to MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                            1.0f to Color.Transparent,
                        ),
                    )
                    .padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 12.dp),
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.TopEnd),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.spojka_plus_close),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, end = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        Color(0xFF3B82F6),
                                        Color(0xFF6366F1),
                                    ),
                                ),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(28.dp),
                        )
                    }

                    Text(
                        text = stringResource(R.string.spojka_plus_dialog_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold,
                    )

                    Text(
                        text = stringResource(R.string.spojka_plus_tagline),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )

                    if (isActive) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = Color(0xFF14532D).copy(alpha = 0.85f),
                            contentColor = Color(0xFFBBF7D0),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = stringResource(R.string.spojka_plus_active_badge),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!uiState.isStoreAvailable) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                    ) {
                        Text(
                            text = stringResource(R.string.spojka_plus_prelaunch_notice),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }

                // 2. Scannable 2x2 visual benefit grid
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SpojkaPlusBenefitTile(
                        icon = Icons.Rounded.Widgets,
                        accentColor = Color(0xFF38BDF8),
                        title = stringResource(R.string.spojka_plus_tile_widgets),
                        modifier = Modifier.weight(1f),
                    )
                    SpojkaPlusBenefitTile(
                        icon = Icons.Rounded.NotificationsActive,
                        accentColor = Color(0xFFFB923C),
                        title = stringResource(R.string.spojka_plus_tile_alerts),
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SpojkaPlusBenefitTile(
                        icon = Icons.Rounded.Star,
                        accentColor = Color(0xFFFACC15),
                        title = stringResource(R.string.spojka_plus_tile_favorites),
                        modifier = Modifier.weight(1f),
                    )
                    SpojkaPlusBenefitTile(
                        icon = Icons.Rounded.Palette,
                        accentColor = Color(0xFFC084FC),
                        title = stringResource(R.string.spojka_plus_tile_themes),
                        modifier = Modifier.weight(1f),
                    )
                }

                Spacer(Modifier.height(2.dp))

                // 3. Selectable Plan Cards (clean single-line pricing, zero awkward wrapping)
                mainOffers.forEach { offer ->
                    val isLifetime = offer.product == SpojkaPlusProduct.LIFETIME_UNLOCK
                    val title = if (isLifetime) {
                        stringResource(R.string.spojka_plus_plan_lifetime_title)
                    } else {
                        stringResource(R.string.spojka_plus_plan_annual_title)
                    }
                    val subtitle = if (isLifetime) {
                        stringResource(R.string.spojka_plus_plan_lifetime_sub)
                    } else {
                        stringResource(R.string.spojka_plus_plan_annual_sub)
                    }
                    val priceText = if (isLifetime) {
                        offer.formattedPrice
                    } else {
                        stringResource(R.string.spojka_plus_price_per_year, offer.formattedPrice)
                    }
                    SpojkaPlusPlanCard(
                        title = title,
                        subtitle = subtitle,
                        priceText = priceText,
                        badgeText = if (isLifetime) stringResource(R.string.spojka_plus_best_value) else null,
                        selected = selectedProduct == offer.product,
                        enabled = offer.isAvailable && !uiState.isProcessingPurchase,
                        onClick = { selectedProduct = offer.product },
                    )
                }

                // 4. Single high-contrast primary CTA
                if (selectedOffer != null) {
                    val ctaPrice = if (selectedOffer.product == SpojkaPlusProduct.ANNUAL_SUBSCRIPTION) {
                        stringResource(R.string.spojka_plus_price_per_year, selectedOffer.formattedPrice)
                    } else {
                        selectedOffer.formattedPrice
                    }
                    Button(
                        onClick = { onSelectProduct(selectedOffer.product) },
                        enabled = selectedOffer.isAvailable && !uiState.isProcessingPurchase,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 52.dp),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.spojka_plus_cta_continue, ctaPrice),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }

                // 5. Subtle footer: Coffee support + Restore purchases
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (coffeeOffer != null) {
                        TextButton(
                            onClick = { onSelectProduct(coffeeOffer.product) },
                            enabled = coffeeOffer.isAvailable && !uiState.isProcessingPurchase,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LocalCafe,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.spojka_plus_plan_coffee, coffeeOffer.formattedPrice),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }

                    if (uiState.isStoreAvailable) {
                        TextButton(
                            onClick = onRestorePurchases,
                            enabled = !uiState.isProcessingPurchase,
                        ) {
                            Text(
                                text = stringResource(R.string.spojka_plus_restore),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SpojkaPlusBenefitTile(
    icon: ImageVector,
    accentColor: Color,
    title: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(17.dp),
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SpojkaPlusPlanCard(
    title: String,
    subtitle: String,
    priceText: String,
    badgeText: String?,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val borderColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
        },
        label = "spojka_plan_border",
    )
    val containerColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.38f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        label = "spojka_plan_bg",
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(enabled = enabled, role = Role.RadioButton, onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = containerColor,
        border = BorderStroke(if (selected) 2.dp else 1.dp, borderColor),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (badgeText != null) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ) {
                            Text(
                                text = badgeText,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = priceText,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}
