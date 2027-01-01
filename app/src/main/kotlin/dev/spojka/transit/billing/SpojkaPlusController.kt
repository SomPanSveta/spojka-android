package dev.spojka.transit.billing

import dev.spojka.transit.core.model.EntitlementChecker
import dev.spojka.transit.core.model.EntitlementPolicy
import dev.spojka.transit.core.model.EntitlementSnapshot
import dev.spojka.transit.core.model.EntitlementTier
import dev.spojka.transit.core.model.SpojkaPlusFeature
import dev.spojka.transit.core.model.SpojkaPlusProduct
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * UI state for the optional Spojka+ & Support sheet.
 */
data class SpojkaPlusUiState(
    val isUiEnabled: Boolean = false,
    val isSheetVisible: Boolean = false,
    val offers: List<StoreProductOffer> = emptyList(),
    val isStoreAvailable: Boolean = false,
    val isProcessingPurchase: Boolean = false,
    val lastOutcome: PurchaseOutcome? = null,
)

/**
 * Central coordinator for Spojka+ entitlements and future Google Play Billing purchases.
 *
 * Currently runs in **Phase 1 (pre-launch / all features unlocked)** with
 * `enforcementEnabled = false`. Switching to Phase 2 later only requires:
 * 1. Replacing [PreLaunchBillingGateway] with a `GooglePlayBillingGateway` in `SpojKoinModules`.
 * 2. Setting `enforcementEnabled = true` when ready to gate [SpojkaPlusFeature] items.
 */
class SpojkaPlusController(
    private val billingGateway: BillingGateway,
    private val preferences: EntitlementPreferences,
    private val enforcementEnabled: Boolean = false,
    private val uiEnabled: Boolean = false,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : EntitlementChecker {

    private val _snapshot = MutableStateFlow(loadInitialSnapshot())
    override val snapshot: StateFlow<EntitlementSnapshot> = _snapshot.asStateFlow()

    private val _uiState = MutableStateFlow(
        SpojkaPlusUiState(
            isUiEnabled = uiEnabled,
            isStoreAvailable = billingGateway.isStoreAvailable,
            offers = SpojkaPlusProduct.entries.map {
                StoreProductOffer(
                    product = it,
                    formattedPrice = it.fallbackDisplayPrice(java.util.Locale.getDefault().language),
                    isAvailable = billingGateway.isStoreAvailable,
                )
            },
        )
    )
    val uiState: StateFlow<SpojkaPlusUiState> = _uiState.asStateFlow()

    private fun loadInitialSnapshot(): EntitlementSnapshot {
        val now = clockMs()
        return EntitlementSnapshot(
            storedTier = preferences.getStoredTier(),
            firstLaunchEpochMs = preferences.getOrInitFirstLaunchEpochMs(now),
            successfulSearchesCount = preferences.getSuccessfulSearchesCount(),
            supportPromptLastDismissedMs = preferences.getSupportPromptLastDismissedMs(),
            enforcementEnabled = enforcementEnabled,
            storeConnected = billingGateway.isStoreAvailable,
        )
    }

    override fun hasAccess(feature: SpojkaPlusFeature): Boolean =
        EntitlementPolicy.hasAccess(feature, _snapshot.value, clockMs())

    override fun recordSuccessfulSearch() {
        val count = preferences.incrementSuccessfulSearchesCount()
        _snapshot.update { it.copy(successfulSearchesCount = count) }
    }

    fun openSheet() {
        if (!uiEnabled) return
        _uiState.update { it.copy(isSheetVisible = true, lastOutcome = null) }
        refreshOffers()
    }

    fun closeSheet() {
        _uiState.update { it.copy(isSheetVisible = false, lastOutcome = null) }
    }

    fun dismissGentlePrompt() {
        val now = clockMs()
        preferences.setSupportPromptLastDismissedMs(now)
        _snapshot.update { it.copy(supportPromptLastDismissedMs = now) }
    }

    fun refreshOffers() {
        scope.launch {
            val offers = runCatching { billingGateway.queryOffers() }.getOrNull() ?: return@launch
            _uiState.update {
                it.copy(
                    offers = offers,
                    isStoreAvailable = billingGateway.isStoreAvailable,
                )
            }
        }
    }

    fun purchase(product: SpojkaPlusProduct) {
        if (_uiState.value.isProcessingPurchase) return
        scope.launch {
            _uiState.update { it.copy(isProcessingPurchase = true, lastOutcome = null) }
            val outcome = runCatching { billingGateway.launchPurchase(product) }
                .getOrElse { PurchaseOutcome.Error(it.message ?: "Unknown billing error") }
            if (outcome is PurchaseOutcome.Success) {
                preferences.setStoredTier(outcome.grantedTier)
                _snapshot.update { it.copy(storedTier = outcome.grantedTier) }
            }
            _uiState.update {
                it.copy(
                    isProcessingPurchase = false,
                    lastOutcome = outcome,
                )
            }
        }
    }

    fun restorePurchases() {
        if (_uiState.value.isProcessingPurchase) return
        scope.launch {
            _uiState.update { it.copy(isProcessingPurchase = true, lastOutcome = null) }
            val restored = runCatching { billingGateway.restorePurchases() }.getOrNull()
            if (restored != null && restored != EntitlementTier.FREE) {
                preferences.setStoredTier(restored)
                _snapshot.update { it.copy(storedTier = restored) }
                _uiState.update {
                    it.copy(
                        isProcessingPurchase = false,
                        lastOutcome = PurchaseOutcome.Success(restored),
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        isProcessingPurchase = false,
                        lastOutcome = if (billingGateway.isStoreAvailable) {
                            PurchaseOutcome.Cancelled
                        } else {
                            PurchaseOutcome.StoreUnavailable
                        },
                    )
                }
            }
        }
    }
}
