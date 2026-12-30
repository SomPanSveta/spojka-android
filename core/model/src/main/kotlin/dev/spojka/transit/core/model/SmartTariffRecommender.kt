package dev.spojka.transit.core.model

import kotlin.math.ceil

/**
 * Recommends the most economical SMS ticket that covers an itinerary's duration
 * plus a configurable safety buffer.
 */
object SmartTariffRecommender {

    /**
     * Picks the cheapest [SmsTicketOption] whose validity covers
     * `ceil(itineraryDurationSec / 60.0) + safetyBufferMinutes`.
     *
     * Validity is resolved from [SmsTicketOption.validityMinutes] (falling back to
     * [SmsTicketOption.durationMinutes] when `validityMinutes` is null).
     * If no option covers the full required duration, falls back to the longest-validity option
     * (breaking ties by lowest price). Returns `null` when [options] is empty.
     */
    fun recommend(
        itineraryDurationSec: Int,
        options: List<SmsTicketOption>,
        safetyBufferMinutes: Int = 5,
    ): SmsTicketOption? {
        if (options.isEmpty()) return null

        val safeDurationSec = itineraryDurationSec.coerceAtLeast(0)
        val safeBufferMin = safetyBufferMinutes.coerceAtLeast(0)
        val requiredMinutes = ceil(safeDurationSec / 60.0).toInt() + safeBufferMin

        val covering = options.filter { it.effectiveValidityMinutes() >= requiredMinutes }
        if (covering.isNotEmpty()) {
            return covering.minWith(
                compareBy<SmsTicketOption>(
                    { it.effectivePrice() },
                    { it.effectiveValidityMinutes() },
                )
            )
        }

        return options.maxWith(
            compareBy<SmsTicketOption>(
                { it.effectiveValidityMinutes() },
                { -it.effectivePrice() },
            )
        )
    }

    private fun SmsTicketOption.effectiveValidityMinutes(): Int =
        validityMinutes ?: durationMinutes

    private fun SmsTicketOption.effectivePrice(): Double =
        priceNumeric ?: Double.MAX_VALUE
}
