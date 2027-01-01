package dev.spojka.transit.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EntitlementPolicyTest {

    private val dayMs = 24L * 60L * 60L * 1_000L
    private val launchMs = 1_700_000_000_000L

    @Test
    fun `phase 1 without enforcement unlocks all features even after soft trial expires`() {
        val snapshot = EntitlementSnapshot(
            storedTier = EntitlementTier.FREE,
            firstLaunchEpochMs = launchMs,
            enforcementEnabled = false,
        )
        val afterMonth = launchMs + 30 * dayMs

        SpojkaPlusFeature.entries.forEach { feature ->
            assertTrue(
                "Expected $feature unlocked when enforcementEnabled=false",
                EntitlementPolicy.hasAccess(feature, snapshot, afterMonth),
            )
        }
        assertTrue(EntitlementPolicy.canAddFavorite(25, snapshot, afterMonth))
    }

    @Test
    fun `phase 2 grants full access during 14 day no-card soft trial and locks on day 15`() {
        val snapshot = EntitlementSnapshot(
            storedTier = EntitlementTier.FREE,
            firstLaunchEpochMs = launchMs,
            enforcementEnabled = true,
        )

        val day10 = launchMs + 10 * dayMs
        assertEquals(4, EntitlementPolicy.remainingSoftTrialDays(snapshot, day10))
        assertEquals(EntitlementTier.SOFT_TRIAL, EntitlementPolicy.effectiveTier(snapshot, day10))
        assertTrue(EntitlementPolicy.hasAccess(SpojkaPlusFeature.HOME_WIDGETS, snapshot, day10))
        assertTrue(EntitlementPolicy.canAddFavorite(10, snapshot, day10))

        val day14 = launchMs + 14 * dayMs
        assertEquals(0, EntitlementPolicy.remainingSoftTrialDays(snapshot, day14))
        assertEquals(EntitlementTier.FREE, EntitlementPolicy.effectiveTier(snapshot, day14))
        assertFalse(EntitlementPolicy.hasAccess(SpojkaPlusFeature.HOME_WIDGETS, snapshot, day14))
        assertTrue(EntitlementPolicy.canAddFavorite(2, snapshot, day14))
        assertFalse(EntitlementPolicy.canAddFavorite(3, snapshot, day14))
    }

    @Test
    fun `paid tiers and early supporters keep permanent access in phase 2`() {
        val afterYear = launchMs + 365 * dayMs
        listOf(
            EntitlementTier.PLUS_ANNUAL,
            EntitlementTier.PLUS_LIFETIME,
            EntitlementTier.EARLY_SUPPORTER,
        ).forEach { tier ->
            val snapshot = EntitlementSnapshot(
                storedTier = tier,
                firstLaunchEpochMs = launchMs,
                enforcementEnabled = true,
            )
            assertEquals(tier, EntitlementPolicy.effectiveTier(snapshot, afterYear))
            assertTrue(EntitlementPolicy.hasAccess(SpojkaPlusFeature.SMART_ALERTS, snapshot, afterYear))
            assertTrue(EntitlementPolicy.canAddFavorite(100, snapshot, afterYear))
        }
    }

    @Test
    fun `gentle support prompt respects store availability, search threshold, and 30 day cooldown`() {
        val now = launchMs + 20 * dayMs
        val disconnected = EntitlementSnapshot(
            firstLaunchEpochMs = launchMs,
            successfulSearchesCount = 40,
            storeConnected = false,
        )
        assertFalse(EntitlementPolicy.shouldShowGentleSupportPrompt(disconnected, now))

        val tooFewSearches = disconnected.copy(storeConnected = true, successfulSearchesCount = 24)
        assertFalse(EntitlementPolicy.shouldShowGentleSupportPrompt(tooFewSearches, now))

        val ready = disconnected.copy(storeConnected = true, successfulSearchesCount = 25)
        assertTrue(EntitlementPolicy.shouldShowGentleSupportPrompt(ready, now))

        val recentlyDismissed = ready.copy(supportPromptLastDismissedMs = now - 10 * dayMs)
        assertFalse(EntitlementPolicy.shouldShowGentleSupportPrompt(recentlyDismissed, now))

        val cooldownElapsed = ready.copy(supportPromptLastDismissedMs = now - 31 * dayMs)
        assertTrue(EntitlementPolicy.shouldShowGentleSupportPrompt(cooldownElapsed, now))

        val alreadySupporter = ready.copy(storedTier = EntitlementTier.EARLY_SUPPORTER)
        assertFalse(EntitlementPolicy.shouldShowGentleSupportPrompt(alreadySupporter, now))
    }

    @Test
    fun `freemium product catalog returns localized EUR and CZK prices`() {
        assertEquals("1,99 €", SpojkaPlusProduct.ANNUAL_SUBSCRIPTION.fallbackDisplayPrice("sk"))
        assertEquals("49 Kč", SpojkaPlusProduct.ANNUAL_SUBSCRIPTION.fallbackDisplayPrice("cs"))
        assertEquals("6,99 €", SpojkaPlusProduct.LIFETIME_UNLOCK.fallbackDisplayPrice("sk"))
        assertEquals("169 Kč", SpojkaPlusProduct.LIFETIME_UNLOCK.fallbackDisplayPrice("cs"))
        assertEquals("2,99 €", SpojkaPlusProduct.SUPPORTER_COFFEE.fallbackDisplayPrice("sk"))
        assertEquals("69 Kč", SpojkaPlusProduct.SUPPORTER_COFFEE.fallbackDisplayPrice("cs"))
    }
}
