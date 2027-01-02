package dev.spojka.transit.feature.search

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Immutable
import dev.spojka.transit.core.model.RouteType
import dev.spojka.transit.core.routing.ItineraryLeg
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.Normalizer

/**
 * A specific train or line trip starred ("hviezdička na spoj") by the user from Connection Detail
 * for 1-tap access on the Home screen.
 */
@Immutable
data class StarredTrip(
    val id: String,
    val regionId: String,
    val routeShortName: String,
    val routeType: RouteType,
    val headsign: String,
    val boardStopId: String,
    val boardStopName: String,
    val scheduledDepartureSec: Int,
) {
    companion object {
        fun buildId(
            regionId: String,
            routeShortName: String,
            boardStopId: String,
            scheduledDepartureSec: Int,
        ): String {
            val normRegion = regionId.trim()
            val normRoute = routeShortName.trim().lowercase()
            val normStop = boardStopId.trim()
            val normDep = scheduledDepartureSec.coerceAtLeast(0)
            return "$normRegion|$normRoute|$normStop|$normDep"
        }

        fun fromTransitLeg(
            regionId: String,
            leg: ItineraryLeg.TransitLeg,
        ): StarredTrip {
            val depSec = leg.scheduledStartTimeSec.coerceAtLeast(0)
            return StarredTrip(
                id = buildId(
                    regionId = regionId,
                    routeShortName = leg.routeShortName,
                    boardStopId = leg.fromStopId,
                    scheduledDepartureSec = depSec,
                ),
                regionId = regionId,
                routeShortName = leg.routeShortName,
                routeType = leg.routeType,
                headsign = leg.headsign.ifBlank { leg.toStopName },
                boardStopId = leg.fromStopId,
                boardStopName = leg.fromStopName,
                scheduledDepartureSec = depSec,
            )
        }
    }
}

/**
 * Minimal persistence abstraction so [StarredTripsStore] can be backed by Android [SharedPreferences]
 * at runtime and an in-memory fake in JVM unit tests without Robolectric.
 */
interface StarredTripsPersistence {
    fun readRaw(): String?
    fun writeRaw(raw: String)
}

internal class SharedPreferencesStarredTripsPersistence(
    private val prefs: SharedPreferences,
    private val key: String = StarredTripsStore.KEY_STARRED_TRIPS,
) : StarredTripsPersistence {
    override fun readRaw(): String? = prefs.getString(key, null)

    override fun writeRaw(raw: String) {
        prefs.edit().putString(key, raw).apply()
    }
}

/**
 * Lightweight SharedPreferences-backed store for starred/pinned specific trips ("Pripnuté spoje").
 * No Room schema migration is required.
 */
class StarredTripsStore(
    private val persistence: StarredTripsPersistence,
) {
    constructor(prefs: SharedPreferences) : this(SharedPreferencesStarredTripsPersistence(prefs))

    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
    )

    private val lock = Any()
    private val _trips = MutableStateFlow(deserialize(persistence.readRaw()))
    val trips: StateFlow<List<StarredTrip>> = _trips.asStateFlow()

    fun getAll(): List<StarredTrip> = _trips.value

    fun getForRegion(regionId: String): List<StarredTrip> =
        _trips.value.filter { it.regionId == regionId }

    fun isStarred(id: String): Boolean = _trips.value.any { it.id == id }

    /**
     * Adds [trip] to the top of the starred list, deduplicating by [StarredTrip.id].
     * Returns `true` if the trip was newly added, `false` if an entry with the same id already existed.
     */
    fun add(trip: StarredTrip): Boolean = synchronized(lock) {
        val current = _trips.value
        val alreadyExists = current.any { it.id == trip.id }
        val updated = (listOf(trip) + current.filterNot { it.id == trip.id })
            .take(MAX_STARRED_TRIPS)
        persistLocked(updated)
        !alreadyExists
    }

    /**
     * Removes the starred trip with [id]. Returns `true` if an entry was removed.
     */
    fun remove(id: String): Boolean = synchronized(lock) {
        val current = _trips.value
        val updated = current.filterNot { it.id == id }
        if (updated.size == current.size) return false
        persistLocked(updated)
        true
    }

    /**
     * Toggles [trip] in the store. Returns `true` if now starred, `false` if unstarred.
     */
    fun toggle(trip: StarredTrip): Boolean = synchronized(lock) {
        val current = _trips.value
        return if (current.any { it.id == trip.id }) {
            persistLocked(current.filterNot { it.id == trip.id })
            false
        } else {
            val updated = (listOf(trip) + current).take(MAX_STARRED_TRIPS)
            persistLocked(updated)
            true
        }
    }

    fun clear() = synchronized(lock) {
        persistLocked(emptyList())
    }

    private fun persistLocked(updated: List<StarredTrip>) {
        _trips.value = updated
        persistence.writeRaw(serialize(updated))
    }

    companion object {
        const val PREFS_NAME = "spojka_starred_trips"
        const val KEY_STARRED_TRIPS = "starred_trips_v1"
        const val MAX_STARRED_TRIPS = 30
        private const val FORMAT_HEADER = "v1"
        private const val FIELD_COUNT = 8

        @Volatile
        private var instance: StarredTripsStore? = null

        fun getInstance(context: Context): StarredTripsStore {
            return instance ?: synchronized(this) {
                instance ?: StarredTripsStore(context.applicationContext).also { instance = it }
            }
        }

        fun serialize(trips: List<StarredTrip>): String {
            if (trips.isEmpty()) return ""
            val sb = StringBuilder()
            sb.append(FORMAT_HEADER).append('\n')
            for (trip in trips) {
                sb.append(escapeField(trip.id)).append('\t')
                sb.append(escapeField(trip.regionId)).append('\t')
                sb.append(escapeField(trip.routeShortName)).append('\t')
                sb.append(trip.routeType.name).append('\t')
                sb.append(escapeField(trip.headsign)).append('\t')
                sb.append(escapeField(trip.boardStopId)).append('\t')
                sb.append(escapeField(trip.boardStopName)).append('\t')
                sb.append(trip.scheduledDepartureSec)
                sb.append('\n')
            }
            return sb.toString()
        }

        fun deserialize(raw: String?): List<StarredTrip> {
            if (raw.isNullOrBlank()) return emptyList()
            val lines = raw.split('\n')
            if (lines.isEmpty() || lines.first().trim() != FORMAT_HEADER) return emptyList()

            val seenIds = HashSet<String>()
            val result = ArrayList<StarredTrip>(lines.size)
            for (i in 1 until lines.size) {
                val line = lines[i]
                if (line.isBlank()) continue
                val parts = line.split('\t')
                if (parts.size != FIELD_COUNT) continue
                val id = unescapeField(parts[0])
                val regionId = unescapeField(parts[1])
                val routeShortName = unescapeField(parts[2])
                val routeType = runCatching { RouteType.valueOf(parts[3]) }.getOrNull() ?: continue
                val headsign = unescapeField(parts[4])
                val boardStopId = unescapeField(parts[5])
                val boardStopName = unescapeField(parts[6])
                val scheduledDepartureSec = parts[7].trim().toIntOrNull() ?: continue

                if (id.isBlank() || regionId.isBlank() || boardStopId.isBlank()) continue
                if (!seenIds.add(id)) continue

                result.add(
                    StarredTrip(
                        id = id,
                        regionId = regionId,
                        routeShortName = routeShortName,
                        routeType = routeType,
                        headsign = headsign,
                        boardStopId = boardStopId,
                        boardStopName = boardStopName,
                        scheduledDepartureSec = scheduledDepartureSec,
                    ),
                )
            }
            return result
        }

        private fun escapeField(value: String): String {
            if (value.isEmpty()) return value
            val sb = StringBuilder(value.length)
            for (ch in value) {
                when (ch) {
                    '\\' -> sb.append("\\\\")
                    '\t' -> sb.append("\\t")
                    '\n' -> sb.append("\\n")
                    '\r' -> sb.append("\\r")
                    else -> sb.append(ch)
                }
            }
            return sb.toString()
        }

        private fun unescapeField(value: String): String {
            if (!value.contains('\\')) return value
            val sb = StringBuilder(value.length)
            var i = 0
            while (i < value.length) {
                val ch = value[i]
                if (ch == '\\' && i + 1 < value.length) {
                    when (value[i + 1]) {
                        '\\' -> sb.append('\\')
                        't' -> sb.append('\t')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        else -> sb.append(value[i + 1])
                    }
                    i += 2
                } else {
                    sb.append(ch)
                    i += 1
                }
            }
            return sb.toString()
        }
    }
}

/**
 * Pure heuristic helper for inferring a primary [RouteType] for pinned routes or stops when
 * live departures are unavailable, so Favorites and Pinned Routes display crisp mode icons.
 */
internal object TransportModeHeuristics {

    private val RAIL_REGION_TOKENS = listOf("rail", "zssk", "vlak", "cd_train")
    private val RAIL_LABEL_REGEX = Regex(
        """(\bhl\.?\s*st\.?|\bhl\.?\s*n\.?|\bhlavna\s+stanica|\bhlavni\s+nadrazi|\bnadrazi|\bnadrazie|\bzel\.?\s*st|\bzst\b|\bstanica\b|\bvlak|\b(ex|ic|ec|rj|os|rex|sc)\s+\d+)""",
    )
    private val SUBWAY_LABEL_REGEX = Regex("""(\bmetro\b|\bstanice\s+metra|\b\(m\))""")
    private val TRAM_LABEL_REGEX = Regex("""(\btram\b|\btramvaj|\belektrick)""")
    private val BUS_LABEL_REGEX = Regex("""(\bautobus|\baut\.?\s*st|\baut\.?\s*nadr|\bas\s+|\bbus\b)""")

    fun inferForPinnedRoute(
        regionId: String,
        originLabel: String,
        destLabel: String,
    ): RouteType {
        val normRegion = normalizeAscii(regionId)
        if (RAIL_REGION_TOKENS.any { normRegion.contains(it) }) {
            return RouteType.RAIL
        }
        val combined = normalizeAscii("$originLabel $destLabel")
        return when {
            BUS_LABEL_REGEX.containsMatchIn(combined) -> RouteType.BUS
            SUBWAY_LABEL_REGEX.containsMatchIn(combined) -> RouteType.SUBWAY
            TRAM_LABEL_REGEX.containsMatchIn(combined) -> RouteType.TRAM
            RAIL_LABEL_REGEX.containsMatchIn(combined) -> RouteType.RAIL
            else -> RouteType.BUS
        }
    }

    fun inferForStopName(
        stopName: String,
        regionId: String? = null,
    ): RouteType? {
        if (regionId != null) {
            val normRegion = normalizeAscii(regionId)
            if (RAIL_REGION_TOKENS.any { normRegion.contains(it) }) {
                return RouteType.RAIL
            }
        }
        val normalized = normalizeAscii(stopName)
        return when {
            BUS_LABEL_REGEX.containsMatchIn(normalized) -> RouteType.BUS
            SUBWAY_LABEL_REGEX.containsMatchIn(normalized) -> RouteType.SUBWAY
            TRAM_LABEL_REGEX.containsMatchIn(normalized) -> RouteType.TRAM
            RAIL_LABEL_REGEX.containsMatchIn(normalized) -> RouteType.RAIL
            else -> null
        }
    }

    private fun normalizeAscii(text: String): String {
        val decomposed = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
        return decomposed.replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
    }
}
