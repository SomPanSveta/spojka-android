package dev.spojka.transit.billing

import dev.spojka.transit.core.model.EntitlementTier
import dev.spojka.transit.core.model.SpojkaPlusFeature
import dev.spojka.transit.core.model.SpojkaPlusProduct
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpojkaPlusControllerTest {

    private class FakeEntitlementPreferences(
        var firstLaunch: Long = 0L,
        var tier: EntitlementTier = EntitlementTier.FREE,
        var searches: Int = 0,
        var dismissedAt: Long = 0L,
    ) : EntitlementPreferences {
        override fun getOrInitFirstLaunchEpochMs(nowMs: Long): Long {
            if (firstLaunch <= 0L) firstLaunch = nowMs
            return firstLaunch
        }

        override fun getStoredTier(): EntitlementTier = tier
        override fun setStoredTier(tier: EntitlementTier) {
            this.tier = tier
        }

        override fun getSuccessfulSearchesCount(): Int = searches
        override fun incrementSuccessfulSearchesCount(): Int = ++searches
        override fun getSupportPromptLastDismissedMs(): Long = dismissedAt
        override fun setSupportPromptLastDismissedMs(epochMs: Long) {
            dismissedAt = epochMs
        }
    }

    private class FakeLiveBillingGateway(
        private val purchaseResult: PurchaseOutcome = PurchaseOutcome.Success(EntitlementTier.PLUS_ANNUAL),
        private val restoredTier: EntitlementTier? = null,
    ) : BillingGateway {
        override val isStoreAvailable: Boolean = true

        override suspend fun queryOffers(): List<StoreProductOffer> =
            SpojkaPlusProduct.entries.map {
                StoreProductOffer(it, it.fallbackDisplayPriceEur, isAvailable = true)
            }

        override suspend fun restorePurchases(): EntitlementTier? = restoredTier
        override suspend fun launchPurchase(product: SpojkaPlusProduct): PurchaseOutcome = purchaseResult
    }

    @Test
    fun `prelaunch gateway keeps all features unlocked and marks store unavailable`() = runBlocking {
        val prefs = FakeEntitlementPreferences()
        val controller = SpojkaPlusController(
            billingGateway = PreLaunchBillingGateway(),
            preferences = prefs,
            enforcementEnabled = false,
            uiEnabled = true,
            clockMs = { 1_700_000_000_000L },
            scope = CoroutineScope(Dispatchers.Unconfined),
        )

        assertFalse(controller.uiState.value.isStoreAvailable)
        assertTrue(controller.hasAccess(SpojkaPlusFeature.HOME_WIDGETS))

        controller.openSheet()
        yield()
        assertTrue(controller.uiState.value.isSheetVisible)
        assertEquals(3, controller.uiState.value.offers.size)
        assertTrue(controller.uiState.value.offers.none { it.isAvailable })

        controller.purchase(SpojkaPlusProduct.ANNUAL_SUBSCRIPTION)
        yield()
        assertEquals(PurchaseOutcome.StoreUnavailable, controller.uiState.value.lastOutcome)
    }

    @Test
    fun `successful purchase persists entitlement tier and unlocks phase 2 features`() = runBlocking {
        val prefs = FakeEntitlementPreferences(firstLaunch = 1_000L)
        val afterTrialMs = 1_000L + 30L * 24L * 60L * 60L * 1_000L
        val controller = SpojkaPlusController(
            billingGateway = FakeLiveBillingGateway(
                purchaseResult = PurchaseOutcome.Success(EntitlementTier.PLUS_LIFETIME),
            ),
            preferences = prefs,
            enforcementEnabled = true,
            clockMs = { afterTrialMs },
            scope = CoroutineScope(Dispatchers.Unconfined),
        )

        assertFalse(controller.hasAccess(SpojkaPlusFeature.UNLIMITED_FAVORITES))

        controller.purchase(SpojkaPlusProduct.LIFETIME_UNLOCK)
        yield()

        assertEquals(EntitlementTier.PLUS_LIFETIME, prefs.tier)
        assertTrue(controller.hasAccess(SpojkaPlusFeature.UNLIMITED_FAVORITES))
        assertEquals(
            PurchaseOutcome.Success(EntitlementTier.PLUS_LIFETIME),
            controller.uiState.value.lastOutcome,
        )
    }

    @Test
    fun `restore purchases grants early supporter tier and search counter increments`() = runBlocking {
        val prefs = FakeEntitlementPreferences()
        val controller = SpojkaPlusController(
            billingGateway = FakeLiveBillingGateway(restoredTier = EntitlementTier.EARLY_SUPPORTER),
            preferences = prefs,
            enforcementEnabled = true,
            clockMs = { 2_000_000_000_000L },
            scope = CoroutineScope(Dispatchers.Unconfined),
        )

        controller.recordSuccessfulSearch()
        controller.recordSuccessfulSearch()
        assertEquals(2, controller.snapshot.value.successfulSearchesCount)

        controller.restorePurchases()
        yield()
        assertEquals(EntitlementTier.EARLY_SUPPORTER, controller.snapshot.value.storedTier)
        assertTrue(controller.hasAccess(SpojkaPlusFeature.SMART_ALERTS))
    }
}
