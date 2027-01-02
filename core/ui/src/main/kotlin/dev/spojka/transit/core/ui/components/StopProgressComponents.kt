package dev.spojka.transit.core.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.spojka.transit.core.ui.R
import dev.spojka.transit.core.ui.theme.ContrastUtils

/**
 * Compact circular/pill 1-based stop index badge (`1`, `2`, `3`, …) with WCAG-safe contrast.
 */
@Composable
fun StopIndexBadge(
    stopNumber: Int,
    accentColor: Color,
    modifier: Modifier = Modifier,
    isHighlighted: Boolean = false,
    isPassed: Boolean = false,
) {
    val safeNumber = stopNumber.coerceAtLeast(1)
    val a11yText = stringResource(R.string.stop_index_cd, safeNumber)

    val containerColor = when {
        isHighlighted -> accentColor
        isPassed -> MaterialTheme.colorScheme.surfaceContainerHighest
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val contentColor = when {
        isHighlighted -> ContrastUtils.accessibleOnColor(accentColor)
        isPassed -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onSurface
    }
    val border = if (!isHighlighted && !isPassed) {
        BorderStroke(1.dp, accentColor.copy(alpha = 0.45f))
    } else {
        null
    }

    Surface(
        modifier = modifier
            .defaultMinSize(minWidth = 22.dp, minHeight = 20.dp)
            .semantics { contentDescription = a11yText },
        shape = RoundedCornerShape(999.dp),
        color = containerColor,
        contentColor = contentColor,
        border = border,
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = safeNumber.toString(),
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = if (isHighlighted) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/**
 * Prominent pill displaying remaining stops count (e.g. `Zostávajú 3 zastávky` / `Zbývají 3 zastávky` / `Cieľová zastávka`).
 */
@Composable
fun RemainingStopsPill(
    remainingStops: Int,
    modifier: Modifier = Modifier,
    isLive: Boolean = false,
) {
    val safeRemaining = remainingStops.coerceAtLeast(0)
    val label = if (safeRemaining <= 1) {
        stringResource(StopProgressFormatter.remainingStopsStringRes(safeRemaining))
    } else {
        stringResource(StopProgressFormatter.remainingStopsStringRes(safeRemaining), safeRemaining)
    }

    val surface = MaterialTheme.colorScheme.surface
    val containerColor = when {
        isLive && safeRemaining > 0 -> ContrastUtils.liveGreenContainer(surface)
        safeRemaining == 0 -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    val contentColor = when {
        isLive && safeRemaining > 0 -> ContrastUtils.liveGreenForeground(surface)
        safeRemaining == 0 -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onPrimaryContainer
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = containerColor,
        contentColor = contentColor,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (isLive && safeRemaining > 0) {
                PulsingLiveDot(
                    color = contentColor,
                    size = 7.dp,
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Subtle tonal pill displaying total stop count for a leg that has not yet departed (e.g. `5 zastávok`).
 */
@Composable
fun TotalStopsPill(
    totalStops: Int,
    modifier: Modifier = Modifier,
) {
    val safeCount = totalStops.coerceAtLeast(0)
    val label = if (safeCount == 1) {
        stringResource(StopProgressFormatter.totalStopsStringRes(safeCount))
    } else {
        stringResource(StopProgressFormatter.totalStopsStringRes(safeCount), safeCount)
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}
