package dev.spojka.transit.core.ui.theme

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DirectionsBoat
import androidx.compose.material.icons.rounded.DirectionsBus
import androidx.compose.material.icons.rounded.DirectionsSubway
import androidx.compose.material.icons.rounded.DirectionsTransit
import androidx.compose.material.icons.rounded.ElectricCar
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Train
import androidx.compose.material.icons.rounded.Tram
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.ui.R

enum class TransportVisualCategory {
    TRAM,
    TROLLEYBUS,
    CITY_BUS,
    REGIONAL_BUS,
    NIGHT_LINE,
    RAIL,
    SUBWAY,
    FERRY_OTHER,
}

data class TransportModeStyle(
    val category: TransportVisualCategory,
    val badgeColor: Color,
    val onBadgeColor: Color,
    val containerColor: Color,
    val onContainerColor: Color,
    val icon: ImageVector,
    @param:StringRes val labelRes: Int,
)

/**
 * Resolves unified high-contrast transport styling purely from GTFS [RouteType] and
 * generic CZ/SK line numbering conventions (night lines `N*`, regional buses `>= 100` / 6-digit codes)
 * without any hardcoded city-name branches.
 */
object TransportModeStyles {

    private val NIGHT_LINE_REGEX = Regex("^N\\d+.*$", RegexOption.IGNORE_CASE)

    fun resolve(
        routeType: RouteType,
        routeShortName: String = "",
        routeColorHex: String? = null,
        routeTextColorHex: String? = null,
    ): TransportModeStyle {
        val base = baseStyleFor(classify(routeType, routeShortName))
        val parsedBg = parseHexColorOrNull(routeColorHex)
        if (parsedBg == null) return base

        val preferredFg = parseHexColorOrNull(routeTextColorHex)
        val accessibleFg = ContrastUtils.accessibleOnColor(
            background = parsedBg,
            preferred = preferredFg,
            minRatio = ContrastUtils.WCAG_AA_NORMAL_TEXT,
        )

        return base.copy(
            badgeColor = parsedBg,
            onBadgeColor = accessibleFg,
        )
    }

    fun classify(routeType: RouteType, routeShortName: String): TransportVisualCategory {
        val trimmed = routeShortName.trim()
        if (NIGHT_LINE_REGEX.matches(trimmed)) {
            return TransportVisualCategory.NIGHT_LINE
        }
        return when (routeType) {
            RouteType.TRAM, RouteType.CABLE_TRAM -> TransportVisualCategory.TRAM
            RouteType.TROLLEYBUS -> TransportVisualCategory.TROLLEYBUS
            RouteType.RAIL -> TransportVisualCategory.RAIL
            RouteType.SUBWAY -> TransportVisualCategory.SUBWAY
            RouteType.BUS -> {
                val numeric = trimmed.toIntOrNull()
                if (numeric != null && numeric >= 100) {
                    TransportVisualCategory.REGIONAL_BUS
                } else {
                    TransportVisualCategory.CITY_BUS
                }
            }
            RouteType.FERRY,
            RouteType.AERIAL_LIFT,
            RouteType.FUNICULAR,
            RouteType.MONORAIL,
            RouteType.OTHER,
            -> TransportVisualCategory.FERRY_OTHER
        }
    }

    fun baseStyleFor(category: TransportVisualCategory): TransportModeStyle = when (category) {
        TransportVisualCategory.TRAM -> TransportModeStyle(
            category = category,
            badgeColor = Color(0xFFD32F2F),
            onBadgeColor = Color.White,
            containerColor = Color(0xFFFFEBEE),
            onContainerColor = Color(0xFF8E0000),
            icon = Icons.Rounded.Tram,
            labelRes = R.string.mode_tram,
        )
        TransportVisualCategory.TROLLEYBUS -> TransportModeStyle(
            category = category,
            badgeColor = Color(0xFF2E7D32),
            onBadgeColor = Color.White,
            containerColor = Color(0xFFE8F5E9),
            onContainerColor = Color(0xFF004D1A),
            icon = Icons.Rounded.ElectricCar,
            labelRes = R.string.mode_trolleybus,
        )
        TransportVisualCategory.CITY_BUS -> TransportModeStyle(
            category = category,
            badgeColor = Color(0xFF1565C0),
            onBadgeColor = Color.White,
            containerColor = Color(0xFFE3F2FD),
            onContainerColor = Color(0xFF003C8F),
            icon = Icons.Rounded.DirectionsBus,
            labelRes = R.string.mode_city_bus,
        )
        TransportVisualCategory.REGIONAL_BUS -> TransportModeStyle(
            category = category,
            badgeColor = Color(0xFF00695C),
            onBadgeColor = Color.White,
            containerColor = Color(0xFFE0F2F1),
            onContainerColor = Color(0xFF003D33),
            icon = Icons.Rounded.DirectionsBus,
            labelRes = R.string.mode_regional_bus,
        )
        TransportVisualCategory.NIGHT_LINE -> TransportModeStyle(
            category = category,
            badgeColor = Color(0xFF1A237E),
            onBadgeColor = Color(0xFFFFEE58),
            containerColor = Color(0xFFE8EAF6),
            onContainerColor = Color(0xFF1A237E),
            icon = Icons.Rounded.NightsStay,
            labelRes = R.string.mode_night_line,
        )
        TransportVisualCategory.RAIL -> TransportModeStyle(
            category = category,
            badgeColor = Color(0xFF005DAA),
            onBadgeColor = Color.White,
            containerColor = Color(0xFFE1F5FE),
            onContainerColor = Color(0xFF003870),
            icon = Icons.Rounded.Train,
            labelRes = R.string.mode_rail,
        )
        TransportVisualCategory.SUBWAY -> TransportModeStyle(
            category = category,
            badgeColor = Color(0xFF6A1B9A),
            onBadgeColor = Color.White,
            containerColor = Color(0xFFF3E5F5),
            onContainerColor = Color(0xFF38006B),
            icon = Icons.Rounded.DirectionsSubway,
            labelRes = R.string.mode_subway,
        )
        TransportVisualCategory.FERRY_OTHER -> TransportModeStyle(
            category = category,
            badgeColor = Color(0xFF0277BD),
            onBadgeColor = Color.White,
            containerColor = Color(0xFFE1F5FE),
            onContainerColor = Color(0xFF004C8C),
            icon = Icons.Rounded.DirectionsBoat,
            labelRes = R.string.mode_ferry,
        )
    }

    fun fallbackTransitIcon(): ImageVector = Icons.Rounded.DirectionsTransit

    fun parseHexColorOrNull(hex: String?): Color? {
        if (hex.isNullOrBlank()) return null
        val cleaned = hex.trim().removePrefix("#")
        if (cleaned.length != 6 && cleaned.length != 8) return null
        val parsed = cleaned.toLongOrNull(16) ?: return null
        return if (cleaned.length == 6) {
            Color((0xFF000000L or parsed).toInt())
        } else {
            Color(parsed.toInt())
        }
    }
}
