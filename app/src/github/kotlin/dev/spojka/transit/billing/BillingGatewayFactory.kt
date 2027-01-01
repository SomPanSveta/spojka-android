package dev.spojka.transit.billing

import android.content.Context

object BillingGatewayFactory {
    fun create(@Suppress("UNUSED_PARAMETER") context: Context): BillingGateway =
        PreLaunchBillingGateway()
}
