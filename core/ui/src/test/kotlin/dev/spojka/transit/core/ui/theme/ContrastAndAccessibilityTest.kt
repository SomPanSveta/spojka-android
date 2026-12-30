package dev.spojka.transit.core.ui.theme

import androidx.compose.ui.graphics.Color
import dev.spojka.transit.core.model.RouteType
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Automated WCAG 2.1 AA contrast verification across all Spoj Light, Dark, and AMOLED
 * color tokens, transport line badges, custom GTFS hex colors, and live/delay semantic badges.
 */
class ContrastAndAccessibilityTest {

    @Test
    fun `light dark and amoled themes meet WCAG AA contrast for all text and UI pairs`() {
        val schemes = listOf(
            "Light" to SpojLightColorScheme,
            "Dark" to SpojDarkColorScheme,
            "AMOLED" to SpojAmoledColorScheme,
        )

        for ((name, s) in schemes) {
            assertContrast("$name onBackground/background", s.onBackground, s.background, 4.5)
            assertContrast("$name onSurface/surface", s.onSurface, s.surface, 4.5)
            assertContrast("$name onSurfaceVariant/surface", s.onSurfaceVariant, s.surface, 4.5)
            assertContrast("$name onSurfaceVariant/surfaceVariant", s.onSurfaceVariant, s.surfaceVariant, 4.5)
            assertContrast("$name primary/surface", s.primary, s.surface, 4.5)
            assertContrast("$name onPrimary/primary", s.onPrimary, s.primary, 4.5)
            assertContrast("$name onPrimaryContainer/primaryContainer", s.onPrimaryContainer, s.primaryContainer, 4.5)
            assertContrast("$name onSecondary/secondary", s.onSecondary, s.secondary, 4.5)
            assertContrast("$name onSecondaryContainer/secondaryContainer", s.onSecondaryContainer, s.secondaryContainer, 4.5)
            assertContrast("$name onTertiaryContainer/tertiaryContainer", s.onTertiaryContainer, s.tertiaryContainer, 4.5)
            assertContrast("$name onError/error", s.onError, s.error, 4.5)
            assertContrast("$name onErrorContainer/errorContainer", s.onErrorContainer, s.errorContainer, 4.5)
            assertContrast("$name outline/surface (UI component >= 3.0)", s.outline, s.surface, 3.0)

            // Semantic live / warning / error colors on both light and dark surfaces
            assertContrast(
                "$name liveGreenForeground/liveGreenContainer",
                ContrastUtils.liveGreenForeground(s.surface),
                ContrastUtils.liveGreenContainer(s.surface),
                4.5,
            )
            assertContrast(
                "$name liveGreenForeground/surface",
                ContrastUtils.liveGreenForeground(s.surface),
                s.surface,
                4.5,
            )
            assertContrast(
                "$name warningForeground/surface",
                ContrastUtils.warningForeground(s.surface),
                s.surface,
                4.5,
            )
            assertContrast(
                "$name errorForeground/surface",
                ContrastUtils.errorForeground(s.surface),
                s.surface,
                4.5,
            )
        }
    }

    @Test
    fun `all transport categories and arbitrary GTFS hex colors pass WCAG AA 4_5 contrast`() {
        for (cat in TransportVisualCategory.entries) {
            val style = TransportModeStyles.baseStyleFor(cat)
            assertContrast("${cat.name} badge", style.onBadgeColor, style.badgeColor, 4.5)
            assertContrast("${cat.name} container", style.onContainerColor, style.containerColor, 4.5)
        }

        // Stress-test tricky GTFS colors (bright yellow, cyan, orange, lime, white, black)
        // including intentionally bad GTFS route_text_color pairs (e.g., white on yellow)
        val trickyCases = listOf(
            "FFD600" to "FFFFFF", // Bright yellow with bad white text -> must flip to dark
            "FF9800" to "FFFFFF", // Orange with bad white text -> must flip to dark
            "00BCD4" to "FFFFFF", // Cyan -> must flip to dark
            "8BC34A" to null,     // Light green -> must pick dark
            "0B57D0" to "000000", // Deep blue with bad black text -> must flip to white
            "FFFFFF" to "EEEEEE", // White with low-contrast gray -> must flip to dark
            "111111" to "333333", // Near-black with dark gray -> must flip to white
        )
        for ((bgHex, fgHex) in trickyCases) {
            val resolved = TransportModeStyles.resolve(
                routeType = RouteType.TRAM,
                routeShortName = "1",
                routeColorHex = bgHex,
                routeTextColorHex = fgHex,
            )
            assertContrast("GTFS #$bgHex (pref #$fgHex)", resolved.onBadgeColor, resolved.badgeColor, 4.5)
        }
    }

    @Test
    fun `delay badges and warning banners pass WCAG AA 4_5 contrast`() {
        assertContrast("Delay late", Color.White, Color(0xFFC62828), 4.5)
        assertContrast("Delay on-time", Color.White, Color(0xFF1B5E20), 4.5)
        assertContrast("Delay early", Color.White, Color(0xFF0D47A1), 4.5)
        assertContrast("Tight transfer warning banner", Color.White, ContrastUtils.warningBannerBackground(), 4.5)
    }

    private fun assertContrast(label: String, fg: Color, bg: Color, minRatio: Double) {
        val ratio = ContrastUtils.contrastRatio(fg, bg)
        assertTrue(
            "Contrast failure for $label: ratio=${"%.2f".format(ratio)} < $minRatio",
            ratio >= minRatio,
        )
    }
}
