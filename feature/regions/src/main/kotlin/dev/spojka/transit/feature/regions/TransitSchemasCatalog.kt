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
    const val SCHEMA_PRAHA_METRO = "praha_metro_pid"
    const val SCHEMA_PRAHA_RAIL = "praha_rail_pid"
    const val SCHEMA_PRAHA_NIGHT = "praha_night_pid"
    const val SCHEMA_BRATISLAVA_DAY = "ba_day_dpb"
    const val SCHEMA_BRATISLAVA_TRAMS = "ba_trams_dpb"
    const val SCHEMA_BRATISLAVA_NIGHT = "ba_night_dpb"
    const val SCHEMA_TRENCIN_MHD = "tn_mhd_transdev"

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

    val trencinMhd: OfficialTransitSchema = OfficialTransitSchema(
        id = SCHEMA_TRENCIN_MHD,
        regionId = RegionRegistry.REGION_TRENCIN_TSK,
        title = LocalizedName(
            cs = "Trenčín — Schéma MHD a přestupů (Transdev)",
            sk = "Trenčín — Schéma MHD a prestupov (Transdev)",
            en = "Trenčín — Urban Transit & Transfers Map (Transdev)",
        ),
        shortTitle = LocalizedName(
            cs = "Trenčín MHD",
            sk = "Trenčín MHD",
            en = "Trenčín MHD",
        ),
        subtitle = LocalizedName(
            cs = "Oficiální schéma linek MHD Trenčín a přestupních uzlů s regionální dopravou",
            sk = "Oficiálna schéma liniek MHD Trenčín a prestupných uzlov s regionálnou dopravou",
            en = "Official MHD Trenčín network & regional interchange schematic",
        ),
        carrierAttribution = "TD Transport / Transdev (trencin.transdev.sk)",
        pdfUrl = "https://trencin.transdev.sk/wp-content/uploads/2026/07/IDS_MHD-TN-prestupy-12-2025.pdf",
        approximateSizeLabel = "0,2 MB",
    )

    val allSchemas: List<OfficialTransitSchema> = listOf(
        brnoDay,
        brnoNight,
        jmkFull,
        prahaMetro,
        prahaRail,
        prahaNight,
        bratislavaDay,
        bratislavaTrams,
        bratislavaNight,
        trencinMhd,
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
