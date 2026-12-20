package com.termux.app.ai;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.termux.app.TermuxActivity;
import com.termux.app.TermuxService;
import com.termux.app.desktop.DeviceHardwareScanner;
import com.termux.app.floating.FloatingAiService;
import com.termux.app.floating.FloatingTerminalService;
import com.termux.shared.shell.ShellUtils;
import com.termux.shared.shell.command.ExecutionCommand.Runner;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.TermuxConstants.TERMUX_APP.TERMUX_SERVICE;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession;
import com.termux.terminal.TerminalSession;

import java.io.File;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import io.github.hafefrock.mcpbase.ai.AiHostBridge;
import io.github.hafefrock.mcpbase.ai.AiOperationCallback;

public final class TermuxAiHostBridge implements AiHostBridge {

    /** Batas tunggu pemasangan llama.cpp; compile dari sumber di HP bisa lama. */
    private static final long LLAMA_INSTALL_TIMEOUT_MS = 180L * 60L * 1000L;

    /**
     * Batas tunggu llama-server siap melayani. Memuat model di HP lambat (apalagi ARM 32-bit) bisa
     * lebih dari 30 detik; selama proses server masih hidup, aplikasi terus menunggu sampai batas ini.
     */
    private static final long LLAMA_START_TIMEOUT_MS = 5L * 60L * 1000L;

    /**
     * Release berisi llama-server siap pakai (dibuat workflow "Build llama-server (Android)"):
     * llama-server-arm64-base, -arm64-dotprod, -arm64-i8mm, -arm32-neon, dan SHA256SUMS.
     */
    private static final String LLAMA_PREBUILT_BASE_URL =
        "https://github.com/hafefrock/Cyberorg-app/releases/download/llama-server";

    /** Level API Android terendah yang dipakai saat membuat biner siap pakai (ANDROID_API_LEVEL di ci/build-llama-server.sh). */
    private static final int LLAMA_PREBUILT_MIN_API = 24;

    private final Context mContext;
    private final Handler mMainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService mExecutor = Executors.newCachedThreadPool();

    public TermuxAiHostBridge(@NonNull Context context) {
        mContext = context.getApplicationContext();
    }

    @Override
    public long getDeviceRamMb() {
        DeviceHardwareScanner.HardwareReport report = DeviceHardwareScanner.scan(mContext);
        return Math.max(0L, report.totalRamBytes / (1024L * 1024L));
    }

    @Override
    public long getAvailableStorageMb() {
        DeviceHardwareScanner.HardwareReport report = DeviceHardwareScanner.scan(mContext);
        return Math.max(0L, report.freeStorageBytes / (1024L * 1024L));
    }

    @NonNull
    @Override
    public String getModelsDirPath() {
        File homeDir = new File(TermuxConstants.TERMUX_HOME_DIR_PATH);
        File aiModelsDir = homeDir.exists() && homeDir.canWrite()
            ? new File(homeDir, ".cyberorg-ai/models")
            : new File(mContext.getFilesDir(), "cyberorg-ai/models");
        if (!aiModelsDir.exists()) {
            aiModelsDir.mkdirs();
        }
        return aiModelsDir.getAbsolutePath();
    }

    @Override
    public boolean isLlamaServerInstalled() {
        return findLlamaServerBinary() != null;
    }

    @Override
    public boolean probeLocalServer(int port) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL("http://127.0.0.1:" + port + "/health");
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(600);
            conn.setReadTimeout(600);
            int code = conn.getResponseCode();
            return code == 200;
        } catch (Exception ignored) {
            return false;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /**
     * Memasang llama.cpp di sesi terminal yang bisa dilihat prosesnya. Sesi dibuat tanpa membuka
     * layar terminal dari layanan (aksi DONT_OPEN_ACTIVITY), jadi tidak butuh izin "Tampil di atas
     * aplikasi lain"; aplikasi sendiri yang pindah ke tab terminal. Skrip menulis log ke
     * ~/.cyberorg-ai/install-llama.log dan, saat selesai, menulis kode keluarnya ke
     * ~/.cyberorg-ai/install-llama.done. Callback dipanggil setelah file itu muncul.
     */
    @Override
    public void installLlamaServer(@NonNull AiOperationCallback callback) {
        mExecutor.execute(() -> {
            if (findLlamaServerBinary() != null) {
                postResult(callback, true, "llama-server sudah terpasang.");
                return;
            }

            File aiDir = new File(TermuxConstants.TERMUX_HOME_DIR_PATH, ".cyberorg-ai");
            File doneFile = new File(aiDir, "install-llama.done");
            File logFile = new File(aiDir, "install-llama.log");
            // Hapus penanda lama supaya hasil pemasangan sebelumnya tidak terbaca sebagai hasil yang ini.
            if (doneFile.exists() && !doneFile.delete()) {
                postResult(callback, false, "Tidak bisa menghapus penanda pemasangan lama: " + doneFile.getAbsolutePath());
                return;
            }

            String dispatchErr = executeTermuxCommand(buildLlamaInstallScript(), false, "Cyberorg AI Pasang llama.cpp");
            if (dispatchErr != null) {
                postResult(callback, false, "Gagal memulai pemasangan llama.cpp: " + dispatchErr);
                return;
            }

            long deadline = System.currentTimeMillis() + LLAMA_INSTALL_TIMEOUT_MS;
            while (System.currentTimeMillis() < deadline) {
                if (doneFile.exists()) {
                    String code = readTail(doneFile, 32).trim();
                    if ("0".equals(code) && findLlamaServerBinary() != null) {
                        postResult(callback, true, "llama.cpp berhasil dipasang. Ketuk Jalankan Server.");
                    } else {
                        postResult(callback, false, "Pemasangan llama.cpp gagal"
                            + (code.isEmpty() ? "" : " (kode " + code + ")")
                            + ". " + lastLogLine(logFile, true) + " Log: ~/.cyberorg-ai/install-llama.log");
                    }
                    return;
                }
                try {
                    Thread.sleep(2000L);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            postResult(callback, false, "Pemasangan llama.cpp belum selesai setelah 3 jam. Periksa ~/.cyberorg-ai/install-llama.log");
        });
    }

    /**
     * Skrip pemasangan non-interaktif. Keluarannya tampil di terminal dan juga disalin ke
     * install-llama.log lewat tee. Sesi dibiarkan terbuka di akhir supaya hasilnya bisa dibaca.
     */
    @NonNull
    private static String buildLlamaInstallScript() {
        return
                "export DEBIAN_FRONTEND=noninteractive\n" +
                "mkdir -p \"$HOME/.cyberorg-ai\"\n" +
                "APT_OPTS=\"-y -o Dpkg::Options::=--force-confold -o Dpkg::Options::=--force-confdef\"\n" +
                "LLAMA_DIR=\"$HOME/.cyberorg-ai/llama.cpp\"\n" +
                "SDK_INT=" + Build.VERSION.SDK_INT + "\n" +
                "MIN_API=" + LLAMA_PREBUILT_MIN_API + "\n" +
                "PREBUILT_BASE='" + LLAMA_PREBUILT_BASE_URL + "'\n" +
                "\n" +
                "# Hitung core yang punya SEMUA flag CPU yang diminta (satu baris \"Features\" per core di /proc/cpuinfo).\n" +
                "cores_with() {\n" +
                "  awk -v want=\"$*\" 'BEGIN { n = split(want, w, \" \") }\n" +
                "    /^Features/ {\n" +
                "      ok = 1\n" +
                "      for (i = 1; i <= n; i++) if (!index(\" \" $0 \" \", \" \" w[i] \" \")) ok = 0\n" +
                "      if (ok) c++\n" +
                "    }\n" +
                "    END { print c + 0 }' /proc/cpuinfo 2>/dev/null\n" +
                "}\n" +
                "\n" +
                "# Pilih varian biner yang aman di SEMUA core. Satu core yang tidak mendukung instruksi sudah cukup\n" +
                "# membuat server crash (SIGILL) begitu thread-nya berpindah ke core itu, jadi varian yang lebih tinggi\n" +
                "# hanya dipilih kalau semua core mendukungnya.\n" +
                "pick_variant() {\n" +
                "  local arch total\n" +
                "  arch=$(uname -m)\n" +
                "  total=$(grep -c '^Features' /proc/cpuinfo 2>/dev/null)\n" +
                "  case \"$arch\" in\n" +
                "    aarch64|arm64)\n" +
                "      if [ \"${total:-0}\" -ge 1 ]; then\n" +
                "        if [ \"$(cores_with asimdhp asimddp i8mm bf16)\" -eq \"$total\" ]; then echo arm64-i8mm; return 0; fi\n" +
                "        if [ \"$(cores_with asimdhp asimddp)\" -eq \"$total\" ]; then echo arm64-dotprod; return 0; fi\n" +
                "      fi\n" +
                "      echo arm64-base\n" +
                "      ;;\n" +
                "    armv7*|armv8l|arm*)\n" +
                "      [ \"${total:-0}\" -ge 1 ] && [ \"$(cores_with neon)\" -eq \"$total\" ] || return 1\n" +
                "      echo arm32-neon\n" +
                "      ;;\n" +
                "    *)\n" +
                "      return 1\n" +
                "      ;;\n" +
                "  esac\n" +
                "}\n" +
                "\n" +
                "# Unduh llama-server siap pakai dari release, cek sha256, uji jalan, lalu taruh di ~/.cyberorg-ai/bin.\n" +
                "# Kembali 0 kalau berhasil. Gagal di langkah mana pun kembali 1 dan pemasangan lanjut ke cara lama.\n" +
                "install_prebuilt() {\n" +
                "  local variant tmp want got ok\n" +
                "  if [ -e \"$HOME/.cyberorg-ai/no-prebuilt\" ]; then\n" +
                "    echo \"[Cyberorg AI] Biner siap pakai dimatikan (ada ~/.cyberorg-ai/no-prebuilt).\"\n" +
                "    return 1\n" +
                "  fi\n" +
                "  if [ -n \"$SDK_INT\" ] && [ \"$SDK_INT\" -lt \"$MIN_API\" ]; then\n" +
                "    echo \"[Cyberorg AI] Biner siap pakai butuh Android API $MIN_API ke atas (HP ini API $SDK_INT).\"\n" +
                "    return 1\n" +
                "  fi\n" +
                "  variant=$(pick_variant) || {\n" +
                "    echo \"[Cyberorg AI] Jenis CPU ini ($(uname -m)) belum punya biner siap pakai.\"\n" +
                "    return 1\n" +
                "  }\n" +
                "  if ! command -v curl >/dev/null 2>&1; then\n" +
                "    echo \"[Cyberorg AI] Memasang curl untuk mengunduh...\"\n" +
                "    apt-get $APT_OPTS install curl >/dev/null 2>&1 || true\n" +
                "    command -v curl >/dev/null 2>&1 || { echo \"[Cyberorg AI] curl tidak tersedia.\"; return 1; }\n" +
                "  fi\n" +
                "  tmp=$(mktemp -d \"$HOME/.cyberorg-ai/unduh.XXXXXX\") || return 1\n" +
                "  ok=0\n" +
                "  echo \"[Cyberorg AI] CPU terdeteksi: varian $variant. Mengunduh llama-server siap pakai (sekitar 10-14 MB)...\"\n" +
                "  if curl -fL --retry 3 --connect-timeout 20 --max-time 900 --progress-bar -o \"$tmp/llama-server\" \"$PREBUILT_BASE/llama-server-$variant\" &&\n" +
                "     curl -fsSL --retry 3 --connect-timeout 20 --max-time 60 -o \"$tmp/SHA256SUMS\" \"$PREBUILT_BASE/SHA256SUMS\"; then\n" +
                "    want=$(awk -v f=\"llama-server-$variant\" '$2 == f { print $1 }' \"$tmp/SHA256SUMS\")\n" +
                "    got=$(sha256sum \"$tmp/llama-server\" | awk '{ print $1 }')\n" +
                "    if [ -z \"$want\" ] || [ \"$want\" != \"$got\" ]; then\n" +
                "      echo \"[Cyberorg AI] Checksum unduhan tidak cocok, biner tidak dipakai.\"\n" +
                "    else\n" +
                "      chmod 755 \"$tmp/llama-server\"\n" +
                "      if \"$tmp/llama-server\" --version >/dev/null 2>&1; then\n" +
                "        mkdir -p \"$HOME/.cyberorg-ai/bin\" && mv -f \"$tmp/llama-server\" \"$HOME/.cyberorg-ai/bin/llama-server\" && ok=1\n" +
                "      else\n" +
                "        echo \"[Cyberorg AI] Biner hasil unduhan tidak bisa dijalankan di HP ini.\"\n" +
                "      fi\n" +
                "    fi\n" +
                "  else\n" +
                "    echo \"[Cyberorg AI] Unduhan gagal (cek koneksi internet).\"\n" +
                "  fi\n" +
                "  rm -f \"$tmp/llama-server\" \"$tmp/SHA256SUMS\"\n" +
                "  rmdir \"$tmp\" 2>/dev/null || true\n" +
                "  [ \"$ok\" -eq 1 ]\n" +
                "}\n" +
                "\n" +
                "build_from_source() {\n" +
                "  apt-get $APT_OPTS install git cmake clang ninja || return 1\n" +
                "  if apt-cache show libandroid-spawn >/dev/null 2>&1; then\n" +
                "    apt-get $APT_OPTS install libandroid-spawn || return 1\n" +
                "  fi\n" +
                "  if [ ! -d \"$LLAMA_DIR\" ]; then\n" +
                "    git clone --depth 1 --progress https://github.com/ggml-org/llama.cpp \"$LLAMA_DIR\" || return 1\n" +
                "  fi\n" +
                "  cd \"$LLAMA_DIR\" || return 1\n" +
                "\n" +
                "  # HP ARM 32-bit (armv7l/armv8l): clang baru sudah punya vcvtnq_s32_f32, sedangkan ggml mendefinisikannya\n" +
                "  # lagi sehingga muncul \"redefinition of vcvtnq_s32_f32\". Definisi milik ggml diberi nama lain.\n" +
                "  case \"$(uname -m)\" in\n" +
                "    armv7*|armv8l|arm)\n" +
                "      hdr=\"ggml/src/ggml-cpu/ggml-cpu-impl.h\"\n" +
                "      if [ -f \"$hdr\" ] && ! grep -q 'ggml_vcvtnq_s32_f32' \"$hdr\"; then\n" +
                "        sed -i 's|inline static int32x4_t vcvtnq_s32_f32(float32x4_t v) {|#define vcvtnq_s32_f32 ggml_vcvtnq_s32_f32\\n&|' \"$hdr\"\n" +
                "      fi\n" +
                "      ;;\n" +
                "  esac\n" +
                "\n" +
                "  # Jumlah proses paralel mengikuti RAM (kira-kira 1,5 GB per proses) supaya tidak dimatikan sistem.\n" +
                "  mem_kb=$(awk '/MemTotal/ {print $2}' /proc/meminfo 2>/dev/null)\n" +
                "  jobs=$(( ${mem_kb:-4000000} / 1500000 ))\n" +
                "  cores=$(nproc 2>/dev/null || echo 2)\n" +
                "  [ \"$jobs\" -gt \"$cores\" ] && jobs=$cores\n" +
                "  [ \"$jobs\" -lt 1 ] && jobs=1\n" +
                "  echo \"[Cyberorg AI] Compile dengan $jobs proses paralel...\"\n" +
                "\n" +
                "  cmake -B build -G Ninja -DCMAKE_BUILD_TYPE=Release -DLLAMA_CURL=OFF || return 1\n" +
                "  if ! cmake --build build --target llama-server -j\"$jobs\"; then\n" +
                "    echo \"[Cyberorg AI] Compile gagal, mencoba ulang tanpa optimasi khusus CPU (GGML_NATIVE=OFF)...\"\n" +
                "    cmake -B build -DGGML_NATIVE=OFF || return 1\n" +
                "    cmake --build build --target llama-server -j\"$jobs\" || return 1\n" +
                "  fi\n" +
                "}\n" +
                "\n" +
                "{\n" +
                "  (command -v termux-wake-lock >/dev/null 2>&1 && timeout 10 termux-wake-lock) || true\n" +
                "  if install_prebuilt; then\n" +
                "    echo '[Cyberorg AI] llama-server siap dipakai.'\n" +
                "  else\n" +
                "    echo '[Cyberorg AI] Memakai cara pemasangan biasa (paket atau compile).'\n" +
                "    echo '[Cyberorg AI] Memperbarui daftar paket...'\n" +
                "    apt-get update && apt-get $APT_OPTS full-upgrade && {\n" +
                "      if apt-cache show llama-cpp >/dev/null 2>&1; then\n" +
                "        echo '[Cyberorg AI] Memasang paket llama-cpp...'\n" +
                "        apt-get $APT_OPTS install llama-cpp\n" +
                "      else\n" +
                "        echo '[Cyberorg AI] Paket llama-cpp tidak ada di repo ini, compile dari sumber (bisa lebih dari satu jam)...'\n" +
                "        build_from_source\n" +
                "      fi\n" +
                "    }\n" +
                "  fi\n" +
                "} 2>&1 | tee \"$HOME/.cyberorg-ai/install-llama.log\"\n" +
                "rc=${PIPESTATUS[0]}\n" +
                "(command -v termux-wake-unlock >/dev/null 2>&1 && timeout 10 termux-wake-unlock) || true\n" +
                "echo $rc > \"$HOME/.cyberorg-ai/install-llama.done\"\n" +
                "echo\n" +
                "if [ \"$rc\" -eq 0 ]; then\n" +
                "  echo '[Cyberorg AI] Selesai. Kembali ke tab AI lalu ketuk Jalankan Server.'\n" +
                "else\n" +
                "  echo \"[Cyberorg AI] Gagal (kode $rc). Log: ~/.cyberorg-ai/install-llama.log\"\n" +
                "fi\n" +
                "exec bash\n";
    }

    /**
     * Baris log yang paling berguna untuk pesan gagal. Dengan preferError: baris "error" terakhir
     * (dimulai dari kata "error", tanpa path panjang di depannya). Kalau tidak ada, atau preferError
     * false, baris terakhir yang tidak kosong.
     */
    @NonNull
    private static String lastLogLine(@NonNull File logFile, boolean preferError) {
        String tail = readTail(logFile, 6000);
        String[] lines = tail.split("\n");
        for (int i = lines.length - 1; preferError && i >= 0; i--) {
            String line = lines[i].trim();
            int idx = line.toLowerCase(Locale.ROOT).indexOf("error");
            if (idx >= 0) {
                return shorten(line.substring(idx));
            }
        }
        for (int i = lines.length - 1; i >= 0; i--) {
            String line = lines[i].trim();
            if (!line.isEmpty()) {
                return shorten(line);
            }
        }
        return "";
    }

    @NonNull
    private static String shorten(@NonNull String line) {
        return line.length() > 120 ? line.substring(0, 120) + "…" : line;
    }

    @NonNull
    private static String readTail(@NonNull File file, int maxBytes) {
        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            long length = raf.length();
            int toRead = (int) Math.min(length, (long) maxBytes);
            raf.seek(length - toRead);
            byte[] buffer = new byte[toRead];
            raf.readFully(buffer);
            return new String(buffer, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    @Override
    public void startLlamaServer(
        @NonNull String modelPath,
        int port,
        int contextSize,
        int threads,
        @NonNull AiOperationCallback callback
    ) {
        mExecutor.execute(() -> {
            if (probeLocalServer(port)) {
                postResult(callback, true, "llama-server sudah aktif di 127.0.0.1:" + port);
                return;
            }
            File bin = findLlamaServerBinary();
            if (bin == null) {
                postResult(callback, false, "Binary llama-server belum terpasang. Ketuk Pasang llama.cpp terlebih dahulu.");
                return;
            }
            File modelFile = new File(modelPath);
            if (!modelFile.exists()) {
                postResult(callback, false, "File model .gguf tidak ditemukan.");
                return;
            }

            File aiDir = new File(TermuxConstants.TERMUX_HOME_DIR_PATH, ".cyberorg-ai");
            File exitFile = new File(aiDir, "llama-server.exit");
            File logFile = new File(aiDir, "llama-server.log");
            // Penanda lama dihapus supaya kode keluar server sebelumnya tidak terbaca sebagai hasil kali ini.
            if (exitFile.exists() && !exitFile.delete()) {
                postResult(callback, false, "Tidak bisa menghapus penanda lama: " + exitFile.getAbsolutePath());
                return;
            }

            // Server dijalankan di dalam subshell yang menulis kode keluarnya ke llama-server.exit begitu
            // server berhenti. Dengan begitu "masih memuat model" (server hidup, belum siap) bisa dibedakan
            // dari "server mati" tanpa perlu membaca /proc. pkill -x mematikan server lama yang masih nyangkut
            // supaya port tidak bentrok; rm -f menghapus penanda yang mungkin baru ditulis server lama itu.
            String cmd =
                "mkdir -p \"$HOME/.cyberorg-ai\"; " +
                    "(pkill -x llama-server 2>/dev/null && sleep 1 || true) && " +
                    "rm -f \"$HOME/.cyberorg-ai/llama-server.exit\" && " +
                    "( nohup " + shellQuote(bin.getAbsolutePath()) +
                    " -m " + shellQuote(modelPath) +
                    " --host 127.0.0.1 --port " + port +
                    " -c " + contextSize +
                    " -t " + threads +
                    " > \"$HOME/.cyberorg-ai/llama-server.log\" 2>&1;" +
                    " echo $? > \"$HOME/.cyberorg-ai/llama-server.exit\" ) & " +
                    "echo $! > \"$HOME/.cyberorg-ai/llama-server.pid\"";

            String dispatchErr = executeTermuxCommand(cmd, true, "Cyberorg AI Server");
            if (dispatchErr != null) {
                postResult(callback, false, "Gagal menjalankan llama-server: " + dispatchErr);
                return;
            }

            long deadline = System.currentTimeMillis() + LLAMA_START_TIMEOUT_MS;
            while (System.currentTimeMillis() < deadline) {
                if (probeLocalServer(port)) {
                    postResult(callback, true, "llama-server aktif di port " + port + " (" + modelFile.getName() + ")");
                    return;
                }
                if (exitFile.exists()) {
                    String code = readTail(exitFile, 32).trim();
                    if ("132".equals(code) && discardPrebuiltLlamaServer(bin)) {
                        postResult(callback, false, "Biner siap pakai ternyata tidak cocok dengan CPU HP ini (kode 132: "
                            + "instruksi CPU tidak didukung), jadi sudah dihapus. Ketuk Pasang llama.cpp lagi untuk "
                            + "memasang lewat paket atau compile.");
                        return;
                    }
                    postResult(callback, false, "llama-server berhenti" + describeExitCode(code)
                        + ". " + lastLogLine(logFile, true) + " Log: ~/.cyberorg-ai/llama-server.log");
                    return;
                }
                try {
                    Thread.sleep(500L);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            postResult(callback, false, "llama-server belum siap setelah 5 menit; model mungkin terlalu besar untuk HP ini, "
                + "coba model lebih kecil atau konteks lebih kecil. " + lastLogLine(logFile, false)
                + " Log: ~/.cyberorg-ai/llama-server.log");
        });
    }

    /** Arti kode keluar yang umum bagi proses yang mati karena sinyal (128 + nomor sinyal). */
    @NonNull
    private static String describeExitCode(@NonNull String code) {
        switch (code) {
            case "":
                return "";
            case "132":
                return " (kode 132: instruksi CPU tidak didukung)";
            case "134":
                return " (kode 134: dibatalkan, mungkin kehabisan memori)";
            case "137":
                return " (kode 137: dimatikan sistem, mungkin kehabisan RAM)";
            case "139":
                return " (kode 139: crash)";
            default:
                return " (kode " + code + ")";
        }
    }

    @Override
    public void stopLlamaServer(@NonNull AiOperationCallback callback) {
        mExecutor.execute(() -> {
            String cmd =
                "if [ -f \"$HOME/.cyberorg-ai/llama-server.pid\" ]; then " +
                    "kill \"$(cat \"$HOME/.cyberorg-ai/llama-server.pid\")\" 2>/dev/null || true; " +
                    "rm -f \"$HOME/.cyberorg-ai/llama-server.pid\"; " +
                    "fi; pkill -f llama-server 2>/dev/null || true";
            executeTermuxCommand(cmd, true, "Cyberorg AI Stop");
            postResult(callback, true, "llama-server dihentikan.");
        });
    }

    @Override
    public void runCommandInTerminal(@NonNull String command) {
        String trimmed = command.trim();
        if (trimmed.isEmpty()) return;
        String wrapped = trimmed + "; echo ''; exec bash";
        executeTermuxCommand(wrapped, false, "Cyberorg AI");
    }

    @Nullable
    @Override
    public String readTerminalTranscript() {
        // Buffer terminal diubah di thread utama, jadi membacanya pun harus di sana.
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return readTerminalTranscriptOnMainThread();
        }
        FutureTask<String> task = new FutureTask<>(this::readTerminalTranscriptOnMainThread);
        mMainHandler.post(task);
        try {
            return task.get(3, TimeUnit.SECONDS);
        } catch (Exception e) {
            task.cancel(true);
            return null;
        }
    }

    /** Sesi yang sedang ditampilkan di tab Terminal; bila tidak diketahui, sesi terakhir. */
    @Nullable
    private String readTerminalTranscriptOnMainThread() {
        TermuxService service = TermuxService.getActiveInstance();
        if (service == null) return null;

        TerminalSession session = null;
        TermuxAppSharedPreferences preferences = TermuxAppSharedPreferences.build(mContext);
        if (preferences != null) {
            String handle = preferences.getCurrentSession();
            if (handle != null) session = service.getTerminalSessionForHandle(handle);
        }
        if (session == null) {
            TermuxSession last = service.getLastTermuxSession();
            if (last != null) session = last.getTerminalSession();
        }
        if (session == null) return null;

        return ShellUtils.getTerminalSessionTranscriptText(session, true, true);
    }

    @Override
    public void openFloatingAiOverlay() {
        if (FloatingTerminalService.canDrawOverlays(mContext)) {
            FloatingAiService.showWindow(mContext);
        } else {
            Intent intent = new Intent(mContext, TermuxActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            intent.putExtra(TermuxActivity.EXTRA_OPEN_AI_TAB, true);
            intent.putExtra(TermuxActivity.EXTRA_REQUEST_AI_OVERLAY_PERMISSION, true);
            mContext.startActivity(intent);
        }
    }

    @Override
    public void openAiSettings() {
        Intent intent = new Intent(mContext, TermuxActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        intent.putExtra(TermuxActivity.EXTRA_OPEN_AI_SETTINGS, true);
        mContext.startActivity(intent);
    }

    @NonNull
    private static File prebuiltLlamaServerFile() {
        return new File(TermuxConstants.TERMUX_HOME_DIR_PATH, ".cyberorg-ai/bin/llama-server");
    }

    /**
     * Kalau biner yang crash dengan SIGILL (kode 132) adalah biner siap pakai hasil unduhan, hapus biner itu
     * dan buat penanda ~/.cyberorg-ai/no-prebuilt supaya pemasangan berikutnya memakai cara lama (paket atau
     * compile) dan tidak mengunduh biner yang sama lagi. Mengembalikan true kalau itu yang terjadi.
     */
    private static boolean discardPrebuiltLlamaServer(@NonNull File bin) {
        File prebuilt = prebuiltLlamaServerFile();
        if (!bin.getAbsolutePath().equals(prebuilt.getAbsolutePath())) {
            return false;
        }
        File marker = new File(TermuxConstants.TERMUX_HOME_DIR_PATH, ".cyberorg-ai/no-prebuilt");
        try {
            //noinspection ResultOfMethodCallIgnored
            marker.createNewFile();
        } catch (Exception ignored) {
            // Tanpa penanda, pemasangan berikutnya hanya akan mencoba unduhan itu lagi.
        }
        return prebuilt.delete();
    }

    @Nullable
    private File findLlamaServerBinary() {
        File[] candidates = new File[] {
            new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, "llama-server"),
            new File(TermuxConstants.TERMUX_HOME_DIR_PATH, ".cyberorg-ai/llama.cpp/build/bin/llama-server"),
            new File(TermuxConstants.TERMUX_HOME_DIR_PATH, ".local/bin/llama-server"),
            // Biner siap pakai hasil unduhan. Sengaja paling akhir: build sendiri/paket yang sudah ada
            // (mungkin dioptimasi untuk CPU ini) tetap diprioritaskan.
            prebuiltLlamaServerFile(),
        };
        for (File candidate : candidates) {
            if (candidate.exists() && candidate.canExecute()) {
                return candidate;
            }
        }
        return null;
    }

    @Nullable
    private String executeTermuxCommand(@NonNull String command, boolean background, @NonNull String label) {
        File bash = new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, "bash");
        File shellBin = bash.exists() ? bash : new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, "sh");
        if (!shellBin.exists() || !shellBin.canExecute()) {
            return "Shell Termux belum siap. Tunggu pemasangan paket dasar selesai.";
        }

        Uri executableUri = new Uri.Builder()
            .scheme(TERMUX_SERVICE.URI_SCHEME_SERVICE_EXECUTE)
            .path(shellBin.getAbsolutePath())
            .build();

        Intent serviceIntent = new Intent(mContext, TermuxService.class);
        serviceIntent.setAction(TERMUX_SERVICE.ACTION_SERVICE_EXECUTE);
        serviceIntent.setData(executableUri);
        serviceIntent.putExtra(TERMUX_SERVICE.EXTRA_ARGUMENTS, new String[] { "-lc", command });
        serviceIntent.putExtra(TERMUX_SERVICE.EXTRA_WORKDIR, TermuxConstants.TERMUX_HOME_DIR_PATH);
        serviceIntent.putExtra(
            TERMUX_SERVICE.EXTRA_RUNNER,
            background ? Runner.APP_SHELL.getName() : Runner.TERMINAL_SESSION.getName()
        );
        serviceIntent.putExtra(TERMUX_SERVICE.EXTRA_COMMAND_LABEL, label);
        if (!background) {
            // Jangan minta layanan membuka TermuxActivity: dari latar belakang itu butuh izin "Tampil di
            // atas aplikasi lain" di Android 10+. Sesi cukup dibuat dan dijadikan sesi aktif; tab
            // terminal dibuka dari sisi aplikasi (showTerminalTab) saat aplikasi sedang di depan.
            serviceIntent.putExtra(
                TERMUX_SERVICE.EXTRA_SESSION_ACTION,
                String.valueOf(TERMUX_SERVICE.VALUE_EXTRA_SESSION_ACTION_SWITCH_TO_NEW_SESSION_AND_DONT_OPEN_ACTIVITY)
            );
        }

        try {
            ContextCompat.startForegroundService(mContext, serviceIntent);
        } catch (Exception e) {
            return e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
        }
        if (!background) {
            showTerminalTab();
        }
        return null;
    }

    /** Memindahkan layar aplikasi ke tab terminal (TermuxActivity sudah punya penanganannya). */
    private void showTerminalTab() {
        Intent intent = new Intent(mContext, TermuxActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        intent.putExtra(TermuxActivity.EXTRA_OPEN_WORKSPACE_TAB, true);
        try {
            mContext.startActivity(intent);
        } catch (Exception ignored) {
            // Sesi tetap berjalan; pengguna bisa membuka tab terminal sendiri.
        }
    }

    private void postResult(@NonNull AiOperationCallback callback, boolean success, @NonNull String message) {
        mMainHandler.post(() -> callback.onComplete(success, message));
    }

    private static String shellQuote(@NonNull String value) {
        return "'" + value.replace("'", "'\"'\"'") + "'";
    }
}
