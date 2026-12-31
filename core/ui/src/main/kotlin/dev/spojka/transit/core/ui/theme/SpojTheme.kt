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
    primary = Color(0xFF0A4EC2),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD3E3FD),
    onPrimaryContainer = Color(0xFF041E49),
    secondary = Color(0xFF006158),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFBCECE3),
    onSecondaryContainer = Color(0xFF00201C),
    tertiary = Color(0xFF9A3412),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFDBC8),
    onTertiaryContainer = Color(0xFF331200),
    background = Color(0xFFF3F5F9),
    onBackground = Color(0xFF14171D),
    surface = Color(0xFFF3F5F9),
    onSurface = Color(0xFF14171D),
    surfaceVariant = Color(0xFFE3E8F0),
    onSurfaceVariant = Color(0xFF3B4049),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFD9DEE8),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFEEF1F6),
    surfaceContainerHigh = Color(0xFFE5E9F0),
    surfaceContainerHighest = Color(0xFFDCE1EA),
    outline = Color(0xFF5E6472),
    outlineVariant = Color(0xFFC5CDD9),
    error = Color(0xFFB71C1C),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
)

internal val SpojDarkColorScheme = darkColorScheme(
    primary = Color(0xFFA8C7FA),
    onPrimary = Color(0xFF062E6F),
    primaryContainer = Color(0xFF0842A0),
    onPrimaryContainer = Color(0xFFD3E3FD),
    secondary = Color(0xFF80D5C8),
    onSecondary = Color(0xFF003731),
    secondaryContainer = Color(0xFF005048),
    onSecondaryContainer = Color(0xFFBCECE3),
    tertiary = Color(0xFFFFB68D),
    onTertiary = Color(0xFF542100),
    tertiaryContainer = Color(0xFF773100),
    onTertiaryContainer = Color(0xFFFFDBC8),
    background = Color(0xFF0E1116),
    onBackground = Color(0xFFE8ECF4),
    surface = Color(0xFF0E1116),
    onSurface = Color(0xFFE8ECF4),
    surfaceVariant = Color(0xFF252B36),
    onSurfaceVariant = Color(0xFFCBD2DF),
    surfaceBright = Color(0xFF343B48),
    surfaceDim = Color(0xFF0A0D11),
    surfaceContainerLowest = Color(0xFF0A0D11),
    surfaceContainerLow = Color(0xFF171B22),
    surfaceContainer = Color(0xFF1E232C),
    surfaceContainerHigh = Color(0xFF262C37),
    surfaceContainerHighest = Color(0xFF303744),
    outline = Color(0xFF8C95A6),
    outlineVariant = Color(0xFF343C4B),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
)

internal val SpojAmoledColorScheme = SpojDarkColorScheme.copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceBright = Color(0xFF2D3340),
    surfaceDim = Color.Black,
    surfaceContainerLowest = Color(0xFF090B0F),
    surfaceContainerLow = Color(0xFF12151B),
    surfaceContainer = Color(0xFF1A1E26),
    surfaceContainerHigh = Color(0xFF232833),
    surfaceContainerHighest = Color(0xFF2D3340),
    outlineVariant = Color(0xFF2E3543),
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
    dynamicColor: Boolean = true,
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
