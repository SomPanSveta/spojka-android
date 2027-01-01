# Zásady ochrany osobných údajov / Zásady ochrany osobních údajů / Privacy Policy

**Aplikácia / App:** Spojka – MHD a vlaky CZ/SK (`dev.spojka.transit`)  
**Dátum účinnosti / Effective date:** 2027-01-01  
**Vývojár / Developer:** SomPanSveta ([github.com/SomPanSveta/spojka-android](https://github.com/SomPanSveta/spojka-android))

---

## 🇸🇰 Slovenčina

**Spojka** rešpektuje vaše súkromie. Aplikácia je navrhnutá ako offline-first nástroj bez používateľských účtov, bez reklám a bez sledovacej analytiky.

### 1. Žiadne zhromažďovanie osobných údajov vývojárom
- Nevyžaduje registráciu ani prihlásenie.
- Neobsahuje reklamné SDK, reklamný identifikátor (AAID) ani analytické/sledovacie nástroje.
- Vývojár neprevádzkuje žiadny vlastný server na zhromažďovanie vašich osobných údajov alebo histórie ciest.

### 2. Poloha (voliteľné)
Povolenia `ACCESS_FINE_LOCATION` a `ACCESS_COARSE_LOCATION` sú voliteľné a používajú sa **výlučne lokálne vo vašom zariadení** na:
- vyhľadanie najbližších zastávok,
- automatické rozpoznanie vhodného dopravného regiónu,
- vycentrovanie mapy na vašu aktuálnu polohu,
- upozornenie na blížiaci sa výstup alebo prestup počas aktívneho sledovania spoja (*„Idem týmto spojom“*).

Vaša poloha sa neukladá na servery vývojára ani sa nepredáva tretím stranám. Pri voliteľnom hľadaní adries cez OpenStreetMap (Photon / Nominatim) sa odosiela iba zadaný textový dotaz a približný obdĺžnik (bbox) zvoleného regiónu — nie vaša presná GPS poloha.

### 3. Notifikácie a služba na popredí (voliteľné)
Povolenia `POST_NOTIFICATIONS`, `FOREGROUND_SERVICE_SPECIAL_USE` a `VIBRATE` sa používajú len na funkcie, ktoré sami aktivujete:
- jednorazové pripomienky odchodu (5 / 10 min pred odchodom),
- dochádzkový strážca (*Commute Watch*) pre vami pripnuté trasy,
- živé sledovanie spoja (*„Idem týmto spojom“*) s vibračným upozornením pred výstupom alebo prestupom.

### 4. Lokálne úložisko v zariadení
Stiahnuté offline databázy cestovných poriadkov (GTFS SQLite), obľúbené zastávky, skratky *Domov / Práca*, história hľadania a nastavenia zostávajú uložené výlučne vo vašom zariadení. Odinštalovaním aplikácie alebo vymazaním údajov aplikácie v systéme Android sa všetky dáta odstránia.

### 5. Siete a služby tretích strán (iba na čítanie verejných dát)
Pri pripojení na internet aplikácia komunikuje len s nasledujúcimi verejnými zdrojmi:
- **OpenFreeMap (`tiles.openfreemap.org`)** – vektorové mapové podklady a štýl mapy,
- **OpenStreetMap Photon / Nominatim** – voliteľné geokódovanie ulíc a adries pri písaní do vyhľadávania,
- **Verejné otvorené dáta dopravcov (GTFS / GTFS-RT)** – napr. KORDIS/IDS JMK, PID/Golemio, IDS BK, ŽSR/ZSSK a ďalší dopravcovia,
- **GitHub Releases** – sťahovanie pripravených offline balíčkov cestovných poriadkov (a v GitHub APK verzii aj kontrola aktualizácií aplikácie; verzia z Google Play self-update neobsahuje),
- **Google Play Billing** *(iba verzia z Google Play)* – voliteľné predplatné a jednorazové nákupy **Spojka+** spracováva priamo spoločnosť Google v súlade so [Zásadami ochrany súkromia Google](https://policies.google.com/privacy). Vývojár nedostáva vaše platobné údaje.

### 6. Nezávislosť od štátnych orgánov
Spojka je nezávislá aplikácia založená na verejne dostupných otvorených dopravných dátach. Nie je prepojená so žiadnym štátnym úradom ani dopravným podnikom.

### 7. Kontakt a vaše práva
V prípade otázok alebo podnetov k ochrane súkromia nás kontaktujte cez [GitHub Issues](https://github.com/SomPanSveta/spojka-android/issues) *(príp. na kontaktnom e-maile vývojára uvedenom pri aplikácii v Obchode Google Play)*.

---

## 🇨🇿 Čeština

**Spojka** respektuje vaše soukromí. Aplikace je navržena jako offline-first nástroj bez uživatelských účtů, bez reklam a bez sledovací analytiky.

- **Žádný sběr osobních údajů vývojářem:** nevyžaduje účet, neobsahuje reklamní SDK, AAID ani analytické nástroje; vývojář neprovozuje žádný server pro sběr historie cest ani polohy.
- **Poloha (volitelně):** oprávnění `ACCESS_FINE_LOCATION` a `ACCESS_COARSE_LOCATION` slouží pouze lokálně v zařízení pro nejbližší zastávky, výběr regionu, zobrazení polohy na mapě a upozornění na výstup při sledování cesty (*„Jedu tímto spojem“*).
- **Notifikace a služba na popředí (volitelně):** `POST_NOTIFICATIONS`, `FOREGROUND_SERVICE_SPECIAL_USE` a `VIBRATE` se využívají pouze pro vámi spuštěné připomínky odjezdu, hlídač dojíždění a živé sledování cesty.
- **Lokální úložiště:** stažené offline jízdní řády, oblíbené zastávky, zkratky *Domů / Práce*, historie hledání a nastavení zůstávají výhradně ve vašem zařízení.
- **Služby třetích stran:** pouze pro čtení veřejných dat – OpenFreeMap (`tiles.openfreemap.org`), volitelné geokódování OpenStreetMap (Photon / Nominatim), otevřené GTFS/GTFS-RT zdroje dopravců (KORDIS/IDS JMK, PID/Golemio, IDS BK, ŽSR/ZSSK aj.), GitHub Releases (offline balíčky jízdních řádů) a ve verzi pro Google Play volitelné platby přes **Google Play Billing** podle zásad společnosti [Google](https://policies.google.com/privacy).
- **Nezávislá aplikace:** Spojka není oficiální aplikací žádného státního orgánu ani dopravního podniku a využívá veřejně dostupná otevřená data.
- **Kontakt:** [GitHub Issues](https://github.com/SomPanSveta/spojka-android/issues) nebo kontaktní e-mail vývojáře uvedený v Google Play.

---

## 🇬🇧 English

**Spojka – MHD a vlaky CZ/SK** (`dev.spojka.transit`) is an independent, offline-first public transit application for Slovakia and the Czech Republic.

### 1. Data We Collect
We do **not** require an account, do **not** show ads, do **not** use the Android Advertising ID, and do **not** operate any developer backend that collects, stores, or sells personal data.

### 2. Optional Permissions
- **Location (`ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`):** used strictly on-device to show nearby stops, detect the active transit region, center the map, and trigger user-initiated alight/transfer alerts during active trip tracking (*Trip Companion*). Your exact GPS coordinates are never sent to any developer server.
- **Notifications, Vibration & Foreground Service (`POST_NOTIFICATIONS`, `VIBRATE`, `FOREGROUND_SERVICE_SPECIAL_USE`):** used solely for user-initiated departure reminders, Commute Watch alerts on pinned routes, and the ongoing *Trip Companion* navigation notification.

### 3. On-Device Storage
Downloaded offline GTFS SQLite timetable databases, favorites, Home/Work shortcuts, search history, and settings are stored exclusively on your device. Uninstalling the app or clearing app storage removes all local data.

### 4. Third-Party Services
When online, the app fetches read-only public data from:
- **OpenFreeMap** (`tiles.openfreemap.org`) for vector map tiles and style JSON;
- **OpenStreetMap Photon / Nominatim** for optional street/address search (only the typed text query and active region bounding box are sent);
- **Public transit open-data & GTFS-RT feeds** (e.g., KORDIS/IDS JMK, PID/Golemio, IDS BK, ŽSR/ZSSK, and other CZ/SK operators);
- **GitHub Releases** for prebuilt offline timetable packages (the Google Play build removes `REQUEST_INSTALL_PACKAGES` and never self-updates);
- **Google Play Billing** (Google Play flavor only) for optional **Spojka+** subscriptions or one-time purchases, handled directly by Google under the [Google Privacy Policy](https://policies.google.com/privacy).

### 5. Non-Government Disclaimer
Spojka is an independent developer project built on publicly available open transit data. It is not affiliated with, endorsed by, or representing any government agency or public transit authority.

### 6. Contact
For privacy questions or requests, please open an issue at [github.com/SomPanSveta/spojka-android/issues](https://github.com/SomPanSveta/spojka-android/issues) or use the developer contact email listed on the Google Play Store page.
