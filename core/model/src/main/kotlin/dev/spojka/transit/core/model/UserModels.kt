package dev.spojka.transit.core.model

import kotlinx.serialization.Serializable

@Serializable
data class FavoriteStop(
    val regionId: String,
    val stopId: String,
    val stopName: String,
    val lat: Double,
    val lon: Double,
    val sortOrder: Int = 0,
    val addedAtEpochMs: Long = 0L,
)

@Serializable
enum class ShortcutType {
    HOME,
    WORK,
    CUSTOM,
}

@Serializable
data class PinnedShortcut(
    val id: Long = 0L,
    val type: ShortcutType,
    val label: String,
    val regionId: String,
    val stopId: String,
    val stopName: String,
    val lat: Double,
    val lon: Double,
)

@Serializable
data class PinnedRoute(
    val id: Long = 0L,
    val regionId: String,
    val originType: String,
    val originId: String,
    val originLabel: String,
    val originLat: Double,
    val originLon: Double,
    val destType: String,
    val destId: String,
    val destLabel: String,
    val destLat: Double,
    val destLon: Double,
    val createdAtEpochMs: Long = 0L,
)

@Serializable
data class SearchHistoryEntry(
    val id: Long = 0L,
    val regionId: String,
    val query: String,
    val stopId: String? = null,
    val stopName: String? = null,
    val searchedAtEpochMs: Long,
)

@Serializable
data class UserPreferences(
    val activeRegionId: String? = null,
    val wifiOnlyUpdates: Boolean = true,
    val autoUpdateEnabled: Boolean = true,
    val showEstimatedVehicles: Boolean = true,
    val wheelchairAccessibleOnly: Boolean = false,
    val bikesOnly: Boolean = false,
    val lessWalking: Boolean = false,
    val largeDepartureTimes: Boolean = false,
    val expiryWarningDays: Int = 3,
)
