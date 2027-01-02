package dev.spojka.transit.core.ui.components

import androidx.annotation.StringRes
import dev.spojka.transit.core.ui.R
import java.util.Locale

/**
 * Pure Kotlin helper for 1-based stop numbering, remaining-stop countdowns,
 * and Slovak / Czech / English pluralized progress labels.
 */
object StopProgressFormatter {

    /**
     * Converts a 0-based stop list index into a 1-based display number (`1`, `2`, `3`, …).
     */
    fun stopNumber(zeroBasedIndex: Int): Int = (zeroBasedIndex + 1).coerceAtLeast(1)

    /**
     * Computes how many stops remain after [currentIndex] to reach the final stop of a trip
     * containing [totalStops] stops (`0` when at/past the last stop or when [totalStops] <= 1).
     */
    fun remainingStopsCount(totalStops: Int, currentIndex: Int): Int {
        if (totalStops <= 1) return 0
        val clampedIndex = currentIndex.coerceIn(0, totalStops - 1)
        return (totalStops - 1 - clampedIndex).coerceAtLeast(0)
    }

    /**
     * Resolves the 0-based index of the current/next stop along a transit leg:
     * 1. Matches [liveStopName] against [stopNames] (exact case-insensitive, then trimmed).
     * 2. Falls back to [nowSec] against [stopTimesSec] when the leg is currently in progress.
     * Returns `null` if the leg has not yet departed (or inputs are insufficient).
     */
    fun resolveCurrentStopIndex(
        stopNames: List<String>,
        stopTimesSec: List<Int>,
        liveStopName: String?,
        nowSec: Int?,
    ): Int? {
        if (stopNames.isEmpty()) return null

        val cleanedLive = liveStopName?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanedLive != null) {
            val exactIdx = stopNames.indexOfFirst { it.equals(cleanedLive, ignoreCase = true) }
            if (exactIdx >= 0) return exactIdx
            val trimmedIdx = stopNames.indexOfFirst { it.trim().equals(cleanedLive, ignoreCase = true) }
            if (trimmedIdx >= 0) return trimmedIdx
        }

        if (nowSec == null || stopTimesSec.size < 2) return null
        val firstTime = stopTimesSec.first()
        val lastTime = stopTimesSec.last()
        if (nowSec < firstTime) return null
        if (nowSec >= lastTime) return stopTimesSec.lastIndex

        var lastReached = 0
        for (i in stopTimesSec.indices) {
            if (stopTimesSec[i] <= nowSec) {
                lastReached = i
            } else {
                break
            }
        }
        return lastReached.coerceIn(0, stopNames.lastIndex)
    }

    /**
     * Formats the remaining stops label with proper Slovak, Czech, or English pluralization:
     * - SK: `Cieľová zastávka` (0), `Zostáva 1 zastávka` (1), `Zostávajú 2 zastávky` (2–4), `Zostáva 5 zastávok` (5+)
     * - CS: `Cílová zastávka` (0), `Zbývá 1 zastávka` (1), `Zbývají 2 zastávky` (2–4), `Zbývá 5 zastávek` (5+)
     * - EN fallback: `Final stop` (0), `1 stop remaining` (1), `X stops remaining` (2+)
     */
    fun formatRemainingStops(
        remaining: Int,
        locale: Locale = Locale.getDefault(),
    ): String {
        val safeRemaining = remaining.coerceAtLeast(0)
        return when (locale.language.lowercase(Locale.ROOT)) {
            "sk" -> when {
                safeRemaining == 0 -> "Cieľová zastávka"
                safeRemaining == 1 -> "Zostáva 1 zastávka"
                safeRemaining in 2..4 -> "Zostávajú $safeRemaining zastávky"
                else -> "Zostáva $safeRemaining zastávok"
            }
            "cs" -> when {
                safeRemaining == 0 -> "Cílová zastávka"
                safeRemaining == 1 -> "Zbývá 1 zastávka"
                safeRemaining in 2..4 -> "Zbývají $safeRemaining zastávky"
                else -> "Zbývá $safeRemaining zastávek"
            }
            else -> when (safeRemaining) {
                0 -> "Final stop"
                1 -> "1 stop remaining"
                else -> "$safeRemaining stops remaining"
            }
        }
    }

    /**
     * Formats a total stop count label (e.g., before departure):
     * - SK: `1 zastávka`, `2 zastávky` (2–4), `5 zastávok` (0, 5+)
     * - CS: `1 zastávka`, `2 zastávky` (2–4), `5 zastávek` (0, 5+)
     * - EN fallback: `1 stop`, `X stops`
     */
    fun formatTotalStops(
        totalStops: Int,
        locale: Locale = Locale.getDefault(),
    ): String {
        val safeCount = totalStops.coerceAtLeast(0)
        return when (locale.language.lowercase(Locale.ROOT)) {
            "sk" -> when {
                safeCount == 1 -> "1 zastávka"
                safeCount in 2..4 -> "$safeCount zastávky"
                else -> "$safeCount zastávok"
            }
            "cs" -> when {
                safeCount == 1 -> "1 zastávka"
                safeCount in 2..4 -> "$safeCount zastávky"
                else -> "$safeCount zastávek"
            }
            else -> if (safeCount == 1) "1 stop" else "$safeCount stops"
        }
    }

    /**
     * Returns the Android string resource ID for [remaining] stops so Compose UI
     * automatically follows the app's SK (`values/`) / CS (`values-cs/`) locale resources.
     */
    @StringRes
    fun remainingStopsStringRes(remaining: Int): Int {
        val safe = remaining.coerceAtLeast(0)
        return when {
            safe == 0 -> R.string.stops_remaining_final
            safe == 1 -> R.string.stops_remaining_one
            safe in 2..4 -> R.string.stops_remaining_few
            else -> R.string.stops_remaining_other
        }
    }

    /**
     * Returns the Android string resource ID for a total stop count [totalStops].
     */
    @StringRes
    fun totalStopsStringRes(totalStops: Int): Int {
        val safe = totalStops.coerceAtLeast(0)
        return when {
            safe == 1 -> R.string.stops_total_one
            safe in 2..4 -> R.string.stops_total_few
            else -> R.string.stops_total_other
        }
    }
}
