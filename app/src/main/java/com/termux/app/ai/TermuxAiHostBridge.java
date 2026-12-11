package com.termux.app.ai;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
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
import com.termux.shared.shell.command.ExecutionCommand.Runner;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.TermuxConstants.TERMUX_APP.TERMUX_SERVICE;

import java.io.File;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import io.github.hafefrock.mcpbase.ai.AiHostBridge;
import io.github.hafefrock.mcpbase.ai.AiOperationCallback;

public final class TermuxAiHostBridge implements AiHostBridge {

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

    @Override
    public void installLlamaServer(@NonNull AiOperationCallback callback) {
        String installScript =
            "mkdir -p \"$HOME/.cyberorg-ai\" && " +
                "pkg update -y && " +
                "if apt-cache show llama-cpp >/dev/null 2>&1; then " +
                "pkg install -y llama-cpp; " +
                "else " +
                "pkg install -y git cmake clang ninja && " +
                "if [ ! -d \"$HOME/.cyberorg-ai/llama.cpp\" ]; then " +
                "git clone --depth 1 https://github.com/ggml-org/llama.cpp \"$HOME/.cyberorg-ai/llama.cpp\"; " +
                "fi && " +
                "cd \"$HOME/.cyberorg-ai/llama.cpp\" && " +
                "cmake -B build -G Ninja -DLLAMA_CURL=OFF && " +
                "cmake --build build --target llama-server -j\"$(nproc)\"; " +
                "fi && echo '[Cyberorg AI] llama-server siap!'";
        runCommandInTerminal(installScript);
        postResult(callback, true, "Proses pemasangan llama.cpp dijalankan di Terminal. Setelah selesai, ketuk Jalankan Server.");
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

            String cmd =
                "mkdir -p \"$HOME/.cyberorg-ai\" && " +
                    "(if [ -f \"$HOME/.cyberorg-ai/llama-server.pid\" ]; then kill \"$(cat \"$HOME/.cyberorg-ai/llama-server.pid\")\" 2>/dev/null || true; fi) && " +
                    "nohup " + shellQuote(bin.getAbsolutePath()) +
                    " -m " + shellQuote(modelPath) +
                    " --host 127.0.0.1 --port " + port +
                    " -c " + contextSize +
                    " -t " + threads +
                    " > \"$HOME/.cyberorg-ai/llama-server.log\" 2>&1 & echo $! > \"$HOME/.cyberorg-ai/llama-server.pid\"";

            String dispatchErr = executeTermuxCommand(cmd, true, "Cyberorg AI Server");
            if (dispatchErr != null) {
                postResult(callback, false, "Gagal menjalankan llama-server: " + dispatchErr);
                return;
            }

            long deadline = System.currentTimeMillis() + 30_000L;
            while (System.currentTimeMillis() < deadline) {
                if (probeLocalServer(port)) {
                    postResult(callback, true, "llama-server aktif di port " + port + " (" + modelFile.getName() + ")");
                    return;
                }
                try {
                    Thread.sleep(500L);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            postResult(callback, false, "llama-server belum merespons setelah 30 detik. Periksa ~/.cyberorg-ai/llama-server.log atau kurangi ctxSize.");
        });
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

    @Nullable
    private File findLlamaServerBinary() {
        File[] candidates = new File[] {
            new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, "llama-server"),
            new File(TermuxConstants.TERMUX_HOME_DIR_PATH, ".cyberorg-ai/llama.cpp/build/bin/llama-server"),
            new File(TermuxConstants.TERMUX_HOME_DIR_PATH, ".local/bin/llama-server"),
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
            serviceIntent.putExtra(
                TERMUX_SERVICE.EXTRA_SESSION_ACTION,
                String.valueOf(TERMUX_SERVICE.VALUE_EXTRA_SESSION_ACTION_SWITCH_TO_NEW_SESSION_AND_OPEN_ACTIVITY)
            );
        }

        try {
            ContextCompat.startForegroundService(mContext, serviceIntent);
            return null;
        } catch (Exception e) {
            return e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
        }
    }

    private void postResult(@NonNull AiOperationCallback callback, boolean success, @NonNull String message) {
        mMainHandler.post(() -> callback.onComplete(success, message));
    }

    private static String shellQuote(@NonNull String value) {
        return "'" + value.replace("'", "'\"'\"'") + "'";
    }
}
