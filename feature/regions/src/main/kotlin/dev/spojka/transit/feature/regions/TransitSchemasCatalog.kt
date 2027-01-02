package dev.spojka.transit.feature.regions

import dev.spojka.transit.core.model.LocalizedName
import dev.spojka.transit.data.gtfs.RegionRegistry

/**
 * Official carrier transit schematic map published as a vector PDF and cached locally on device
 * for 100% offline viewing via Android's native [android.graphics.pdf.PdfRenderer].
 */
data class OfficialTransitSchema(
    val id: String,
    val regionId: String,
    val title: LocalizedName,
    val shortTitle: LocalizedName,
    val subtitle: LocalizedName,
    val carrierAttribution: String,
    val pdfUrl: String,
    val approximateSizeLabel: String,
)

/**
 * Registry of verified official carrier PDF transit maps (DPMB, IDS JMK, PID, DPB).
 * Downloaded once on demand and stored permanently in app storage for offline pinch-to-zoom viewing.
 */
object TransitSchemasCatalog {

    const val SCHEMA_BRNO_NIGHT = "brno_night_dpmb"
    const val SCHEMA_BRNO_DAY = "brno_day_dpmb"
    const val SCHEMA_JMK_FULL = "jmk_full_idsjmk"
    const val SCHEMA_BRNO_HUB_HLAVNI_DAY = "brno_hub_hlavni_day"
    const val SCHEMA_BRNO_HUB_HLAVNI_NIGHT = "brno_hub_hlavni_night"
    const val SCHEMA_BRNO_HUB_CESKA = "brno_hub_ceska"
    const val SCHEMA_BRNO_HUB_MENDLOVO = "brno_hub_mendlovo"
    const val SCHEMA_BRNO_HUB_STARA_OSADA = "brno_hub_stara_osada"
    const val SCHEMA_BRNO_HUB_ZVONARKA = "brno_hub_zvonarka"
    const val SCHEMA_PRAHA_METRO = "praha_metro_pid"
    const val SCHEMA_PRAHA_RAIL = "praha_rail_pid"
    const val SCHEMA_PRAHA_NIGHT = "praha_night_pid"
    const val SCHEMA_BRATISLAVA_DAY = "ba_day_dpb"
    const val SCHEMA_BRATISLAVA_TRAMS = "ba_trams_dpb"
    const val SCHEMA_BRATISLAVA_NIGHT = "ba_night_dpb"
    const val SCHEMA_TRENCIN_MHD_2027 = "tn_mhd_2027_transdev"
    const val SCHEMA_TRENCIN_MHD = "tn_mhd_transdev"
    const val SCHEMA_TRENCIN_GUARANTEED_TRANSFERS = "tn_guaranteed_transfers_transdev"

    val brnoNight: OfficialTransitSchema = OfficialTransitSchema(
        id = SCHEMA_BRNO_NIGHT,
        regionId = RegionRegistry.REGION_BRNO_JMK,
        title = LocalizedName(
            cs = "Brno — Noční linky (DPMB)",
            sk = "Brno — Nočné linky (DPMB)",
            en = "Brno — Night Network (DPMB)",
        ),
        shortTitle = LocalizedName(
            cs = "Brno Noční",
            sk = "Brno Nočné",
            en = "Brno Night",
        ),
        subtitle = LocalizedName(
            cs = "Oficiální schéma nočních rozjezdů N89–N99 včetně zastávek u Hlavního nádraží",
            sk = "Oficiálna schéma nočných rozjazdov N89–N99 vrátane zastávok pri Hlavnom nádraží",
            en = "Official DPMB night bus network N89–N99 including Hlavní nádraží hub",
        ),
        carrierAttribution = "DPMB (dpmb.cz)",
        pdfUrl = "https://www.dpmb.cz/sites/default/files/downloads/2026/10/schema_nocni_26_10_01.pdf",
        approximateSizeLabel = "0,8 MB",
    )

    val brnoDay: OfficialTransitSchema = OfficialTransitSchema(
        id = SCHEMA_BRNO_DAY,
        regionId = RegionRegistry.REGION_BRNO_JMK,
        title = LocalizedName(
            cs = "Brno — Denní linky MHD (DPMB)",
            sk = "Brno — Denné linky MHD (DPMB)",
            en = "Brno — Day Network (DPMB)",
        ),
        shortTitle = LocalizedName(
            cs = "Brno Denní",
            sk = "Brno Denné",
            en = "Brno Day",
        ),
        subtitle = LocalizedName(
            cs = "Kompletní oficiální plán tramvají, trolejbusů, autobusů a zón 100 + 101",
            sk = "Kompletný oficiálny plán električiek, trolejbusov, autobusov a zón 100 + 101",
            en = "Complete official DPMB tram, trolleybus, bus and zones 100 + 101 map",
        ),
        carrierAttribution = "DPMB (dpmb.cz)",
        pdfUrl = "https://www.dpmb.cz/sites/default/files/downloads/2026/01/schema_denni_25_12_21_0.pdf",
        approximateSizeLabel = "1,5 MB",
    )

    val jmkFull: OfficialTransitSchema = OfficialTransitSchema(
        id = SCHEMA_JMK_FULL,
        regionId = RegionRegistry.REGION_BRNO_JMK,
        title = LocalizedName(
            cs = "IDS JMK — Celý Jihomoravský kraj",
            sk = "IDS JMK — Celý Juhomoravský kraj",
            en = "IDS JMK — Full South Moravia Network",
        ),
        shortTitle = LocalizedName(
            cs = "IDS JMK Kraj",
            sk = "IDS JMK Kraj",
            en = "IDS JMK Region",
        ),
        subtitle = LocalizedName(
            cs = "Oficiální regionální plán vlaků S, R a příměstských autobusů včetně tarifních zón",
            sk = "Oficiálny regionálny plán vlakov S, R a prímestských autobusov vrátane tarifných zón",
            en = "Official IDS JMK regional train & bus network with tariff zones",
        ),
        carrierAttribution = "KORDIS JMK (idsjmk.cz)",
        pdfUrl = "https://content.idsjmk.cz/mapa/Plan-site-celek.pdf",
        approximateSizeLabel = "1,3 MB",
    )

    val brnoHubHlavniDay: OfficialTransitSchema = OfficialTransitSchema(
        id = SCHEMA_BRNO_HUB_HLAVNI_DAY,
        regionId = RegionRegistry.REGION_BRNO_JMK,
        title = LocalizedName(
            cs = "Brno uzel — Hlavní nádraží (denní)",
            sk = "Brno uzol — Hlavní nádraží (denný)",
            en = "Brno Hub — Hlavní nádraží (Day)",
        ),
        shortTitle = LocalizedName(
            cs = "Hlavní nádr. (den)",
            sk = "Hlavní nádr. (deň)",
            en = "Hlavní nádr. (Day)",
        ),
        subtitle = LocalizedName(
            cs = "Přehled nástupišť tramvají, autobusů a kolejí u Hlavního nádraží",
            sk = "Prehľad nástupíšť električiek, autobusov a koľají pri Hlavnom nádraží",
            en = "Platform map for trams, buses and trains at Hlavní nádraží",
        ),
        carrierAttribution = "IDS JMK / DPMB (idsjmk.cz)",
        pdfUrl = "https://www.idsjmk.cz/api/document-download/cs/prestupni-uzly-brno/hlavninadrazi%E2%80%93denni-6/2026-09-01",
        approximateSizeLabel = "0,6 MB",
    )

    val brnoHubHlavniNight: OfficialTransitSchema = OfficialTransitSchema(
        id = SCHEMA_BRNO_HUB_HLAVNI_NIGHT,
        regionId = RegionRegistry.REGION_BRNO_JMK,
        title = LocalizedName(
            cs = "Brno uzel — Hlavní nádraží (noční rozjezdy)",
            sk = "Brno uzol — Hlavní nádraží (nočné rozjazdy)",
            en = "Brno Hub — Hlavní nádraží (Night Rozjezdy)",
        ),
        shortTitle = LocalizedName(
            cs = "Hlavní nádr. (noc)",
            sk = "Hlavní nádr. (noc)",
            en = "Hlavní nádr. (Night)",
        ),
        subtitle = LocalizedName(
            cs = "Rozmístění nočních linek N89–N99 při hromadných rozjezdech u Hlavního nádraží",
            sk = "Rozmiestnenie nočných liniek N89–N99 pri hromadných rozjazdoch pri Hlavnom nádraží",
            en = "Night bus N89–N99 boarding bays for synchronized departures at Hlavní nádraží",
        ),
        carrierAttribution = "IDS JMK / DPMB (idsjmk.cz)",
        pdfUrl = "https://www.idsjmk.cz/api/document-download/cs/prestupni-uzly-brno/hlavninadrazi%E2%80%93nocni-7/2026-05-18",
        approximateSizeLabel = "0,6 MB",
    )

    val brnoHubCeska: OfficialTransitSchema = OfficialTransitSchema(
        id = SCHEMA_BRNO_HUB_CESKA,
        regionId = RegionRegistry.REGION_BRNO_JMK,
        title = LocalizedName(
            cs = "Brno uzel — Česká",
            sk = "Brno uzol — Česká",
            en = "Brno Hub — Česká",
        ),
        shortTitle = LocalizedName(
            cs = "Uzel Česká",
            sk = "Uzol Česká",
            en = "Česká Hub",
        ),
        subtitle = LocalizedName(
            cs = "Plánek přestupního uzlu Česká včetně nástupišť tramvají a trolejbusů",
            sk = "Plánik prestupného uzla Česká vrátane nástupíšť električiek a trolejbusov",
            en = "Transfer hub schematic for Česká trams and trolleybuses",
        ),
        carrierAttribution = "IDS JMK / DPMB (idsjmk.cz)",
        pdfUrl = "https://www.idsjmk.cz/api/document-download/cs/prestupni-uzly-brno/ceska-4/2026-09-01",
        approximateSizeLabel = "0,6 MB",
    )

    val brnoHubMendlovo: OfficialTransitSchema = OfficialTransitSchema(
        id = SCHEMA_BRNO_HUB_MENDLOVO,
        regionId = RegionRegistry.REGION_BRNO_JMK,
        title = LocalizedName(
            cs = "Brno uzel — Mendlovo náměstí",
            sk = "Brno uzol — Mendlovo náměstí",
            en = "Brno Hub — Mendlovo náměstí",
        ),
        shortTitle = LocalizedName(
            cs = "Mendlovo nám.",
            sk = "Mendlovo nám.",
            en = "Mendlovo nám.",
        ),
        subtitle = LocalizedName(
            cs = "Přehled nástupišť tramvají, trolejbusů a autobusů na Mendlově náměstí",
            sk = "Prehľad nástupíšť električiek, trolejbusov a autobusov na Mendlovom námestí",
            en = "Platform schematic for trams, trolleybuses and buses at Mendlovo náměstí",
        ),
        carrierAttribution = "IDS JMK / DPMB (idsjmk.cz)",
        pdfUrl = "https://www.idsjmk.cz/api/document-download/cs/prestupni-uzly-brno/mendlovonamesti-18/2026-09-01",
        approximateSizeLabel = "0,6 MB",
    )

    val brnoHubStaraOsada: OfficialTransitSchema = OfficialTransitSchema(
        id = SCHEMA_BRNO_HUB_STARA_OSADA,
        regionId = RegionRegistry.REGION_BRNO_JMK,
        title = LocalizedName(
            cs = "Brno uzel — Stará osada",
            sk = "Brno uzol — Stará osada",
            en = "Brno Hub — Stará osada",
        ),
        shortTitle = LocalizedName(
            cs = "Stará osada",
            sk = "Stará osada",
            en = "Stará osada",
        ),
        subtitle = LocalizedName(
            cs = "Schéma nástupišť přestupního terminálu Stará osada (MHD i regionální linky)",
            sk = "Schéma nástupíšť prestupného terminálu Stará osada (MHD aj regionálne linky)",
            en = "Transfer terminal platform map for Stará osada",
        ),
        carrierAttribution = "IDS JMK / DPMB (idsjmk.cz)",
        pdfUrl = "https://www.idsjmk.cz/api/document-download/cs/prestupni-uzly-brno/staraosada-30/2026-08-17",
        approximateSizeLabel = "0,5 MB",
    )

    val brnoHubZvonarka: OfficialTransitSchema = OfficialTransitSchema(
        id = SCHEMA_BRNO_HUB_ZVONARKA,
        regionId = RegionRegistry.REGION_BRNO_JMK,
        title = LocalizedName(
            cs = "Brno uzel — ÚAN Zvonařka",
            sk = "Brno uzol — ÚAN Zvonařka",
            en = "Brno Hub — Zvonařka Bus Terminal",
        ),
        shortTitle = LocalizedName(
            cs = "ÚAN Zvonařka",
            sk = "ÚAN Zvonařka",
            en = "Zvonařka",
        ),
        subtitle = LocalizedName(
            cs = "Schéma autobusového nádraží Zvonařka a návazných zastávek MHD",
            sk = "Schéma autobusovej stanice Zvonařka a nadväzných zastávok MHD",
            en = "Zvonařka bus terminal and adjacent MHD stops schematic",
        ),
        carrierAttribution = "IDS JMK / DPMB (idsjmk.cz)",
        pdfUrl = "https://www.idsjmk.cz/api/document-download/cs/prestupni-uzly-brno/autobusovenadrazi-zvonarka-0/2026-05-18",
        approximateSizeLabel = "0,4 MB",
    )

    val prahaMetro: OfficialTransitSchema = OfficialTransitSchema(
        id = SCHEMA_PRAHA_METRO,
        regionId = RegionRegistry.REGION_CZ_PRAHA_PID,
        title = LocalizedName(
            cs = "Praha — Schéma metra (PID)",
            sk = "Praha — Schéma metra (PID)",
            en = "Prague — Metro Map (PID)",
        ),
        shortTitle = LocalizedName(
            cs = "Praha Metro",
            sk = "Praha Metro",
            en = "Prague Metro",
        ),
        subtitle = LocalizedName(
            cs = "Oficiální schéma linek metra A, B, C včetně bezbariérových stanic a přestupů",
            sk = "Oficiálna schéma liniek metra A, B, C vrátane bezbariérových staníc a prestupov",
            en = "Official PID Metro A, B, C map with step-free stations and interchanges",
        ),
        carrierAttribution = "PID (pid.cz)",
        pdfUrl = "https://pid.cz/wp-content/uploads/mapy/schemata-trvala/a4_metro.pdf",
        approximateSizeLabel = "0,1 MB",
    )

    val prahaRail: OfficialTransitSchema = OfficialTransitSchema(
        id = SCHEMA_PRAHA_RAIL,
        regionId = RegionRegistry.REGION_CZ_PRAHA_PID,
        title = LocalizedName(
            cs = "Praha — Metro, tramvaje a vlaky (PID)",
            sk = "Praha — Metro, električky a vlaky (PID)",
            en = "Prague — Metro, Trams & Rail (PID)",
        ),
        shortTitle = LocalizedName(
            cs = "Praha Kolejová",
            sk = "Praha Koľajová",
            en = "Prague Rail",
        ),
        subtitle = LocalizedName(
            cs = "Kompletní oficiální schéma kolejové dopravy v Praze a okolí",
            sk = "Kompletná oficiálna schéma koľajovej dopravy v Prahe a okolí",
            en = "Complete official PID rail, metro and tram schematic",
        ),
        carrierAttribution = "PID (pid.cz)",
        pdfUrl = "https://pid.cz/wp-content/uploads/mapy/schemata-trvala/a3_kolejova_doprava.pdf",
        approximateSizeLabel = "0,1 MB",
    )

    val prahaNight: OfficialTransitSchema = OfficialTransitSchema(
        id = SCHEMA_PRAHA_NIGHT,
        regionId = RegionRegistry.REGION_CZ_PRAHA_PID,
        title = LocalizedName(
            cs = "Praha — Noční doprava (PID)",
            sk = "Praha — Nočná doprava (PID)",
            en = "Prague — Night Network (PID)",
        ),
        shortTitle = LocalizedName(
            cs = "Praha Noční",
            sk = "Praha Nočná",
            en = "Prague Night",
        ),
        subtitle = LocalizedName(
            cs = "Oficiální schéma nočních tramvají a autobusů PID včetně centrálního uzlu Lazarská",
            sk = "Oficiálna schéma nočných električiek a autobusov PID vrátane uzla Lazarská",
            en = "Official PID night trams and buses map including Lazarská hub",
        ),
        carrierAttribution = "PID (pid.cz)",
        pdfUrl = "https://pid.cz/wp-content/uploads/mapy/schemata-trvala/a3_nocni_provoz.pdf",
        approximateSizeLabel = "0,2 MB",
    )

    val bratislavaDay: OfficialTransitSchema = OfficialTransitSchema(
        id = SCHEMA_BRATISLAVA_DAY,
        regionId = RegionRegistry.REGION_SK_BRATISLAVA_IDSBK,
        title = LocalizedName(
            cs = "Bratislava — Denní linky MHD (DPB)",
            sk = "Bratislava — Denné linky MHD (DPB)",
            en = "Bratislava — Day Network (DPB)",
        ),
        shortTitle = LocalizedName(
            cs = "BA Denné",
            sk = "BA Denné",
            en = "BA Day",
        ),
        subtitle = LocalizedName(
            cs = "Oficiální plán denních tramvajových, trolejbusových a autobusových linek DPB",
            sk = "Oficiálny plán denných električkových, trolejbusových a autobusových liniek DPB",
            en = "Official DPB daytime tram, trolleybus and bus network map",
        ),
        carrierAttribution = "DPB (dpb.sk)",
        pdfUrl = "https://dpba.blob.core.windows.net/media/Default/Dokumenty/Mapy%20spojov/20261003_schema.pdf",
        approximateSizeLabel = "0,8 MB",
    )

    val bratislavaTrams: OfficialTransitSchema = OfficialTransitSchema(
        id = SCHEMA_BRATISLAVA_TRAMS,
        regionId = RegionRegistry.REGION_SK_BRATISLAVA_IDSBK,
        title = LocalizedName(
            cs = "Bratislava — Tramvaje (DPB)",
            sk = "Bratislava — Električky (DPB)",
            en = "Bratislava — Tram Network (DPB)",
        ),
        shortTitle = LocalizedName(
            cs = "BA Električky",
            sk = "BA Električky",
            en = "BA Trams",
        ),
        subtitle = LocalizedName(
            cs = "Oficiální schéma tramvajové sítě DPB se všemi zastávkami a přestupy",
            sk = "Oficiálna schéma električkovej siete DPB so všetkými zastávkami a prestupmi",
            en = "Official DPB tram network schematic with all stops and transfers",
        ),
        carrierAttribution = "DPB (dpb.sk)",
        pdfUrl = "https://dpba.blob.core.windows.net/media/Default/Dokumenty/Mapy%20spojov/elektricky_20261003.pdf",
        approximateSizeLabel = "2,4 MB",
    )

    val bratislavaNight: OfficialTransitSchema = OfficialTransitSchema(
        id = SCHEMA_BRATISLAVA_NIGHT,
        regionId = RegionRegistry.REGION_SK_BRATISLAVA_IDSBK,
        title = LocalizedName(
            cs = "Bratislava — Noční linky (DPB)",
            sk = "Bratislava — Nočné linky (DPB)",
            en = "Bratislava — Night Network (DPB)",
        ),
        shortTitle = LocalizedName(
            cs = "BA Nočné",
            sk = "BA Nočné",
            en = "BA Night",
        ),
        subtitle = LocalizedName(
            cs = "Oficiální schéma nočních linek N21–N99 včetně uzlu Hlavná stanica / Hodžovo nám.",
            sk = "Oficiálna schéma nočných liniek N21–N99 vrátane uzla Hlavná stanica / Hodžovo nám.",
            en = "Official DPB night lines N21–N99 map",
        ),
        carrierAttribution = "DPB (dpb.sk)",
        pdfUrl = "https://dpba.blob.core.windows.net/media/Default/Dokumenty/Pre%20cestuj%C3%BAcich/Mapy/nocne_linky_20250517.pdf",
        approximateSizeLabel = "2,8 MB",
    )

    val trencinMhd2027: OfficialTransitSchema = OfficialTransitSchema(
        id = SCHEMA_TRENCIN_MHD_2027,
        regionId = RegionRegistry.REGION_TRENCIN_TSK,
        title = LocalizedName(
            cs = "Trenčín — Síť linek MHD 2027 (Transdev)",
            sk = "Trenčín — Sieť liniek MHD 2027 (Transdev)",
            en = "Trenčín — Urban Transit Network 2027 (Transdev)",
        ),
        shortTitle = LocalizedName(
            cs = "Trenčín 2027",
            sk = "Trenčín 2027",
            en = "Trenčín 2027",
        ),
        subtitle = LocalizedName(
            cs = "Kompletní aktuální mapa denních a nočních linek MHD Trenčín (platná od 12/2026)",
            sk = "Kompletná aktuálna mapa denných a nočných liniek MHD Trenčín (platná od 12/2026)",
            en = "Complete official MHD Trenčín day & night network map (effective 12/2026)",
        ),
        carrierAttribution = "TD Transport / Transdev (trencin.transdev.sk)",
        pdfUrl = "https://trencin.transdev.sk/wp-content/uploads/2026/12/Trencin-2027.pdf",
        approximateSizeLabel = "5,4 MB",
    )

    val trencinMhd: OfficialTransitSchema = OfficialTransitSchema(
        id = SCHEMA_TRENCIN_MHD,
        regionId = RegionRegistry.REGION_TRENCIN_TSK,
        title = LocalizedName(
            cs = "Trenčín — Přestupní uzly IDS & MHD (Transdev)",
            sk = "Trenčín — Prestupné uzly IDS & MHD (Transdev)",
            en = "Trenčín — IDS & MHD Transfer Hubs (Transdev)",
        ),
        shortTitle = LocalizedName(
            cs = "Trenčín Prestupy",
            sk = "Trenčín Prestupy",
            en = "Trenčín Hubs",
        ),
        subtitle = LocalizedName(
            cs = "Oficiální schéma přestupních uzlů MHD Trenčín s regionální dopravou",
            sk = "Oficiálna schéma prestupných uzlov MHD Trenčín s regionálnou dopravou",
            en = "Official MHD Trenčín & regional interchange hubs schematic",
        ),
        carrierAttribution = "TD Transport / Transdev (trencin.transdev.sk)",
        pdfUrl = "https://trencin.transdev.sk/wp-content/uploads/2026/07/IDS_MHD-TN-prestupy-12-2025.pdf",
        approximateSizeLabel = "0,2 MB",
    )

    val trencinGuaranteedTransfers: OfficialTransitSchema = OfficialTransitSchema(
        id = SCHEMA_TRENCIN_GUARANTEED_TRANSFERS,
        regionId = RegionRegistry.REGION_TRENCIN_TSK,
        title = LocalizedName(
            cs = "Trenčín — Garantované přestupy MHD (Transdev)",
            sk = "Trenčín — Garantované prestupy MHD (Transdev)",
            en = "Trenčín — Guaranteed MHD Transfers (Transdev)",
        ),
        shortTitle = LocalizedName(
            cs = "Garant. přestupy",
            sk = "Garant. prestupy",
            en = "Guaranteed",
        ),
        subtitle = LocalizedName(
            cs = "Oficiální přehled garantovaných přestupních návazností mezi linkami MHD Trenčín",
            sk = "Oficiálny prehľad garantovaných prestupných nadväzností medzi linkami MHD Trenčín",
            en = "Official table of guaranteed transfer connections between MHD Trenčín lines",
        ),
        carrierAttribution = "TD Transport / Transdev (trencin.transdev.sk)",
        pdfUrl = "https://trencin.transdev.sk/wp-content/uploads/2025/09/DnP_TD-garantovane-prestupy-pre-verejnost-ver.-09-2025.pdf",
        approximateSizeLabel = "0,2 MB",
    )

    val allSchemas: List<OfficialTransitSchema> = listOf(
        brnoDay,
        brnoNight,
        jmkFull,
        brnoHubHlavniDay,
        brnoHubHlavniNight,
        brnoHubCeska,
        brnoHubMendlovo,
        brnoHubStaraOsada,
        brnoHubZvonarka,
        prahaMetro,
        prahaRail,
        prahaNight,
        bratislavaDay,
        bratislavaTrams,
        bratislavaNight,
        trencinMhd2027,
        trencinMhd,
        trencinGuaranteedTransfers,
    )

    fun findById(id: String): OfficialTransitSchema? = allSchemas.firstOrNull { it.id == id }

    fun schemasForRegion(regionId: String): List<OfficialTransitSchema> =
        allSchemas.filter { it.regionId == regionId }

    fun defaultSchemaForRegion(regionId: String?): OfficialTransitSchema {
        if (regionId.isNullOrBlank()) return allSchemas.first()
        return allSchemas.firstOrNull { it.regionId == regionId } ?: allSchemas.first()
    }

    /** Returns all schemas ordered with the active region's maps first. */
    fun orderedForRegion(regionId: String?): List<OfficialTransitSchema> {
        if (regionId.isNullOrBlank()) return allSchemas
        val matching = allSchemas.filter { it.regionId == regionId }
        val others = allSchemas.filterNot { it.regionId == regionId }
        return matching + others
    }
}
