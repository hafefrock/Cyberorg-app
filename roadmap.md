# Roadmap Penyatuan Pengaturan & Izin (`app` + `mcpbase`)

Keterangan status:
- ✅ = Sudah dikerjakan & disatukan
- ⬜ = Belum dikerjakan

---

## Poin 1 — Yang SAMA PERSIS (Dobel / Tumpang Tindih antara `app` dan `mcpbase`)

1. ✅ **`MANAGE_EXTERNAL_STORAGE` (Akses semua file)**
   - Disatukan ke *Pengaturan Utama → Kontrol Sistem & Terminal → Akses Semua File* (`all_files_access`), menyinkronkan status `Files` MCP sekaligus menyiapkan symlink `~/storage` Termux saat izin diberikan.
   - Baris duplikat di *Settings → MCP → Akses Sistem* dan deklarasi duplikat izin di `mcpbase/` telah dihapus.
2. ✅ **`WAKE_LOCK` (Cegah HP tidur — Saklar Pintar Terpadu)**
   - Disatukan menjadi 1 saklar pintar di *Pengaturan Utama → Kontrol Sistem & Terminal → WakeLock (Cegah Tidur)* (`unified_wake_lock`) yang otomatis hanya mengunci service yang sedang aktif (`TermuxService` jika ada sesi/task Terminal, `McpForegroundService` jika server MCP berjalan) tanpa saling menyalakan service yang mati.
   - Tombol Dashboard, notifikasi Termux, dan notifikasi McpBase semuanya tersinkron ke satu status; saklar duplikat di *Settings → MCP → Lanjutan* dan deklarasi duplikat `WAKE_LOCK` di `mcpbase/` telah dihapus.
3. ✅ **`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` (Baterai tidak dibatasi)**
   - Disatukan ke *Pengaturan Utama → Kontrol Sistem & Terminal → Baterai Tidak Dibatasi* (`battery_unrestricted`) dengan dialog permintaan langsung untuk `com.termux`.
   - Baris duplikat di *Settings → MCP → Akses Sistem* telah dihapus.
4. ⬜ **`POST_NOTIFICATIONS` (Notifikasi)**
   - Ada di kedua manifest dan punya 2 jalur kontrol (*Termux:API → Android Notification Permission* & tombol Power di Tab MCP).
5. ⬜ **`PACKAGE_USAGE_STATS` (Statistik aplikasi)**
   - Tercatat di kedua manifest (`app` & `mcpbase`), namun fiturnya (`device_usage_stats`) dan tombol pengaturannya masih ada di *Settings → MCP → Akses Sistem*.
6. ✅ **`com.termux.permission.RUN_COMMAND` (Kontrol Terminal & Aplikasi Luar)**
   - Disatukan menjadi **saklar tunggal** di *Pengaturan Utama → Kontrol Terminal & Aplikasi Luar* (`allow_external_apps`) yang menyinkronkan eksekusi internal MCP ke `TermuxService` sekaligus mengatur `allow-external-apps = true/false` di `~/.termux/termux.properties` untuk aplikasi luar (`RUN_COMMAND`).
   - Baris *Izin Termux (`RUN_COMMAND`)* di *Settings → MCP → Akses Sistem* dan deklarasi duplikatnya di `mcpbase/` telah dihapus.
7. ✅ **Tema Tampilan (`Default`, `Cyberpunk`, `Hacker`)**
   - Tema MCP sudah mendukung **DayNight** (Terang/Gelap otomatis) dengan kontras yang terbaca baik di kedua mode.
   - Pemilih tema di *Settings → MCP* telah dihapus dan disatukan ke **Settings → Navigasi & Tampilan → Tema**.
8. ⬜ **Izin Dasar Jaringan & Service (`INTERNET`, `ACCESS_NETWORK_STATE`, `FOREGROUND_SERVICE`)**
   - Ada di kedua manifest dan otomatis digabung saat build.

---

## Poin 2 — Yang HAMPIR SAMA (Fungsi Mirip / Satu Keluarga, Beda Mekanisme)

1. ⬜ **Akses Folder & Storage**
   - Termux: `READ_EXTERNAL_STORAGE` / `WRITE_EXTERNAL_STORAGE` + `termux-setup-storage` (`~/storage`) & `TermuxDocumentsProvider`.
   - MCP: Pemilih folder SAF (`OpenDocumentTree`) di Tab MCP → Aplikasi → Files.
2. ⬜ **Akses di Atas Layar / Aplikasi Lain**
   - Termux: `SYSTEM_ALERT_WINDOW` (Floating Terminal, buka terminal dari background Android 10+, `BuiltinApiDispatcher`).
   - MCP: `BIND_ACCESSIBILITY_SERVICE` (`McpAccessibilityService`) di *Settings → MCP → Akses Sistem → Aksesibilitas (Layar)*.
3. ⬜ **Berjalan Otomatis & di Latar Belakang**
   - Termux: `RECEIVE_BOOT_COMPLETED` & `SET_ALARM` untuk *Settings → Automation & Boot*.
   - MCP: `FOREGROUND_SERVICE_SPECIAL_USE`, auto-restart tunnel saat jaringan berubah, dan `McpQuickSettingsTileService`.

---

## Poin 3 — Yang KHUSUS Hanya di Salah Satu Sisi

- ⬜ **Khusus MCP (`mcpbase/`) saja:** `WRITE_SETTINGS` (Ubah setelan layar), `QUERY_ALL_PACKAGES`, `McpAccessibilityService`, `McpQuickSettingsTileService`, `FOREGROUND_SERVICE_SPECIAL_USE`, serta pengaturan Tunnel, Keamanan (token MCP), dan Lanjutan (Log request & Port 8765).
- ⬜ **Khusus Termux (`app/`) saja:** `SYSTEM_ALERT_WINDOW`, `REQUEST_INSTALL_PACKAGES`, `VIBRATE`, `RECEIVE_BOOT_COMPLETED`, `SET_ALARM`, `READ_LOGS`, `DUMP`, `WRITE_SECURE_SETTINGS`, serta pengaturan Navigation & Display, Floating Terminal, Widget & Shortcuts, Automation & Boot, Termux:API, dan Termux (Debugging / Terminal I/O / Terminal View).
