package dev.spojka.transit.feature.map

import java.util.Locale
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.BackgroundLayer
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillExtrusionLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.Layer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer

internal enum class BaseLayerKind {
    BACKGROUND,
    FILL,
    FILL_EXTRUSION,
    LINE,
    SYMBOL,
    CIRCLE,
    OTHER,
}

internal sealed interface BaseLayerTuning {
    data object Untouched : BaseLayerTuning
    data object Hide : BaseLayerTuning
    data class DeEmphasizeSymbol(
        val iconOpacity: Float,
        val textOpacity: Float,
    ) : BaseLayerTuning
    data class RecolorBackground(
        val colorHex: String,
    ) : BaseLayerTuning
    data class RecolorFill(
        val fillColorHex: String,
        val fillOpacity: Float? = null,
        val fillOutlineColorHex: String? = null,
    ) : BaseLayerTuning
    data class RecolorFillExtrusion(
        val colorHex: String,
        val opacity: Float,
    ) : BaseLayerTuning
    data class RecolorLine(
        val lineColorHex: String,
        val lineOpacity: Float? = null,
        val ensureVisible: Boolean = false,
    ) : BaseLayerTuning
}

/**
 * Pure-Kotlin rule engine and safe MapLibre [Style] post-processor that transforms OpenFreeMap
 * `liberty` into a calm, desaturated "transit-first" canvas:
 * - Hides dense commercial POI clutter (`poi_r7`, `poi_r20`) and gently mutes rank-1 civic POIs
 *   (`poi_r1`) while keeping `poi_transit`, `airport`, city/neighborhood labels, road names,
 *   water names, and parks crisp and legible.
 * - Softens loud yellow/orange motorway, trunk, primary, secondary, and link road fills & casings
 *   into a neutral architectural slate palette (`#D7DFE9` / `#E2E6EC` / `#ECEFF4`) and calms 2D/3D
 *   building footprints so Spojka's colored route polylines and live vehicle badges pop with maximum contrast.
 * - Enhances base railway & tram track lines (`*rail*` / `*transit*` [LineLayer]s) so trains and
 *   trams visibly ride on crisp steel-slate rails.
 * - Explicitly ignores all Spojka custom layers (`"spoj-*"` / `"spoj_*"`).
 */
internal object TransitBaseMapStyler {
    const val CALM_BACKGROUND_HEX = "#F4F6F9"
    const val CALM_RESIDENTIAL_FILL_HEX = "#ECEFF4"
    const val CALM_BUILDING_FILL_HEX = "#E7EBF0"
    const val CALM_BUILDING_OUTLINE_HEX = "#D9DFE7"
    const val CALM_BUILDING_3D_HEX = "#E5E9F0"

    const val CALM_MOTORWAY_FILL_HEX = "#D7DFE9"
    const val CALM_MOTORWAY_TUNNEL_HEX = "#E5E9F0"
    const val CALM_MOTORWAY_CASING_HEX = "#C2CAD6"

    const val CALM_PRIMARY_FILL_HEX = "#E2E6EC"
    const val CALM_PRIMARY_TUNNEL_HEX = "#ECEFF4"
    const val CALM_PRIMARY_CASING_HEX = "#C9D1DC"

    const val CALM_SECONDARY_FILL_HEX = "#ECEFF4"
    const val CALM_SECONDARY_TUNNEL_HEX = "#F1F4F8"
    const val CALM_SECONDARY_CASING_HEX = "#D0D7E0"

    const val CRISP_RAIL_TRACK_HEX = "#7E8DA1"
    const val CRISP_RAIL_TUNNEL_HEX = "#9AA7B8"

    const val MUTED_LANDMARK_POI_ICON_OPACITY = 0.30f
    const val MUTED_LANDMARK_POI_TEXT_OPACITY = 0.35f
    const val MUTED_HIGHWAY_SHIELD_ICON_OPACITY = 0.50f
    const val MUTED_HIGHWAY_SHIELD_TEXT_OPACITY = 0.55f

    private val TOKEN_SPLIT_REGEX = Regex("[^a-z0-9]+")

    private val TRANSIT_SYMBOL_TOKENS = setOf(
        "transit",
        "rail",
        "railway",
        "train",
        "tram",
        "subway",
        "metro",
        "lightrail",
        "monorail",
        "funicular",
        "ferry",
        "bus",
        "trolleybus",
        "station",
        "stop",
        "platform",
        "halt",
        "aeroway",
        "aerodrome",
        "airport",
        "heliport",
    )

    private val HIDEABLE_COMMERCIAL_POI_TOKENS = setOf(
        "r7",
        "r15",
        "r20",
        "r30",
        "commercial",
        "shop",
        "shops",
        "retail",
        "food",
        "restaurant",
        "cafe",
        "bar",
        "entertainment",
        "lodging",
        "detail",
        "minor",
    )

    private val RAIL_TRACK_LINE_TOKENS = setOf(
        "rail",
        "railway",
        "tram",
        "subway",
        "metro",
        "transit",
        "lightrail",
        "funicular",
    )

    fun isSpojkaCustomLayer(layerId: String): Boolean {
        val normalized = layerId.trim().lowercase(Locale.ROOT)
        return normalized.startsWith("spoj-") || normalized.startsWith("spoj_")
    }

    fun resolveTuning(layerId: String, kind: BaseLayerKind): BaseLayerTuning {
        val normalized = layerId.trim().lowercase(Locale.ROOT)
        if (normalized.isEmpty() || isSpojkaCustomLayer(normalized)) {
            return BaseLayerTuning.Untouched
        }
        val tokens = normalized.split(TOKEN_SPLIT_REGEX).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return BaseLayerTuning.Untouched

        return when (kind) {
            BaseLayerKind.BACKGROUND -> {
                if (normalized == "background" || tokens.first() == "background") {
                    BaseLayerTuning.RecolorBackground(CALM_BACKGROUND_HEX)
                } else {
                    BaseLayerTuning.Untouched
                }
            }

            BaseLayerKind.FILL -> resolveFillTuning(normalized, tokens)

            BaseLayerKind.FILL_EXTRUSION -> {
                if ("building" in tokens) {
                    BaseLayerTuning.RecolorFillExtrusion(
                        colorHex = CALM_BUILDING_3D_HEX,
                        opacity = 0.50f,
                    )
                } else {
                    BaseLayerTuning.Untouched
                }
            }

            BaseLayerKind.LINE -> resolveLineTuning(tokens)

            BaseLayerKind.SYMBOL -> resolveSymbolTuning(tokens)

            BaseLayerKind.CIRCLE,
            BaseLayerKind.OTHER -> BaseLayerTuning.Untouched
        }
    }

    private fun resolveFillTuning(normalized: String, tokens: List<String>): BaseLayerTuning {
        if (normalized == "building" || tokens.first() == "building") {
            return BaseLayerTuning.RecolorFill(
                fillColorHex = CALM_BUILDING_FILL_HEX,
                fillOpacity = 0.72f,
                fillOutlineColorHex = CALM_BUILDING_OUTLINE_HEX,
            )
        }
        if ("landuse" in tokens && "residential" in tokens) {
            return BaseLayerTuning.RecolorFill(
                fillColorHex = CALM_RESIDENTIAL_FILL_HEX,
                fillOpacity = 0.45f,
            )
        }
        return BaseLayerTuning.Untouched
    }

    private fun resolveLineTuning(tokens: List<String>): BaseLayerTuning {
        val isTunnel = "tunnel" in tokens
        val isCasing = "casing" in tokens

        // 1. Keep and crisp up railway & tram track alignments (`road_major_rail`, `road_transit_rail`, etc.)
        if (tokens.any { it in RAIL_TRACK_LINE_TOKENS }) {
            return if (isTunnel) {
                BaseLayerTuning.RecolorLine(
                    lineColorHex = CRISP_RAIL_TUNNEL_HEX,
                    lineOpacity = 0.72f,
                    ensureVisible = true,
                )
            } else {
                BaseLayerTuning.RecolorLine(
                    lineColorHex = CRISP_RAIL_TRACK_HEX,
                    lineOpacity = 0.95f,
                    ensureVisible = true,
                )
            }
        }

        // 2. Desaturate loud orange/yellow highway, arterial, and secondary road casings & fills
        if ("motorway" in tokens) {
            return when {
                isCasing -> BaseLayerTuning.RecolorLine(lineColorHex = CALM_MOTORWAY_CASING_HEX)
                isTunnel -> BaseLayerTuning.RecolorLine(lineColorHex = CALM_MOTORWAY_TUNNEL_HEX)
                else -> BaseLayerTuning.RecolorLine(lineColorHex = CALM_MOTORWAY_FILL_HEX)
            }
        }
        if ("trunk" in tokens || "primary" in tokens) {
            return when {
                isCasing -> BaseLayerTuning.RecolorLine(lineColorHex = CALM_PRIMARY_CASING_HEX)
                isTunnel -> BaseLayerTuning.RecolorLine(lineColorHex = CALM_PRIMARY_TUNNEL_HEX)
                else -> BaseLayerTuning.RecolorLine(lineColorHex = CALM_PRIMARY_FILL_HEX)
            }
        }
        if ("secondary" in tokens || "tertiary" in tokens || "link" in tokens) {
            return when {
                isCasing -> BaseLayerTuning.RecolorLine(lineColorHex = CALM_SECONDARY_CASING_HEX)
                isTunnel -> BaseLayerTuning.RecolorLine(lineColorHex = CALM_SECONDARY_TUNNEL_HEX)
                else -> BaseLayerTuning.RecolorLine(lineColorHex = CALM_SECONDARY_FILL_HEX)
            }
        }

        return BaseLayerTuning.Untouched
    }

    private fun resolveSymbolTuning(tokens: List<String>): BaseLayerTuning {
        // 1. Always preserve transit, rail, station, bus, tram, subway, ferry, and airport labels
        if (tokens.any { it in TRANSIT_SYMBOL_TOKENS }) {
            return BaseLayerTuning.Untouched
        }

        // 2. De-clutter non-transit commercial POI layers (`poi_r20`, `poi_r7`, `poi-level-2/3`, `poi_r1`)
        if ("poi" in tokens || "pois" in tokens) {
            val isSubtleLandmarkLevel = "level" in tokens && ("2" in tokens || "3" in tokens)
            return if (isSubtleLandmarkLevel || tokens.any { it in HIDEABLE_COMMERCIAL_POI_TOKENS }) {
                BaseLayerTuning.Hide
            } else {
                BaseLayerTuning.DeEmphasizeSymbol(
                    iconOpacity = MUTED_LANDMARK_POI_ICON_OPACITY,
                    textOpacity = MUTED_LANDMARK_POI_TEXT_OPACITY,
                )
            }
        }

        // 3. Soften highway shields so car route numbers don't compete with Spojka transit LineBadges
        if ("shield" in tokens) {
            return BaseLayerTuning.DeEmphasizeSymbol(
                iconOpacity = MUTED_HIGHWAY_SHIELD_ICON_OPACITY,
                textOpacity = MUTED_HIGHWAY_SHIELD_TEXT_OPACITY,
            )
        }

        // 4. Keep place/neighborhood/city names, road names, house numbers, water names, and park labels crisp
        return BaseLayerTuning.Untouched
    }

    fun applyToStyle(style: Style) {
        val layers = runCatching { style.layers }.getOrDefault(emptyList())
        for (layer in layers) {
            runCatching {
                applyToLayer(layer)
            }
        }
    }

    private fun applyToLayer(layer: Layer) {
        val layerId = layer.id ?: return
        val kind = when (layer) {
            is BackgroundLayer -> BaseLayerKind.BACKGROUND
            is FillLayer -> BaseLayerKind.FILL
            is FillExtrusionLayer -> BaseLayerKind.FILL_EXTRUSION
            is LineLayer -> BaseLayerKind.LINE
            is SymbolLayer -> BaseLayerKind.SYMBOL
            is CircleLayer -> BaseLayerKind.CIRCLE
            else -> BaseLayerKind.OTHER
        }
        when (val tuning = resolveTuning(layerId, kind)) {
            BaseLayerTuning.Untouched -> Unit
            BaseLayerTuning.Hide -> {
                layer.setProperties(PropertyFactory.visibility(Property.NONE))
            }
            is BaseLayerTuning.DeEmphasizeSymbol -> {
                (layer as? SymbolLayer)?.setProperties(
                    PropertyFactory.iconOpacity(tuning.iconOpacity),
                    PropertyFactory.textOpacity(tuning.textOpacity),
                )
            }
            is BaseLayerTuning.RecolorBackground -> {
                (layer as? BackgroundLayer)?.setProperties(
                    PropertyFactory.backgroundColor(tuning.colorHex),
                )
            }
            is BaseLayerTuning.RecolorFill -> {
                val fillLayer = layer as? FillLayer ?: return
                fillLayer.setProperties(PropertyFactory.fillColor(tuning.fillColorHex))
                if (tuning.fillOpacity != null) {
                    fillLayer.setProperties(PropertyFactory.fillOpacity(tuning.fillOpacity))
                }
                if (tuning.fillOutlineColorHex != null) {
                    fillLayer.setProperties(PropertyFactory.fillOutlineColor(tuning.fillOutlineColorHex))
                }
            }
            is BaseLayerTuning.RecolorFillExtrusion -> {
                (layer as? FillExtrusionLayer)?.setProperties(
                    PropertyFactory.fillExtrusionColor(tuning.colorHex),
                    PropertyFactory.fillExtrusionOpacity(tuning.opacity),
                )
            }
            is BaseLayerTuning.RecolorLine -> {
                val lineLayer = layer as? LineLayer ?: return
                if (tuning.ensureVisible) {
                    lineLayer.setProperties(PropertyFactory.visibility(Property.VISIBLE))
                }
                lineLayer.setProperties(PropertyFactory.lineColor(tuning.lineColorHex))
                if (tuning.lineOpacity != null) {
                    lineLayer.setProperties(PropertyFactory.lineOpacity(tuning.lineOpacity))
                }
            }
        }
    }
}
