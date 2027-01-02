package dev.spojka.transit.core.ui.components

import dev.spojka.transit.core.ui.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class StopProgressFormatterTest {

    private val skLocale = Locale.forLanguageTag("sk-SK")
    private val csLocale = Locale.forLanguageTag("cs-CZ")
    private val enLocale = Locale.US

    @Test
    fun `stopNumber converts 0-based indices to 1-based numbers and clamps negative inputs`() {
        assertEquals(1, StopProgressFormatter.stopNumber(-5))
        assertEquals(1, StopProgressFormatter.stopNumber(0))
        assertEquals(2, StopProgressFormatter.stopNumber(1))
        assertEquals(10, StopProgressFormatter.stopNumber(9))
    }

    @Test
    fun `remainingStopsCount handles normal, boundary, and degenerate cases`() {
        assertEquals(0, StopProgressFormatter.remainingStopsCount(totalStops = 0, currentIndex = 0))
        assertEquals(0, StopProgressFormatter.remainingStopsCount(totalStops = 1, currentIndex = 0))
        assertEquals(4, StopProgressFormatter.remainingStopsCount(totalStops = 5, currentIndex = 0))
        assertEquals(3, StopProgressFormatter.remainingStopsCount(totalStops = 5, currentIndex = 1))
        assertEquals(1, StopProgressFormatter.remainingStopsCount(totalStops = 5, currentIndex = 3))
        assertEquals(0, StopProgressFormatter.remainingStopsCount(totalStops = 5, currentIndex = 4))
        assertEquals(0, StopProgressFormatter.remainingStopsCount(totalStops = 5, currentIndex = 99))
        assertEquals(4, StopProgressFormatter.remainingStopsCount(totalStops = 5, currentIndex = -2))
    }

    @Test
    fun `formatRemainingStops applies Slovak pluralization rules`() {
        assertEquals("Cieľová zastávka", StopProgressFormatter.formatRemainingStops(0, skLocale))
        assertEquals("Cieľová zastávka", StopProgressFormatter.formatRemainingStops(-1, skLocale))
        assertEquals("Zostáva 1 zastávka", StopProgressFormatter.formatRemainingStops(1, skLocale))
        assertEquals("Zostávajú 2 zastávky", StopProgressFormatter.formatRemainingStops(2, skLocale))
        assertEquals("Zostávajú 3 zastávky", StopProgressFormatter.formatRemainingStops(3, skLocale))
        assertEquals("Zostávajú 4 zastávky", StopProgressFormatter.formatRemainingStops(4, skLocale))
        assertEquals("Zostáva 5 zastávok", StopProgressFormatter.formatRemainingStops(5, skLocale))
        assertEquals("Zostáva 12 zastávok", StopProgressFormatter.formatRemainingStops(12, skLocale))
    }

    @Test
    fun `formatRemainingStops applies Czech pluralization rules`() {
        assertEquals("Cílová zastávka", StopProgressFormatter.formatRemainingStops(0, csLocale))
        assertEquals("Zbývá 1 zastávka", StopProgressFormatter.formatRemainingStops(1, csLocale))
        assertEquals("Zbývají 2 zastávky", StopProgressFormatter.formatRemainingStops(2, csLocale))
        assertEquals("Zbývají 4 zastávky", StopProgressFormatter.formatRemainingStops(4, csLocale))
        assertEquals("Zbývá 5 zastávek", StopProgressFormatter.formatRemainingStops(5, csLocale))
        assertEquals("Zbývá 15 zastávek", StopProgressFormatter.formatRemainingStops(15, csLocale))
    }

    @Test
    fun `formatRemainingStops falls back to English for non-SK-CS locales`() {
        assertEquals("Final stop", StopProgressFormatter.formatRemainingStops(0, enLocale))
        assertEquals("1 stop remaining", StopProgressFormatter.formatRemainingStops(1, enLocale))
        assertEquals("2 stops remaining", StopProgressFormatter.formatRemainingStops(2, enLocale))
        assertEquals("7 stops remaining", StopProgressFormatter.formatRemainingStops(7, enLocale))
    }

    @Test
    fun `formatTotalStops formats SK, CS, and EN stop totals`() {
        assertEquals("1 zastávka", StopProgressFormatter.formatTotalStops(1, skLocale))
        assertEquals("3 zastávky", StopProgressFormatter.formatTotalStops(3, skLocale))
        assertEquals("5 zastávok", StopProgressFormatter.formatTotalStops(5, skLocale))
        assertEquals("0 zastávok", StopProgressFormatter.formatTotalStops(0, skLocale))

        assertEquals("1 zastávka", StopProgressFormatter.formatTotalStops(1, csLocale))
        assertEquals("4 zastávky", StopProgressFormatter.formatTotalStops(4, csLocale))
        assertEquals("6 zastávek", StopProgressFormatter.formatTotalStops(6, csLocale))

        assertEquals("1 stop", StopProgressFormatter.formatTotalStops(1, enLocale))
        assertEquals("5 stops", StopProgressFormatter.formatTotalStops(5, enLocale))
    }

    @Test
    fun `resolveCurrentStopIndex prioritizes live stop match and falls back to schedule time`() {
        val stops = listOf("Hlavná stanica", "SAV", "Hodžovo nám.", "Zochova", "Most SNP")
        val times = listOf(28_800, 28_920, 29_040, 29_160, 29_280)

        // Live vehicle stop match takes priority even before scheduled start
        assertEquals(
            2,
            StopProgressFormatter.resolveCurrentStopIndex(
                stopNames = stops,
                stopTimesSec = times,
                liveStopName = "hodžovo nám.",
                nowSec = 28_000,
            ),
        )

        // Not yet departed without live match -> null
        assertNull(
            StopProgressFormatter.resolveCurrentStopIndex(
                stopNames = stops,
                stopTimesSec = times,
                liveStopName = null,
                nowSec = 28_700,
            ),
        )

        // In progress by scheduled/realtime clock
        assertEquals(
            0,
            StopProgressFormatter.resolveCurrentStopIndex(
                stopNames = stops,
                stopTimesSec = times,
                liveStopName = null,
                nowSec = 28_800,
            ),
        )
        assertEquals(
            2,
            StopProgressFormatter.resolveCurrentStopIndex(
                stopNames = stops,
                stopTimesSec = times,
                liveStopName = null,
                nowSec = 29_100,
            ),
        )

        // At/past final stop -> last index (0 remaining)
        assertEquals(
            4,
            StopProgressFormatter.resolveCurrentStopIndex(
                stopNames = stops,
                stopTimesSec = times,
                liveStopName = null,
                nowSec = 29_280,
            ),
        )
    }

    @Test
    fun `string resource selectors match plural buckets`() {
        assertEquals(R.string.stops_remaining_final, StopProgressFormatter.remainingStopsStringRes(0))
        assertEquals(R.string.stops_remaining_one, StopProgressFormatter.remainingStopsStringRes(1))
        assertEquals(R.string.stops_remaining_few, StopProgressFormatter.remainingStopsStringRes(2))
        assertEquals(R.string.stops_remaining_few, StopProgressFormatter.remainingStopsStringRes(4))
        assertEquals(R.string.stops_remaining_other, StopProgressFormatter.remainingStopsStringRes(5))

        assertEquals(R.string.stops_total_one, StopProgressFormatter.totalStopsStringRes(1))
        assertEquals(R.string.stops_total_few, StopProgressFormatter.totalStopsStringRes(3))
        assertEquals(R.string.stops_total_other, StopProgressFormatter.totalStopsStringRes(5))
    }
}
