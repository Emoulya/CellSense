 <div align="center">

# CellSense

**Offline-first Android battery telemetry, power analytics, and health monitoring built with Jetpack Compose & Clean Architecture.**

<img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="160" alt="CellSense Logo" />

[English](#english) | [Bahasa Indonesia](#bahasa-indonesia)

</div>

---

## English

### Overview

**CellSense** (`com.cellsense.app`) is a privacy-focused, offline-first Android battery monitor and telemetry lab. All measurements, Coulomb-based capacity estimates, charging/discharging sessions, and per-app battery attribution stay 100% on your device—with zero ads, zero cloud telemetry, and zero third-party trackers.

### Key Features

- **Home & Live Fuel Gauge**
  - Segmented battery level bar, charging/discharging state indicator, and live cell voltage (`mV`/`V`), normalized electric current (`mA`), power (`W`), and battery temperature (`°C`/`°F`).
  - EMA-smoothed charging/discharging rate and remaining time estimates, dual-axis charging/discharging profiles, and quick cards for the active discharge session and battery health.
- **Interactive Metric Detail Lab (`Voltage`, `Electric Current`, `Wattage`, `Temperature`)**
  - Live-updating Canvas charts across `1m`, `10m`, `1h`, and `6h` windows with LTTB downsampling (`180`-point cap) and touch scrubbing (`Average` / `Minimum` / `Maximum` summaries).
  - Separate `Charging` and `Discharging` series on `Electric Current`, and calibrated thermal zones (`< 15°C`, `15–35°C`, `35–42°C`, `> 42°C`) on `Temperature`.
- **Discharge Session & Battery Health**
  - Detailed active/latest discharge session breakdown (screen-on vs. screen-off drain rates and active/mixed/standby profile).
  - Honest local Coulomb-counter health calibration using hardware `PowerProfile` detection or manual design capacity override, persistent charge cycle tracking, and calibration progress over sessions.
- **History & Charging Sessions**
  - `7 days` and `1 month` interactive telemetry trends (`Level`, `Power`, `Temp`) with shaded charging interval bands and expandable historical charging session cards.
- **App Usage Attribution**
  - `7-day` interactive bar chart plus daily **By drain** and **By time** app breakdown backed by Android `UsageStatsManager` + live power telemetry.
  - Per-app detail page showing screen time, share of screen time, estimated battery consumption (`mAh`), app opens, last used timestamp, drain rate in use, and hourly activity chart.
- **Home Screen Widgets (`:feature:widget`, Jetpack Glance `1.2.0`)**
  - Six responsive widget presets (`4×1`, `2×2`, `4×2`, `2×3`, `4×4 Sessions & Health`, and `4×4 App Drain`) with live segmented gauge / LTTB sparkline bitmaps, tap-to-open deep links, and per-instance `WidgetConfigActivity` (theme & background opacity).
- **Settings & Personalization**
  - In-app language switcher (`English` / `Bahasa Indonesia`, defaulting to device locale on first launch), theme selector (`System` / `Light` / `Dark`), temperature unit (`°C` / `°F`), current polarity & scale calibration (`Auto` / `Standard` / `Inverted`), dual-cell series multiplier (`1x` / `2x`), background monitor toggle, and local data management.

### Permissions

| Permission | Purpose |
| :--- | :--- |
| `FOREGROUND_SERVICE` & `FOREGROUND_SERVICE_SPECIAL_USE` | Keeps the 1-second battery telemetry logger (`BatteryMonitorService`) active while monitoring is enabled. |
| `POST_NOTIFICATIONS` | Displays the ongoing live battery status notification while the foreground monitor runs (Android 13+). |
| `RECEIVE_BOOT_COMPLETED` | Automatically resumes battery telemetry logging after device reboot when background monitoring is enabled. |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Optionally lets users exempt CellSense from aggressive Doze/OEM background killing so continuous telemetry stays reliable. |
| `PACKAGE_USAGE_STATS` *(optional)* | Reads local `UsageEvents` (`UsageStatsManager`) to calculate foreground screen time and attribute per-app battery drain. |

### Architecture & Tech Stack

- **Multi-module Clean Architecture (17 Gradle modules)**
  - `:app` — Application shell, Navigation 3 routes, splash & theme/locale host
  - `:core:model`, `:core:common`, `:core:domain` — Domain models, LTTB/EMA/Coulomb/drain-rate/session-energy math, repository contracts & use cases
  - `:core:database`, `:core:datastore`, `:core:telemetry`, `:core:data` — Room (`2.8.5`, schema v3), DataStore (`1.3.0`), `BatteryManager` / `UsageStatsManager` sources, `TelemetryWriteBuffer`, WorkManager retention worker
  - `:core:designsystem`, `:core:ui` — Custom Canvas lab charts, custom vector icons (`CellSenseIcons`), bilingual localized strings (`en` / `in`)
  - `:feature:home`, `:feature:metrics`, `:feature:sessions`, `:feature:history`, `:feature:usage`, `:feature:settings`, `:feature:widget`
  - `build-logic` — Gradle convention plugins & version catalog (`gradle/libs.versions.toml`)
- **Specifications & Libraries**
  - **Min SDK:** `26` (Android 8.0) · **Target SDK:** `36` · **Compile SDK:** `37`
  - **Language & Build:** Kotlin `2.3.21` · Android Gradle Plugin `9.4.0` · JVM Target `21`
  - **UI & Navigation:** Jetpack Compose (BOM `2026.09.00`), Material 3, Navigation 3 (`1.2.2`), Jetpack Glance (`1.2.0`)
  - **DI & Async:** Hilt (`2.60.1`), Kotlin Coroutines (`1.11.0`), WorkManager (`2.12.0`)
  - **Testing:** JUnit 4, MockK, Turbine, Robolectric, Roborazzi (`1.78.0`) screenshot regression tests

### Build & Test

```bash
# Run all unit tests
./gradlew testDebugUnitTest

# Verify Roborazzi screenshot baselines
./gradlew verifyRoborazziDebug

# Build debug / release APK
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease
```

> **Note on Release Signing:** Copy/create a local `keystore.properties` (excluded from Git via `.gitignore`) with `storeFile`, `storePassword`, `keyAlias`, and `keyPassword`, or supply `CELLSENSE_KEYSTORE_PATH`, `CELLSENSE_KEYSTORE_PASSWORD`, and `CELLSENSE_KEYSTORE_ALIAS` environment variables.

### License

Distributed under the [MIT License](LICENSE).

---

## Bahasa Indonesia

### Ringkasan

**CellSense** (`com.cellsense.app`) adalah aplikasi pemantau baterai dan analitik daya Android yang bekerja **100% lokal (offline-first)** dengan antarmuka Jetpack Compose. Seluruh sampel telemetri, estimasi kesehatan baterai berbasis Coulomb, riwayat sesi pengisian/pengosongan, serta rincian pemakaian daya per aplikasi diproses dan disimpan langsung di perangkat—tanpa iklan dan tanpa pelacakan pihak ketiga.

### Fitur Utama

- **Beranda & Fuel Gauge Langsung**
  - Bilah level baterai tersegmentasi, status pengisian/pengosongan, serta pembacaan langsung tegangan sel (`mV`/`V`), arus listrik ternormalisasi (`mA`), daya (`W`), dan suhu baterai (`°C`/`°F`).
  - Estimasi laju & sisa waktu berbasis EMA, grafik profil pengisian/pengosongan sumbu ganda, serta kartu ringkasan sesi pengosongan aktif dan kesehatan baterai.
- **Detail Metrik Interaktif (`Voltage`, `Electric Current`, `Wattage`, `Temperature`)**
  - Grafik Canvas langsung untuk rentang `1m`, `10m`, `1h`, dan `6h` dengan downsampling LTTB (maksimal `180` titik), geser sentuh (*scrubbing*), serta ringkasan `Average` / `Minimum` / `Maximum`.
  - Pemisahan seri `Charging` dan `Discharging` pada `Electric Current`, serta bilah zona termal terkalibrasi (`< 15°C`, `15–35°C`, `35–42°C`, `> 42°C`) pada `Temperature`.
- **Sesi Pengosongan & Kesehatan Baterai**
  - Rincian laju konsumsi saat layar nyala (*screen-on*) vs. layar mati (*screen-off*) serta profil `Active / Mixed / Standby`.
  - Kalibrasi kesehatan baterai lokal melalui integrasi Coulomb menggunakan deteksi kapasitas pabrik (`PowerProfile`) atau input kapasitas desain manual, pelacakan siklus pengisian persisten, dan progres kalibrasi antar sesi.
- **Riwayat & Sesi Pengisian**
  - Grafik tren `7 hari` dan `1 bulan` (`Level`, `Power`, `Temp`) lengkap dengan pita interval pengisian serta daftar riwayat sesi pengisian yang dapat diperluas.
- **Rincian Pemakaian Aplikasi (App Usage)**
  - Grafik batang `7 hari` serta daftar **Menurut daya (By drain)** dan **Menurut waktu (By time)** menggunakan `UsageStatsManager` Android dan telemetri daya perangkat.
  - Halaman detail tiap aplikasi berisi durasi layar, porsi screen time, estimasi konsumsi baterai (`mAh`), jumlah dibuka, terakhir digunakan, laju drain saat dipakai, dan grafik aktivitas.
- **Widget Layar Utama (`:feature:widget`, Jetpack Glance `1.2.0`)**
  - Enam preset widget responsif (`4×1`, `2×2`, `4×2`, `2×3`, `4×4 Sessions & Health`, dan `4×4 App Drain`) dengan bitmap segmented gauge / sparkline LTTB, *deep-link* langsung ke halaman detail, serta `WidgetConfigActivity` per instance (tema & opasitas latar).
- **Setelan & Personalisasi**
  - Pengalih bahasa di dalam aplikasi (`English` / `Bahasa Indonesia`, mengikuti bahasa sistem saat peluncuran pertama), tema (`Sistem` / `Terang` / `Gelap`), satuan suhu (`°C` / `°F`), kalibrasi polaritas & skala arus (`Auto` / `Standard` / `Inverted`), pengali sel ganda (`1x` / `2x`), kontrol layanan latar belakang, serta pengelolaan data lokal.

### Izin Aplikasi

| Izin | Kegunaan |
| :--- | :--- |
| `FOREGROUND_SERVICE` & `FOREGROUND_SERVICE_SPECIAL_USE` | Menjalankan layanan pencatat telemetri 1 detik (`BatteryMonitorService`) saat pemantauan latar belakang diaktifkan. |
| `POST_NOTIFICATIONS` | Menampilkan notifikasi status baterai aktif saat layanan pemantauan berjalan (Android 13+). |
| `RECEIVE_BOOT_COMPLETED` | Melanjutkan pencatatan telemetri otomatis setelah perangkat dinyalakan ulang jika pemantauan diaktifkan. |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Opsional untuk mengecualikan CellSense dari pembatasan Doze/OEM yang agresif agar pencatatan telemetri tetap kontinu. |
| `PACKAGE_USAGE_STATS` *(opsional)* | Membaca `UsageEvents` lokal (`UsageStatsManager`) untuk menghitung screen time dan estimasi konsumsi baterai per aplikasi. |

### Arsitektur & Teknologi

- **Clean Architecture Multi-Modul (17 modul Gradle)**
  - `:app` — Shell aplikasi, rute Navigation 3, splash screen, serta host tema & bahasa
  - `:core:model`, `:core:common`, `:core:domain` — Model domain, perhitungan LTTB/EMA/Coulomb/laju drain/energi sesi, antarmuka repository & use case
  - `:core:database`, `:core:datastore`, `:core:telemetry`, `:core:data` — Room (`2.8.5`, skema v3), DataStore (`1.3.0`), sumber `BatteryManager` & `UsageStatsManager`, `TelemetryWriteBuffer`, serta worker retensi WorkManager
  - `:core:designsystem`, `:core:ui` — Komponen grafik Canvas, ikon vektor kustom (`CellSenseIcons`), dan resource teks dwibahasa (`en` / `in`)
  - `:feature:home`, `:feature:metrics`, `:feature:sessions`, `:feature:history`, `:feature:usage`, `:feature:settings`, `:feature:widget`
  - `build-logic` — Convention plugin Gradle & Version Catalog (`gradle/libs.versions.toml`)
- **Spesifikasi & Pustaka**
  - **Min SDK:** `26` (Android 8.0) · **Target SDK:** `36` · **Compile SDK:** `37`
  - **Bahasa & Build:** Kotlin `2.3.21` · Android Gradle Plugin `9.4.0` · JVM Target `21`
  - **UI & Navigasi:** Jetpack Compose (BOM `2026.09.00`), Material 3, Navigation 3 (`1.2.2`), Jetpack Glance (`1.2.0`)
  - **DI & Asinkron:** Hilt (`2.60.1`), Kotlin Coroutines (`1.11.0`), WorkManager (`2.12.0`)
  - **Pengujian:** JUnit 4, MockK, Turbine, Robolectric, dan tes regresi visual Roborazzi (`1.78.0`)

### Cara Build & Pengujian

```bash
# Menjalankan seluruh unit test
./gradlew testDebugUnitTest

# Memverifikasi baseline screenshot Roborazzi
./gradlew verifyRoborazziDebug

# Membuild APK debug / release
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease
```

> **Catatan Release Signing:** Buat file lokal `keystore.properties` (sudah diabaikan oleh `.gitignore`) berisi `storeFile`, `storePassword`, `keyAlias`, dan `keyPassword`, atau gunakan environment variables `CELLSENSE_KEYSTORE_PATH`, `CELLSENSE_KEYSTORE_PASSWORD`, dan `CELLSENSE_KEYSTORE_ALIAS`.

### Lisensi

Didistribusikan di bawah [Lisensi MIT](LICENSE).
