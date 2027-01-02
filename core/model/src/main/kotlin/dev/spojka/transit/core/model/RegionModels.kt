package dev.spojka.transit.core.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

@Serializable
enum class CountryCode {
    CZ,
    SK,
}

@Serializable
data class BoundingBox(
    val minLat: Double,
    val minLon: Double,
    val maxLat: Double,
    val maxLon: Double,
) {
    fun contains(lat: Double, lon: Double): Boolean =
        lat in minLat..maxLat && lon in minLon..maxLon
}

@Serializable
data class LocalizedName(
    val cs: String,
    val sk: String,
    val en: String = cs,
) {
    fun forLocale(languageTag: String): String = when {
        languageTag.startsWith("sk", ignoreCase = true) -> sk
        languageTag.startsWith("cs", ignoreCase = true) ||
            languageTag.startsWith("cz", ignoreCase = true) -> cs
        else -> en
    }
}

@Serializable
enum class RegionCapability {
    OFFLINE_SCHEDULE,
    LIVE_GPS,
    SCHEDULE_INTERPOLATION,
    SERVICE_ALERTS,
    LOCAL_ROUTING,
}

@Serializable
enum class RegionDataStatus {
    NOT_INSTALLED,
    DOWNLOADING,
    IMPORTING,
    READY,
    EXPIRING_SOON,
    EXPIRED,
    ERROR,
}

@Serializable
data class SmsTicketOption(
    val id: String,
    val phoneNumber: String,
    val smsCode: String,
    val titleSk: String,
    val titleCs: String,
    val durationMinutes: Int,
    val priceLabel: String,
    val validityMinutes: Int? = null,
    val priceNumeric: Double? = null,
) {
    fun titleForLocale(languageTag: String): String =
        if (languageTag.startsWith("cs", ignoreCase = true) ||
            languageTag.startsWith("cz", ignoreCase = true)
        ) {
            titleCs
        } else {
            titleSk
        }
}

@Serializable
data class CarrierAppLink(
    val name: String,
    val packageName: String,
    val playStoreUrl: String,
    val isWebPortal: Boolean = false,
    val localizedName: LocalizedName? = null,
) {
    fun displayName(languageTag: String): String =
        localizedName?.forLocale(languageTag) ?: name
}

@Serializable
data class AppReleaseInfo(
    val tagName: String,
    val versionName: String,
    val htmlUrl: String,
    val apkDownloadUrl: String?,
    val releaseNotes: String?,
)

data class RegionDefinition(
    val id: String,
    val country: CountryCode,
    val name: LocalizedName,
    val description: LocalizedName,
    val timezone: String,
    val bbox: BoundingBox,
    val defaultCenterLat: Double = (bbox.minLat + bbox.maxLat) / 2.0,
    val defaultCenterLon: Double = (bbox.minLon + bbox.maxLon) / 2.0,
    val enabled: Boolean,
    val capabilities: Set<RegionCapability>,
    val gtfsSource: GtfsSourceConfig,
    val realtimeSource: RealtimeSourceConfig?,
    val smokeTestStop: String,
    val smsTickets: List<SmsTicketOption> = emptyList(),
    val carrierApps: List<CarrierAppLink> = emptyList(),
    val ticketPaymentHint: LocalizedName? = null,
)

@Serializable
data class GtfsSourceConfig(
    val directZipUrl: String,
    val prebuiltRegionKey: String,
    val fallbackZipUrls: List<String> = emptyList(),
)

@Serializable
data class RealtimeSourceConfig(
    val vehiclePositionsUrl: String? = null,
    val serviceAlertsUrl: String? = null,
    val pollIntervalSeconds: Int = 15,
    val attribution: String = "",
    val gtfsRtVehiclePositionsUrl: String? = null,
    val gtfsRtTripUpdatesUrl: String? = null,
    val gtfsRtAlertsUrl: String? = null,
    val gbfsDiscoveryUrls: List<String> = emptyList(),
    val elevatorOutagesUrl: String? = null,
)

data class InstalledRegionInfo(
    val regionId: String,
    val version: String,
    val dbPath: String,
    val schemaVersion: Int,
    val validFrom: Int,
    val validTo: Int,
    val installedAtEpochMs: Long,
    val sourceEtag: String?,
    val sourceLastModified: String?,
    val sourceContentLength: Long?,
    val dbSha256: String?,
    val sizeBytes: Long,
    val isActive: Boolean,
)

@Serializable
data class RegionManifest(
    @SerialName("schema_version")
    val schemaVersion: Int,
    @SerialName("generated_at")
    val generatedAt: String,
    val regions: Map<String, RegionManifestEntry>,
)

@Serializable
data class RegionManifestEntry(
    val id: String,
    val country: String,
    val name: Map<String, String> = emptyMap(),
    val version: String,
    @SerialName("source_etag")
    val sourceEtag: String? = null,
    @SerialName("source_sha256")
    val sourceSha256: String? = null,
    @SerialName("db_url")
    val dbUrl: String,
    @SerialName("db_sha256")
    val dbSha256: String,
    @SerialName("db_uncompressed_sha256")
    val uncompressedDbSha256: String? = null,
    @SerialName("compressed_size_bytes")
    val compressedSizeBytes: Long = 0L,
    @SerialName("uncompressed_size_bytes")
    val uncompressedSizeBytes: Long = 0L,
    @SerialName("valid_from")
    @Serializable(with = FlexibleGtfsDateSerializer::class)
    val validFrom: Int,
    @SerialName("valid_to")
    @Serializable(with = FlexibleGtfsDateSerializer::class)
    val validTo: Int,
    @SerialName("updated_at")
    val updatedAt: String = "",
)

/**
 * Accepts YYYYMMDD integers, "YYYYMMDD" strings, or ISO "YYYY-MM-DD" strings from manifest.json.
 */
object FlexibleGtfsDateSerializer : KSerializer<Int> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("FlexibleGtfsDate", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): Int {
        if (decoder is JsonDecoder) {
            val element = decoder.decodeJsonElement()
            if (element is JsonPrimitive) {
                element.intOrNull?.let { return it }
                return GtfsDate.parseFlexible(element.content)
            }
        }
        return GtfsDate.parseFlexible(decoder.decodeString())
    }

    override fun serialize(encoder: Encoder, value: Int) {
        encoder.encodeInt(value)
    }
}
