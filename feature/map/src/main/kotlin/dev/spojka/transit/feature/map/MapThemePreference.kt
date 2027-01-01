package dev.spojka.transit.feature.map

import android.content.Context
import androidx.core.content.edit

enum class MapThemeOverride {
    AUTO,
    LIGHT,
    DARK,
}

/**
 * Persisted 1-tap Light/Dark basemap override for `TransitMapScreen`.
 * Defaults to [MapThemeOverride.AUTO] (follows the app theme).
 */
object MapThemePreference {
    private const val PREFS_NAME = "spojka_map_prefs"
    private const val KEY_MAP_THEME = "map_theme_override"

    fun parse(raw: String?): MapThemeOverride =
        MapThemeOverride.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
            ?: MapThemeOverride.AUTO

    fun resolveIsDark(override: MapThemeOverride, isDarkAppTheme: Boolean): Boolean = when (override) {
        MapThemeOverride.AUTO -> isDarkAppTheme
        MapThemeOverride.LIGHT -> false
        MapThemeOverride.DARK -> true
    }

    fun toggle(currentOverride: MapThemeOverride, isDarkAppTheme: Boolean): MapThemeOverride {
        val nextIsDark = !resolveIsDark(currentOverride, isDarkAppTheme)
        return when {
            nextIsDark == isDarkAppTheme -> MapThemeOverride.AUTO
            nextIsDark -> MapThemeOverride.DARK
            else -> MapThemeOverride.LIGHT
        }
    }

    fun read(context: Context): MapThemeOverride {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return parse(prefs.getString(KEY_MAP_THEME, null))
    }

    fun save(context: Context, value: MapThemeOverride) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit { putString(KEY_MAP_THEME, value.name) }
    }
}
