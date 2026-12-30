# Spojka — Offline-First aplikácia verejnej dopravy pre CZ & SK

**Spojka** (`dev.spojka.transit`) je moderná, rýchla, offline-first Android aplikácia pre cestovné poriadky verejnej dopravy v **Českej republike a na Slovensku** (MHD, regionálne autobusy a vlaky). Inšpiruje sa rýchlosťou a prehľadnosťou Pubtranu, pričom prináša čistý **Material 3** dizajn, živé GPS meškania a polohy vozidiel, interaktívnu vektorovú mapu bez poplatkov a okamžité offline vyhľadávanie spojení bez reklám.

---

## Stiahnutie a aktualizácie

- **Release APK (`arm64-v8a`, R8 optimalizovaný):** [GitHub Releases](https://github.com/SomPanSveta/spojka-android/releases/latest) (`spojka-vX.Y.Z-arm64-v8a-release.apk`)
- **Automatické aktualizácie v aplikácii:** V **Nastavenia → Aktualizácia aplikácie** dokáže Spojka priamo stiahnuť najnovší APK balíček z GitHub Releases a spustiť inštaláciu na mieste bez straty obľúbených zastávok či stiahnutých regiónov (vďaka trvalému release podpisu).
- **Požiadavky:** Android 8.0+ (API 26+), odporúčané `arm64-v8a`.

---

## Pokryté regióny (CZ & SK)

Všetkých 10 regiónov sa sťahuje ako kompaktné predbudované offline SQLite balíčky (`.db.gz`) z nočného pipeline repozitára [`transit-data-pipeline`](https://github.com/SomPanSveta/transit-data-pipeline). Pre regióny bez verejného GPS feedu aplikácia automaticky používa **interpoláciu polohy podľa cestovného poriadku (`shapes.txt`)** s jasným vizuálnym odlíšením od živého GPS signálu.

| ID regiónu | Krajina | Pokrytie | Live dáta (GTFS-RT / Výluky) | SMS lístky |
| :--- | :---: | :--- | :--- | :--- |
| `cz_brno_jmk` | CZ | **Brno a Jihomoravský kraj (IDS JMK / DPMB)** | Live GTFS-RT (`kordis-jmk.cz/gtfs/gtfsReal.dat`) + OpenDataBrno výluky | `90206` (`BRNO20`, `BRNO75`, `BRNO24`) |
| `sk_trencin_tsk` | SK | **Trenčín a okolie (MHD Trenčín / TSK)** | Odhad polohy podľa CP (fallback) | `1100` (`TN`) |
| `cz_praha_pid` | CZ | **Praha a Středočeský kraj (PID)** | Live GTFS-RT (Golemio: vozidlá, meškania, výluky) | `90206` (`DPT31`, `DPT42`, `DPT120`) |
| `cz_national_rail` | CZ | **Celá ČR – Vlaky (SŽ / CZPTT)** | Live GTFS-RT (`cz-czptt-gtfs-rt.pb`) | — |
| `cz_national_bus` | CZ | **Celá ČR – Autobusy (CIS JŘ / JDF)** | Live GTFS-RT (`cz-jdf-gtfs-rt.pb`) | — |
| `sk_national_rail` | SK | **Celé SR – Vlaky (ŽSR / ZSSK)** | Live GTFS-RT (polohy, meškania, výluky) | — |
| `sk_bratislava_idsbk` | SK | **Bratislava a IDS BK** | Odhad polohy podľa CP (fallback) | `1100` (`BA40`, `BA70`, `BA24`) |
| `sk_kosice_ksk` | SK | **Košice a IDS Východ** | Odhad polohy podľa CP (fallback) | `1166` (`KE`) |
| `sk_zilina_zsk` | SK | **Žilina a IDS ŽSK** | Odhad polohy podľa CP (fallback) | — |
| `sk_presov_psk` | SK | **Prešov a PSK** | Odhad polohy podľa CP (fallback) | `1144` (`PO`) |

---

## Hlavné funkcie

### 1. Rýchly štart a minimálny počet krokov
- **Priame písanie do `Odkiaľ → Kam`:** Bez modálneho vyskakovacieho okna — okamžité živé návrhy zastávok (FTS4 bez diakritiky vrátane skratiek `hl. n.`, `žel. st.`, `nám.`), adries (OSM Photon / Nominatim s lokálnou cache) a čísel liniek.
- **Automatická GPS poloha a auto-hľadanie:** Pri štarte sa `Odkiaľ` automaticky predvyplní na `Moja poloha` a po výbere cieľa `Kam` sa okamžite spustí vyhľadávanie bez zbytočného klikania navyše.
- **Plánovanie času:** Rýchle čipy (`Teraz`, `+15 min`, `+30 min`, `Zajtra ráno`) aj plný Material 3 24-hodinový `TimePicker` a `DatePicker` pre režimy **Odchod o** a **Príchod do**.
- **Personalizácia domovskej obrazovky:** Pripnuté skratky **Domov / Práca** (1 tap z GPS), **pripnuté trasy (`A → B`)** s proaktívnym **Dochádzkovým strážcom (Commute Watch)**, 1-tap prepínač **Bezbariérové**, živé karty **obľúbených zastávok** s najbližšími odchodmi, **zastávky v okolí** s kompasovým smerom a história vyhľadávaní.
- **Ochrana pred nechceným ukončením:** Gesto späť na domovskej obrazovke zobrazí lokalizovaný dialóg na potvrdenie ukončenia aplikácie.

### 2. Bleskový offline RAPTOR engine a flexibilné prestupy
- **100 % offline vyhľadávanie spojení:** Lokálny **RAPTOR** a **Reverse-RAPTOR** (`Príchod do`) priamo v Kotline s prednačítaním grafu na pozadí, streamovacím bezalokačným builderom a bezpečným dávkovaním SQLite dotazov pre Android `CursorWindow` (~16–27 ms na teplý dopyt adresa→adresa).
- **Obojsmerný infinite scroll:** Posúvaním nadol sa plynule načítavajú neskoršie spoje, potiahnutím zhora (`Pull-to-Refresh`) skoršie spoje — s automatickou deduplikáciou, polnočným prechodom (`>= 24:00`) a živými meškaniami.
- **Nezávislé prepínanie liniek pri prestupoch (Swipe):** V detaile spojenia možno na každom úseku potiahnuť **doľava/doprava** (alebo použiť prístupné ovládacie prvky `‹ Skorší` / `Neskorší ›`) a nezávisle zmeniť konkrétny spoj na skorší či neskorší — aplikácia okamžite prepočíta čas prestupu, riziko prestupu (`SAFE` / `TIGHT` / `MISSED`), tarify, pešie presuny aj live meškania.
- **Detail cesty a sprievodca:** Živý odpočet **„Kedy vyraziť“** (Leave-Now), 1-tap **„Nájsť alternatívu“** pri meškaní či zrušenom spoji, **mikro-kompas k nástupišťu** (senzorová šípka k zastávke), interaktívna mini-mapa trasy, rozbaliteľné medziľahlé zastávky, živý banner aktuálnej zastávky vozidla, **upozornenia na odstávky výťahov metra (PID)**, **pripomienky odchodu** (`5 min` / `10 min` cez `AlarmManager`), 1-tap navigácia k zastávke v externých mapách (`geo:`), **inteligentný odporúčač SMS lístkov + rýchle spustenie oficiálnej aplikácie dopravcu** (Poseidon, PID Lítačka, IDS BK, Můj vlak, IDOS, Ideme vlakom, Ubian), zdieľanie textu a export do kalendára.
- **Aktívne sledovanie cesty (`TripCompanionService`) & Wear OS:** Živé GPS sledovanie trasy s perzistentnou notifikáciou, Android 15/16 progress barom, haptickým upozornením 1 zastávku pred výstupom/prestupom a optimalizovanými **Wear OS** kartami (`WearableExtender`) pre Trip Companion, pripomienky aj Dochádzkového strážcu.

### 3. Tabuľa odchodov a zastávkové cestovné poriadky
- Vysoko čitateľný zoznam najbližších odchodov s farebnými štítkami liniek, nástupišťami, relatívnym odpočtom, živým meškaním (`Načas`, `+3 min`, `-1 min`), **obsadenosťou vozidla (GTFS-RT Occupancy)**, atribútmi spoja (nízkopodlažnosť, klíma, bicykle) a kontextovými bannermi výluk a **odstávok výťahov (PID)**.
- Automatické tiché obnovovanie každých 15 sekúnd + `Pull-to-Refresh`, rýchle filtre (linka, smer, nástupište), vertikálna **časová os spoja (Trip Timeline)** s prechodom na mapu a klasické **zastávkové cestovné poriadky**.

### 4. Interaktívna mapa (MapLibre Native)
- Vždy svetlé, vysoko čitateľné vektorové podklady **OpenFreeMap Liberty** (60 FPS, bez Google Maps poplatkov).
- Dynamické zhlukovanie zastávok (clustering) s priblížením na jednotlivé nástupištia a **kliknutím na ľubovoľnú zastávku** (vrátane ikon na mapovom podklade) sa ihneď otvorí Bottom Sheet s najbližšími živými odchodmi (obnovovanie každých 6 s + filtre nástupíšť).
- Plynulá 60 FPS animácia pohybu vozidiel (`VehicleMotionAnimator`), živá **obsadenosť vozidiel**, zobrazenie trasy po kliknutí na vozidlo, filtre druhov dopravy, **živá GBFS vrstva zdieľaných bicyklov** (Nextbike Brno/Praha/Bratislava, WhiteBikes) s počtom voľných bicyklov a jasné odlíšenie **Live GPS** vs. **Odhad podľa CP**.
- **5 offline vektorových schém liniek (`Viac → Schémy`):** Interaktívne 100 % offline schémy s pinch-to-zoom a WCAG 2.1 AA legendou — Brno nočné rozjazdy (`N89–N99`), Brno nosné električky (`1–12`), Praha Metro (`A / B / C`), Bratislava električky (`1, 3, 4, 9`) a Trenčín MHD.

### 5. Widgety, prístupnosť (WCAG 2.1 AA) a jazyky
- **2 Jetpack Glance widgety:** `Spojka – Najbližšie odchody` (obľúbená zastávka s periodickým aj manuálnym obnovením) a kompaktný 2×1 `Spojka – Domov / Práca`.
- **WCAG 2.1 AA prístupnosť:** Automatizovane overený kontrast (`>= 4.5:1` pre text, `>= 3.0:1` pre prvky UI) pre Light, Dark aj čistú `#000000` AMOLED tému + Android 12+ Dynamic Color, dotykové plochy `>= 48dp` a kompletná podpora TalkBack.
- **Plná slovenčina a čeština:** Automaticky podľa systému alebo manuálnym prepínačom v Nastaveniach.

---

## Architektúra a moduly (13 modulov)

Aplikácia využíva Clean Architecture + MVVM/MVI, Koin DI a vzor **Database-per-Region**:

- **`:app`** — Material 3 4-tabová navigácia (`Spojenie`, `Odchody`, `Mapa`, `Viac` vr. `Schémy`), Koin DI, deep-linky widgetov a Dochádzkového strážcu (`spojka://departures/...`, `spojka://route/home|work|pinned/{id}`), `SpojTheme`, WorkManager startup sync a potvrdenie ukončenia aplikácie.
- **`:core:model`** — Pure-JVM doménové modely, `GtfsTime` (podpora nočných spojov `>= 24:00:00`), `TextNormalizer` (normalizácia CZ/SK diakritiky + expanzia skratiek), `ServiceCalendarResolver`, `TransitRegionProvider`, `SmsTicketOption`, `SmartTariffRecommender`, `CarrierAppLink`, `OccupancyStatus`, `BikeshareStation`, `ElevatorOutage` a `WearNotificationFormatter`.
- **`:core:database`** — Izolovaná databáza pre každý región:
  - **Room (`app_meta.db`, v3 s non-destructive `MIGRATION_1_2` a `MIGRATION_2_3`):** Obľúbené zastávky, pripnuté trasy `A → B`, **Dochádzkový strážca (`commute_watches`)**, skratky Domov/Práca, história, nastavenia a metadáta regiónov.
  - **Natívny Android SQLite (`OPEN_READONLY`) pre `region_<id>.db`:** `RegionDatabaseManager` + `RegionDao` nad `schema_version = 1`, `WITHOUT ROWID` a stock Android **FTS4** (`stops_fts`) — nulové konflikty Room hashov a okamžité atómické prepínanie súborov.
- **`:core:network`** — Ktor + OkHttp `ManifestClient` (HTTP `HEAD` Smart Skip + streamovaný SHA-256), `AddressGeocoder` (OSM Photon + Nominatim fallback + LRU cache) a `AppUpdateChecker` (GitHub Releases SemVer 2.0.0).
- **`:core:routing`** — Pure-JVM offline **RAPTOR** / Reverse-RAPTOR (`LocalRaptorRoutingEngine`, `RaptorGraphBuilder.StreamingBuilder`), `ItineraryLegShifter` (nezávislé posúvanie úsekov), `RealtimeItineraryOverlay`, `ItineraryTextFormatter` (SK/CS) a `CalendarEventSpec`.
- **`:core:ui`** — `SpojTheme` (Light / Dark / AMOLED / Dynamic Color), `ContrastUtils` (WCAG 2.1 AA), `TransportModeStyles`, znovupoužiteľné Compose komponenty, SK/CS lokalizácia a `LocaleHelper`.
- **`:data:gtfs`** — Deklaratívny `RegionRegistry` (10 CZ/SK regiónov), `RegionUpdater` (predbudované `.db.gz` cez `manifest.json` + streamovaný GTFS `.zip` fallback `GtfsZipImporter`), `AtomicFileSwapper` s rollbackom, `RegionRoutingDataProvider`, `RegionExpiryHelper` a 24h Wi-Fi `RegionAutoUpdateWorker`.
- **`:data:realtime`** — `RealtimeRegistry`, zero-dependency Protobuf dekodér `GtfsRtProtoDecoder` (vr. `occupancy_status`), `GtfsRtRealtimeProvider` (s 10s cache a GPS delay odhadom), `GbfsBikeshareProvider`, `ElevatorOutageProvider`, `BrnoRealtimeVehicleProvider`, `BrnoServiceAlertProvider` a `SchedulePositionInterpolator`.
- **`:feature:search`** — Domovský vyhľadávač (vr. 1-tap `Bezbariérové`), inline fuzzy výber, výsledky s obojsmerným infinite scrollom a 1-tap „Nájsť alternatívu“, detail cesty so swipe prestupmi, bannerom „Kedy vyraziť“, kompasom k nástupišťu, mini-mapou, inteligentnými SMS lístkami + aplikáciami dopravcov, pripomienkami (`DepartureReminderReceiver`), `CommuteWatchWorker` a GPS-riadeným `TripCompanionService` + Wear OS.
- **`:feature:departures`** — Tabuľa odchodov (15s auto-refresh + Pull-to-Refresh, obsadenosť, odstávky výťahov PID), Trip Timeline a klasický prehliadač liniek so zastávkovým CP.
- **`:feature:map`** — MapLibre Native mapa, clustering, 60 FPS animácia vozidiel, živá GBFS vrstva bicyklov, polylines trás a `StopDetailBottomSheet` / `VehicleDetailBottomSheet` / `BikeshareStationBottomSheet`.
- **`:feature:regions`** — Onboarding výber regiónu s GPS detekciou, 5 offline vektorových schém (`OfflineSchemasScreen`), Správca regiónov (sťahovanie, platnosť, upozornenie 3 dni pred vypršaním, mobilné dáta), Nastavenia a `ApkSelfUpdater`.
- **`:feature:widget`** — Jetpack Glance widgety `NextDeparturesWidget`, `QuickHomeWidget`, konfiguračná aktivita a 15-minútový `WidgetRefreshWorker`.

---

## Technologický stack

| Oblasť | Technológia |
| :--- | :--- |
| **Jazyk a UI** | Kotlin `2.2.10`, Jetpack Compose (BOM `2026.02.01`), Material 3 |
| **Lokálne dáta** | Room `2.8.5` (`app_meta.db`), natívny SQLite `OPEN_READONLY` + FTS4 (`region_*.db`) |
| **Routing** | Vlastný pure-Kotlin offline RAPTOR & Reverse-RAPTOR |
| **Mapa** | MapLibre Native `12.3.1` + OpenFreeMap Liberty vektorové dlaždice |
| **Sieť & Realtime** | Ktor `3.1.2` (OkHttp `4.12.0`), Kotlinx Serialization `1.9.0`, vlastný GTFS-RT Protobuf dekodér |
| **Pozadie & Widgety** | WorkManager `2.12.0`, Jetpack Glance `1.1.1`, Koin `4.0.4` |
| **Build & CI/CD** | AGP `9.5.3`, compileSdk/targetSdk `36`, minSdk `26`, R8 minifikácia, ABI splity, GitHub Actions |

---

## Prepojenie s `transit-data-pipeline`

Predbudované regionálne databázy (`.db.gz`) a centralizovaný `manifest.json` generuje každú noc bezplatná GitHub Actions pipeline v repozitári [`SomPanSveta/transit-data-pipeline`](https://github.com/SomPanSveta/transit-data-pipeline) (release `data-v1`). Kontrakt zdieľa verziu schémy `PRAGMA user_version = 1`, `WITHOUT ROWID` pre `stop_times`/`shapes`, FTS4 index `stops_fts` a SHA-256 kontrolné súčty pre bezpečnú atómickú výmenu bez výpadku.

---

## Lokálny build a testy

### Windows PowerShell
```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"

# Všetky JVM aj Android unit testy
.\gradlew.bat test testDebugUnitTest --no-daemon

# Debug APK
.\gradlew.bat assembleDebug --no-daemon
```

### Linux / macOS
```bash
./gradlew test testDebugUnitTest assembleDebug --no-daemon
```

- **Debug APK:** `app/build/outputs/apk/debug/app-debug.apk`
- **Release APK (CI/CD):** Pri každom pushi na `main` a každom tage `v*` spustí [`.github/workflows/android-ci.yml`](.github/workflows/android-ci.yml) všetky testy, zostaví podpísaný R8 `arm64-v8a` APK (pomocou GitHub Secrets `RELEASE_KEYSTORE_BASE64`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD`) a publikuje GitHub Release.
