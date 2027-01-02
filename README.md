# Spojka — Offline-First aplikácia verejnej dopravy pre CZ & SK

**Spojka** (`dev.spojka.transit`) je moderná, rýchla, offline-first Android aplikácia pre cestovné poriadky verejnej dopravy v **Českej republike a na Slovensku** (MHD, regionálne autobusy a vlaky). Inšpiruje sa rýchlosťou a ergonómiou Pubtranu, pričom prináša prémiový **Material 3** dizajn, živé GPS meškania a polohy vozidiel, odsaturovanú vektorovú mapu bez poplatkov a okamžité 100 % offline vyhľadávanie spojení bez reklám.

> **Aktuálna verzia:** `v0.33.1` · **Web:** [sompansveta.github.io/spojka](https://sompansveta.github.io/spojka/) · **Stiahnuť APK:** [GitHub Releases](https://github.com/SomPanSveta/spojka/releases/latest) · **Dokumentácia:** [GitHub Wiki](https://github.com/SomPanSveta/spojka/wiki)

---

## Ukážky aplikácie

<table>
  <tr>
    <td align="center" width="33%">
      <img src="docs/screenshots/01-spojenie.png" alt="Spojenia za zlomok sekundy" width="260" /><br />
      <sub><b>Spojenie &amp; Domov / Práca</b></sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/screenshots/02-vysledky.png" alt="Jasný prehľad celej cesty" width="260" /><br />
      <sub><b>Výsledky &amp; prestupy</b></sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/screenshots/03-odchody.png" alt="Presné odchody naživo" width="260" /><br />
      <sub><b>Tabuľa odchodov</b></sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="33%">
      <img src="docs/screenshots/04-mapa.png" alt="Sleduj vozidlá v pohybe" width="260" /><br />
      <sub><b>Živá GPS mapa</b></sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/screenshots/05-linky.png" alt="Všetky linky prehľadne" width="260" /><br />
      <sub><b>Linky a poriadky</b></sub>
    </td>
    <td align="center" width="33%">
      <img src="docs/screenshots/06-schemy.png" alt="Mapy MHD uložené offline" width="260" /><br />
      <sub><b>Oficiálne offline PDF schémy</b></sub>
    </td>
  </tr>
</table>

---

## Stiahnutie a aktualizácie

- **Release APK (`arm64-v8a`, R8 optimalizovaný):** [GitHub Releases](https://github.com/SomPanSveta/spojka/releases/latest) (`spojka-vX.Y.Z-arm64-v8a-release.apk`)
- **Automatické aktualizácie v aplikácii:** V **Viac → Nastavenia → Aktualizácia aplikácie** dokáže Spojka priamo stiahnuť najnovší podpísaný APK balíček z GitHub Releases a spustiť inštaláciu bez straty obľúbených zastávok či stiahnutých regiónov.
- **Požiadavky:** Android 8.0+ (API 26+), odporúčané `arm64-v8a`.

---

## Pokryté regióny (CZ & SK)

Všetkých **10 regiónov** sa sťahuje ako kompaktné predbudované offline SQLite balíčky (`.db.gz`) z nočnej pipeline [`transit-data-pipeline`](https://github.com/SomPanSveta/transit-data-pipeline) (release `data-v1`). Pre regióny bez verejného GPS feedu aplikácia automaticky používa **interpoláciu polohy podľa cestovného poriadku (`shapes`)** s jasným vizuálnym odlíšením od živého GPS signálu.

| ID regiónu | Krajina | Pokrytie | Live dáta (GTFS-RT / Výluky) | Overené SMS lístky |
| :--- | :---: | :--- | :--- | :--- |
| `cz_brno_jmk` | CZ | **Brno a Juhomoravský kraj (IDS JMK / DPMB)** + 0 ms offline OSM trasy | Live GTFS-RT (`kordis-jmk.cz/gtfs/gtfsReal.dat`) + OpenDataBrno výluky | `90206` (`BRNO20`, `BRNO`, `BRNOD`) |
| `sk_trencin_tsk` | SK | **Trenčín a Trenčiansky kraj (MHD Trenčín + SAD Trenčín)** — 24 liniek MHD z oficiálneho CP + OSM uličné trasy | Odhad polohy podľa CP (`shapes` pre 99,7 % MHD spojov) | Bez SMS (odkaz na *BUS Trenčín* & *UBIAN*) |
| `cz_praha_pid` | CZ | **Praha a Stredočeský kraj (PID)** | Live GTFS-RT (Golemio: vozidlá, meškania, výluky, výťahy) | `90206` (`DPT42`, `DPT55`, `DPT150`) |
| `cz_national_rail` | CZ | **Celá ČR — Vlaky (SŽ / CZPTT)** | Live GTFS-RT (`cz-czptt-gtfs-rt.pb`) | — |
| `cz_national_bus` | CZ | **Celá ČR — Autobusy (CIS JŘ / JDF)** | Live GTFS-RT (`cz-jdf-gtfs-rt.pb`) | — |
| `sk_national_rail` | SK | **Celé SR — Vlaky (ŽSR / ZSSK)** | Live GTFS-RT (polohy, meškania, výluky) | — |
| `sk_bratislava_idsbk` | SK | **Bratislava a IDS BK (DPB + regionálne)** | Odhad polohy podľa CP | `1140` / `1100` / `1124` (text `A`) |
| `sk_kosice_ksk` | SK | **Košice a IDS Východ (eurobus / ARRIVA)** | Odhad polohy podľa CP | `1166` (text `A`) |
| `sk_zilina_zsk` | SK | **Žilina a IDS ŽSK (SAD Žilina / ARRIVA)** | Odhad polohy podľa CP | — |
| `sk_presov_psk` | SK | **Prešov a PSK (DPMP + SAD Prešov)** | Odhad polohy podľa CP | `1144` (text `A`, `2`) |

---

## Hlavné funkcie

### 1. Rýchly štart, čistý dizajn a minimum krokov
- **Jednotná A→B vyhľadávacia karta bez hrubých rámčekov:** Priame písanie do `Odkiaľ → Kam` bez modálneho okna — okamžité živé návrhy zastávok (FTS4 bez diakritiky vrátane skratiek `hl. n.`, `žel. st.`, `nám.`), adries (OSM Photon / Nominatim s lokálnou cache) a čísel liniek. V Nastaveniach je možné prepnúť polohu vyhľadávacieho panela **hore** (predvolené) alebo **dole** pre ovládanie jednou rukou.
- **Automatické prepínanie regiónu podľa GPS (`GpsRegionMatcher`):** Pri presune medzi nainštalovanými regiónmi (napr. Brno ↔ Trenčín) aplikácia automaticky prepne aktívny región na základe polohy a zobrazí nenápadný banner (pričom rešpektuje manuálnu voľbu používateľa).
- **Presný čas odchodu spoja bez skreslenia chôdzou:** Peší čas z/na adresu je predvolene vypnutý (`includeWalkingTime = false`, zapínateľné v Nastaveniach), aby výsledky aj karty *Domov / Práca* ukazovali presný čas odchodu spoja (`Odchod o X min`).
- **Symetrické karty Domov / Práca, obľúbené a Dochádzkový strážca:** Rovnako vysoké karty **Domov / Práca** (1 tap z GPS so živým náhľadom ďalšieho spoja), **pripnuté trasy (`A → B`)** s proaktívnym **Dochádzkovým strážcom (Commute Watch)**, 1-tap prepínač **Bezbariérové**, živé karty obľúbených zastávok a zastávky v okolí.
- **Plávajúca spodná navigačná pilulka (`SpojFloatingPillBottomBar`) & 3-úrovňová tonálna hierarchia:** Čisté tonálne plochy v témach Light, Dark aj AMOLED (`#000000`), plynulý edge-to-edge scroll a jemná systémová haptika pri kľúčových interakciách.

### 2. Bleskový offline RAPTOR engine a flexibilné prestupy
- **100 % offline vyhľadávanie spojení:** Lokálny **RAPTOR** a **Reverse-RAPTOR** (`Príchod do`) priamo v Kotline (~16–27 ms na teplý dopyt adresa→adresa), s automatickým **premostením ekvivalentných zastávok naprieč zlúčenými feedmi** do `250 m` (napr. regionálna `Trenčín, Legionárska` ↔ mestská `Legionárska`) a preskakovaním neaktívnych zastávok bez spojov.
- **Obojsmerný infinite scroll & tiché obnovovanie meškaní:** Plynulé načítavanie neskorších/skorších spojov a tichý **25-sekundový auto-refresh** živých meškaní a výluk priamo vo výsledkoch aj v detaile spojenia.
- **Metrópoli časová os a nezávislý karusel prestupov:** Každý úsek v detaile spojenia má výraznú `6 dp` farebnú časovú os, rozbaliteľné medzizastávky a **karuselové prepínanie (swipe doľava/doprava)** pre nezávislú zmenu konkrétneho spoja na skorší či neskorší s okamžitým prepočtom prestupného rizika (`SAFE` / `TIGHT` / `MISSED`).
- **1-tap sledovanie živého vozidla na mape:** Kliknutím na nenápadný riadok `● Vozidlo práve na…` v detaile spojenia sa okamžite otvorí `Mapa` vycentrovaná priamo na toto vozidlo s jeho vyznačenou trasou.
- **Aktívne sledovanie cesty (*Idem týmto spojom* — `TripCompanionService`) & Wear OS:** Živé GPS sledovanie s perzistentnou notifikáciou, haptickým upozornením pred výstupom/prestupom, kompasom k nástupišťu, overenými SMS lístkami a priamymi odkazmi na aplikácie dopravcov (*Poseidon, PID Lítačka, BUS Trenčín, UBIAN, IDS BK, Můj vlak, IDOS*).

### 3. Tabuľa odchodov a zastávkové cestovné poriadky
- Prehľad najbližších odchodov s farebnými štítkami liniek, nástupišťami, tabuľkovými číslicami (`tnum`), živým meškaním (`Načas`, `+3 min`, `-1 min`), obsadenosťou vozidla (GTFS-RT Occupancy), výlukami a **odstávkami výťahov metra (PID)**.
- Automatické obnovovanie každých 15 s + `Pull-to-Refresh`, **časová os spoja (Trip Timeline)** automaticky nascrollovaná na aktuálnu polohu vozidla a klasické **zastávkové cestovné poriadky**.

### 4. Interaktívna mapa (MapLibre Native)
- **Odsaturovaná transit-first mapa (`TransitBaseMapStyler`):** Svetlé vektorové podklady **OpenFreeMap Liberty** s potlačeným komerčným šumom a zvýraznenými koľajnicami, tmavými ikonami status baru a plynulou 60 FPS animáciou vozidiel (`VehicleMotionAnimator`).
- **Inteligentné klastrovanie & čisté ovládanie:** Grupovanie vozidiel podľa úrovne zoomu, zoom-závislý odznak meškania (`+4`), predvolene vypnuté zastávky aj zdieľané bicykle GBFS (zapínateľné v menu), **ponechanie vyznačenej trasy na mape** (prejdená časť prerušovane, zvyšok plnou farbou) aj po stiahnutí spodnej rolety a okamžité uvoľnenie zamknutia kamery pri pohybe prstom.
- **Presné trasy po cestách aj koľajniciach:** Pre Brno (`cz_brno_jmk`) a MHD Trenčín (`sk_trencin_tsk`) sú OSM trasy predpočítané priamo v offline databáze (`0 ms`), pre ostatné regióny funguje fallback prichytávania na cesty (OSRM) a **električkové/vlakové koľajnice** (BRouter `rail`).
- **Detail vozidla & zastávky:** 3-stavová spodná roleta (*Polovica ↔ Celá obrazovka ↔ Zavrieť*), v časovej osi vozidla zobrazený plánovaný čas podľa CP + farebná delta meškania (`12:36 +4 min`) a kliknutím na ľubovoľnú zastávku sa otvoria jej najbližšie odchody.

### 5. Oficiálne PDF schémy, widgety, Quick Settings Tile & prístupnosť
- **Oficiálne offline PDF schémy (`Viac → Schémy`):** Natívny offline prehliadač (`PdfRenderer`, pinch-to-zoom 1×–8×) oficiálnych máp DPMB/IDS JMK (Brno denné, nočné rozjazdy, celá sieť), PID (Praha) a DPB (Bratislava).
- **Jetpack Glance widgety & Android Quick Settings Tile:** Widget `Najbližšie odchody` so **živými GTFS-RT meškaniami** a 1-tap obnovením, widget `Domov / Práca` a dlaždica rýchlych nastavení **`QuickCommuteTileService`** v notifikačnej lište pre okamžité spustenie trasy do práce alebo domov.
- **WCAG 2.1 AA & jazyky:** Overený kontrast pre Light, Dark aj AMOLED tému, dotykové plochy `>= 48 dp`, plná podpora TalkBack a 1:1 lokalizácia v **slovenčine a češtine**.

---

## Architektúra a moduly (13 modulov)

Aplikácia využíva Clean Architecture + MVVM/MVI, Koin DI a vzor **Database-per-Region**:

- **`:app`** — Material 3 4-tabová navigácia s `SpojFloatingPillBottomBar` (`Spojenie`, `Odchody`, `Mapa`, `Viac`), Koin DI, deep-linky (`spojka://departures/...`, `spojka://route/home|work|pinned/{id}`), `QuickCommuteTileService`, WorkManager startup sync a potvrdenie ukončenia aplikácie.
- **`:core:model`** — Pure-JVM doménové modely, `GtfsTime` (`>= 24:00:00`), `TextNormalizer`, `ServiceCalendarResolver`, `TransitRegionProvider`, `SmsTicketOption`, `SmartTariffRecommender`, `CarrierAppLink`, `OccupancyStatus`, `BikeshareStation`, `ElevatorOutage` a `WearNotificationFormatter`.
- **`:core:database`** — Izolovaná databáza pre každý región:
  - **Room (`app_meta.db`, v6 s non-destructive migráciami `MIGRATION_1_2` až `MIGRATION_5_6`):** Obľúbené zastávky, pripnuté trasy `A → B`, Dochádzkový strážca (`commute_watches`), skratky Domov/Práca, história, používateľské predvoľby (`includeWalkingTime`, `searchBarAtBottom`, `showStopsOnMap`) a metadáta regiónov.
  - **Natívny Android SQLite (`OPEN_READONLY`) pre `region_<id>.db`:** `RegionDatabaseManager` + `RegionDao` nad `schema_version = 1`, `WITHOUT ROWID` a stock Android **FTS4** (`stops_fts`).
- **`:core:network`** — Ktor + OkHttp `ManifestClient`, `AddressGeocoder` (OSM Photon + Nominatim fallback + LRU cache) a `AppUpdateChecker` (GitHub Releases SemVer 2.0.0 s `ETag` a rate-limit fallbackom).
- **`:core:routing`** — Pure-JVM offline **RAPTOR** / Reverse-RAPTOR (`LocalRaptorRoutingEngine` vr. premostenia ekvivalentných cross-feed zastávok do `250 m`, `RaptorGraphBuilder`), `ItineraryLegShifter`, `RealtimeItineraryOverlay` a `ItineraryTextFormatter`.
- **`:core:ui`** — `SpojTheme` (Light / Dark / AMOLED / Dynamic Color), 3-úrovňové tonálne povrchy, `ContrastUtils`, `TransportModeStyles`, SK/CS lokalizácia a `LocaleHelper`.
- **`:data:gtfs`** — Deklaratívny `RegionRegistry` (10 CZ/SK regiónov), `RegionUpdater`, `AtomicFileSwapper`, `RegionRoutingDataProvider`, `RegionExpiryHelper` a 24h Wi-Fi `RegionAutoUpdateWorker`.
- **`:data:realtime`** — `RealtimeRegistry`, pure-Kotlin Protobuf dekodér `GtfsRtProtoDecoder`, `GtfsRtRealtimeProvider`, `GbfsBikeshareProvider`, `ElevatorOutageProvider`, `BrnoRealtimeVehicleProvider`, `BrnoServiceAlertProvider` a `SchedulePositionInterpolator`.
- **`:feature:search`** — Jednotná domovská A→B karta, `GpsRegionMatcher`, výsledky s obojsmerným infinite scrollom a 25s tichým live refreshom, Metrópoli detail spojenia s 1-tap prechodom na vozidlo na mape, `CommuteWatchWorker` a `TripCompanionService` + Wear OS.
- **`:feature:departures`** — Tabuľa odchodov (15s auto-refresh), `TripTimelineSheet` s auto-scrollom na aktuálnu zastávku a zastávkové cestovné poriadky.
- **`:feature:map`** — MapLibre Native mapa, `TransitBaseMapStyler`, klastrovanie vozidiel podľa zoomu, 60 FPS `VehicleMotionAnimator`, `RoutePathGeometry` (offline `shapes` + OSRM/BRouter `rail`), GBFS bicykle a 3-stavové spodné panely.
- **`:feature:regions`** — Onboarding, `OfflineSchemasScreen` (`PdfRenderer`), Správca regiónov, Nastavenia a `ApkSelfUpdater`.
- **`:feature:widget`** — Jetpack Glance widgety `NextDeparturesWidget` (so živými GTFS-RT meškaniami a 1-tap refreshom) a `QuickHomeWidget`.

---

## Technologický stack

| Oblasť | Technológia |
| :--- | :--- |
| **Jazyk a UI** | Kotlin `2.2.10`, Jetpack Compose (BOM `2026.02.01`), Material 3 |
| **Lokálne dáta** | Room `2.8.5` (`app_meta.db` v6), natívny SQLite `OPEN_READONLY` + FTS4 (`region_*.db`) |
| **Routing** | Vlastný pure-Kotlin offline RAPTOR & Reverse-RAPTOR |
| **Mapa** | MapLibre Native `12.3.1` + OpenFreeMap Liberty (`TransitBaseMapStyler`) |
| **Sieť & Realtime** | Ktor `3.1.2` (OkHttp `4.12.0`), Kotlinx Serialization `1.9.0`, vlastný GTFS-RT Protobuf dekodér |
| **Pozadie & Widgety** | WorkManager `2.12.0`, Jetpack Glance `1.1.1`, Koin `4.0.4`, Quick Settings Tile |
| **Build & CI/CD** | AGP `9.5.3`, compileSdk/targetSdk `36`, minSdk `26`, R8 minifikácia, ABI splity, GitHub Actions |

---

## Prepojenie s `transit-data-pipeline`

Predbudované regionálne databázy (`.db.gz`), samostatný validovaný GTFS archív pre MHD Trenčín (`mhd_trencin_gtfs.zip`) a centralizovaný `manifest.json` generuje každú noc bezplatná GitHub Actions pipeline v repozitári [`SomPanSveta/transit-data-pipeline`](https://github.com/SomPanSveta/transit-data-pipeline) (release `data-v1`).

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
- **Release APK (CI/CD):** Pri každom pushi na `main` a každom tage `v*` spustí [`.github/workflows/android-ci.yml`](.github/workflows/android-ci.yml) všetky testy, zostaví podpísaný R8 `arm64-v8a` APK a publikuje GitHub Release.
