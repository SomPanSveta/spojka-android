package dev.spojka.transit.billing

import android.content.Context
import androidx.core.content.edit
import dev.spojka.transit.core.model.EntitlementTier

/**
 * Local persistence for Spojka+ entitlement cache, first-launch timestamp (for the 14-day
 * no-card soft trial), successful search counter, and gentle support prompt cooldown.
 */
interface EntitlementPreferences {
    fun getOrInitFirstLaunchEpochMs(nowMs: Long): Long
    fun getStoredTier(): EntitlementTier
    fun setStoredTier(tier: EntitlementTier)
    fun getSuccessfulSearchesCount(): Int
    fun incrementSuccessfulSearchesCount(): Int
    fun getSupportPromptLastDismissedMs(): Long
    fun setSupportPromptLastDismissedMs(epochMs: Long)
}

class SharedPreferencesEntitlementPreferences(
    context: Context,
) : EntitlementPreferences {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun getOrInitFirstLaunchEpochMs(nowMs: Long): Long {
        val existing = prefs.getLong(KEY_FIRST_LAUNCH_MS, 0L)
        if (existing > 0L) return existing
        prefs.edit { putLong(KEY_FIRST_LAUNCH_MS, nowMs) }
        return nowMs
    }

    override fun getStoredTier(): EntitlementTier =
        EntitlementTier.fromStorageKey(prefs.getString(KEY_STORED_TIER, null))

    override fun setStoredTier(tier: EntitlementTier) {
        prefs.edit { putString(KEY_STORED_TIER, tier.storageKey) }
    }

    override fun getSuccessfulSearchesCount(): Int =
        prefs.getInt(KEY_SUCCESSFUL_SEARCHES, 0)

    override fun incrementSuccessfulSearchesCount(): Int {
        val next = getSuccessfulSearchesCount() + 1
        prefs.edit { putInt(KEY_SUCCESSFUL_SEARCHES, next) }
        return next
    }

    override fun getSupportPromptLastDismissedMs(): Long =
        prefs.getLong(KEY_PROMPT_DISMISSED_MS, 0L)

    override fun setSupportPromptLastDismissedMs(epochMs: Long) {
        prefs.edit { putLong(KEY_PROMPT_DISMISSED_MS, epochMs) }
    }

    companion object {
        private const val PREFS_NAME = "spojka_entitlements"
        private const val KEY_FIRST_LAUNCH_MS = "first_launch_epoch_ms"
        private const val KEY_STORED_TIER = "stored_tier"
        private const val KEY_SUCCESSFUL_SEARCHES = "successful_searches_count"
        private const val KEY_PROMPT_DISMISSED_MS = "support_prompt_last_dismissed_ms"
    }
}
