# Changelog

All notable changes to **Spojka** (`dev.spojka.transit`) will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [0.41.1] - 2027-01-02

### Improved
- **More → Overview alerts (`SpojAppShell`, `strings.xml`):** renamed the alerts section to *Mimoriadne udalosti a výluky* / *Mimořádné události a výluky* and collapsed `ServiceAlertBanner` by default (`initiallyExpanded = false`).
- **Settings organization (`RegionsScreen`):** promoted *Predvolené vyhľadávanie spojení* into its own standalone section above *Pokročilé nastavenia*, and moved *Záloha a prenos nastavení* inside *Pokročilé nastavenia*.

## [0.41.0] - 2027-01-02

### Added
- **Google Play In-App Updates — Flexible flow (`play` flavor only, `PlayInAppUpdateController`, `MainActivity`):** checks Google Play on launch for newer builds (including Internal Testing releases), prompts with Google Play's native Flexible update dialog while letting users continue using the app, and shows a 1-tap *Reštartovať* banner once downloaded. The `github` flavor uses a zero-dependency no-op implementation.

## [0.40.2] - 2027-01-02

### Improved
- **Redesigned Spojka+ paywall sheet (`SpojkaPlusSheet`):** replaced the cramped `AlertDialog` with a full-width Material 3 `ModalBottomSheet` featuring a gradient hero header, green active-supporter pill, 2×2 colored benefit grid, selectable plan cards (*Doživotná licencia* with *Najvýhodnejšie* badge + *Ročné predplatné*) with clean single-line pricing, a single primary CTA, and a compact coffee-support / restore footer.

## [0.40.1] - 2027-01-02

### Removed
- **MHD Trenčín official PDF schematics (`TransitSchemasCatalog`):** removed the Trenčín PDF schematic entries from *Viac → Schémy*.

## [0.40.0] - 2027-01-02

### Improved
- **Unified Home Nearby Stops & Radar (`HomeSearchScreen`, `NearbyDeparturesRadar`):** merged the duplicate *Radar najbližších liniek* and *Blízke zastávky* blocks into a single clean section with a 1-tap `Radar` / `Zastávky` toggle chip in the section header.
- **More compact Departures header (`DeparturesScreen`):** tucked the region switcher into the expanded stop switcher and condensed the stop header to show the active region as a subtle 1-line subtitle, revealing 2–3 more departures above the fold without scrolling.
- **Floating bottom bar fade (`SpojAppShell`):** added a vertical background gradient fade behind the floating navigation pill, increased pill opacity (`0.99f`), and added a subtle border so scrolled content never clashes behind navigation icons.
- **Compact 3-button Connection Detail action row (`ConnectionDetailScreen`):** kept *Idem týmto spojom* as the single full-width primary CTA and grouped *Pripomenúť*, *Príchod (ETA)*, and *Lístok* into one sleek 3-column horizontal action strip (with expandable reminder picker).
- **Decluttered Settings with collapsible *Pokročilé nastavenia* (`RegionsScreen`):** surfaced the 4 everyday essentials (Theme, One-hand search bar, Auto-updates, Backup) at the top and moved secondary/power-user controls (Larger departure times, Language, Wi-Fi only, Routing defaults) into a collapsed *Pokročilé nastavenia* card.

## [0.39.0] - 2027-01-02

### Added
- **SAD Trenčín regional bus alerts (`TrencinServiceAlertProvider`):** merges official regional bus service announcements from `sadtn.sk/aktuality/` alongside MHD Trenčín alerts from `trencin.transdev.sk`, with resilient partial-failure fallback and `SAD Trenčín:` labeling.
- **1-tap "Živé vlaky (ZSSK)" jump on Trenčín station stops (`DeparturesScreen`, `DeparturesViewModel`):** when viewing *Železničná stanica* or *Autobusová stanica* in `sk_trencin_tsk`, shows a 1-tap `Živé vlaky (ZSSK)` chip that switches straight to live ZSSK rail departures at Trenčín (or opens Regions if `sk_national_rail` is not installed yet).
- **New official Trenčín 2027 & Guaranteed Transfers PDF schematics (`TransitSchemasCatalog`):** added the official *Trenčín — Sieť liniek MHD 2027* (`Trencin-2027.pdf`) and *Trenčín — Garantované prestupy MHD* PDF maps under *Viac → Schémy*.
- **Trenčín station corridor transfer pill (`TrencinStationTransferHelper`, `ConnectionDetailScreen`):** displays a clear *Stanica Trenčín · pešo 2–3 min medzi ŽS a AS* / *Stanice Trenčín · pěšky 2–3 min mezi ŽS a AS* badge on transfers between Železničná stanica and Autobusová stanica.
- **CYRIL app link & updated post-12/2026 MHD Trenčín tariff (`RegionRegistry`, `FareEstimateEngine`):** added official Slovak national transit app **CYRIL** (`sk.cyril`) alongside *BUS Trenčín*, *UBIAN*, and *Transdev web*, and updated the 60-min transfer ticket tariff (`0,80 €` transit card/app · `1,00 €` contactless bank card · `2,00 €` cash).

## [0.38.0] - 2027-01-02

### Added
- **Brno Beep & Go contactless tip & 1-tap Brno iD portal (`RegionRegistry`):** added a contactless card (*Beep & Go* — 15 min / 20 Kč, 60 min / 25 Kč, daily cap 90 Kč) payment tip and a 1-tap *Brno iD (Šalinkarta / e-shop)* web portal link (`https://www.brnoid.cz/cs/koupit-jizdenku-brno`) to Brno's ticket sheet, alongside verified live DPMB SMS tariffs (`BRNO20` 20 Kč, `BRNO` 29 Kč, `BRNOD` 99 Kč).
- **Brno synchronized night departures (*Nočné rozjazdy*, `BrnoNightHubHelper`, `RealtimeItineraryOverlay`, `ConnectionDetailScreen`, `TransitLegCarousel`):** recognizes transfers between Brno night lines `N89–N99` at `Hlavní nádraží`, avoids false *tight transfer* warnings on synchronized 2–3 min transfers, and displays a *Nočný rozjazd · spoje na seba čakajú* / *Noční rozjezd · spoje na sebe čekají* badge.
- **Official Brno transfer hub PDF schematics (`TransitSchemasCatalog`):** added 6 verified IDS JMK / DPMB transfer hub PDF maps (*Hlavní nádraží — denní*, *Hlavní nádraží — noční rozjezdy*, *Česká*, *Mendlovo náměstí*, *Stará osada*, *ÚAN Zvonařka*) under *Viac → Schémy* while keeping *Brno Denné* first and *Brno Nočné* second.
- **Brno DPMB fleet model & air-conditioning detection (`BrnoFleetClassifier`, `MapViewModel`, `MapBottomSheets`, `DeparturesLogic`):** classifies live `gis.brno.cz` vehicle fleet numbers into exact DPMB tram, trolleybus, and bus models (e.g. *Škoda 45T ForCity Smart*, *EVO2 Drak*, *Škoda 13T*, *Škoda 26Tr/27Tr/32Tr*, *Iveco Urbanway*, *Solaris Urbino 18*) and displays verified passenger-saloon air-conditioning icons on the live map and departure board.

## [0.37.4] - 2027-01-02

### Improved
- **Clean stop & headsign names + nearby stop deduplication (`StopNameSanitizer`, `RegionDao`, `HomeSearchViewModel`):** strips double commas and stray whitespace from regional GTFS feeds (e.g. `Trenčín,, Hasičská` → `Trenčín, Hasičská`, `Bánovce nad Bebravou,, AS` → `Bánovce nad Bebravou, AS`) and merges overlapping MHD/regional nearby stops (`Trenčín, Hasičská` + `Hasičská`) into a single card.
- **Dynamic Map transport mode filters (`MapVehicleFilter.availableCategories`, `TransitMapOverlays`, `TransitMapScreen`):** hides irrelevant mode chips (e.g. Trams / Trolleybuses / Rail in bus-only cities like Trenčín) based on vehicles running in the active region, and tightens country filter chips in `RegionSearchFilter`.

### Fixed
- **Ticket sheet locale fallback (`SmsTicketSheet`):** defaults non-Czech system locales (e.g. `en-US`) to Slovak instead of English so Trenčín's contactless payment tip and Transdev portal label always match the Slovak app UI.

## [0.37.3] - 2027-01-02

### Fixed
- **Critical prebuilt region download fix on Android 14/15+ (`RegionDatabaseManager.validateRegionDatabaseFile`):** replaced `PRAGMA integrity_check` with `PRAGMA quick_check` during staging DB validation so Android SQLite 3.42+ no longer rejects valid Linux-built prebuilt region databases with `unable to validate the inverted index for FTS4 table` when opened read-only.

## [0.37.2] - 2027-01-02

### Changed
- **Cleaner Backup card UI (`SpojkaBackupCard`, `strings.xml`):** removed the redundant Share backup button and tightened Save/Restore labels to fit cleanly on a single line (`Uložiť zálohu (Drive / súbor)` / `Obnoviť zálohu (Drive / súbor)`).

## [0.37.1] - 2027-01-02

### Fixed
- **Settings scroll layout (`SettingsScreen`, `SpojAppShell`, `SpojkaBackupCard`):** moved `SpojkaBackupCard` inside `SettingsScreen`'s `LazyColumn` and collapsed it by default so it scrolls naturally with the rest of Settings instead of staying pinned at the top and clipping content below.

## [0.37.0] - 2027-01-02

### Added
- **Ghost bus / GPS freshness detection (`GpsFreshnessEvaluator`, `VehicleSourceBadge`, `MapBottomSheets`):** displays live telemetry age on fresh GPS (*Živá GPS · pred X s*), amber warnings for aging GPS (*GPS staré X min*, `2–5 min`), and red ghost-bus caution badges + warning banner for stale GPS (`> 5 min`).
- **"Menej chôdze / V daždi" rain-safe filter (`UserModels`, `AppMetaDatabase` `MIGRATION_7_8`, `RoutingModels`, `RaptorAccessAndItinerary`, `HomeSearchPanelCard`, `HomeSearchDialogs`, `SpojkaBackupManager`):** added a 1-tap quick chip and search parameter switch capping walking distance to `250 m` in RAPTOR routing.
- **1-tap Share ETA (*Zdieľať príchod*, `ShareEtaFormatter`, `ConnectionDetailScreen`):** added a one-tap share CTA generating a concise SK/CS arrival message (*"Idem linkou 1 (smer …), na zastávke … budem o 14:32 (+3 min meškanie)."*) for WhatsApp / SMS / Messenger.
- **"Posledný spoj" night-rescue preset (`HomeSearchViewModel.applyLastConnectionToday`, `HomeSearchPanelCard`):** added a 1-tap time chip configuring a reverse `ARRIVE_BY 23:59` search to quickly find the last departing connection of the day.
- **Accessibility "Väčšie časy odchodov" mode (`AppSettings`, `MIGRATION_7_8`, `RegionsViewModel`, `SettingsScreen`, `DeparturesScreen`, `SpojkaBackupManager`):** added an appearance toggle in *Viac → Nastavenia* enlarging and boosting contrast on departure board countdowns and clock times for readability while walking or in sunlight.

## [0.36.0] - 2027-01-02

### Added
- **Numbered stops (1, 2, 3…) & remaining stops countdown (`StopProgressFormatter`, `StopProgressComponents`, `ConnectionDetailScreen`, `TripTimelineSheet`, `MapBottomSheets`):** numbered every stop on transit legs, trip timelines, and the live vehicle bottom sheet, with proper SK/CS pluralized *"Zostáva X zastávok"* / *"Zbývá X zastávek"* pills.
- **Offline Ticket Wallet (*Peňaženka na môj lístok*, `TransitPass`, `TransitPassStorage`, `TransitPassCard`):** attach a QR code or ticket screenshot to any saved transit pass (safely downscaled and stored in offline internal storage `pass_media/`), with a 1-tap full-screen high-contrast viewer that temporarily boosts screen brightness for underground/offline ticket inspections.
- **"S bicyklom" (`bikes_allowed`) search filter (`UserModels`, `AppMetaDatabase` `MIGRATION_6_7`, `RegionDao`, `RaptorForwardSearch`, `RaptorReverseSearch`, `HomeSearchPanelCard`, `HomeSearchDialogs`):** added a bike-friendly filter toggle in search parameters and quick chips, defensive `PRAGMA table_info(trips)` reading for legacy region DBs, and forward/reverse RAPTOR filtering.
- **1-tap JSON Backup / Restore & Google Drive backup (`SpojkaBackupManager`, `SpojkaBackupCard`, `SpojAppShell`, `backup_rules.xml`, `data_extraction_rules.xml`):** export/import favorites, Home/Work shortcuts, pinned routes, starred trips, transit passes, and preferences via Android SAF (native Google Drive support) or 1-tap share, plus explicit Android Cloud Auto Backup allowlist rules.
- **Same-name stop disambiguation (`StopDisambiguationFormatter`, `RegionDao`, `PlaceSearchSheet`, `HomeSearchScreen`, `DeparturesScreen`):** displays concise platform and typical direction/headsign subtitles (e.g. `Nást. A · smer Centrum`) when searching stops with identical names.

### Fixed
- **Stop nagging for GPS permission on every launch (`StartupLocationPermissionGate`, `MainActivity`):** remembers that startup location permission was already requested and only prompts again when the user explicitly taps a GPS button.

## [0.35.1] - 2027-01-02

### Added
- **Trenčín ticket payment tip & 1-tap Transdev card balance web link (`RegionModels`, `RegionRegistry`, `SmsTicketSheet`, `ConnectionDetailScreen`):** added a declarative `ticketPaymentHint` banner (*"Tip: Lístok kúpite aj priložením platobnej karty alebo mobilu priamo pri nástupe v autobuse."*) and a 1-tap web portal link (*"Stav dopravnej karty (Transdev web)"* → `https://eshoptrencin.transdev.sk/#/`) directly inside the Trenčín ticket bottom sheet alongside *BUS Trenčín* and *UBIAN*.

## [0.35.0] - 2027-01-02

### Added
- **GTFS-RT canceled trips (`GtfsRtProtoDecoder`, `GtfsRtRealtimeProvider`, `RealtimeItineraryOverlay`, `DelayBadge`, `DeparturesScreen`, `ConnectionResultsScreen`):** propagated `ScheduleRelationship.CANCELED` (`isCanceled`) from GTFS-RT `TripUpdate` feeds (including canceled trips without GPS `VehiclePosition`), rendering a red error badge (*Odrieknutý* / *Zrušeno*) and strikethrough scheduled times on departure boards and connection itineraries.
- **Local Transit Pass / Električenka Validity Guardian (`TransitPass`, `TransitPassStorage`, `TransitPassExpiryWorker`, `TransitPassCard`, `MoreHubScreen`):** added 100% offline local pass tracking in *Viac → Prehľad* with +30d/+90d/+365d presets, countdown badges, and a daily WorkManager check notifying when `<= 3` days remain.
- **Star / Pin specific train or line trip (*Hviezdička na spoj*, `StarredTripsStore`, `ConnectionDetailScreen`, `TransitLegCarousel`, `TransitLegCardBody`, `HomeSearchScreen`):** added 1-tap starring on transit legs and a compact *Pripnuté spoje* strip on Home opening the stop's departures board in one tap.
- **Transport mode icons in Favorites & Pinned Routes (`HomeSearchComponents`, `TransportModeHeuristics`):** added mode-aware Train, Tram, Bus, and Subway icons to `FavoriteStopCard` and `PinnedRouteCard`.
- **Huawei support (no Google Play Services) on website (`docs/index.html`):** highlighted full Huawei / HMS-free compatibility across SK, CS, and EN hero badge, feature card, FAQ, and JSON-LD `FAQPage`.

### Fixed
- **Never block offline results on weak signal / EDGE (`DeparturesViewModel`, `ConnectionResultsViewModel`):** offline SQLite departures and offline RAPTOR connection results (initial search, earlier/later, silent refresh) now always emit immediately first while live GTFS-RT delay/cancellation overlays run asynchronously under a non-blocking `4.5s` timeout.
- **Reliable `ON_RESUME` refresh (`SpojAppShell`):** returning to the app after `>= 30s` in the background automatically refreshes departures (unless browsing a custom time) and triggers a fresh live vehicle map refresh when the Map tab has been visited.

## [0.34.0] - 2027-01-02

### Added
- **Live MHD Trenčín service alerts (`TrencinServiceAlertProvider`, `RegionRegistry`, `SpojKoinModules`):** added live operational announcements and detour banners for `sk_trencin_tsk` sourced from the official `trencin.transdev.sk` WordPress REST API with HTML cleanup, affected-line extraction, and career/stale-post filtering.
- **Official offline MHD Trenčín PDF schema (`TransitSchemasCatalog.SCHEMA_TRENCIN_MHD`):** added the official Transdev Trenčín network & regional transfer schematic (`IDS_MHD-TN-prestupy-12-2025.pdf`, `0,2 MB`) to *Viac → Schémy*, prioritized automatically whenever Trenčín is the active region.

## [0.33.2] - 2027-01-02

### Fixed
- **Android SQLite read-only locale error (`AndroidReadOnlySqlOpener`):** added `SQLiteDatabase.NO_LOCALIZED_COLLATORS` alongside `OPEN_READONLY` so Linux-built prebuilt region databases (without an `android_metadata` table) never fail validation with `SQLiteException: Failed to change locale` on Android devices.
- **Persistent region downloads & cancellation safety (`DefaultRegionsRepository`, `RegionUpdater`):** moved region downloads to an application-scoped `CoroutineScope` with per-region in-flight deduplication so screen navigation or activity recreation cannot abort an active download; stopped swallowing `CancellationException` and combined prebuilt + ZIP fallback error messages when both fail.
- **Visible download errors & clear size labels (`OnboardingRegionPicker`, `RegionsScreen`):** surfaced `RegionDataStatus.ERROR` with an explicit error banner and Retry CTA instead of silently reverting to Download, and replaced misleading `"Na disku"` text on uninstalled region cards with `"Stiahnutie: X (po rozbalení Y)"`.
- **Stale active region fallback & Home download progress (`DefaultSearchRepository`, `SpojApplication`, `HomeSearchScreen`, `SpojAppShell`):** fell back to any installed region when `user_preferences.activeRegionId` is stale, cleared stale `activeRegionId` during startup reconciliation, activated regions on both `Updated` and `UpToDate` outcomes, and added a live download progress card on Home while a first region is downloading.

### Added
- **3D Pixel 11 Pro screenshot gallery (`docs/screenshots/01-spojenie.png` – `06-schemy.png`), `README.md` & GitHub Pages website (`docs/index.html`, `.github/workflows/pages.yml`):** generated 6 angled 3D Pixel 11 Pro mockups (`1080×1920` PNG) for Google Play Store, embedded a 3×2 showcase gallery in `README.md`, and added an interactive click-to-zoom screenshot gallery to `https://sompansveta.github.io/spojka/`.

## [0.33.1] - 2027-01-02

### Fixed
- **Google Play Billing Library 8.0.0 (`play` flavor):** upgraded `com.android.billingclient:billing-ktx` from `7.1.1` to `8.0.0` (required by Google Play Console for new releases), migrated `queryProductDetailsAsync` to `QueryProductDetailsResult.productDetailsList`, enabled `enableAutoServiceReconnection()`, and bumped `versionCode` to `104`.

### Added
- **Spojka GitHub Pages website & legal pages (`docs/index.html`, `docs/privacy.html`, `docs/terms.html`, `docs/favicon.svg`, `docs/robots.txt`, `docs/sitemap.xml`, `.github/workflows/pages.yml`):** published multilingual (SK / CS / EN) Nordic Cobalt landing page, Privacy Policy, and Terms of Service at `https://sompansveta.github.io/spojka/` (repository renamed from `SomPanSveta/spojka-android` to `SomPanSveta/spojka`).
- **Multilingual Privacy Policy (`docs/PRIVACY_POLICY.md`):** added SK, CS, and EN privacy policy for Google Play Console compliance covering on-device storage, optional location/notification permissions, public open-data feeds, Google Play Billing, and non-government disclaimer.

## [0.33.0] - 2027-01-01

### Added
- **1-tap Light/Dark basemap toggle on Map (`MapThemePreference`, `TransitMapOverlays`, `TransitMapScreen`, `SpojAppShell`):** added a circular sun/moon `SmallFloatingActionButton` directly above the Home button in the bottom-right map controls stack. Persists the override (`AUTO` / `LIGHT` / `DARK`) via `SharedPreferences` (automatically returning to `AUTO` when toggled back to match the app theme) and keeps status-bar icon contrast synced with the active map brightness.
- **Unit test:** added `MapThemePreference` parse, resolution, and toggle assertions in `TransitBaseMapStylerTest.kt`.

## [0.32.0] - 2027-01-01

### Added
- **Dark basemap for Dark / AMOLED themes (`TransitBaseMapStyler`, `MapLibreHost`, `MapLibreLayers`, `SpojAppShell`):** added a Nordic Midnight Dark style post-processor (`isDarkTheme` parameter on `resolveTuning`/`applyToStyle`) recoloring background, water, parks, landuse, buildings, roads, rails, and labels while keeping Spojka custom layers untouched. Wired `isDarkTheme = isDarkAppTheme` into `TransitMapScreen`, matched status bar icon contrast (`useLightStatusBarIcons = !isDarkAppTheme`), and aligned custom route/stop layer strokes and halos with Nordic Cobalt (`#1D4ED8` / `#60A5FA` / `#0B1120`).
- **Departures board polish (`DeparturesScreen` / `DeparturesViewModel`):** added trailing clear `×` button and empty-search message on the stop switcher, custom date/time browsing (`setCustomDateTime`, `shiftBoardTimeMinutes` with midnight rollover, `resetToNow`, `DeparturesDateTimeDialog`) that skips live GPS delay overlay and live countdown animation while viewing future schedules, and 1-tap stop actions (*Mapa*, *Odtiaľto*, *Sem*) wired in `SpojAppShell`.
- **Unit tests:** added dark-theme styler assertions in `TransitBaseMapStylerTest.kt` and custom date-time / midnight rollover / live-delay-skip assertions in `DeparturesViewModelTest.kt`.

### Changed
- **Nordic Cobalt Glance widgets (`NextDeparturesWidget`, `QuickHomeWidget`):** updated light/dark Glance color schemes and early-delay pill tint from legacy `#0B57D0` / `#006A60` to match the app's Nordic Cobalt palette (`#1D4ED8` / `#0369A1` / `#0B1120` / `#131C31`).

## [0.31.0] - 2027-01-01

### Added
- **Cross-region stop search (`PlaceSearchViewModel` / `HomeSearchViewModel`):** when the active region has no clear stop match (zero matches or short prefix-only collisions), `PlaceSearchViewModel` searches other installed timetable packs (prioritizing packs overlapping the active region center, such as nationwide rail/bus) and surfaces results under *„Nájdené v iných poriadkoch“* in both `InlinePlaceSuggestionsPanel` and `PlaceSearchSheet`.
- **Smart region switch & endpoint adaptation (`HomeSearchViewModel.selectCrossRegionPlace`):** tapping a cross-region stop switches the active region, snaps an in-bbox opposite endpoint to the nearest stop in the target pack (e.g., snapping a Brno MHD origin to `Brno hl.n.` when switching to *ČR – vlaky*), clears an out-of-bbox opposite endpoint, and immediately launches the search when both endpoints are ready. Also supports cross-region shortcut assignment (*Domov* / *Práca*).
- **Repository helper:** added defaulted `SearchRepository.getInstalledRegionIds()` backed by `observeInstalledRegionIds()`.
- **Unit tests:** added cross-region ranking/fallback test and smart region-switch endpoint-adaptation tests in `SearchViewModelsTest.kt`.

## [0.30.0] - 2027-01-01

### Added
- **Results quick controls (`ConnectionResultsScreen` / `ConnectionResultsViewModel`):** added a 1-tap *Otočiť smer* (reverse `B → A`) icon button in the top bar, plus a horizontal quick-controls bar with an interactive *Odchod / Príchod* date-time chip (reusing `DateTimePickerDialog`), a `+30 min` chip (`shiftQueryTimeByMinutes`), and a *Len priame* toggle (`toggleDirectOnly`, preserving the previous non-direct `maxTransfers` value) with a *Zobraziť aj s prestupmi* empty-state CTA.
- **Bulk timetable updates & storage summary (`RegionsScreen` / `RegionsViewModel`):** added a summary card showing installed pack count, total disk usage, and update/expiry status, paired with a sequential *Aktualizovať všetko* action (`requestUpdateAll` respecting metered cellular confirmation for single or multiple packs) and wired in both `RegionsAndSettingsScreen` and `MoreHubScreen`. Added a *Dostupná aktualizácia* badge and upgraded *Aktualizovať* to `FilledTonalButton` on outdated `RegionCard`s.
- **Metro (`RouteType.SUBWAY`) filter:** added `RouteType.SUBWAY` to `HomeSearchViewModel.SELECTABLE_ROUTE_TYPES` and `SearchParametersBottomSheet`.
- **Unit tests:** updated `toggleRouteType` assertions for `SUBWAY` and added `ConnectionResultsViewModel` quick-controls test in `SearchViewModelsTest.kt`; added storage summary & bulk-update test in `RegionsViewModelTest.kt`.

### Changed
- **Scrollable Search Parameters sheet (`HomeSearchDialogs.kt`):** added `verticalScroll` and `navigationBarsPadding` to `SearchParametersBottomSheet` plus vertical spacing for wrapped mode and walk-speed chip rows so smaller screens never clip controls.

### Fixed
- **Propagated updated query date/region to `ConnectionDetailScreen`:** `HomeSearchScreen` now passes `resultsState.query ?: activeQuery` into `ConnectionDetailScreen` so date changes made directly on the results screen (including midnight rollovers from `+30 min`) are respected in the detail view.

## [0.29.0] - 2027-01-01

### Added
- **System `BackHandler` support in Departures & Map:** added back-button handling in `LineBrowserAndTimetableHost` (steps back from stop timetable to route detail and line list; added `androidx.activity.compose` dependency to `:feature:departures`) and in `TransitMapScreen` (collapses an expanded bottom sheet or dismisses the active sheet when search is closed).
- **Line search, empty CTA & next-departure auto-scroll:** added diacritics-insensitive line search (`searchQuery`, `updateSearchQuery`, `filterRoutes` matching `shortName`/`longName` and resetting on region reload) and empty-region CTA (`onOpenRegions`) in `LineBrowserScreen`, plus `rememberLazyListState` auto-scroll to the upcoming departure in `StopPoleTimetableScreen`.
- **Departure reminders in `ConnectionDetailScreen`:** wired `DepartureReminderCard` (5 / 10 min before departure via `DepartureReminderScheduler.schedule`/`cancel`) above the trip-companion CTA with feedback text and contextual `POST_NOTIFICATIONS` permission request on API 33+.
- **Search history management & *Viac* status card:** added single-entry deletion (`SearchHistoryDao.deleteById`) and *Vymazať* clear-all action on `HomeSearchScreen` (plus `deletePinnedShortcut`, `deleteSearchHistoryEntry`, `clearSearchHistory` on `SearchRepository` / `HomeSearchViewModel`), and added `overview_status_card` at the top of *Viac → Prehľad* in `SpojAppShell` showing the active region, installed pack count, and shortcuts to *Regióny* and *Schémy*.
- **Unit tests:** added `LineTimetableViewModel` route-filtering/region-reset test in `DeparturesViewModelTest.kt` and GPS shortcut / shortcut removal / history delete-and-clear test in `SearchViewModelsTest.kt`.

### Changed
- **Polished `PlaceSearchSheet` for *Domov* / *Práca*:** added `FocusRequester` auto-focus, trailing clear `×` button, 1-tap GPS *"Použiť aktuálnu polohu"* option for all targets, and *"Odstrániť skratku"* (`canRemoveShortcut` / `onRemoveShortcut`).
- **Polished `OfflineSchemasScreen`:** auto-collapses the info strip when zoomed in (`zoom <= 1.05f` with `AnimatedVisibility`) and transitions to a dedicated neutral `PdfSchemaUiState.Deleted` state after deleting an offline PDF instead of displaying a red error state.

### Fixed
- **Accurate empty search-suggestion copy:** replaced the misleading `picker_empty` prompt with `picker_no_results` in `InlinePlaceSuggestionsPanel` and `PlaceSearchSheet` when a query of 2+ characters returns zero matches.

## [0.28.0] - 2027-01-01

### Added
- **Active region quick-switcher chip (`ActiveRegionSwitcherBar`):** added a compact pill selector on both `HomeSearchScreen` and `DeparturesScreen` showing the active timetable pack and opening a bottom sheet to switch installed regions or jump to the Region Manager.
- **Nearby stops GPS permission CTA:** when location permission is denied, `HomeSearchScreen` now shows a clean card with a *"Povoliť polohu"* button; when granted with no stops found yet, it shows an accurate waiting message.

### Changed
- **Deferred notification permission (`POST_NOTIFICATIONS`):** kept location permission at startup in `MainActivity`, while deferring `POST_NOTIFICATIONS` until the user starts live trip tracking (*"Idem týmto spojom"* in `ConnectionDetailScreen`) or saves an enabled Commute Watch (`CommuteWatchDialog`).
- **Auto-expanded stop search & empty CTA in `DeparturesScreen`:** opens the stop search input automatically when no stop is selected yet, and adds a *"Vybrať cestovný poriadok"* button to the empty no-region state.
- **Map *"Zastávky"* chip visibility:** moved the *Zastávky* layer toggle right after *Všetky* in `MapFilterChipStrip` so it is immediately visible without horizontal scrolling.
- **Polished *"Viac"* hub:** displays human-readable localized region names instead of raw IDs under Favorites, hides the redundant back arrow in embedded `OfflineSchemasScreen`, and gates the GitHub app-update section behind `BuildConfig.ENABLE_SELF_UPDATE`.
- **Removed modal exit confirmation dialog:** pressing Back on the home tab now delegates cleanly to Android's native Back / exit behavior.

### Fixed
- **Deduplicated empty-region state & refreshed outdated copy:** removed the duplicate `EmptyStateCard` below `NoInstalledRegionCard` on `HomeSearchScreen` and replaced the outdated *"Brno alebo Trenčín"* text in SK/CS strings.
- **Localized routing & schema errors:** added `ResultsEmptyReason` on `ConnectionResultsUiState` (`NO_ROUTE`, `SAME_STOP`, `REGION_NOT_INSTALLED`, `GENERIC_ERROR`) with SK/CS messages (covered by `SearchViewModelsTest`), and replaced the hardcoded `"Download failed"` fallback in `OfflineSchemasScreen`.

## [0.27.10] - 2027-01-01

### Changed
- **Reordered Brno transit schemas (`TransitSchemasCatalog`):** moved **Brno Denné** (`brnoDay`) before **Brno Nočné** (`brnoNight`) in `allSchemas`, matching Bratislava's day-before-night order and making the daytime map the default schema for `cz_brno_jmk`.

## [0.27.9] - 2027-01-01

### Changed
- **Split the top 5 largest Kotlin source files into focused sibling files in the same packages (pure structural refactor, zero behavior or API changes):**
  - `LocalRaptorRoutingEngine.kt` (2,080 → 219 lines) → extracted `RaptorAccessAndItinerary.kt` (583), `RaptorForwardSearch.kt` (650), and `RaptorReverseSearch.kt` (646).
  - `HomeSearchScreen.kt` (1,626 → 767 lines) → extracted `HomeSearchPanelCard.kt` (791) and `HomeBannersAndLocation.kt` (328).
  - `TransitMapScreen.kt` (1,608 → 642 lines) → extracted `TransitMapOverlays.kt` (770) and `TransitMapSheetAndLocation.kt` (261).
  - `MapLibreHost.kt` (1,534 → 766 lines) → extracted `TransitBaseMapStyler.kt` (350) and `MapLibreLayers.kt` (435).
  - `TransitLegCarousel.kt` (1,407 → 275 lines) → extracted `TransitLegCardBody.kt` (665) and `TransitLegTimelineComponents.kt` (526).

## [0.27.8] - 2027-01-01

### Changed
- **Android lint warnings cleaned up (46 → 33; the rest are dependency-version hints and the AGP/target-API notices):**
  - `UseKtx`: `SharedPreferences.edit { … }` in `AppUpdatePreferences` / `EntitlementPreferences` and `String.toUri()` in `AppUpdateCheckWorker` / `AppUpdateDialog` (9 → 0).
  - `IntentFilterUniqueDataAttributes`: `spojka://` deep-link filter now declares one `scheme` plus the `departures` / `route` / `update` hosts (same matching behavior, 3 → 0).
  - `ObsoleteSdkInt`: removed the `SDK_INT >= O` notification-channel guard (minSdk is 26) (2 → 1). The remaining hit is the `mipmap-anydpi-v26` folder name, which must stay: AAPT2 does not resolve adaptive-icon resources from an unqualified `mipmap-anydpi`.

## [0.27.7] - 2027-01-01

### Fixed
- **Found by running the app on an Android 37 emulator (fresh install, GPS fix in Brno):**
  - **SK | CZ switch vanished right after choosing CZ/SK:** `isSystemLocaleSkOrCs()` read `Resources.getSystem()`, which on Android 13+ reflects the per-app locale, so the switch was hidden as soon as the user picked Czech/Slovak and could not be reverted. It now reads `LocaleManager.systemLocales` (real OS language).
  - **Grey frame around the GPS-detected region card (and the active card in the region manager):** the translucent container let the card shadow show through. Containers are now opaque (`compositeOver(surface)`) with no elevation.
  - **Home screen flashing before the first-launch picker:** a neutral background is shown until installed regions are loaded from Room.

## [0.27.6] - 2027-01-01

### Changed
- **Removed all 35 non-null assertions (`!!`) from production sources (pure hardening, no behavior change):**
  - Added `associateByTripId()` and `liveGpsDelaysByTripId()` null-safe helpers in `core:model` (`VehiclePositionExt.kt`, covered by `VehiclePositionExtTest`) replacing 11 repeated `filter { … }.associate { it.tripId!! … }` patterns in `DeparturesLogic`, `ConnectionResultsViewModel`, `HomeSearchViewModel`, `CommuteWatchWorker`, and `WidgetDataLoader`.
  - Replaced UI/tile/widget assertions with local `val` smart-casts or `orEmpty()` (`DelayBadge`, `DeparturesScreen`, `LineTimetableScreens`, `TripTimelineSheet`, `HomeSearchScreen`, `QuickCommuteTileService`, `WidgetDataLoader`) and turned the RAPTOR invariants in `LocalRaptorRoutingEngine` into `checkNotNull(...) { message }` with descriptive errors.

## [0.27.5] - 2027-01-01

### Fixed
- **Code-review fixes (`SpojAppShell`, `AndroidManifest`, `SpojApplication`, `LocaleHelper`, `MainActivity`):**
  - **`AbstractMethodError` risk on Android 8–10:** the first-launch `requestSingleUpdate` `LocationListener` only overrode `onLocationChanged`; `onStatusChanged` / `onProviderEnabled` / `onProviderDisabled` are abstract before API 30 and are now implemented (like every other listener in the app).
  - **Auto Backup quota failure:** `allowBackup="true"` had no rules, so hundreds of MB of downloaded timetable databases (`filesDir/regions/`) and PDF schemas would be included in (and break) the 25 MB Google backup. Added `data_extraction_rules.xml` + `backup_rules.xml` excluding `regions/` and `offline_schemas/`.
  - **Stale "installed" regions after backup restore / device transfer:** on startup, installed-region rows whose database file no longer exists are removed so the region shows as downloadable again instead of an unusable "installed" region.
  - **SK/CZ language switch did nothing on Android 8–12:** `LocaleManager` only exists on Android 13+. The language is now persisted in SharedPreferences, applied via `MainActivity.attachBaseContext` and the Activity is recreated once (idempotent, no loop).

## [0.27.4] - 2027-01-01

### Changed
- **GPS-First + System-Language Country Ordering & Conditional Language Switch (`OnboardingRegionPicker`, `RegionSearchFilter`, `LocaleHelper`, `SpojAppShell`):**
  - Ordered first-launch timetable cards with the GPS-detected region first, followed immediately by all Czech (`cs`) or all Slovak (`sk`) regions matching the device/app language.
  - Shown the top-right `SK | CZ` language switch on `OnboardingRegionPicker` only when the OS system language is neither Slovak nor Czech (`!LocaleHelper.isSystemLocaleSkOrCs()`).

## [0.27.3] - 2027-01-01

### Added
- **Automatic First-Launch GPS Region Detection (`SpojAppShell`):**
  - Automatically reads the user's location on first launch and immediately upon `ON_RESUME` after granting location permission in Android's startup dialog, pinning the matching city/region timetable pack to the very top of `OnboardingRegionPicker` with the *„Váš región (GPS)“* badge.
  - Added a cold-GPS fallback (`LocationManager.getCurrentLocation` on API 30+ / `requestSingleUpdate` on API 26–29, preferring fast indoor `NETWORK_PROVIDER` before `GPS_PROVIDER`) whenever `getLastKnownLocation()` is empty.

## [0.27.2] - 2027-01-01

### Fixed
- **Fix Infinite Activity Recreation Flashing Loop When Switching Language (`MainActivity`, `LocaleHelper`):**
  - Prevented `MainActivity`'s `LaunchedEffect` from calling `LocaleHelper.applyLanguage()` with the transient default `AppSettings(appLanguage = "system")` before Room emits the persisted language (`"cs"` / `"sk"`), which caused an endless `system ↔ cs` `recreate()` flashing loop on Android 13+.
  - Added an idempotency guard in `LocaleHelper.applyLanguage()` so `LocaleManager.applicationLocales` is only written when the desired language tags actually differ from the currently active ones.

## [0.27.1] - 2027-01-01

### Changed
- **Slovak MHD Coverage Metadata & Search Aliases (`RegionRegistry`, `RegionSearchMatcher`):**
  - Updated localized `name` and `description` (`cs`/`sk`/`en`) in `RegionRegistry.kt` to reflect the 5 newly integrated Slovak urban transit networks: `sk_nitra_nsk` (MHD Nitra / Transdev Slovensko), `sk_banska_bystrica_bbsk` (MHD Banská Bystrica / DPMBB + SAD Zvolen), `sk_trnava_ttsk` (MHD Trnava / ARRIVA Trnava), `sk_zilina_zsk` (MHD Martin / Vrútky / DPMM), and `sk_presov_psk` (MHD Poprad / SAD Poprad alongside MHD Prešov / DPMP).
  - Updated `ALIASES_BY_REGION_ID` in `RegionSearchFilter.kt` so searches for `"mhd nitra"`, `"transdev"`, `"mhd banska bystrica"`, `"dpmbb"`, `"mhd trnava"`, `"mhd martin"`, `"vrutky"`, `"dpmm"`, and `"mhd poprad"` surface their respective regions.
  - Added unit tests in `RegionRegistryAndExpiryTest.kt` and `RegionSearchFilterTest.kt` (all 29 `:data:gtfs` + `:feature:regions` unit tests passing).

## [0.27.0] - 2027-01-01

### Added
- **First-Launch Onboarding & Empty-State Polish (`OnboardingRegionPicker`, `SpojAppShell`, `HomeSearchScreen`):**
  - **1-Tap GPS Auto-Detect on First Launch:** Added a *„Nájsť podľa mojej polohy“ / „Najít podle mé polohy“* button directly in `OnboardingRegionPicker` wired to runtime location permission + `LocationManager` in `SpojAppShell`, immediately pinning the user's detected local region at the top.
  - **Multi-Region Download Before Entering App:** Latched onboarding state in `SpojAppShell` so downloading the first timetable pack no longer auto-dismisses onboarding; users can download multiple regions (e.g. city + national rail) and tap **„Pokračovať do aplikácie (N)“** when ready.
  - **Quick `SK | CZ` Language Switch:** Added a compact language pill in the top-right corner of the welcome screen for instant Slovak/Czech selection on English-locale devices.
  - **Clearer Value Proposition & Jargon-Free Cards:** Replaced verbose technical chip rows on onboarding cards with a concise 1-line value proposition (*Offline · Živé meškania · Bez reklám*), example city placeholder (*Brno, Ostrava, Plzeň, Trenčín, Poprad, vlaky…*), and a clean live-GPS + size metadata line.
  - **Skipped-Onboarding Empty-State Card (`HomeSearchScreen`):** Added a clear *„Nemáte stiahnutý žiadny cestovný poriadok“* callout card with a 1-tap *„Vybrať cestovný poriadok“* button whenever the user enters the Home screen with 0 regions installed.

## [0.26.0] - 2027-01-01

### Added
- **Searchable First-Launch Timetable Picker & Upgraded Region Manager (`RegionSearchFilter.kt`, `OnboardingRegionPicker.kt`, `RegionsScreen.kt`):**
  - Added a diacritics-insensitive search bar (`RegionSearchMatcher`) with a comprehensive CZ/SK city, region, and carrier alias dictionary (e.g. searching *Ostrava*, *Plzeň*, *Poprad*, *Tatry*, *Prievidza*, *Zvolen*, *Vojka*, or *vlaky* immediately surfaces the right timetable pack).
  - Added horizontal country & capability filter chips (`Všetky`, `Stiahnuté`, `Česko`, `Slovensko`, `Živá GPS`) and an empty-search state with 1-tap filter reset to both the first-launch `OnboardingRegionPicker` and the `RegionsScreen` manager.
  - Upgraded `OnboardingRegionPicker` so once a user downloads their first timetable pack, the bottom CTA promotes to a primary **„Pokračovať do aplikácie“** button; grouped `RegionsScreen` into **Stiahnuté poriadky** at the top and **Ďalšie dostupné poriadky** below.
  - Added full SK/CS localization and unit tests (`RegionSearchFilterTest`).

## [0.25.2] - 2027-01-01

### Fixed
- **RegionsViewModelTest (`feature:regions`):** Updated expected `enabledRegions.size` from `10` to `16` to match the expanded CZ/SK `RegionRegistry`, unblocking the `Android CI & APK Release` workflow.

## [0.25.1] - 2027-01-01

### Fixed
- **CI Release APK Split (`android-ci.yml`):** Separated `assembleGithubRelease` and `bundlePlayRelease` into distinct `./gradlew` invocations so `isBundleTask` no longer disables ABI splits for the `github` flavor APK (`app-github-arm64-v8a-release.apk`). Also added `testPlayDebugUnitTest` to CI.

## [0.25.0] - 2027-01-01

### Added
- **Complete CZ & SK Timetable Coverage (10 → 16 Regions in `RegionRegistry`, `FareEstimateEngine`):**
  - **Czech Republic (+3 standalone GTFS networks missing from filtered CIS JŘ):**
    - **Zlínský kraj (IDZK + MHD Zlín-Otrokovice / DSZO)** (`cz_zlin_idzk`) including **live official GTFS-RT** vehicle positions, trip updates, and service alerts (`datahub.idzk.cz/gtfs-rt/`).
    - **Plzeň MHD (PMDP)** (`cz_plzen_pmdp`) — trams, trolleybuses, and buses.
    - **Olomouc MHD (DPMO)** (`cz_olomouc_dpmo`) — trams and buses with full route shapes.
  - **Slovakia (+3 missing Kraje — now covering all 8 Slovak Kraje + expanded sub-feeds):**
    - **Banskobystrický kraj (IDS BBSK — SAD Zvolen / SAD Lučenec)** (`sk_banska_bystrica_bbsk`).
    - **Nitriansky kraj (ARRIVA Nitra / ARRIVA Nové Zámky)** (`sk_nitra_nsk`).
    - **Trnavský kraj (ARRIVA Trnava / SAD Dunajská Streda + Kompa Vojka–Kyselica)** (`sk_trnava_ttsk`).
    - Expanded `sk_trencin_tsk` (+ SAD Prievidza / Horná Nitra), `sk_presov_psk` (+ SAD Poprad / Vysoké Tatry & SAD Humenné), and `sk_bratislava_idsbk` (+ Slovak Lines Express).
  - Added tariff estimates for all 6 new regions in `FareEstimateEngine` and expanded `RegionRegistryAndExpiryTest` to verify all 16 regions, live GTFS-RT wiring, and GPS coordinate matching.

## [0.24.0] - 2027-01-01

### Added
- **Google Play Distribution Flavor (`play`) & Live Google Play Billing (`GooglePlayBillingGateway`):**
  - Split `:app` into `github` (slim APK with GitHub auto-updater, zero Play Services) and `play` (Google Play `.aab` with `REQUEST_INSTALL_PACKAGES` stripped, self-updater disabled, and **Google Play Billing Library 7.1.1** enabled).
  - Implemented `GooglePlayBillingGateway` supporting live Play Store price queries, `spojka_plus_yearly` subscription (`1,99 € / 49 Kč`), `spojka_plus_lifetime` one-time unlock (`6,99 € / 169 Kč`), `spojka_supporter_coffee` tip (`2,99 € / 69 Kč`), automatic purchase acknowledgment/consumption, and startup purchase restoration.
  - Updated GitHub Actions CI (`android-ci.yml`) to build and upload BOTH the `github` release APK and the signed Google Play `app-play-release.aab` artifact on every build.

## [0.23.1] - 2027-01-01

### Changed
- **Update Prepared Freemium Pricing Catalog (`SpojkaPlusModels`, `BillingGateway`, `SpojkaPlusController`):**
  - Updated hidden pre-launch Spojka+ catalog to localized EUR/CZK tiers: Annual `1,99 € / 49 Kč`, Lifetime `6,99 € / 169 Kč`, and Supporter Coffee `2,99 € / 69 Kč` (UI remains hidden behind `uiEnabled = false`).

## [0.23.0] - 2027-01-01

### Added
- **1-Tap „Domov odtiaľto“ Directly From the Map (`TransitMapScreen`, `MapBottomSheets`, `HomeSearchViewModel`, `SpojAppShell`):**
  - Added a quick **Domov** (`Icons.Rounded.Home`) action button directly inside `StopDetailBottomSheet` alongside *Odtiaľto / Sem* whenever a Home shortcut is configured — 1 tap immediately searches connections from the tapped stop to Home.
  - Added a floating quick **Domov** mini-FAB on the map right-hand action stack to immediately launch a connection search home from the user's current GPS position.

## [0.22.0] - 2027-01-01

### Added
- **Play Store Readiness & Nordic Cobalt Brand Identity (`ic_launcher`, `themes.xml`, `build.gradle.kts`, `proguard-rules.pro`):**
  - Updated the Adaptive Launcher Icon (`ic_launcher_background` + `ic_launcher_foreground`) to the **Nordic Cobalt** palette (`#1E3A8A` → `#1D4ED8` → `#0369A1` with crisp white/sky-blue transit ribbon).
  - Added native Android 12+ Light & Dark Splash Screens (`values-v31/themes.xml`, `values-night-v31/themes.xml`) and matching window backgrounds (`#F3F6FB` / `#0B1120`) for zero cold-start flash.
  - Configured Google Play App Bundle (`.aab`) support (`bundle { abi / density / language }` + automatic `splits.abi` guard so both `assembleRelease` slim APKs and `bundleRelease` `.aab` build cleanly).
  - Hardened R8/ProGuard keep rules for `AppUpdateCheckWorker`, `RegionAutoUpdateWorker`, `QuickCommuteTileService`, and `dev.spojka.transit.billing.**`.

## [0.21.3] - 2027-01-01

### Improved
- **Silky-Smooth Map Camera & Vehicle Transitions (`MapLibreHost`, `VehicleMotionAnimator`, `TransitMapScreen`):**
  - Switched all interactive camera moves (GPS recenter, stop/vehicle focus, sheet padding adjustment, and live vehicle follow) to `map.easeCamera(...)` for fluid ease-out motion without abrupt jumps.
  - Enabled fast ~30 FPS (`33 ms`) smooth vehicle bubble gliding (`480 ms` on Map tab open / `750 ms` on live ticks) across all city & street zoom levels (`zoom >= 11.0`) with a guaranteed final exact GPS frame on completion.

## [0.21.2] - 2027-01-01

### Fixed
- **Instant Vehicle Bubble Positioning on Map Open & Fast GPS Updates (`VehicleMotionAnimator`, `MapLibreHost`):**
  - Added `snapImmediately` mode to `VehicleMotionAnimator.submitPoll()` so returning to the **Mapa** tab and zoomed-out camera views (`zoom < 14.0`) snap vehicle bubbles straight to their latest live GPS coordinates on frame 1 instead of lingering at stale positions or crawling over 5.5 seconds.
  - Shortened street-level glide duration from `5.5 s` to `0.9 s` for snappy, accurate live tracking.

## [0.21.1] - 2027-01-01

### Improved
- **Always Force-Refresh Live Transit Data on Map Tab Click (`MapViewModel`, `MapRepository`, `TransitMapScreen`):**
  - Every tap on the **Mapa** tab now clears any short in-memory GTFS-RT cache (`clearRealtimeCache`) and immediately fetches fresh live vehicle positions, delays, alerts, and open stop departures.
  - Parallelized alerts/elevators/bikeshare loading in `setMapActive()` and `refreshVehiclesOnce()` so live vehicle positions never wait behind alert HTTP requests.

## [0.21.0] - 2026-12-31

### Performance
- **Instant Map Loading & Warm MapView Reuse (`MapStyleCache`, `MapLibreHost`, `TransitMapScreen`, `SpojApplication`, `SpojAppShell`):**
  - Added 24-hour disk cache (`MapStyleCache`) for the OpenFreeMap Liberty vector style JSON (`Style.Builder().fromJson(...)`) + silent background prefetch and `MapLibre.getInstance()` warmup on app startup so the first map open skips style network latency.
  - Switched `MapView` to `TextureView` mode (`textureMode(true)`) and kept `TransitMapScreen` warm & paused (`View.GONE`, `onPause()`/`onStop()`, GPS & vehicle polling suspended) across tab switches so reopening the **Mapa** tab renders instantaneously on frame 1 with zero bleed-through or idle battery drain.

## [0.20.2] - 2026-12-31

### Fixed
- **Instant Map Tab Exit Without Bleed-Through (`SpojAppShell`):**
  - Switched `AnimatedContent` transitions involving `SpojRootTab.MAP` to `EnterTransition.None togetherWith ExitTransition.None` and gave root tab content an opaque `MaterialTheme.colorScheme.background` fill so MapLibre's `SurfaceView` is disposed immediately on tab switch without lingering behind the incoming screen.

## [0.20.1] - 2026-12-31

### Changed
- **Remove Dynamic Color Toggle from Settings (`RegionsScreen`, `MainActivity`):**
  - Removed the *Dynamické farby* switch from the Settings menu and locked `SpojTheme` to `dynamicColor = false` so Spojka consistently renders its **Nordic Cobalt** palette on all devices (including upgraded installations).

## [0.20.0] - 2026-12-31

### Changed
- **Nordic Cobalt Brand Palette (`SpojTheme`, `AppMetaEntities`):**
  - Applied the **Nordic Cobalt** Material 3 palette across Light (`#2563EB` primary, `#0EA5E9` sky accent, `#F3F6FB` canvas), Dark (`#3B82F6`, `#38BDF8`, `#0B1120`), and AMOLED (`#000000` with deep cobalt-slate `#0F1626` cards) modes.
  - Set `dynamicColor = false` by default so monochrome Android wallpapers do not wash out Spojka's brand palette (still opt-in via Settings → *Dynamické farby*).
- **Home Screen Visual Polish (`HomeSearchScreen`, `HomeSearchComponents`, `NearbyDeparturesRadar`):**
  - Tinted the inactive **Hľadať spojenie** CTA with soft Nordic Cobalt (`primaryContainer`) instead of flat gray.
  - Distinct cobalt (`Domov`) and sky-blue (`Práca`) icon badges plus compact `o X min (Ym)` preview strings that never clip.
  - Full-width horizontal layout in **Radar najbližších liniek** when only 1 imminent departure is available (e.g. night lines).

## [0.19.1] - 2026-12-31

### Changed
- **Hide Spojka+ UI Entry Points Until Launch (`SpojkaPlusController`, `SpojAppShell`, `SpojKoinModules`):**
  - Gated `SpojkaPlusEntryCard` and `SpojkaPlusDialog` behind `uiEnabled = false` so no Spojka+ mentions or banners appear anywhere in the app UI while keeping the entire billing/entitlement architecture intact in code for future activation.

## [0.19.0] - 2026-12-31

### Added
- **0-Click Nearby Departures Radar on Home (`NearbyDeparturesRadar`, `NearbyRadarBuilder`):**
  - Added a compact horizontal **„Radar najbližších liniek“** strip directly below Home/Work shortcuts on the Home screen showing the 6 soonest deduplicated departures around the user's GPS position with live pulsing indicators, delay badges, distance, and 1-tap jump to the stop's departure board.
- **IDS Fare & Zone Estimation (`FareEstimateEngine`) & Contextual 1-Tap Ticket CTA (`ConnectionResultsScreen`, `ConnectionDetailScreen`, `SmsTicketSheet`):**
  - Added `FareEstimateEngine` covering IDS JMK (Brno 100+101 & regional zones), PID (Praha P+0+B), IDS BK (Bratislava), MHD/SAD Trenčín, DPMK Košice, DPMŽ Žilina, DPMP Prešov, ČD/OneTicket, and ZSSK.
  - Displays compact fare & zone pills on connection result cards, shows the estimated price directly on the 1-tap ticket/carrier button in `ConnectionDetailScreen`, and adds a fare summary header inside `SmsTicketSheet` alongside SMS tickets and official carrier app launchers.
- **Mid-Journey Transfer Rescue (`TransferRescueResolver`, `ConnectionResultsViewModel`, `ConnectionDetailScreen`):**
  - When a delayed leg makes a transfer tight or missed, the 1-tap rescue CTA (**„Náhradný spoj z <zastávka>“**) now re-routes directly from that disrupted transfer stop at the delayed arrival time toward the final destination.
- **Rail Track Labels & Train Category Badges (`TrainCategoryHelper`, `TransitLegCarousel`, `ConnectionResultsScreen`):**
  - Detects CZ/SK rail categories (`Ex`, `R`, `EC`, `SC`, `IC`, `Os`, `Sp`, `Zr`, `REX`, `S1–S99`) and renders localized category chips plus dedicated **`Koľaj X` / `Kolej X`** track badges for `RouteType.RAIL` stops.

### Improved
- **Lock-Screen Live Trip Notification (`TripCompanionService`):**
  - Upgraded ongoing navigation notifications with `VISIBILITY_PUBLIC`, `BigTextStyle`, tap-to-open app `contentIntent`, live delay suffixes, and upcoming transfer previews (`• Prestup na <linka> za <X> min (Koľaj/Nást. Y)`).
- **Proactive Commute Watch Persistence (`SpojApplication`):**
  - Automatically re-syncs periodic WorkManager `CommuteWatchScheduler` on app startup whenever enabled commute watches exist in `app_meta.db`.

## [0.18.1] - 2026-12-31

### Fixed
- **Scrollable & Bounded Service Alerts in Map Bottom Sheets (`ServiceAlertBanner`, `MapBottomSheets`):**
  - Added `maxExpandedHeight` + internal `verticalScroll` support to `ServiceAlertBanner` and applied bounded heights (`160 dp` collapsed / `260 dp` expanded) in `VehicleDetailBottomSheet` and `StopDetailBottomSheet`.
  - Prevents long disruption notices (e.g. Brno holiday schedules) from clipping off-screen, crushing the `Zastávky na trase` / departures list below, or triggering accidental sheet dismissal when the user scrolls the alert text.

## [0.18.0] - 2026-12-31

### Added
- **Spojka+ Freemium & Voluntary Support Architecture (Pre-Launch Foundation):**
  - Added pure cross-module domain contract (`SpojkaPlusFeature`, `SpojkaPlusProduct`, `EntitlementTier`, `EntitlementSnapshot`, `EntitlementPolicy`, `EntitlementChecker`) in `:core:model` supporting Phase 1 (everything unlocked + `EARLY_SUPPORTER` tracking) and Phase 2 (14-day no-card soft trial, free core forever with 3-favorite limit, and optional Spojka+ yearly `2,49 €`, lifetime `7,99 €`, and coffee `2,99 €` product IDs).
  - Added `BillingGateway` abstraction with `PreLaunchBillingGateway` (zero Play Services dependency for sideloaded GitHub APKs, ready for drop-in Google Play Billing `billing-ktx`), `SharedPreferencesEntitlementPreferences`, `SpojkaPlusController`, and non-intrusive `SpojkaPlusEntryCard` + `SpojkaPlusDialog` in **Viac → Prehľad** (1:1 SK/CS localized).
  - Added unit tests (`EntitlementPolicyTest`, `SpojkaPlusControllerTest`).

## [0.17.1] - 2026-12-31

### Fixed
- **Hide Unverified / Synthetic Vehicle Numbers on Map (`MapBottomSheets`):**
  - Added `verifiedVehicleDisplayLabel()` so `VehicleDetailBottomSheet` only shows `Vozidlo #...` / `Vůz #...` when the vehicle comes from a live realtime GPS feed (`VehiclePositionSource.LIVE_GPS`) with a genuine fleet identifier (e.g. Brno `#36620`, Prague fleet numbers, ZSSK train labels).
  - Completely omits the vehicle label for timetable-estimated positions (`SCHEDULE_ESTIMATED`) and internal/synthetic IDs (`est_*`, `f0_MHD_TN_*`, UUIDs, or raw `tripId` values).

## [0.17.0] - 2026-12-31

### Added
- **Automatic In-App & Background GitHub Release Auto-Updater (`AppAutoUpdateController`, `AppUpdateDialog`, `AppUpdateCheckWorker`, `AppUpdatePreferences`):**
  - Silently checks GitHub Releases (`SomPanSveta/spojka-android/releases/latest`) on app startup with a 6-hour cooldown (respecting `ETag` and rate-limit fallback in `AppUpdateChecker`).
  - Displays a Material 3 update dialog (`vX.Y.Z → vA.B.C`) with cleaned release notes, live APK download progress bar (`ApkSelfUpdater`), direct system installer handoff (`launchApkInstaller` + unknown-sources permission hint), and **Aktualizovať / Neskôr / Preskočiť túto verziu** actions.
  - Schedules a 24-hour background WorkManager job (`AppUpdateCheckWorker`) posting a single localized SK/CS Android notification per new release that opens the in-app update dialog directly via `spojka://update`.

### Documentation
- Updated `README.md` and GitHub Wiki (`Home`, `Podporovane-Regiony-a-Zdroje-Dat`, `Architektura-a-Moduly`, `Instalacia-a-Aktualizacie`, `Vyvoj-a-Vydavanie`) to reflect `v0.16.2` (MHD Trenčín + SAD Trenčín, verified SMS ticket codes, Metrópoli UI, floating pill bottom bar, transit-first map, `app_meta.db` v6, FTS4, Quick Settings Tile, and removal of deprecated calendar/reminder items).

## [0.16.2] - 2026-12-31

### Added
- **MHD Trenčín (TD Transport) Integration (`RegionRegistry`, `transit-data-pipeline` `v0.5.0`):**
  - Integrated full municipal MHD Trenčín timetable & OpenStreetMap stop/street-shape GTFS package (`24` lines `1–25`, `P5–P7`, `A–F`, `N1–N3`, `90` active stops, `1,409` trips, `34,726` OSM shape points) merged alongside regional SAD Trenčín in `region_sk_trencin_tsk.db.gz` (`data-v1`).
- **Cross-Feed Co-Located Stop Complex Bridging (`LocalRaptorRoutingEngine`):**
  - When `includeWalkingTime` is disabled (default), `StopPlace` and `StationGroupPlace` now automatically bridge co-located equivalent stops across merged municipal + regional feeds within `250 m` (e.g. `"Trenčín, Legionárska"` ↔ `"Legionárska"`, `"Trenčín, aut. st."` ↔ `"Autobusová stanica"`) at `0 s` walk time, so selecting either regional or MHD stop entries finds all municipal and regional connections immediately.

## [0.16.1] - 2026-12-31

### Fixed
- **Localized Empty Connection State (`ConnectionResultsViewModel`):**
  - Cleared raw English routing-engine `NoRouteFound` reasons (`"No transit connection found matching your criteria"`) so the empty-results screen always displays the localized SK/CS guidance text.
- **Skip Unserved Ghost Stops on Address/GPS Searches (`LocalRaptorRoutingEngine`):**
  - Filtered `CoordinatePlace` access/egress stops to those with active service today (`stopToPatternOffsets[i + 1] > stopToPatternOffsets[i]`) and added a graceful 950 m fallback expansion when closer stops have zero trips (e.g. suburban/regional feeds).

## [0.16.0] - 2026-12-31

### Added
- **1-Tap Live Vehicle Map Tracking from Connection Detail (`TransitLegCarousel`, `ConnectionDetailScreen`, `HomeSearchScreen`, `SpojAppShell`, `MapViewModel`):**
  - Made `LiveVehicleCurrentStopPill` (*Vozidlo práve na: …*) clickable (`Role.Button`, haptic feedback, map icon + chevron cue, plus `TrackLiveVehicleOnMapPill` fallback for active live legs) so a single tap jumps directly to `Mapa` tracking that exact live vehicle (`trackTripId`) with its route polyline and `VehicleDetailBottomSheet` (automatically clearing any incompatible active map filter).
- **Silent 25-Second Live Delay Auto-Refresh on Results & Connection Detail (`ConnectionResultsViewModel`, `ConnectionResultsScreen`, `ConnectionDetailScreen`):**
  - Added lifecycle-safe (`Lifecycle.State.STARTED`) 25-second silent periodic realtime refresh (`refreshRealtimeSilently()`) re-fetching live GPS vehicle delays and service alerts, stripping prior live offsets without double-counting, and updating `itineraries`, `selectedItinerary` (preserving user-swiped carousel legs), transfer-risk warnings, and `liveVehicleStopsByTripId` with zero loading flicker or scroll/pager jumps.
- **Automatic Cross-Region GPS Detection & Switching (`GpsRegionMatcher`, `HomeSearchViewModel`, `HomeSearchScreen`, `MapViewModel`):**
  - Added pure-Kotlin `GpsRegionMatcher` ranking installed and available `RegionDefinition`s by geographic specificity (city/regional packs always outranking `*_national*` packs, tie-broken by great-circle distance to `defaultCenterLat`/`defaultCenterLon`).
  - Automatically switches the active region across both `Spojenie` (`HomeLiveLocationObserver`) and `Mapa` when GPS leaves the current active region's `BoundingBox` into another installed region (e.g. Brno ↔ Trenčín), displaying a localized dismissible *Región prepnutý podľa polohy* banner (or a 1-tap *Dostupný región pre vašu polohu* install suggestion for uninstalled regions) while respecting manual region overrides.
- **Precomputed Offline OpenStreetMap Route Geometries (`shapes`) for Brno (`transit-data-pipeline` `v0.4.0` + `data-v1` CDN):**
  - Released `transit-data-pipeline` `v0.4.0` with automatic Overpass API transit route relation `shapes` enrichment (`enrich_osm_shapes: true` for feeds without official `shapes.txt`), rebuilding live `data-v1` `region_cz_brno_jmk.db.gz` with `775,894` offline `shapes` rows (`1,516` trimmed polylines across `269` routes / `46,063` trips — 100% of Brno trams & trolleybuses) so Brno route polylines render in **0 ms offline** on `Mapa`.
- **Glance Widget Live GTFS-RT Delay Pills, 1-Tap Refresh & Android Quick Settings Commute Tile (`NextDeparturesWidget`, `WidgetDataLoader`, `QuickCommuteTileService`):**
  - Added live `LIVE_GPS` delay overlay (`withTimeoutOrNull(2_500L)` with seamless offline schedule fallback) to `NextDeparturesWidget`, rendering high-contrast WCAG AA delay pills (`+X min` `#C62828` red, `-X min` `#1565C0` blue, `Načas`/`Včas` `#2E7D32` green) and immediate 1-tap `RefreshWidgetAction` header refresh.
  - Added `QuickCommuteTileService` (`BIND_QUICK_SETTINGS_TILE` / `QS_TILE`) powered by pure-JVM `QuickCommuteTileResolver` (400 m GPS proximity to *Domov*/*Práca* + morning `04:00–11:59` vs. afternoon/evening smart target selection, API 29+ localized `→ Práca` / `→ Domov` subtitle, and API 34+ `PendingIntent` `startActivityAndCollapse` launching `spojka://route/work` or `spojka://route/home`).

### Fixed
- **Edge-to-Edge Scroll-Under & Full Bottom Clearance Above `SpojFloatingPillBottomBar` (`SpojAppShell`, `HomeSearchScreen`, `ConnectionResultsScreen`, `ConnectionDetailScreen`, `DeparturesScreen`, `LineTimetableScreens`, `RegionsScreen`, `OfflineSchemasScreen`):**
  - Removed the hard bottom `innerPadding` clip in `SpojAppShell` so scrollable screens glide smoothly behind the translucent floating glass pill navigation bar, and added `108.dp + WindowInsets.navigationBars` bottom clearance across all tabs and sub-tabs (`Spojenie`, `Výsledky`, `Detail`, `Odchody`, `Prehľad`, `Schémy`, `Regióny`, `Nastavenia`) so bottom cards and CTAs (*Idem týmto spojom*, *Lístky a dopravca*, PDF zoom controls) always scroll completely clear above the pill.

## [0.15.0] - 2026-12-31

### Changed
- **Metrópoli Color-Coded Vertical Timeline Spine & Transfer Connector Nodes (`ConnectionDetailScreen`, `TransitLegCarousel`):**
  - Redesigned transit leg cards around a continuous `6.dp` line-colored vertical timeline spine (`TransportModeStyles` with automatic Light/Dark contrast lifting), pairing `15.sp` tabular (`tnum`) boarding/alighting times with `14.dp` surface-filled station rings, tonal platform micro-pills, expandable intermediate stops with embedded `6.dp` white/surface dots, and zero-border tonal carousel cards.
  - Replaced boxy bordered walk and transfer cards (including same-stop transfer banners) with sleek vertical dashed `Canvas` connector rows passing through `32.dp` circular walk and risk-aware transfer node badges (`SAFE`, `TIGHT`, `MISSED`).
  - Aligned the Connection Detail top departure countdown banner with Connection Results when leading walk legs are excluded (`safetyBufferSec = 0`, *Odchod o X min* / *Odchádza teraz*).
- **Asymmetric Departure — Centered Duration Pill — Arrival Result Cards (`ConnectionResultsScreen`):**
  - Redesigned `ItineraryResultCard` around a bold `22.sp` tabular Departure — horizontal dotted `Canvas` duration track with origin/destination end dots and a centered tonal duration pill — `22.sp` tabular Arrival hero layout, with 1-line boarding and destination stop subtitles directly underneath and borderless tonal transfer/zone pills.
- **Unified Zero-Border A→B Search Hero Card & Floating Swap Button (`HomeSearchScreen`, `HomeSearchComponents`):**
  - Combined *Odkiaľ* and *Kam* into a unified zero-border card featuring a left `Canvas` dotted origin-to-destination connector spine, stacked borderless inputs separated by a hairline divider, a floating circular `40.dp` Swap (`⇅`) button straddling the divider, borderless tonal time preset chips, and polished zero-border shortcut, favorite, and nearby stop cards.
- **3-Tier Tonal Surface Hierarchy Without Wireframe Borders (`SpojTheme`, `SpojComponents`, `DeparturesScreen`):**
  - Upgraded Light (`#F3F5F9` canvas → `#FFFFFF` primary cards → `#EEF1F6`/`#E5E9F0`/`#DCE1EA` nested containers), Dark (`#0E1116` → `#171B22` → `#1E232C`/`#262C37`/`#303744`), and AMOLED (`#000000` → `#12151B` → `#1A1E26`/`#232833`/`#2D3340`) themes across both static palettes and Android 12+ dynamic colors, removing 1 dp wireframe `BorderStroke` card outlines across shared badges, alerts, skeletons, and *Odchody*.
- **Floating Pill Bottom Navigation Bar (`SpojAppShell`):**
  - Replaced the full-width bottom `NavigationBar` with `SpojFloatingPillBottomBar` (`RoundedCornerShape(28.dp)`, elevated translucent `surfaceContainerHigh`, concentric `22.dp` `primaryContainer` active tab capsules, haptic tab transitions, and full-bleed bottom map rendering).
- **Calm, Desaturated Transit-First MapLibre Base Map & Tucked Controls (`MapLibreHost`, `TransitMapScreen`, `TransitBaseMapStylerTest`):**
  - Added pure-Kotlin `TransitBaseMapStyler` on OpenFreeMap `liberty` style load to hide/mute commercial shop and highway-shield clutter, desaturate bright yellow/orange motorway and primary road fills/casings and 2D/3D buildings, and emphasize steel-slate railway and tram tracks while protecting all Spojka custom layers and transit labels.
  - Tucked bottom-right map FABs, highlighted vehicle mini-pills, MapLibre attribution/compass margins, and floating half-sheets cleanly above the ~`76.dp` Floating Pill Bottom Bar with smooth slide/fade sheet transitions and unit test coverage.

## [0.14.7] - 2026-12-31

### Improved
- **Symmetrical Full-Width Home/Work Shortcut Cards (`HomeSearchScreen`, `HomeSearchComponents`):**
  - Matched both *Domov* and *Práca* shortcut cards to identical height via `IntrinsicSize.Max` + `fillMaxHeight()`.
  - Redesigned `ShortcutCard` into a cleaner vertical layout (tonal icon + title + compact edit button in the header row, full-width address subtitle, and full-width live departure preview or subtle *"Si tu"* / *"Jsi tady"* badge when already at the shortcut location), eliminating cramped truncation (`o 6 min...`).

## [0.14.6] - 2026-12-31

### Changed
- **Scheduled Time + Live Delay Delta in Map Vehicle Stop Timeline (`MapBottomSheets`):**
  - Updated *Zastávky na trase* rows inside `VehicleDetailBottomSheet` to display the exact scheduled timetable time (`HH:mm`, tabular numerals) paired directly with the live delay delta (e.g. `12:36 +4 min` / `12:36 -1 min`) matching the vehicle's live delay badge.

## [0.14.5] - 2026-12-31

### Changed
- **Exact Transit Departure Times by Default & Optional Walking-Time Toggle (`AppMetaDatabase` v6, `LocalRaptorRoutingEngine`, `HomeSearchViewModel`, `ConnectionResultsScreen`, `RegionsScreen`):**
  - Added persisted setting **Započítať peší presun** (`includeWalkingTime`, default `false` via `MIGRATION_5_6`) under *Nastavenia → Predvolené vyhľadávanie spojení*.
  - When disabled (default), GPS/address searches and *Domov*/*Práca* shortcuts show the exact transit vehicle departure/arrival time (`Odchod o X min`) without adding leading/trailing walking legs or subtracting walking minutes. Enabling the switch restores full door-to-door walking legs and *Vyraz o X min · pešo Y min* countdowns.
- **Cleaner Connection Detail Leg Card (`TransitLegCarousel`):**
  - Removed the `Spoj X/Y · potiahni pre iný` caption under the carousel indicator dots on the connection detail card.

## [0.14.4] - 2026-12-31

### Fixed
- **Accurate Tram Track Snapping & Detour Guard on Map (`RoutePathGeometry`):**
  - Switched `RouteType.TRAM` route geometry snapping from OSRM car `driving` (which detoured trams around pedestrian zones like Brno's *Česká → Náměstí Svobody → Zelný trh*) to **BRouter `rail` track routing** (`railway=tram|light_rail|rail`), so trams now follow actual tram rails across pedestrian squares and reserved corridors.
  - Added parallel chunked binary-split fallback with a per-segment detour-ratio guard (`isReasonableDetour`) for both track (`TRAM`/`RAIL`) and road (`BUS`/`TROLLEYBUS`) snapping — preventing opposite-direction twin-track loops or car-restricted bus-lane detours while keeping unaffected segments snapped accurately.

## [0.14.3] - 2026-12-31

### Improved
- **Trip Timeline Auto-Scroll to Live Vehicle Position (`TripTimelineSheet`, `DeparturesLogic`):**
  - Opening the Trip Timeline sheet from *Odchody* now automatically scrolls directly to the vehicle's current live stop (showing 1 recently passed stop above for context) instead of starting at the first terminus of the trip.
  - Highlighted the current stop in a clean tonal surface card with a `PulsingLiveDot` for live GPS vehicles and aligned GTFS-RT `stop_id` matching (`IN_TRANSIT_TO` / `STOPPED_AT`) with the map vehicle detail sheet.

## [0.14.2] - 2026-12-31

### Fixed
- **Map Region Camera Centering (`RegionModels`, `RegionRegistry`, `MapViewModel`):**
  - Added explicit city-center coordinates (`defaultCenterLat` / `defaultCenterLon`) to `RegionDefinition` for all CZ/SK regional packs (Brno `49.1951, 16.6068`, Trenčín `48.8945, 18.0444`, Praha `50.0755, 14.4378`, Bratislava `48.1486, 17.1077`, Košice, Žilina, Prešov) instead of centering on the geometric midpoint of the whole county bounding box (which placed Brno ~7 km south near Moravany/Modřice).

## [0.14.1] - 2026-12-31

### Fixed
- **Complete Hub Transport Mode Badges (`RegionDao.enrichStopGroupsWithRouteTypes`):**
  - Replaced the per-stop `take(6)` + `LIMIT 35` probe with a single batched SQL query across all concrete child platform IDs (`location_type = 0`), fixing missing transport mode icons (e.g. `TRAM` & `TROLLEYBUS` dropped on `Hlavní nádraží` and 16 other Brno hubs due to platform truncation and early-morning night-bus saturation).
- **Accurate Live GTFS-RT Delay Estimation (`GtfsRtRealtimeProvider.estimateDelayFromGps`):**
  - Fixed bogus `-6m` to `-10m` pre-departure delays on vehicles parked at their starting terminus (`stops[0]`) reporting `vp.stopId = stops[1]`.
  - Filtered out completed trips parked on layover at/past their final terminus (`+11m` to `+55m` false delays) while preserving genuine late delays for vehicles still approaching their final stop.
  - Added segment proximity validation (`<= 2.5 km`) to reject stale `vp.stopId` values (falling back to the closest on-route stop within `1.0 km`), guarded finished sentinel `U00000Z00` trips past scheduled end, and fixed midnight wrap for overnight trips spanning `24:00`.
- **Consistent Slovak/Czech Localization on Non-CZ/SK System Locales (`LocaleHelper`):**
  - Clamped non-`"cs"` system locales (such as `en-US`) to `"sk"` in `effectiveLanguageTag` to match Android's `values/` = Slovak resource fallback, eliminating English region and schema titles inside Slovak UI.
- **Localized Region Download Stage Labels (`OnboardingRegionPicker`, `RegionsScreen`, `RegionsUiState`):**
  - Mapped internal updater progress stages (`downloading_prebuilt`, `decompressing`, `importing_gtfs`, `validating`, `complete`, `failed`, etc.) to localized SK/CS labels instead of showing raw internal keys.
- **Connection Detail Polish & Smooth Mini-Map Scrolling (`ConnectionDetailScreen`, `LocalRaptorRoutingEngine`, `ItineraryMiniMap`):**
  - Fixed missing space before `•` in delayed *Leave-Now* banners (`Vyraz o X min (pešo Y min) • meškanie +Z min`).
  - Localized synthetic coordinate origin/destination placeholders in walk legs (`Moja poloha` / `Moje poloha` and `Cieľ` / `Cíl` instead of raw English `Start`).
  - Disabled scroll/zoom gestures and touch interception on the inline `ItineraryMiniMap` preview so vertical swipes over the mini-map smoothly scroll the Connection Detail screen.
- **Unclipped *Viac* Tab Labels (`SpojAppShell`):**
  - Introduced a compact `MoreHubTab` layout so all four sub-tabs (`Prehľad`, `Schémy`, `Regióny`, `Nastavenia`) fit cleanly without ellipsis on standard phone widths.
- **GPS-Aware Default Stop on *Odchody* (`DeparturesRepository`, `DeparturesViewModel`, `SpojAppShell`):**
  - Automatically selects the nearest GPS stop in the active region when opening *Odchody* without favorites or an explicit stop selection, and prefers major multi-platform hubs (e.g. `Hlavní nádraží`) over shorter-named unused stops (`Dolní nádraží`) when GPS is unavailable.

### Testing
- Expanded unit & regression test suites across `core:ui`, `core:database`, `data:realtime`, `feature:search`, `feature:departures`, `feature:map`, and `feature:regions` (including CI-safe live-data audit suites gated on `SPOJ_LIVE_AUDIT_DIR`) and verified 100% SK/CS localization parity (444/444 string keys).

## [0.14.0] - 2026-12-31

### Added
- **Highlighted Vehicle Mini-Pill on Map (`TransitMapScreen`, `MapViewModel`, `MapModels`):**
  - After swiping down a vehicle bottom sheet, a compact floating mini-pill (`[33] Slatina, sídliště • +2 min  ✕`) stays at the bottom-left of the map: tapping the pill immediately reopens the vehicle's live stop list, while `✕` clears the route polyline.
- **Quick Line & Stop Search Directly on Map (`TransitMapScreen`, `MapViewModel`, `MapRepository`):**
  - Added a quick search button (`Search`) at the start of the top map filter strip that opens an instant overlay for filtering active lines on the map (`33` → shows active vehicle counts) or jumping straight to any stop (`Česká`) with live departures.
- **Silent Wi-Fi Region Auto-Updates & 1-Tap Map Schedule Update Banner (`RegionUpdater`, `SpojApplication`, `GtfsRtRealtimeProvider`, `RealtimeProviders`, `TransitMapScreen`):**
  - On app launch over unmetered Wi-Fi, Spojka silently checks `manifest.json` and atomically updates any installed region with a newer prebuilt SQLite snapshot in the background (automatically clearing RAPTOR and GTFS-RT caches).
  - When on mobile data or when live GTFS-RT `trip_id` validation detects an out-of-sync local timetable, the map displays a compact 1-tap **Nové CP — Aktualizovať** banner with live download progress.
- **Zero-Tap Live Connection Preview on *Domov* & *Práca* Cards (`HomeSearchViewModel`, `HomeSearchComponents`, `HomeSearchScreen`):**
  - *Domov* and *Práca* shortcut cards on the Home screen now automatically compute and display the next live connection from the user's current position (`[31] o 6 min · 22 min` with live delay overlay) without requiring a single tap.
- **Time-of-Day Contextual *Kam* Chips & Richer Stop Autocomplete (`SearchLogic`, `RegionDao`, `HomeSearchComponents`, `PlaceSearchSheet`):**
  - Tapping the *Kam* (Destination) input shows smart 1-tap chips ordered by time of day (*Práca* first in the morning, *Domov* first in the afternoon/evening, followed by the top 3 most frequently searched destinations).
  - Stop autocomplete rows now show color-coded transport mode badges (metro, train, tram, trolleybus, bus) served by each station alongside distance from the user (`240 m` / `1.4 km`).
- **Color-Coded *Vyraz o X min* Badges on Results & Transfer Carousel Position Hint (`ConnectionResultsScreen`, `TransitLegCarousel`):**
  - Connection result cards now display live color-coded departure countdown chips (*Vyraz o 5 min* green, *Vyraz ihneď!* amber, *Nestíhaš* red) accounting for walking time and live vehicle delays, plus clean tonal card surfaces and tabular numerals.
  - Multi-leg transfer carousels now show explicit `Spoj X/Y · potiahni pre iný` position hints under the pager dots.
- **Resilient GitHub Release Publishing (`.github/workflows/android-ci.yml`):**
  - Added 4-attempt exponential backoff retry around `gh release create` / `gh release upload` to survive transient GitHub API `HTTP 500` errors.

## [0.13.5] - 2026-12-31

### Fixed
- **Flicker-Free Sheet Swipe-Down & Persistent Passed/Upcoming Route Split (`TransitMapScreen`, `MapLibreHost`, `MapViewModel`, `MapModels`):**
  - Fixed a 1-frame flicker where swiping down a map bottom sheet snapped `offsetY` back to `0` when `sheetKey` became `null` during the `AnimatedVisibility` exit transition.
  - Preserved `highlightedVehicleId` after dismissing a vehicle sheet so the route polyline continues splitting live around the vehicle's current GPS position — keeping the already-passed section dashed and muted while the upcoming section stays solid in the line's color.

## [0.13.4] - 2026-12-31

### Improved
- **Zoom-Based Vehicle Clustering & Compact Vehicle Pills (`MapLibreHost`, `VehicleMarkerRenderer`):**
  - Enabled native MapLibre GeoJSON clustering on `VEHICLES_SOURCE` (`clusterRadius = 48`, `clusterMaxZoom = 13`) with clean slate/blue/teal count clusters so zoomed-out city views remain legible and roads/neighborhoods stay visible; tapping any vehicle cluster smoothly zooms in to expand individual lines.
  - Scaled down vehicle pill markers (`23 dp` height, `12.5 sp` label), bearing arrows (`74 dp`), and street-level delay badges (`15 dp`), with smooth zoom-based icon scaling (`0.84x` at wide zoom → `1.0x` at street level).

## [0.13.3] - 2026-12-31

### Improved
- **Cleaner Map Canvas & Persistent Vehicle Route (`TransitMapScreen`, `MapViewModel`, `MapModels`):**
  - Removed the floating live-vehicle count / region status pill below the map filter chips so it no longer obscures vehicles at the top of the map (region switching remains available via the bottom-right globe button).
  - Swiping down or dismissing a vehicle bottom sheet now keeps the vehicle's highlighted route polyline and stop markers visible on the map until explicitly cleared via the clear-route button (`LayersClear`) or replaced by another selection.

## [0.13.2] - 2026-12-31

### Fixed
- **Brno / IDS JMK Wrong Live Lines & Stale `trip_id` Guard (`RegionRegistry`, `GtfsRtRealtimeProvider`, `MapViewModel`):**
  - Switched Brno's static GTFS fallback source in `RegionRegistry` to the official `https://kordis-jmk.cz/gtfs/gtfs.zip` (matching the updated `transit-data-pipeline` `v0.3.1`), eliminating `trip_id` drift against live `gtfsReal.dat` that caused wrong lines (e.g., tram 3 on suburban roads) and bogus delays (`+56 min`).
  - Added geometric & `stop_id` consistency validation (`GtfsRtRealtimeProvider.isTripMetaConsistentWithVehicle`) so any `trip_id` resolved from an older offline DB that does not match the vehicle's live GPS/stop is rejected; if > 50 % of live trips mismatch, the provider cleanly falls back to schedule estimation until the region pack is updated.
  - Tightened `MapViewModel` physical vehicle deduplication to deduplicate by `fleetLabel` regardless of `routeShortName`, preventing multi-calendar KORDIS entities from tripling live vehicle counts.

## [0.13.1] - 2026-12-30

### Improved
- **Optional Map Stops Layer (OFF by Default) (`MapModels`, `MapViewModel`, `TransitMapScreen`):**
  - Added a **Zastávky** toggle chip to the top map filter strip with `showStopsLayer = false` by default, removing blue stop cluster circles so live vehicles stand out cleanly on the map.
  - Tapping OpenFreeMap's built-in stop icons continues to open live stop departures even when the stop overlay layer is off.

## [0.13.0] - 2026-12-30

### Improved (Premium UX/UI Polish)
- **Tonal Surfaces, Less Visual Noise & Tabular Typography (`HomeSearchScreen`, `HomeSearchComponents`, `DeparturesScreen`, `ConnectionDetailScreen`, `TransitLegCarousel`):**
  - Replaced heavy `1.dp` bordered cards with clean Material 3 tonal surfaces (`surfaceContainerLow` / `surfaceContainerHigh`) across Home, Departures, and Connection Detail.
  - Applied tabular numeric figures (`fontFeatureSettings = "tnum"`) to departure times and countdowns so columns align cleanly to the pixel.
  - Shortened the Home time-mode chips to compact **`Teraz` · `Odchod` · `Príchod`** (displaying the custom time only when active) so chips no longer clip on the right edge.
- **Map Micro-Polish (`SpojAppShell`, `TransitMapScreen`):**
  - Automatically switches Android status-bar icons to dark (`isAppearanceLightStatusBars = true`) whenever the light OpenFreeMap vector map tab is open, restoring theme-appropriate icons on all other tabs.
  - Smoothly fades out side map FABs while any bottom sheet is open so controls never get half-hidden behind the sheet.
- **Decluttered Connection Detail (`TransitLegCarousel`, `ConnectionDetailScreen`):**
  - Replaced the heavy green/amber boxed live-stop banner with a quiet 1-line row featuring a gentle pulsing live dot.
  - Tucked the platform compass (**Smer k nástupišťu**) behind a compact compass icon next to the navigation arrow, expanding smoothly with `animateContentSize()` only when tapped.
- **Tactile Haptics & Fluid Micro-Animations (`SpojAppShell`, `HomeSearchScreen`, `TransitLegCarousel`, `TransitMapScreen`, `DeparturesScreen`, `SpojComponents`):**
  - Added subtle system haptics (`HapticFeedback`) on Origin ↔ Destination Swap, bottom tab switches, carousel trip shifts, map vehicle/stop taps, bottom-sheet expand/collapse, and favorite stop toggles.
  - Added smooth `AnimatedContent` tab transitions, `animateContentSize()` on expanding intermediate stops/compass, `PulsingLiveDot` for imminent (`< 1 min`) live departures, and smooth vertical animated countdown ticks on the Departure Board.

## [0.12.7] - 2026-12-30

### Fixed
- **High-Contrast Next-Stop Time in Vehicle Timeline (`MapBottomSheets`):** Replaced the low-contrast badge `lineColor` on the highlighted next-stop departure time with `MaterialTheme.colorScheme.onPrimaryContainer` for crisp readability in both dark and light modes, and suppressed duplicate minute-identical scheduled timestamps (e.g. `22:29` / `22:29` when delay is under 30 seconds).

## [0.12.6] - 2026-12-30

### Fixed
- **Eliminated Dual-GPS Ghost Buses on Map (`MapViewModel`):** Added `tripId`-based deduplication ahead of fleet-label deduplication so buses equipped with two simultaneous GPS transponders in KORDIS `gtfsReal.dat` (e.g. DPMB 4-digit unit `7675` + KORDIS 5-digit unit `21077` reporting the exact same `trip_id` ~50 m apart) collapse into one single freshest marker on the map.

## [0.12.5] - 2026-12-30

### Fixed
- **Eliminated Duplicate Physical Vehicles on Map (`VehiclePosition`, `GtfsRtRealtimeProvider`, `MapViewModel`):**
  - Propagated `vehicleLabel` (physical fleet number, e.g. `"2042"`) from GTFS-RT `VehicleDescriptor` so KORDIS's split-calendar duplicate entities (`20420`, `20421`, `20150..20153`) collapse cleanly into **1 single marker per physical vehicle** on the map (cutting ~670 duplicate KORDIS markers down to the ~350 real buses/trams while preserving all `trip_id` mappings for departure and routing delay lookups).

## [0.12.4] - 2026-12-30

### Fixed
- **Rate-Limit-Proof App Update Checker (`AppUpdateChecker`):**
  - Added 30-second in-memory caching and `ETag` (`If-None-Match` / `304 Not Modified`) support so repeated taps on **Skontrolovať aktualizáciu** don't exhaust GitHub's 60 req/hr unauthenticated API quota.
  - Added automatic fallback to GitHub's web release redirect (`github.com/.../releases/latest`) + `expanded_assets` HTML page whenever `api.github.com` returns **HTTP 429** or **HTTP 403**, so in-app updates keep working even when rate-limited.

## [0.12.3] - 2026-12-30

### Improved
- **Streamlined Connection Detail Layout (`ConnectionDetailScreen`):**
  - Moved the itinerary steps (walking, transit legs, transfers) right to the top so departures and buses are visible immediately without scrolling.
  - Moved the interactive mini-map and **Idem týmto spojom** button below the itinerary legs.
  - Removed the **Pripomenúť** card and the duplicate bottom **Zdieľať** button (sharing remains accessible via the top-right share icon).

## [0.12.2] - 2026-12-30

### Improved
- **Full-Screen Expandable Map Bottom Sheet (`TransitMapScreen`, `MapBottomSheets`):** Upgraded Stop and Vehicle bottom sheets to a 3-state sheet (`Half` ↔ `Full Screen`, `Half` → `Dismissed`). Swiping up (or tapping the drag handle) expands the sheet to full screen so the full stop timeline / departure list fills the screen; swiping down collapses back to half-screen or dismisses.
- **Free Map Panning While Vehicle Detail Is Open (`MapLibreHost`, `TransitMapScreen`):** Touching/panning the map with a finger (`REASON_API_GESTURE`) now immediately unlocks vehicle center-tracking (`isFollowingSelectedVehicle = false`) so the user can freely inspect the route without the camera snapping back to the vehicle.

## [0.12.1] - 2026-12-30

### Improved
- **Cleaner Vehicle Map Markers with Zoom-Revealed Delay Badges (`VehicleMarkerRenderer`, `MapLibreHost`, `MapGeoJsonBuilder`):**
  - Removed the small green/red status dots from vehicle pills on the map for a much cleaner, clutter-free look at all zoom levels.
  - Added a dedicated MapLibre `VEHICLES_DELAY_BADGE_LAYER` (`minZoom = 14.5`) that automatically shows a crisp compact delay pill (e.g. red `+2`, blue `-1`) at the top-right corner above delayed/early live vehicles once zoomed in close, while on-time vehicles stay completely clean.

## [0.12.0] - 2026-12-30

### Changed
- **Official Carrier Offline PDF Transit Schematics (`OfflineSchemasScreen`, `TransitSchemasCatalog`):**
  - Replaced the simplified hand-drawn Canvas schematics with 9 verified official carrier PDF maps (**Brno Nočné DPMB**, **Brno Denné DPMB**, **IDS JMK Celý kraj**, **Praha Metro / Koľajová / Nočná PID**, **Bratislava Denné / Električky / Nočné DPB**).
  - Implemented native high-resolution Android `PdfRenderer` rendering (up to `2800 px`) with persistent local offline caching (`filesDir/offline_schemas/`), smooth 1×–8× pinch-to-zoom, panning, double-tap zoom, one-tap refresh, and offline copy deletion.

## [0.11.6] - 2026-12-30

### Improved
- **Railway Track Snapping for Trains (`RouteGeometrySnapper`):** Trains (`RouteType.RAIL`) on regions without GTFS `shapes.txt` (e.g. Brno IDS JMK S-lines, regional & national rail) now snap onto actual OpenStreetMap railway tracks via the free public BRouter `rail` profile (`brouter.de/brouter?profile=rail&format=geojson`), with separate per-mode LRU caching and graceful pair-by-pair fallback if an individual station sits slightly off-track.

## [0.11.5] - 2026-12-30

### Fixed
- **Brno / IDS JMK Live GPS & Real-Time Delays Fixed (`SpojHttpClientFactory`, `GtfsRtRealtimeProvider`, `MapViewModel`):**
  - Fixed the root cause of Brno falling back to schedule estimates (`200 odhad` / `Plán`) instead of live KORDIS GPS & delays: Ktor's `ContentNegotiation` previously sent a bare `Accept: application/json` header, which Microsoft IIS on `kordis-jmk.cz/gtfs/gtfsReal.dat` rejected with **HTTP 406 Not Acceptable**. Adding `*/*` to `SpojHttpClientFactory` default headers plus `Accept: application/x-protobuf, application/octet-stream, */*` and `Cache-Control: no-cache` in `GtfsRtRealtimeProvider` restores live KORDIS GPS positions and real-time delays (the same KORDIS data source powering IRIS `mapa.idsjmk.cz`) across the Map, Departure Board, Home cards, Connection Results, and Glance Widget.
  - Filtered out stale depot vehicles (> 5 minutes older than feed header) and out-of-service vehicles without a trip/route so parked depot units never appear as fake transit lines.
  - Deduplicated paired KORDIS calendar-split entities by `vehicleId` on the Map so each physical vehicle renders once while keeping all `trip_id` mappings available for departure and routing delay lookups.

## [0.11.4] - 2026-12-30

### Fixed
- **Swipe-Down to Dismiss Map Bottom Sheets (`TransitMapScreen`):** Wrapped the non-modal Stop, Vehicle, and Bikeshare map bottom sheets in a 1:1 `SwipeDownToDismissSheetContainer` combining vertical `draggable` + `NestedScrollConnection`, so swiping down from either the top handle/header or the top of the stop/departure list smoothly drags and closes the sheet (while keeping the map above interactive).

## [0.11.3] - 2026-12-30

### Removed
- **Cleaner Connection Detail (`ConnectionDetailScreen`):** Removed the redundant **Pridať do kalendára / Přidat do kalendáře** action from both the top bar and bottom action row so the detail screen stays focused on departure reminders, SMS tickets, live tracking, and sharing.

## [0.11.2] - 2026-12-30

### Fixed
- **Verified Official SMS Ticket Codes & Carrier Apps (`RegionRegistry`):**
  - **Brno (DPMB, `90206`):** Corrected 75-minute SMS code from invalid `BRNO75` → **`BRNO`** (29 Kč) and 24-hour code from invalid `BRNO24` → **`BRNOD`** (99 Kč); kept `BRNO20` (20 Kč).
  - **Trenčín (MHD Transdev / TSK):** Removed unsupported SMS ticket (`TN` on `1100`) and added the official **BUS Trenčín** (`eu.telmax.bustrencin.app`) carrier app link alongside **UBIAN**.
  - **Praha (PID, `90206`):** Updated SMS codes and fares to current DPP tariff: **`DPT42`** (30 min, 42 Kč), **`DPT55`** (90 min, 55 Kč), and **`DPT150`** (24 hod, 150 Kč).
  - **Bratislava (DPB):** Corrected to official per-tariff shortcodes **`1140`** (40 min, 1,20 €), **`1100`** (70 min, 1,80 €), and **`1124`** (24 hod, 5,40 €) with text `A`.
  - **Košice (`1166`) & Prešov (`1144`):** Updated Košice to `A` (60 min, 1,50 €) and Prešov to Zone I `A` (1,50 €) + network-wide `2` (1,60 €).

## [0.11.1] - 2026-12-30

### Fixed & Improved
- **Instant GPS Centering & Edge-to-Edge Floating Top Menu on Map (`SpojAppShell`, `TransitMapScreen`, `MapViewModel`, `MapLibreHost`):**
  - Opening or tapping the **Mapa** tab now immediately jumps straight to the user's current GPS position (reusing `HomeSearchViewModel`'s already-resolved location with zero delay and preventing initial region-center/padding animations from overriding the GPS jump).
  - Removed the separate top status-bar strip above the map so the OpenFreeMap vector canvas renders edge-to-edge behind the status bar with the filter chips and live status pill floating directly on top of the map.
  - Kept the **Bicykle** bikeshare layer OFF by default (`showBikeshareLayer = false`) and moved its optional toggle chip to the end of the filter strip behind transit modes.
- **Rock-Solid Vehicle Visibility at All Zoom Levels (`MapLibreHost`):**
  - Eliminated MapLibre `geojson-vt` tile starvation and 300ms symbol cross-fade flickering that caused buses to disappear until zooming far in: disabled symbol transition fade (`TransitionOptions(0, 0, false)`), reduced GeoJSON tile buffer from `512` (9× tile duplication) to `128`, added generous `2.4×` padded camera-window filtering (`filterVehiclesForCamera`) while keeping all regional vehicles in memory, paused continuous interpolation loops at zoomed-out levels (`zoom < 14.0`), and smoothed street-level updates to `120 ms` (~8 FPS).

## [0.11.0] - 2026-12-30

### Refactored & Optimized
- **SQLite Query & Full-Table-Scan Optimizations (`RegionDao`):**
  - Replaced the 1.8M+ row `GROUP BY trip_id` full-table scan in `queryActiveTripsForServiceSet` (offline vehicle interpolation) with correlated `O(log N)` `WITHOUT ROWID` `(trip_id, stop_sequence)` primary-key boundary probes (`ORDER BY stop_sequence ASC/DESC LIMIT 1`), cutting per-poll SQLite CPU time by 25–60×.
  - Eliminated `N + 1` SQLite queries in `searchStopsGrouped` (collapsing up to 80 per-keystroke parent/child stop queries into a single batched `IN (...)` query) and in `findAdjacentTripsForLeg` via the new `getTripTimelinesBatch(...)` query.
- **Instant Two-Phase Offline-First Home & Concurrent Departure Board Overlays (`HomeSearchViewModel`, `DeparturesViewModel`, `DeparturesLogic`):**
  - Decoupled offline SQLite rendering of Home **Obľúbené** and **Blízke zastávky** cards from network vehicle fetches so cards render instantaneously (`< 15 ms`) even offline or on weak mobile signal, overlaying live delays asynchronously in Phase 2.
  - Parallelized `DeparturesViewModel` realtime vehicle, service alert, and elevator outage HTTP fetches via `coroutineScope { async { ... } }`, and upgraded `DeparturesLogic.buildTripTimelineRows` to support normalized zero-padded KORDIS `lastStopId` / `nextStopId` telemetry.
- **Zero-Regex Shared Domain Utilities & Dead Stub Cleanup (`:core:model`, `:core:routing`, `:data:realtime`, `:feature:*`):**
  - Consolidated duplicated KORDIS stop ID normalization and geographic math/validation across 6 modules into canonical zero-regex `GtfsStopIdNormalizer` and `GeoCoordinates` in `:core:model`, eliminating per-call `Regex` compilation inside hot loops.
  - Upgraded `GeoUtils.SpatialGrid` to primitive growable `IntArray` buckets (eliminating 10,000+ boxed `Integer` allocations during `RaptorGraph` construction) and removed all 4 unused Phase-0 `*ScreenStub.kt` files.
- **MapLibre JNI & Canvas Marker Allocation Reduction (`MapLibreHost`, `VehicleMarkerRenderer`):**
  - Added a Kotlin-side `registeredIconIds` `HashSet` in `MapLibreHost` to skip ~400 redundant JNI `style.getImage(...)` calls per 6-second poll, switched `VehicleMarkerRenderer` to a true access-ordered LRU cache, and pre-allocated reusable `Paint` / `RectF` / `DashPathEffect` / `Typeface` primitives.
- **Compose Modularization & `@Immutable` Recomposition Stability (`:feature:search`, `:feature:map`, `:feature:departures`):**
  - Split oversized `HomeSearchScreen.kt` (1,929 → ~1,075 lines) and `ConnectionDetailScreen.kt` (1,562 → ~870 lines) into focused `HomeSearchDialogs.kt`, `HomeSearchComponents.kt`, and `TransitLegCarousel.kt` modules, and annotated UI state/row models with `@Immutable` so Compose skips redundant child recompositions.

## [0.10.2] - 2026-12-30

### Changed
- **Default Search Bar Position Set to Top (`AppSettings`, `HomeSearchScreen`, `AppMetaDatabase` v5):**
  - Changed the default home search bar layout back to the classic top position (`searchBarAtBottom = false`), with a non-destructive Room v5 migration (`MIGRATION_4_5`) so both fresh installs and existing installs default to top search while keeping the **"Vyhľadávanie dole (jednou rukou)"** option available in **Nastavenia → Vzhľad**.

## [0.10.1] - 2026-12-30

### Fixed
- **Crash When Searching Duplicate OSM Addresses in Domov / Práca Shortcut Picker (`PlaceSearchSheet`, `AddressGeocoder`, `HomeSearchViewModel`):**
  - Fixed a fatal `IllegalArgumentException: Key "addr_..." was already used` crash in `PlaceSearchSheet`'s `LazyColumn` triggered when OpenStreetMap Photon returned duplicate features with identical coordinates and label (e.g., querying `"ponetovicka"` in Brno returned both `municipality` and `cadastral_community` entries for *Ponětovice* at `49.1512118, 16.7495682`).
  - Deduplicated Photon and Nominatim geocoder results in `AddressGeocoder` by normalized label + rounded coordinates, and hardened `PlaceSearchSheet` `LazyColumn` keys with `itemsIndexed(...)` so duplicate external results can never crash the UI.
  - Fixed 1-tap routing on address-based **Domov / Práca** shortcuts (`HomeSearchViewModel.triggerPinnedShortcut`) so saved coordinates (`coord_...`) route as `RoutePlace.CoordinatePlace` (with walking to/from nearest stops) instead of an invalid `StopPlace`.

## [0.10.0] - 2026-12-30

### Improved
- **True 1:1 Horizontal Carousel for Switching Earlier / Later Leg Departures (`ConnectionDetailScreen`, `ConnectionResultsViewModel`, `SearchRepository`, `RegionDao`):**
  - Replaced the single-card fake drag & post-release swap animation on transit legs with a genuine Jetpack Compose **`HorizontalPager` carousel** (`TransitLegCarousel`) preloaded with up to 5 earlier + current + 5 later departures of each line via the new `RegionDao.findAdjacentTripsForLeg(...)` batch query.
  - Adjacent earlier/later bus and tram cards physically peek from the left and right screen edges (`contentPadding = 22.dp`, `pageSpacing = 10.dp`), smoothly scaling (`0.93 → 1.0`) and brightening (`0.56 → 1.0`) 1:1 with finger drag, with animated pill pager dots, tap-to-focus on peeking cards, haptic feedback on snap, instant transfer-time recalculation, and automatic edge prefetching when reaching either end.

## [0.9.1] - 2026-12-30

### Fixed
- **Vehicle Icons Disappearing When Panning or Zooming Out on Map (`MapLibreHost`, `MapViewModel`, `GtfsRtRealtimeProvider`, `VehicleMarkerRenderer`, `MapGeoJsonBuilder`):**
  - **Region-Wide Vehicle Polling (`MapViewModel`):** Stopped clipping realtime vehicle polls to the narrow active camera viewport (`bbox = null`), so all buses/trams across the active region stay loaded immediately as you pan or zoom out without waiting for the next 6-second poll. Also fixed `GtfsRtRealtimeProvider` not to falsely switch to schedule-estimated fallback when a live feed is healthy.
  - **Eliminated MapLibre Tile-Boundary Clipping (`MapLibreHost`):** Configured `VEHICLES_SOURCE` with `GeoJsonOptions().withBuffer(512).withTolerance(0f).withMaxZoom(18)` so large vehicle badges and 360° bearing arrows are never clipped or dropped along vector tile boundaries at low/medium zoom levels.
  - **Stopped Pan/Zoom Tile Thrashing (`MapLibreHost`):** Paused `GeoJsonSource.setGeoJson()` updates while the user is actively dragging/pinching the map (`REASON_API_GESTURE`) and throttled interpolation updates to ~15 FPS (`66 ms`), eliminating tile worker starvation and flicker while keeping motion smooth and immediately syncing on `onCameraIdle`.
  - **Crisp Sprite Atlas & Z-Order Priority (`VehicleMarkerRenderer`, `MapGeoJsonBuilder`):** Explicitly tagged rendered bitmaps with their target pixel density (`1.5x–2.25x`), cutting OpenGL sprite atlas memory in half while preserving exact physical dp size, and added `symbolSortKey` + `SYMBOL_Z_ORDER_AUTO` so selected and live GPS vehicles always render on top.

## [0.9.0] - 2026-12-30

### Added
- **One-Handed Bottom-Docked Search Layout + Settings Toggle (`HomeSearchScreen`, `SettingsScreen`, `AppMetaDatabase` v4):**
  - Anchored the `Odkiaľ → Kam` search card, time/wheelchair chips, and primary `Hľadať spojenie` button to the bottom thumb zone by default so users can search effortlessly with one hand while browsing nearby/favorite stops above.
  - When typing in bottom-docked mode, the panel lifts cleanly above the soft keyboard (`imePadding`) and opens live suggestions (`Rýchly výber` / FTS4 / OSM addresses) directly above the input fields in a bounded scrollable sheet, with system Back cleanly dismissing active inline suggestions.
  - Added a **"Vyhľadávanie dole (jednou rukou)" / "Vyhledávání dole (jednou rukou)"** switch in **Nastavenia → Vzhľad** backed by non-destructive Room v4 migration (`MIGRATION_3_4`, preserving all existing user data) so users can switch between bottom and classic top search at any time.

## [0.8.5] - 2026-12-30

### Improved
- **Street-Following Route Path & Pro Multi-Layer Transit Rendering (`RoutePathGeometry`, `MapLibreHost`, `MapViewModel`, `VehicleMarkerRenderer`):**
  - **Real Street-Following Geometry for Feeds Without `shapes.txt` (e.g. Brno IDS JMK):** Added `RouteGeometrySnapper` (cached public OSRM road-snapping with automatic chunking, 2.8s timeout, rail/subway exclusion, and instant offline stop-to-stop fallback) so bus/trolleybus/tram paths follow real streets and turns instead of cutting diagonally across buildings.
  - **Passed vs. Upcoming Route Split (`RoutePathSplitter`):** Splits the selected vehicle's path live at its GPS position — drawing the already-passed segment behind the bus as a subtle dashed grey trail and the upcoming path ahead as a bold mode-colored line (`6.2dp`) with outer drop shadow, crisp white casing, **white directional chevrons (`› › ›`) along every street**, and **highlighted white/colored stop dots** along the route (with larger rings for the next stop and terminus).

## [0.8.4] - 2026-12-30

### Fixed & Improved
- **Zero-Flicker Vehicle Bottom Sheet (`TransitMapScreen`):** Added stable `contentKey` (`stopId` / `vehicleId` / `stationId`) to the map bottom sheet `AnimatedContent` so loading completion and 6-second live vehicle polls update smoothly in place without crossfade-flickering or resetting scroll position.
- **Auto-Scrolled Stop Timeline to Current Vehicle Position (`MapBottomSheets`, `MapViewModel`):** `VehicleDetailBottomSheet` now automatically scrolls directly to the vehicle's current/next stop (with 1 preceding stop for context and a highlighted active stop card), resolves KORDIS zero-padded `lastStopId`/`nextStopId` (`U01664Z01` ↔ `U1664Z1`), and keeps stop progression live on every 6-second poll.
- **Upper-Half Centered Live Vehicle Follow Mode (`MapLibreHost`, `TransitMapScreen`):** Clicking any vehicle on the map now measures the real top toolbar & bottom sheet heights, centers the vehicle right in the middle of the visible upper map half via MapLibre camera padding (`CameraPosition.Builder.padding` / `newLatLngPadding`), and continuously moves the map at 60 FPS so the bus stays centered as it travels.

## [0.8.3] - 2026-12-30

### Improved
- **High-Visibility Vehicle Icons & Bold Bearing Direction Arrows on Map (`VehicleMarkerRenderer`, `VehicleMotionAnimator`):**
  - Enlarged vehicle pills (`42dp × 30dp`, bold `15.5sp` line number) with a triple-contrast edge stack (deeper drop shadow + dark outer contour + thick white ring) and larger live/delay dots so every vehicle pops cleanly off the light OpenFreeMap basemap.
  - Redesigned the directional bearing arrow on a generous `96dp × 96dp` canvas (`23dp` wide sculpted dark pointer with `4.2dp` white halo + vivid cyan inner chevron) positioned completely outside even 3-digit vehicle badges at all 360° headings (including East/West).
  - Added automatic motion-inferred heading in `VehicleMotionAnimator` when a live GPS feed omits `bearing` and the vehicle moves `>= 4 m` between polls.

## [0.8.2] - 2026-12-30

### Fixed
- **Flush Top Map Toolbar (`TransitMapScreen`):** Removed redundant `.statusBarsPadding()` on the top filter chip strip & live status pill (already inset by `SpojAppShell`'s `Scaffold`) so map controls sit cleanly at the very top of the map canvas without a wasted gap.
- **Eliminated Phantom Middle Station Pins on Map & Nearby Stops (`RegionDao`, `MapVehicleFilter`):** Filtered `getStopsInBounds`, `getNearbyStops`, and `MapVehicleFilter.filterStops` to physical boarding platforms (`location_type = 0`), removing 3,253+ virtual GTFS `parent_station` (`location_type = 1`) midpoint dots (such as the extra 3rd middle *Šmahova* dot in Brno).

## [0.8.1] - 2026-12-30

### Improved
- **Directional Slide-Out / Slide-In Swipe Animation on Transfer Legs (`ConnectionDetailScreen`):**
  - Wrapped `TransitLegCard` in directional `AnimatedContent` keyed on `(tripId, scheduledStartTimeSec)` so switching to a later departure smoothly slides the old bus/tram card out to the left while the new card slides in from the right (and vice versa for earlier departures), working identically for both horizontal swipe gestures and tapping `‹ Skorší` / `Neskorší ›`.
  - Added deeper responsive finger tracking (`128dp`), high-contrast threshold backdrop highlight, tactile haptic tick upon crossing the swipe threshold, and a subtle horizontal bounce-back shake when no earlier/later departure exists.

## [0.8.0] - 2026-12-30

### Added
- **Commute Watch ("Dochádzkový strážca") & Deep-Link Alerts (`:core:database`, `:feature:search`, `:app`):**
  - Added Room v3 `CommuteWatchEntity` / `CommuteWatchDao` with non-destructive `MIGRATION_2_3` preserving all existing favorites, shortcuts, and pinned routes.
  - Added 15-minute `CommuteWatchWorker` (`CommuteWatchEvaluator` + `CommuteWatchScheduler`) monitoring enabled pinned `A → B` routes before morning/daily departures for cancellations, at-risk transfers, live delays above threshold (`> 4 min` / `> 8 min`), or active service alerts.
  - Added `CommuteWatchDialog` (weekday bitmask `Po–Pi` / `Každý deň`, 24h `TimePicker`, threshold selector) on `PinnedRouteCard` and wired `spojka://route/pinned/{pinnedRouteId}` deep-link handling into `MainActivity` & `SpojAppShell` (including 1-tap **"Nájsť alternatívu"** action and `NotificationCompat.WearableExtender` Wear OS notifications).
- **1-Tap "Nájsť alternatívu" on Disrupted Connections (`ConnectionResultsViewModel`, `ConnectionResultsScreen`, `ConnectionDetailScreen`):**
  - Added instant high-contrast **"Nájsť alternatívu" / "Najít alternativu"** CTA buttons directly inside canceled / at-risk transfer warning banners, automatically searching forward while excluding the disrupted itinerary.
- **Smart "Kedy vyraziť" (Leave-Now) Live Countdown (`LeaveNowCalculator`, `ConnectionDetailScreen`):**
  - Added an auto-refreshing (15s) top banner in Connection Detail showing exact countdown to leave (`Vyrazte o X min`, `Vyrazte teraz!`, `Odchod zmeškaný`, `Ste na palube`) factoring in first-leg walk time and a 2-minute safety buffer.
- **Live GPS-Driven Trip Companion & Wear OS Notifications (`TripCompanionService`, `DepartureReminderReceiver`, `WearNotificationFormatter`):**
  - Connected `TripCompanionService` to live permission-checked `LocationManager` GPS updates (`5s` / `15m`) driving real-time stop progress and approaching-alight alerts.
  - Added `WearDepartureItem` / `WearDeparturesSnapshot` / `WearNotificationFormatter` and `NotificationCompat.WearableExtender` concise 2-line Wear OS companion notifications with quick actions across Trip Companion, Departure Reminders, and Commute Watch.
- **Smart SMS Tariff Recommender & Official Carrier Apps (`SmartTariffRecommender`, `CarrierAppLink`, `RegionRegistry`, `SmsTicketSheet`):**
  - Automatically recommends the cheapest valid SMS ticket covering itinerary duration + 5-minute buffer with a highlighted **"Odporúčané pre túto cestu"** badge.
  - Added official carrier app launcher (`IDS JMK Poseidon`, `PID Lítačka`, `IDS BK`, `Můj vlak`, `IDOS`, `Ideme vlakom`, `Ubian`) across all 10 CZ/SK regions, opening installed apps directly or linking to Google Play.
- **5 Interactive 100% Offline Vector Transit Schemas (`TransitSchemasCatalog`, `OfflineSchemasScreen`, `SpojAppShell`):**
  - Added a new **`Schémy` / `Schémata`** sub-tab inside **`Viac` (`More`)** auto-selecting the user's active region with pinch-to-zoom (`1×–3.5×`), pan, double-tap reset, 48dp accessible zoom buttons, and WCAG 2.1 AA legends.
  - Ships 5 built-in offline vector maps: **Brno Nočné rozjazdy (N89–N99)**, **Brno Nosné električky (1–12)**, **Praha Metro (A / B / C)**, **Bratislava Električky (1, 3, 4, 9)**, and **Trenčín MHD**.
- **Live GBFS Bikeshare Map Layer (`GbfsBikeshareProvider`, `TransitMapScreen`, `MapLibreHost`, `MapBottomSheets`):**
  - Integrated verified public GBFS v2.3 live bike feeds (Nextbike Brno, Nextbike Praha, Nextbike & WhiteBikes Bratislava) with a 60s cache.
  - Added a high-contrast **"Bicykle" / "Kola"** filter chip on the Map rendering teal station pins with live available bike counts and a `BikeshareStationBottomSheet` with bike/dock availability and 1-tap `geo:` navigation.
- **Micro-Orientation Platform Compass (`PlatformCompassCard`, `CompassGuidanceMath`, `ConnectionDetailScreen`):**
  - Added a compact toggleable live compass next to boarding and transfer stops using `SensorManager` (`TYPE_ROTATION_VECTOR` with accelerometer+magnetometer fallback) to point directly toward the target platform, with a static cardinal fallback on sensorless devices.
- **1-Tap "Bezbariérové" (Wheelchair) Quick Chip (`HomeSearchScreen`):**
  - Added a 1-tap `FilterChip` directly in the Home quick-preset strip to toggle low-floor / wheelchair-accessible routing without opening the parameters sheet.
- **GTFS-RT Vehicle Occupancy Badges (`OccupancyStatus`, `GtfsRtProtoDecoder`, `:feature:map`, `:feature:departures`):**
  - Decoded GTFS-RT `VehiclePosition.occupancy_status` (Protobuf field `9`) and displayed WCAG 2.1 AA occupancy badges across Departure Board rows, Trip Timeline, Map Stop sheets, and Vehicle Detail sheets.
- **PID Metro Elevator Outages (`ElevatorOutageProvider`, `:feature:search`, `:feature:departures`, `:feature:map`):**
  - Connected `cz_praha_pid` to live unauthenticated DPP barrier-free elevator/platform outage status (5-minute cache) and surfaced station-matched warnings across Connection Detail, Departure Board, and Map Stop sheets.

## [0.7.3] - 2026-12-30

### Fixed & Improved
- **Always-Visible Live User GPS Location on Map (`TransitMapScreen`, `MapViewModel`, `MapLibreHost`, `SpojAppShell`):**
  - Opening the **Mapa** tab now immediately displays and centers on the user's current GPS position with a prominent blue dot + soft halo, continuously refreshes the marker via `LocationManager` updates while viewing the map, automatically requests location permission if not yet granted, and resets stale map focus args when tapping the bottom **Mapa** tab.
- **High-Contrast Selected Map Filter Chips (`TransitMapScreen`):**
  - Fixed unreadable selected `"Všetky"` / transport mode `FilterChip` and line `InputChip` pills over the light OpenFreeMap basemap by switching selected chips to bold `primary` / `onPrimary` fills (>= 6.6:1 contrast across Light, Dark, AMOLED, and Dynamic Color) with a leading checkmark and crisp `1dp` outlines on unselected chips.

## [0.7.2] - 2026-12-30

### Fixed
- **Deduplicated "Rýchly výber" & Nearby Stops (`QuickSuggestionsBuilder`, `HomeSearchViewModel`, `HomeSearchScreen`):**
  - Eliminated duplicate stop chips in **Rýchly výber** (and duplicate station cards in **Zastávky v okolí**) caused by multi-platform stations (e.g., `U1664Z1`–`U1664Z4` all named `"Česká"`) or overlapping Favorite + Nearby platforms.
  - Grouped nearby platforms by normalized station name / `parentStation` and preserved all sibling platform `stopId`s as `StationGroupPlace` when picking multi-platform stops from **Rýchly výber**.

## [0.7.1] - 2026-12-30

### Improved
- **Immediate Transfer Visibility on Search Result Cards (`ConnectionResultsScreen`, `ResultTransferExtractor`):**
  - Transit line badges on connection search cards now show directional arrows (`[1] › [12]`) alongside a prominent high-contrast `⇄ 1 prestup` / `Priamy spoj` pill.
  - Every transfer in an itinerary is now displayed **immediately on the result card** without needing to open Connection Detail — showing the exact transfer stop (or walking transfer pair `Stop A → Stop B`), arrival → departure time range, platform number, walking distance (`pešo ... m`), and color-coded wait duration / risk badge (`SAFE`, `TIGHT`, `MISSED`).

## [0.7.0] - 2026-12-30

### Changed (Breaking Package & Repository Migration)
- **Full Package & Application ID Migration (`dev.spoj.transit` → `dev.spojka.transit`):**
  - Migrated `applicationId`, all 13 module `namespace`s, Kotlin source/test packages (`dev/spoj/transit` → `dev/spojka/transit`), R8/ProGuard keep rules, widget configuration metadata, intent actions, and HTTP `User-Agent` (`SpojkaTransitAndroid/1.0`) to **`dev.spojka.transit`**.
  - Migrated deep-link URI scheme from `spoj://` to **`spojka://`** (`spojka://departures/...`, `spojka://route/home`, `spojka://route/work`, `spojka://regions`).
  - Migrated GitHub repository & `AppUpdateChecker` target from `SomPanSveta/spoj-android` to **`SomPanSveta/spojka-android`** and Gradle `rootProject.name` to `spojka-android`.
  - *Note:* Because `applicationId` changed to `dev.spojka.transit`, Android installs `v0.7.0` as a fresh app alongside any older `dev.spoj.transit` install; all subsequent updates (`v0.7.0+`) update seamlessly in-place.

### Documentation
- **Complete `README.md` Rewrite for Spojka:** Documented all 10 live CZ/SK regions and 5 GTFS-RT feeds, SMS ticket tariffs, minimal-step search, ultra-fast offline RAPTOR & swipe-to-shift transfers, bidirectional infinite scroll, always-light MapLibre map with tap-on-stop departures, WCAG 2.1 AA accessibility, Glance widgets, in-app self-updater, 13-module architecture, tech stack versions, and build/release instructions.

## [0.6.0] - 2026-12-30

### Changed
- **App Rebrand to Spojka (CZ/SK):**
  - Updated all user-facing brand names across Slovak and Czech localizations to **Spojka** (launcher app name, exit confirmation dialog, onboarding welcome screen `"Vitajte v Spojke"` / `"Vítejte ve Spojce"`, Trip Companion & departure reminder notification channels, and Glance Home Screen widgets).
  - Updated GitHub Actions release packaging to publish `spojka-vX.Y.Z-arm64-v8a-release.apk` under title `Spojka vX.Y.Z`.
  - Preserved internal `applicationId` (`dev.spoj.transit`) and signing keystore so existing devices can update seamlessly in-place without uninstalling or losing favorites/regions.

## [0.5.1] - 2026-12-30

### Fixed
- **Single-Line Reminder & Action Row (`ConnectionDetailScreen`):** Locked `"Pripomenúť"` to a clean single line (`maxLines = 1`, `softWrap = false`) alongside compact `5 min` / `10 min` reminder chips (preserving full TalkBack `contentDescription`), and tightened the bottom Share / Calendar buttons so labels never wrap onto two broken lines on narrow screens.

## [0.5.0] - 2026-12-30

### Added
- **Independent Swipe-to-Shift on Individual Transfer Legs (`:core:database`, `:core:routing`, `:feature:search`):**
  - Users can now **swipe left or right** directly on any transit line card inside `ConnectionDetailScreen` (or tap the accessible 48dp `‹ Skorší` / `Neskorší ›` controls) to independently switch that line to its previous or next departure without changing the other legs of the journey.
  - Added fast indexed SQLite lookup `RegionDao.findAdjacentTripForLeg()` (< 5 ms, supporting sibling platforms of the same `parent_station` and post-midnight spillover trips) and pure-Kotlin `ItineraryLegShifter.replaceTransitLeg()` that recalculates transfer wait times, transfer risks (`SAFE` / `TIGHT` / `MISSED`), same-stop transfer status banners, leading/trailing walk alignment, total duration, fare zones, and live delays on all legs.

## [0.4.4] - 2026-12-30

### Improved
- **Bidirectional Infinite Scroll for Earlier & Later Connections (`ConnectionResultsViewModel`, `ConnectionResultsScreen`):**
  - Removed the manual `← Skoršie` / `Neskoršie →` buttons in favor of seamless bidirectional infinite scrolling:
    - Scrolling toward the bottom (or overscrolling upward on short lists) automatically loads and appends later connections with an inline progress footer.
    - Pulling down at the top (`PullToRefreshBox`) automatically loads and prepends earlier connections chronologically.
  - Added stable scheduled-time itinerary keys (`itineraryStableKey`), automatic deduplication across overlapping windows, midnight date rollover handling, and live delay overlays on appended/prepended batches.

## [0.4.3] - 2026-12-30

### Improved (Accessibility & Visual Visibility — WCAG 2.1 AA)
- **Guaranteed WCAG 2.1 AA Contrast Engine (`ContrastUtils`, `SpojTheme`, `TransportModeStyles`, `SpojComponents`):**
  - Added exact W3C WCAG 2.1 luminance & contrast-ratio helpers (`ContrastUtils`) and automated unit tests (`ContrastAndAccessibilityTest`) verifying every Light, Dark, and AMOLED color token (`>= 4.5:1` text, `>= 3.0:1` UI borders/outlines), every transport mode badge, and arbitrary GTFS `route_color`/`route_text_color` pairs.
  - Strengthened Light, Dark, and AMOLED background/surface separation (`#EEF2F7` vs `#FFFFFF`, deeper `onSurfaceVariant` & `outline`) and added crisp `1.dp` `outlineVariant` borders across cards, badges, inputs, and map sheets for superior outdoor legibility.
  - Fixed Dark/AMOLED contrast bugs in `VehicleSourceBadge`, `MapLiveStatusPill`, `LiveVehicleCurrentStopPill`, canceled-trip indicators, and tight-transfer warning banners (`#EF6C00` 3.3:1 → `#B45309` 5.0:1).
- **48dp Minimum Touch Targets & Complete TalkBack Semantics (`:feature:search`, `:feature:departures`, `:feature:map`, `:feature:regions`):**
  - Fixed all unlabeled `IconButton`s (`HomeSearchScreen` clear/expand/close buttons and `DeparturesScreen` refresh button) with localized SK/CS `contentDescription`s.
  - Enlarged all undersized interactive touch targets (`28dp`–`34dp` → `>= 48dp × 48dp`) across `HomeSearchScreen`, `ConnectionDetailScreen`, `DeparturesScreen`, and `MapBottomSheets`.
  - Added `semantics { heading() }` to screen/section titles, `semantics(mergeDescendants = true)` + `Role.Button` to composite departure/result/favorite cards, `stateDescription` to expandable sections, and `LiveRegionMode.Polite` to alerts, live vehicle banners, and reminder feedback.

## [0.4.2] - 2026-12-30

### Fixed & Improved
- **Reliable Tap-on-Stop Live Departures on the Interactive Map (`:core:database`, `:feature:map`):**
  - **Viewport-Center Stop Ordering (`RegionDao.getStopsInBounds`):** Replaced alphabetical `stop_name ASC` ordering (which dropped stops H–Ž like `Hlavní nádraží` and `Mendlovo náměstí` on dense city maps) with viewport-center distance ordering and raised viewport stop limits (`1,200`–`2,500`) + immediate initial viewport load on map style ready.
  - **OpenFreeMap Liberty Font Fix & Visible Tappable Stop Pins (`MapLibreHost`):** Fixed missing cluster counts and stop labels by setting OpenFreeMap Liberty's `Noto Sans Bold` / `Noto Sans Regular` font stack, lowered `clusterMaxZoom` to `12`, enlarged tappable stop markers (`7dp` / `9dp` favorite), added a primary highlight ring for the selected stop, and widened tap hit-testing to `28dp`.
  - **Tap Any Basemap Stop Fallback (`MapViewModel.onMapCoordinateClicked`):** Tapping directly on OpenFreeMap's own transit stop icons/labels (or near any stop, or on a zoomed-in cluster at zoom ≥ 13.5) snaps via `RegionDao.getNearbyStops` to the nearest GTFS stop and immediately opens its live departures.
  - **Departure-First `StopDetailBottomSheet` (`MapBottomSheets`):** Moved **Najbližšie odchody** (up to 12 live departures with countdowns, live delays, and 6-second auto-refresh) directly below the stop header, added horizontal platform filter chips (`Všetky`, `Nást. 1`, `Nást. 2`…) when a stop has multiple platforms, and made departure rows tap through to the full departure board.

## [0.4.1] - 2026-12-30

### Performance
- **Dramatically Faster Address-to-Address Connection Search (`:data:gtfs`, `:core:routing`, `:feature:search`, `:app`):**
  - **Eager Background Graph Preloading + Cache Invalidation:** `HomeSearchViewModel` now warms up the active region's offline RAPTOR graph in the background as soon as the app opens (with in-flight deduplication in `LocalRaptorRoutingEngine` so concurrent preload + search never duplicate work, and automatic invalidation in `SpojApplication` whenever a region database is atomically swapped).
  - **Eliminated Android SQLite `CursorWindow` Re-Scan Bottleneck (`RegionRoutingDataProvider`):** Replaced the unfiltered 1.2M-row full-table `stop_times` scan with SQL `WHERE service_id IN (...)` filtering (using `idx_trips_service`, skipping ~70% of inactive trips/rows), `EXISTS`-filtered yesterday/tomorrow spillover queries, and sorted 300-trip `WITHOUT ROWID` primary-key chunks so every cursor fits inside a single 2 MB Android `CursorWindow` without quadratic re-scans.
  - **Zero-`StopTime`-Allocation Streaming Graph Builder (`RaptorGraphBuilder.StreamingBuilder`):** Streams SQLite `stop_times` rows directly into compact primitive `IntArray`/`ByteArray` pattern tables with unboxed `IntArrayPatternKey` and fast equirectangular footpath pre-filtering (36% fewer footpath edges, dramatically lower ART GC pressure).
  - **Off-Main-Thread Execution & Reusable RAPTOR Scratch Buffers (`LocalRaptorRoutingEngine`):** Moved graph construction and forward/reverse RAPTOR sweeps onto `Dispatchers.Default`, reused per-query primitive scratch buffers with O(1) marked-stop buffer swaps (zero `copyOf()` per round), switched inner-loop destination/origin lookups from `HashMap` to flat arrays, capped dense city-center `CoordinatePlace` access stops to the 24 closest stops, and eliminated wasted 1-second walk-jitter sweeps.

## [0.4.0] - 2026-12-30

### Added
- **10 Enabled CZ/SK Transit Regions (`RegionRegistry`):**
  - Expanded coverage to 10 live offline-ready CZ/SK regions matching `transit-data-pipeline v0.3.0`: Brno / IDS JMK (`cz_brno_jmk`), Trenčín / TSK (`sk_trencin_tsk`), Praha / PID (`cz_praha_pid`), CZ National Rail (`cz_national_rail`), CZ National Buses CIS JŘ (`cz_national_bus`), SK National Rail ŽSR/ZSSK (`sk_national_rail`), Bratislava & IDS BK (`sk_bratislava_idsbk`, SMS `1100`: `BA40`/`BA70`/`BA24`), Košice & IDS Východ (`sk_kosice_ksk`, SMS `1166`: `KE`), Žilina & IDS ŽSK (`sk_zilina_zsk`), and Prešov & PSK (`sk_presov_psk`, SMS `1144`: `PO`).
- **Live GTFS-RT Tracking Across 5 Major CZ/SK Feeds:**
  - Enabled unauthenticated real-time GTFS-RT Protobuf vehicle positions, trip updates, and alerts across Brno KORDIS (`gtfsReal.dat`), Praha PID / Golemio (`vehicle_positions.pb`, `trip_updates.pb`, `alerts.pb`), CZ National Rail SŽ/CZPTT (`cz-czptt-gtfs-rt.pb`), CZ National Buses CIS JŘ/JDF (`cz-jdf-gtfs-rt.pb`), and SK National Rail ŽSR/ZSSK (`VehiclePositions`, `TripUpdates`, `Alerts`).
- **Material 3 Date & Time Picker (`HomeSearchScreen`, `HomeSearchViewModel`):**
  - Tapping `"Odchod o"` or `"Príchod do"` now opens a Material 3 24-hour `TimePicker` dialog with quick `Dnes` / `Zajtra` chips and a full `DatePickerDialog` for arbitrary departure/arrival planning.
- **Pinned Favorite Routes (`A → B`) with Non-Destructive Room v2 Migration (`:core:model`, `:core:database`, `:feature:search`):**
  - Added `PinnedRoute` / `PinnedRouteEntity` / `PinnedRouteDao` and bumped `AppMetaDatabase` to `version = 2` using an explicit non-destructive `MIGRATION_1_2` (removing `fallbackToDestructiveMigration`) so all existing user data is preserved.
  - Added 1-tap Pin/Unpin in `ConnectionResultsScreen` and a `"Pripnuté trasy"` (`A → B`) quick-launch section in `HomeSearchScreen`.
- **Departure Board 15-Second Auto-Refresh & Material 3 Pull-to-Refresh (`:feature:departures`):**
  - Wrapped the Departure Board in Material 3 `PullToRefreshBox` and added lifecycle-aware `repeatOnLifecycle(Lifecycle.State.RESUMED)` 15-second silent auto-refresh for live countdowns and real-time delays.
- **Connection Detail Power-Ups (`:feature:search`):**
  - **Live Vehicle Current Stop Banner:** Resolves active vehicle `lastStopId` (with KORDIS ID normalization) to its live stop name and delay pill on transit legs, refreshing every 20 seconds.
  - **Departure Reminder Alarm (`DepartureReminderScheduler` + `DepartureReminderReceiver`):** 1-tap `5 min` / `10 min` pre-departure reminder chips scheduling safe Android 12–16 `AlarmManager` notifications.
  - **1-Tap External Maps Navigation:** Compact navigation icon buttons next to boarding, transfer, and alighting stops launching `geo:` intents for Mapy.cz, OsmAnd, and Google Maps.
- **In-App APK Self-Updater (`ApkSelfUpdater`, `SettingsScreen`, `FileProvider`):**
  - Streams release `.apk` assets directly into `cacheDir/updates/spoj-update.apk` with live progress reporting and launches Android's package installer via `FileProvider` (or unknown-sources permission settings on API 26+) with browser fallback.
- **Permanent Release Keystore Signing in CI:** Configured deterministic release signing in Gradle and GitHub Actions so every v0.4.0+ update installs cleanly in-place over previous releases.

## [0.3.0] - 2026-12-30

### Improved
- **Minimal-step connection search (`HomeSearchViewModel`, `HomeSearchScreen`, `ConnectionResultsScreen`):**
  - Automatically pre-fills `Odkiaľ` with GPS (`Moja poloha`) on startup when location is available so most searches only require entering `Kam`.
  - Instantly launches connection search as soon as `Kam` (or `Odkiaľ` when `Kam` is already set) is selected — eliminating the extra tap on `Hľadať spojenie`.
  - Shows 1-tap quick suggestions (Favorite & Nearby stops) immediately when focusing `Odkiaľ` or `Kam` before typing a single character.
  - Added 1-tap `← Skoršie` / `Neskoršie →` (`← Dřívější` / `Pozdější →`) buttons directly in Connection Results to browse adjacent departures without returning to Home.

## [0.2.5] - 2026-12-30

### Fixed
- **Compact single-line Search action row (`HomeSearchScreen`):** Replaced the wide `"Parametre hľadania"` outlined button with a compact `48dp` `FilledTonalIconButton` (`Tune` icon) and locked the primary `"Hľadať spojenie"` button to a clean `48dp` single-line layout (`maxLines = 1`, `softWrap = false`) so its label never wraps onto multiple broken lines on narrow screens.

## [0.2.4] - 2026-12-30

### Added
- **Live Brno / IDS JMK GPS vehicle positions & real-time delays (`https://kordis-jmk.cz/gtfs/gtfsReal.dat`):**
  - Connected `cz_brno_jmk` to the official, unauthenticated KORDIS JMK GTFS-Realtime Protobuf feed (CC BY 4.0, ~1,780 live vehicles + alerts).
  - Enhanced `GtfsRtRealtimeProvider` with batch SQLite `trip_id` enrichment (`RegionDao.getTripsWithStopsBatch`), 10-second in-memory feed caching, KORDIS stop ID normalization (`U01664Z01` ↔ `U1664Z1`), and live GPS-to-schedule delay calculation (`estimateDelayFromGps`) so Brno trams, trolleybuses, buses, and regional lines now display live delays (`+2 min`, `Načas`, `-1 min`) on Departure Boards, Home Favorites, Connection Results, and live GPS markers on the Map.

## [0.2.3] - 2026-12-30

### Added
- **Exit confirmation dialog on root swipe-back (`SpojAppShell` & `HomeSearchScreen`):** Swiping back from Connection Detail/Results steps back cleanly through the search flow, swiping back from secondary tabs (`Odchody`, `Mapa`, `Viac`) returns to `Spojenie`, and swiping back on the root home screen displays a localized SK/CS Material 3 confirmation dialog instead of closing/minimizing the app immediately.

## [0.2.2] - 2026-12-30

### Improved
- **Direct inline stop & address typing (`HomeSearchScreen`):** Replaced the modal bottom sheet on the `Odkiaľ` / `Kam` inputs with direct inline `OutlinedTextField` inputs and an instant live suggestion list right below the search fields (grouped stops with expandable platforms, OSM Photon/Nominatim addresses, and matching line numbers), with automatic focus progression from Origin to Destination for minimal taps.

## [0.2.1] - 2026-12-30

### Changed
- **Always-light OpenFreeMap Liberty basemap:** Configured both the interactive transit map (`:feature:map`) and connection detail mini-map (`:feature:search`) to always render crisp light OpenFreeMap Liberty vector tiles (`https://tiles.openfreemap.org/styles/liberty`) with light-map label/casing contrast regardless of system dark mode.

## [0.2.0] - 2026-12-30

### Added
- **Phase 2 CZ/SK Regions (`RegionRegistry`):** Enabled Praha a Středočeský kraj (`cz_praha_pid`), Slovensko — vlaky ŽSR/ZSSK (`sk_national_rail`), and Česká republika — vlaky SŽ/CZPTT (`cz_national_rail`) alongside Brno (`cz_brno_jmk`) and Trenčín (`sk_trencin_tsk`).
- **Declarative SMS Tickets (`SmsTicketOption`, `SmsTicketSheet`):** Added region-driven SMS ticket tariffs for Brno DPMB (`90206`: `BRNO20`/`BRNO75`/`BRNO24`), Trenčín MHD (`1100`: `TN`), and Praha PID (`90206`: `DPT31`/`DPT42`/`DPT120`) with a Material 3 Bottom Sheet in `ConnectionDetailScreen` opening the user's SMS app with pre-filled code & number.
- **GTFS-Realtime Protobuf Engine (`GtfsRtProtoDecoder`, `GtfsRtRealtimeProvider`):** Pure-Kotlin zero-dependency GTFS-RT Protobuf wire-format decoder (`VehiclePosition`, `TripUpdate` delays & `CANCELED`/`SKIPPED`, and `Alert` with `informedEntity` & `activePeriod`) and unified provider with automatic fallback to `SchedulePositionInterpolator`.
- **Interactive MapLibre Mini-Map (`ItineraryMiniMap`):** Upgraded `ConnectionDetailScreen`'s route preview to a lifecycle-aware MapLibre `MapView` (OpenFreeMap Light/Dark matching theme, auto-fit `LatLngBounds`, mode-colored transit polylines, dashed walk legs, stop pins, and full-map handoff).
- **Android 15/16 Live Update Progress & Haptic Alight Alert (`TripCompanionService`):** Added native progress bar (`setProgress`), Android 16 promoted ongoing notification (`setRequestPromotedOngoing(true)`), and deduplicated one-shot haptic vibration (`VibrationEffect.createWaveform`) 1 stop before alighting or transferring.
- **First-Run Onboarding (`OnboardingRegionPicker`) & Auto-Fetch `manifest.json`:** Automatic manifest refresh on `RegionsViewModel` initialization and a Material 3 Welcome screen when 0 regions are installed with GPS-detected city badge and 1-tap offline `.db.gz` downloads.
- **In-App GitHub Update Checker (`AppUpdateChecker`, `SettingsScreen`):** Checks `SomPanSveta/spoj-android` latest GitHub Release with SemVer 2.0.0 comparison, preferring `arm64-v8a` APK assets, and offers 1-tap update download in Settings.
- **Compact 2×1 Home/Work Glance Widget (`QuickHomeWidget`):** Added 2×1 Material 3 pill widget (`110dp × 56dp`) with localized SK/CS **Domov** (`spoj://route/home`) and **Práca / Práce** (`spoj://route/work`) 1-tap deep links wired directly into `MainActivity` and `SpojAppShell`.
- **Slim R8 `arm64-v8a` Release APK & CI/CD:** Configured ABI splits (`arm64-v8a`, `armeabi-v7a`), R8 minification & resource shrinking with complete ProGuard keep rules, installable fallback signing, and automated `spoj-${TAG}-arm64-v8a-release.apk` GitHub Releases in `.github/workflows/android-ci.yml`.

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
