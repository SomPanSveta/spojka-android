package dev.spojka.transit.core.ui.components

/**
 * Classifies how fresh a live GTFS-RT GPS vehicle timestamp is so commuters can spot
 * "ghost buses" whose GPS telemetry froze several minutes ago.
 */
enum class GpsFreshnessStatus {
    /** Telemetry is fresh (<= 120 seconds old). */
    FRESH,
    /** Telemetry is aging (2–5 minutes old); show amber warning. */
    STALE,
    /** Telemetry is very stale (> 5 minutes old); high risk of ghost bus. */
    VERY_STALE,
}

data class GpsFreshness(
    val status: GpsFreshnessStatus,
    val ageSeconds: Long,
) {
    val ageMinutes: Long
        get() = ((ageSeconds + 30L) / 60L).coerceAtLeast(1L)
}

object GpsFreshnessEvaluator {
    const val FRESH_MAX_SEC: Long = 120L
    const val STALE_MAX_SEC: Long = 300L
    const val SHOW_AGE_THRESHOLD_SEC: Long = 15L

    /**
     * Evaluates GPS telemetry freshness from [timestampEpochMs] relative to [nowEpochMs].
     * Returns `null` if [timestampEpochMs] is null or non-positive (unknown timestamp).
     */
    fun evaluate(
        timestampEpochMs: Long?,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): GpsFreshness? {
        if (timestampEpochMs == null || timestampEpochMs <= 0L) return null
        val ageSec = ((nowEpochMs - timestampEpochMs) / 1_000L).coerceAtLeast(0L)
        val status = when {
            ageSec <= FRESH_MAX_SEC -> GpsFreshnessStatus.FRESH
            ageSec <= STALE_MAX_SEC -> GpsFreshnessStatus.STALE
            else -> GpsFreshnessStatus.VERY_STALE
        }
        return GpsFreshness(status = status, ageSeconds = ageSec)
    }
}
