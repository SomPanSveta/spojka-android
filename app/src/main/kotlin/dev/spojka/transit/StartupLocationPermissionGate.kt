package dev.spojka.transit

import android.content.Context
import android.content.SharedPreferences

interface PermissionFlagStore {
    fun getBoolean(key: String, defaultValue: Boolean): Boolean
    fun putBoolean(key: String, value: Boolean)
}

private class SharedPrefsPermissionFlagStore(
    private val prefs: SharedPreferences,
) : PermissionFlagStore {
    override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
        prefs.getBoolean(key, defaultValue)

    override fun putBoolean(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
    }
}

/**
 * Ensures Spojka asks for location permission at most once on cold app startup so users who
 * decline are never nagged on subsequent launches. Explicit user-triggered GPS actions still
 * request permission normally.
 */
class StartupLocationPermissionGate(
    private val store: PermissionFlagStore,
) {
    constructor(context: Context) : this(
        SharedPrefsPermissionFlagStore(
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
        ),
    )

    val hasPromptedLocationOnStartup: Boolean
        get() = store.getBoolean(KEY_HAS_PROMPTED_LOCATION_STARTUP, false)

    fun shouldRequestOnStartup(hasLocationPermission: Boolean): Boolean {
        if (hasLocationPermission) return false
        if (hasPromptedLocationOnStartup) return false
        store.putBoolean(KEY_HAS_PROMPTED_LOCATION_STARTUP, true)
        return true
    }

    companion object {
        const val PREFS_NAME = "spojka_permissions"
        const val KEY_HAS_PROMPTED_LOCATION_STARTUP = "has_prompted_location_startup"
    }
}
