package dev.spoj.transit.data.gtfs

import dev.spoj.transit.core.model.BoundingBox
import dev.spoj.transit.core.model.CountryCode
import dev.spoj.transit.core.model.GtfsSourceConfig
import dev.spoj.transit.core.model.LocalizedName
import dev.spoj.transit.core.model.RealtimeSourceConfig
import dev.spoj.transit.core.model.RegionCapability
import dev.spoj.transit.core.model.RegionDefinition
import dev.spoj.transit.core.model.SmsTicketOption
import dev.spoj.transit.core.model.TransitRegionProvider

class DeclarativeTransitRegionProvider(
    override val definition: RegionDefinition,
) : TransitRegionProvider

/**
 * Central declarative registry of transit regions.
 * Adding a new CZ/SK city or national feed requires ONLY registering a provider entry here —
 * never adding `if (city == ...)` checks in UI or ViewModel layers.
 */
class RegionRegistry(
    providers: List<TransitRegionProvider> = defaultProviders(),
) {
    private val byId: Map<String, TransitRegionProvider> = providers.associateBy { it.id }

    fun allRegions(): List<TransitRegionProvider> = byId.values.toList()

    fun enabledRegions(): List<TransitRegionProvider> = byId.values.filter { it.isEnabled }

    fun getById(regionId: String): TransitRegionProvider? = byId[regionId]

    fun findByCoordinates(lat: Double, lon: Double, onlyEnabled: Boolean = true): List<TransitRegionProvider> =
        byId.values
            .filter { (!onlyEnabled || it.isEnabled) && it.definition.bbox.contains(lat, lon) }
            .sortedBy { provider ->
                // Prefer smaller (more specific) regional bounding boxes over national feeds
                val b = provider.definition.bbox
                (b.maxLat - b.minLat) * (b.maxLon - b.minLon)
            }

    companion object {
        const val REGION_BRNO_JMK = "cz_brno_jmk"
        const val REGION_TRENCIN_TSK = "sk_trencin_tsk"
        const val REGION_CZ_NATIONAL_BUS = "cz_national_bus"
        const val REGION_CZ_NATIONAL_RAIL = "cz_national_rail"
        const val REGION_CZ_PRAHA_PID = "cz_praha_pid"
        const val REGION_SK_NATIONAL_RAIL = "sk_national_rail"

        const val DEFAULT_MANIFEST_URL =
            "https://github.com/SomPanSveta/transit-data-pipeline/releases/download/data-v1/manifest.json"

        fun defaultProviders(): List<TransitRegionProvider> = listOf(
            DeclarativeTransitRegionProvider(
                RegionDefinition(
                    id = REGION_BRNO_JMK,
                    country = CountryCode.CZ,
                    name = LocalizedName(
                        cs = "Brno a Jihomoravský kraj (IDS JMK)",
                        sk = "Brno a Juhomoravský kraj (IDS JMK)",
                        en = "Brno & South Moravia (IDS JMK)",
                    ),
                    description = LocalizedName(
                        cs = "MHD Brno (DPMB) a regionální vlaky a autobusy IDS JMK včetně výluk a polohy vozidel.",
                        sk = "MHD Brno (DPMB) a regionálne vlaky a autobusy IDS JMK vrátane výluk a polohy vozidiel.",
                        en = "Brno urban transit (DPMB) & IDS JMK regional lines with live alerts and vehicle tracking.",
                    ),
                    timezone = "Europe/Prague",
                    bbox = BoundingBox(
                        minLat = 48.61,
                        minLon = 15.54,
                        maxLat = 49.65,
                        maxLon = 17.65,
                    ),
                    enabled = true,
                    capabilities = setOf(
                        RegionCapability.OFFLINE_SCHEDULE,
                        RegionCapability.LIVE_GPS,
                        RegionCapability.SCHEDULE_INTERPOLATION,
                        RegionCapability.SERVICE_ALERTS,
                        RegionCapability.LOCAL_ROUTING,
                    ),
                    gtfsSource = GtfsSourceConfig(
                        directZipUrl = "https://www.arcgis.com/sharing/rest/content/items/379d2e9a7907460c8ca7fda1f3e84328/data",
                        prebuiltRegionKey = REGION_BRNO_JMK,
                    ),
                    realtimeSource = RealtimeSourceConfig(
                        vehiclePositionsUrl = "https://gis.brno.cz/ags1/rest/services/ODAE/ODAE_public_transit_positional_feature_service/FeatureServer/0/query?where=1%3D1&outFields=*&f=json",
                        serviceAlertsUrl = "https://gis.brno.cz/ags1/rest/services/Hosted/IDS_JMK_v%C3%BDluky_a_odklony_zdroj_GeoJSON/FeatureServer/0/query?where=isvalid%3D%27-1%27&outFields=*&f=pjson",
                        gtfsRtVehiclePositionsUrl = "https://kordis-jmk.cz/gtfs/gtfsReal.dat",
                        gtfsRtAlertsUrl = "https://kordis-jmk.cz/gtfs/gtfsReal.dat",
                        pollIntervalSeconds = 15,
                        attribution = "OpenDataBrno / KORDIS JMK / DPMB (CC BY 4.0)",
                    ),
                    smokeTestStop = "Hlavni nadrazi",
                    smsTickets = listOf(
                        SmsTicketOption(
                            id = "brno_20",
                            phoneNumber = "90206",
                            smsCode = "BRNO20",
                            titleSk = "DPMB 20 min",
                            titleCs = "DPMB 20 min",
                            durationMinutes = 20,
                            priceLabel = "20 Kč",
                        ),
                        SmsTicketOption(
                            id = "brno_75",
                            phoneNumber = "90206",
                            smsCode = "BRNO75",
                            titleSk = "DPMB 75 min",
                            titleCs = "DPMB 75 min",
                            durationMinutes = 75,
                            priceLabel = "29 Kč",
                        ),
                        SmsTicketOption(
                            id = "brno_24",
                            phoneNumber = "90206",
                            smsCode = "BRNO24",
                            titleSk = "DPMB 24 hod",
                            titleCs = "DPMB 24 hod",
                            durationMinutes = 1440,
                            priceLabel = "99 Kč",
                        ),
                    ),
                )
            ),
            DeclarativeTransitRegionProvider(
                RegionDefinition(
                    id = REGION_TRENCIN_TSK,
                    country = CountryCode.SK,
                    name = LocalizedName(
                        cs = "Trenčín a Trenčínský kraj (SAD Trenčín / TSK)",
                        sk = "Trenčín a Trenčiansky kraj (SAD Trenčín / TSK)",
                        en = "Trenčín & Trenčín Region (SAD Trenčín / TSK)",
                    ),
                    description = LocalizedName(
                        cs = "Regionální a příměstské spoje Trenčínského kraje s přesnými trasami a odhadem polohy.",
                        sk = "Regionálne a prímestské spoje Trenčianskeho kraja s presnými trasami a odhadom polohy.",
                        en = "Trenčín & TSK regional transit with full shapes and schedule-interpolated vehicles.",
                    ),
                    timezone = "Europe/Bratislava",
                    bbox = BoundingBox(
                        minLat = 48.49,
                        minLon = 17.35,
                        maxLat = 49.32,
                        maxLon = 18.80,
                    ),
                    enabled = true,
                    capabilities = setOf(
                        RegionCapability.OFFLINE_SCHEDULE,
                        RegionCapability.SCHEDULE_INTERPOLATION,
                        RegionCapability.LOCAL_ROUTING,
                    ),
                    gtfsSource = GtfsSourceConfig(
                        directZipUrl = "https://transiq.xhyrom.dev/gtfs/sk/sad-trencin-as.zip",
                        prebuiltRegionKey = REGION_TRENCIN_TSK,
                        fallbackZipUrls = listOf(
                            "https://raw.githubusercontent.com/xhyrom/transiq/gtfs/gtfs/sk/sad-trencin-as.zip",
                        ),
                    ),
                    realtimeSource = null,
                    smokeTestStop = "Trencin",
                    smsTickets = listOf(
                        SmsTicketOption(
                            id = "trencin_60",
                            phoneNumber = "1100",
                            smsCode = "TN",
                            titleSk = "MHD Trenčín 60 min",
                            titleCs = "MHD Trenčín 60 min",
                            durationMinutes = 60,
                            priceLabel = "1,20 €",
                        ),
                    ),
                )
            ),
            DeclarativeTransitRegionProvider(
                RegionDefinition(
                    id = REGION_CZ_NATIONAL_BUS,
                    country = CountryCode.CZ,
                    name = LocalizedName(
                        cs = "Česká republika — autobusy (CIS JŘ)",
                        sk = "Česká republika — autobusy (CIS JŘ)",
                        en = "Czech Republic National Buses (CIS JŘ)",
                    ),
                    description = LocalizedName(
                        cs = "Celostátní autobusové jízdní řády ČR (Fáze 2).",
                        sk = "Celoštátne autobusové cestovné poriadky ČR (Fáza 2).",
                        en = "National Czech bus feeds (Phase 2).",
                    ),
                    timezone = "Europe/Prague",
                    bbox = BoundingBox(minLat = 48.55, minLon = 12.09, maxLat = 51.06, maxLon = 18.86),
                    enabled = false,
                    capabilities = setOf(
                        RegionCapability.OFFLINE_SCHEDULE,
                        RegionCapability.SCHEDULE_INTERPOLATION,
                    ),
                    gtfsSource = GtfsSourceConfig(
                        directZipUrl = "https://motis.obehy.cz/get-feeds/cz-jdf-filtered-gtfs.zip",
                        prebuiltRegionKey = REGION_CZ_NATIONAL_BUS,
                    ),
                    realtimeSource = null,
                    smokeTestStop = "Praha",
                )
            ),
            DeclarativeTransitRegionProvider(
                RegionDefinition(
                    id = REGION_CZ_NATIONAL_RAIL,
                    country = CountryCode.CZ,
                    name = LocalizedName(
                        cs = "Česká republika — vlaky (SŽ / CZPTT)",
                        sk = "Česká republika — vlaky (SŽ / CZPTT)",
                        en = "Czech Republic National Rail (SŽ / CZPTT)",
                    ),
                    description = LocalizedName(
                        cs = "Celostátní vlakové jízdní řády ČR (SŽ / CZPTT).",
                        sk = "Celoštátne vlakové cestovné poriadky ČR (SŽ / CZPTT).",
                        en = "National Czech rail feeds (SŽ / CZPTT).",
                    ),
                    timezone = "Europe/Prague",
                    bbox = BoundingBox(minLat = 48.55, minLon = 12.09, maxLat = 51.06, maxLon = 18.86),
                    enabled = true,
                    capabilities = setOf(
                        RegionCapability.OFFLINE_SCHEDULE,
                        RegionCapability.SCHEDULE_INTERPOLATION,
                        RegionCapability.LOCAL_ROUTING,
                    ),
                    gtfsSource = GtfsSourceConfig(
                        directZipUrl = "https://motis.obehy.cz/get-feeds/cz-czptt-gtfs.zip",
                        prebuiltRegionKey = REGION_CZ_NATIONAL_RAIL,
                    ),
                    realtimeSource = null,
                    smokeTestStop = "Praha",
                )
            ),
            DeclarativeTransitRegionProvider(
                RegionDefinition(
                    id = REGION_CZ_PRAHA_PID,
                    country = CountryCode.CZ,
                    name = LocalizedName(
                        cs = "Praha a Středočeský kraj (PID)",
                        sk = "Praha a Stredočeský kraj (PID)",
                        en = "Prague & Central Bohemia (PID)",
                    ),
                    description = LocalizedName(
                        cs = "Pražská integrovaná doprava — metro, tramvaje, autobusy a vlaky PID.",
                        sk = "Pražská integrovaná doprava — metro, električky, autobusy a vlaky PID.",
                        en = "Prague Integrated Transit (PID) metro, trams, buses and trains.",
                    ),
                    timezone = "Europe/Prague",
                    bbox = BoundingBox(minLat = 49.50, minLon = 13.40, maxLat = 50.55, maxLon = 15.55),
                    enabled = true,
                    capabilities = setOf(
                        RegionCapability.OFFLINE_SCHEDULE,
                        RegionCapability.LIVE_GPS,
                        RegionCapability.SCHEDULE_INTERPOLATION,
                        RegionCapability.SERVICE_ALERTS,
                        RegionCapability.LOCAL_ROUTING,
                    ),
                    gtfsSource = GtfsSourceConfig(
                        directZipUrl = "https://data.pid.cz/PID_GTFS.zip",
                        prebuiltRegionKey = REGION_CZ_PRAHA_PID,
                    ),
                    realtimeSource = null,
                    smokeTestStop = "Muzeum",
                    smsTickets = listOf(
                        SmsTicketOption(
                            id = "pid_30",
                            phoneNumber = "90206",
                            smsCode = "DPT31",
                            titleSk = "PID 30 min",
                            titleCs = "PID 30 min",
                            durationMinutes = 30,
                            priceLabel = "31 Kč",
                        ),
                        SmsTicketOption(
                            id = "pid_90",
                            phoneNumber = "90206",
                            smsCode = "DPT42",
                            titleSk = "PID 90 min",
                            titleCs = "PID 90 min",
                            durationMinutes = 90,
                            priceLabel = "42 Kč",
                        ),
                        SmsTicketOption(
                            id = "pid_24",
                            phoneNumber = "90206",
                            smsCode = "DPT120",
                            titleSk = "PID 24 hod",
                            titleCs = "PID 24 hod",
                            durationMinutes = 1440,
                            priceLabel = "120 Kč",
                        ),
                    ),
                )
            ),
            DeclarativeTransitRegionProvider(
                RegionDefinition(
                    id = REGION_SK_NATIONAL_RAIL,
                    country = CountryCode.SK,
                    name = LocalizedName(
                        cs = "Slovensko — vlaky (ŽSR / ZSSK)",
                        sk = "Slovensko — vlaky (ŽSR / ZSSK)",
                        en = "Slovakia National Rail (ŽSR / ZSSK)",
                    ),
                    description = LocalizedName(
                        cs = "Celostátní vlakové jízdní řády SR (ŽSR / ZSSK).",
                        sk = "Celoštátne vlakové cestovné poriadky SR (ŽSR / ZSSK).",
                        en = "National Slovak rail feeds (ŽSR / ZSSK).",
                    ),
                    timezone = "Europe/Bratislava",
                    bbox = BoundingBox(minLat = 47.73, minLon = 16.83, maxLat = 49.61, maxLon = 22.56),
                    enabled = true,
                    capabilities = setOf(
                        RegionCapability.OFFLINE_SCHEDULE,
                        RegionCapability.SCHEDULE_INTERPOLATION,
                        RegionCapability.LOCAL_ROUTING,
                    ),
                    gtfsSource = GtfsSourceConfig(
                        directZipUrl = "https://transiq.xhyrom.dev/gtfs/sk/zssk.zip",
                        prebuiltRegionKey = REGION_SK_NATIONAL_RAIL,
                    ),
                    realtimeSource = null,
                    smokeTestStop = "Bratislava",
                )
            ),
        )
    }
}
