package dev.spojka.transit.billing

import dev.spojka.transit.core.model.EntitlementTier
import dev.spojka.transit.core.model.SpojkaPlusProduct

/**
 * Resolved store offer ready to render in the Spojka+ sheet.
 */
data class StoreProductOffer(
    val product: SpojkaPlusProduct,
    val formattedPrice: String,
    val isAvailable: Boolean,
)

/**
 * Result of initiating a purchase flow via [BillingGateway].
 */
sealed interface PurchaseOutcome {
    data class Success(val grantedTier: EntitlementTier) : PurchaseOutcome
    data object Cancelled : PurchaseOutcome
    data object Pending : PurchaseOutcome
    data object StoreUnavailable : PurchaseOutcome
    data class Error(val message: String) : PurchaseOutcome
}

/**
 * Abstraction over Google Play Billing (`com.android.billingclient:billing-ktx`).
 *
 * Keeping this behind an interface lets Spojka stay 100% free of Play Services dependencies
 * for sideloaded GitHub APKs while allowing a clean drop-in `GooglePlayBillingGateway`
 * once the Play Console merchant account and product IDs (`spojka_plus_yearly`,
 * `spojka_plus_lifetime`, `spojka_supporter_coffee`) are configured.
 */
interface BillingGateway {
    val isStoreAvailable: Boolean
    suspend fun queryOffers(): List<StoreProductOffer>
    suspend fun restorePurchases(): EntitlementTier?
    suspend fun launchPurchase(product: SpojkaPlusProduct): PurchaseOutcome
}

/**
 * Default pre-launch gateway used before Google Play Billing is activated.
 * Returns the planned catalog with `isAvailable = false` so the UI displays a clean
 * "Coming soon on Google Play" state without errors or Play Services bloat.
 */
class PreLaunchBillingGateway : BillingGateway {
    override val isStoreAvailable: Boolean = false

    override suspend fun queryOffers(): List<StoreProductOffer> {
        val lang = java.util.Locale.getDefault().language
        return SpojkaPlusProduct.entries.map { product ->
            StoreProductOffer(
                product = product,
                formattedPrice = product.fallbackDisplayPrice(lang),
                isAvailable = false,
            )
        }
    }

    override suspend fun restorePurchases(): EntitlementTier? = null

    override suspend fun launchPurchase(product: SpojkaPlusProduct): PurchaseOutcome =
        PurchaseOutcome.StoreUnavailable
}
