# Architecture Decision Record (ADR) — CellSense

- **Proyek:** `CellSense` (`com.cellsense.app`)
- **Versi Aplikasi:** `1.0.1` (`versionCode = 2`)
- **Status:** Accepted
- **Terakhir Diperbarui:** `2026-12-28` (`main` @ `94188a1`)

> Dokumen ini merangkum keputusan arsitektur, teknologi, pola desain, tradeoff, dan filosofi teknis repositori `CellSense`, dan dijaga sinkron dengan ADR lintas sesi di `codebase-memory-mcp`.

---

## PURPOSE

`CellSense` (`com.cellsense.app`, `versionName = "1.0.1"`, `versionCode = 2`) adalah aplikasi Android pemantau baterai, telemetri daya, dan analitik kesehatan baterai yang sepenuhnya **offline-first** (`android:allowBackup="false"`). Seluruh pembacaan listrik dan termal (`BatteryManager`, broadcast `ACTION_BATTERY_CHANGED`), estimasi kapasitas berbasis Coulomb, riwayat sesi pengisian/pengosongan, serta atribusi pemakaian daya per aplikasi (`UsageStatsManager`) diproses dan disimpan 100% lokal di perangkat tanpa server backend, iklan, maupun pelacak pihak ketiga. Aplikasi juga menyediakan dukungan dwibahasa (`English` / `Bahasa Indonesia`), tema (`System` / `Light` / `Dark`), satuan suhu (`°C` / `°F`), kalibrasi perangkat (`currentScaleMode`, `currentPolarityMode`, `dualCellMultiplier`, override kapasitas desain), serta **home screen widget** pemantauan baterai.

## STACK

- **Platform & Build:** Min SDK `26`, Target SDK `36`, Compile SDK `37`, Kotlin `2.3.21`, JVM Target `21`, Android Gradle Plugin `9.4.0`, KSP `2.3.14`. Menggunakan Gradle Version Catalog (`gradle/libs.versions.toml`), `TYPESAFE_PROJECT_ACCESSORS`, dan composite build `build-logic` (`cellsense.android.application`, `cellsense.android.library`, `cellsense.android.compose`, `cellsense.android.feature`, `cellsense.android.hilt`, `cellsense.android.room`, `cellsense.kotlin.jvm`).
- **Compiler Flags:** `-Xexplicit-backing-fields`, `-Xannotation-default-target=param-property`, `-opt-in=kotlinx.coroutines.ExperimentalCoroutinesApi`.
- **UI & Navigasi:** Jetpack Compose (BOM `2026.09.00`), Material 3, Navigation 3 (`1.2.2`, `navigation3-runtime`, `navigation3-ui`, `lifecycle-viewmodel-navigation3`), `HorizontalPager`, `kotlinx-collections-immutable` (`0.4.0`), `kotlinx-serialization-json` (`1.13.0`), `androidx-core-splashscreen` (`1.2.0`), `androidx-appcompat` (`1.7.1`, untuk `AppCompatDelegate.setApplicationLocales`).
- **Home Screen Widget:** Jetpack Glance `1.2.0` (`androidx.glance:glance`, `androidx.glance:glance-appwidget`), `SizeMode.Responsive`, `providePreview` / `setWidgetPreviews` (API 35+) dengan fallback XML `previewLayout`.
- **DI & Konkurensi:** Hilt (`2.60.1`), `androidx.hilt` (`1.4.0` untuk ViewModel Compose & Hilt Work), `javax.inject` (`1`), Kotlin Coroutines (`1.11.0`), `androidx.lifecycle` (`2.11.1`, termasuk `lifecycle-service`).
- **Persistensi & Background:** Room (`2.8.5`, `exportSchema = true`, database `cellsense_telemetry.db` versi `2`), DataStore Preferences (`1.3.0`, termasuk `cellsense_widget_config` per instance widget), WorkManager (`2.12.0`, inisialisasi kustom via `Configuration.Provider` + `HiltWorkerFactory` dengan menghapus `WorkManagerInitializer` bawaan di manifest).
- **Build Types & Testing:** `debug`, `release` (R8 `isMinifyEnabled = true`, `isShrinkResources = true`), dan `benchmark` (non-debuggable turunan `release` dengan debug signing). Pengujian: JUnit `4.13.2`, MockK `1.14.12`, Turbine `1.2.0`, Robolectric `4.18.1`, `room-testing`, `work-testing`, Compose UI Test, serta tes regresi visual Roborazzi (`1.78.0`, snapshot di `src/test/snapshots`).

## ARCHITECTURE

Proyek terdiri dari **17 modul Gradle** yang dibagi menjadi 4 lapisan:

1. **App Shell (`:app`)**
   - `CellSenseApplication` (`@HiltAndroidApp`, `Configuration.Provider`): mengonfigurasi `HiltWorkerFactory`, menjadwalkan `DataRetentionWorker`, dan menerbitkan generated widget preview (rate-limited `1× / 24 jam`).
   - `MainActivity` (`AppCompatActivity`): splash gate hingga DataStore siap (timeout pengaman `350` ms), permintaan izin `POST_NOTIFICATIONS` (Android 13+), sinkronisasi preferensi monitor & locale (`en` / `id`), `enableEdgeToEdge`, status `uiActive`, serta penanganan deep-link widget (`onCreate` / `onNewIntent`).
   - `AppearanceTransitionHost` & `AppearanceTransitionPolicy`: menangani transisi pergantian tema/bahasa dan warna system bar.
   - `CellSenseAppShell` & `CellSenseNavKeys`: `Scaffold` dan `CellSenseBottomNavBar` dibatasi di dalam `entry<HomeRoute>` dengan `HorizontalPager` 4 tab (`Home`, `History`, `Usage`, `Settings`). Navigasi detail (`VoltageRoute`, `CurrentRoute`, `WattageRoute`, `TemperatureRoute`, `DischargeRoute`, `HealthRoute`, `AppUsageDetailRoute`) dijalankan di `NavDisplay` (lebar maks `520.dp`, animasi slide `300` ms atau `0` ms saat `reducedMotion`) dengan `rememberSaveableStateHolderNavEntryDecorator` dan `rememberViewModelStoreNavEntryDecorator`. Mendukung navigasi langsung dari `WidgetDeepLinkTarget`.

2. **Feature Layer (`:feature:*`, 7 modul)**
   - `:feature:home`, `:feature:metrics` (`Voltage`, `ElectricCurrent`, `Wattage`, `Temperature`), `:feature:sessions` (`Discharge`, `Health`), `:feature:history`, `:feature:usage` (`Usage`, `AppUsageDetail`), `:feature:settings`: menerapkan `cellsense.android.feature`, hanya bergantung pada `:core:common`, `:core:model`, `:core:domain`, `:core:designsystem`, dan `:core:ui`.
   - `:feature:widget`: menerapkan `cellsense.android.library`, `cellsense.android.hilt`, dan `org.jetbrains.kotlin.plugin.compose` dengan dependensi Glance `1.2.0` (tanpa dependensi langsung ke `:core:data`, `:core:database`, atau `:core:telemetry`). Menyediakan 6 preset picker (`4×1`, `2×2`, `4×2`, `2×3`, `4×4 Sessions & Health`, `4×4 App Drain`), `BaseCellSenseTelemetryWidget` dengan 6 subclass konkret, `WidgetChartBitmapRenderer`, `WidgetStateBuilder`, `WidgetUpdateCoordinator` (`@Binds WidgetRefresher`), `WidgetPreferencesStore`, `RefreshWidgetAction`, `WidgetConfigActivity`, dan `CellSenseWidgetEntryPoint` (`@EntryPoint`).

3. **Core Domain & Shared (`:core:model`, `:core:domain`, `:core:common`)**
   - `:core:model` (murni Kotlin JVM): model domain immutable (`BatterySnapshot`, `TelemetrySample`, `ChargingSession`, `DischargeSession`, `HealthMeasurement`, `HealthSummary`, `DailyScreenUsage`, `AppUsageDrain`, `UserPreferences`, `DeviceCalibration`, dll.).
   - `:core:domain` (murni Kotlin JVM): kontrak `BatteryHardwareSource`, `ForegroundAppSource`, `TelemetryMonitorController`, `BatteryTelemetryRepository`, `SessionRepository`, `UsageRepository`, `SettingsRepository`, `WidgetRefresher`, serta use case `ObserveHistoryFeedUseCase`, `ObserveDischargeDetailUseCase`, dan `ObserveUsageDashboardUseCase`.
   - `:core:common`: `DispatcherModule` (`@IoDispatcher`, `@DefaultDispatcher`, `@ApplicationScope`), `WidgetDeepLinkContract` (`WidgetDeepLinkTarget` allowlist), serta utilitas matematika murni (`OemCurrentNormalizer`, `CoulombHealthCalculator`, `EmaFilter`, `LttbDownsampler`, `RateAndLifeEstimator`).

4. **Core Infrastructure & UI (`:core:database`, `:core:datastore`, `:core:telemetry`, `:core:data`, `:core:designsystem`, `:core:ui`)**
   - `:core:database`: `CellSenseDatabase` versi `2` (`MIGRATION_1_2`) dengan 6 entitas (`telemetry_samples`, `charging_sessions`, `discharge_sessions`, `health_measurements`, `daily_screen_usage`, `app_drain_daily`) dan 3 DAO (`TelemetryDao`, `SessionDao`, `UsageDao`).
   - `:core:datastore`: `PreferencesDataSource` untuk preferensi tampilan, parameter kalibrasi, `accumulated_charged_mah`, flag seeding siklus, dan status izin/alert.
   - `:core:telemetry`: `BatteryMonitorService` (`LifecycleService`, `FOREGROUND_SERVICE_TYPE_SPECIAL_USE`, `START_STICKY`), `BootCompletedReceiver` (`ACTION_BOOT_COMPLETED`, `ACTION_MY_PACKAGE_REPLACED` via `goAsync()`), `UiActivityTracker`, `AndroidTelemetryMonitorController`, `AndroidBatteryDataSource` + `CoulombReferenceTracker`, `AndroidForegroundAppSource` + `UsageEventsReplayEngine`, `SessionStateMachine`, `TelemetryWriteBuffer`, dan `TelemetryModule` (`@Binds`).
   - `:core:data`: `OfflineFirstBatteryRepository`, `DefaultSessionRepository`, `DefaultUsageRepository`, `DefaultSettingsRepository`, `EntityMappers`, `DataModule` (`@Binds`), dan `DataRetentionWorker` (`@HiltWorker`).
   - `:core:designsystem`: `CellSenseTheme` (warna, tipografi, shapes, spacing, `CellSenseMotion`, `LocalReducedMotion`), `CellSenseIcons`, `LabCards`, `LabCharts`, `SegmentedBatteryGauge`, `ExpressivePillGroup`, `CellSenseLoadingIndicator`.
   - `:core:ui`: `TelemetryFormatters`, `AccessibilityModifiers`, `SystemPermissionNavigator`, dan string resource dwibahasa (`en` / `in`), termasuk seluruh string widget & konfigurator.

### Alur Data Utama

- **Capture & Persist:** `AndroidBatteryDataSource` memantau broadcast dan tick adaptif (`1_000L` ms UI aktif, `15_000L` ms layar nyala background, `60_000L` ms layar mati) -> normalisasi `OemCurrentNormalizer` -> transisi `SessionStateMachine` (sesi charge/discharge, partisi screen-on/off, pengukuran kesehatan saat penuh/lepas charger, gap bridging Coulomb) -> batching `TelemetryWriteBuffer` (dedup `< 4_000L` ms, flush `12` item atau `30_000L` ms, retry queue maks `600`) -> persist ke Room; potongan penggunaan aplikasi direkam ke `UsageRepository`.
- **Read & UI (UDF):** `OfflineFirstBatteryRepository` menggabungkan `liveRingBuffer` in-memory (maks `240` sampel, `shareIn(WhileSubscribed(5_000L), replay = 1)`) dengan `Flow` Room dan `LttbDownsampler` (`180` titik live/session, `220` titik history) -> ViewModel memancarkan `StateFlow<UiState>` ke Compose UI.
- **Widget Update & Deep-Link:** `BatteryMonitorService`, `DefaultSettingsRepository`, dan `DefaultSessionRepository` memberi tahu `WidgetRefresher` (`WidgetUpdateCoordinator`). Koordinator langsung *early return* jika 0 widget terpasang, menahan tick saat layar mati, men-throttle tick layar menyala setiap `45` detik, dan langsung menyegarkan pada perubahan status/level/preferensi/sesi atau tombol refresh manual (`RefreshWidgetAction`). Tap zona widget mengirim `ACTION_OPEN_WIDGET_ROUTE` berisi `WidgetDeepLinkTarget` yang divalidasi allowlist.
- **Retensi Data:** `DataRetentionWorker` berjalan periodik tiap `12` jam (`setRequiresBatteryNotLow(true)`): tier `0` (> `24` jam) diringkas menjadi bucket `1` menit (tier `1`), tier `1` (> `7` hari) diringkas menjadi bucket `15` menit (tier `2`), dan seluruh sampel, sesi, serta data usage > `31` hari dihapus.

### Observasi Graf `codebase-memory-mcp`

- `243` file ter-index (`2451` nodes, `10742` edges) setelah penambahan `:feature:widget`.
- Tidak ada siklus ketergantungan antar modul aplikasi (`cycles_total = 1` sebelumnya hanya artefak pemanggilan extension di `build-logic`).
- `3` file tetap berstatus `parse_partial` akibat sintaks Kotlin 2.3 `-Xexplicit-backing-fields` dan `gradlew`.

## PATTERNS

- **Clean Architecture & Dependency Inversion:** Fitur hanya melihat antarmuka di `:core:domain`; binding implementasi konkret dipusatkan di `DataModule`, `TelemetryModule`, dan `WidgetModule` via Hilt `@Binds`. Akses dependensi dari komponen non-Hilt (`GlanceAppWidget` / `ActionCallback`) menggunakan `@EntryPoint` (`CellSenseWidgetEntryPoint`).
- **Centralized Gradle Convention Plugins:** Konfigurasi SDK, compiler flags, Compose, Hilt, Room schema export, Kotlin Serialization, dan Roborazzi dikelola di `build-logic` untuk menjaga konsistensi semua modul.
- **Injectable Dispatchers & Scopes:** Seluruh modul memakai `@IoDispatcher`, `@DefaultDispatcher`, dan `@ApplicationScope` agar mudah diuji dan tidak bergantung pada dispatcher statis.
- **Kotlin 2.3 Explicit Backing Fields:** Digunakan pada properti `StateFlow` (seperti di `UiActivityTracker`) untuk menghilangkan pasangan backing field `_state` / `state`.
- **Distinct `GlanceAppWidget` Subclasses + R8 Keep Rule:** Setiap preset widget memakai subclass konkret terpisah dari `BaseCellSenseTelemetryWidget` (beserta rule `-keep` untuk mencegah R8 *horizontal class merging*) karena `GlanceAppWidget.updateAll()` mencocokkan sesi berdasarkan `this.javaClass`.
- **Glance 10-Child Safe Layout:** Menghindari `Spacer` pada `Row`/`Column` yang padat dan menggantinya dengan `padding` langsung serta pengelompokan container agar tidak melewati batas template 10 child `RemoteViews`.
- **Defensive Hardware Normalization:** `OemCurrentNormalizer` menyaring sentinel invalid (`Int.MIN_VALUE`, `Long.MIN_VALUE`), mendeteksi quirk satuan mA-sebagai-µA (heuristik Samsung + verifikasi `CoulombReferenceTracker`), menormalkan polaritas (`+` charging / `-` discharging), dan menerapkan `dualCellMultiplier` (`1x` / `2x`).
- **Write Batching & Gap Bridging:** `TelemetryWriteBuffer` mengurangi penulisan flash disk, sementara `SessionStateMachine` menjembatani celah Doze/kill (`5` menit–`12` jam) berbasis delta `chargeCounterUah` jika perangkat tetap off-charger.
- **Atomic Tiered Compaction:** `DataRetentionWorker` mengganti baris lama dengan baris hasil rata-rata secara atomik melalui `telemetryDao.replaceSamples`.
- **Accessibility & Motion Awareness:** Membaca `ANIMATOR_DURATION_SCALE` via `LocalReducedMotion`, membatasi lebar UI tablet/foldable (`520.dp`), menggunakan font sistem pada teks widget agar skala font & TalkBack native bekerja, serta memberi `contentDescription` bermakna pada bitmap gauge/sparkline.
- **Multi-layer Testing:** `43` file test mencakup math/state machine/buffer, migrasi Room, `DataRetentionWorker`, repository, widget state/coordinator/bitmap/deep-link, perilaku navigasi/pager, ViewModel (`MockK` + `Turbine`), dan screenshot regression (`Roborazzi` + `Robolectric`).

## TRADEOFFS

- **Foreground Service (`specialUse`) vs. WorkManager-only:** `BatteryMonitorService` diperlukan untuk resolusi 1 detik saat UI aktif dan pemisahan akurat screen-on/off serta drain per aplikasi; konsekuensinya membutuhkan notifikasi permanen, izin `FOREGROUND_SERVICE_SPECIAL_USE`, dan mitigasi pembatasan baterai OEM (`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, query paket MIUI PowerKeeper/SecurityCenter, serta gap bridging).
- **Font Sistem di Widget vs. Bitmap `Barlow Semi Condensed`:** `RemoteViews` tidak mendukung `res/font` kustom lintas proses; memilih `sans-serif-condensed` bawaan sistem menjaga TalkBack, skala font dinamis, dan memori `RemoteViews`, dengan kompromi sedikit perbedaan karakter huruf dibanding layar dalam aplikasi.
- **Offscreen Bitmap Gauge/Sparkline vs. XML Statis:** Bitmap `Canvas` yang dibatasi ketat (`≤ 960 × 320 px`, terukur `649 KB` `views_bitmap_memory` per widget) mempertahankan estetika laboratorium CellSense (`SegmentedBatteryGauge` & kurva LTTB 6 jam), namun memerlukan pengawasan anggaran memori saat menambah ukuran widget baru.
- **Refleksi Private API `PowerProfile`:** `detectDesignCapacityMah()` mengakses `com.android.internal.os.PowerProfile` demi mendeteksi kapasitas pabrik saat API publik tidak tersedia; konsekuensinya rawan dibatasi OEM atau versi Android mendatang, sehingga dibungkus `runCatching` dengan fallback override manual.
- **Downsampling Bertingkat vs. Raw Data Permanen:** Mereduksi data >24 jam ke `1` menit dan >7 hari ke `15` menit (retensi `31` hari) menjaga ukuran DB dan kecepatan kueri, dengan konsekuensi hilangnya detail lonjakan sub-menit pada riwayat lama.
- **Dual Polling Stream (`liveSnapshot` vs. `BatteryMonitorService`):** `OfflineFirstBatteryRepository.liveSnapshot` melakukan polling `1_000L` ms selama ada subscriber UI (`WhileSubscribed(5_000L)`), terpisah dari loop adaptif service. Ini mempermudah pemisahan UI live vs. pencatat latar belakang, namun menambah sedikit pembacaan redundan saat UI aktif.
- **In-memory `TelemetryWriteBuffer`:** Menghemat I/O flash dan baterai, tetapi penghentian paksa proses (*SIGKILL*) di luar `onDestroy` berisiko menghilangkan hingga `12` sampel yang belum di-flush.
- **Roborazzi + Robolectric vs. Instrumented Tests:** Memberikan verifikasi visual & unit yang cepat tanpa emulator, namun belum menggantikan pengujian perangkat keras nyata untuk quirk HAL `BatteryManager`, `UsageStatsManager`, launcher OEM (mis. HyperOS POCO Launcher), dan perilaku Doze.
- **Experimental `-Xexplicit-backing-fields`:** Menyederhanakan penulisan `StateFlow`, tetapi masih memicu `parse_partial` pada parser statis berbasis tree-sitter (seperti pada `UiActivityTracker`).

## PHILOSOPHY

- **Privacy-by-Design & Offline-First:** Zero backend, zero trackers, zero ads, dan `allowBackup="false"`—seluruh telemetri sepenuhnya milik perangkat pengguna.
- **Honest Local Telemetry:** Mengakui ketidaksempurnaan sensor Android dengan status `CALIBRATING`, ambang minimal `ΔSoC >= 20%` untuk validasi kapasitas kesehatan, pemisahan jelas sumber `SYSTEM_EVENTS` vs `SERVICE_TICKS`, indikator *stale* / `Monitor off` jujur pada widget, dan validasi silang estimasi waktu sistem terhadap model fisika CC/CV.
- **Performance-Conscious Rendering:** Menjaga UI dan widget tetap responsif serta hemat baterai lewat LTTB downsampling (`180`/`220` titik di app, `64` titik di sparkline widget), immutable collections, throttling ring buffer untuk rentang kasar (`1h`/`6h`), penundaan `beyondViewportPageCount` pada `HorizontalPager`, serta supresi update widget saat layar mati.
- **Strict Modularity & Maintainability:** Konvensi Gradle terpusat, domain murni JVM, batas ketergantungan searah antar modul, dan minim duplikasi melalui komponen/utilitas bersama di `:core:common`, `:core:designsystem`, dan `:core:ui`.
