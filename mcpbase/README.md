# McpBase (`:mcpbase`)

McpBase adalah fondasi server **Model Context Protocol (MCP)** lokal untuk Android yang berjalan sebagai modul library (`com.android.library`) di dalam aplikasi host **Termux** (`:app`). Secara default McpBase menjalankan satu server Streamable HTTP berbasis Ktor pada `127.0.0.1:8765`, mengekspos aplikasi MCP bawaan maupun connector Android eksternal melalui satu endpoint, serta menyediakan pilihan tunnel agar endpoint tersebut dapat diakses dari luar perangkat.

McpBase dirancang untuk otomasi perangkat yang luas. Dengan izin dan konfigurasi yang sesuai, MCP client dapat membaca/menulis file, membaca dan mengontrol UI Android, membuka aplikasi, mengakses informasi perangkat, menjalankan perintah langsung di sesi Termux, dan menggunakan tunnel publik.

---

## Struktur Folder `mcpbase/`

Modul `:mcpbase` mengikuti struktur standar Gradle Android sejajar dengan `:app`, `:termux-shared`, `:terminal-emulator`, dan `:terminal-view`:

```text
mcpbase/
├── .github/workflows/                 # Resep GitHub Actions untuk build libcloudflared.so & libzrok2.so
│   ├── build-cloudflared.yml
│   └── zrok2-android.yml
├── docs/                              # Dokumentasi kontrak, template connector eksternal, & roadmap McpBase
│   ├── CONNECTOR_STARTER_KIT.md
│   ├── EXTERNAL_CONNECTOR_CONTRACT.md
│   ├── ROADMAP.md
│   └── connector-template/
├── src/
│   ├── main/
│   │   ├── AndroidManifest.xml
│   │   ├── aidl/io/github/hafefrock/mcpbase/connector/
│   │   ├── java/io/github/hafefrock/mcpbase/
│   │   │   ├── McpBaseContainer.kt    # Composition root modul
│   │   │   ├── McpBaseRuntime.kt      # API publik & Compose bridge untuk host Termux
│   │   │   ├── apps/                  # AppRegistry, McpApp bawaan, Accessibility, & TermuxBridge
│   │   │   ├── auth/                  # AuthGate, AuthRateLimiter, EncryptedTokenStore
│   │   │   ├── connector/             # AIDL v1, discovery, validasi descriptor, & approval store
│   │   │   ├── server/                # Ktor CIO HTTP server, JSON-RPC handler, SSE, RequestLogBuffer
│   │   │   ├── service/               # McpForegroundService, Notifikasi terpadu, QS Tile, NetworkMonitor
│   │   │   ├── tunnel/                # TunnelRegistry & provider (Manual, SSH, Cloudflare, zrok)
│   │   │   └── ui/                    # Layar Compose (Beranda, Aplikasi, Pengaturan, Log, Tema)
│   │   └── res/                       # Drawable, font, strings (EN/ID), & config Accessibility
│   └── test/
│       └── java/io/github/hafefrock/mcpbase/   # 21 suite unit test & Robolectric
├── README.md
├── build.gradle.kts
└── proguard-rules.pro
```

---

## Integrasi di Dalam Termux

Di repositori ini, `:mcpbase` bukan aplikasi terpisah melainkan submodul library yang digabungkan langsung ke APK Termux:

- **Inisialisasi runtime**: `TermuxApplication` memanggil `McpBaseRuntime.initialize(...)` dengan `TermuxActivity` sebagai launch target dan `TermuxMcpHost` sebagai bridge eksekusi command Terminal.
- **Antarmuka pengguna**:
  - **Dashboard Termux** menampilkan kartu status & kontrol cepat MCP.
  - **Tab MCP** (`McpBaseRuntime.createMcpTabComposeView`) menampilkan sub-tab **Beranda** (power server, endpoint, test koneksi, preset client) dan **Aplikasi** (saklar app bawaan + pemindaian & persetujuan connector eksternal).
  - **Settings → MCP** (`McpSettingsFragment` → `McpSettingsScreen`) mengelola provider tunnel, token MCP, log request, port server, dan akses sistem khusus MCP (`Accessibility`, `Usage Access`, `Write Settings`).
  - **Pengaturan terpadu** (*All Files Access*, *WakeLock*, *Battery Optimization*, *Notifications*, *Tema*, dan *Kontrol Terminal & Aplikasi Luar*) dikelola dari **Settings** utama Termux dan disinkronkan otomatis ke `McpBaseRuntime` (lihat `roadmap.md` di root repo).

---

## Fitur Utama

- Server MCP Streamable HTTP lokal berbasis Ktor CIO pada `127.0.0.1:8765` secara default.
- JSON-RPC MCP dengan dukungan `initialize`, `notifications/initialized`, `ping`, `tools/list`, dan `tools/call` (mendukung versi protokol hingga `2025-11-25`).
- Notifikasi SSE `notifications/tools/list_changed` melalui `GET /mcp` dan `GET /mcp/{token}` untuk client dengan header `Accept: text/event-stream`.
- Satu endpoint untuk app bawaan dan connector Android eksternal (AIDL v1) dengan penamaan tool `<app_id>_<tool_name>`.
- Autentikasi via header `Authorization: Bearer <token>` atau path `/mcp/{token}`, dilengkapi `AuthRateLimiter` serta rotasi token dengan `EncryptedSharedPreferences`.
- Batas ukuran request body `1 MB` (`MAX_BODY_BYTES = 1_048_576`), isolasi kegagalan per tool, timeout eksekusi default `30` detik (hingga `300` detik untuk tool Termux), dan ring buffer log request lokal dengan masking token pada path.
- Foreground service (`McpForegroundService`) & Quick Settings Tile (`McpQuickSettingsTileService`) dengan pengelompokan notifikasi terpadu bersama `TermuxService`.
- Pemantauan perubahan jaringan (`NetworkMonitor` + `NetworkRestartPolicy`) untuk restart tunnel otomatis saat koneksi berubah atau pulih.
- Pilihan tunnel: **Manual**, **SSH (`localhost.run`)**, **Cloudflare Quick Tunnel**, dan **zrok**.
- Mendukung 3 tema (*Default*, *Cyberpunk*, *Hacker*) dan 2 bahasa (*English* & *Bahasa Indonesia*) mengikuti pengaturan Termux.

---

## MCP Apps Bawaan & Eksternal

Aplikasi MCP bawaan didaftarkan di `McpBaseContainer.kt` dan dapat diaktifkan atau dinonaktifkan dari sub-tab **Aplikasi**. Tool hanya diekspos ketika app terkait aktif dan prasyarat izinnya terpenuhi.

### App Bawaan
- **Demo (`demo`)** — App pengujian ringan (`demo_ping`, `demo_echo`).
- **Catatan / Notes (`notes`)** — Catatan lokal persisten berbasis file JSON (`mcp_notes.json` di internal storage) melalui `JsonFileNotesRepository`.
- **Perangkat / Device (`device`)** — Informasi perangkat, baterai, jaringan, penggunaan aplikasi, serta kontrol volume, brightness, dan screen timeout (bergantung pada izin Android).
- **Files (`files`)** — Membaca, menulis, dan mendaftar isi direktori dari dua sumber root: **SAF folder** (`OpenDocumentTree`) atau **Device storage** (`MANAGE_EXTERNAL_STORAGE`). Validasi path menolak path absolut maupun segmen `.` dan `..`.
- **Screen (`screen`)** — Menggunakan `McpAccessibilityService` untuk membaca hierarki UI, mengetuk elemen/koordinat, mengetik teks, scroll, aksi global (Back, Home, Recents, Notifications, Quick Settings), dan membuka aplikasi, disertai `SensitiveScreenGuard` untuk menyaring layar bank dan kolom password.
- **Termux (`termux`)** — Menjalankan perintah shell (`bash -lc`), executable terpisah, script, working directory, timeout hingga 300 detik, dan pemasangan paket. Di dalam host Termux, eksekusi diteruskan langsung ke `TermuxService` lewat `TermuxMcpHost` dan mengikuti saklar terpadu **Settings → Kontrol Terminal & Aplikasi Luar** (`allow-external-apps` di `termux.properties`).
- **Installed Apps (`installed_apps`)** — Mendaftar dan membuka aplikasi terpasang berdasarkan nama tampilan atau package name.

### Connector Aplikasi Eksternal (`connector/`)
Selain app bawaan, tab **Aplikasi** menyediakan tombol **Pindai connector eksternal** untuk menemukan aplikasi Android lain yang mengiklankan service `com.hafefrock.mcpbase.MCP_TOOL_SERVICE`. Connector eksternal bersifat *default-off* dan wajib diverifikasi package, sertifikat signer SHA-256, serta disetujui pengguna terlebih dahulu.

- Spesifikasi protokol & batas payload: [External Connector Contract v1](docs/EXTERNAL_CONNECTOR_CONTRACT.md)
- Panduan & template service siap salin: [Connector Starter Kit](docs/CONNECTOR_STARTER_KIT.md)
- Roadmap pengembangan fitur internal McpBase: [Roadmap Pengembangan McpBase](docs/ROADMAP.md)

---

## Endpoint HTTP & Keamanan

Server mendengarkan `127.0.0.1:8765` secara default (port divalidasi `1..65535` pada `McpBaseContainer`).

| Method | Path | Auth | Keterangan |
|---|---|---|---|
| `GET` | `/health` | Tidak | Health check sederhana (`{"ok":true,"name":"mcpbase"}`). |
| `POST` | `/mcp` | Bearer header | Endpoint JSON-RPC MCP utama. |
| `POST` | `/mcp/{token}` | Token path | Alternatif endpoint JSON-RPC dengan token pada path. |
| `GET` | `/mcp` atau `/mcp/{token}` | Bearer / Path | Membuka stream SSE untuk `notifications/tools/list_changed` jika client mengirim header `Accept: text/event-stream`; selain itu mengembalikan `405 Method Not Allowed`. |

- Token pada query string (`?token=...`, `?access_token=...`) ditolak.
- Setiap request `POST` harus berupa satu objek JSON-RPC (batch array ditolak dengan `-32600 Invalid Request`).
- Error tool menggunakan kode JSON-RPC terstruktur (`-32602` untuk input/tool/app tidak valid atau nonaktif, `-32000` untuk error aplikasi/timeout, `-32603` untuk error internal) tanpa membocorkan stack trace ke client.

### Rekomendasi Penggunaan
1. Gunakan token acak `mb_...` dari aplikasi dan jangan bagikan di log, screenshot, atau chat.
2. Aktifkan hanya app MCP, connector eksternal, dan permission yang benar-benar dibutuhkan.
3. Prioritaskan header `Authorization: Bearer <token>` dibanding token di URL path agar tidak tercatat di log proxy/tunnel.
4. Hentikan server/tunnel saat tidak digunakan dan lakukan **Buat ulang token** jika token dicurigai bocor.

---

## Permission Android

Setelah penyatuan dengan host Termux (`roadmap.md` di root repo), deklarasi izin dibagi menjadi dua:

- **Dideklarasikan di `mcpbase/src/main/AndroidManifest.xml`**:
  - `FOREGROUND_SERVICE_SPECIAL_USE` — foreground service server MCP dan tunnel.
  - `WRITE_SETTINGS` — kontrol pengaturan perangkat (brightness, screen timeout) untuk app `device`.
  - `QUERY_ALL_PACKAGES` & `<queries>` — discovery aplikasi terpasang (`installed_apps`) dan service connector eksternal (`com.hafefrock.mcpbase.MCP_TOOL_SERVICE`).
  - `BIND_ACCESSIBILITY_SERVICE` (`McpAccessibilityService`) & `BIND_QUICK_SETTINGS_TILE` (`McpQuickSettingsTileService`).
- **Dideklarasikan di host `app/src/main/AndroidManifest.xml`**:
  - `INTERNET`, `ACCESS_NETWORK_STATE`, `FOREGROUND_SERVICE`, `WAKE_LOCK`, `POST_NOTIFICATIONS`, `MANAGE_EXTERNAL_STORAGE`, dan `PACKAGE_USAGE_STATS`.

---

## Tunnel & Native Binary

Provider tunnel yang tersedia:
- **Manual** — memakai URL publik yang diisi manual oleh pengguna.
- **SSH / localhost.run** — reverse SSH forwarding via `sshj` dengan verifikasi host key TOFU dan reconnect otomatis.
- **Cloudflare** — menjalankan `libcloudflared.so`.
- **zrok** — menjalankan `libzrok2.so` dengan kredensial & reserved name terenkripsi.

Binary `libcloudflared.so` dan `libzrok2.so` tidak disimpan statis di `mcpbase/`; saat build dari root repo, task `downloadMcpTunnelLibs` di `app/build.gradle` mengunduhnya ke `app/src/main/jniLibs/` (tersedia untuk ABI `arm64-v8a` dan `armeabi-v7a`). Resep build binary dari source Go tetap terdokumentasi di `mcpbase/.github/workflows/build-cloudflared.yml` dan `mcpbase/.github/workflows/zrok2-android.yml`.

---

## Build dan Test

Seluruh build dan unit test dijalankan dari **root repository** (`termux-app`), dengan `ANDROID_HOME` / `ANDROID_SDK_ROOT` dan JDK 17+ terkonfigurasi:

```bash
# Build APK gabungan Termux + McpBase (debug)
./gradlew :app:assembleDebug

# Jalankan seluruh unit test modul McpBase
./gradlew :mcpbase:testDebugUnitTest

# Jalankan unit test app host
./gradlew :app:testDebugUnitTest
```

> Catatan: jangan memasukkan API key, keystore produksi, atau `local.properties` ke repository.

---

## Menambah `McpApp` atau `TunnelProvider` Baru

### Menambah `McpApp` Bawaan
1. Buat implementasi `McpApp` di `mcpbase/src/main/java/io/github/hafefrock/mcpbase/apps/`.
2. Gunakan `id` unik tanpa spasi/underscore; nama tool publik otomatis menjadi `<id>_<tool_name>`.
3. Validasi seluruh argumen di `callTool()` dan kembalikan `isError = true` beserta pesan aman bila input tidak valid.
4. Daftarkan instance ke `AppRegistry` di `McpBaseContainer.kt` dan tambahkan unit test di `mcpbase/src/test/`.

*(Jika ingin menambahkan tool dari aplikasi Android terpisah tanpa mengubah source `:mcpbase`, gunakan kontrak AIDL v1 pada [Connector Starter Kit](docs/CONNECTOR_STARTER_KIT.md).)*

### Menambah `TunnelProvider`
1. Buat implementasi `TunnelProvider` di `mcpbase/src/main/java/io/github/hafefrock/mcpbase/tunnel/`.
2. Kelola state `Idle`, `Starting`, `Running`, dan `Error` secara konsisten, hentikan proses pada `stop()`, dan jangan menulis credential/token ke log.
3. Daftarkan provider ke `tunnelRegistry` di `McpBaseContainer.kt` beserta unit test terkait.

---

## Struktur Unit Test (`mcpbase/src/test/java/io/github/hafefrock/mcpbase/`)

Saat ini terdapat 21 suite unit test untuk modul `:mcpbase`:

- `ActiveServiceNotificationCoordinatorTest`
- `AppRegistryResilienceTest`
- `AuthRateLimiterTest`
- `BuiltInAppsTest`
- `ClientSetupFormatterTest`
- `CloudflareUrlParserTest`
- `EncryptedTokenStoreRecoveryTest`
- `ExternalConnectorApprovalStoreTest`
- `ExternalConnectorDiscoverySnapshotStoreTest`
- `ExternalConnectorManagerSnapshotTest`
- `ExternalConnectorToolCacheStoreTest`
- `ExternalConnectorToolDescriptorParserTest`
- `LhrLifeHostParserTest`
- `McpConnectorContractTest`
- `McpServerTest`
- `NetworkRestartPolicyTest`
- `SensitiveScreenGuardTest`
- `ServicePreferencesTest`
- `ThemePreferencesTest`
- `TunnelTest`
- `ZrokTunnelTest`

---

## Lisensi & Kontribusi

Periksa file lisensi repository utama serta lisensi binary/dependency pihak ketiga (`cloudflared`, `zrok2`, `sshj`, `ktor`) sebelum mendistribusikan APK. Pastikan setiap penambahan app, connector, atau provider menyertakan dokumentasi izin, dampak keamanan, validasi input, dan unit test yang relevan.
