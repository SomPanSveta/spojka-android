package dev.spojka.transit.feature.widget

import dev.spojka.transit.core.model.PinnedShortcut
import dev.spojka.transit.core.model.ShortcutType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

class QuickCommuteTileResolverTest {

    // Brno Královo Pole (Home)
    private val homeShortcut = PinnedShortcut(
        id = 1L,
        type = ShortcutType.HOME,
        label = "Domov",
        regionId = "cz_brno_jmk",
        stopId = "U1300Z1",
        stopName = "Královo Pole, nádraží",
        lat = 49.2238,
        lon = 16.5955,
    )

    // Brno Hlavní nádraží (Work, ~4.0 km south of Home)
    private val workShortcut = PinnedShortcut(
        id = 2L,
        type = ShortcutType.WORK,
        label = "Práca",
        regionId = "cz_brno_jmk",
        stopId = "U1122Z1",
        stopName = "Hlavní nádraží",
        lat = 49.1906,
        lon = 16.6129,
    )

    @Test
    fun `both configured - GPS within 400m of HOME targets WORK even in afternoon`() {
        // ~120m from Home, at 18:00
        val res = QuickCommuteTileResolver.resolve(
            homeShortcut = homeShortcut,
            workShortcut = workShortcut,
            userLat = 49.2245,
            userLon = 16.5965,
            currentHourOfDay = 18,
        )
        assertEquals(QuickRouteTarget.WORK, res.target)
        assertEquals("spojka://route/work", res.deepLinkUri)
        assertTrue(res.hasConfiguredShortcut)
    }

    @Test
    fun `both configured - GPS within 400m of WORK targets HOME even in morning`() {
        // ~90m from Work, at 08:00
        val res = QuickCommuteTileResolver.resolve(
            homeShortcut = homeShortcut,
            workShortcut = workShortcut,
            userLat = 49.1912,
            userLon = 16.6122,
            currentHourOfDay = 8,
        )
        assertEquals(QuickRouteTarget.HOME, res.target)
        assertEquals("spojka://route/home", res.deepLinkUri)
        assertTrue(res.hasConfiguredShortcut)
    }

    @Test
    fun `both configured - GPS outside 400m falls back to morning 4-11 WORK and other hours HOME`() {
        // Česká (~2.3 km from Home, ~1.1 km from Work -> outside 400m of both)
        val midLat = 49.1977
        val midLon = 16.6050

        for (hour in listOf(4, 7, 11)) {
            val morning = QuickCommuteTileResolver.resolve(
                homeShortcut = homeShortcut,
                workShortcut = workShortcut,
                userLat = midLat,
                userLon = midLon,
                currentHourOfDay = hour,
            )
            assertEquals("Expected WORK at hour $hour", QuickRouteTarget.WORK, morning.target)
            assertTrue(morning.hasConfiguredShortcut)
        }

        for (hour in listOf(0, 3, 12, 17, 23)) {
            val afternoonOrNight = QuickCommuteTileResolver.resolve(
                homeShortcut = homeShortcut,
                workShortcut = workShortcut,
                userLat = midLat,
                userLon = midLon,
                currentHourOfDay = hour,
            )
            assertEquals("Expected HOME at hour $hour", QuickRouteTarget.HOME, afternoonOrNight.target)
            assertTrue(afternoonOrNight.hasConfiguredShortcut)
        }
    }

    @Test
    fun `both configured - missing or sentinel GPS uses time of day safely`() {
        val noGpsMorning = QuickCommuteTileResolver.resolve(
            homeShortcut = homeShortcut,
            workShortcut = workShortcut,
            userLat = null,
            userLon = null,
            currentHourOfDay = 9,
        )
        assertEquals(QuickRouteTarget.WORK, noGpsMorning.target)

        val sentinelGpsEvening = QuickCommuteTileResolver.resolve(
            homeShortcut = homeShortcut,
            workShortcut = workShortcut,
            userLat = 0.0,
            userLon = 0.0,
            currentHourOfDay = 16,
        )
        assertEquals(QuickRouteTarget.HOME, sentinelGpsEvening.target)
    }

    @Test
    fun `single shortcut configured - always targets the configured shortcut`() {
        val onlyWorkEvening = QuickCommuteTileResolver.resolve(
            homeShortcut = null,
            workShortcut = workShortcut,
            userLat = 49.1906,
            userLon = 16.6129,
            currentHourOfDay = 20,
        )
        assertEquals(QuickRouteTarget.WORK, onlyWorkEvening.target)
        assertEquals("spojka://route/work", onlyWorkEvening.deepLinkUri)
        assertTrue(onlyWorkEvening.hasConfiguredShortcut)

        val onlyHomeMorning = QuickCommuteTileResolver.resolve(
            homeShortcut = homeShortcut,
            workShortcut = null,
            userLat = 49.2238,
            userLon = 16.5955,
            currentHourOfDay = 7,
        )
        assertEquals(QuickRouteTarget.HOME, onlyHomeMorning.target)
        assertEquals("spojka://route/home", onlyHomeMorning.deepLinkUri)
        assertTrue(onlyHomeMorning.hasConfiguredShortcut)
    }

    @Test
    fun `no shortcuts configured - defaults to HOME setup deep link and inactive state`() {
        val empty = QuickCommuteTileResolver.resolve(
            homeShortcut = null,
            workShortcut = null,
            userLat = 49.1951,
            userLon = 16.6068,
            currentHourOfDay = 8,
        )
        assertEquals(QuickRouteTarget.HOME, empty.target)
        assertEquals("spojka://route/home", empty.deepLinkUri)
        assertFalse(empty.hasConfiguredShortcut)
    }

    @Test
    fun `formatSubtitle localizes arrow subtitles for Slovak and Czech`() {
        val sk = Locale.forLanguageTag("sk")
        val cs = Locale.forLanguageTag("cs")

        assertEquals("→ Domov", QuickCommuteTileResolver.formatSubtitle(QuickRouteTarget.HOME, sk))
        assertEquals("→ Práca", QuickCommuteTileResolver.formatSubtitle(QuickRouteTarget.WORK, sk))
        assertEquals("→ Domov", QuickCommuteTileResolver.formatSubtitle(QuickRouteTarget.HOME, cs))
        assertEquals("→ Práce", QuickCommuteTileResolver.formatSubtitle(QuickRouteTarget.WORK, cs))
    }

    @Test
    fun `widget strings xml maintains 1 to 1 Slovak and Czech key parity`() {
        val moduleRoot = sequenceOf(
            File("src/main/res"),
            File("feature/widget/src/main/res"),
        ).firstOrNull { it.isDirectory }
            ?: return

        val skKeys = parseStringKeys(File(moduleRoot, "values/strings.xml"))
        val csKeys = parseStringKeys(File(moduleRoot, "values-cs/strings.xml"))

        assertTrue(skKeys.contains("qs_tile_spojka_label"))
        assertTrue(skKeys.contains("qs_tile_subtitle_home"))
        assertTrue(skKeys.contains("qs_tile_subtitle_work"))
        assertEquals("SK and CS strings.xml keys must match 1:1", skKeys, csKeys)
    }

    private fun parseStringKeys(file: File): Set<String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("string")
        return buildSet {
            for (i in 0 until nodes.length) {
                val name = nodes.item(i)?.attributes?.getNamedItem("name")?.nodeValue
                if (!name.isNullOrBlank()) add(name)
            }
        }
    }
}
