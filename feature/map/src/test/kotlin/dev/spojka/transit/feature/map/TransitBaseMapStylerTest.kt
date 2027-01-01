package dev.spojka.transit.feature.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TransitBaseMapStylerTest {

    @Test
    fun `Spojka custom layers are never touched regardless of layer kind`() {
        val spojkaLayerIds = listOf(
            "spoj-route-passed-casing",
            "spoj-route-passed-layer",
            "spoj-route-polyline-shadow",
            "spoj-route-polyline-casing",
            "spoj-route-polyline-layer",
            "spoj-route-chevron-layer",
            "spoj-route-stops-circle-layer",
            "spoj-stops-cluster-circle",
            "spoj-stops-cluster-count",
            "spoj-stops-unclustered-circle",
            "spoj-stops-unclustered-label",
            "spoj-selected-stop-halo",
            "spoj-selected-stop-dot",
            "spoj-bikeshare-circle-layer",
            "spoj-bikeshare-count-layer",
            "spoj-vehicles-cluster-circle",
            "spoj-vehicles-cluster-count",
            "spoj-vehicles-bearing-layer",
            "spoj-vehicles-badge-layer",
            "spoj-vehicles-delay-badge-layer",
            "spoj-user-location-halo",
            "spoj-user-location-dot",
            "spoj_delay_p2",
        )

        for (layerId in spojkaLayerIds) {
            assertTrue(TransitBaseMapStyler.isSpojkaCustomLayer(layerId))
            for (kind in BaseLayerKind.entries) {
                assertEquals(
                    "Spojka layer $layerId ($kind) must remain untouched",
                    BaseLayerTuning.Untouched,
                    TransitBaseMapStyler.resolveTuning(layerId, kind),
                )
            }
        }
    }

    @Test
    fun `OpenFreeMap liberty commercial POI clutter is hidden or muted while transit and place labels stay crisp`() {
        assertFalse(TransitBaseMapStyler.isSpojkaCustomLayer("poi_r20"))

        // Dense commercial shop/cafe/restaurant POIs in liberty -> hidden
        assertEquals(
            BaseLayerTuning.Hide,
            TransitBaseMapStyler.resolveTuning("poi_r20", BaseLayerKind.SYMBOL),
        )
        assertEquals(
            BaseLayerTuning.Hide,
            TransitBaseMapStyler.resolveTuning("poi_r7", BaseLayerKind.SYMBOL),
        )
        assertEquals(
            BaseLayerTuning.Hide,
            TransitBaseMapStyler.resolveTuning("poi-level-2", BaseLayerKind.SYMBOL),
        )
        assertEquals(
            BaseLayerTuning.Hide,
            TransitBaseMapStyler.resolveTuning("poi-level-3", BaseLayerKind.SYMBOL),
        )

        // Major rank-1 civic landmarks or mixed fallback POI layer -> gently de-emphasized, not broken
        assertEquals(
            BaseLayerTuning.DeEmphasizeSymbol(
                iconOpacity = TransitBaseMapStyler.MUTED_LANDMARK_POI_ICON_OPACITY,
                textOpacity = TransitBaseMapStyler.MUTED_LANDMARK_POI_TEXT_OPACITY,
            ),
            TransitBaseMapStyler.resolveTuning("poi_r1", BaseLayerKind.SYMBOL),
        )
        // Token boundary check: "poi_business" must NOT falsely match "bus" transit token
        assertEquals(
            BaseLayerTuning.DeEmphasizeSymbol(
                iconOpacity = TransitBaseMapStyler.MUTED_LANDMARK_POI_ICON_OPACITY,
                textOpacity = TransitBaseMapStyler.MUTED_LANDMARK_POI_TEXT_OPACITY,
            ),
            TransitBaseMapStyler.resolveTuning("poi_business", BaseLayerKind.SYMBOL),
        )

        // Transit, airport, place/neighborhood/city labels, street names, and water labels -> crisp & untouched
        val preservedSymbols = listOf(
            "poi_transit",
            "airport",
            "poi_railway_station",
            "poi_bus_stop",
            "highway-name-major",
            "highway-name-minor",
            "highway-name-path",
            "label_other",
            "label_village",
            "label_town",
            "label_city",
            "label_city_capital",
            "waterway_line_label",
            "water_name_point_label",
            "water_name_line_label",
            "housenumber",
        )
        for (id in preservedSymbols) {
            assertEquals(
                "Transit/orientation symbol layer $id must stay crisp and untouched",
                BaseLayerTuning.Untouched,
                TransitBaseMapStyler.resolveTuning(id, BaseLayerKind.SYMBOL),
            )
        }

        // Highway route shields -> softened so car highway numbers don't overpower transit LineBadges
        assertEquals(
            BaseLayerTuning.DeEmphasizeSymbol(
                iconOpacity = TransitBaseMapStyler.MUTED_HIGHWAY_SHIELD_ICON_OPACITY,
                textOpacity = TransitBaseMapStyler.MUTED_HIGHWAY_SHIELD_TEXT_OPACITY,
            ),
            TransitBaseMapStyler.resolveTuning("highway-shield-non-us", BaseLayerKind.SYMBOL),
        )
        assertEquals(
            BaseLayerTuning.DeEmphasizeSymbol(
                iconOpacity = TransitBaseMapStyler.MUTED_HIGHWAY_SHIELD_ICON_OPACITY,
                textOpacity = TransitBaseMapStyler.MUTED_HIGHWAY_SHIELD_TEXT_OPACITY,
            ),
            TransitBaseMapStyler.resolveTuning("road_shield_us", BaseLayerKind.SYMBOL),
        )
    }

    @Test
    fun `OpenFreeMap liberty loud yellow and orange road layers are desaturated while minor streets stay crisp white`() {
        // Motorway fills & casings
        assertEquals(
            BaseLayerTuning.RecolorLine(TransitBaseMapStyler.CALM_MOTORWAY_FILL_HEX),
            TransitBaseMapStyler.resolveTuning("road_motorway", BaseLayerKind.LINE),
        )
        assertEquals(
            BaseLayerTuning.RecolorLine(TransitBaseMapStyler.CALM_MOTORWAY_FILL_HEX),
            TransitBaseMapStyler.resolveTuning("bridge_motorway_link", BaseLayerKind.LINE),
        )
        assertEquals(
            BaseLayerTuning.RecolorLine(TransitBaseMapStyler.CALM_MOTORWAY_TUNNEL_HEX),
            TransitBaseMapStyler.resolveTuning("tunnel_motorway", BaseLayerKind.LINE),
        )
        assertEquals(
            BaseLayerTuning.RecolorLine(TransitBaseMapStyler.CALM_MOTORWAY_CASING_HEX),
            TransitBaseMapStyler.resolveTuning("road_motorway_casing", BaseLayerKind.LINE),
        )

        // Trunk & primary fills & casings
        assertEquals(
            BaseLayerTuning.RecolorLine(TransitBaseMapStyler.CALM_PRIMARY_FILL_HEX),
            TransitBaseMapStyler.resolveTuning("road_trunk_primary", BaseLayerKind.LINE),
        )
        assertEquals(
            BaseLayerTuning.RecolorLine(TransitBaseMapStyler.CALM_PRIMARY_CASING_HEX),
            TransitBaseMapStyler.resolveTuning("bridge_trunk_primary_casing", BaseLayerKind.LINE),
        )

        // Secondary, tertiary, and ramp links
        assertEquals(
            BaseLayerTuning.RecolorLine(TransitBaseMapStyler.CALM_SECONDARY_FILL_HEX),
            TransitBaseMapStyler.resolveTuning("road_secondary_tertiary", BaseLayerKind.LINE),
        )
        assertEquals(
            BaseLayerTuning.RecolorLine(TransitBaseMapStyler.CALM_SECONDARY_CASING_HEX),
            TransitBaseMapStyler.resolveTuning("road_secondary_tertiary_casing", BaseLayerKind.LINE),
        )
        assertEquals(
            BaseLayerTuning.RecolorLine(TransitBaseMapStyler.CALM_SECONDARY_FILL_HEX),
            TransitBaseMapStyler.resolveTuning("road_link", BaseLayerKind.LINE),
        )

        // Minor streets, pedestrian paths, waterways, and park outlines remain untouched
        for (untouchedLine in listOf("road_minor", "road_minor_casing", "road_path_pedestrian", "waterway_river", "park_outline")) {
            assertEquals(
                BaseLayerTuning.Untouched,
                TransitBaseMapStyler.resolveTuning(untouchedLine, BaseLayerKind.LINE),
            )
        }
    }

    @Test
    fun `OpenFreeMap liberty rail and tram track lines remain visible with crisp steel-slate contrast`() {
        val surfaceAndBridgeRailLayers = listOf(
            "road_major_rail",
            "road_major_rail_hatching",
            "road_transit_rail",
            "road_transit_rail_hatching",
            "bridge_major_rail",
            "bridge_transit_rail_hatching",
            "railway_tram",
        )
        for (layerId in surfaceAndBridgeRailLayers) {
            val tuning = TransitBaseMapStyler.resolveTuning(layerId, BaseLayerKind.LINE)
            assertEquals(
                BaseLayerTuning.RecolorLine(
                    lineColorHex = TransitBaseMapStyler.CRISP_RAIL_TRACK_HEX,
                    lineOpacity = 0.95f,
                    ensureVisible = true,
                ),
                tuning,
            )
        }

        val tunnelRail = TransitBaseMapStyler.resolveTuning("tunnel_transit_rail", BaseLayerKind.LINE)
        assertEquals(
            BaseLayerTuning.RecolorLine(
                lineColorHex = TransitBaseMapStyler.CRISP_RAIL_TUNNEL_HEX,
                lineOpacity = 0.72f,
                ensureVisible = true,
            ),
            tunnelRail,
        )
    }

    @Test
    fun `background and 2D-3D buildings are calmed while parks and water fills remain untouched`() {
        assertEquals(
            BaseLayerTuning.RecolorBackground(TransitBaseMapStyler.CALM_BACKGROUND_HEX),
            TransitBaseMapStyler.resolveTuning("background", BaseLayerKind.BACKGROUND),
        )
        assertEquals(
            BaseLayerTuning.RecolorFill(
                fillColorHex = TransitBaseMapStyler.CALM_BUILDING_FILL_HEX,
                fillOpacity = 0.72f,
                fillOutlineColorHex = TransitBaseMapStyler.CALM_BUILDING_OUTLINE_HEX,
            ),
            TransitBaseMapStyler.resolveTuning("building", BaseLayerKind.FILL),
        )
        assertEquals(
            BaseLayerTuning.RecolorFillExtrusion(
                colorHex = TransitBaseMapStyler.CALM_BUILDING_3D_HEX,
                opacity = 0.50f,
            ),
            TransitBaseMapStyler.resolveTuning("building-3d", BaseLayerKind.FILL_EXTRUSION),
        )
        assertEquals(
            BaseLayerTuning.Untouched,
            TransitBaseMapStyler.resolveTuning("park", BaseLayerKind.FILL),
        )
        assertEquals(
            BaseLayerTuning.Untouched,
            TransitBaseMapStyler.resolveTuning("water", BaseLayerKind.FILL),
        )
    }

    @Test
    fun `computeFloatingOverlayBottomPaddingPx provides full navBar plus 84dp clearance on full-bleed map and avoids double-padding`() {
        // Full-bleed map (0px host bottom inset): navBar (72px) + 84dp (252px) = 324px
        assertEquals(
            324,
            computeFloatingOverlayBottomPaddingPx(
                navBarInsetPx = 72,
                pillClearancePx = 252,
                minClearancePx = 48,
                alreadyInsetFromWindowBottomPx = 0,
            ),
        )

        // Pre-padded host (e.g. 300px already inset from window bottom): clamps cleanly to minClearancePx (48px)
        assertEquals(
            48,
            computeFloatingOverlayBottomPaddingPx(
                navBarInsetPx = 72,
                pillClearancePx = 252,
                minClearancePx = 48,
                alreadyInsetFromWindowBottomPx = 300,
            ),
        )
    }

    @Test
    fun `dark theme recolors background, water, parks, buildings, roads, rails, and labels while keeping Spojka layers untouched`() {
        assertEquals(
            BaseLayerTuning.Untouched,
            TransitBaseMapStyler.resolveTuning("spoj-vehicles-badge-layer", BaseLayerKind.SYMBOL, isDarkTheme = true),
        )
        assertEquals(
            BaseLayerTuning.RecolorBackground(TransitBaseMapStyler.DARK_BACKGROUND_HEX),
            TransitBaseMapStyler.resolveTuning("background", BaseLayerKind.BACKGROUND, isDarkTheme = true),
        )
        assertEquals(
            BaseLayerTuning.RecolorFill(TransitBaseMapStyler.DARK_WATER_FILL_HEX),
            TransitBaseMapStyler.resolveTuning("water", BaseLayerKind.FILL, isDarkTheme = true),
        )
        assertEquals(
            BaseLayerTuning.RecolorFill(TransitBaseMapStyler.DARK_PARK_FILL_HEX, fillOpacity = 0.82f),
            TransitBaseMapStyler.resolveTuning("park", BaseLayerKind.FILL, isDarkTheme = true),
        )
        assertEquals(
            BaseLayerTuning.RecolorFill(
                fillColorHex = TransitBaseMapStyler.DARK_BUILDING_FILL_HEX,
                fillOpacity = 0.85f,
                fillOutlineColorHex = TransitBaseMapStyler.DARK_BUILDING_OUTLINE_HEX,
            ),
            TransitBaseMapStyler.resolveTuning("building", BaseLayerKind.FILL, isDarkTheme = true),
        )
        assertEquals(
            BaseLayerTuning.RecolorLine(TransitBaseMapStyler.DARK_MOTORWAY_FILL_HEX),
            TransitBaseMapStyler.resolveTuning("road_motorway", BaseLayerKind.LINE, isDarkTheme = true),
        )
        assertEquals(
            BaseLayerTuning.RecolorLine(TransitBaseMapStyler.DARK_MINOR_ROAD_HEX),
            TransitBaseMapStyler.resolveTuning("road_minor", BaseLayerKind.LINE, isDarkTheme = true),
        )
        assertEquals(
            BaseLayerTuning.RecolorLine(
                lineColorHex = TransitBaseMapStyler.DARK_RAIL_TRACK_HEX,
                lineOpacity = 0.95f,
                ensureVisible = true,
            ),
            TransitBaseMapStyler.resolveTuning("road_major_rail", BaseLayerKind.LINE, isDarkTheme = true),
        )
        assertEquals(
            BaseLayerTuning.Hide,
            TransitBaseMapStyler.resolveTuning("poi_r20", BaseLayerKind.SYMBOL, isDarkTheme = true),
        )
        assertEquals(
            BaseLayerTuning.RecolorSymbol(
                textColorHex = TransitBaseMapStyler.DARK_SYMBOL_SECONDARY_TEXT_HEX,
                textHaloColorHex = TransitBaseMapStyler.DARK_SYMBOL_HALO_HEX,
                textHaloWidth = 1.2f,
                iconOpacity = TransitBaseMapStyler.MUTED_LANDMARK_POI_ICON_OPACITY,
                textOpacity = TransitBaseMapStyler.MUTED_LANDMARK_POI_TEXT_OPACITY,
            ),
            TransitBaseMapStyler.resolveTuning("poi_r1", BaseLayerKind.SYMBOL, isDarkTheme = true),
        )
        assertEquals(
            BaseLayerTuning.RecolorSymbol(
                textColorHex = TransitBaseMapStyler.DARK_SYMBOL_PRIMARY_TEXT_HEX,
                textHaloColorHex = TransitBaseMapStyler.DARK_SYMBOL_HALO_HEX,
                textHaloWidth = 1.5f,
            ),
            TransitBaseMapStyler.resolveTuning("label_city", BaseLayerKind.SYMBOL, isDarkTheme = true),
        )
        assertEquals(
            BaseLayerTuning.RecolorSymbol(
                textColorHex = TransitBaseMapStyler.DARK_SYMBOL_PRIMARY_TEXT_HEX,
                textHaloColorHex = TransitBaseMapStyler.DARK_SYMBOL_HALO_HEX,
                textHaloWidth = 1.5f,
            ),
            TransitBaseMapStyler.resolveTuning("poi_transit", BaseLayerKind.SYMBOL, isDarkTheme = true),
        )
    }

    @Test
    fun `MapThemePreference resolves AUTO, LIGHT, DARK overrides and toggles cleanly`() {
        assertEquals(MapThemeOverride.AUTO, MapThemePreference.parse(null))
        assertEquals(MapThemeOverride.AUTO, MapThemePreference.parse("invalid"))
        assertEquals(MapThemeOverride.LIGHT, MapThemePreference.parse("light"))
        assertEquals(MapThemeOverride.DARK, MapThemePreference.parse("DARK"))

        assertEquals(true, MapThemePreference.resolveIsDark(MapThemeOverride.AUTO, isDarkAppTheme = true))
        assertEquals(false, MapThemePreference.resolveIsDark(MapThemeOverride.AUTO, isDarkAppTheme = false))
        assertEquals(false, MapThemePreference.resolveIsDark(MapThemeOverride.LIGHT, isDarkAppTheme = true))
        assertEquals(true, MapThemePreference.resolveIsDark(MapThemeOverride.DARK, isDarkAppTheme = false))

        assertEquals(MapThemeOverride.LIGHT, MapThemePreference.toggle(MapThemeOverride.AUTO, isDarkAppTheme = true))
        assertEquals(MapThemeOverride.AUTO, MapThemePreference.toggle(MapThemeOverride.LIGHT, isDarkAppTheme = true))
        assertEquals(MapThemeOverride.DARK, MapThemePreference.toggle(MapThemeOverride.AUTO, isDarkAppTheme = false))
        assertEquals(MapThemeOverride.AUTO, MapThemePreference.toggle(MapThemeOverride.DARK, isDarkAppTheme = false))
    }
}
