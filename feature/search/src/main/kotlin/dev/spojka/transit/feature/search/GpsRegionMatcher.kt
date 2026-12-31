package dev.spojka.transit.feature.search

import dev.spojka.transit.core.model.BoundingBox
import dev.spojka.transit.core.model.GeoCoordinates
import dev.spojka.transit.core.model.RegionDefinition

/**
 * Decision produced by [GpsRegionMatcher] for automatic GPS-based region switching
 * and uninstalled region discovery.
 */
sealed interface GpsRegionMatchDecision {
    /**
     * Coordinates are invalid or fall inside the currently active region's [BoundingBox].
     * Never overrides an intentionally selected nationwide pack (e.g. `cz_national_rail`)
     * while the user remains within its bounding box.
     */
    data object KeepActive : GpsRegionMatchDecision

    /**
     * Coordinates are outside the active region's [BoundingBox] and match at least one
     * installed region — automatically switch to [targetRegion].
     */
    data class AutoSwitchToInstalled(
        val targetRegion: RegionDefinition,
    ) : GpsRegionMatchDecision

    /**
     * Coordinates are outside the active region's [BoundingBox], no installed region covers
     * them, and an uninstalled region in `RegionRegistry` covers them — suggest installing
     * [suggestedRegion].
     */
    data class SuggestUninstalled(
        val suggestedRegion: RegionDefinition,
    ) : GpsRegionMatchDecision

    /**
     * Coordinates are outside all enabled regions in `RegionRegistry`.
     */
    data object OutsideAllRegions : GpsRegionMatchDecision
}

/**
 * Pure-Kotlin geographic matcher ranking `RegionDefinition`s covering `(lat, lon)`.
 *
 * Specificity rules:
 * 1. Regional / city transit packs (non-`national` ID and smaller bounding-box span) ALWAYS
 *    outrank nationwide packs (`*_national*` or bounding-box area > 5 deg²).
 * 2. Ties among regional packs (or among national packs) are broken by closest great-circle
 *    distance to `defaultCenterLat`/`defaultCenterLon`, then by smaller bounding-box area.
 */
object GpsRegionMatcher {

    private const val NATIONAL_BBOX_AREA_THRESHOLD_DEG_SQ = 5.0

    fun isNationalPack(region: RegionDefinition): Boolean =
        region.id.contains("national", ignoreCase = true) ||
            bboxAreaDegSq(region.bbox) > NATIONAL_BBOX_AREA_THRESHOLD_DEG_SQ

    fun bboxAreaDegSq(bbox: BoundingBox): Double =
        (bbox.maxLat - bbox.minLat).coerceAtLeast(0.0) *
            (bbox.maxLon - bbox.minLon).coerceAtLeast(0.0)

    fun rankMatchingRegions(
        lat: Double,
        lon: Double,
        allRegions: List<RegionDefinition>,
    ): List<RegionDefinition> {
        if (!GeoCoordinates.isValid(lat, lon)) return emptyList()
        return allRegions
            .filter { it.enabled && it.bbox.contains(lat, lon) }
            .sortedWith(
                compareBy<RegionDefinition>(
                    { isNationalPack(it) },
                    { GeoCoordinates.haversineMeters(lat, lon, it.defaultCenterLat, it.defaultCenterLon) },
                    { bboxAreaDegSq(it.bbox) },
                    { it.id },
                )
            )
    }

    fun evaluate(
        lat: Double,
        lon: Double,
        allRegions: List<RegionDefinition>,
        installedRegionIds: Set<String>,
        activeRegionId: String?,
    ): GpsRegionMatchDecision {
        if (!GeoCoordinates.isValid(lat, lon)) {
            return GpsRegionMatchDecision.KeepActive
        }
        if (allRegions.isEmpty()) {
            return GpsRegionMatchDecision.OutsideAllRegions
        }

        // Only switch away when (lat, lon) is strictly OUTSIDE activeRegionId's bounding box.
        val activeRegion = activeRegionId?.let { id -> allRegions.firstOrNull { it.id == id } }
        if (activeRegion != null && activeRegion.bbox.contains(lat, lon)) {
            return GpsRegionMatchDecision.KeepActive
        }

        val matching = rankMatchingRegions(lat, lon, allRegions)
        if (matching.isEmpty()) {
            return GpsRegionMatchDecision.OutsideAllRegions
        }

        val bestInstalled = matching.firstOrNull {
            it.id in installedRegionIds && it.id != activeRegionId
        }
        if (bestInstalled != null) {
            return GpsRegionMatchDecision.AutoSwitchToInstalled(bestInstalled)
        }

        val bestUninstalled = matching.firstOrNull { it.id !in installedRegionIds }
        if (bestUninstalled != null) {
            return GpsRegionMatchDecision.SuggestUninstalled(bestUninstalled)
        }

        return GpsRegionMatchDecision.KeepActive
    }
}
