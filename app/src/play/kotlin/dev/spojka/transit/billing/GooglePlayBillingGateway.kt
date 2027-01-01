package dev.spojka.transit.billing

import android.content.Context
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ConsumeParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import dev.spojka.transit.core.model.EntitlementTier
import dev.spojka.transit.core.model.SpojkaPlusProduct
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.coroutines.resume

/**
 * Production Google Play Billing Library 8.0 implementation of [BillingGateway] compiled
 * exclusively into the `play` flavor.
 *
 * Supports:
 * - Annual subscription (`spojka_plus_yearly`, ProductType.SUBS)
 * - Lifetime one-time unlock (`spojka_plus_lifetime`, ProductType.INAPP)
 * - Voluntary repeatable coffee tip (`spojka_supporter_coffee`, ProductType.INAPP, consumed)
 * - Automatic purchase acknowledgement (required by Google Play within 3 days)
 * - Active purchase restoration across reinstalls/devices
 */
class GooglePlayBillingGateway(
    context: Context,
) : BillingGateway, PurchasesUpdatedListener {

    private val connectMutex = Mutex()
    private val productDetailsCache = HashMap<SpojkaPlusProduct, ProductDetails>()

    @Volatile
    private var pendingPurchaseDeferred: CompletableDeferred<PurchaseOutcome>? = null

    @Volatile
    private var pendingProduct: SpojkaPlusProduct? = null

    private val billingClient: BillingClient = BillingClient.newBuilder(context.applicationContext)
        .setListener(this)
        .enablePendingPurchases(
            PendingPurchasesParams.newBuilder()
                .enableOneTimeProducts()
                .enablePrepaidPlans()
                .build()
        )
        .enableAutoServiceReconnection()
        .build()

    override val isStoreAvailable: Boolean = true

    private suspend fun ensureConnected(): Boolean = connectMutex.withLock {
        if (billingClient.isReady) return true
        suspendCancellableCoroutine { cont ->
            billingClient.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(result: BillingResult) {
                    if (cont.isActive) {
                        cont.resume(result.responseCode == BillingClient.BillingResponseCode.OK)
                    }
                }

                override fun onBillingServiceDisconnected() {
                    if (cont.isActive) {
                        cont.resume(false)
                    }
                }
            })
        }
    }

    override suspend fun queryOffers(): List<StoreProductOffer> {
        val lang = Locale.getDefault().language
        if (!ensureConnected()) {
            return fallbackOffers(lang, available = false)
        }

        val subsProducts = SpojkaPlusProduct.entries.filter { it.isSubscription }
        val inAppProducts = SpojkaPlusProduct.entries.filter { !it.isSubscription }

        val subsDetails = queryDetailsForType(subsProducts, BillingClient.ProductType.SUBS)
        val inAppDetails = queryDetailsForType(inAppProducts, BillingClient.ProductType.INAPP)
        val allDetails = subsDetails + inAppDetails

        synchronized(productDetailsCache) {
            productDetailsCache.clear()
            for (detail in allDetails) {
                val product = SpojkaPlusProduct.entries.firstOrNull { it.playProductId == detail.productId }
                if (product != null) {
                    productDetailsCache[product] = detail
                }
            }
        }

        return SpojkaPlusProduct.entries.map { product ->
            val detail = synchronized(productDetailsCache) { productDetailsCache[product] }
            val resolvedPrice = detail?.let { extractFormattedPrice(it, product) }
            StoreProductOffer(
                product = product,
                formattedPrice = resolvedPrice ?: product.fallbackDisplayPrice(lang),
                isAvailable = detail != null,
            )
        }
    }

    override suspend fun restorePurchases(): EntitlementTier? {
        if (!ensureConnected()) return null

        val subsPurchases = queryActivePurchases(BillingClient.ProductType.SUBS)
        val inAppPurchases = queryActivePurchases(BillingClient.ProductType.INAPP)
        val allPurchased = (subsPurchases + inAppPurchases)
            .filter { it.purchaseState == Purchase.PurchaseState.PURCHASED }

        for (purchase in allPurchased) {
            acknowledgeIfNeeded(purchase)
        }

        val productIds = allPurchased.flatMap { it.products }.toSet()
        return when {
            SpojkaPlusProduct.LIFETIME_UNLOCK.playProductId in productIds -> EntitlementTier.PLUS_LIFETIME
            SpojkaPlusProduct.ANNUAL_SUBSCRIPTION.playProductId in productIds -> EntitlementTier.PLUS_ANNUAL
            SpojkaPlusProduct.SUPPORTER_COFFEE.playProductId in productIds -> EntitlementTier.EARLY_SUPPORTER
            else -> null
        }
    }

    override suspend fun launchPurchase(product: SpojkaPlusProduct): PurchaseOutcome {
        if (!ensureConnected()) return PurchaseOutcome.StoreUnavailable

        var details = synchronized(productDetailsCache) { productDetailsCache[product] }
        if (details == null) {
            queryOffers()
            details = synchronized(productDetailsCache) { productDetailsCache[product] }
        }
        val productDetails = details ?: return PurchaseOutcome.StoreUnavailable

        val activity = CurrentActivityHolder.currentActivity()
            ?: return PurchaseOutcome.Error("No active screen available for Google Play Billing")

        val productParamsBuilder = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(productDetails)

        if (product.isSubscription) {
            val offerToken = productDetails.subscriptionOfferDetails
                ?.firstOrNull()
                ?.offerToken
                ?: return PurchaseOutcome.StoreUnavailable
            productParamsBuilder.setOfferToken(offerToken)
        }

        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(productParamsBuilder.build()))
            .build()

        val deferred = CompletableDeferred<PurchaseOutcome>()
        pendingProduct = product
        pendingPurchaseDeferred = deferred

        val launchResult = withContext(Dispatchers.Main) {
            billingClient.launchBillingFlow(activity, flowParams)
        }
        if (launchResult.responseCode != BillingClient.BillingResponseCode.OK) {
            pendingPurchaseDeferred = null
            pendingProduct = null
            return if (launchResult.responseCode == BillingClient.BillingResponseCode.USER_CANCELED) {
                PurchaseOutcome.Cancelled
            } else {
                PurchaseOutcome.Error(launchResult.debugMessage.ifBlank { "Billing error ${launchResult.responseCode}" })
            }
        }

        val outcome = deferred.await()
        // Ensure newly completed purchases are acknowledged/consumed cleanly
        if (outcome is PurchaseOutcome.Success) {
            val purchaseType = if (product.isSubscription) {
                BillingClient.ProductType.SUBS
            } else {
                BillingClient.ProductType.INAPP
            }
            val active = queryActivePurchases(purchaseType)
                .filter { it.purchaseState == Purchase.PurchaseState.PURCHASED }
            for (purchase in active) {
                if (product == SpojkaPlusProduct.SUPPORTER_COFFEE &&
                    SpojkaPlusProduct.SUPPORTER_COFFEE.playProductId in purchase.products
                ) {
                    consumePurchase(purchase)
                } else {
                    acknowledgeIfNeeded(purchase)
                }
            }
        }
        return outcome
    }

    override fun onPurchasesUpdated(billingResult: BillingResult, purchases: MutableList<Purchase>?) {
        val deferred = pendingPurchaseDeferred ?: return
        val requestedProduct = pendingProduct
        pendingPurchaseDeferred = null
        pendingProduct = null

        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                val matched = purchases.orEmpty()
                    .firstOrNull { p ->
                        requestedProduct == null || requestedProduct.playProductId in p.products
                    }
                    ?: purchases.orEmpty().firstOrNull()
                when (matched?.purchaseState) {
                    Purchase.PurchaseState.PURCHASED -> {
                        deferred.complete(PurchaseOutcome.Success(resolveTier(matched, requestedProduct)))
                    }
                    Purchase.PurchaseState.PENDING -> {
                        deferred.complete(PurchaseOutcome.Pending)
                    }
                    else -> {
                        deferred.complete(PurchaseOutcome.Cancelled)
                    }
                }
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> {
                deferred.complete(PurchaseOutcome.Cancelled)
            }
            else -> {
                deferred.complete(
                    PurchaseOutcome.Error(
                        billingResult.debugMessage.ifBlank { "Billing error ${billingResult.responseCode}" }
                    )
                )
            }
        }
    }

    private fun resolveTier(purchase: Purchase, fallbackProduct: SpojkaPlusProduct?): EntitlementTier {
        val ids = purchase.products.toSet()
        return when {
            SpojkaPlusProduct.LIFETIME_UNLOCK.playProductId in ids -> EntitlementTier.PLUS_LIFETIME
            SpojkaPlusProduct.ANNUAL_SUBSCRIPTION.playProductId in ids -> EntitlementTier.PLUS_ANNUAL
            SpojkaPlusProduct.SUPPORTER_COFFEE.playProductId in ids -> EntitlementTier.EARLY_SUPPORTER
            fallbackProduct == SpojkaPlusProduct.LIFETIME_UNLOCK -> EntitlementTier.PLUS_LIFETIME
            fallbackProduct == SpojkaPlusProduct.ANNUAL_SUBSCRIPTION -> EntitlementTier.PLUS_ANNUAL
            else -> EntitlementTier.EARLY_SUPPORTER
        }
    }

    private suspend fun queryDetailsForType(
        products: List<SpojkaPlusProduct>,
        productType: String,
    ): List<ProductDetails> {
        if (products.isEmpty()) return emptyList()
        val queryList = products.map { p ->
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(p.playProductId)
                .setProductType(productType)
                .build()
        }
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(queryList)
            .build()
        return suspendCancellableCoroutine { cont ->
            billingClient.queryProductDetailsAsync(params) { result, queryResult ->
                if (cont.isActive) {
                    if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                        cont.resume(queryResult.productDetailsList)
                    } else {
                        cont.resume(emptyList())
                    }
                }
            }
        }
    }

    private suspend fun queryActivePurchases(productType: String): List<Purchase> {
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(productType)
            .build()
        return suspendCancellableCoroutine { cont ->
            billingClient.queryPurchasesAsync(params) { result, purchasesList ->
                if (cont.isActive) {
                    if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                        cont.resume(purchasesList)
                    } else {
                        cont.resume(emptyList())
                    }
                }
            }
        }
    }

    private suspend fun acknowledgeIfNeeded(purchase: Purchase) {
        if (purchase.isAcknowledged) return
        val params = AcknowledgePurchaseParams.newBuilder()
            .setPurchaseToken(purchase.purchaseToken)
            .build()
        suspendCancellableCoroutine { cont ->
            billingClient.acknowledgePurchase(params) {
                if (cont.isActive) cont.resume(Unit)
            }
        }
    }

    private suspend fun consumePurchase(purchase: Purchase) {
        val params = ConsumeParams.newBuilder()
            .setPurchaseToken(purchase.purchaseToken)
            .build()
        suspendCancellableCoroutine { cont ->
            billingClient.consumeAsync(params) { _, _ ->
                if (cont.isActive) cont.resume(Unit)
            }
        }
    }

    private fun extractFormattedPrice(detail: ProductDetails, product: SpojkaPlusProduct): String? =
        if (product.isSubscription) {
            detail.subscriptionOfferDetails
                ?.firstOrNull()
                ?.pricingPhases
                ?.pricingPhaseList
                ?.lastOrNull()
                ?.formattedPrice
        } else {
            detail.oneTimePurchaseOfferDetails?.formattedPrice
        }

    private fun fallbackOffers(lang: String, available: Boolean): List<StoreProductOffer> =
        SpojkaPlusProduct.entries.map { product ->
            StoreProductOffer(
                product = product,
                formattedPrice = product.fallbackDisplayPrice(lang),
                isAvailable = available,
            )
        }
}
