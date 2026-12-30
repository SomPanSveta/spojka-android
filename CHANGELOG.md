# Changelog

All notable changes to **Spoj** (`dev.spoj.transit`) will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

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
