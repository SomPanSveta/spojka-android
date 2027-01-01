package dev.spojka.transit.core.model

import kotlinx.coroutines.flow.StateFlow

/**
 * Power-user features planned for the optional **Spojka+** tier (Phase 2).
 *
 * Core transit functionality (offline connection search, departures, live vehicle map,
 * Home/Work shortcuts, and up to [EntitlementPolicy.FREE_FAVORITES_LIMIT] favorite stops)
 * remains free and ad-free forever.
 */
enum class SpojkaPlusFeature {
    HOME_WIDGETS,
    SMART_ALERTS,
    UNLIMITED_FAVORITES,
    CUSTOM_APPEARANCE,
}

/**
 * Google Play Billing product catalog IDs prepared for Play Console setup.
 */
enum class SpojkaPlusProduct(
    val playProductId: String,
    val isSubscription: Boolean,
    val fallbackDisplayPriceEur: String,
    val fallbackDisplayPriceCzk: String,
) {
    ANNUAL_SUBSCRIPTION(
        playProductId = "spojka_plus_yearly",
        isSubscription = true,
        fallbackDisplayPriceEur = "1,99 €",
        fallbackDisplayPriceCzk = "49 Kč",
    ),
    LIFETIME_UNLOCK(
        playProductId = "spojka_plus_lifetime",
        isSubscription = false,
        fallbackDisplayPriceEur = "6,99 €",
        fallbackDisplayPriceCzk = "169 Kč",
    ),
    SUPPORTER_COFFEE(
        playProductId = "spojka_supporter_coffee",
        isSubscription = false,
        fallbackDisplayPriceEur = "2,99 €",
        fallbackDisplayPriceCzk = "69 Kč",
    );

    fun fallbackDisplayPrice(languageTag: String): String =
        if (languageTag.lowercase().startsWith("cs")) fallbackDisplayPriceCzk else fallbackDisplayPriceEur
}

/**
 * Current user entitlement tier.
 *
 * [EARLY_SUPPORTER] guarantees that users who voluntarily support Spojka during Phase 1
 * automatically retain full Spojka+ access forever once Phase 2 launches.
 */
enum class EntitlementTier(val storageKey: String) {
    FREE("free"),
    SOFT_TRIAL("soft_trial"),
    PLUS_ANNUAL("plus_annual"),
    PLUS_LIFETIME("plus_lifetime"),
    EARLY_SUPPORTER("early_supporter");

    val hasPaidPlusAccess: Boolean
        get() = this == PLUS_ANNUAL || this == PLUS_LIFETIME || this == EARLY_SUPPORTER

    companion object {
        fun fromStorageKey(key: String?): EntitlementTier =
            entries.firstOrNull { it.storageKey == key } ?: FREE
    }
}

/**
 * Immutable snapshot of the user's monetization & soft-trial state.
 */
data class EntitlementSnapshot(
    val storedTier: EntitlementTier = EntitlementTier.FREE,
    val firstLaunchEpochMs: Long = 0L,
    val successfulSearchesCount: Int = 0,
    val supportPromptLastDismissedMs: Long = 0L,
    /**
     * When `false` (Phase 1 default), all features remain 100% unlocked for everyone while
     * still recording first-launch timestamp, search count, and early-supporter status.
     * Flip to `true` when ready to activate Phase 2 (Spojka+ freemium).
     */
    val enforcementEnabled: Boolean = false,
    /**
     * `true` once Google Play Billing is connected and products are live in Play Console.
     */
    val storeConnected: Boolean = false,
)

/**
 * Pure, deterministic policy governing the 14-day no-card soft trial, Phase 1/Phase 2 feature
 * gating, favorite limits, and the non-intrusive support prompt cooldown.
 */
object EntitlementPolicy {
    const val SOFT_TRIAL_DAYS: Int = 14
    const val FREE_FAVORITES_LIMIT: Int = 3
    const val GENTLE_PROMPT_MIN_SEARCHES: Int = 25
    const val GENTLE_PROMPT_COOLDOWN_DAYS: Int = 30

    private const val DAY_MS: Long = 24L * 60L * 60L * 1_000L

    fun effectiveTier(snapshot: EntitlementSnapshot, nowMs: Long): EntitlementTier {
        if (snapshot.storedTier.hasPaidPlusAccess) return snapshot.storedTier
        if (remainingSoftTrialDays(snapshot, nowMs) > 0) return EntitlementTier.SOFT_TRIAL
        return EntitlementTier.FREE
    }

    fun remainingSoftTrialDays(snapshot: EntitlementSnapshot, nowMs: Long): Int {
        if (snapshot.storedTier.hasPaidPlusAccess) return 0
        if (snapshot.firstLaunchEpochMs <= 0L) return SOFT_TRIAL_DAYS
        val elapsedMs = (nowMs - snapshot.firstLaunchEpochMs).coerceAtLeast(0L)
        val elapsedDays = (elapsedMs / DAY_MS).toInt()
        return (SOFT_TRIAL_DAYS - elapsedDays).coerceAtLeast(0)
    }

    fun hasAccess(
        feature: SpojkaPlusFeature,
        snapshot: EntitlementSnapshot,
        nowMs: Long,
    ): Boolean {
        if (!snapshot.enforcementEnabled) return true
        return when (effectiveTier(snapshot, nowMs)) {
            EntitlementTier.PLUS_ANNUAL,
            EntitlementTier.PLUS_LIFETIME,
            EntitlementTier.EARLY_SUPPORTER,
            EntitlementTier.SOFT_TRIAL,
            -> true
            EntitlementTier.FREE -> false
        }
    }

    fun canAddFavorite(
        currentFavoriteCount: Int,
        snapshot: EntitlementSnapshot,
        nowMs: Long,
    ): Boolean {
        if (hasAccess(SpojkaPlusFeature.UNLIMITED_FAVORITES, snapshot, nowMs)) return true
        return currentFavoriteCount < FREE_FAVORITES_LIMIT
    }

    fun shouldShowGentleSupportPrompt(
        snapshot: EntitlementSnapshot,
        nowMs: Long,
    ): Boolean {
        if (!snapshot.storeConnected) return false
        if (snapshot.storedTier.hasPaidPlusAccess) return false
        if (snapshot.successfulSearchesCount < GENTLE_PROMPT_MIN_SEARCHES) return false
        if (snapshot.supportPromptLastDismissedMs > 0L) {
            val cooldownMs = GENTLE_PROMPT_COOLDOWN_DAYS * DAY_MS
            if ((nowMs - snapshot.supportPromptLastDismissedMs) < cooldownMs) return false
        }
        return true
    }
}

/**
 * Cross-module contract injectable into any feature module (`:feature:search`, `:feature:widget`,
 * `:feature:map`, `:feature:departures`) to check Spojka+ access without depending on Billing SDK.
 */
interface EntitlementChecker {
    val snapshot: StateFlow<EntitlementSnapshot>
    fun hasAccess(feature: SpojkaPlusFeature): Boolean
    fun recordSuccessfulSearch()
}
