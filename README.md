# Spojka — Offline-First Public Transit App for CZ & SK

**Spojka** (`dev.spoj.transit`) is a modern, privacy-friendly, offline-first Android public transit application for Czechia & Slovakia (launching with **Brno / IDS JMK** and **Trenčín / IDS TSK**, and architected to scale to national CZ/SK feeds with zero code changes).

## Architecture & Module Graph

- **`:app`** — Material 3 4-tab Bottom Navigation shell (`Spojenie`, `Odchody`, `Mapa`, `Viac`), Koin DI wiring, Glance Widget deep-link handling (`spoj://departures/{regionId}/{stopId}`), reactive `SpojTheme` (Light / Dark / pure `#000000` AMOLED + Android 12+ Dynamic Color), and WorkManager startup sync.
- **`:core:model`** — Pure-JVM domain models, `GtfsTime` (`>= 24:00:00` night spillover), `TextNormalizer` (CZ/SK diacritics + `hl. n.` / `žel. st.` / `nám.` FTS5 expansion), `ServiceCalendarResolver`, `TransitRegionProvider`.
- **`:core:database`** — Database-per-Region architecture:
  - Room **ONLY** for `app_meta.db` (installed regions, favorite stops, Home/Work shortcuts, search history, user preferences).
  - Native Android `SQLiteDatabase.openDatabase(..., OPEN_READONLY)` via `RegionDatabaseManager` + `RegionDao` for prebuilt `region_<id>.db` files (`schema_version = 1`, `WITHOUT ROWID`, FTS5 `stops_fts`, zero Room identity hash conflicts, instant atomic swaps).
- **`:core:network`** — Ktor + OkHttp `ManifestClient` (HTTP HEAD Smart Skip + streaming SHA-256) and `AddressGeocoder` (OpenStreetMap Photon + Nominatim fallback + LRU cache).
- **`:core:routing`** — Pure-JVM offline **RAPTOR** routing engine (`LocalRaptorRoutingEngine`, multi-departure sweep, `isArriveBy`, post-midnight rollover, `RealtimeItineraryOverlay` with `SAFE`/`TIGHT`/`MISSED`/`CANCELED` detection, SK/CS `ItineraryTextFormatter` + `CalendarEventSpec`).
- **`:core:ui`** — `SpojTheme`, `TransportModeStyles`, reusable components (`LineBadge`, `DelayBadge`, `VehicleAttributeRow`, `ServiceAlertBanner`, `VehicleSourceBadge`, `SkeletonList`, `EmptyStateCard`), SK/CS strings & `LocaleHelper`.
- **`:data:gtfs`** — Streaming `CsvStreamReader` & `GtfsZipImporter` (`schema_version = 1`), `AtomicFileSwapper` (rollback on corrupt DB), `RegionUpdater` (supports both prebuilt `.db.gz` via `manifest.json` and direct GTFS `.zip` import), `RegionRegistry`, `RegionRoutingDataProvider`, `RegionExpiryHelper`, `RegionAutoUpdateWorker`.
- **`:data:realtime`** — `RealtimeRegistry`, `BrnoRealtimeVehicleProvider`, `BrnoServiceAlertProvider` (live OpenDataBrno ArcGIS disruptions), and `SchedulePositionInterpolator` (`SCHEDULE_ESTIMATED` fallback over `shapes` + `stop_times` or stop-to-stop geometry).
- **`:feature:search`** — Home Quick-Start (`Odkiaľ → Kam`, Swap, GPS, time presets, Search Parameters, pinned Home/Work, live Favorites, Nearby stops with compass, History), Fuzzy Place Picker, RAPTOR Connection Results, Connection Detail (mini-map, expandable intermediate stops, Share, Calendar), and `TripCompanionService` Foreground Service.
- **`:feature:departures`** — Pubtran-style Departure Board (instant local schedule + smooth live delay & alert overlay, quick filters, favorite star), vertical Trip Timeline sheet, Classic Line Browser & physical Stop-Pole Timetable Grid.
- **`:feature:map`** — MapLibre Native interactive map with OpenFreeMap vector tiles (Light/Dark), dynamic stop clustering, 60 FPS `VehicleMotionAnimator`, `LIVE_GPS` vs `SCHEDULE_ESTIMATED` visual distinction, route polylines, and Stop/Vehicle Bottom Sheets.
- **`:feature:regions`** — Region Manager (download/import progress, validity & 3-day expiry banners, cellular size confirmation, delete) & full App Settings screen.
- **`:feature:widget`** — Jetpack Glance Home Screen Widget (`NextDeparturesWidget`), per-widget configuration activity, 15-min `WidgetRefreshWorker`, and deep links into Spojka.

## Integration with `transit-data-pipeline`

Prebuilt regional SQLite databases (`.db.gz` + `manifest.json`) are built nightly via GitHub Actions in the companion `transit-data-pipeline` repository using the exact shared `schema_version = 1` contract (`PRAGMA user_version = 1`, `WITHOUT ROWID`, `stops_fts` FTS5).

## Build & Test (Windows PowerShell)

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
.\gradlew.bat test testDebugUnitTest assembleDebug --no-daemon
```

Debug APK output: `app\build\outputs\apk\debug\app-debug.apk`.
