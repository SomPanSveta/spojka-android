package dev.spojka.transit.feature.regions

import org.junit.Assert.assertEquals
import org.junit.Test

class RegionFormattersTest {

    @Test
    fun `stageLabelResId maps internal updater stages to localized resources`() {
        assertEquals(R.string.region_stage_downloading, RegionFormatters.stageLabelResId("downloading_prebuilt"))
        assertEquals(R.string.region_stage_downloading, RegionFormatters.stageLabelResId("downloading_gtfs_zip"))
        assertEquals(R.string.region_stage_decompressing, RegionFormatters.stageLabelResId("decompressing"))
        assertEquals(R.string.region_stage_importing, RegionFormatters.stageLabelResId("importing_gtfs"))
        assertEquals(R.string.region_stage_importing, RegionFormatters.stageLabelResId("stop_times"))
        assertEquals(R.string.region_stage_validating, RegionFormatters.stageLabelResId("validating"))
        assertEquals(R.string.region_stage_complete, RegionFormatters.stageLabelResId("complete"))
        assertEquals(R.string.region_stage_failed, RegionFormatters.stageLabelResId("failed"))
        assertEquals(R.string.region_stage_processing, RegionFormatters.stageLabelResId(null))
        assertEquals(R.string.region_stage_processing, RegionFormatters.stageLabelResId("unknown_stage"))
    }
}
