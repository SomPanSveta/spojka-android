package dev.spojka.transit.core.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

enum class SpojThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
    AMOLED;

    companion object {
        fun fromStored(value: String?): SpojThemeMode =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: SYSTEM
    }
}

internal val SpojLightColorScheme = lightColorScheme(
    primary = Color(0xFF1D4ED8),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF1E3A8A),
    secondary = Color(0xFF0369A1),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0F2FE),
    onSecondaryContainer = Color(0xFF0C4A6E),
    tertiary = Color(0xFF075985),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE0F2FE),
    onTertiaryContainer = Color(0xFF082F49),
    background = Color(0xFFF3F6FB),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFF3F6FB),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFE2E8F0),
    onSurfaceVariant = Color(0xFF334155),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFD8E1EE),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFEFF4FC),
    surfaceContainerHigh = Color(0xFFE5ECF7),
    surfaceContainerHighest = Color(0xFFDCE5F4),
    outline = Color(0xFF526075),
    outlineVariant = Color(0xFFCBD5E1),
    error = Color(0xFFB91C1C),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D),
)

internal val SpojDarkColorScheme = darkColorScheme(
    primary = Color(0xFF60A5FA),
    onPrimary = Color(0xFF071B3D),
    primaryContainer = Color(0xFF1E3A8A),
    onPrimaryContainer = Color(0xFFDBEAFE),
    secondary = Color(0xFF38BDF8),
    onSecondary = Color(0xFF082F49),
    secondaryContainer = Color(0xFF0C4A6E),
    onSecondaryContainer = Color(0xFFE0F2FE),
    tertiary = Color(0xFF7DD3FC),
    onTertiary = Color(0xFF082F49),
    tertiaryContainer = Color(0xFF075985),
    onTertiaryContainer = Color(0xFFE0F2FE),
    background = Color(0xFF0B1120),
    onBackground = Color(0xFFF8FAFC),
    surface = Color(0xFF0B1120),
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = Color(0xFF1E293B),
    onSurfaceVariant = Color(0xFFB6C4D8),
    surfaceBright = Color(0xFF283548),
    surfaceDim = Color(0xFF070B14),
    surfaceContainerLowest = Color(0xFF070B14),
    surfaceContainerLow = Color(0xFF131C31),
    surfaceContainer = Color(0xFF1C2842),
    surfaceContainerHigh = Color(0xFF24324F),
    surfaceContainerHighest = Color(0xFF2E3E5E),
    outline = Color(0xFF8C9BB5),
    outlineVariant = Color(0xFF2B3954),
    error = Color(0xFFFCA5A5),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFEE2E2),
)

internal val SpojAmoledColorScheme = SpojDarkColorScheme.copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceBright = Color(0xFF222E44),
    surfaceDim = Color.Black,
    surfaceContainerLowest = Color(0xFF050810),
    surfaceContainerLow = Color(0xFF0F1626),
    surfaceContainer = Color(0xFF172136),
    surfaceContainerHigh = Color(0xFF202D47),
    surfaceContainerHighest = Color(0xFF293957),
    outlineVariant = Color(0xFF24324D),
)

private fun ColorScheme.withSpojTonalSurfaces(
    useDark: Boolean,
    useAmoled: Boolean,
): ColorScheme = when {
    useAmoled -> copy(
        background = SpojAmoledColorScheme.background,
        surface = SpojAmoledColorScheme.surface,
        surfaceBright = SpojAmoledColorScheme.surfaceBright,
        surfaceDim = SpojAmoledColorScheme.surfaceDim,
        surfaceContainerLowest = SpojAmoledColorScheme.surfaceContainerLowest,
        surfaceContainerLow = SpojAmoledColorScheme.surfaceContainerLow,
        surfaceContainer = SpojAmoledColorScheme.surfaceContainer,
        surfaceContainerHigh = SpojAmoledColorScheme.surfaceContainerHigh,
        surfaceContainerHighest = SpojAmoledColorScheme.surfaceContainerHighest,
        outlineVariant = SpojAmoledColorScheme.outlineVariant,
    )
    useDark -> copy(
        background = SpojDarkColorScheme.background,
        surface = SpojDarkColorScheme.surface,
        surfaceVariant = SpojDarkColorScheme.surfaceVariant,
        surfaceBright = SpojDarkColorScheme.surfaceBright,
        surfaceDim = SpojDarkColorScheme.surfaceDim,
        surfaceContainerLowest = SpojDarkColorScheme.surfaceContainerLowest,
        surfaceContainerLow = SpojDarkColorScheme.surfaceContainerLow,
        surfaceContainer = SpojDarkColorScheme.surfaceContainer,
        surfaceContainerHigh = SpojDarkColorScheme.surfaceContainerHigh,
        surfaceContainerHighest = SpojDarkColorScheme.surfaceContainerHighest,
        outlineVariant = SpojDarkColorScheme.outlineVariant,
    )
    else -> copy(
        background = SpojLightColorScheme.background,
        surface = SpojLightColorScheme.surface,
        surfaceVariant = SpojLightColorScheme.surfaceVariant,
        surfaceBright = SpojLightColorScheme.surfaceBright,
        surfaceDim = SpojLightColorScheme.surfaceDim,
        surfaceContainerLowest = SpojLightColorScheme.surfaceContainerLowest,
        surfaceContainerLow = SpojLightColorScheme.surfaceContainerLow,
        surfaceContainer = SpojLightColorScheme.surfaceContainer,
        surfaceContainerHigh = SpojLightColorScheme.surfaceContainerHigh,
        surfaceContainerHighest = SpojLightColorScheme.surfaceContainerHighest,
        outlineVariant = SpojLightColorScheme.outlineVariant,
    )
}

val SpojTypography = Typography(
    headlineSmall = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = "tnum",
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = "tnum",
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = "tnum",
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontFeatureSettings = "tnum",
    ),
    labelLarge = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = "tnum",
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = "tnum",
    ),
)

@Composable
fun SpojTheme(
    themeMode: SpojThemeMode = SpojThemeMode.SYSTEM,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        SpojThemeMode.SYSTEM -> systemDark
        SpojThemeMode.LIGHT -> false
        SpojThemeMode.DARK, SpojThemeMode.AMOLED -> true
    }
    val useAmoled = themeMode == SpojThemeMode.AMOLED

    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val dynamicBase = if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            dynamicBase.withSpojTonalSurfaces(useDark = useDark, useAmoled = useAmoled)
        }
        useAmoled -> SpojAmoledColorScheme
        useDark -> SpojDarkColorScheme
        else -> SpojLightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = SpojTypography,
        content = content,
    )
}
