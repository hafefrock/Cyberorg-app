# Cyberorg AI Roadmap

Dokumen ini merangkum arsitektur dan peta jalan (*roadmap*) pengembangan fitur **Cyberorg AI** — asisten *coding*, otomasi sistem, dan agen *Model Context Protocol (MCP)* terpadu yang berjalan baik **di dalam aplikasi Cyberorg** maupun **di luar aplikasi** melalui *floating overlay*.

Terakhir diperbarui: 22 Desember 2026.

---

## Arsitektur Utama: Hybrid Dual-Engine & MCP Agent

Cyberorg AI dirancang dengan prinsip **Hybrid Dual-Engine** dan **Single Shared Brain**:

1. **Mesin Cloud Utama: Google Antigravity (BYOK / *Bring Your Own Key*)**
   - Menggunakan **Google Antigravity (`antigravity-preview-09-2026`)** melalui **Gemini Interactions API (`POST /v1beta/interactions`)** dengan `"environment": "remote"`. Sandbox dipakai ulang antar pesan (`environment` + `previous_interaction_id`), jawaban dialirkan lewat **SSE** dengan *polling* sebagai cadangan, dan langkah agen tampil sebagai kartu langkah.
   - Tombol **Berhenti** benar-benar membatalkan agen di sisi server, bukan hanya menutup tampilan.
   - Dua mode di bilah AI: **Cepat** (Gemini `generateContent`, jawaban langsung) dan **Agen** (Antigravity, bisa menjalankan kode di sandbox).
   - Memakai API Key Google AI Studio milik pengguna sendiri (mendukung kuota gratis / *rate-limit*) yang disimpan aman dengan enkripsi **AES-256-GCM (`EncryptedSharedPreferences`)** di perangkat (tanpa *hardcoded key*).
   - Penyedia lain yang tampil di pengaturan: **Gemini**, **Groq**, **OpenRouter**, dan **Custom OpenAI-Compatible Endpoint**. ChatGPT, Claude, dan DeepSeek sudah dihapus agar pengaturan lebih sederhana.
2. **Mesin Lokal Offline (`llama.cpp` di Lingkungan Termux)**
   - Menjalankan `llama-server` lokal pada `127.0.0.1:8080/v1` secara *offline* tanpa kuota internet, dengan jawaban yang dialirkan (*streaming*) dan mode ringan untuk perangkat lemah.
   - **`llama-server` prebuilt**: biner per varian CPU (arm64 base/dotprod/i8mm dan arm32 NEON) dibuat oleh GitHub Actions dan diunduh aplikasi; kompilasi di perangkat hanya menjadi cadangan. Pemasangan berjalan di **terminal yang terlihat** dan tidak membutuhkan izin tampil di atas aplikasi lain.
   - Katalog model `.gguf` siap unduh + rekomendasi otomatis berdasarkan RAM (kelas **2–4 GB**, **4–6 GB**, **8 GB+**), impor `.gguf` via SAF, serta pembatas konteks `--ctx-size` (`2048` / `4096` / `8192`).
3. **Agen MCP Nyata (*Tool Calling* dengan Persetujuan Pengguna)**
   - Terhubung langsung ke `AppRegistry` di `:mcpbase` (`files_*`, `termux_*`, `device_*`, `notes_*`, `installedapps_*`, dan konektor eksternal).
   - Setiap eksekusi tool penting melewati **Kartu Persetujuan Interaktif** (*Izinkan* / *Tolak*), dengan opsi *auto-approve* khusus tool baca (*read-only*).
   - Tunnel publik MCP (zrok, Cloudflare) sudah tahan terhadap nama bentrok (409) dan *environment* yang dicabut server (401, otomatis `enable` ulang sekali).
4. **Satu Otak di Dalam & Luar APK**
   - Tab **AI** (layar penuh) di dalam `TermuxActivity` dan jendela mengambang **`FloatingAiService`** berbagi `AiAgentController`, konfigurasi, serta riwayat percakapan yang sama secara *real-time*.

---

## Peta Jalan Implementasi

### Fase 1 — Google Antigravity Cloud, Katalog Model Lokal & MCP Agent *(Selesai)*
- [x] **Mesin Cloud Utama Google Antigravity**: Interactions API, sesi berkelanjutan per thread, *streaming* SSE + *polling* cadangan, pemakaian ulang sandbox, pembatalan agen, dan kartu langkah.
- [x] **Penyimpanan API Key Terenkripsi** per-provider (dengan *fallback* kunci Google AI Studio antara Antigravity & Gemini) melalui `AndroidEncryptedPrefsFactory` (`cyberorg_ai_secure_prefs`).
- [x] **Katalog Model Lokal `.gguf` Ramah RAM** (Qwen3 0.6B, Llama 3.2 1B, Gemma 3 1B, Qwen2.5-Coder 1.5B/3B, Gemma 4 E2B) dengan deteksi RAM & pengunduh progresif.
- [x] **Impor `.gguf` Lokal via SAF** tanpa izin penyimpanan luas.
- [x] **Kontrol `llama.cpp` Terpadu**: pemasangan `llama-server` prebuilt di terminal terlihat, Start/Stop server, `ctxSize`, mode ringan, dan saran kecepatan.
- [x] **Tab AI di Navigasi Utama**: chat multi-thread tersimpan lokal, kartu prompt cepat, blok kode dengan salin, **Simpan**, & **Jalankan di Terminal**, kartu persetujuan tool MCP, dan keyboard yang tidak menutupi kolom ketik.
- [x] **Lampiran** gambar + berkas teks (maks. 3 per pesan; gambar diperkecil ≤1600 px) dan **Berkas Sandbox** untuk mengambil hasil kerja agen.

### Fase 2 — Outside-APK Floating AI Overlay *(Selesai)*
- [x] **`FloatingAiService`** berbasis `SYSTEM_ALERT_WINDOW` yang dapat digeser, diubah ukuran, diminimalkan menjadi gelembung, dan diperbesar kembali ke Tab AI.
- [x] **Kontrol Langsung di Luar Aplikasi**: ganti model/provider cepat, kirim prompt, terima persetujuan tool MCP, salin jawaban, dan kirim perintah kode ke terminal Termux dari atas aplikasi lain.

### Infrastruktur Pendukung *(Selesai)*
- [x] **CI APK per arsitektur** (`build-apk.yml`): APK arm64-v8a, armeabi-v7a, x86, x86_64 terpisah (plus universal) sebagai *artifact*.
- [x] **CI Unit Test** (`unit-tests.yml`): menjalankan `:mcpbase:testDebugUnitTest` pada setiap *push*/PR, meringkas hasilnya di komentar PR, dan menggagalkan job bila ada tes yang gagal. (Sebelumnya CI hanya memeriksa bahwa kode terkompilasi.)

### Fase 3 — Deep Terminal Diagnostics & Coding Workflow *(Selesai, belum diuji di perangkat)*
- [x] **Analisis Error Terminal Satu Ketuk**: membaca *scrollback* sesi Termux aktif, membersihkan kode warna ANSI, menyamarkan rahasia yang jelas (API key, token), lalu mengirimnya sebagai pesan yang terlihat di chat; AI menjelaskan penyebab dan memberi perintah perbaikan di blok kode yang bisa dijalankan.
- [x] **File Diff & Patch Preview**: kartu izin untuk tool `files_write` menampilkan baris yang ditambah/dihapus sebelum pengguna menekan *Izinkan* (tidak berlaku bila *auto-approve* atau perubahan dilakukan lewat perintah terminal).
- [x] **Quick Settings Tile & Share Receiver**: tombol *Cyberorg AI* di panel Quick Settings (jendela mengambang bila izinnya sudah ada, selain itu Tab AI) dan menu *Bagikan* teks yang mengisi kolom chat tanpa mengirim otomatis.

### Fase 4 — Multimodal Gemma 4 & Ekosistem Otomasi *(Lanjutan)*
- [x] **Lampiran gambar untuk Gemini Cloud / Antigravity**: tangkapan layar atau foto error dapat dikirim ke agen Antigravity.
- [ ] **Dukungan Multimodal Lokal (`mmproj`)**: lampiran gambar untuk Gemma 4 lokal lewat `llama-server`.
- [x] **Generator Skrip Widget & Otomatisasi** *(belum diuji di perangkat)*: alat `automation_*` membuat skrip `~/.shortcuts` dan aturan otomatisasi dari instruksi bahasa alami, selalu lewat kartu izin untuk perubahan. Aktif bila kontrol terminal diizinkan; hanya mesin cloud (mode ringan model lokal tidak mengirim alat).
- [x] **Gateway AI Lokal LAN (Opsional)** *(belum diuji di perangkat)*: menu Pengaturan untuk membagikan endpoint OpenAI-compatible model lokal (MCP opsional, mati secara bawaan) di alamat Wi-Fi privat port 8790 dengan token sendiri. HTTP tanpa enkripsi, jadi hanya untuk jaringan tepercaya; kunci API cloud tidak pernah dibagikan.

---

## Catatan Kualitas

- Status hijau di CI berarti kode **terkompilasi**. Uji di perangkat sungguhan (kecepatan model lokal, Mode Cepat, Berkas Sandbox, pemasangan APK per arsitektur) tetap dilakukan manual dan hasilnya belum tercatat di sini.
- Latensi Antigravity (puluhan detik per pesan) diduga berasal dari sisi server; klien sudah memakai ulang sandbox dan *streaming*.
