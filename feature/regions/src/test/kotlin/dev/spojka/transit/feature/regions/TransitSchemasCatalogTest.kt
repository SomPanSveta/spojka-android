package dev.spojka.transit.feature.regions

import dev.spojka.transit.data.gtfs.RegionRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TransitSchemasCatalogTest {

    @Test
    fun `catalog exposes all 18 verified official carrier PDF schemas with unique IDs`() {
        val schemas = TransitSchemasCatalog.allSchemas
        assertEquals(18, schemas.size)

        val ids = schemas.map { it.id }.toSet()
        assertEquals(schemas.size, ids.size)
        assertTrue(TransitSchemasCatalog.SCHEMA_BRNO_NIGHT in ids)
        assertTrue(TransitSchemasCatalog.SCHEMA_BRNO_DAY in ids)
        assertTrue(TransitSchemasCatalog.SCHEMA_JMK_FULL in ids)
        assertTrue(TransitSchemasCatalog.SCHEMA_BRNO_HUB_HLAVNI_DAY in ids)
        assertTrue(TransitSchemasCatalog.SCHEMA_BRNO_HUB_HLAVNI_NIGHT in ids)
        assertTrue(TransitSchemasCatalog.SCHEMA_BRNO_HUB_CESKA in ids)
        assertTrue(TransitSchemasCatalog.SCHEMA_BRNO_HUB_MENDLOVO in ids)
        assertTrue(TransitSchemasCatalog.SCHEMA_BRNO_HUB_STARA_OSADA in ids)
        assertTrue(TransitSchemasCatalog.SCHEMA_BRNO_HUB_ZVONARKA in ids)
        assertTrue(TransitSchemasCatalog.SCHEMA_PRAHA_METRO in ids)
        assertTrue(TransitSchemasCatalog.SCHEMA_BRATISLAVA_DAY in ids)
        assertTrue(TransitSchemasCatalog.SCHEMA_TRENCIN_MHD_2027 in ids)
        assertTrue(TransitSchemasCatalog.SCHEMA_TRENCIN_MHD in ids)
        assertTrue(TransitSchemasCatalog.SCHEMA_TRENCIN_GUARANTEED_TRANSFERS in ids)
    }

    @Test
    fun `every schema has valid HTTPS PDF URL, attribution, and localized SK CS strings`() {
        TransitSchemasCatalog.allSchemas.forEach { schema ->
            assertTrue("${schema.id} URL must be HTTPS", schema.pdfUrl.startsWith("https://"))
            val isDirectPdf = schema.pdfUrl.endsWith(".pdf") ||
                schema.pdfUrl.startsWith("https://www.idsjmk.cz/api/document-download/")
            assertTrue("${schema.id} URL must serve a verified PDF", isDirectPdf)
            assertTrue("${schema.id} attribution blank", schema.carrierAttribution.isNotBlank())
            assertTrue("${schema.id} size label blank", schema.approximateSizeLabel.isNotBlank())
            assertTrue("${schema.id} sk title blank", schema.title.forLocale("sk").isNotBlank())
            assertTrue("${schema.id} cs title blank", schema.title.forLocale("cs").isNotBlank())
            assertTrue("${schema.id} sk shortTitle blank", schema.shortTitle.forLocale("sk").isNotBlank())
            assertTrue("${schema.id} cs shortTitle blank", schema.shortTitle.forLocale("cs").isNotBlank())
            assertTrue("${schema.id} sk subtitle blank", schema.subtitle.forLocale("sk").isNotBlank())
            assertTrue("${schema.id} cs subtitle blank", schema.subtitle.forLocale("cs").isNotBlank())
        }
    }

    @Test
    fun `defaultSchemaForRegion and orderedForRegion prioritize active region and fall back safely`() {
        assertEquals(
            TransitSchemasCatalog.SCHEMA_BRNO_DAY,
            TransitSchemasCatalog.defaultSchemaForRegion(RegionRegistry.REGION_BRNO_JMK).id,
        )
        val brnoSchemas = TransitSchemasCatalog.schemasForRegion(RegionRegistry.REGION_BRNO_JMK)
        assertEquals(9, brnoSchemas.size)
        assertTrue(
            brnoSchemas.indexOfFirst { it.id == TransitSchemasCatalog.SCHEMA_BRNO_DAY } <
                brnoSchemas.indexOfFirst { it.id == TransitSchemasCatalog.SCHEMA_BRNO_NIGHT },
        )

        assertEquals(
            TransitSchemasCatalog.SCHEMA_PRAHA_METRO,
            TransitSchemasCatalog.defaultSchemaForRegion(RegionRegistry.REGION_CZ_PRAHA_PID).id,
        )
        assertEquals(3, TransitSchemasCatalog.schemasForRegion(RegionRegistry.REGION_CZ_PRAHA_PID).size)

        assertEquals(
            TransitSchemasCatalog.SCHEMA_BRATISLAVA_DAY,
            TransitSchemasCatalog.defaultSchemaForRegion(RegionRegistry.REGION_SK_BRATISLAVA_IDSBK).id,
        )
        assertEquals(3, TransitSchemasCatalog.schemasForRegion(RegionRegistry.REGION_SK_BRATISLAVA_IDSBK).size)

        assertEquals(
            TransitSchemasCatalog.SCHEMA_TRENCIN_MHD_2027,
            TransitSchemasCatalog.defaultSchemaForRegion(RegionRegistry.REGION_TRENCIN_TSK).id,
        )
        assertEquals(3, TransitSchemasCatalog.schemasForRegion(RegionRegistry.REGION_TRENCIN_TSK).size)

        val orderedPraha = TransitSchemasCatalog.orderedForRegion(RegionRegistry.REGION_CZ_PRAHA_PID)
        assertEquals(18, orderedPraha.size)
        assertEquals(RegionRegistry.REGION_CZ_PRAHA_PID, orderedPraha.first().regionId)

        assertNotNull(TransitSchemasCatalog.defaultSchemaForRegion(null))
        assertEquals(
            TransitSchemasCatalog.allSchemas.first().id,
            TransitSchemasCatalog.defaultSchemaForRegion("unknown_region").id,
        )
    }
}
