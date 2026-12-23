<!-- prettier-ignore -->
<div align="center">

<img src="site/app_icon.png" width="120" alt="WuWaConfig logo">

# WuWaConfig

**Tingkatkan FPS · Atur grafis · Analisis perangkat · Pantau pity · Tetap privat**

*Terjemahan dibuat dengan bantuan AI — versi aslinya ada di [README.md](README.md).*

[![Release](https://img.shields.io/github/v/release/B3rr7/WuWa-Config-Android?label=Download&color=purple)](https://github.com/B3rr7/WuWa-Config-Android/releases)
[![Stars](https://img.shields.io/github/stars/B3rr7/WuWa-Config-Android?style=flat&logo=github)](https://github.com/B3rr7/WuWa-Config-Android/stargazers)
[![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.4.21-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![No telemetry](https://img.shields.io/badge/telemetry-none-4CAF50)](https://github.com/B3rr7/WuWa-Config-Android)
[![License](https://img.shields.io/badge/source%20license-MIT-blue)](LICENSE)

[English](README.md) · [Bahasa Indonesia](README_id.md) · [Tiếng Việt](README_vi.md)

WuWaConfig adalah perangkat Android gratis dan sumber terbuka yang membuat, mengoptimalkan,
dan menerapkan konfigurasi INI Unreal Engine untuk Wuthering Waves — tanpa root, tanpa PC,
tanpa telemetri.

[Fitur](#fitur) · [Mulai cepat](#mulai-cepat) · [Backend](#backend) · [Preset](#preset) · [Build](#membangun-dari-sumber) · [Arsitektur](#arsitektur)

</div>

---

> [!WARNING]
> **Penafian** — WuWaConfig **tidak berafiliasi dengan maupun didukung oleh Kuro Games atau
> Wuthering Waves**. Ini adalah alat buatan penggemar untuk tujuan edukasi dan riset.
> Alat ini hanya menyunting berkas konfigurasi lokal: tanpa injeksi kode, tanpa patching
> memori, tanpa perubahan protokol jaringan. Memodifikasi berkas game tetap bisa melanggar
> Ketentuan Layanan game. **Gunakan dengan risiko Anda sendiri.**

> [!IMPORTANT]
> **Aset game tidak berlisensi MIT.** Lisensi MIT hanya mencakup kode sumber dan dokumentasi
> asli WuWaConfig. Seni karakter, sprite, ikon, dan aset game Wuthering Waves lain yang
> dibundel bersama aplikasi atau situs (termasuk `app/src/main/assets/gacha_avatars/`,
> `app/src/main/assets/material_icons/`, `site/mall/`, dan citra di `site/screenshots/`)
> tetap milik Kuro Games dan pemegang haknya masing-masing. Tidak ada klaim kepemilikan atau
> lisensi; lihat [NOTICE](NOTICE).

> [!NOTE]
> **Hanya Android 8.0 (API 26) ke atas.** Tidak ada build iOS, dan tidak perlu PC, Mac, atau
> Linux — aplikasi ini mengimplementasikan protokol kabel ADB sendiri.

---

## Fitur

- **Generator konfigurasi** — menulis lima berkas INI (`Engine.ini`, `Scalability.ini`,
  `GameUserSettings.ini`, `DeviceProfiles.ini`, dan `Hardware.ini` bila opsinya aktif) yang
  disetel untuk chipset Anda di Snapdragon, Dimensity, Exynos, dan Tensor. Menetapkan
  `FullscreenMode=0` untuk menghindari bug viewport mode jendela Android.
- **Penilaian perangkat SmartBrain** — skor 0–100 dari tier GPU, RAM, resolusi, dukungan
  Vulkan, perilaku termal, dan frame drop yang tercatat, lalu dipetakan ke preset yang
  direkomendasikan.
- **8 preset kualitas** — `potato` → `cinematic`, masing-masing pada peringkat detail
  sendiri. Setiap tier benar-benar berbeda dalam screen percentage, resolusi shadow, SSR,
  mip bias, pengali streaming, view distance, LOD foliage, LOD bias, dan grass culling.
- **Basis data CVar** — 5.472 CVar engine ditambah 735 kunci termonitor. CVar yang berlebih,
  tidak dikenal, atau tidak berlaku di platform diberi komentar `; [CVarDB] <alasan>`. Mode
  terbatas membuang 31 CVar yang diketahui membuat build ini tidak stabil.
- **Deteksi generasi engine** — membaca banner `++UE4+…` / `++UE5+…` dari `Client.log` dan
  menonaktifkan CVar khusus UE5 yang tidak berefek pada build UE4.
- **Pelacak pity gacha** — seluruh 11 pool convene, tanpa batas jumlah pull yang dilacak,
  dengan status guaranteed/50-50 per banner dan prediksi 5★ berikutnya.
- **Statistik pertarungan & profil pemain** — mendekripsi dan mengurai `Client.log` untuk
  angka pertarungan, dodge, pergerakan, dan echo-skill, plus UID, server, dan tower yang
  hanya bisa dibaca.
- **Panduan build karakter** — login passport Kuro, pilihan akun dalam game, pemilihan
  karakter, dan build per karakter (gear terpasang plus rekomendasi resmi) dari API panduan
  milik Kuro sendiri.
- **Kalkulator material** — biaya progresi karakter dan senjata (level, ascension, dan level
  skill) dari tabel rujukan bersumber wiki, dengan total "Shell Credit".
- **Backup, restore & pemantau hash** — backup otomatis sebelum menulis, snapshot dan
  rekonsiliasi MD5 untuk bertahan saat game menulis ulang berkas di bawah Anda, dan
  pemulihan sekali sentuh.
- **Editor INI & penampil log** — editor monospace dengan diff baris, pencarian, dan
  verifikasi hash sebelum deploy; tampilan log berwarna dengan rotasi 5 MB.
- **Permukaan agen sistem** — 13 [AppFunctions](#appfunctions) hanya-baca sehingga asisten
  di perangkat dapat menanyakan preset, menganalisis log, dan membaca riwayat deploy.

<p align="center">
  <img src="site/screenshots/screen-01.webp?v=1.1.8" width="180" alt="Layar utama dengan status koneksi backend dan aksi cepat">
  <img src="site/screenshots/screen-02.webp?v=1.1.8" width="180" alt="Generator konfigurasi dengan skor SmartBrain dan pemilihan preset">
  <img src="site/screenshots/screen-03.webp?v=1.1.8" width="180" alt="Pelacak pity gacha dengan riwayat pull dan rincian kelangkaan">
  <img src="site/screenshots/screen-04.webp?v=1.1.8" width="180" alt="Profil pemain dengan level akun, progres musim, dan info perangkat">
  <img src="site/screenshots/screen-05.webp?v=1.1.8" width="180" alt="Analisis statistik pertarungan dengan kartu tempur dan eksplorasi">
  <img src="site/screenshots/screen-06.webp?v=1.1.8" width="180" alt="Layar tampilan dengan UI Style Engine dan palet warna">
  <img src="site/screenshots/screen-07.webp?v=1.1.8" width="180" alt="Karakter dengan roster tersinkron dari Kuro, senjata terpasang, dan resonance">
</p>

---

## Mulai cepat

1. Pasang APK terbaru dari [Releases](https://github.com/B3rr7/WuWa-Config-Android/releases)
   (Android 8.0+; izinkan *Install unknown apps* bila diminta).
2. Buka aplikasi, setujui ketentuan, dan berikan izin penyimpanan yang diminta.
3. Sambungkan dengan salah satu [backend](#backend) di bawah.
4. Buka **Config Generator** → tinjau skor SmartBrain → pilih preset → **Generate**.
5. **Review & Tune** menampilkan diff terhadap berkas yang sedang aktif. Ubah apa pun yang
   Anda mau, lalu **Deploy**.

> [!TIP]
> Selalu lakukan deploy saat game ditutup. Pemantau hash merekonsiliasi tulisan yang dibuat
> game ke direktori konfigurasi, tetapi klien yang sedang berjalan akan menimpa sebagian dari
> yang baru saja Anda kirim.

---

## Backend

Aplikasi membaca dan menulis
`Android/data/com.kurogame.wutheringwaves.global/files/UE4Game/Client/Client/Saved/Config/Android`.
Pilih backend yang sesuai dengan perangkat Anda:

| Backend | Shell | Push berkas | Baca log | Generate konfig | Syarat | Cocok untuk |
|:--|:--:|:--:|:--:|:--:|:--|--|
| **ADB** | Ya | Ya | Ya | Ya | Wireless debugging | Tanpa root, tanpa PC |
| **Shizuku** | Ya | Ya | Ya | Ya | Layanan Shizuku | Tanpa root, dengan Shizuku |
| **Root** | Ya | Ya | Ya | Ya | `su` | Magisk / KernelSU / APatch |
| **SAF** | Tidak | Ya | Terbatas | Tidak | Akses folder | Suntingan manual sekali jalan |

### ADB — wireless debugging, tanpa PC

Protokol kabel ADB diimplementasikan di dalam proses (`adb/AdbProtocol.kt`, header 24 byte,
autentikasi RSA-2048), jadi tidak perlu binary `adb` dan tidak ada PC di dalam alurnya.

1. Aktifkan **Wireless debugging** di Opsi pengembang.
2. Ketuk **Connect** — pemindai port menyapu 37 000–44 000 plus 5555.
3. Setujui permintaan sidik jari RSA di perangkat.

Jika Anda punya PC, cara klasik tetap bisa dipakai:

```bash
adb tcpip 5555
adb connect 192.168.1.42:5555
# matikan lagi setelah selesai
adb disconnect 192.168.1.42:5555
adb usb
```

> [!IMPORTANT]
> **Android 11+ dan ROM Tiongkok (Xiaomi/HyperOS, vivo, OPPO)** menolak penulisan oleh
> pengguna `shell` ke `Android/data/`. `Permission denied` memicu percobaan ulang otomatis
> melalui `run-as`. Jika game-nya tidak debuggable, percobaan itu tidak bisa berhasil —
> beralihlah ke **SAF** atau **Root**.

### Shizuku — IPC Binder

Pasang [Shizuku](https://shizuku.rikka.app/), jalankan layanannya, lalu pilih
**Shizuku → Permit → Connect**. Aplikasi berbicara dengan `ShellUserService` melalui
UserService API milik Shizuku, dengan cadangan berkas skrip untuk payload di atas
4096 karakter.

> [!TIP]
> Jika Shizuku melaporkan bind timeout, aktifkan **USB debugging (Security settings)**
> bersama USB debugging biasa lalu otorisasi ulang. Beberapa ROM menambal
> `makeApplicationInner()` milik Shizuku; `RomBackgroundSettings` di dalam aplikasi memandu
> Anda melewati perbaikannya.

### Root — `su -c`

Pilih **Root → Test Root**, setujui permintaannya, lalu **Connect**. Root adalah satu-satunya
backend yang benar-benar andal di dalam `Android/data/` pada Android 11+.

### SAF — Storage Access Framework

Pilih **SAF → Pick Dir** dan berikan akses pohon folder game. Pemilih berkas terbuka langsung
pada `Android/data/com.kurogame.wutheringwaves.global`, folder yang pada Android 11+ memang
disembunyikan.

> [!NOTE]
> SAF hanya bekerja pada level berkas — tidak ada shell. Pembacaan log dan generator
> konfigurasi memang tidak tersedia pada backend ini; backend ini ada untuk suntingan manual
> yang dibuat langsung.

---

## Preset

Setiap preset berada pada peringkat detailnya sendiri, sehingga tidak ada dua tier yang
menghasilkan output identik.

| Preset | Detail | Screen % | Shadow | Shadow res | SSR | Mip bias | Streaming | View dist | Foliage LOD | LOD bias | Grass cull |
|---|--:|--:|--:|--:|--:|--:|--:|--:|--:|--:|--:|
| **potato** | 0 | 60% | 0 | 128 | 0 | 3 | 0.3× | 0.3 | 0.4 | 5 | 1 500 |
| **endurance** | 1 | 70% | 0 | 128 | 0 | 3 | 0.4× | 0.4 | 0.5 | 4 | 2 500 |
| **performance** | 2 | 60% | 0 | 256 | 0 | 3 | 0.5× | 0.5 | 0.6 | 3 | 4 500 |
| **competitive** | 3 | 100% | 2 | 256 | 0 | 1 | 1.0× | 2.0 | 1.0 | 1 | 2 000 |
| **balanced** | 4 | 80% | 2 | 1 024 | 1 | 0 | 2.0× | 1.5 | 2.0 | 0 | 15 000 |
| **high** | 5 | 100% | 4 | 2 048 | 2 | 0 | 3.0× | 2.0 | 2.5 | 0 | 20 000 |
| **ultra** | 6 | 100% | 5 | 2 048 | 4 | −1 | 4.0× | 3.0 | 3.0 | −1 | 30 000 |
| **cinematic** | 7 | 100% | 5 | 4 096 | 4 | −2 | 6.0× | 4.0 | 4.0 | −2 | 40 000 |

**Opsi:** unlock 120 FPS, unlock kualitas ultra, VSync, auto-cooling, Vulkan paksa,
HZB occlusion, penonaktifan per fitur (kabut, chromatic aberration, outline, motion blur,
bloom, auto-exposure, SSR), pembuatan `Hardware.ini` dari chipset yang terdeteksi, dan
GameMode (Overworld / Tower of Adversity).

Seluruh daftar opsi didokumentasikan di [docs/CONFIG-GENERATOR.md](docs/CONFIG-GENERATOR.md).

---

## Pemecahan masalah

| Gejala | Solusi |
|---|---|
| FPS di bawah target | Turunkan screen % ke 60–80%, shadow ke 0–2, periksa `r.FramePace.MaxFPS` |
| Ponsel tersendat karena throttling | Setel `ReflectionEnvironment=0`, kurangi lampu dinamis dan volumetric fog, aktifkan auto-cooling |
| Crash GPU karena kehabisan memori | Setel `MaxResolution` shadow ke 1024, anisotropi 4, `PoolSize` 512, jangan pakai paket tekstur HD |
| Tekstur hilang atau rusak | Aktifkan `r.HZBOcclusion=1`, mip bias 0–1, naikkan `PoolSize`, verifikasi DeviceProfiles |
| Stutter / frametime tidak rata | Turunkan render scale bila CPU-bound, matikan VSync, batasi MaxFPS ke 60 atau 120 |
| Exynos atau Mali berperforma di bawah | Mulai satu tier di bawah setara Snapdragon; turunkan kualitas shadow dan streaming |
| 120 FPS tidak mau terbuka | Aktifkan opsinya, pastikan `r.FramePace.MaxFPS=120`, pastikan headroom termal cukup |
| Artefak pascaproses | Post-process 0–2, bloom 0–1, matikan auto-exposure, kurangi radial blur |
| `Permission denied` saat deploy | Pakai cadangan `run-as`, atau beralih ke **SAF** / **Root** |
| Wireless debugging tidak mau tersambung | Pastikan satu jaringan dengan target, aktifkan ulang wireless debugging, periksa firewall |
| Shizuku ditolak di ROM Tiongkok | Aktifkan *USB debugging (Security settings)*, otorisasi ulang Shizuku |

---

## Membangun dari sumber

**Prasyarat:** JDK 17, Android SDK dengan **platform 37** terpasang. Gradle sendiri
disediakan oleh wrapper (9.8.1).

```bash
git clone https://github.com/B3rr7/WuWa-Config-Android.git
cd WuWa-Config-Android

./gradlew ktlintCheck        # style gate (CI menegakkannya)
./gradlew lint               # Android Lint
./gradlew testDebugUnitTest  # 75 kelas test, 1.091 test
./gradlew assembleDebug      # app/build/outputs/apk/debug/WuWaConfig-debug.apk
```

Jalankan keempat perintah itu secara berurutan sebelum membuka PR — itu urutan yang sama
dengan CI.

> [!IMPORTANT]
> **Penandatanganan rilis sengaja tidak punya keystore cadangan.** `assembleRelease` gagal
> dengan `GradleException` yang eksplisit kecuali *keempat* nilai `storeFile`,
> `storePassword`, `keyAlias`, dan `keyPassword` tersedia — lewat `keystore.properties` di
> akar repo (di-gitignore) atau variabel lingkungan `STORE_FILE` / `STORE_PASSWORD` /
> `KEY_ALIAS` / `KEY_PASSWORD`. APK yang tertandatangani diam-diam akan lolos pemeriksaan
> sertifikat UpdateManager dan ditawarkan ke semua pengguna.

Build debug memakai `applicationIdSuffix = ".debug"`, jadi punya penyimpanan dan preferensi
sendiri dan ditolak dengan benar oleh UpdateManager terhadap instalasi rilis — begitu pula
sebaliknya.

> [!NOTE]
> `compileSdk` **37 adalah batas minimum mutlak**, bukan preferensi:
> `android.app.appfunctions` hanya ada di `android.jar` dari android-37, dan turun ke 36
> akan mematahkan `kspDebugKotlin`. `targetSdk` tetap 36. Setelah mengubah versi apa pun di
> `gradle/libs.versions.toml`, segarkan berkas pin dependensi:
>
> ```bash
> ./gradlew --write-verification-metadata sha256 help
> ```
>
> `gradle/verification-metadata.xml` di-commit dan wajib ada; tanpa berkas itu build gagal.

### Tumpukan teknologi

| Area | Pilihan |
|---|---|
| Bahasa | Kotlin 2.4.21, JDK 17, AGP 9.4.1, KSP 2.3.12 |
| UI | Jetpack Compose, Material 3, BOM 2026.09.00 |
| Navigasi | Navigation 3 (`navigation3-runtime` / `-ui` 1.1.7), kunci rute `@Serializable` bertipe |
| Arsitektur | MVVM — 11 `AndroidViewModel` + `StateFlow`, `Application` sebagai service locator |
| Async | kotlinx-coroutines 1.11.0 |
| Media | Coil 3.6.3, Media3 ExoPlayer 1.11.1 |
| Keamanan | `AndroidKeyStore` platform (AES-256-GCM), Shizuku UserService, DocumentFile |
| Serialisasi | Gson 2.14.0, kotlinx-serialization (kunci navigasi) |
| Agen | `androidx.appfunctions` 1.0.0-alpha13 |
| SDK | min 26 · target 36 · compile 37 |
| Kualitas | ktlint CLI 1.0.1 (plugin 14.2.0) · Android Lint · JUnit 4.13.2 · Mockito 5.24.0 |

---

## Arsitektur

```
WuWaConfigApp (Application)  — service locator, no DI framework
├── AccessBackend ──┬── AdbBackend      wire protocol, base64 chunked push, run-as fallback
│                   ├── ShizukuBackend  ShellUserService Binder IPC, script-file fallback
│                   ├── RootBackend     su -c
│                   └── SafBackend      DocumentFile, persistable tree URI
├── CvarDatabase    5,472 CVars, async-loaded from assets
├── ConfigGenerator 8 presets → 5 INIs
└── LogRepository   ring buffer, 1 000 entries

MainActivity — single Activity, Navigation 3
├── 16 type-safe destinations (nav/Destinations.kt)
└── 11 ViewModels (all Activity-scoped)
    └── Screens → Components → Theme
```

<details>
<summary><b>Package map — 132 Kotlin source files</b></summary>

```
app/src/main/java/com/wuwaconfig/app/
│
├── MainActivity.kt               the single Activity; NavDisplay, entryProvider, transitions
├── WuWaConfigApp.kt              Application — service locator, backend, CvarDatabase, generator
│
├── adb/                          the ADB wire protocol, implemented in-process (no PC daemon)
│   ├── AdbProtocol.kt            24-byte header, CRC32, frame encode/decode, typed failures
│   ├── AdbClient.kt              TCP transport, RSA auth handshake, 15s heartbeat, run-as wrapper
│   ├── AdbCrypto.kt              RSA-2048 keypair generation and the adb public/private key files
│   ├── AdbKeyVault.kt            AES-256-GCM at rest, keyed by the platform AndroidKeyStore
│   └── PortScanner.kt            sweeps 37 000–44 000 + 5555, banner sniffing, 30s IP cache
│
├── backend/                      the four ways to reach the game's files
│   ├── AccessBackend.kt          AccessMethod enum, BackendStatus, the interface itself
│   ├── AdbBackend.kt             base64-chunked push over AdbClient, wireless pairing, run-as fallback on denial
│   ├── ShizukuBackend.kt         Shizuku UserService IPC, 45s bind (retried), 75s calls, script-file fallback
│   ├── RootBackend.kt            su -c, 10s timeout
│   ├── SafBackend.kt             DocumentFile over a persistable tree URI — no shell
│   └── ShellUtils.kt             shQuote, computeMd5, runAsCommand, PUSH_RETRY_COUNT
│
├── config/                       generation, analysis, persistence
│   ├── ConfigGenerator.kt        PresetProfile, the 8 PRESETS, the 5 INI builders
│   ├── ConfigGenUtil.kt          dedupe, entry parsing, CVar overrides, dead-CVar marking
│   ├── ConfigManager.kt          facade over BackupStore / ProfileExtractor / HashMonitor
│   ├── TuningProfile.kt          externalised tuning data (presets, paths, classifier patterns)
│   ├── GameProfile.kt            externalised game knowledge (paths, log names, CVar lists, pity)
│   ├── CvarDatabase.kt           5,472 CVars from assets, optimizeIniText rewriter
│   ├── CvarCategorizer.kt        3-level prefix/substring matching → 18 categories
│   ├── CvarOptimizer.kt          GPU-tier regex → tuned profile for the current device
│   ├── CvarPlatformScope.kt      OS × API-level × engine-generation CVar applicability
│   ├── ForbiddenCvars.kt         31 unstable CVars, stripped in restricted mode
│   ├── SmartBrain.kt             0–100 device score → recommendPreset()
│   ├── LogParser.kt              XOR-LUT decrypt, UTF-16/8 detect, battle stats, gacha URLs
│   ├── ProfileExtractor.kt       reads/decodes Client.log, verifies deployed CVars
│   ├── HashMonitor.kt            KuroConfigMonitor MD5s, atomic patch, concurrent-write detect
│   ├── HashSync.kt               one shared device hash-sync check for deploy + editor
│   ├── IniHashUtil.kt            extractHash() — pulls one file's hash out of the monitor file
│   ├── BackupStore.kt            backup CRUD, backup/public dirs, Client.log persistence
│   ├── GachaApi.kt               convene history fetch, 11 pools, pity computation
│   ├── GachaHistoryStore.kt      gacha_history.json, 12h TTL
│   ├── GachaStats.kt             lifetime gacha aggregates (pulls, avg pity, 50/50 rate)
│   ├── DeployHistoryStore.kt     deploy_history.json, 20 records
│   ├── ProfileStore.kt           player_profile.json
│   ├── KuroClient.kt             HTTP client for Kuro's guide + gacha endpoints
│   ├── KuroGuide.kt              official character guide + featured-character flags
│   ├── KuroSession.kt            Kuro passport session (login, account, token)
│   ├── KuroSessionStore.kt       persisted Kuro session
│   ├── CharacterBuild.kt         equipped gear + recommended build for one character
│   ├── PlayerRoster.kt           the player's owned characters and their builds
│   ├── BuildSummary.kt           aggregate build summary
│   ├── MaterialCalculator.kt     character/weapon progression cost lookup
│   ├── MaterialData.kt           material tables loaded from calculator_materials.json
│   └── ChipsetDetector.kt        Snapdragon / MediaTek / Exynos / Tensor identification
│
├── data/                         theme engine persistence (the project's only DataStore)
│   ├── ThemePersistence.kt       pure default and storage-key decisions for the theme
│   └── ThemePreferencesRepository.kt  DataStore-backed ThemeConfig repository
│
├── model/                        data classes, stores and the log buffer
│   ├── PresetModels.kt           GameMode, CvarEntry, GeneratorOptions (28 fields), GeneratedIni
│   ├── GamePaths.kt              every on-device path the app touches, in one place
│   ├── LogInfo.kt                device facts parsed out of the log banner
│   ├── LogEntry.kt               LogLevel, LogEntry
│   ├── LogRepository.kt          1 000-entry ring buffer + credential redaction
│   ├── LogAnalysisStore.kt       cached_log_analysis.json, 24h TTL
│   ├── PlayerProfile.kt          read-only UID, server, level, tower
│   ├── BattleStats.kt            combat, dodge, movement, echo-skill figures
│   ├── BattleStatsStore.kt       cached_battle_stats.json, 24h TTL
│   ├── ConfigHashInfo.kt         per-file MD5 snapshot
│   ├── ConfigPreset.kt           ConfigFile, ConfigBackup
│   ├── DeployRecord.kt           DeployRecord, DeployComparison
│   ├── GachaRecord.kt            GachaPoolType (11 pools), GachaData, pity state
│   ├── CalculatorModels.kt       CalculatorCharacter/Weapon/Result, MaterialGroup/Item
│   ├── CacheTtl.kt               TTL helper shared by the cached stores
│   └── VerificationReport.kt     CvarCategory (18), CvarDetail, VerificationReport
│
├── nav/                          Navigation 3
│   ├── Destinations.kt           16 @Serializable NavKey objects, ALL_DESTINATIONS, startDestination
│   ├── NavigationState.kt        wraps a single rememberNavBackStack
│   └── Navigator.kt              the only code allowed to mutate the back stack
│
├── service/
│   ├── AdbConnectionService.kt   dataSync foreground service holding the ADB socket
│   └── ShellUserService.kt       Binder hosted by Shizuku's UserService process
│
├── appfunctions/                 system-agent surface (13 read-only functions)
│   ├── BaseWuWaAppFunctionService.kt   the @AppFunction entry points
│   ├── AppFunctionModels.kt            the deliberately reduced @AppFunctionSerializable DTOs
│   └── AppFunctionMapping.kt           wire↔domain mappings, frame caps, preset blurbs
│
├── ui/
│   ├── MainViewModel.kt          primary shared state holder
│   ├── DeployHistoryViewModel.kt deploy + verify coordination
│   ├── BackupViewModel.kt        backup CRUD and directory prefs
│   ├── GachaViewModel.kt         pity tracker
│   ├── ProfileViewModel.kt       player profile
│   ├── LogInsightsViewModel.kt   log analysis, SmartBrain, battle stats
│   ├── IniEditorViewModel.kt     editor document, search, diff
│   ├── SettingsViewModel.kt      theme, prefs, update state, C# env probe
│   ├── ThemeViewModel.kt         theme picker state
│   ├── CalculatorViewModel.kt    material / progression calculator
│   ├── CharacterViewModel.kt     Kuro passport login, character selection, builds
│   ├── DeviceOps.kt              app-scoped mutex serializing every device-touching operation
│   ├── ModifyCountLabel.kt       per-file modification-count display states
│   ├── anim/
│   │   ├── AnimHelpers.kt        shared math/draw helpers for the Canvas sims
│   │   ├── AnimTheme.kt          maps the active palette into the Canvas sims
│   │   ├── BrainMapping.kt       LogInfo → extracted signal lines for the brain sim
│   │   ├── BrainSim.kt           neuron-network sim engine
│   │   ├── GeoLoading.kt         geometric deploy/pity/battle loading patterns
│   │   ├── LoadAndReadAnimation.kt  load/read progress animation and profile handoff
│   │   ├── LogBrainAnimation.kt  log scan → SmartBrain score overlay
│   │   └── ProfileDataLoader.kt  player-profile extraction console
│   ├── components/
│   │   ├── Components.kt         GlassCard, GlassButton, GradientBackground, GlitchText, LogViewer
│   │   ├── CancelledBanner.kt    cancelled-operation banner
│   │   ├── GachaAvatar.kt        gacha character/weapon portraits via Coil
│   │   ├── MaterialIcons.kt      material name → bundled icon
│   │   ├── PortraitAssets.kt     calculator character/weapon portrait resolution
│   │   └── RemoteImage.kt        Coil remote image with explicit loading/error states
│   ├── theme/
│   │   ├── Color.kt              base backgrounds, NeonPalette, saturation helpers
│   │   ├── ElementColor.kt       element name/id → accent colour
│   │   ├── Motion.kt             shared navigation transitions
│   │   ├── PaletteColors.kt      per-palette Material 3 + accent colour slots
│   │   ├── ReducedMotion.kt      accessibility animation-scale check
│   │   ├── Theme.kt              Material 3 schemes, edge-to-edge, dynamic colour
│   │   ├── ThemeEnums.kt         UiStyle/ColorPalette enums persisted by name + shapes
│   │   ├── ThemeTokens.kt        surface/edge modes and shape tokens
│   │   └── Type.kt               Rajdhani, serif and monospace families + Typography
│   └── screens/                  17 screens + GachaStatsSection
│       ├── SetupScreen.kt            onboarding
│       ├── TermsScreen.kt            terms of use
│       ├── UserGuideScreen.kt        local HTML guide in a WebView
│       ├── HomeScreen.kt             connection status, quick actions, SAF picker
│       ├── ConfigGenScreen.kt        preset selection and generation
│       ├── ReviewTuneScreen.kt       diff, inline edit, deploy
│       ├── IniEditorScreen.kt        full-screen monospace editor with search
│       ├── BackupScreen.kt           backups and restore
│       ├── HistoryScreen.kt          deploy history
│       ├── PityScreen.kt             gacha pity tracker
│       ├── ProfileScreen.kt          player profile
│       ├── BattleStatsScreen.kt      battle stats
│       ├── LogsScreen.kt             colour-coded log viewer
│       ├── SettingsScreen.kt         preferences, theme, updates
│       ├── ThemeSettingsScreen.kt    style × palette × mode picker
│       ├── MyCharacterScreen.kt      Kuro character view: login, builds, gear
│       ├── CalculatorScreen.kt       material / progression calculator
│       └── GachaStatsSection.kt      lifetime gacha stats section
│
├── util/
│   ├── LineDiff.kt           DiffLine/DiffResult, LineDiff.compute, Hashing.md5Of
│   ├── AtomicFile.kt         temp + fsync + rename(2), so a crash can't truncate a store
│   ├── Format.kt             formatBytes() — 1024-based byte-count display
│   ├── LocalOnlyImage.kt     asserts a Coil URI is a content:// the user picked
│   ├── SensitiveClipboard.kt clipboard copies marked EXTRA_IS_SENSITIVE
│   └── RomBackgroundSettings.kt  deep-links the ROM's background-process settings
│
├── update/UpdateManager.kt   GitHub release check; refuses an APK whose cert differs
│
└── assets/cvars/              libUE4_cvars.txt (5,472 active + 946 commented) + config_monitor_{cvars,values}.txt (735 each)
```

</details>

### Keputusan desain penting

- **Navigation 3 menggantikan Navigation 2.** Rute string lama kini berupa objek `NavKey`
  `@Serializable`, sehingga salah ketik di `navigate()` menjadi error kompilasi, bukan no-op
  yang senyap. `DestinationsTest` mengunci serial name tiap key: `rememberNavBackStack`
  menyimpan stack lewat saved state, jadi mengganti nama key akan merusak pemulihan
  back-stack setelah pembaruan.
- **Ke-11 ViewModel diangkat ke `MainActivity`.** `navigation3-runtime` tidak menyediakan
  dekorator `ViewModelStoreOwner` per entry, sehingga `viewModel()` di dalam `entry` akan
  diam-diam jatuh ke Activity — dengan begini cakupannya menjadi eksplisit.
- **Proses `UserService` Shizuku terpisah.** Karena itu `WuWaConfigApp.onCreate()` berjalan
  dua kali: sekali di aplikasi, sekali sebagai uid 2000 tanpa akses ke penyimpanan aplikasi.
  Guard `isUserServiceProcess()` langsung kembali sebelum bootstrap apa pun; apa pun yang
  dilempar di atas guard itu membuat binder Shizuku timeout tanpa diagnostik.
- **Optimizer CVar adalah penulis ulang, bukan validator.** Setiap baris yang disentuhnya
  tetap di tempatnya dengan komentar `; [CVarDB] <alasan>`, jadi setiap deploy selalu bisa
  diperiksa dan dibalik, bukan hilang tanpa jejak.

### AppFunctions

`BaseWuWaAppFunctionService` mengekspos tiga belas fungsi hanya-baca ke agen sistem —
`listPresets`, `generateConfig`, `getDeviceProfile`, `recommendPreset`, `analyzeGameLog`,
`getCachedLogAnalysis`, `getCachedBattleStats`, `getDeployHistory`, `getDeployOutcome`,
`getGachaPrediction`, `getGachaStats`, `lookupCvar`, `listBackups`. KSP membuat subclass
service dan skema aset-nya saat kompilasi.

Periksa permukaannya di perangkat yang terhubung:

```bash
adb shell cmd app_function list-app-functions

adb shell cmd app_function execute-app-function \
  --package com.wuwaconfig.app.debug \
  --function 'com.wuwaconfig.app.appfunctions.BaseWuWaAppFunctionService#listPresets'
```

> [!NOTE]
> Service ini `exported="true"` karena keharusan — sistemlah pemanggilnya — dan dijaga oleh
> `android:permission="BIND_APP_FUNCTION_SERVICE"`. Operasi yang mengubah perangkat sengaja
> *tidak* diekspos: operasi itu butuh sesi backend yang hidup, dan beberapa di antaranya
> akan merusak state yang tidak bisa dipulihkan. Pengenal akun pada statistik pertarungan
> dan bearer token pada riwayat gacha tidak disertakan di DTO.

---

## Privasi & keamanan

- **Tanpa telemetri.** Tidak ada Firebase, Crashlytics, atau Sentry. Aplikasi tidak pernah
  menghubungi server yang tidak Anda picu sendiri.
- **Tanpa lalu lintas cleartext.** `network_security_config.xml` tidak punya pengecualian
  cleartext; setiap klien HTTP memakai HTTPS dengan trust bawaan platform, sementara ADB
  memakai socket TCP mentah. Riwayat gacha disiarkan di dalam proses lewat
  `LocalBroadcastManager`.
- **Kunci terenkripsi saat disimpan.** Materi kunci ADB ditulis melalui kunci AES-256-GCM
  `AndroidKeyStore` (`AdbKeyVault`). Dependensi `androidx.security:security-crypto` yang
  usang hanya bertahan agar blob Tink yang ditulis rilis lama tetap terbaca — kunci yang
  tidak terbaca akan diam-diam merotasi identitas ADB pengguna dan memaksa otorisasi RSA
  baru.
- **Backup dinonaktifkan.** `allowBackup="false"`, jadi tidak ada yang bisa diekstrak lewat
  backup Android.
- **Provider dijaga izin.** `ShizukuProvider` dikunci di balik `INTERACT_ACROSS_USERS_FULL`.
  Ini keharusan Shizuku, bukan kelalaian: `ShizukuProvider.call()` tidak melakukan
  pemeriksaan pemanggil sama sekali, dan tanpa atribut ini aplikasi mana pun yang terpasang
  bisa membawa pergi binder Shizuku yang sedang hidup.
- **Build rilis diperkeras.** R8 dengan `isShrinkResources`; `Log.d` / `Log.v` dibuang dan
  aturan keep dipersempit ke yang benar-benar dibutuhkan refleksi.

Lihat [SECURITY.md](SECURITY.md) untuk kebijakan keamanan lengkap — untuk melaporkan
kerentanan, buka [GitHub Security Advisory](https://github.com/B3rr7/WuWa-Config-Android/security/advisories/new)
secara privat dan jangan sertakan data sensitif di laporan issue.

---

## Pengungkapan AI

Alat bantu AI digunakan selama pengembangan, pengujian, dokumentasi, dan audit, dan terjemahan
README bahasa Indonesia serta bahasa Vietnam dibuat dengan AI. Setiap perubahan ditinjau
pengelola sebelum rilis. Aplikasi itu sendiri tidak punya runtime AI, tidak punya telemetri,
dan tidak mengirim data ke layanan AI. Beberapa berkas asisten/perkakas lokal (`AGENTS.md`,
skrip bantu, dan laporan lokal) dikeluarkan dari pohon kode saat ini; salinan lama mungkin
masih terlihat di riwayat git.

---

## Lisensi

Kode sumber dan dokumentasi asli WuWaConfig dilisensikan di bawah
[MIT License](LICENSE). Aset game Wuthering Waves — termasuk seni karakter, avatar, sprite,
ikon, dan tangkapan layar yang menampilkannya — **dikecualikan dari Lisensi MIT** dan tetap
milik Kuro Games serta pemegang haknya masing-masing; lihat [NOTICE](NOTICE). Hal ini tidak
memberikan izin untuk memakai ulang aset game dan tidak menghilangkan risiko permintaan
takedown oleh pemegang hak.

---

## Kredit

- **Kuro Games** — [Wuthering Waves](https://wutheringwaves.kurogames.com/), panduan
  resminya, SDK dan API gacha-nya (build karakter, penanda karakter unggulan, login passport,
  roster pemain, riwayat convene), serta seni karakter, senjata, dan item yang dibundel di
  `gacha_avatars/` (192 berkas) dan `material_icons/` (160 berkas), dan yang ditampilkan di
  situs pada `site/mall/`. Semua nama game, seni karakter, dan data dalam game milik Kuro dan
  tidak tercakup Lisensi MIT (lihat [NOTICE](NOTICE)); setiap panggilan API dipicu pengguna
  dan aplikasi tidak menyimpan kredensial Kuro apa pun.
- **Wuthering Waves Wiki (wiki.gg)** — wiki komunitas tempat seni yang dibundel dan tabel
  biaya material untuk kalkulator diambil, dijaga mutakhir oleh
  `tools/download_gacha_avatars.py`, `tools/download_material_icons.py`, dan
  `tools/update_calculator_data.py`.
- **Rajdhani Bold** (Indian Type Foundry, [SIL OFL 1.1](https://scripts.sil.org/OFL)) —
  typeface UI yang dibundel.

---

## Komunitas

- [GitHub](https://github.com/B3rr7/WuWa-Config-Android) — issue dan rilis
- [Website](https://b3rr7.github.io/WuWa-Config-Android/)
- [YouTube — Player42](https://www.youtube.com/@Player42_g)
- [Telegram](https://t.me/Yt_Player42) · [Discord](https://discord.gg/5WP9nN2e2s)

Laporan issue dan bug adalah kontribusi yang paling berguna — model perangkat, ROM, backend
yang dipakai, dan teks galat yang persis sangat membantu.

---

<div align="center">

**Made for Rovers — by Rovers.**

[Back to top](#wuwaconfig)

</div>
