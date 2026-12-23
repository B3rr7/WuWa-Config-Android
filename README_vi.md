<!-- prettier-ignore -->
<div align="center">

<img src="site/app_icon.png" width="120" alt="WuWaConfig logo">

# WuWaConfig

**Tăng FPS · Tinh chỉnh đồ họa · Phân tích thiết bị · Theo dõi pity · Bảo vệ quyền riêng tư**

*Bản dịch có sự hỗ trợ của AI — bản gốc ở [README.md](README.md).*

[![Release](https://img.shields.io/github/v/release/B3rr7/WuWa-Config-Android?label=Download&color=purple)](https://github.com/B3rr7/WuWa-Config-Android/releases)
[![Stars](https://img.shields.io/github/stars/B3rr7/WuWa-Config-Android?style=flat&logo=github)](https://github.com/B3rr7/WuWa-Config-Android/stargazers)
[![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.4.21-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![No telemetry](https://img.shields.io/badge/telemetry-none-4CAF50)](https://github.com/B3rr7/WuWa-Config-Android)
[![License](https://img.shields.io/badge/source%20license-MIT-blue)](LICENSE)

[English](README.md) · [Bahasa Indonesia](README_id.md) · [Tiếng Việt](README_vi.md)

WuWaConfig là bộ công cụ Android miễn phí, mã nguồn mở để tạo, tối ưu và triển khai cấu
hình INI cho Unreal Engine của Wuthering Waves — không cần root, không cần PC, không telemetry.

[Tính năng](#tính-năng) · [Bắt đầu nhanh](#bắt-đầu-nhanh) · [Backend](#backend) · [Preset](#preset) · [Build](#tự-build-từ-mã-nguồn) · [Kiến trúc](#kiến-trúc)

</div>

---

> [!WARNING]
> **Tuyên bố miễn trừ** — WuWaConfig **không liên kết và không được Kuro Games hay
> Wuthering Waves bảo trợ**. Đây là công cụ do người hâm mộ làm ra cho mục đích học tập và
> nghiên cứu. Nó chỉ sửa các tệp cấu hình cục bộ: không chèn mã, không patch bộ nhớ, không
> thay đổi giao thức mạng. Tuy vậy, việc sửa tệp của game vẫn có thể vi phạm Điều khoản Dịch
> vụ của game. **Tự chịu rủi ro khi sử dụng.**

> [!IMPORTANT]
> **Tài sản trong game không thuộc giấy phép MIT.** Giấy phép MIT chỉ áp dụng cho mã nguồn và
> tài liệu gốc của WuWaConfig. Hình ảnh nhân vật, sprite, biểu tượng và các tài sản khác của
> Wuthering Waves được đóng gói trong ứng dụng hoặc trang web (bao gồm
> `app/src/main/assets/gacha_avatars/`, `app/src/main/assets/material_icons/`, `site/mall/`
> và hình ảnh trong `site/screenshots/`) vẫn thuộc quyền sở hữu của Kuro Games cùng các chủ
> sở hữu quyền tương ứng. Không có tuyên bố sở hữu hay cấp phép nào; xem [NOTICE](NOTICE).

> [!NOTE]
> **Chỉ hỗ trợ Android 8.0 (API 26) trở lên.** Không có bản iOS, và không cần PC, Mac hay
> Linux — ứng dụng tự triển khai giao thức kết nối ADB.

---

## Tính năng

- **Trình tạo cấu hình** — ghi năm tệp INI (`Engine.ini`, `Scalability.ini`,
  `GameUserSettings.ini`, `DeviceProfiles.ini`, và `Hardware.ini` khi bật tùy chọn tương ứng)
  được tinh chỉnh theo chipset của bạn trên Snapdragon, Dimensity, Exynos và Tensor. Đặt
  `FullscreenMode=0` để tránh lỗi khung nhìn dạng cửa sổ trên Android.
- **Chấm điểm thiết bị SmartBrain** — điểm 0–100 tính từ tier GPU, RAM, độ phân giải, hỗ trợ
  Vulkan, hành vi nhiệt và số frame drop ghi nhận được, rồi ánh xạ sang preset khuyến nghị.
- **8 preset chất lượng** — `potato` → `cinematic`, mỗi preset ở một mức chi tiết riêng. Mỗi
  tier thực sự khác nhau về tỉ lệ màn hình, độ phân giải bóng, SSR, mip bias, hệ số streaming,
  view distance, LOD thảm thực vật, LOD bias và grass culling.
- **Cơ sở dữ liệu CVar** — 5.472 CVar của engine cộng 735 khóa được giám sát. Các CVar dư
  thừa, không xác định hoặc không còn tác dụng trên nền tảng này được comment bằng dấu
  `; [CVarDB] <lý do>`. Chế độ hạn chế loại bỏ 31 CVar được biết là làm bản build này mất
  ổn định.
- **Phát hiện thế hệ engine** — đọc banner `++UE4+…` / `++UE5+…` trong `Client.log` và vô
  hiệu hóa các CVar chỉ dành cho UE5 vốn không có tác dụng trên bản UE4.
- **Theo dõi pity gacha** — đủ 11 pool convene, không giới hạn số pull được theo dõi, kèm
  trạng thái guaranteed/50-50 cho từng banner và dự đoán 5★ kế tiếp.
- **Chỉ số trận đấu & hồ sơ người chơi** — giải mã và phân tích `Client.log` để lấy số liệu
  chiến đấu, né tránh, di chuyển và echo-skill, cùng UID, server và tower chỉ đọc.
- **Hướng dẫn build nhân vật** — đăng nhập passport Kuro, chọn tài khoản trong game, chọn
  nhân vật, và xem build từng nhân vật (trang bị đang dùng cùng khuyến nghị chính thức) từ
  API hướng dẫn của chính Kuro.
- **Máy tính vật liệu** — chi phí nâng cấp nhân vật và vũ khí (cấp, đột phá và cấp kỹ năng)
  lấy từ bảng tra cứu nguồn wiki, kèm tổng "Shell Credit".
- **Sao lưu, khôi phục & giám sát hash** — tự sao lưu trước khi ghi, snapshot và đối soát MD5
  để sống sót khi game ghi đè tệp, và khôi phục bằng một chạm.
- **Trình sửa INI & trình xem log** — trình sửa monospace có diff từng dòng, tìm kiếm và xác
  minh hash trước khi deploy; xem log có màu với vòng xoay 5 MB.
- **Bề mặt agent hệ thống** — 13 [AppFunctions](#appfunctions) chỉ đọc để trợ lý trên thiết
  bị có thể tra preset, phân tích log và đọc lịch sử deploy.

<p align="center">
  <img src="site/screenshots/screen-01.webp?v=1.1.8" width="180" alt="Màn hình chính với trạng thái kết nối backend và thao tác nhanh">
  <img src="site/screenshots/screen-02.webp?v=1.1.8" width="180" alt="Trình tạo cấu hình với điểm SmartBrain và lựa chọn preset">
  <img src="site/screenshots/screen-03.webp?v=1.1.8" width="180" alt="Theo dõi pity gacha với lịch sử pull và phân loại độ hiếm">
  <img src="site/screenshots/screen-04.webp?v=1.1.8" width="180" alt="Hồ sơ người chơi với cấp tài khoản, tiến độ mùa và thông tin thiết bị">
  <img src="site/screenshots/screen-05.webp?v=1.1.8" width="180" alt="Phân tích chỉ số trận đấu với thẻ chiến đấu và khám phá">
  <img src="site/screenshots/screen-06.webp?v=1.1.8" width="180" alt="Màn hình giao diện với UI Style Engine và bảng màu">
  <img src="site/screenshots/screen-07.webp?v=1.1.8" width="180" alt="Nhân vật với danh sách đồng bộ từ Kuro, vũ khí đang dùng và resonance">
</p>

---

## Bắt đầu nhanh

1. Cài APK mới nhất từ [Releases](https://github.com/B3rr7/WuWa-Config-Android/releases)
   (Android 8.0+; cho phép *Install unknown apps* nếu được hỏi).
2. Mở ứng dụng, đồng ý điều khoản và cấp quyền lưu trữ khi được yêu cầu.
3. Kết nối bằng một trong các [backend](#backend) dưới đây.
4. Vào **Config Generator** → xem điểm SmartBrain → chọn preset → **Generate**.
5. **Review & Tune** hiển thị diff so với tệp đang dùng. Sửa bất kỳ chỗ nào bạn muốn, rồi
   **Deploy**.

> [!TIP]
> Luôn deploy khi game đã đóng. Trình giám sát hash đối soát những gì game tự ghi vào thư mục
> cấu hình, nhưng client đang chạy sẽ ghi đè một phần những gì bạn vừa đẩy vào.

---

## Backend

Ứng dụng đọc và ghi
`Android/data/com.kurogame.wutheringwaves.global/files/UE4Game/Client/Client/Saved/Config/Android`.
Chọn backend phù hợp với thiết bị của bạn:

| Backend | Shell | Đẩy tệp | Đọc log | Tạo cấu hình | Yêu cầu | Phù hợp với |
|:--|:--:|:--:|:--:|:--:|:--|--|
| **ADB** | Có | Có | Có | Có | Wireless debugging | Máy không root, không PC |
| **Shizuku** | Có | Có | Có | Có | Dịch vụ Shizuku | Máy không root có Shizuku |
| **Root** | Có | Có | Có | Có | `su` | Magisk / KernelSU / APatch |
| **SAF** | Không | Có | Hạn chế | Không | Cấp quyền thư mục | Chỉnh tay một lần |

### ADB — wireless debugging, không cần PC

Giao thức kết nối ADB được triển khai ngay trong tiến trình (`adb/AdbProtocol.kt`, header
24 byte, xác thực RSA-2048), nên không có binary `adb` và không có PC trong quy trình.

1. Bật **Wireless debugging** trong Tùy chọn nhà phát triển.
2. Nhấn **Connect** — trình quét cổng quét dải 37 000–44 000 cộng thêm 5555.
3. Chấp nhận hộp thoại vân tay RSA trên thiết bị.

Nếu bạn có PC, cách truyền thống vẫn dùng được:

```bash
adb tcpip 5555
adb connect 192.168.1.42:5555
# gỡ bỏ khi xong
adb disconnect 192.168.1.42:5555
adb usb
```

> [!IMPORTANT]
> **Android 11+ và các ROM Trung Quốc (Xiaomi/HyperOS, vivo, OPPO)** chặn người dùng `shell`
> ghi vào `Android/data/`. Lỗi `Permission denied` sẽ kích hoạt thử lại tự động bằng `run-as`.
> Nếu game không debuggable thì cách đó không thể thành công — hãy chuyển sang **SAF** hoặc
> **Root**.

### Shizuku — IPC Binder

Cài [Shizuku](https://shizuku.rikka.app/), khởi động dịch vụ, rồi chọn **Shizuku → Permit →
Connect**. Ứng dụng trao đổi với `ShellUserService` qua UserService API của Shizuku, có
phương án dự phòng bằng tệp script cho payload lớn hơn 4096 ký tự.

> [!TIP]
> Nếu Shizuku báo timeout khi bind, hãy bật **USB debugging (Security settings)** cùng với USB
> debugging thường rồi cấp quyền lại. Một số ROM đã patch `makeApplicationInner()` của
> Shizuku; `RomBackgroundSettings` trong ứng dụng sẽ hướng dẫn bạn cách khắc phục.

### Root — `su -c`

Chọn **Root → Test Root**, cấp quyền, rồi **Connect**. Root là backend duy nhất thực sự đáng
tin bên trong `Android/data/` trên Android 11+.

### SAF — Storage Access Framework

Chọn **SAF → Pick Dir** và cấp cây thư mục của game. Trình chọn mở sẵn tại
`Android/data/com.kurogame.wutheringwaves.global`, thư mục mà Android 11+ vốn ẩn đi.

> [!NOTE]
> SAF chỉ hoạt động ở mức tệp — không có shell. Đọc log và trình tạo cấu hình không khả dụng
> trên backend này theo thiết kế; nó tồn tại cho những chỉnh sửa tay trực tiếp.

---

## Preset

Mỗi preset nằm ở một mức chi tiết riêng, nên không có hai tier nào cho ra cùng một kết quả.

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

**Tùy chọn:** mở khóa 120 FPS, mở khóa chất lượng ultra, VSync, auto-cooling, ép Vulkan,
HZB occlusion, tắt từng hiệu ứng (sương mù, chromatic aberration, viền, motion blur, bloom,
auto-exposure, SSR), tạo `Hardware.ini` theo chipset nhận diện được, và GameMode (Overworld /
Tower of Adversity).

Toàn bộ danh sách tùy chọn được ghi trong
[docs/CONFIG-GENERATOR.md](docs/CONFIG-GENERATOR.md).

---

## Xử lý sự cố

| Triệu chứng | Cách khắc phục |
|---|---|
| FPS dưới mục tiêu | Giảm tỉ lệ màn hình xuống 60–80%, bóng xuống 0–2, kiểm tra `r.FramePace.MaxFPS` |
| Máy bị throttling | Đặt `ReflectionEnvironment=0`, cắt đèn động và sương thể tích, bật auto-cooling |
| GPU crash do hết bộ nhớ | Đặt `MaxResolution` của bóng về 1024, anisotropy 4, `PoolSize` 512, không dùng gói texture HD |
| Texture mất hoặc hỏng | Bật `r.HZBOcclusion=1`, mip bias 0–1, tăng `PoolSize`, kiểm tra DeviceProfiles |
| Giật / nhịp khung hình không đều | Giảm render scale nếu nghẽn CPU, tắt VSync, giới hạn MaxFPS ở 60 hoặc 120 |
| Exynos hoặc Mali chạy dưới sức | Bắt đầu thấp hơn một tier so với máy Snapdragon tương đương; giảm chất lượng bóng và streaming |
| Không mở được 120 FPS | Bật tùy chọn, xác nhận `r.FramePace.MaxFPS=120`, bảo đảm còn dư nhiệt |
| Lỗi hình ảnh hậu kỳ | Post-process 0–2, bloom 0–1, tắt auto-exposure, giảm radial blur |
| `Permission denied` khi deploy | Dùng phương án dự phòng `run-as`, hoặc chuyển sang **SAF** / **Root** |
| Wireless debugging không kết nối | Cùng mạng với thiết bị đích, bật lại wireless debugging, kiểm tra tường lửa |
| Shizuku bị từ chối trên ROM Trung Quốc | Bật *USB debugging (Security settings)*, cấp quyền lại cho Shizuku |

---

## Tự build từ mã nguồn

**Yêu cầu:** JDK 17, Android SDK có **platform 37**. Gradle do wrapper cung cấp (9.8.1).

```bash
git clone https://github.com/B3rr7/WuWa-Config-Android.git
cd WuWa-Config-Android

./gradlew ktlintCheck        # cổng kiểm tra style (CI bắt buộc)
./gradlew lint               # Android Lint
./gradlew testDebugUnitTest  # 75 lớp test, 1.091 test
./gradlew assembleDebug      # app/build/outputs/apk/debug/WuWaConfig-debug.apk
```

Chạy bốn lệnh trên theo đúng thứ tự trước khi mở PR — đó cũng là thứ tự CI dùng.

> [!IMPORTANT]
> **Ký bản release cố ý không có keystore dự phòng.** `assembleRelease` sẽ ném
> `GradleException` rõ ràng trừ khi có đủ *cả bốn* giá trị `storeFile`, `storePassword`,
> `keyAlias` và `keyPassword` — qua `keystore.properties` ở gốc repo (đã gitignore) hoặc các
> biến môi trường `STORE_FILE` / `STORE_PASSWORD` / `KEY_ALIAS` / `KEY_PASSWORD`. Một APK
> được ký lặng lẽ sẽ vượt qua kiểm tra chứng chỉ của UpdateManager và được phát cho toàn bộ
> người dùng.

Bản debug dùng `applicationIdSuffix = ".debug"`, nên có vùng lưu trữ và preferences riêng và
bị UpdateManager từ chối đúng như mong đợi khi đối chiếu với bản release — và ngược lại.

> [!NOTE]
> `compileSdk` **37 là mức sàn bắt buộc**, không phải sở thích: `android.app.appfunctions`
> chỉ tồn tại trong `android.jar` của android-37, hạ xuống 36 sẽ làm hỏng `kspDebugKotlin`.
> `targetSdk` vẫn là 36. Sau khi đổi bất kỳ phiên bản nào trong `gradle/libs.versions.toml`,
> hãy làm mới tệp ghim phụ thuộc:
>
> ```bash
> ./gradlew --write-verification-metadata sha256 help
> ```
>
> `gradle/verification-metadata.xml` được commit và là bắt buộc; thiếu nó build sẽ thất bại.

### Bộ công nghệ

| Hạng mục | Lựa chọn |
|---|---|
| Ngôn ngữ | Kotlin 2.4.21, JDK 17, AGP 9.4.1, KSP 2.3.12 |
| UI | Jetpack Compose, Material 3, BOM 2026.09.00 |
| Điều hướng | Navigation 3 (`navigation3-runtime` / `-ui` 1.1.7), khóa route `@Serializable` có kiểu |
| Kiến trúc | MVVM — 11 `AndroidViewModel` + `StateFlow`, `Application` làm service locator |
| Async | kotlinx-coroutines 1.11.0 |
| Media | Coil 3.6.3, Media3 ExoPlayer 1.11.1 |
| Bảo mật | `AndroidKeyStore` của nền tảng (AES-256-GCM), Shizuku UserService, DocumentFile |
| Tuần tự hóa | Gson 2.14.0, kotlinx-serialization (khóa điều hướng) |
| Agent | `androidx.appfunctions` 1.0.0-alpha13 |
| SDK | min 26 · target 36 · compile 37 |
| Chất lượng | ktlint CLI 1.0.1 (plugin 14.2.0) · Android Lint · JUnit 4.13.2 · Mockito 5.24.0 |

---

## Kiến trúc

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

### Các quyết định thiết kế đáng chú ý

- **Navigation 3 thay cho Navigation 2.** Các route dạng chuỗi trước đây giờ là đối tượng
  `NavKey` `@Serializable`, nên một lỗi gõ trong `navigate()` là lỗi biên dịch thay vì no-op
  im lặng. `DestinationsTest` khóa serial name của từng key: `rememberNavBackStack` lưu stack
  qua saved state, nên đổi tên key sẽ làm hỏng việc khôi phục back-stack sau khi cập nhật.
- **Toàn bộ 11 ViewModel được nâng lên `MainActivity`.** `navigation3-runtime` không cung cấp
  decorator `ViewModelStoreOwner` cho từng entry, nên `viewModel()` bên trong `entry` sẽ lặng
  lẽ rơi xuống Activity — làm như vậy khiến phạm vi trở nên rõ ràng.
- **Một tiến trình `UserService` riêng của Shizuku.** Vì thế `WuWaConfigApp.onCreate()` chạy
  hai lần: một lần trong ứng dụng, một lần với uid 2000 và không truy cập được vùng lưu trữ
  của ứng dụng. Guard `isUserServiceProcess()` trả về trước mọi bước bootstrap; bất cứ thứ gì
  ném ra phía trên guard đó đều khiến binder của Shizuku timeout mà không có chẩn đoán.
- **Trình tối ưu CVar là bộ viết lại, không phải bộ kiểm tra.** Mọi dòng nó chạm vào vẫn được
  giữ nguyên tại chỗ kèm comment `; [CVarDB] <lý do>`, nên một lần deploy luôn có thể soi lại
  và hoàn tác, thay vì âm thầm mất mát.

### AppFunctions

`BaseWuWaAppFunctionService` công bố mười ba hàm chỉ đọc cho agent hệ thống —
`listPresets`, `generateConfig`, `getDeviceProfile`, `recommendPreset`, `analyzeGameLog`,
`getCachedLogAnalysis`, `getCachedBattleStats`, `getDeployHistory`, `getDeployOutcome`,
`getGachaPrediction`, `getGachaStats`, `lookupCvar`, `listBackups`. KSP sinh subclass service
và schema tài sản của nó ngay khi biên dịch.

Kiểm tra bề mặt này trên thiết bị đã kết nối:

```bash
adb shell cmd app_function list-app-functions

adb shell cmd app_function execute-app-function \
  --package com.wuwaconfig.app.debug \
  --function 'com.wuwaconfig.app.appfunctions.BaseWuWaAppFunctionService#listPresets'
```

> [!NOTE]
> Service buộc phải `exported="true"` — hệ thống là bên gọi — và được bảo vệ bằng
> `android:permission="BIND_APP_FUNCTION_SERVICE"`. Các thao tác thay đổi thiết bị cố ý
> *không* được công bố: chúng cần một phiên backend đang sống, và một số sẽ phá hủy trạng thái
> không thể khôi phục. Mã định danh tài khoản trong chỉ số trận đấu và bearer token trong
> lịch sử gacha không được đưa vào DTO.

---

## Quyền riêng tư & bảo mật

- **Không telemetry.** Không có Firebase, Crashlytics hay Sentry. Ứng dụng không bao giờ liên
  hệ với server mà bạn không chủ động gọi tới.
- **Không có lưu lượng cleartext.** `network_security_config.xml` không có ngoại lệ cleartext;
  mọi HTTP client dùng HTTPS với trust mặc định của nền tảng, còn ADB dùng socket TCP thô.
  Lịch sử gacha được broadcast trong nội bộ tiến trình qua `LocalBroadcastManager`.
- **Khóa được mã hóa khi lưu.** Phần khóa ADB được ghi qua khóa AES-256-GCM của
  `AndroidKeyStore` (`AdbKeyVault`). Phụ thuộc `androidx.security:security-crypto` đã lỗi thời
  chỉ còn để đọc được các blob Tink do bản cũ ghi ra — nếu khóa không đọc được, danh tính ADB
  của người dùng sẽ âm thầm bị xoay và buộc phải xác thực RSA lại.
- **Tắt sao lưu.** `allowBackup="false"`, nên không thể trích xuất gì qua sao lưu Android.
- **Provider được bảo vệ bằng quyền.** `ShizukuProvider` bị khóa sau
  `INTERACT_ACROSS_USERS_FULL`. Đây là yêu cầu của Shizuku chứ không phải sơ suất:
  `ShizukuProvider.call()` không hề kiểm tra bên gọi, và nếu thiếu thuộc tính này, bất kỳ ứng
  dụng nào đã cài đều có thể lấy đi binder Shizuku đang sống.
- **Bản release được gia cố.** R8 với `isShrinkResources`; `Log.d` / `Log.v` bị loại bỏ và
  các quy tắc keep được thu hẹp về đúng những gì reflection thực sự cần.

Xem [SECURITY.md](SECURITY.md) để biết chính sách bảo mật đầy đủ — muốn báo lỗ hổng, hãy mở
[GitHub Security Advisory](https://github.com/B3rr7/WuWa-Config-Android/security/advisories/new)
riêng tư và không kèm dữ liệu nhạy cảm trong báo cáo issue.

---

## Công bố về AI

Các công cụ hỗ trợ AI được dùng trong quá trình phát triển, kiểm thử, viết tài liệu và đánh
giá, và hai bản dịch README tiếng Indonesia, tiếng Việt được tạo bằng AI. Mọi thay đổi đều
được người duy trì xem xét trước khi phát hành. Bản thân ứng dụng không có AI runtime, không
telemetry và không gửi dữ liệu tới các dịch vụ AI. Một số tệp trợ lý/công cụ cục bộ
(`AGENTS.md`, script phụ trợ và báo cáo cục bộ) không nằm trong cây mã nguồn hiện tại; bản cũ
có thể vẫn còn thấy trong lịch sử git.

---

## Giấy phép

Mã nguồn và tài liệu gốc của WuWaConfig được cấp phép theo [MIT License](LICENSE). Các tài
sản trong game Wuthering Waves — bao gồm hình ảnh nhân vật, avatar, sprite, biểu tượng và
ảnh chụp màn hình có hiển thị chúng — **bị loại trừ khỏi giấy phép MIT** và vẫn thuộc quyền
sở hữu của Kuro Games cùng các chủ sở hữu quyền tương ứng; xem [NOTICE](NOTICE). Điều này
không cấp quyền sử dụng lại tài sản trong game và không loại bỏ rủi ro bị chủ sở hữu quyền
yêu cầu gỡ bỏ.

---

## Ghi công

- **Kuro Games** — [Wuthering Waves](https://wutheringwaves.kurogames.com/), hướng dẫn chính
  thức, SDK và API gacha của game (build nhân vật, cờ nhân vật nổi bật, đăng nhập passport,
  danh sách người chơi, lịch sử convene), cùng hình ảnh nhân vật, vũ khí và vật phẩm được
  đóng gói trong `gacha_avatars/` (192 tệp) và `material_icons/` (160 tệp), và được hiển thị
  trên trang web tại `site/mall/`. Mọi tên game, hình ảnh nhân vật và dữ liệu trong game đều
  thuộc Kuro và không nằm trong giấy phép MIT (xem [NOTICE](NOTICE)); mọi lệnh gọi API đều do
  người dùng khởi tạo và ứng dụng không giữ thông tin đăng nhập Kuro nào.
- **Wuthering Waves Wiki (wiki.gg)** — wiki cộng đồng, nguồn của hình ảnh được đóng gói và
  bảng chi phí vật liệu cho máy tính, được cập nhật bởi `tools/download_gacha_avatars.py`,
  `tools/download_material_icons.py` và `tools/update_calculator_data.py`.
- **Rajdhani Bold** (Indian Type Foundry, [SIL OFL 1.1](https://scripts.sil.org/OFL)) —
  typeface UI được đóng gói.

---

## Cộng đồng

- [GitHub](https://github.com/B3rr7/WuWa-Config-Android) — issue và bản phát hành
- [Website](https://b3rr7.github.io/WuWa-Config-Android/)
- [YouTube — Player42](https://www.youtube.com/@Player42_g)
- [Telegram](https://t.me/Yt_Player42) · [Discord](https://discord.gg/5WP9nN2e2s)

Báo cáo issue và bug là đóng góp hữu ích nhất — model thiết bị, ROM, backend đang dùng và
đoạn text lỗi chính xác sẽ giúp rất nhiều.

---

<div align="center">

**Made for Rovers — by Rovers.**

[Back to top](#wuwaconfig)

</div>
