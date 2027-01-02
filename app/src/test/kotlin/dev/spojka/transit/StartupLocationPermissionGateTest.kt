package dev.spojka.transit

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartupLocationPermissionGateTest {

    private class FakeFlagStore : PermissionFlagStore {
        private val flags = mutableMapOf<String, Boolean>()
        override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
            flags[key] ?: defaultValue

        override fun putBoolean(key: String, value: Boolean) {
            flags[key] = value
        }
    }

    @Test
    fun `requests location permission once on first launch and never nags on subsequent launches`() {
        val gate = StartupLocationPermissionGate(FakeFlagStore())

        assertFalse(gate.hasPromptedLocationOnStartup)
        assertTrue(gate.shouldRequestOnStartup(hasLocationPermission = false))
        assertTrue(gate.hasPromptedLocationOnStartup)

        // Subsequent launch after user denied -> must NOT prompt again
        assertFalse(gate.shouldRequestOnStartup(hasLocationPermission = false))
        assertFalse(gate.shouldRequestOnStartup(hasLocationPermission = false))
    }

    @Test
    fun `does not prompt when location permission is already granted`() {
        val gate = StartupLocationPermissionGate(FakeFlagStore())

        assertFalse(gate.shouldRequestOnStartup(hasLocationPermission = true))
        assertFalse(gate.hasPromptedLocationOnStartup)
    }
}
