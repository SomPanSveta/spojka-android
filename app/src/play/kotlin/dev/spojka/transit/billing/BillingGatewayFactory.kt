package dev.spojka.transit.billing

import android.content.Context

object BillingGatewayFactory {
    fun create(context: Context): BillingGateway =
        GooglePlayBillingGateway(context.applicationContext)
}
