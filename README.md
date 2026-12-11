# Cyberorg

**Cyberorg** adalah aplikasi terminal Linux dan lingkungan *Model Context Protocol (MCP)* terpadu untuk Android. Aplikasi ini menggabungkan emulator terminal kompatibel ekosistem paket `pkg`/`apt` (`com.termux`), dasbor kontrol cepat, terminal mengambang (*floating terminal*), otomasi terjadwal, widget skrip layar utama, klien desktop VNC, serta server MCP lokal (`:mcpbase`) lengkap dengan dukungan tunnel ke klien AI.

---

## Fitur Utama

- **Terminal Linux & Dasbor Terpadu** — Sesi multi-terminal penuh, dasbor status sistem, perintah cepat, monitor sesi aktif, dan penampil desktop VNC bawaan.
- **Floating Terminal, Automation & Widget Bawaan** — Jendela terminal mengambang di atas aplikasi lain, aturan otomasi berbasis pemicu/jadwal, dan eksekusi skrip `~/.shortcuts` langsung dari Home Screen Widget.
- **Server MCP Lokal (`:mcpbase`)** — Server *Streamable HTTP* Ktor CIO bawaan pada `127.0.0.1:8765` dengan autentikasi token (`Authorization: Bearer <token>` atau `/mcp/{token}`), pengelompokan izin terpadu, dan pilihan tunnel (**Manual**, **SSH / `localhost.run`**, **Cloudflare**, dan **zrok**).
- **Ekstensibel lewat App Internal maupun Konektor Eksternal** — Mendukung penambahan *tool* MCP baik langsung di dalam modul `:mcpbase` maupun dari aplikasi Android terpisah melalui kontrak AIDL v1.
- **Tampilan & Bahasa** — Mendukung tema *Default*, *Cyberpunk*, dan *Hacker*, serta bahasa *Indonesia* dan *English*.

---

## Struktur Modul Proyek

```text
.
├── app/                   # Host aplikasi Android Cyberorg (Dashboard, Terminal UI, Floating, Automation, Widget, Desktop VNC, Settings)
├── mcpbase/               # Library server MCP lokal, tunnel provider, app MCP bawaan, discovery konektor AIDL, & UI Compose MCP
│   ├── docs/              # Kontrak & starter kit resmi untuk pengembang konektor eksternal
│   └── .github/workflows/ # Resep build native binary libcloudflared.so & libzrok2.so
├── termux-shared/         # Utilitas, konstanta, preferensi, & environment shell (kompatibel $PREFIX / com.termux)
├── terminal-emulator/     # Engine emulator terminal
└── terminal-view/         # Komponen tampilan terminal Android
```

---

## Dokumentasi McpBase (Bacaan Utama)

Seluruh detail arsitektur MCP, endpoint HTTP, keamanan token, daftar app bawaan, hingga kontrak konektor eksternal tersedia langsung di folder `mcpbase/`:

- **[Dokumentasi Lengkap McpBase (`mcpbase/README.md`)](mcpbase/README.md)** — Arsitektur server MCP, daftar endpoint (`/health`, `/mcp`, SSE), app bawaan, permission Android, tunnel, dan daftar unit test.
- **[Peta Jalan Cyberorg AI (`AI_ROADMAP.md`)](AI_ROADMAP.md)** — Arsitektur Hybrid AI (Cloud BYOK & Lokal `llama.cpp`), katalog model `.gguf`, Agen MCP, dan *Floating AI Overlay* di luar aplikasi.
- **[Connector Starter Kit (`mcpbase/docs/CONNECTOR_STARTER_KIT.md`)](mcpbase/docs/CONNECTOR_STARTER_KIT.md)** — Panduan langkah demi langkah membuat aplikasi Android konektor eksternal baru dari template.
- **[External Connector Contract v1 (`mcpbase/docs/EXTERNAL_CONNECTOR_CONTRACT.md`)](mcpbase/docs/EXTERNAL_CONNECTOR_CONTRACT.md)** — Spesifikasi resmi kontrak AIDL v1, metadata `<service>`, batas payload Binder, validasi JSON Schema, dan model *trust/approval*.
- **[Template Konektor Siap Salin (`mcpbase/docs/connector-template/`)](mcpbase/docs/connector-template/)** — Contoh kode `aidl/`, `McpBoundService.kt`, `ExampleConnectorService.kt`, dan `AndroidManifest.xml.example`.

---

## Cara Menambahkan Aplikasi MCP

Ada dua cara untuk menambahkan *tool* baru ke server MCP **Cyberorg**:

### 1. Menambahkan Aplikasi MCP Internal (di dalam `:mcpbase`)

Cocok jika *tool* terintegrasi langsung ke dalam APK Cyberorg (seperti `DemoMcpApp`, `NotesMcpApp`, `DeviceMcpApp`, `FilesMcpApp`, `ScreenMcpApp`, atau `TermuxMcpApp`).

1. **Buat class implementasi `McpApp`** di `mcpbase/src/main/java/io/github/hafefrock/mcpbase/apps/`:
   - Tentukan `id` unik huruf kecil tanpa spasi/underscore (mis. `"weather"`). Nama *tool* yang diekspos ke klien MCP otomatis menjadi `<id>_<tool_name>` (mis. `weather_get-forecast`).
   - Definisikan daftar `tools` (`McpToolDefinition`) beserta JSON Schema pada `inputSchema`.
   - Implementasikan `callTool(toolName, arguments)`, validasi seluruh argumen secara ketat, dan kembalikan `McpToolResult(..., isError = true)` dengan pesan aman jika input gagal (jangan melempar stack trace ke klien).
   - Gunakan `mcpbase/src/main/java/io/github/hafefrock/mcpbase/apps/DemoMcpApp.kt` sebagai contoh paling ringkas.
2. **Daftarkan ke `AppRegistry`** di `mcpbase/src/main/java/io/github/hafefrock/mcpbase/McpBaseContainer.kt`:
   ```kotlin
   val appRegistry: AppRegistry =
     AppRegistry(
       initialApps = listOf(
         DemoMcpApp(),
         // ... app bawaan lainnya ...
         MyCustomMcpApp(),
       )
     )
   ```
3. *(Opsional)* Tambahkan judul/deskripsi tampilan di `mcpbase/src/main/res/values/strings.xml` dan `values-in/strings.xml` bila ingin nama lokal khusus.
4. **Tambahkan unit test** di `mcpbase/src/test/java/io/github/hafefrock/mcpbase/` untuk menguji input valid, input invalid, dan batas error.

### 2. Menambahkan Aplikasi Konektor MCP Eksternal (APK Terpisah via AIDL v1)

Cocok jika Anda atau pihak ketiga ingin menyediakan *tool* dari aplikasi Android terpisah tanpa memodifikasi kode sumber Cyberorg.

1. **Salin template & AIDL kontrak v1** dari [`mcpbase/docs/connector-template/`](mcpbase/docs/connector-template/) ke proyek Android aplikasi konektor Anda.
2. **Implementasikan service** turunan `McpBoundService` (`toolDescriptors()` dan `executeTool()`) tanpa menambahkan prefix `connector_id` pada nama *tool* lokal (host Cyberorg/McpBase yang otomatis menambahkan `<connector_id>_`).
3. **Deklarasikan `<service>` di `AndroidManifest.xml`** aplikasi konektor dengan action `com.hafefrock.mcpbase.MCP_TOOL_SERVICE` serta metadata wajib (`ID`, `APP_NAME`, `CONTRACT_VERSION`, `DISPLAY_NAME`, `CAPABILITIES`, `REQUIRES_APPROVAL`).
4. **Pasang & setujui di Cyberorg**:
   - Instal APK konektor di perangkat yang sama dengan Cyberorg.
   - Buka tab **MCP → Aplikasi**, ketuk **Pindai connector eksternal** (*Scan external connectors*), periksa package dan sidik jari sertifikat SHA-256, lalu beri persetujuan.

> Untuk aturan lengkap penamaan, ukuran payload maksimum (`64 KiB` / `256 KiB`), URI `content://`, cancellation, dan checklist keamanan, baca langsung **[`CONNECTOR_STARTER_KIT.md`](mcpbase/docs/CONNECTOR_STARTER_KIT.md)** dan **[`EXTERNAL_CONNECTOR_CONTRACT.md`](mcpbase/docs/EXTERNAL_CONNECTOR_CONTRACT.md)**.

---

## Cara Build APK & Menjalankan Test

Proyek ini menggunakan **JDK 17+**, **Android SDK** (`compileSdk 36`, `ndk 29.0.14206865`), dan memerlukan koneksi internet pada build pertama untuk mengunduh bootstrap paket (`downloadBootstraps`) serta library tunnel (`downloadMcpTunnelLibs`).

### Build Lokal

```bash
# 1. Pastikan debug.keystore tersedia di root repo
base64 -d debug.keystore.base64 > debug.keystore

# 2. Build universal Debug APK
./gradlew :app:assembleDebug

# (Opsional) Build APK terpisah per ABI (arm64-v8a, armeabi-v7a, x86, x86_64) + universal
TERMUX_SPLIT_APKS_FOR_DEBUG_BUILDS=1 ./gradlew :app:assembleDebug
```

Output APK berada di `app/build/outputs/apk/debug/`.

### Build Otomatis via GitHub Actions

Workflow CI tersedia di [`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml):
- Berjalan otomatis pada `push` dan `pull_request` ke branch `main` atau `master`.
- Bisa dijalankan manual lewat **Actions → Build APK → Run workflow** untuk memilih varian bootstrap (`apt-android-7` / `apt-android-5`) maupun opsi split APK per ABI.
- Hasil `.apk` dan `sha256sums.txt` dapat diunduh dari bagian **Artifacts**.

### Menjalankan Unit Test

```bash
./gradlew :mcpbase:testDebugUnitTest
```

> **Catatan Kompatibilitas:** Package ID internal (`applicationId` / `$PREFIX`) tetap dipertahankan sebagai `com.termux` agar seluruh repositori paket `pkg`/`apt` dan bootstrap Termux tetap berjalan normal di dalam **Cyberorg**.

---

## Lisensi

Lihat [LICENSE.md](LICENSE.md) untuk detail lisensi utama proyek, serta dokumentasi masing-masing library/binary pihak ketiga pada modul terkait (`:mcpbase`, `:termux-shared`, `:terminal-emulator`).
