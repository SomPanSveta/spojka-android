package dev.spojka.transit.data.realtime

import dev.spojka.transit.core.model.AlertEffect
import dev.spojka.transit.core.model.AlertSeverity
import dev.spojka.transit.core.model.OccupancyStatus

enum class GtfsRtScheduleRelationship {
    SCHEDULED,
    ADDED,
    UNSCHEDULED,
    CANCELED,
    SKIPPED,
    NO_DATA,
    UNKNOWN,
}

data class GtfsRtFeedMessage(
    val gtfsRealtimeVersion: String = "2.0",
    val timestampEpochSec: Long? = null,
    val vehiclePositions: List<GtfsRtVehiclePosition> = emptyList(),
    val tripUpdates: List<GtfsRtTripUpdate> = emptyList(),
    val alerts: List<GtfsRtAlert> = emptyList(),
)

data class GtfsRtVehiclePosition(
    val entityId: String,
    val tripId: String? = null,
    val routeId: String? = null,
    val lat: Double,
    val lon: Double,
    val bearing: Float? = null,
    val speedMps: Float? = null,
    val vehicleId: String? = null,
    val vehicleLabel: String? = null,
    val stopId: String? = null,
    val isAtStop: Boolean = false,
    val timestampEpochSec: Long? = null,
    val occupancyStatus: OccupancyStatus = OccupancyStatus.UNKNOWN,
    val isCanceled: Boolean = false,
)

data class GtfsRtStopTimeUpdate(
    val stopSequence: Int? = null,
    val stopId: String? = null,
    val arrivalDelaySeconds: Int? = null,
    val arrivalTimeEpochSec: Long? = null,
    val departureDelaySeconds: Int? = null,
    val departureTimeEpochSec: Long? = null,
    val scheduleRelationship: GtfsRtScheduleRelationship = GtfsRtScheduleRelationship.SCHEDULED,
)

data class GtfsRtTripUpdate(
    val entityId: String,
    val tripId: String? = null,
    val routeId: String? = null,
    val vehicleId: String? = null,
    val scheduleRelationship: GtfsRtScheduleRelationship = GtfsRtScheduleRelationship.SCHEDULED,
    val delaySeconds: Int? = null,
    val stopTimeUpdates: List<GtfsRtStopTimeUpdate> = emptyList(),
    val timestampEpochSec: Long? = null,
) {
    val isCanceled: Boolean
        get() = scheduleRelationship == GtfsRtScheduleRelationship.CANCELED
}

data class GtfsRtActivePeriod(
    val startEpochSec: Long? = null,
    val endEpochSec: Long? = null,
)

data class GtfsRtTranslation(
    val text: String,
    val language: String? = null,
)

data class GtfsRtAlert(
    val entityId: String,
    val headerText: String,
    val descriptionText: String,
    val headerTranslations: List<GtfsRtTranslation> = emptyList(),
    val descriptionTranslations: List<GtfsRtTranslation> = emptyList(),
    val url: String? = null,
    val routeIds: List<String> = emptyList(),
    val stopIds: List<String> = emptyList(),
    val activePeriods: List<GtfsRtActivePeriod> = emptyList(),
    val effect: AlertEffect = AlertEffect.OTHER,
    val severity: AlertSeverity = AlertSeverity.WARNING,
)

/**
 * Pure-Kotlin, zero-dependency GTFS-Realtime Protobuf wire-format decoder.
 * Decodes `FeedMessage` -> `FeedEntity` -> `VehiclePosition`, `TripUpdate`, and `Alert`
 * per the official GTFS-RT `gtfs-realtime.proto` specification, skipping unknown/extension fields cleanly.
 */
object GtfsRtProtoDecoder {

    private const val WIRE_VARINT = 0
    private const val WIRE_FIXED64 = 1
    private const val WIRE_LENGTH_DELIMITED = 2
    private const val WIRE_FIXED32 = 5

    fun decodeFeed(
        bytes: ByteArray,
        preferredLanguages: List<String> = listOf("sk", "cs", "en"),
    ): GtfsRtFeedMessage {
        if (bytes.isEmpty()) return GtfsRtFeedMessage()
        val reader = ProtoReader(bytes, 0, bytes.size)

        var version = "2.0"
        var headerTimestamp: Long? = null
        val vehicles = mutableListOf<GtfsRtVehiclePosition>()
        val tripUpdates = mutableListOf<GtfsRtTripUpdate>()
        val alerts = mutableListOf<GtfsRtAlert>()

        while (reader.hasRemaining()) {
            val tag = reader.readTag() ?: break
            val fieldNumber = tag ushr 3
            val wireType = tag and 0x7

            when {
                fieldNumber == 1 && wireType == WIRE_LENGTH_DELIMITED -> {
                    val sub = reader.readSubMessage()
                    while (sub.hasRemaining()) {
                        val hTag = sub.readTag() ?: break
                        val hField = hTag ushr 3
                        val hWire = hTag and 0x7
                        when {
                            hField == 1 && hWire == WIRE_LENGTH_DELIMITED -> version = sub.readString()
                            hField == 3 && hWire == WIRE_VARINT -> headerTimestamp = sub.readVarint64()
                            else -> sub.skipField(hWire)
                        }
                    }
                }
                fieldNumber == 2 && wireType == WIRE_LENGTH_DELIMITED -> {
                    val entitySub = reader.readSubMessage()
                    decodeEntity(
                        reader = entitySub,
                        headerTimestamp = headerTimestamp,
                        preferredLanguages = preferredLanguages,
                        vehicles = vehicles,
                        tripUpdates = tripUpdates,
                        alerts = alerts,
                    )
                }
                else -> reader.skipField(wireType)
            }
        }

        return GtfsRtFeedMessage(
            gtfsRealtimeVersion = version,
            timestampEpochSec = headerTimestamp,
            vehiclePositions = vehicles,
            tripUpdates = tripUpdates,
            alerts = alerts,
        )
    }

    private fun decodeEntity(
        reader: ProtoReader,
        headerTimestamp: Long?,
        preferredLanguages: List<String>,
        vehicles: MutableList<GtfsRtVehiclePosition>,
        tripUpdates: MutableList<GtfsRtTripUpdate>,
        alerts: MutableList<GtfsRtAlert>,
    ) {
        var entityId = ""
        var isDeleted = false
        var tripUpdateRange: IntRange? = null
        var vehicleRange: IntRange? = null
        var alertRange: IntRange? = null

        while (reader.hasRemaining()) {
            val tag = reader.readTag() ?: break
            val fieldNumber = tag ushr 3
            val wireType = tag and 0x7

            when {
                fieldNumber == 1 && wireType == WIRE_LENGTH_DELIMITED -> entityId = reader.readString()
                fieldNumber == 2 && wireType == WIRE_VARINT -> isDeleted = reader.readVarint64() != 0L
                fieldNumber == 3 && wireType == WIRE_LENGTH_DELIMITED -> tripUpdateRange = reader.readLengthDelimitedRange()
                fieldNumber == 4 && wireType == WIRE_LENGTH_DELIMITED -> vehicleRange = reader.readLengthDelimitedRange()
                fieldNumber == 5 && wireType == WIRE_LENGTH_DELIMITED -> alertRange = reader.readLengthDelimitedRange()
                else -> reader.skipField(wireType)
            }
        }

        if (isDeleted) return

        vehicleRange?.let { range ->
            decodeVehiclePosition(
                reader = reader.slice(range),
                entityId = entityId,
                fallbackTimestamp = headerTimestamp,
            )?.let(vehicles::add)
        }

        tripUpdateRange?.let { range ->
            decodeTripUpdate(
                reader = reader.slice(range),
                entityId = entityId,
                fallbackTimestamp = headerTimestamp,
            )?.let(tripUpdates::add)
        }

        alertRange?.let { range ->
            decodeAlert(
                reader = reader.slice(range),
                entityId = entityId,
                preferredLanguages = preferredLanguages,
            )?.let(alerts::add)
        }
    }

    private data class DecodedTripDescriptor(
        val tripId: String? = null,
        val routeId: String? = null,
        val scheduleRelationship: GtfsRtScheduleRelationship = GtfsRtScheduleRelationship.SCHEDULED,
    )

    private fun decodeTripDescriptor(reader: ProtoReader): DecodedTripDescriptor {
        var tripId: String? = null
        var routeId: String? = null
        var rel = GtfsRtScheduleRelationship.SCHEDULED

        while (reader.hasRemaining()) {
            val tag = reader.readTag() ?: break
            val fieldNumber = tag ushr 3
            val wireType = tag and 0x7
            when {
                fieldNumber == 1 && wireType == WIRE_LENGTH_DELIMITED -> tripId = reader.readString().takeIf { it.isNotEmpty() }
                fieldNumber == 4 && wireType == WIRE_VARINT -> rel = mapTripScheduleRelationship(reader.readVarint64().toInt())
                fieldNumber == 5 && wireType == WIRE_LENGTH_DELIMITED -> routeId = reader.readString().takeIf { it.isNotEmpty() }
                else -> reader.skipField(wireType)
            }
        }
        return DecodedTripDescriptor(tripId = tripId, routeId = routeId, scheduleRelationship = rel)
    }

    private data class DecodedVehicleDescriptor(
        val id: String? = null,
        val label: String? = null,
    )

    private fun decodeVehicleDescriptor(reader: ProtoReader): DecodedVehicleDescriptor {
        var id: String? = null
        var label: String? = null
        while (reader.hasRemaining()) {
            val tag = reader.readTag() ?: break
            val fieldNumber = tag ushr 3
            val wireType = tag and 0x7
            when {
                fieldNumber == 1 && wireType == WIRE_LENGTH_DELIMITED -> id = reader.readString().takeIf { it.isNotEmpty() }
                fieldNumber == 2 && wireType == WIRE_LENGTH_DELIMITED -> label = reader.readString().takeIf { it.isNotEmpty() }
                else -> reader.skipField(wireType)
            }
        }
        return DecodedVehicleDescriptor(id = id, label = label)
    }

    private fun decodeVehiclePosition(
        reader: ProtoReader,
        entityId: String,
        fallbackTimestamp: Long?,
    ): GtfsRtVehiclePosition? {
        var trip: DecodedTripDescriptor? = null
        var vehicle: DecodedVehicleDescriptor? = null
        var lat: Double? = null
        var lon: Double? = null
        var bearing: Float? = null
        var speed: Float? = null
        var stopId: String? = null
        var isAtStop = false
        var timestamp: Long? = null
        var occupancyStatus = OccupancyStatus.UNKNOWN

        while (reader.hasRemaining()) {
            val tag = reader.readTag() ?: break
            val fieldNumber = tag ushr 3
            val wireType = tag and 0x7
            when {
                fieldNumber == 1 && wireType == WIRE_LENGTH_DELIMITED -> trip = decodeTripDescriptor(reader.readSubMessage())
                fieldNumber == 2 && wireType == WIRE_LENGTH_DELIMITED -> {
                    val posSub = reader.readSubMessage()
                    while (posSub.hasRemaining()) {
                        val pTag = posSub.readTag() ?: break
                        val pField = pTag ushr 3
                        val pWire = pTag and 0x7
                        when {
                            pField == 1 && pWire == WIRE_FIXED32 -> lat = posSub.readFloat().toDouble()
                            pField == 2 && pWire == WIRE_FIXED32 -> lon = posSub.readFloat().toDouble()
                            pField == 3 && pWire == WIRE_FIXED32 -> bearing = posSub.readFloat()
                            pField == 5 && pWire == WIRE_FIXED32 -> speed = posSub.readFloat()
                            else -> posSub.skipField(pWire)
                        }
                    }
                }
                fieldNumber == 4 && wireType == WIRE_VARINT -> {
                    // VehicleStopStatus: 1 == STOPPED_AT
                    isAtStop = reader.readVarint64().toInt() == 1
                }
                fieldNumber == 5 && wireType == WIRE_VARINT -> timestamp = reader.readVarint64()
                fieldNumber == 7 && wireType == WIRE_LENGTH_DELIMITED -> stopId = reader.readString().takeIf { it.isNotEmpty() }
                fieldNumber == 8 && wireType == WIRE_LENGTH_DELIMITED -> vehicle = decodeVehicleDescriptor(reader.readSubMessage())
                fieldNumber == 9 && wireType == WIRE_VARINT -> {
                    occupancyStatus = OccupancyStatus.fromGtfsRtCode(reader.readVarint64().toInt())
                }
                else -> reader.skipField(wireType)
            }
        }

        val resolvedLat = lat ?: return null
        val resolvedLon = lon ?: return null
        return GtfsRtVehiclePosition(
            entityId = entityId,
            tripId = trip?.tripId,
            routeId = trip?.routeId,
            lat = resolvedLat,
            lon = resolvedLon,
            bearing = bearing,
            speedMps = speed,
            vehicleId = vehicle?.id,
            vehicleLabel = vehicle?.label,
            stopId = stopId,
            isAtStop = isAtStop,
            timestampEpochSec = timestamp ?: fallbackTimestamp,
            occupancyStatus = occupancyStatus,
            isCanceled = trip?.scheduleRelationship == GtfsRtScheduleRelationship.CANCELED,
        )
    }

    private fun decodeTripUpdate(
        reader: ProtoReader,
        entityId: String,
        fallbackTimestamp: Long?,
    ): GtfsRtTripUpdate? {
        var trip: DecodedTripDescriptor? = null
        var vehicle: DecodedVehicleDescriptor? = null
        val stopTimeUpdates = mutableListOf<GtfsRtStopTimeUpdate>()
        var timestamp: Long? = null
        var topLevelDelay: Int? = null

        while (reader.hasRemaining()) {
            val tag = reader.readTag() ?: break
            val fieldNumber = tag ushr 3
            val wireType = tag and 0x7
            when {
                fieldNumber == 1 && wireType == WIRE_LENGTH_DELIMITED -> trip = decodeTripDescriptor(reader.readSubMessage())
                fieldNumber == 2 && wireType == WIRE_LENGTH_DELIMITED -> {
                    stopTimeUpdates.add(decodeStopTimeUpdate(reader.readSubMessage()))
                }
                fieldNumber == 3 && wireType == WIRE_LENGTH_DELIMITED -> vehicle = decodeVehicleDescriptor(reader.readSubMessage())
                fieldNumber == 4 && wireType == WIRE_VARINT -> timestamp = reader.readVarint64()
                fieldNumber == 5 && wireType == WIRE_VARINT -> topLevelDelay = reader.readVarint64().toInt()
                else -> reader.skipField(wireType)
            }
        }

        val effectiveDelay = topLevelDelay
            ?: stopTimeUpdates.firstNotNullOfOrNull { it.departureDelaySeconds ?: it.arrivalDelaySeconds }

        return GtfsRtTripUpdate(
            entityId = entityId,
            tripId = trip?.tripId,
            routeId = trip?.routeId,
            vehicleId = vehicle?.id,
            scheduleRelationship = trip?.scheduleRelationship ?: GtfsRtScheduleRelationship.SCHEDULED,
            delaySeconds = effectiveDelay,
            stopTimeUpdates = stopTimeUpdates,
            timestampEpochSec = timestamp ?: fallbackTimestamp,
        )
    }

    private fun decodeStopTimeUpdate(reader: ProtoReader): GtfsRtStopTimeUpdate {
        var stopSequence: Int? = null
        var stopId: String? = null
        var arrivalDelay: Int? = null
        var arrivalTime: Long? = null
        var departureDelay: Int? = null
        var departureTime: Long? = null
        var rel = GtfsRtScheduleRelationship.SCHEDULED

        while (reader.hasRemaining()) {
            val tag = reader.readTag() ?: break
            val fieldNumber = tag ushr 3
            val wireType = tag and 0x7
            when {
                fieldNumber == 1 && wireType == WIRE_VARINT -> stopSequence = reader.readVarint64().toInt()
                fieldNumber == 2 && wireType == WIRE_LENGTH_DELIMITED -> {
                    val (d, t) = decodeStopTimeEvent(reader.readSubMessage())
                    arrivalDelay = d
                    arrivalTime = t
                }
                fieldNumber == 3 && wireType == WIRE_LENGTH_DELIMITED -> {
                    val (d, t) = decodeStopTimeEvent(reader.readSubMessage())
                    departureDelay = d
                    departureTime = t
                }
                fieldNumber == 4 && wireType == WIRE_LENGTH_DELIMITED -> stopId = reader.readString().takeIf { it.isNotEmpty() }
                fieldNumber == 5 && wireType == WIRE_VARINT -> rel = mapStopScheduleRelationship(reader.readVarint64().toInt())
                else -> reader.skipField(wireType)
            }
        }

        return GtfsRtStopTimeUpdate(
            stopSequence = stopSequence,
            stopId = stopId,
            arrivalDelaySeconds = arrivalDelay,
            arrivalTimeEpochSec = arrivalTime,
            departureDelaySeconds = departureDelay,
            departureTimeEpochSec = departureTime,
            scheduleRelationship = rel,
        )
    }

    private fun decodeStopTimeEvent(reader: ProtoReader): Pair<Int?, Long?> {
        var delay: Int? = null
        var time: Long? = null
        while (reader.hasRemaining()) {
            val tag = reader.readTag() ?: break
            val fieldNumber = tag ushr 3
            val wireType = tag and 0x7
            when {
                fieldNumber == 1 && wireType == WIRE_VARINT -> delay = reader.readVarint64().toInt()
                fieldNumber == 2 && wireType == WIRE_VARINT -> time = reader.readVarint64()
                else -> reader.skipField(wireType)
            }
        }
        return delay to time
    }

    private fun decodeAlert(
        reader: ProtoReader,
        entityId: String,
        preferredLanguages: List<String>,
    ): GtfsRtAlert? {
        val activePeriods = mutableListOf<GtfsRtActivePeriod>()
        val routeIds = linkedSetOf<String>()
        val stopIds = linkedSetOf<String>()
        var effect = AlertEffect.OTHER
        var severity = AlertSeverity.WARNING
        var headerTranslations: List<GtfsRtTranslation> = emptyList()
        var descriptionTranslations: List<GtfsRtTranslation> = emptyList()
        var urlTranslations: List<GtfsRtTranslation> = emptyList()

        while (reader.hasRemaining()) {
            val tag = reader.readTag() ?: break
            val fieldNumber = tag ushr 3
            val wireType = tag and 0x7
            when {
                fieldNumber == 1 && wireType == WIRE_LENGTH_DELIMITED -> {
                    activePeriods.add(decodeTimeRange(reader.readSubMessage()))
                }
                fieldNumber == 5 && wireType == WIRE_LENGTH_DELIMITED -> {
                    val sub = reader.readSubMessage()
                    while (sub.hasRemaining()) {
                        val eTag = sub.readTag() ?: break
                        val eField = eTag ushr 3
                        val eWire = eTag and 0x7
                        when {
                            eField == 2 && eWire == WIRE_LENGTH_DELIMITED -> {
                                sub.readString().takeIf { it.isNotBlank() }?.let(routeIds::add)
                            }
                            eField == 4 && eWire == WIRE_LENGTH_DELIMITED -> {
                                val td = decodeTripDescriptor(sub.readSubMessage())
                                td.routeId?.takeIf { it.isNotBlank() }?.let(routeIds::add)
                            }
                            eField == 5 && eWire == WIRE_LENGTH_DELIMITED -> {
                                sub.readString().takeIf { it.isNotBlank() }?.let(stopIds::add)
                            }
                            else -> sub.skipField(eWire)
                        }
                    }
                }
                fieldNumber == 7 && wireType == WIRE_VARINT -> effect = mapAlertEffect(reader.readVarint64().toInt())
                fieldNumber == 8 && wireType == WIRE_LENGTH_DELIMITED -> urlTranslations = decodeTranslatedString(reader.readSubMessage())
                fieldNumber == 10 && wireType == WIRE_LENGTH_DELIMITED -> headerTranslations = decodeTranslatedString(reader.readSubMessage())
                fieldNumber == 11 && wireType == WIRE_LENGTH_DELIMITED -> descriptionTranslations = decodeTranslatedString(reader.readSubMessage())
                fieldNumber == 14 && wireType == WIRE_VARINT -> severity = mapAlertSeverity(reader.readVarint64().toInt())
                else -> reader.skipField(wireType)
            }
        }

        val headerText = pickTranslation(headerTranslations, preferredLanguages).orEmpty()
        val descriptionText = pickTranslation(descriptionTranslations, preferredLanguages).orEmpty()
        if (headerText.isBlank() && descriptionText.isBlank()) return null

        return GtfsRtAlert(
            entityId = entityId,
            headerText = headerText.ifBlank { descriptionText },
            descriptionText = descriptionText,
            headerTranslations = headerTranslations,
            descriptionTranslations = descriptionTranslations,
            url = pickTranslation(urlTranslations, preferredLanguages),
            routeIds = routeIds.toList(),
            stopIds = stopIds.toList(),
            activePeriods = activePeriods,
            effect = effect,
            severity = severity,
        )
    }

    private fun decodeTimeRange(reader: ProtoReader): GtfsRtActivePeriod {
        var start: Long? = null
        var end: Long? = null
        while (reader.hasRemaining()) {
            val tag = reader.readTag() ?: break
            val fieldNumber = tag ushr 3
            val wireType = tag and 0x7
            when {
                fieldNumber == 1 && wireType == WIRE_VARINT -> start = reader.readVarint64()
                fieldNumber == 2 && wireType == WIRE_VARINT -> end = reader.readVarint64()
                else -> reader.skipField(wireType)
            }
        }
        return GtfsRtActivePeriod(startEpochSec = start, endEpochSec = end)
    }

    private fun decodeTranslatedString(reader: ProtoReader): List<GtfsRtTranslation> {
        val result = mutableListOf<GtfsRtTranslation>()
        while (reader.hasRemaining()) {
            val tag = reader.readTag() ?: break
            val fieldNumber = tag ushr 3
            val wireType = tag and 0x7
            if (fieldNumber == 1 && wireType == WIRE_LENGTH_DELIMITED) {
                val sub = reader.readSubMessage()
                var text = ""
                var lang: String? = null
                while (sub.hasRemaining()) {
                    val tTag = sub.readTag() ?: break
                    val tField = tTag ushr 3
                    val tWire = tTag and 0x7
                    when {
                        tField == 1 && tWire == WIRE_LENGTH_DELIMITED -> text = sub.readString()
                        tField == 2 && tWire == WIRE_LENGTH_DELIMITED -> lang = sub.readString().takeIf { it.isNotBlank() }
                        else -> sub.skipField(tWire)
                    }
                }
                if (text.isNotBlank()) {
                    result.add(GtfsRtTranslation(text = text.trim(), language = lang))
                }
            } else {
                reader.skipField(wireType)
            }
        }
        return result
    }

    private fun pickTranslation(
        translations: List<GtfsRtTranslation>,
        preferredLanguages: List<String>,
    ): String? {
        if (translations.isEmpty()) return null
        for (lang in preferredLanguages) {
            translations.firstOrNull { it.language?.startsWith(lang, ignoreCase = true) == true }
                ?.let { return it.text }
        }
        return translations.first().text
    }

    private fun mapTripScheduleRelationship(code: Int): GtfsRtScheduleRelationship = when (code) {
        0 -> GtfsRtScheduleRelationship.SCHEDULED
        1 -> GtfsRtScheduleRelationship.ADDED
        2 -> GtfsRtScheduleRelationship.UNSCHEDULED
        3 -> GtfsRtScheduleRelationship.CANCELED
        else -> GtfsRtScheduleRelationship.UNKNOWN
    }

    private fun mapStopScheduleRelationship(code: Int): GtfsRtScheduleRelationship = when (code) {
        0 -> GtfsRtScheduleRelationship.SCHEDULED
        1 -> GtfsRtScheduleRelationship.SKIPPED
        2 -> GtfsRtScheduleRelationship.NO_DATA
        else -> GtfsRtScheduleRelationship.UNKNOWN
    }

    private fun mapAlertEffect(code: Int): AlertEffect = when (code) {
        1 -> AlertEffect.NO_SERVICE
        2 -> AlertEffect.REDUCED_SERVICE
        3 -> AlertEffect.SIGNIFICANT_DELAYS
        4 -> AlertEffect.DETOUR
        6 -> AlertEffect.MODIFIED_SERVICE
        9 -> AlertEffect.STOP_MOVED
        else -> AlertEffect.OTHER
    }

    private fun mapAlertSeverity(code: Int): AlertSeverity = when (code) {
        2 -> AlertSeverity.INFO
        3 -> AlertSeverity.WARNING
        4 -> AlertSeverity.SEVERE
        else -> AlertSeverity.WARNING
    }

    private class ProtoReader(
        private val data: ByteArray,
        private var pos: Int,
        private val limit: Int,
    ) {
        fun hasRemaining(): Boolean = pos < limit

        fun readTag(): Int? {
            if (!hasRemaining()) return null
            val raw = readVarint64().toInt()
            if (raw == 0) return null
            return raw
        }

        fun readVarint64(): Long {
            var shift = 0
            var result = 0L
            while (shift < 64) {
                check(pos < limit) { "Truncated varint in GTFS-RT protobuf payload" }
                val b = data[pos++].toInt() and 0xFF
                result = result or ((b and 0x7F).toLong() shl shift)
                if ((b and 0x80) == 0) return result
                shift += 7
            }
            error("Malformed varint (>10 bytes) in GTFS-RT protobuf payload")
        }

        fun readFloat(): Float {
            check(pos + 4 <= limit) { "Truncated fixed32 in GTFS-RT protobuf payload" }
            val bits = (data[pos].toInt() and 0xFF) or
                ((data[pos + 1].toInt() and 0xFF) shl 8) or
                ((data[pos + 2].toInt() and 0xFF) shl 16) or
                ((data[pos + 3].toInt() and 0xFF) shl 24)
            pos += 4
            return Float.fromBits(bits)
        }

        fun readLengthDelimitedRange(): IntRange {
            val len = readVarint64().toInt()
            check(len >= 0 && pos + len <= limit) {
                "Invalid length-delimited field length $len at offset $pos (limit $limit)"
            }
            val start = pos
            pos += len
            return start until (start + len)
        }

        fun readSubMessage(): ProtoReader {
            val range = readLengthDelimitedRange()
            return ProtoReader(data, range.first, range.last + 1)
        }

        fun slice(range: IntRange): ProtoReader =
            ProtoReader(data, range.first, range.last + 1)

        fun readString(): String {
            val range = readLengthDelimitedRange()
            return data.decodeToString(startIndex = range.first, endIndex = range.last + 1)
        }

        fun skipField(wireType: Int) {
            when (wireType) {
                WIRE_VARINT -> readVarint64()
                WIRE_FIXED64 -> {
                    check(pos + 8 <= limit) { "Truncated fixed64 in GTFS-RT protobuf payload" }
                    pos += 8
                }
                WIRE_LENGTH_DELIMITED -> readLengthDelimitedRange()
                WIRE_FIXED32 -> {
                    check(pos + 4 <= limit) { "Truncated fixed32 in GTFS-RT protobuf payload" }
                    pos += 4
                }
                else -> error("Unsupported protobuf wire type $wireType")
            }
        }
    }
}
