# Cyberorg AI Roadmap

Dokumen ini merangkum arsitektur dan peta jalan (*roadmap*) pengembangan fitur **Cyberorg AI** — asisten *coding*, otomasi sistem, dan agen *Model Context Protocol (MCP)* terpadu yang berjalan baik **di dalam aplikasi Cyberorg** maupun **di luar aplikasi** melalui *floating overlay*.

---

## Arsitektur Utama: Hybrid Dual-Engine & MCP Agent

Cyberorg AI dirancang dengan prinsip **Hybrid Dual-Engine** dan **Single Shared Brain**:

1. **Mesin Cloud Utama: Google Antigravity (BYOK / *Bring Your Own Key*)**
   - Menggunakan **Google Antigravity (`antigravity-preview-09-2026`)** secara langsung melalui **Gemini Interactions API (`POST /v1beta/interactions`)** dengan `"environment": "remote"`, pelacakan sesi berstatus (`previous_interaction_id` & `environment_id`), dan *polling* asinkron serta *tool calling* (`function_call` / `function_result`).
   - Memakai API Key Google AI Studio milik pengguna sendiri (mendukung kuota gratis / *rate-limit*) yang disimpan aman dengan enkripsi **AES-256-GCM (`EncryptedSharedPreferences`)** di perangkat (tanpa *hardcoded key*).
   - Juga mendukung penyedia cadangan: **Gemini (`generateContent`)**, **Groq**, **OpenRouter**, **ChatGPT (OpenAI)**, **Claude (Anthropic)**, **DeepSeek**, serta **Custom OpenAI-Compatible Endpoint** (misalnya Ollama/vLLM di LAN).
2. **Mesin Lokal Offline (`llama.cpp` di Lingkungan Termux)**
   - Menjalankan `llama-server` lokal pada `127.0.0.1:8080/v1` secara *offline* tanpa kuota internet.
   - Dilengkapi katalog model `.gguf` siap unduh di dalam aplikasi + rekomendasi otomatis berdasarkan kapasitas RAM perangkat (kelas **2–4 GB**, **4–6 GB**, dan **8 GB+**), impor file `.gguf` dari penyimpanan via SAF (*Storage Access Framework*), serta pembatas konteks `--ctx-size` (`2048` / `4096` / `8192`) agar ramah memori Android.
3. **Agen MCP Nyata (*Tool Calling* dengan Persetujuan Pengguna)**
   - Terhubung langsung ke `AppRegistry` di `:mcpbase` (`files_*`, `termux_*`, `device_*`, `notes_*`, `installedapps_*`, dan konektor eksternal).
   - Setiap eksekusi tool penting melewati **Kartu Persetujuan Interaktif** (*Izinkan* / *Tolak*), disertai opsi opsional *auto-approve* khusus tool baca (*read-only*).
4. **Satu Otak di Dalam & Luar APK**
   - Tab **AI** di dalam `TermuxActivity` dan jendela mengambang **`FloatingAiService`** berbagi `AiAgentController`, konfigurasi, serta riwayat percakapan yang sama secara *real-time*.

---

## Peta Jalan Implementasi

### Fase 1 — Google Antigravity Cloud, Katalog Model Lokal & MCP Agent *(Selesai)*
- [x] **Mesin Cloud Utama Google Antigravity**: integrasi Gemini Interactions API (`v1beta/interactions`, `agent = "antigravity-preview-09-2026"`, `"environment": "remote"`, *polling* status, dan lanjutan sesi `previous_interaction_id` per thread) + preset cadangan (`GEMINI`, `GROQ`, `OPENROUTER`, `OPENAI`, `ANTHROPIC`, `DEEPSEEK`, `CUSTOM`).
- [x] **Penyimpanan API Key Terenkripsi** per-provider (dengan *fallback* kunci Google AI Studio antara Antigravity & Gemini) melalui `AndroidEncryptedPrefsFactory` (`cyberorg_ai_secure_prefs`).
- [x] **Katalog Model Lokal `.gguf` Ramah RAM** (termasuk **Qwen3 0.6B**, **Llama 3.2 1B**, **Gemma 3 1B**, **Qwen2.5-Coder 1.5B**, **Qwen2.5-Coder 3B**, dan **Gemma 4 E2B**) lengkap dengan deteksi RAM perangkat & pengunduh progresif.
- [x] **Impor `.gguf` Lokal via SAF** (`OpenDocument`) tanpa izin penyimpanan luas.
- [x] **Kontrol `llama.cpp` Terpadu**: pemasangan/build `llama-server`, Start/Stop server, dan pengaturan `ctxSize`.
- [x] **Tab AI di Navigasi Utama**: chat multi-thread tersimpan lokal, chip prompt cepat (*coding*, inspeksi berkas, Termux), blok kode dengan salin & **Jalankan di Terminal**, serta kartu persetujuan tool MCP.

### Fase 2 — Outside-APK Floating AI Overlay *(Selesai)*
- [x] **`FloatingAiService`** berbasis `SYSTEM_ALERT_WINDOW` yang dapat digeser (*drag*), diubah ukuran (*resize*), diminimalkan menjadi gelembung mengambang, dan diperbesar kembali ke Tab AI.
- [x] **Kontrol Langsung di Luar Aplikasi**: ganti model/provider cepat, kirim prompt, terima persetujuan tool MCP, salin jawaban, dan kirim perintah kode langsung ke terminal Termux dari atas aplikasi lain.

### Fase 3 — Deep Terminal Diagnostics & Coding Workflow *(Berikutnya)*
- [ ] **Analisis Error Terminal Satu Ketuk**: membaca *scrollback buffer* sesi Termux aktif untuk menjelaskan penyebab error build/CLI dan menawarkan perintah perbaikannya.
- [ ] **File Diff & Patch Preview**: menampilkan pratinjau *diff* sebelum AI mengubah skrip atau kode di folder kerja pengguna.
- [ ] **Quick Settings Tile & Share Receiver**: memanggil Floating AI langsung dari panel Android Quick Settings atau menu *Share Text/Code* Android.

### Fase 4 — Multimodal Gemma 4 & Ekosistem Otomasi *(Lanjutan)*
- [ ] **Dukungan Multimodal (`mmproj`) & Lampiran Gambar**: analisis tangkapan layar/foto error kode baik melalui Gemini Cloud maupun Gemma 4 lokal.
- [ ] **Generator Skrip Widget & Otomatisasi**: membuat skrip `~/.shortcuts` dan aturan jadwal `AutomationJobService` Cyberorg dari instruksi bahasa alami.
- [ ] **Gateway AI Lokal LAN (Opsional)**: berbagi endpoint OpenAI-compatible + MCP Cyberorg secara aman di jaringan lokal dengan autentikasi token.
