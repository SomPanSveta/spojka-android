# Changelog

All notable changes to **Spoj** (`dev.spoj.transit`) will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [0.1.2] - 2026-12-30

### Added
- **Modern Adaptive App Icon (`ic_launcher`, `ic_launcher_round`, Material You `monochrome`):** Vector adaptive launcher icon featuring a midnight-indigo/teal gradient backdrop, a dynamic emerald-to-sky-blue "S" transit route ribbon, glowing amber interchange hub, express chevron, and Android 13+ monochrome themed icon support.

## [0.1.1] - 2026-12-30

### Fixed
- **Prebuilt `.db.gz` manifest download on Android (`ManifestClient`):** Decoded `manifest.json` from raw UTF-8 text instead of Ktor `Content-Type` negotiation so GitHub Releases' `application/octet-stream` response no longer fails and falls back to slow on-device GTFS ZIP import.
- **Stock Android SQLite compatibility (`RegionSchema` & `RegionDao`):** Switched `stops_fts` from `fts5` (not compiled into AOSP `android.database.sqlite.SQLiteDatabase`) to `fts4` (`notindexed=stop_id, tokenize=unicode61`) and replaced FTS5-only `bm25()` with standard FTS4 prefix queries + exact/prefix/station ranking, eliminating `no such module: fts5` crashes during region import and validation on real Android devices.
- **Android `PRAGMA` execution (`AndroidSqlWritableDatabase`):** Routed `PRAGMA` statements through `rawQuery()` instead of `execSQL()` so on-device GTFS ZIP fallback works cleanly on Android API 26–36.
- **Manifest checksum field (`RegionManifestEntry`):** Aligned `@SerialName("db_uncompressed_sha256")` with `manifest.json`.
- **First-region activation (`DefaultRegionsRepository`):** Automatically sets `activeRegionId` in `UserPreferencesDao` as soon as the first region finishes downloading.

## [0.1.0] - 2026-12-30

### Added
- **Multi-module Android architecture (13 modules):** `:app`, `:core:model`, `:core:database`, `:core:network`, `:core:routing`, `:core:ui`, `:data:gtfs`, `:data:realtime`, `:feature:search`, `:feature:departures`, `:feature:map`, `:feature:regions`, `:feature:widget`.
- **Database-per-Region & Zero-Downtime Auto-Update Engine:**
  - Room `app_meta.db` for favorites, pinned Home/Work shortcuts, search history, user preferences, and installed region metadata.
  - Native read-only `SQLiteDatabase` (`OPEN_READONLY`) for prebuilt `region_<id>.db` files (`schema_version = 1`, `WITHOUT ROWID`, FTS5 `stops_fts`, post-midnight `>= 24:00:00` times).
  - Streaming on-device GTFS ZIP importer (`GtfsZipImporter`), prebuilt `.db.gz` manifest downloader (`ManifestClient`), HTTP `HEAD` Smart Skip (`RemoteChangeDetector`), atomic staging swap with rollback (`AtomicFileSwapper`), 3-day expiry warning (`RegionExpiryHelper`), and 24-hour Wi-Fi WorkManager sync (`RegionAutoUpdateWorker`).
- **Phase 1 Regions & Phase 2 Scalability (`RegionRegistry`):**
  - Enabled Brno / IDS JMK (`cz_brno_jmk`, KORDIS GTFS + OpenDataBrno live disruptions + KORDIS live vehicle adapter with schedule interpolation fallback) and Trenčín / TSK (`sk_trencin_tsk`, SAD Trenčín GTFS with `shapes.txt` + sentinel coordinate filtering + schedule interpolation).
  - Preconfigured disabled Phase 2 slots for national CZ/SK feeds (CIS JŘ, CZPTT, PID, ZSSK).
- **Material 3 UI & Bilingual Localization (`:core:ui`):**
  - Dynamic Color, Light, Dark, and pure `#000000` AMOLED themes (`SpojTheme`), consistent `TransportModeStyles`, and full Slovak & Czech localization (259/259 string keys).
- **Home Quick-Start, Fuzzy Search, Offline RAPTOR & Trip Companion (`:core:routing`, `:feature:search`):**
  - Pure-Kotlin offline RAPTOR & Reverse-RAPTOR (`Príchod do`) routing engine with footpaths, GTFS `transfers`, post-midnight rollover, fare zones, wheelchair/mode filters, and live delay at-risk transfer detection (`SAFE` / `TIGHT` / `MISSED` / `CANCELED`).
  - Pubtran-inspired Home screen (Odkiaľ → Kam, Swap, GPS, quick time chips, pinned Home/Work, live favorite stop cards, nearby stops with compass, history, expiry banner), FTS5 + OSM Photon/Nominatim fuzzy search with platform grouping, visual timeline results, step-by-step detail with mini-map, Share, Calendar export, and `TripCompanionService` (`targetSdk = 36` `specialUse` foreground service).
- **Departure Board, Trip Timeline & Classic Timetables (`:feature:departures`):**
  - High-contrast departure board with quick line/direction/platform filters, live delay overlay, contextual disruption banners, vertical Trip Timeline with live map handoff, and classic stop-pole timetable grids.
- **Interactive MapLibre Native Map (`:feature:map`):**
  - OpenFreeMap Light/Dark vector tiles, dynamic stop clustering zooming to platforms, 60 FPS `VehicleMotionAnimator`, visual distinction between Live GPS and Schedule-Estimated vehicles, route polylines, filters, and Stop/Vehicle Bottom Sheets.
- **Region Manager, Settings & Glance Home Screen Widget (`:feature:regions`, `:feature:widget`):**
  - Region download/update/delete UI with metered cellular confirmation dialog and full app settings.
  - Jetpack Glance `NextDeparturesWidget` with multi-platform station support, manual + 15-min periodic refresh, configuration activity, and `spoj://departures/{regionId}/{stopId}` deep links.
- **GitHub Actions CI & Release Automation (`.github/workflows/android-ci.yml`):**
  - Automated unit test execution (`test`, `testDebugUnitTest`), debug APK build & artifact upload on every push/PR, and automatic APK attachment on `v*` tag releases.
