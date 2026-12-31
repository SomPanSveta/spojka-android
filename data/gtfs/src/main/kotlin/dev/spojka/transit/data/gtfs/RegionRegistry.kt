package dev.spojka.transit.data.gtfs

import dev.spojka.transit.core.model.BoundingBox
import dev.spojka.transit.core.model.CarrierAppLink
import dev.spojka.transit.core.model.CountryCode
import dev.spojka.transit.core.model.GtfsSourceConfig
import dev.spojka.transit.core.model.LocalizedName
import dev.spojka.transit.core.model.RealtimeSourceConfig
import dev.spojka.transit.core.model.RegionCapability
import dev.spojka.transit.core.model.RegionDefinition
import dev.spojka.transit.core.model.SmsTicketOption
import dev.spojka.transit.core.model.TransitRegionProvider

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

    fun findByCoordinates(lat: Double, lon: Double, onlyEnabled: Boolean = true): List<TransitRegionProvider> {
        val cosLat = kotlin.math.cos(Math.toRadians(lat))
        return byId.values
            .filter { (!onlyEnabled || it.isEnabled) && it.definition.bbox.contains(lat, lon) }
            .sortedWith(
                compareBy<TransitRegionProvider>(
                    { provider ->
                        // Prefer regional feeds over country-wide national feeds
                        val b = provider.definition.bbox
                        (b.maxLat - b.minLat) * (b.maxLon - b.minLon) > 5.0
                    },
                    { provider ->
                        // Among overlapping regional feeds, prefer the one whose geographic center is closest
                        val b = provider.definition.bbox
                        val centerLat = (b.minLat + b.maxLat) / 2.0
                        val centerLon = (b.minLon + b.maxLon) / 2.0
                        val dLat = lat - centerLat
                        val dLon = (lon - centerLon) * cosLat
                        dLat * dLat + dLon * dLon
                    },
                    { provider ->
                        val b = provider.definition.bbox
                        (b.maxLat - b.minLat) * (b.maxLon - b.minLon)
                    },
                )
            )
    }

    companion object {
        const val REGION_BRNO_JMK = "cz_brno_jmk"
        const val REGION_TRENCIN_TSK = "sk_trencin_tsk"
        const val REGION_CZ_NATIONAL_BUS = "cz_national_bus"
        const val REGION_CZ_NATIONAL_RAIL = "cz_national_rail"
        const val REGION_CZ_PRAHA_PID = "cz_praha_pid"
        const val REGION_SK_NATIONAL_RAIL = "sk_national_rail"
        const val REGION_SK_BRATISLAVA_IDSBK = "sk_bratislava_idsbk"
        const val REGION_SK_KOSICE_KSK = "sk_kosice_ksk"
        const val REGION_SK_ZILINA_ZSK = "sk_zilina_zsk"
        const val REGION_SK_PRESOV_PSK = "sk_presov_psk"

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
                    defaultCenterLat = 49.1951,
                    defaultCenterLon = 16.6068,
                    enabled = true,
                    capabilities = setOf(
                        RegionCapability.OFFLINE_SCHEDULE,
                        RegionCapability.LIVE_GPS,
                        RegionCapability.SCHEDULE_INTERPOLATION,
                        RegionCapability.SERVICE_ALERTS,
                        RegionCapability.LOCAL_ROUTING,
                    ),
                    gtfsSource = GtfsSourceConfig(
                        directZipUrl = "https://kordis-jmk.cz/gtfs/gtfs.zip",
                        prebuiltRegionKey = REGION_BRNO_JMK,
                    ),
                    realtimeSource = RealtimeSourceConfig(
                        vehiclePositionsUrl = "https://gis.brno.cz/ags1/rest/services/ODAE/ODAE_public_transit_positional_feature_service/FeatureServer/0/query?where=1%3D1&outFields=*&f=json",
                        serviceAlertsUrl = "https://gis.brno.cz/ags1/rest/services/Hosted/IDS_JMK_v%C3%BDluky_a_odklony_zdroj_GeoJSON/FeatureServer/0/query?where=isvalid%3D%27-1%27&outFields=*&f=pjson",
                        gtfsRtVehiclePositionsUrl = "https://kordis-jmk.cz/gtfs/gtfsReal.dat",
                        gtfsRtAlertsUrl = "https://kordis-jmk.cz/gtfs/gtfsReal.dat",
                        gbfsDiscoveryUrls = listOf(
                            "https://gbfs.nextbike.net/maps/gbfs/v2/nextbike_te/gbfs.json",
                        ),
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
                            validityMinutes = 20,
                            priceNumeric = 20.0,
                        ),
                        SmsTicketOption(
                            id = "brno_75",
                            phoneNumber = "90206",
                            smsCode = "BRNO",
                            titleSk = "DPMB 75 min",
                            titleCs = "DPMB 75 min",
                            durationMinutes = 75,
                            priceLabel = "29 Kč",
                            validityMinutes = 75,
                            priceNumeric = 29.0,
                        ),
                        SmsTicketOption(
                            id = "brno_24",
                            phoneNumber = "90206",
                            smsCode = "BRNOD",
                            titleSk = "DPMB 24 hod",
                            titleCs = "DPMB 24 hod",
                            durationMinutes = 1440,
                            priceLabel = "99 Kč",
                            validityMinutes = 1440,
                            priceNumeric = 99.0,
                        ),
                    ),
                    carrierApps = listOf(
                        CarrierAppLink(
                            name = "IDS JMK Poseidon",
                            packageName = "cz.kordis.poseidon",
                            playStoreUrl = "https://play.google.com/store/apps/details?id=cz.kordis.poseidon",
                        ),
                    ),
                )
            ),
            DeclarativeTransitRegionProvider(
                RegionDefinition(
                    id = REGION_TRENCIN_TSK,
                    country = CountryCode.SK,
                    name = LocalizedName(
                        cs = "Trenčín a Trenčínský kraj (MHD Trenčín + SAD Trenčín)",
                        sk = "Trenčín a Trenčiansky kraj (MHD Trenčín + SAD Trenčín)",
                        en = "Trenčín & Trenčín Region (MHD Trenčín + SAD Trenčín)",
                    ),
                    description = LocalizedName(
                        cs = "MHD Trenčín (TD Transport) a příměstské spoje SAD Trenčín s přesnými trasami a odhadem polohy.",
                        sk = "MHD Trenčín (TD Transport) a prímestské spoje SAD Trenčín s presnými trasami a odhadom polohy.",
                        en = "MHD Trenčín urban lines & SAD Trenčín regional transit with full shapes and schedule interpolation.",
                    ),
                    timezone = "Europe/Bratislava",
                    bbox = BoundingBox(
                        minLat = 48.49,
                        minLon = 17.35,
                        maxLat = 49.32,
                        maxLon = 18.80,
                    ),
                    defaultCenterLat = 48.8945,
                    defaultCenterLon = 18.0444,
                    enabled = true,
                    capabilities = setOf(
                        RegionCapability.OFFLINE_SCHEDULE,
                        RegionCapability.SCHEDULE_INTERPOLATION,
                        RegionCapability.LOCAL_ROUTING,
                    ),
                    gtfsSource = GtfsSourceConfig(
                        directZipUrl = "https://github.com/SomPanSveta/transit-data-pipeline/releases/download/data-v1/mhd_trencin_gtfs.zip",
                        prebuiltRegionKey = REGION_TRENCIN_TSK,
                        fallbackZipUrls = listOf(
                            "https://transiq.xhyrom.dev/gtfs/sk/sad-trencin-as.zip",
                            "https://raw.githubusercontent.com/xhyrom/transiq/gtfs/gtfs/sk/sad-trencin-as.zip",
                        ),
                    ),
                    realtimeSource = null,
                    smokeTestStop = "Legionarska",
                    carrierApps = listOf(
                        CarrierAppLink(
                            name = "BUS Trenčín",
                            packageName = "eu.telmax.bustrencin.app",
                            playStoreUrl = "https://play.google.com/store/apps/details?id=eu.telmax.bustrencin.app",
                        ),
                        CarrierAppLink(
                            name = "UBIAN",
                            packageName = "sk.emtest.ubian",
                            playStoreUrl = "https://play.google.com/store/apps/details?id=sk.emtest.ubian",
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
                        cs = "Celostátní autobusové jízdní řády ČR (CIS JŘ / JDF) se živými polohami a zpožděními.",
                        sk = "Celoštátne autobusové cestovné poriadky ČR (CIS JŘ / JDF) so živými polohami a meškaniami.",
                        en = "National Czech bus feeds (CIS JŘ / JDF) with live GTFS-RT positions and delays.",
                    ),
                    timezone = "Europe/Prague",
                    bbox = BoundingBox(minLat = 48.55, minLon = 12.09, maxLat = 51.06, maxLon = 18.86),
                    enabled = true,
                    capabilities = setOf(
                        RegionCapability.OFFLINE_SCHEDULE,
                        RegionCapability.LIVE_GPS,
                        RegionCapability.SCHEDULE_INTERPOLATION,
                        RegionCapability.LOCAL_ROUTING,
                    ),
                    gtfsSource = GtfsSourceConfig(
                        directZipUrl = "https://motis.obehy.cz/get-feeds/cz-jdf-filtered-gtfs.zip",
                        prebuiltRegionKey = REGION_CZ_NATIONAL_BUS,
                    ),
                    realtimeSource = RealtimeSourceConfig(
                        gtfsRtVehiclePositionsUrl = "https://motis.obehy.cz/get-feeds/cz-jdf-gtfs-rt.pb",
                        gtfsRtTripUpdatesUrl = "https://motis.obehy.cz/get-feeds/cz-jdf-gtfs-rt.pb",
                        pollIntervalSeconds = 30,
                        attribution = "CIS JŘ / JDF via obehy.cz (CC0 1.0)",
                    ),
                    smokeTestStop = "Praha",
                    carrierApps = listOf(
                        CarrierAppLink(
                            name = "IDOS",
                            packageName = "cz.mafra.jizdnirady",
                            playStoreUrl = "https://play.google.com/store/apps/details?id=cz.mafra.jizdnirady",
                        ),
                    ),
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
                        cs = "Celostátní vlakové jízdní řády ČR (SŽ / CZPTT) se živými polohami a zpožděními.",
                        sk = "Celoštátne vlakové cestovné poriadky ČR (SŽ / CZPTT) so živými polohami a meškaniami.",
                        en = "National Czech rail feeds (SŽ / CZPTT) with live GTFS-RT positions and delays.",
                    ),
                    timezone = "Europe/Prague",
                    bbox = BoundingBox(minLat = 48.55, minLon = 12.09, maxLat = 51.06, maxLon = 18.86),
                    enabled = true,
                    capabilities = setOf(
                        RegionCapability.OFFLINE_SCHEDULE,
                        RegionCapability.LIVE_GPS,
                        RegionCapability.SCHEDULE_INTERPOLATION,
                        RegionCapability.LOCAL_ROUTING,
                    ),
                    gtfsSource = GtfsSourceConfig(
                        directZipUrl = "https://motis.obehy.cz/get-feeds/cz-czptt-gtfs.zip",
                        prebuiltRegionKey = REGION_CZ_NATIONAL_RAIL,
                    ),
                    realtimeSource = RealtimeSourceConfig(
                        gtfsRtVehiclePositionsUrl = "https://motis.obehy.cz/get-feeds/cz-czptt-gtfs-rt.pb",
                        gtfsRtTripUpdatesUrl = "https://motis.obehy.cz/get-feeds/cz-czptt-gtfs-rt.pb",
                        pollIntervalSeconds = 30,
                        attribution = "Správa železnic / CZPTT via obehy.cz (CC0 1.0)",
                    ),
                    smokeTestStop = "Praha",
                    carrierApps = listOf(
                        CarrierAppLink(
                            name = "Můj vlak",
                            packageName = "cz.cd.mujvlak.an",
                            playStoreUrl = "https://play.google.com/store/apps/details?id=cz.cd.mujvlak.an",
                        ),
                    ),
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
                        cs = "Pražská integrovaná doprava — metro, tramvaje, autobusy a vlaky PID se živými polohami a výlukami.",
                        sk = "Pražská integrovaná doprava — metro, električky, autobusy a vlaky PID so živými polohami a výlukami.",
                        en = "Prague Integrated Transit (PID) metro, trams, buses and trains with live GTFS-RT tracking.",
                    ),
                    timezone = "Europe/Prague",
                    bbox = BoundingBox(minLat = 49.50, minLon = 13.40, maxLat = 50.55, maxLon = 15.55),
                    defaultCenterLat = 50.0755,
                    defaultCenterLon = 14.4378,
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
                    realtimeSource = RealtimeSourceConfig(
                        gtfsRtVehiclePositionsUrl = "https://api.golemio.cz/v2/vehiclepositions/gtfsrt/vehicle_positions.pb",
                        gtfsRtTripUpdatesUrl = "https://api.golemio.cz/v2/vehiclepositions/gtfsrt/trip_updates.pb",
                        gtfsRtAlertsUrl = "https://api.golemio.cz/v2/vehiclepositions/gtfsrt/alerts.pb",
                        gbfsDiscoveryUrls = listOf(
                            "https://gbfs.nextbike.net/maps/gbfs/v2/nextbike_tg/gbfs.json",
                        ),
                        elevatorOutagesUrl = "https://www.dpp.cz/cestovani/bezbarierove-cestovani/stav-vytahu-a-plosin",
                        pollIntervalSeconds = 15,
                        attribution = "PID / Golemio Open Data (CC BY 4.0)",
                    ),
                    smokeTestStop = "Muzeum",
                    smsTickets = listOf(
                        SmsTicketOption(
                            id = "pid_30",
                            phoneNumber = "90206",
                            smsCode = "DPT42",
                            titleSk = "PID 30 min",
                            titleCs = "PID 30 min",
                            durationMinutes = 30,
                            priceLabel = "42 Kč",
                            validityMinutes = 30,
                            priceNumeric = 42.0,
                        ),
                        SmsTicketOption(
                            id = "pid_90",
                            phoneNumber = "90206",
                            smsCode = "DPT55",
                            titleSk = "PID 90 min",
                            titleCs = "PID 90 min",
                            durationMinutes = 90,
                            priceLabel = "55 Kč",
                            validityMinutes = 90,
                            priceNumeric = 55.0,
                        ),
                        SmsTicketOption(
                            id = "pid_24",
                            phoneNumber = "90206",
                            smsCode = "DPT150",
                            titleSk = "PID 24 hod",
                            titleCs = "PID 24 hod",
                            durationMinutes = 1440,
                            priceLabel = "150 Kč",
                            validityMinutes = 1440,
                            priceNumeric = 150.0,
                        ),
                    ),
                    carrierApps = listOf(
                        CarrierAppLink(
                            name = "PID Lítačka",
                            packageName = "cz.dpp.pidlitacka",
                            playStoreUrl = "https://play.google.com/store/apps/details?id=cz.dpp.pidlitacka",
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
                        cs = "Celostátní vlakové jízdní řády SR (ŽSR / ZSSK) se živými polohami, zpožděními a výlukami.",
                        sk = "Celoštátne vlakové cestovné poriadky SR (ŽSR / ZSSK) so živými polohami, meškaniami a výlukami.",
                        en = "National Slovak rail feeds (ŽSR / ZSSK) with live GTFS-RT positions, delays and alerts.",
                    ),
                    timezone = "Europe/Bratislava",
                    bbox = BoundingBox(minLat = 47.73, minLon = 16.83, maxLat = 49.61, maxLon = 22.56),
                    enabled = true,
                    capabilities = setOf(
                        RegionCapability.OFFLINE_SCHEDULE,
                        RegionCapability.LIVE_GPS,
                        RegionCapability.SCHEDULE_INTERPOLATION,
                        RegionCapability.SERVICE_ALERTS,
                        RegionCapability.LOCAL_ROUTING,
                    ),
                    gtfsSource = GtfsSourceConfig(
                        directZipUrl = "https://transiq.xhyrom.dev/gtfs/sk/zssk.zip",
                        prebuiltRegionKey = REGION_SK_NATIONAL_RAIL,
                    ),
                    realtimeSource = RealtimeSourceConfig(
                        gtfsRtVehiclePositionsUrl = "https://jbb.ghsq.de/gtfs/zsr/VehiclePositions",
                        gtfsRtTripUpdatesUrl = "https://jbb.ghsq.de/gtfs/zsr/TripUpdates",
                        gtfsRtAlertsUrl = "https://jbb.ghsq.de/gtfs/zsr/Alerts",
                        pollIntervalSeconds = 30,
                        attribution = "ŽSR / ZSSK GTFS-RT",
                    ),
                    smokeTestStop = "Bratislava",
                    carrierApps = listOf(
                        CarrierAppLink(
                            name = "Ideme vlakom",
                            packageName = "sk.zssk.idemevlakom",
                            playStoreUrl = "https://play.google.com/store/apps/details?id=sk.zssk.idemevlakom",
                        ),
                    ),
                )
            ),
            DeclarativeTransitRegionProvider(
                RegionDefinition(
                    id = REGION_SK_BRATISLAVA_IDSBK,
                    country = CountryCode.SK,
                    name = LocalizedName(
                        cs = "Bratislava a IDS BK",
                        sk = "Bratislava a IDS BK",
                        en = "Bratislava & IDS BK",
                    ),
                    description = LocalizedName(
                        cs = "MHD Bratislava (DPB) a regionální linky IDS BK s offline jízdními řády.",
                        sk = "MHD Bratislava (DPB) a regionálne linky IDS BK s offline cestovnými poriadkami.",
                        en = "Bratislava urban transit (DPB) & IDS BK regional lines with offline schedules.",
                    ),
                    timezone = "Europe/Bratislava",
                    bbox = BoundingBox(minLat = 47.99, minLon = 16.83, maxLat = 48.66, maxLon = 17.65),
                    defaultCenterLat = 48.1486,
                    defaultCenterLon = 17.1077,
                    enabled = true,
                    capabilities = setOf(
                        RegionCapability.OFFLINE_SCHEDULE,
                        RegionCapability.SCHEDULE_INTERPOLATION,
                        RegionCapability.LOCAL_ROUTING,
                    ),
                    gtfsSource = GtfsSourceConfig(
                        directZipUrl = "https://transiq.xhyrom.dev/gtfs/sk/dpb.zip",
                        prebuiltRegionKey = REGION_SK_BRATISLAVA_IDSBK,
                    ),
                    realtimeSource = RealtimeSourceConfig(
                        gbfsDiscoveryUrls = listOf(
                            "https://gbfs.nextbike.net/maps/gbfs/v2/nextbike_bi/gbfs.json",
                            "https://whitebikes.info/gbfs.json",
                        ),
                        attribution = "nextbike Slovakia / WhiteBikes GBFS",
                    ),
                    smokeTestStop = "Hlavna stanica",
                    smsTickets = listOf(
                        SmsTicketOption(
                            id = "ba_40",
                            phoneNumber = "1140",
                            smsCode = "A",
                            titleSk = "DPB 40 min",
                            titleCs = "DPB 40 min",
                            durationMinutes = 40,
                            priceLabel = "1,20 €",
                            validityMinutes = 40,
                            priceNumeric = 1.20,
                        ),
                        SmsTicketOption(
                            id = "ba_70",
                            phoneNumber = "1100",
                            smsCode = "A",
                            titleSk = "DPB 70 min",
                            titleCs = "DPB 70 min",
                            durationMinutes = 70,
                            priceLabel = "1,80 €",
                            validityMinutes = 70,
                            priceNumeric = 1.80,
                        ),
                        SmsTicketOption(
                            id = "ba_24",
                            phoneNumber = "1124",
                            smsCode = "A",
                            titleSk = "DPB 24 hod",
                            titleCs = "DPB 24 hod",
                            durationMinutes = 1440,
                            priceLabel = "5,40 €",
                            validityMinutes = 1440,
                            priceNumeric = 5.40,
                        ),
                    ),
                    carrierApps = listOf(
                        CarrierAppLink(
                            name = "IDS BK",
                            packageName = "sk.idsbk.mobileapp",
                            playStoreUrl = "https://play.google.com/store/apps/details?id=sk.idsbk.mobileapp",
                        ),
                    ),
                )
            ),
            DeclarativeTransitRegionProvider(
                RegionDefinition(
                    id = REGION_SK_KOSICE_KSK,
                    country = CountryCode.SK,
                    name = LocalizedName(
                        cs = "Košice a IDS Východ",
                        sk = "Košice a IDS Východ",
                        en = "Košice & IDS Východ",
                    ),
                    description = LocalizedName(
                        cs = "Regionální a příměstské spoje Košického kraje (IDS Východ / eurobus / ARRIVA Michalovce).",
                        sk = "Regionálne a prímestské spoje Košického kraja (IDS Východ / eurobus / ARRIVA Michalovce).",
                        en = "Košice region & IDS Východ transit feeds.",
                    ),
                    timezone = "Europe/Bratislava",
                    bbox = BoundingBox(minLat = 48.35, minLon = 20.15, maxLat = 49.05, maxLon = 22.40),
                    defaultCenterLat = 48.7164,
                    defaultCenterLon = 21.2611,
                    enabled = true,
                    capabilities = setOf(
                        RegionCapability.OFFLINE_SCHEDULE,
                        RegionCapability.SCHEDULE_INTERPOLATION,
                        RegionCapability.LOCAL_ROUTING,
                    ),
                    gtfsSource = GtfsSourceConfig(
                        directZipUrl = "https://transiq.xhyrom.dev/gtfs/sk/eurobus-as.zip",
                        prebuiltRegionKey = REGION_SK_KOSICE_KSK,
                    ),
                    realtimeSource = null,
                    smokeTestStop = "Kosice",
                    smsTickets = listOf(
                        SmsTicketOption(
                            id = "ke_60",
                            phoneNumber = "1166",
                            smsCode = "A",
                            titleSk = "MHD Košice 60 min",
                            titleCs = "MHD Košice 60 min",
                            durationMinutes = 60,
                            priceLabel = "1,50 €",
                            validityMinutes = 60,
                            priceNumeric = 1.50,
                        ),
                    ),
                    carrierApps = listOf(
                        CarrierAppLink(
                            name = "UBIAN",
                            packageName = "sk.emtest.ubian",
                            playStoreUrl = "https://play.google.com/store/apps/details?id=sk.emtest.ubian",
                        ),
                    ),
                )
            ),
            DeclarativeTransitRegionProvider(
                RegionDefinition(
                    id = REGION_SK_ZILINA_ZSK,
                    country = CountryCode.SK,
                    name = LocalizedName(
                        cs = "Žilina a IDS ŽSK",
                        sk = "Žilina a IDS ŽSK",
                        en = "Žilina & IDS ŽSK",
                    ),
                    description = LocalizedName(
                        cs = "Regionální a příměstské spoje Žilinského kraje (IDS ŽSK / SAD Žilina / ARRIVA Liorbus).",
                        sk = "Regionálne a prímestské spoje Žilinského kraja (IDS ŽSK / SAD Žilina / ARRIVA Liorbus).",
                        en = "Žilina region & IDS ŽSK transit feeds.",
                    ),
                    timezone = "Europe/Bratislava",
                    bbox = BoundingBox(minLat = 48.80, minLon = 18.30, maxLat = 49.55, maxLon = 20.10),
                    defaultCenterLat = 49.2231,
                    defaultCenterLon = 18.7394,
                    enabled = true,
                    capabilities = setOf(
                        RegionCapability.OFFLINE_SCHEDULE,
                        RegionCapability.SCHEDULE_INTERPOLATION,
                        RegionCapability.LOCAL_ROUTING,
                    ),
                    gtfsSource = GtfsSourceConfig(
                        directZipUrl = "https://transiq.xhyrom.dev/gtfs/sk/sad-zilina-as.zip",
                        prebuiltRegionKey = REGION_SK_ZILINA_ZSK,
                    ),
                    realtimeSource = null,
                    smokeTestStop = "Zilina",
                    carrierApps = listOf(
                        CarrierAppLink(
                            name = "UBIAN",
                            packageName = "sk.emtest.ubian",
                            playStoreUrl = "https://play.google.com/store/apps/details?id=sk.emtest.ubian",
                        ),
                    ),
                )
            ),
            DeclarativeTransitRegionProvider(
                RegionDefinition(
                    id = REGION_SK_PRESOV_PSK,
                    country = CountryCode.SK,
                    name = LocalizedName(
                        cs = "Prešov a PSK (DPMP / SAD Prešov)",
                        sk = "Prešov a PSK (DPMP / SAD Prešov)",
                        en = "Prešov & PSK (DPMP / SAD Prešov)",
                    ),
                    description = LocalizedName(
                        cs = "MHD Prešov (DPMP) a regionální autobusové linky Prešovského kraje.",
                        sk = "MHD Prešov (DPMP) a regionálne autobusové linky Prešovského kraja.",
                        en = "Prešov urban transit (DPMP) & Prešov region buses.",
                    ),
                    timezone = "Europe/Bratislava",
                    bbox = BoundingBox(minLat = 48.75, minLon = 20.80, maxLat = 49.45, maxLon = 22.25),
                    defaultCenterLat = 48.9986,
                    defaultCenterLon = 21.2391,
                    enabled = true,
                    capabilities = setOf(
                        RegionCapability.OFFLINE_SCHEDULE,
                        RegionCapability.SCHEDULE_INTERPOLATION,
                        RegionCapability.LOCAL_ROUTING,
                    ),
                    gtfsSource = GtfsSourceConfig(
                        directZipUrl = "https://transiq.xhyrom.dev/gtfs/sk/dpmp.zip",
                        prebuiltRegionKey = REGION_SK_PRESOV_PSK,
                    ),
                    realtimeSource = null,
                    smokeTestStop = "Trojica",
                    smsTickets = listOf(
                        SmsTicketOption(
                            id = "po_60_z1",
                            phoneNumber = "1144",
                            smsCode = "A",
                            titleSk = "MHD Prešov 60 min (I. pásmo)",
                            titleCs = "MHD Prešov 60 min (I. pásmo)",
                            durationMinutes = 60,
                            priceLabel = "1,50 €",
                            validityMinutes = 60,
                            priceNumeric = 1.50,
                        ),
                        SmsTicketOption(
                            id = "po_60_all",
                            phoneNumber = "1144",
                            smsCode = "2",
                            titleSk = "MHD Prešov 60 min (celosieťový)",
                            titleCs = "MHD Prešov 60 min (celosíťový)",
                            durationMinutes = 60,
                            priceLabel = "1,60 €",
                            validityMinutes = 60,
                            priceNumeric = 1.60,
                        ),
                    ),
                    carrierApps = listOf(
                        CarrierAppLink(
                            name = "UBIAN",
                            packageName = "sk.emtest.ubian",
                            playStoreUrl = "https://play.google.com/store/apps/details?id=sk.emtest.ubian",
                        ),
                    ),
                )
            ),
        )
    }
}
