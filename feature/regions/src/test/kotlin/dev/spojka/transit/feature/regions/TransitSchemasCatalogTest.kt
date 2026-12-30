package dev.spojka.transit.feature.regions

import dev.spojka.transit.data.gtfs.RegionRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TransitSchemasCatalogTest {

    @Test
    fun `catalog contains all 5 required CZ and SK offline schemas with unique IDs`() {
        val schemas = TransitSchemasCatalog.allSchemas
        assertEquals(5, schemas.size)

        val ids = schemas.map { it.id }.toSet()
        assertEquals(
            setOf(
                TransitSchemasCatalog.SCHEMA_BRNO_NIGHT,
                TransitSchemasCatalog.SCHEMA_BRNO_TRAMS,
                TransitSchemasCatalog.SCHEMA_PRAHA_METRO,
                TransitSchemasCatalog.SCHEMA_BRATISLAVA_TRAMS,
                TransitSchemasCatalog.SCHEMA_TRENCIN_MHD,
            ),
            ids,
        )
    }

    @Test
    fun `every schema has non-empty lines stations segments and valid references`() {
        TransitSchemasCatalog.allSchemas.forEach { schema ->
            assertTrue("${schema.id} must have lines", schema.lines.isNotEmpty())
            assertTrue("${schema.id} must have stations", schema.stations.isNotEmpty())
            assertTrue("${schema.id} must have segments", schema.segments.isNotEmpty())

            val stationIds = schema.stations.map { it.id }.toSet()
            assertEquals("Duplicate station IDs in ${schema.id}", schema.stations.size, stationIds.size)

            val lineIds = schema.lines.map { it.id }.toSet()
            assertEquals("Duplicate line IDs in ${schema.id}", schema.lines.size, lineIds.size)

            schema.segments.forEach { segment ->
                assertTrue(
                    "Unknown fromStationId ${segment.fromStationId} in ${schema.id}",
                    segment.fromStationId in stationIds,
                )
                assertTrue(
                    "Unknown toStationId ${segment.toStationId} in ${schema.id}",
                    segment.toStationId in stationIds,
                )
                assertTrue(
                    "Unknown lineId ${segment.lineId} in ${schema.id}",
                    segment.lineId in lineIds,
                )
            }
        }
    }

    @Test
    fun `all station and segment viaPoint coordinates are normalized in 0f to 1f`() {
        TransitSchemasCatalog.allSchemas.forEach { schema ->
            schema.stations.forEach { station ->
                assertTrue(
                    "${schema.id}/${station.id} x=${station.x} out of [0,1]",
                    station.x in 0f..1f,
                )
                assertTrue(
                    "${schema.id}/${station.id} y=${station.y} out of [0,1]",
                    station.y in 0f..1f,
                )
            }
            schema.segments.forEach { segment ->
                segment.viaPoints.forEach { (vx, vy) ->
                    assertTrue("${schema.id} viaPoint x=$vx out of [0,1]", vx in 0f..1f)
                    assertTrue("${schema.id} viaPoint y=$vy out of [0,1]", vy in 0f..1f)
                }
            }
        }
    }

    @Test
    fun `defaultSchemaForRegion matches each active region ID and falls back safely`() {
        assertEquals(
            RegionRegistry.REGION_BRNO_JMK,
            TransitSchemasCatalog.defaultSchemaForRegion(RegionRegistry.REGION_BRNO_JMK).regionId,
        )
        assertEquals(2, TransitSchemasCatalog.schemasForRegion(RegionRegistry.REGION_BRNO_JMK).size)

        assertEquals(
            TransitSchemasCatalog.SCHEMA_PRAHA_METRO,
            TransitSchemasCatalog.defaultSchemaForRegion(RegionRegistry.REGION_CZ_PRAHA_PID).id,
        )
        assertEquals(
            TransitSchemasCatalog.SCHEMA_BRATISLAVA_TRAMS,
            TransitSchemasCatalog.defaultSchemaForRegion(RegionRegistry.REGION_SK_BRATISLAVA_IDSBK).id,
        )
        assertEquals(
            TransitSchemasCatalog.SCHEMA_TRENCIN_MHD,
            TransitSchemasCatalog.defaultSchemaForRegion(RegionRegistry.REGION_TRENCIN_TSK).id,
        )

        // Fallback for null or unknown regions
        assertNotNull(TransitSchemasCatalog.defaultSchemaForRegion(null))
        assertEquals(
            TransitSchemasCatalog.allSchemas.first().id,
            TransitSchemasCatalog.defaultSchemaForRegion("unknown_region").id,
        )
    }

    @Test
    fun `all schemas provide non-blank localized SK and CS titles subtitles and notes`() {
        TransitSchemasCatalog.allSchemas.forEach { schema ->
            assertTrue("${schema.id} sk title blank", schema.title.forLocale("sk").isNotBlank())
            assertTrue("${schema.id} cs title blank", schema.title.forLocale("cs").isNotBlank())
            assertTrue("${schema.id} sk shortTitle blank", schema.shortTitle.forLocale("sk").isNotBlank())
            assertTrue("${schema.id} cs shortTitle blank", schema.shortTitle.forLocale("cs").isNotBlank())
            assertTrue("${schema.id} sk subtitle blank", schema.subtitle.forLocale("sk").isNotBlank())
            assertTrue("${schema.id} cs subtitle blank", schema.subtitle.forLocale("cs").isNotBlank())
            assertTrue("${schema.id} sk footerNote blank", schema.footerNote.forLocale("sk").isNotBlank())
            assertTrue("${schema.id} cs footerNote blank", schema.footerNote.forLocale("cs").isNotBlank())
        }

        // Verify distinct SK vs CS phrasing on Czech/Slovak localized titles
        assertTrue(TransitSchemasCatalog.brnoNightHub.title.forLocale("sk").contains("Nočné rozjazdy"))
        assertTrue(TransitSchemasCatalog.brnoNightHub.title.forLocale("cs").contains("Noční rozjezdy"))
        assertTrue(TransitSchemasCatalog.brnoBackboneTrams.title.forLocale("sk").contains("električky"))
        assertTrue(TransitSchemasCatalog.brnoBackboneTrams.title.forLocale("cs").contains("tramvaje"))
        assertTrue(TransitSchemasCatalog.bratislavaTrams.title.forLocale("sk").contains("Električkové"))
        assertTrue(TransitSchemasCatalog.bratislavaTrams.title.forLocale("cs").contains("Tramvajové"))
        assertTrue(TransitSchemasCatalog.trencinMhd.title.forLocale("sk").contains("Hlavné"))
        assertTrue(TransitSchemasCatalog.trencinMhd.title.forLocale("cs").contains("Hlavní"))
    }

    @Test
    fun `key network details match real CZ and SK specifications`() {
        // Brno Night: all N89-N99 lines & Hlavní nádraží hub
        val nightCodes = TransitSchemasCatalog.brnoNightHub.lines.map { it.code }.toSet()
        assertEquals((89..99).map { "N$it" }.toSet(), nightCodes)
        assertTrue(TransitSchemasCatalog.brnoNightHub.stationById("hlavni_nadrazi")?.isHub == true)

        // Brno Trams: key corridors present
        val brnoTramNames = TransitSchemasCatalog.brnoBackboneTrams.stations.map { it.name }.joinToString("|")
        listOf(
            "Hlavní nádraží", "Česká", "Mendlovo náměstí", "Moravské náměstí",
            "Stará osada", "Bystrc", "Královo Pole", "Technologický park", "Komárov", "Líšeň",
        ).forEach { expected ->
            assertTrue("Missing Brno tram station $expected", brnoTramNames.contains(expected))
        }

        // Praha Metro: exact official colors & transfer hubs + Airport/Hlavní nádraží note
        val praha = TransitSchemasCatalog.prahaMetro
        assertEquals(0xFF00A562L, praha.lineById("metro_a")?.colorHex)
        assertEquals(0xFFF8B322L, praha.lineById("metro_b")?.colorHex)
        assertEquals(0xFFCF003DL, praha.lineById("metro_c")?.colorHex)
        assertTrue(praha.stationById("mustek")?.isHub == true)
        assertTrue(praha.stationById("muzeum")?.isHub == true)
        assertTrue(praha.stationById("florenc")?.isHub == true)
        assertNotNull(praha.stationById("hlavni_nadrazi"))
        assertTrue(praha.footerNote.forLocale("cs").contains("Letiště"))
        assertTrue(praha.footerNote.forLocale("sk").contains("Letisko"))

        // Bratislava Trams: lines 1, 3, 4, 9 & key stations
        val ba = TransitSchemasCatalog.bratislavaTrams
        assertEquals(setOf("1", "3", "4", "9"), ba.lines.map { it.code }.toSet())
        val baNames = ba.stations.map { it.name }.joinToString("|")
        listOf(
            "Hlavná stanica", "Petržalka", "Rača", "Ružinov",
            "Dúbravka", "Karlova Ves", "Zlaté piesky", "Šafárikovo nám.", "Kamenné nám.",
        ).forEach { expected ->
            assertTrue("Missing Bratislava station $expected", baNames.contains(expected))
        }

        // Trenčín MHD: key stations
        val tnNames = TransitSchemasCatalog.trencinMhd.stations.map { it.name }.joinToString("|")
        listOf(
            "Železničná stanica", "Autobusová stanica", "Sihoť", "Juh",
            "Zlatovce", "Zámostie", "Kubrá", "Biskupice",
        ).forEach { expected ->
            assertTrue("Missing Trenčín station $expected", tnNames.contains(expected))
        }
    }
}
