package dev.spojka.transit.core.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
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
    background = Color(0xFFEEF2F7),
    onBackground = Color(0xFF14171D),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF14171D),
    surfaceVariant = Color(0xFFE1E7F0),
    onSurfaceVariant = Color(0xFF3B4049),
    outline = Color(0xFF5E6472),
    outlineVariant = Color(0xFFC3CBD7),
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
    background = Color(0xFF0E1117),
    onBackground = Color(0xFFE8ECF4),
    surface = Color(0xFF171C26),
    onSurface = Color(0xFFE8ECF4),
    surfaceVariant = Color(0xFF252B36),
    onSurfaceVariant = Color(0xFFCBD2DF),
    outline = Color(0xFF8C95A6),
    outlineVariant = Color(0xFF363E4E),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
)

internal val SpojAmoledColorScheme = SpojDarkColorScheme.copy(
    background = Color.Black,
    surface = Color(0xFF0D1016),
    outlineVariant = Color(0xFF333B4A),
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0A0A0A),
    surfaceContainer = Color(0xFF121212),
    surfaceContainerHigh = Color(0xFF1A1A1A),
    surfaceContainerHighest = Color(0xFF242424),
)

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
    val baseScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        useAmoled -> SpojAmoledColorScheme
        useDark -> SpojDarkColorScheme
        else -> SpojLightColorScheme
    }

    val colorScheme = if (useAmoled) {
        baseScheme.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF0A0A0A),
            surfaceContainer = Color(0xFF121212),
            surfaceContainerHigh = Color(0xFF1A1A1A),
            surfaceContainerHighest = Color(0xFF242424),
        )
    } else {
        baseScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = SpojTypography,
        content = content,
    )
}
