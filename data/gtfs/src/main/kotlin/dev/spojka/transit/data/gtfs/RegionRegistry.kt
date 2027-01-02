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
        const val REGION_CZ_ZLIN_IDZK = "cz_zlin_idzk"
        const val REGION_CZ_PLZEN_PMDP = "cz_plzen_pmdp"
        const val REGION_CZ_OLOMOUC_DPMO = "cz_olomouc_dpmo"
        const val REGION_SK_NATIONAL_RAIL = "sk_national_rail"
        const val REGION_SK_BRATISLAVA_IDSBK = "sk_bratislava_idsbk"
        const val REGION_SK_KOSICE_KSK = "sk_kosice_ksk"
        const val REGION_SK_ZILINA_ZSK = "sk_zilina_zsk"
        const val REGION_SK_PRESOV_PSK = "sk_presov_psk"
        const val REGION_SK_BANSKA_BYSTRICA_BBSK = "sk_banska_bystrica_bbsk"
        const val REGION_SK_NITRA_NSK = "sk_nitra_nsk"
        const val REGION_SK_TRNAVA_TTSK = "sk_trnava_ttsk"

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
                        CarrierAppLink(
                            name = "Brno iD (Šalinkarta web)",
                            packageName = "",
                            playStoreUrl = "https://www.brnoid.cz/cs/koupit-jizdenku-brno",
                            isWebPortal = true,
                            localizedName = LocalizedName(
                                cs = "Brno iD (Šalinkarta / e-shop)",
                                sk = "Brno iD (Šalinkarta / e-shop)",
                                en = "Brno iD (Šalinkarta / e-shop)",
                            ),
                        ),
                    ),
                    ticketPaymentHint = LocalizedName(
                        cs = "Tip: V MHD Brno stačí přiložit platební kartu (Beep & Go) — 15 min za 20 Kč (při výstupu pípnout znovu), 60 min za 25 Kč, denní strop 90 Kč.",
                        sk = "Tip: V MHD Brno stačí priložiť platobnú kartu (Beep & Go) — 15 min za 20 Kč (pri výstupe pípnuť znova), 60 min za 25 Kč, denný strop 90 Kč.",
                        en = "Tip: In Brno MHD tap a contactless card (Beep & Go) — 20 CZK / 15 min (tap out), 25 CZK / 60 min, 90 CZK daily cap.",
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
                        cs = "MHD Trenčín (TD Transport), SAD Trenčín a SAD Prievidza (Horná Nitra, Bánovce n. B.).",
                        sk = "MHD Trenčín (TD Transport), SAD Trenčín a SAD Prievidza (Horná Nitra, Bánovce n. B.).",
                        en = "MHD Trenčín urban lines, SAD Trenčín & SAD Prievidza regional transit.",
                    ),
                    timezone = "Europe/Bratislava",
                    bbox = BoundingBox(
                        minLat = 48.47,
                        minLon = 17.34,
                        maxLat = 49.33,
                        maxLon = 19.17,
                    ),
                    defaultCenterLat = 48.8945,
                    defaultCenterLon = 18.0444,
                    enabled = true,
                    capabilities = setOf(
                        RegionCapability.OFFLINE_SCHEDULE,
                        RegionCapability.SCHEDULE_INTERPOLATION,
                        RegionCapability.SERVICE_ALERTS,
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
                    realtimeSource = RealtimeSourceConfig(
                        serviceAlertsUrl = "https://trencin.transdev.sk/wp-json/wp/v2/posts?per_page=10&_fields=id,date,modified,link,title,excerpt",
                        attribution = "TD Transport / Transdev Trenčín",
                    ),
                    smokeTestStop = "Legionarska",
                    carrierApps = listOf(
                        CarrierAppLink(
                            name = "BUS Trenčín",
                            packageName = "eu.telmax.bustrencin.app",
                            playStoreUrl = "https://play.google.com/store/apps/details?id=eu.telmax.bustrencin.app",
                        ),
                        CarrierAppLink(
                            name = "CYRIL",
                            packageName = "sk.cyril",
                            playStoreUrl = "https://play.google.com/store/apps/details?id=sk.cyril",
                        ),
                        CarrierAppLink(
                            name = "UBIAN",
                            packageName = "sk.emtest.ubian",
                            playStoreUrl = "https://play.google.com/store/apps/details?id=sk.emtest.ubian",
                        ),
                        CarrierAppLink(
                            name = "Stav dopravnej karty (Transdev web)",
                            packageName = "",
                            playStoreUrl = "https://eshoptrencin.transdev.sk/#/",
                            isWebPortal = true,
                            localizedName = LocalizedName(
                                cs = "Stav dopravní karty (Transdev web)",
                                sk = "Stav dopravnej karty (Transdev web)",
                                en = "Transit card balance (Transdev web)",
                            ),
                        ),
                    ),
                    ticketPaymentHint = LocalizedName(
                        cs = "Tip: 60 min přestupní jízdenka v MHD Trenčín stojí 0,80 € (dopravní karta / appka), 1,00 € (platební karta ve vozidle) nebo 2,00 € v hotovosti u řidiče.",
                        sk = "Tip: 60 min prestupný lístok v MHD Trenčín stojí 0,80 € (dopravná karta / appka), 1,00 € (platobná karta vo vozidle) alebo 2,00 € v hotovosti u vodiča.",
                        en = "Tip: A 60-min transfer ticket in MHD Trenčín costs 0.80 € (transit card/app), 1.00 € (contactless bank card), or 2.00 € cash from the driver.",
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
                        cs = "Žilina, Martin / Vrútky a IDS ŽSK",
                        sk = "Žilina, Martin / Vrútky a IDS ŽSK",
                        en = "Žilina, Martin / Vrútky & IDS ŽSK",
                    ),
                    description = LocalizedName(
                        cs = "MHD Martin a Vrútky (DPMM) a regionální a příměstské spoje Žilinského kraje (IDS ŽSK / SAD Žilina / ARRIVA Liorbus).",
                        sk = "MHD Martin a Vrútky (DPMM) a regionálne a prímestské spoje Žilinského kraja (IDS ŽSK / SAD Žilina / ARRIVA Liorbus).",
                        en = "MHD Martin & Vrútky urban buses (DPMM) & Žilina region / IDS ŽSK transit feeds.",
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
                        cs = "Prešov, Poprad a PSK (MHD Prešov / MHD Poprad / SAD)",
                        sk = "Prešov, Poprad a PSK (MHD Prešov / MHD Poprad / SAD)",
                        en = "Prešov, Poprad & PSK (MHD Prešov / MHD Poprad / SAD)",
                    ),
                    description = LocalizedName(
                        cs = "MHD Prešov (DPMP), MHD Poprad (SAD Poprad) a regionální autobusy celého Prešovského kraje (SAD Prešov, Poprad, Humenné).",
                        sk = "MHD Prešov (DPMP), MHD Poprad (SAD Poprad) a regionálne autobusy celého Prešovského kraja (SAD Prešov, Poprad, Humenné).",
                        en = "Prešov urban transit (DPMP), MHD Poprad (SAD Poprad) & Prešov region buses (SAD Prešov, Poprad, Humenné).",
                    ),
                    timezone = "Europe/Bratislava",
                    bbox = BoundingBox(minLat = 48.33, minLon = 19.98, maxLat = 49.44, maxLon = 22.52),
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
            DeclarativeTransitRegionProvider(
                RegionDefinition(
                    id = REGION_CZ_ZLIN_IDZK,
                    country = CountryCode.CZ,
                    name = LocalizedName(
                        cs = "Zlínský kraj (IDZK + MHD Zlín-Otrokovice)",
                        sk = "Zlínsky kraj (IDZK + MHD Zlín-Otrokovice)",
                        en = "Zlín Region (IDZK + DSZO)",
                    ),
                    description = LocalizedName(
                        cs = "Integrovaná doprava Zlínského kraje (IDZK) a MHD Zlín-Otrokovice (DSZO) se živými polohami, zpožděními a výlukami.",
                        sk = "Integrovaná doprava Zlínskeho kraja (IDZK) a MHD Zlín-Otrokovice (DSZO) so živými polohami, meškaniami a výlukami.",
                        en = "Zlín Region integrated transit (IDZK) & DSZO trolleybuses/buses with live GTFS-RT.",
                    ),
                    timezone = "Europe/Prague",
                    bbox = BoundingBox(minLat = 48.93, minLon = 16.98, maxLat = 49.68, maxLon = 18.35),
                    defaultCenterLat = 49.2267,
                    defaultCenterLon = 17.6667,
                    enabled = true,
                    capabilities = setOf(
                        RegionCapability.OFFLINE_SCHEDULE,
                        RegionCapability.LIVE_GPS,
                        RegionCapability.SCHEDULE_INTERPOLATION,
                        RegionCapability.SERVICE_ALERTS,
                        RegionCapability.LOCAL_ROUTING,
                    ),
                    gtfsSource = GtfsSourceConfig(
                        directZipUrl = "https://datahub.idzk.cz/IDZK_GTFS.zip",
                        prebuiltRegionKey = REGION_CZ_ZLIN_IDZK,
                    ),
                    realtimeSource = RealtimeSourceConfig(
                        gtfsRtVehiclePositionsUrl = "https://datahub.idzk.cz/gtfs-rt/vehicle_positions.pb",
                        gtfsRtTripUpdatesUrl = "https://datahub.idzk.cz/gtfs-rt/trip_updates.pb",
                        gtfsRtAlertsUrl = "https://datahub.idzk.cz/gtfs-rt/alerts.pb",
                        pollIntervalSeconds = 20,
                        attribution = "KOVED / IDZK DataHub (CC BY 4.0)",
                    ),
                    smokeTestStop = "Zlin",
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
                    id = REGION_CZ_PLZEN_PMDP,
                    country = CountryCode.CZ,
                    name = LocalizedName(
                        cs = "Plzeň MHD (PMDP)",
                        sk = "Plzeň MHD (PMDP)",
                        en = "Plzeň Urban Transit (PMDP)",
                    ),
                    description = LocalizedName(
                        cs = "MHD Plzeň (PMDP) — tramvaje, trolejbusy a autobusy s kompletními offline jízdními řády.",
                        sk = "MHD Plzeň (PMDP) — električky, trolejbusy a autobusy s kompletnými offline cestovnými poriadkami.",
                        en = "Plzeň urban transit (PMDP) trams, trolleybuses and buses with offline schedules.",
                    ),
                    timezone = "Europe/Prague",
                    bbox = BoundingBox(minLat = 49.63, minLon = 13.16, maxLat = 49.83, maxLon = 13.54),
                    defaultCenterLat = 49.7475,
                    defaultCenterLon = 13.3776,
                    enabled = true,
                    capabilities = setOf(
                        RegionCapability.OFFLINE_SCHEDULE,
                        RegionCapability.SCHEDULE_INTERPOLATION,
                        RegionCapability.LOCAL_ROUTING,
                    ),
                    gtfsSource = GtfsSourceConfig(
                        directZipUrl = "https://jizdnirady.pmdp.cz/jr/gtfs",
                        prebuiltRegionKey = REGION_CZ_PLZEN_PMDP,
                    ),
                    realtimeSource = null,
                    smokeTestStop = "Hlavni nadrazi",
                    carrierApps = listOf(
                        CarrierAppLink(
                            name = "Virtuální Plzeňská karta",
                            packageName = "cz.pmdp.virtualnikarta",
                            playStoreUrl = "https://play.google.com/store/apps/details?id=cz.pmdp.virtualnikarta",
                        ),
                    ),
                )
            ),
            DeclarativeTransitRegionProvider(
                RegionDefinition(
                    id = REGION_CZ_OLOMOUC_DPMO,
                    country = CountryCode.CZ,
                    name = LocalizedName(
                        cs = "Olomouc MHD (DPMO)",
                        sk = "Olomouc MHD (DPMO)",
                        en = "Olomouc Urban Transit (DPMO)",
                    ),
                    description = LocalizedName(
                        cs = "MHD Olomouc (DPMO) — tramvaje a autobusy s přesnými trasami a offline jízdními řády.",
                        sk = "MHD Olomouc (DPMO) — električky a autobusy s presnými trasami a offline cestovnými poriadkami.",
                        en = "Olomouc urban transit (DPMO) trams and buses with full shapes and offline schedules.",
                    ),
                    timezone = "Europe/Prague",
                    bbox = BoundingBox(minLat = 49.54, minLon = 17.17, maxLat = 49.65, maxLon = 17.37),
                    defaultCenterLat = 49.5938,
                    defaultCenterLon = 17.2509,
                    enabled = true,
                    capabilities = setOf(
                        RegionCapability.OFFLINE_SCHEDULE,
                        RegionCapability.SCHEDULE_INTERPOLATION,
                        RegionCapability.LOCAL_ROUTING,
                    ),
                    gtfsSource = GtfsSourceConfig(
                        directZipUrl = "https://www.dpmo.cz/doc/dpmo-olomouc-cz.zip",
                        prebuiltRegionKey = REGION_CZ_OLOMOUC_DPMO,
                    ),
                    realtimeSource = null,
                    smokeTestStop = "Hlavni nadrazi",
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
                    id = REGION_SK_BANSKA_BYSTRICA_BBSK,
                    country = CountryCode.SK,
                    name = LocalizedName(
                        cs = "Banská Bystrica a IDS BBSK (MHD BB + SAD)",
                        sk = "Banská Bystrica a IDS BBSK (MHD BB + SAD)",
                        en = "Banská Bystrica & IDS BBSK (MHD BB + SAD)",
                    ),
                    description = LocalizedName(
                        cs = "MHD Banská Bystrica (trolejbusy DPMBB a autobusy SAD Zvolen) a regionální linky IDS BBSK (SAD Zvolen, SAD Lučenec).",
                        sk = "MHD Banská Bystrica (trolejbusy DPMBB a autobusy SAD Zvolen) a regionálne linky IDS BBSK (SAD Zvolen, SAD Lučenec).",
                        en = "MHD Banská Bystrica (DPMBB trolleybuses & SAD Zvolen buses) & IDS BBSK regional buses (SAD Zvolen, SAD Lučenec).",
                    ),
                    timezone = "Europe/Bratislava",
                    bbox = BoundingBox(minLat = 48.06, minLon = 18.45, maxLat = 49.09, maxLon = 20.54),
                    defaultCenterLat = 48.7363,
                    defaultCenterLon = 19.1462,
                    enabled = true,
                    capabilities = setOf(
                        RegionCapability.OFFLINE_SCHEDULE,
                        RegionCapability.SCHEDULE_INTERPOLATION,
                        RegionCapability.LOCAL_ROUTING,
                    ),
                    gtfsSource = GtfsSourceConfig(
                        directZipUrl = "https://transiq.xhyrom.dev/gtfs/sk/sad-zvolen-as.zip",
                        prebuiltRegionKey = REGION_SK_BANSKA_BYSTRICA_BBSK,
                    ),
                    realtimeSource = null,
                    smokeTestStop = "Banska Bystrica",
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
                    id = REGION_SK_NITRA_NSK,
                    country = CountryCode.SK,
                    name = LocalizedName(
                        cs = "Nitra a Nitranský kraj (MHD Nitra + ARRIVA)",
                        sk = "Nitra a Nitriansky kraj (MHD Nitra + ARRIVA)",
                        en = "Nitra & Nitra Region (MHD Nitra + ARRIVA)",
                    ),
                    description = LocalizedName(
                        cs = "MHD Nitra (Transdev Slovensko) a regionální autobusy Nitranského kraje (ARRIVA Nitra, ARRIVA Nové Zámky).",
                        sk = "MHD Nitra (Transdev Slovensko) a regionálne autobusy Nitrianskeho kraja (ARRIVA Nitra, ARRIVA Nové Zámky).",
                        en = "MHD Nitra urban transit (Transdev Slovensko) & Nitra region buses (ARRIVA Nitra, ARRIVA Nové Zámky).",
                    ),
                    timezone = "Europe/Bratislava",
                    bbox = BoundingBox(minLat = 47.73, minLon = 17.57, maxLat = 48.85, maxLon = 19.05),
                    defaultCenterLat = 48.3061,
                    defaultCenterLon = 18.0764,
                    enabled = true,
                    capabilities = setOf(
                        RegionCapability.OFFLINE_SCHEDULE,
                        RegionCapability.SCHEDULE_INTERPOLATION,
                        RegionCapability.LOCAL_ROUTING,
                    ),
                    gtfsSource = GtfsSourceConfig(
                        directZipUrl = "https://transiq.xhyrom.dev/gtfs/sk/arriva-nitra-as.zip",
                        prebuiltRegionKey = REGION_SK_NITRA_NSK,
                    ),
                    realtimeSource = null,
                    smokeTestStop = "Nitra",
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
                    id = REGION_SK_TRNAVA_TTSK,
                    country = CountryCode.SK,
                    name = LocalizedName(
                        cs = "Trnava a Trnavský kraj (MHD Trnava + ARRIVA / SAD DS)",
                        sk = "Trnava a Trnavský kraj (MHD Trnava + ARRIVA / SAD DS)",
                        en = "Trnava & Trnava Region (MHD Trnava + ARRIVA / SAD DS)",
                    ),
                    description = LocalizedName(
                        cs = "MHD Trnava (ARRIVA Trnava), regionální autobusy Trnavského kraje (ARRIVA Trnava, SAD Dunajská Streda) a kompa Vojka–Kyselica.",
                        sk = "MHD Trnava (ARRIVA Trnava), regionálne autobusy Trnavského kraja (ARRIVA Trnava, SAD Dunajská Streda) a kompa Vojka–Kyselica.",
                        en = "MHD Trnava urban buses (ARRIVA Trnava), Trnava region buses (ARRIVA Trnava, SAD Dunajská Streda) & Vojka–Kyselica ferry.",
                    ),
                    timezone = "Europe/Bratislava",
                    bbox = BoundingBox(minLat = 47.76, minLon = 17.00, maxLat = 48.85, maxLon = 18.11),
                    defaultCenterLat = 48.3774,
                    defaultCenterLon = 17.5872,
                    enabled = true,
                    capabilities = setOf(
                        RegionCapability.OFFLINE_SCHEDULE,
                        RegionCapability.SCHEDULE_INTERPOLATION,
                        RegionCapability.LOCAL_ROUTING,
                    ),
                    gtfsSource = GtfsSourceConfig(
                        directZipUrl = "https://transiq.xhyrom.dev/gtfs/sk/arriva-trnava-as.zip",
                        prebuiltRegionKey = REGION_SK_TRNAVA_TTSK,
                    ),
                    realtimeSource = null,
                    smokeTestStop = "Trnava",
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
