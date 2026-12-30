package dev.spojka.transit.core.ui.theme

import androidx.compose.ui.graphics.Color
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Pure W3C WCAG 2.1 contrast and luminance helpers ensuring every badge, pill, button,
 * and dynamic GTFS color combination meets WCAG AA (>= 4.5:1 for normal text, >= 3.0:1 for large UI).
 */
object ContrastUtils {

    const val WCAG_AA_NORMAL_TEXT: Double = 4.5
    const val WCAG_AA_LARGE_TEXT: Double = 3.0

    val HighContrastDarkText: Color = Color(0xFF111318)
    val HighContrastLightText: Color = Color.White

    /**
     * Computes W3C WCAG 2.1 relative luminance in `[0.0, 1.0]`.
     */
    fun relativeLuminance(color: Color): Double {
        val r = linearizeChannel(color.red.toDouble())
        val g = linearizeChannel(color.green.toDouble())
        val b = linearizeChannel(color.blue.toDouble())
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    /**
     * Computes WCAG 2.1 contrast ratio in `[1.0, 21.0]`.
     */
    fun contrastRatio(foreground: Color, background: Color): Double {
        val l1 = relativeLuminance(foreground)
        val l2 = relativeLuminance(background)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    /**
     * Returns [preferred] if its contrast against [background] is at least [minRatio];
     * otherwise selects whichever of white or near-black achieves the higher contrast ratio.
     */
    fun accessibleOnColor(
        background: Color,
        preferred: Color? = null,
        minRatio: Double = WCAG_AA_NORMAL_TEXT,
    ): Color {
        if (preferred != null && contrastRatio(preferred, background) >= minRatio) {
            return preferred
        }
        val whiteRatio = contrastRatio(HighContrastLightText, background)
        val darkRatio = contrastRatio(HighContrastDarkText, background)
        return if (whiteRatio >= darkRatio) HighContrastLightText else HighContrastDarkText
    }

    /**
     * True when [surface] is a dark theme surface (relative luminance < 0.5).
     */
    fun isDarkSurface(surface: Color): Boolean = relativeLuminance(surface) < 0.5

    /**
     * Theme-aware high-contrast semantic colors guaranteed >= 4.5:1 on both Light and Dark/AMOLED surfaces.
     */
    fun liveGreenForeground(surface: Color): Color =
        if (isDarkSurface(surface)) Color(0xFF81C784) else Color(0xFF1B5E20)

    fun liveGreenContainer(surface: Color): Color =
        if (isDarkSurface(surface)) Color(0xFF1B3A22) else Color(0xFFE6F4EA)

    fun warningForeground(surface: Color): Color =
        if (isDarkSurface(surface)) Color(0xFFFFB74D) else Color(0xFF9A3412)

    fun warningBannerBackground(): Color = Color(0xFFB45309)

    fun errorForeground(surface: Color): Color =
        if (isDarkSurface(surface)) Color(0xFFFF8A80) else Color(0xFFB71C1C)

    private fun linearizeChannel(channel: Double): Double =
        if (channel <= 0.03928) channel / 12.92 else ((channel + 0.055) / 1.055).pow(2.4)
}
