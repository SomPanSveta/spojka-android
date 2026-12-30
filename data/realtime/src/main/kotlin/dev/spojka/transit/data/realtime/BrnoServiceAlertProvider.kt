package dev.spojka.transit.data.realtime

import dev.spojka.transit.core.model.AlertEffect
import dev.spojka.transit.core.model.AlertSeverity
import dev.spojka.transit.core.model.ServiceAlert
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.http.isSuccess
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Serializable
data class BrnoAlertsResponseDto(
    val features: List<BrnoAlertFeatureDto> = emptyList(),
    val error: ArcGisErrorDto? = null,
)

@Serializable
data class BrnoAlertFeatureDto(
    val attributes: BrnoAlertAttributesDto? = null,
)

@Serializable
data class BrnoAlertAttributesDto(
    @SerialName("objectid")
    val objectId: Long? = null,
    @SerialName("diversionid")
    val diversionId: Long? = null,
    @SerialName("title")
    val title: String? = null,
    @SerialName("number_")
    val numberInfo: String? = null,
    @SerialName("publictext")
    val publicText: String? = null,
    @SerialName("affectedlines")
    val affectedLines: String? = null,
    @SerialName("validfrom")
    val validFrom: String? = null,
    @SerialName("validto")
    val validTo: String? = null,
    @SerialName("type_")
    val typeCode: String? = null,
    @SerialName("isvalid")
    val isValid: String? = null,
    @SerialName("latitude")
    val latitude: Double? = null,
    @SerialName("longitude")
    val longitude: Double? = null,
)

/**
 * Live service alerts / disruptions provider for Brno & IDS JMK using the verified
 * unauthenticated OpenDataBrno ArcGIS FeatureServer (`IDS_JMK_výluky_a_odklony_zdroj_GeoJSON`).
 */
class BrnoServiceAlertProvider(
    private val httpClient: HttpClient,
    private val feedUrl: String = DEFAULT_FEED_URL,
    override val regionId: String = "cz_brno_jmk",
) : ServiceAlertProvider {

    override suspend fun fetchAlerts(): Result<List<ServiceAlert>> = runCatching {
        val response = httpClient.get(feedUrl)
        check(response.status.isSuccess()) {
            "Brno alerts feed returned HTTP ${response.status.value}"
        }
        val payload: BrnoAlertsResponseDto = response.body()
        if (payload.error != null) {
            error("ArcGIS alerts error ${payload.error.code}: ${payload.error.message}")
        }
        mapAlerts(payload, regionId)
    }

    companion object {
        const val DEFAULT_FEED_URL =
            "https://gis.brno.cz/ags1/rest/services/Hosted/IDS_JMK_v%C3%BDluky_a_odklony_zdroj_GeoJSON/FeatureServer/0/query?where=isvalid%3D%27-1%27&outFields=*&f=pjson"

        private val PRAGUE_ZONE: ZoneId = ZoneId.of("Europe/Prague")
        private val DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")
        private val LINE_SPLIT_REGEX = Regex("[,;\\s]+")

        fun mapAlerts(payload: BrnoAlertsResponseDto, regionId: String): List<ServiceAlert> =
            payload.features.mapNotNull { feature ->
                val attrs = feature.attributes ?: return@mapNotNull null
                if (attrs.isValid != null && attrs.isValid != "-1" && !attrs.isValid.equals("true", ignoreCase = true)) {
                    return@mapNotNull null
                }

                val baseTitle = attrs.title?.trim().orEmpty()
                val extra = attrs.numberInfo?.trim().orEmpty()
                val combinedTitle = when {
                    baseTitle.isEmpty() -> extra
                    extra.isEmpty() || extra.equals(baseTitle, ignoreCase = true) || extra.startsWith(baseTitle, ignoreCase = true) ->
                        extra.ifEmpty { baseTitle }
                    else -> "$baseTitle — $extra"
                }
                if (combinedTitle.isBlank()) return@mapNotNull null

                val lines = attrs.affectedLines
                    ?.split(LINE_SPLIT_REGEX)
                    ?.map { it.trim() }
                    ?.filter { it.isNotEmpty() }
                    ?.distinct()
                    ?: emptyList()

                val lat = attrs.latitude?.takeIf { SchedulePositionInterpolator.isValidCoordinate(it, attrs.longitude ?: 0.0) }
                val lon = attrs.longitude?.takeIf { lat != null }

                ServiceAlert(
                    id = "idsjmk_${attrs.diversionId ?: attrs.objectId ?: combinedTitle.hashCode()}",
                    regionId = regionId,
                    title = combinedTitle,
                    description = attrs.publicText?.trim().orEmpty(),
                    severity = mapSeverity(attrs.typeCode),
                    effect = classifyEffect(attrs.typeCode, "$combinedTitle ${attrs.publicText.orEmpty()}"),
                    affectedRouteShortNames = lines,
                    activeFromEpochMs = parseCzechDateTime(attrs.validFrom),
                    activeUntilEpochMs = parseCzechDateTime(attrs.validTo),
                    lat = lat,
                    lon = lon,
                )
            }

        private fun parseCzechDateTime(raw: String?): Long? {
            if (raw.isNullOrBlank()) return null
            return runCatching {
                LocalDateTime.parse(raw.trim(), DATE_FORMATTER)
                    .atZone(PRAGUE_ZONE)
                    .toInstant()
                    .toEpochMilli()
            }.getOrNull()
        }

        private fun mapSeverity(typeCode: String?): AlertSeverity = when (typeCode?.trim()?.uppercase()) {
            "M" -> AlertSeverity.SEVERE
            "Z", "V" -> AlertSeverity.WARNING
            else -> AlertSeverity.INFO
        }

        private fun classifyEffect(typeCode: String?, text: String): AlertEffect {
            val lower = text.lowercase()
            return when {
                "přesun" in lower || "přeložen" in lower -> AlertEffect.STOP_MOVED
                "odklon" in lower || "výluka" in lower || typeCode.equals("V", ignoreCase = true) -> AlertEffect.DETOUR
                "přerušení" in lower || "nejezdí" in lower -> AlertEffect.NO_SERVICE
                "zpoždění" in lower -> AlertEffect.SIGNIFICANT_DELAYS
                else -> AlertEffect.MODIFIED_SERVICE
            }
        }
    }
}
