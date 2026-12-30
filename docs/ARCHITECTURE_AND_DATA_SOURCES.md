# Spoj — Architecture & Verified Public Transit Data Sources

> **Status:** Phase 0 Verified (2026-12-30)  
> **App Name:** Spoj (`dev.spojka.transit`)  
> **Target Launch Regions:** Brno & South Moravia (`cz_brno_jmk`), Trenčín & Trenčín Region (`sk_trencin_tsk`)  
> **Phase 2 Expansion:** National CZ (CIS JŘ / PID / ČD) & National SK (ŽSR / IDS BK / Regional SAD & ARRIVA)

---

## 1. Verified Public Transit Data Sources

All URLs below were directly probed via HTTP `HEAD`/`GET` and ZIP/JSON payload inspection on **2026-12-30**.

### 1.1 Brno & South Moravia (`cz_brno_jmk` — IDS JMK / KORDIS JMK / DPMB)

#### A. Static GTFS Feed — **VERIFIED HTTP 200 (PRIMARY)**
- **Direct Download URL:**
  `https://www.arcgis.com/sharing/rest/content/items/379d2e9a7907460c8ca7fda1f3e84328/data`
- **Item Metadata JSON (for change detection):**
  `https://www.arcgis.com/sharing/rest/content/items/379d2e9a7907460c8ca7fda1f3e84328?f=json`
- **Portal Page:** `https://data.brno.cz/datasets/379d2e9a7907460c8ca7fda1f3e84328/about`
- **Publisher / License:** `OpenDataBrno` (`orgId: fUWVlHWZNxUvTUh8`) / `IDS JMK (Data from: KORDIS JMK, DPMB)`, **CC BY 4.0**
- **Update Cadence:** Weekly (Sundays)
- **Verified HTTP Headers (2026-12-30):**
  - `Status`: `200 OK`
  - `Content-Type`: `application/zip`
  - `Content-Disposition`: `attachment; filename="GTFS.zip"; size=9951313`
  - `Content-Length`: `9,951,313` bytes (~9.49 MB)
  - `ETag`: `"1a2b6bbf508"` *(present on `GET`; ArcGIS CloudFront omits `ETag` and `Last-Modified` on `HEAD` — pipeline Smart Skip should fall back to `Content-Length` + streaming SHA-256 or ArcGIS item `modified` epoch `1798362101000`)*
- **ZIP File Inventory & Row Counts:**

| File | Uncompressed Size | Rows | Notes |
|---|---:|---:|---|
| `agency.txt` | 174 B | 1 | `agency_id=99`, `Europe/Prague`, `cs` |
| `stops.txt` | 812,744 B | 10,869 | Has `zone_id`, `location_type`, `parent_station`, `wheelchair_boarding`, `platform_code` |
| `routes.txt` | 27,327 B | 337 | Trams (`0`), Rail (`2`), Bus (`3`), Trolleybus (`11`/bus), Boat (`4`), colors included |
| `trips.txt` | 3,279,572 B | 66,866 | Has `trip_headsign`, `wheelchair_accessible`, `block_id`, `direction_id`, `bikes_allowed`, custom `exceptional` |
| `stop_times.txt` | 49,244,259 B | 1,195,646 | Supports times `>= 24:00:00` (night lines); no `shape_dist_traveled` |
| `calendar.txt` | 11,343 B | 307 | Validity verified: **`20261223` .. `20270501`** |
| `calendar_dates.txt` | 66,410 B | 4,270 | Active holiday/service exceptions |
| `transfers.txt` | 8,021,441 B | — | Rich station/platform transfer graph |
| `api.txt` | 2,705,989 B | — | KORDIS non-standard mapping (`Linka/CVlaku = trip_id: 104/4 = 1`) |
| `shapes.txt` | **ABSENT** | 0 | **Important:** Brno GTFS omits `shapes.txt` and `feed_info.txt`. Route polylines & schedule interpolation fall back to stop-to-stop coordinates (or optional `ODAE_ids_jmk_sit` network layer). |

- **Verified Smoke-Test Stops (`cz_brno_jmk`):**
  - Primary smoke-test stop: **`Hlavní nádraží`** (e.g. `U1146Z98`, `49.19035, 16.612342`; ASCII query `"hlavni nadrazi"`)
  - Secondary smoke-test stops: **`Česká`** (`U1073Z1`..`U1073Z10`, `49.197618, 16.605584`; ASCII `"ceska"`), **`Mendlovo náměstí`** (`U1378Z1`..`U1378Z15`, `49.190034, 16.593837`)
- **Deprecated URL Warning:** `https://content.idsjmk.cz/kestazeni/gtfs.zip` returns HTTP 200 (7.47 MB) but is **frozen at `Tue, 22 Nov 2022`** — **DO NOT USE**.

#### B. Service Alerts / Disruptions (Výluky a odklony) — **VERIFIED LIVE HTTP 200**
- **Official ArcGIS FeatureServer Query Endpoint (Unauthenticated, Live):**
  `https://gis.brno.cz/ags1/rest/services/Hosted/IDS_JMK_v%C3%BDluky_a_odklony_zdroj_GeoJSON/FeatureServer/0/query?where=isvalid%3D%27-1%27&outFields=*&f=pjson`
- **Portal Item ID:** `227c819ed9fc4d2e8498e9ea9c93c965` (`IDS JMK - výluky a odklony - zdroj GeoJSON`)
- **Verified Live Status (2026-12-30):** HTTP `200 OK`, **14 active disruptions**, `lastEditDate: 1798495290237` (`updatedat: "2026-12-28 22:00:47"`).
- **Note on RSS:** Neither `dpmb.cz` nor `idsjmk.cz` publishes public RSS feeds anymore; this ArcGIS FeatureServer is the canonical machine-readable disruptions feed.
- **Verified Live Sample Payload (`resultRecordCount=1`):**

```json
{
  "features": [
    {
      "attributes": {
        "objectid": 1,
        "diversionid": 8576,
        "title": "Rudka",
        "number_": "Rudka směr Domašov",
        "publictext": "Z důvodu stavebního záboru v oblasti mostu je dočasně přesunuta zastávka Rudka ve směru do Domašova vzad o cca 20 metrů.",
        "privatetext": "",
        "affectedlines": "423",
        "validfrom": "23.04.2025 08:05",
        "validto": "31.03.2028 23:59",
        "type_": "Z",
        "isvalid": "-1",
        "latitude": 49.241516,
        "longitude": 16.330662,
        "updatedat": "2026-12-28 22:00:47"
      },
      "geometry": { "x": 1817920.9782, "y": 6315941.4089 }
    }
  ]
}
```

- **Field Mapping -> `ServiceAlert` (`:core:model`):**

| Upstream Attribute | Type | `ServiceAlert` Field | Notes |
|---|---|---|---|
| `diversionid` | `Int` | `id` (`"idsjmk_$diversionid"`) | Stable diversion ID |
| `title` + `number_` | `String` | `title` | Combine if `number_` adds direction info |
| `publictext` | `String` | `description` | Plain Czech text with `\n` bullets |
| `affectedlines` | `String` | `affectedRouteShortNames: List<String>` | Split on `,` / `;` / whitespace |
| `validfrom` / `validto` | `dd.MM.yyyy HH:mm` | `validFromEpochMs` / `validToEpochMs` | Parse in `Europe/Prague` |
| `type_` | `String` | `severity` | `"M"` -> `EMERGENCY`, `"Z"`/`"V"` -> `WARNING`, else `INFO` |
| `latitude` / `longitude` | `Double` | `lat` / `lon` | WGS-84 coordinates (avoid WebMercator `geometry.x/y`) |
| `isvalid` | `String` | *(filter)* | Filter `isvalid == "-1"` |

#### C. Live Vehicle Positions — **VERIFIED AUTH-GATED (FALLBACK REQUIRED)**
Direct live probes on 2026-12-30 established the following status for all known Brno/IDS JMK live vehicle endpoints:

| Endpoint | Live Probe Result (2026-12-30) | Status |
|---|---|---|
| `https://gis.brno.cz/ags1/rest/services/ODAE/ODAE_public_transit_positional_feature_service/FeatureServer` | HTTP 200 -> Esri JSON `{"error":{"code":499,"message":"Token Required"}}` (`/0/query` -> `404 Service not found`) | **Restricted / Retired for anonymous access** |
| `https://gis.brno.cz/ags1/rest/services/Kordis_stream/StreamServer` | HTTP 200 -> `499 Token Required` / Esri OAuth Sign-In HTML | **Auth-gated** |
| `https://mapa.idsjmk.cz/api/vehicles.json` | HTTP `401 Unauthorized` | **Auth-gated** |
| `https://owncloud.cesnet.cz/index.php/s/DkvuaInMj1JsfB2/download` (Transitous GTFS-RT) | HTTP `404 Not Found` | **Offline** |
| `https://rt.gtfs.baguette.pirnet.si/gtfs-rt/idsjmk/*.pb` (Transitous GTFS-RT) | HTTP `503 Service Unavailable` | **Offline** |
| `data.brno.cz` item `c022f917ab5148658bdce5892d8912ce` (*KORDIS – archiv poloh vozidel*) | 7-day rolling Apache Parquet archive (23–29 Dec 2026) | **Historical only (not live)** |
| `gis.brno.cz/.../Hosted/KAM_pohyb_vozidel_mhd/FeatureServer/0` | Static study snapshot (`lastupdate: 2025-01-02`) | **Historical only** |

- **Canonical KORDIS/Brno Live Telemetry Schema (retained for `BrnoArcGisVehicleDto` when an authorized endpoint or token is configured):**
  - Identifiers: `ID` (Int, vehicle ID), `IDB` / `IDC`, `LineID` (Int), `LineName` (String, e.g. `"1"`, `"E76"`, `"N94"`), `RouteID` (Int), `Course` (String, course/turnus).
  - Kinematics: `Lat` (Double, WGS-84), `Lng` (Double, WGS-84), `Bearing` (Int, degrees `0..359`).
  - Status: `Delay` (Int, minutes — negative = early, positive = delayed), `LF` (Boolean/Int, low-floor / wheelchair accessible), `VType` / `LType` (Int, vehicle/line mode), `LastStopID` (Int, corresponds to `U<id>` prefix in GTFS `stops.txt`), `FinalStopID` (Int), `IsInactive` (Boolean/String), `TimeUpdated` (Epoch ms / ISO string).
- **Architectural Decision (Zero Auth Bypass, Graceful Degradation):**
  - Spoj **never** scrapes or bypasses authentication (`401`/`499`).
  - `BrnoRealtimeVehicleProvider` supports an optional user/build-configured live ArcGIS FeatureServer or GTFS-RT endpoint. When unconfigured or when upstream returns HTTP `401`/`403`/`499`/`5xx`, it seamlessly falls back to **`SchedulePositionInterpolator`** using local `region_cz_brno_jmk.db` (`stop_times` + `stops`), emitting `VehiclePosition` items tagged `VehiclePositionSource.SCHEDULE_ESTIMATED` (displayed with an honest `"Odhad dle JŘ"` / `"Odhad podľa CP"` badge in the UI).

---

### 1.2 Trenčín & Trenčín Region (`sk_trencin_tsk` — SAD Trenčín / TSK & MHD Trenčín Status)

#### A. Static GTFS Feed — **VERIFIED HTTP 200 (PRIMARY)**
- **Direct Download URL:**
  `https://transiq.xhyrom.dev/gtfs/sk/sad-trencin-as.zip`
- **GitHub Mirror URL (fallback):**
  `https://raw.githubusercontent.com/xhyrom/transiq/gtfs/gtfs/sk/sad-trencin-as.zip`
- **Upstream Operator:** `SAD Trenčín a.s.` (`https://sadtn.sk/`, `Europe/Bratislava`, `sk`), mirrored daily by open-source [`xhyrom/transiq`](https://github.com/xhyrom/transiq) (the same source consumed by Transitous / MOTIS).
- **Verified HTTP Headers (2026-12-30):**
  - `Status`: `200 OK`
  - `Content-Length`: `4,791,151` bytes (~4.57 MB)
  - `ETag`: `"6b3495eb-491b6f"`
  - `Last-Modified`: `Wed, 30 Dec 2026 05:26:03 GMT` (updated daily)
- **ZIP File Inventory & Row Counts:**

| File | Uncompressed Size | Rows | Notes |
|---|---:|---:|---|
| `agency.txt` | 187 B | 1 | `SAD Trenčín a.s.`, `Europe/Bratislava`, `sk` |
| `attributions.txt` | 144 B | 1 | Attribution metadata |
| `stops.txt` | 88,820 B | 1,255 | **37 stops inside Trenčín city**; **96 stops have sentinel coords `(-1.0, -1.0)`!** |
| `routes.txt` | 8,813 B | 107 | Regional & suburban TSK bus routes (`route_type=3`, e.g. `309418`..`309443`) |
| `trips.txt` | 184,765 B | 3,824 | Includes `shape_id`, `trip_headsign`, `direction_id`, `wheelchair_accessible` |
| `stop_times.txt` | 1,726,247 B | 30,363 | Includes `shape_dist_traveled`, `timepoint` |
| `calendar.txt` | 151,941 B | 3,824 | Validity verified: **`20250714` .. `20290714`** |
| `calendar_dates.txt` | 2,093,888 B | 111,503 | Detailed daily service exceptions |
| `shapes.txt` | 16,827,374 B | 388,670 | **Full high-resolution road geometry!** Ideal for smooth `SchedulePositionInterpolator` |

- **CRITICAL Data Hygiene Rule (`sk_trencin_tsk`):**
  - 96 of 1,255 stops in `sad-trencin-as.zip` have invalid placeholder coordinates `stop_lat = -1.0, stop_lon = -1.0` (e.g., `Brezová p.B.,,aut.st.`, `Haluzice,,OcÚ`).
  - **Pipeline & Android requirement:** Keep these stops in `stops` / `stops_fts` so text search and timetable departures still work, **but filter `stop_lat > 47.0 AND stop_lat < 52.0 AND stop_lon > 11.0 AND stop_lon < 23.0`** in all map rendering, bounding-box queries, and nearby-stop GPS distance calculations!
- **Verified Smoke-Test Stops (`sk_trencin_tsk`):**
  - Primary smoke-test stop: **`Trenčín, AS`** (`S-7cc47a9c`, `48.895569, 18.051300`; ASCII query `"trencin"`)
  - Secondary smoke-test stop: **`Trenčín, Hasičská`** (`S-6520e35b`, `48.896332, 18.042120`; ASCII `"hasicska"`)

#### B. Municipal MHD Trenčín (TD Transport / Transdev) & Slovakia NAP (`odoprave.info`) Status
- **Slovakia NAP (`odoprave.info`):** Permanently shut down following termination of NSDI operational contracts. Official Slovak open data migrated to `data.gov.sk` / `data.slovensko.sk`, which currently publishes only national rail (ŽSR).
- **MHD Trenčín (`TD Transport s.r.o.` / Transdev Slovakia):** Verified across `data.gov.sk`, `gtfs.sk`, `transiq`, `transitous`, and `mobilitydatabase.org` that **no public open-access GTFS static ZIP or GTFS-RT/live vehicle API exists** for urban MHD Trenčín. Data is confined to proprietary channels (*BUS Trenčín* mobile app, Google Maps partner feed, Ubian).
- **Extensibility:** `sk_trencin_tsk` uses the verified daily `sad-trencin-as.zip` in Phase 1. The pipeline and `RegionRegistry` support multi-feed merging or feed replacement in `regions.json` with zero app code changes as soon as Mesto Trenčín / Transdev publishes an open GTFS feed.

#### C. Live Vehicle Positions & Alerts for Trenčín — **SCHEDULE INTERPOLATION FALLBACK**
- **Public Live GPS API:** None available.
- **Confirmed Fallback:** `TrencinScheduleVehicleProvider` delegates directly to **`SchedulePositionInterpolator`** (`:data:realtime`), interpolating live vehicle coordinates, bearing, and next stop along `shapes` (388,670 points) + `stop_times` (`shape_dist_traveled` or segment projection). Every emitted marker carries `source = VehiclePositionSource.SCHEDULE_ESTIMATED` (`"Odhad podľa CP"` / `"Odhad dle JŘ"`).
- **Service Alerts:** No public machine-readable disruptions feed exists for Trenčín; `NoOpServiceAlertProvider` returns an empty list gracefully.

---

### 1.3 Phase 2 Candidate Feeds — Future CZ & SK Scaling (`enabled: false` in `regions.json`)

All candidate URLs below were verified HTTP `200 OK` on 2026-12-30:

| Region Slot | Scope | Verified GTFS Static URL | Size / Headers | Live RT / Notes |
|---|---|---|---|---|
| `cz_national_bus` | CZ National Buses (CIS JŘ JDF -> GTFS) | `https://motis.obehy.cz/get-feeds/cz-jdf-filtered-gtfs.zip` | 20.4 MB, `ETag: "6b348009-137522a"`, CC-BY-4.0 | Upstream `portal.cisjr.cz` publishes raw JDF/NeTEx; Oběhy provides daily GTFS + GTFS-RT (`cz-jdf-gtfs-rt.pb`) |
| `cz_national_rail` | CZ National Rail (SŽ / CZPTT -> GTFS) | `https://motis.obehy.cz/get-feeds/cz-czptt-gtfs.zip` | 20.5 MB, `ETag: "6b347d88-1396d5f"`, CC0-1.0 | Daily GTFS + GTFS-RT (`cz-czptt-gtfs-rt.pb`) |
| `cz_praha_pid` | Prague & Central Bohemia (PID) | `https://data.pid.cz/PID_GTFS.zip` | 49.3 MB, `ETag: "2f0f947-663d1384aba00"` | Official Golemio GTFS-RT (`api.golemio.cz/v2/vehiclepositions/gtfsrt/pid_feed.pb` & `alerts.pb`) |
| `sk_national_rail` | SK National Rail (ŽSR / ZSSK) | `https://transiq.xhyrom.dev/gtfs/sk/zssk.zip` | 290 KB, `ETag: "6b3495df-46dc1"`, daily | Official `data.slovensko.sk` dataset `ebeeedf1-aca2-451a-bdc0-35d536714888` (note: direct `zsr.sk/.../gtfs.zip` currently serves a 5.9 KB stub); Transitous GTFS-RT proxy at `jbb.ghsq.de/gtfs/zsr/*` |
| `sk_bratislava_idsbk` | Bratislava Urban (DPB) & Regional (IDS BK) | `https://www.arcgis.com/sharing/rest/content/items/aba12fd2cbac4843bc7406151bc66106/data` (DPB, 6.53 MB) + `https://transiq.xhyrom.dev/gtfs/sk/ids-bk_regional.zip` | Updated daily | Official DPB ArcGIS + `transiq` regional mirror |
| `sk_regional_buses` | Other SK Regions (SAD / ARRIVA / DPMP) | `https://transiq.xhyrom.dev/gtfs/sk/{operator}.zip` | Daily mirrors | Covers `sad-zilina-as`, `sad-zvolen-as`, `sad-presov-sk`, `sad-poprad-as`, `sad-prievidza-as`, `arriva-nitra-as`, `arriva-trnava-as`, `dpmp`, etc. |

---

## 2. Local Windows Build Environment Audit

Audited on **2026-12-30** (Windows, PowerShell 5.1 — use `;` instead of `&&`).

| Tool / Component | Status | Verified Path / Version | Notes |
|---|---|---|---|
| **Java / JDK** | **Installed via Android Studio JBR** | `C:\Program Files\Android\Android Studio\jbr\bin\java.exe` — **OpenJDK 25.0.4.1** (`build 25.0.4.1+-16960414-b635.79`) | `java` is **not** in system `PATH` and `JAVA_HOME` is unset. Set `$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"` before running `./gradlew.bat`, or configure `org.gradle.java.home` in `local.properties` / Gradle toolchain! |
| **Android SDK** | **Installed** | `ANDROID_HOME = C:\Users\marko\AppData\Local\Android\Sdk` | `ANDROID_SDK_ROOT` unset (fine, `ANDROID_HOME` is canonical). |
| **Android Platforms** | **Installed** | `android-34`, `android-35`, `android-36`, `android-37.0` | Recommended: `compileSdk = 35` or `36`, `targetSdk = 35`, `minSdk = 26`. |
| **Android Build-Tools** | **Installed** | `34.0.0`, `36.0.0` | Matches `compileSdk` 34–36. |
| **Platform-Tools** | **Installed** | `C:\Users\marko\AppData\Local\Android\Sdk\platform-tools\adb.exe` | Ready for device/emulator testing. |
| **cmdline-tools / NDK** | Not installed | — | Not needed for pure Kotlin/Compose build. |
| **Gradle** | Wrapper required | Not in system `PATH` | Repository MUST include checked-in Gradle Wrapper (`gradlew.bat`, `gradlew`, `gradle/wrapper/*`). |
| **Python 3** | **Installed** | `Python 3.12.9` (`PATH`) | Built-in `sqlite3` **3.45.3** with **FTS5 enabled (`OK`)**. |
| **Python Packages** | Partial | `requests 2.34.2`, `pip 24.3.1`, `tqdm 4.70.1` | `Unidecode` and `pytest` are not preinstalled globally; install via `pip install -r requirements.txt -r requirements-dev.txt`. |
| **Git** | **Installed** | `git version 2.50.1.windows.1` | Ready. |

---

## 3. Canonical SQLite Database Contract (`schema_version = 1`)

To support **zero-cost offline operation**, **instant zero-downtime atomic file swaps**, and **zero Room schema-hash mismatches**, Spoj uses a **Database-per-Region** architecture:

1. **`app_meta.db` (Room):** User-owned data only (`InstalledRegionEntity`, `FavoriteStopEntity`, `PinnedShortcutEntity` [Home/Work], `SearchHistoryEntity`, `UserPreferencesEntity`).
2. **`region_<id>.db` (Native `SQLiteDatabase.openDatabase(..., OPEN_READONLY)`):** Immutable, prebuilt or on-device-imported GTFS databases (e.g. `region_cz_brno_jmk.db`, `region_sk_trencin_tsk.db`). Both `transit-data-pipeline` (Python) and `:data:gtfs` (`GtfsZipImporter` in Kotlin) produce the **exact same schema**:

```sql
PRAGMA page_size = 4096;
PRAGMA user_version = 1;

CREATE TABLE feed_meta (
    key   TEXT PRIMARY KEY,
    value TEXT NOT NULL
);
-- Required keys: schema_version, region_id, feed_publisher_name, feed_version,
--                valid_from (YYYYMMDD), valid_to (YYYYMMDD), timezone, built_at (ISO-8601)

CREATE TABLE stops (
    stop_id             TEXT PRIMARY KEY,
    stop_name           TEXT NOT NULL,
    stop_name_ascii     TEXT NOT NULL,
    stop_lat            REAL NOT NULL,
    stop_lon            REAL NOT NULL,
    location_type       INTEGER NOT NULL DEFAULT 0,
    parent_station      TEXT,
    platform_code       TEXT,
    zone_id             TEXT,
    wheelchair_boarding INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE routes (
    route_id         TEXT PRIMARY KEY,
    agency_id        TEXT,
    route_short_name TEXT NOT NULL,
    route_long_name  TEXT,
    route_type       INTEGER NOT NULL,
    route_color      TEXT,
    route_text_color TEXT
);

CREATE TABLE trips (
    trip_id               TEXT PRIMARY KEY,
    route_id              TEXT NOT NULL,
    service_id            TEXT NOT NULL,
    trip_headsign         TEXT,
    direction_id          INTEGER NOT NULL DEFAULT 0,
    block_id              TEXT,
    shape_id              TEXT,
    wheelchair_accessible INTEGER NOT NULL DEFAULT 0,
    bikes_allowed         INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE stop_times (
    trip_id             TEXT NOT NULL,
    stop_sequence       INTEGER NOT NULL,
    stop_id             TEXT NOT NULL,
    arrival_sec         INTEGER NOT NULL,   -- Seconds since service midnight (>= 86400 for >24:00:00)
    departure_sec       INTEGER NOT NULL,
    pickup_type         INTEGER NOT NULL DEFAULT 0,
    drop_off_type       INTEGER NOT NULL DEFAULT 0,
    shape_dist_traveled REAL,
    PRIMARY KEY (trip_id, stop_sequence)
) WITHOUT ROWID;

CREATE TABLE calendar (
    service_id TEXT PRIMARY KEY,
    monday     INTEGER NOT NULL,
    tuesday    INTEGER NOT NULL,
    wednesday  INTEGER NOT NULL,
    thursday   INTEGER NOT NULL,
    friday     INTEGER NOT NULL,
    saturday   INTEGER NOT NULL,
    sunday     INTEGER NOT NULL,
    start_date INTEGER NOT NULL,            -- YYYYMMDD
    end_date   INTEGER NOT NULL             -- YYYYMMDD
);

CREATE TABLE calendar_dates (
    service_id     TEXT NOT NULL,
    date           INTEGER NOT NULL,        -- YYYYMMDD
    exception_type INTEGER NOT NULL,        -- 1 = added, 2 = removed
    PRIMARY KEY (service_id, date)
);

CREATE TABLE shapes (
    shape_id            TEXT NOT NULL,
    shape_pt_sequence   INTEGER NOT NULL,
    shape_pt_lat        REAL NOT NULL,
    shape_pt_lon        REAL NOT NULL,
    shape_dist_traveled REAL,
    PRIMARY KEY (shape_id, shape_pt_sequence)
) WITHOUT ROWID;

CREATE TABLE transfers (
    from_stop_id      TEXT NOT NULL,
    to_stop_id        TEXT NOT NULL,
    transfer_type     INTEGER NOT NULL DEFAULT 0,
    min_transfer_time INTEGER,
    PRIMARY KEY (from_stop_id, to_stop_id)
);

CREATE VIRTUAL TABLE stops_fts USING fts5(
    stop_id UNINDEXED,
    stop_name,
    stop_name_ascii,
    tokenize='unicode61 remove_diacritics 2'
);

-- Indexes created AFTER bulk insert:
CREATE INDEX idx_stop_times_stop_dep ON stop_times(stop_id, departure_sec);
CREATE INDEX idx_trips_route         ON trips(route_id);
CREATE INDEX idx_trips_service       ON trips(service_id);
CREATE INDEX idx_stops_parent        ON stops(parent_station);
CREATE INDEX idx_stops_geo           ON stops(stop_lat, stop_lon);
CREATE INDEX idx_calendar_dates_date ON calendar_dates(date);
CREATE INDEX idx_transfers_from      ON transfers(from_stop_id);
```

### Zero-Downtime Atomic Swap Protocol (`RegionUpdater`)
1. Download `.db.gz` (from GitHub Releases `manifest.json`) **or** raw GTFS `.zip` (direct fallback via `GtfsZipImporter`) into `cacheDir/staging/region_<id>_staging.db`.
2. Verify SHA-256 (when manifest provides `db_sha256`), open staging SQLite read-only, assert `PRAGMA quick_check == "ok"`, `PRAGMA user_version == 1`, and `COUNT(*) > 0` for `stops`, `routes`, `trips`, `stop_times`.
3. Acquire per-region `Mutex`, close active `SQLiteDatabase` handle, atomically rename/move staging file over `filesDir/regions/region_<id>.db`, update `app_meta.db` (`InstalledRegionEntity`), and emit state via `StateFlow`.
4. On **any** error (network drop, corrupt ZIP, schema mismatch), delete staging artifacts and leave the previous `region_<id>.db` untouched.

---

## 4. Multi-Module Android Architecture (`spojka-android`)

```text
spojka-android/
├── app/                   # Application class, DI bootstrap, Navigation, MainActivity, Theme
├── core/
│   ├── model/             # Pure Kotlin domain models (Region, Stop, Route, Departure, TripLeg, VehiclePosition, ServiceAlert)
│   ├── database/          # Room (app_meta.db) + RegionDatabaseManager & RegionDao (native SQLite read-only per region)
│   ├── network/           # Ktor HttpClient (OkHttp engine, Kotlinx Serialization, timeouts, conditional HEAD/ETag)
│   └── routing/           # RoutingEngine interface + Local RAPTOR multi-round transit router (offline A->B)
├── data/
│   ├── gtfs/              # RegionRegistry, TransitRegionProvider, ManifestClient, GtfsZipImporter, RegionUpdater, WorkManager auto-updater
│   └── realtime/          # RealtimeVehicleProvider, ServiceAlertProvider, BrnoDisruptionsProvider, SchedulePositionInterpolator
└── feature/
    ├── search/            # Offline A->B connection search, diacritic-insensitive FTS5 autocomplete, Home/Work shortcuts
    ├── departures/        # Live/scheduled stop departure board, delay badges, platform filter, trip detail timeline
    ├── map/               # MapLibre vector/raster map, nearby stops, route polylines, live/estimated vehicle markers
    ├── regions/           # Region pack manager (download, update, delete, Wi-Fi-only toggle, 3-day expiry banner)
    └── widget/            # Jetpack Glance home-screen widget (next departures from pinned favorite stop)
```

### Core Extensibility Contracts (Zero Hardcoded City Branches in UI)

All UI modules (`:feature:*`) depend strictly on these region-agnostic interfaces:

```kotlin
/** Declarative region descriptor & capability provider registered in RegionRegistry. */
interface TransitRegionProvider {
    val regionId: String                      // e.g. "cz_brno_jmk", "sk_trencin_tsk"
    val countryCode: String                   // "CZ", "SK"
    val localizedNames: Map<String, String>   // "cs" -> "Brno (IDS JMK)", "sk" -> "Trenčín (TSK)"
    val timezoneId: String                    // "Europe/Prague", "Europe/Bratislava"
    val boundingBox: GeoBoundingBox           // Used for GPS auto-region selection & map filtering
    val directGtfsZipUrl: String              // Direct fallback if prebuilt manifest is unavailable
    val capabilities: RegionCapabilities      // hasLiveGps, hasServiceAlerts, hasShapes, hasTransfers
    fun vehicleProvider(): RealtimeVehicleProvider
    fun alertProvider(): ServiceAlertProvider
}

enum class VehiclePositionSource { LIVE_GPS, SCHEDULE_ESTIMATED }

/** Emits vehicle positions for map & departure enrichment; transparently degrades to schedule interpolation. */
interface RealtimeVehicleProvider {
    val supportsLiveGps: Boolean
    suspend fun fetchVehicles(
        regionId: String,
        routeShortNames: Set<String>? = null,
        nowEpochSec: Long
    ): List<VehiclePosition>
}

/** Emits active service disruptions / výluky for a region. */
interface ServiceAlertProvider {
    val supportsAlerts: Boolean
    suspend fun fetchActiveAlerts(regionId: String): List<ServiceAlert>
}

/** Pluggable A->B routing engine (Local RaptorRoutingEngine in Phase 1; remote OTP/Motis adapter in Phase 2). */
interface RoutingEngine {
    suspend fun findConnections(request: RouteSearchRequest): List<Itinerary>
}
```

### Schedule-Based Position Interpolation (`SchedulePositionInterpolator`)
Used natively for **Trenčín (`sk_trencin_tsk`)** (with 388,670 `shapes.txt` points) and as the automatic fallback for **Brno (`cz_brno_jmk`)** (stop-to-stop geometry while KORDIS live telemetry endpoints require authorization):
1. Query `region_<id>.db` for trips active on the current service date (including yesterday's trips with `departure_sec >= 86400` during `00:00–04:00` midnight spillover) whose `[first_departure_sec, last_arrival_sec]` spans `nowSec`.
2. Locate the current bracket `(stop_i, stop_{i+1})` where `stop_i.departure_sec <= nowSec <= stop_{i+1}.arrival_sec` and compute progress ratio `t = (nowSec - dep_i) / max(1, arr_{i+1} - dep_i)`.
3. If `shapes` rows exist for `trip.shape_id`, interpolate `(lat, lon, bearing)` along the polyline between `stop_i.shape_dist_traveled` and `stop_{i+1}.shape_dist_traveled` (or nearest shape projections); otherwise linearly interpolate between `(stop_i.lat, stop_i.lon)` and `(stop_{i+1}.lat, stop_{i+1}.lon)` (filtering out invalid sentinel coords `<= 0`).
4. Tag every emitted `VehiclePosition` with `source = VehiclePositionSource.SCHEDULE_ESTIMATED` and `delayMinutes = null`.
