package com.termux.app.desktop;

import android.content.Context;
import android.os.Build;
import android.system.ErrnoException;
import android.system.Os;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import me.phie.tawc.compositor.NativeBridge;

/**
 * Sesi desktop tanpa VNC: compositor Wayland berjalan di dalam aplikasi, XWayland (mode rootful,
 * satu jendela untuk seluruh layar X) menjadi kliennya, lalu XFCE/Openbox tersambung ke DISPLAY=:1.
 * Sesi tetap hidup saat layar ditinggalkan, sampai {@link #stop()} dipanggil.
 */
final class WaylandDesktop {

    /** Pilihan skala. Makin kecil, layar X makin luas sehingga jendela lebih muat. */
    private static final float[] SCALES = {1.0f, 1.25f, 1.5f, 1.75f, 2.0f};
    private static final float DEFAULT_SCALE = 1.5f;
    private static final String PREFS = "wayland_desktop";
    private static final String PREF_SCALE = "scale";
    /** Skala sesi yang sedang berjalan. */
    private static float sScale = DEFAULT_SCALE;
    /** tawc PointerEmulation.NONE: hanya sentuhan asli, tanpa tiruan mouse. */
    private static final int POINTER_EMULATION_NONE = 0;
    private static final String X_SOCKET = TermuxConstants.TERMUX_PREFIX_DIR_PATH + "/tmp/.X11-unix/X1";

    interface Callback {
        void onError(@NonNull String message);
    }

    private static Process sXwayland;
    private static Process sSession;
    private static boolean sStarting;

    private WaylandDesktop() {}

    static float scale(@NonNull Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getFloat(PREF_SCALE, DEFAULT_SCALE);
    }

    /** Memilih skala berikutnya; berlaku saat sesi dimulai lagi. */
    static float nextScale(@NonNull Context context) {
        float current = scale(context);
        float next = SCALES[0];
        for (float candidate : SCALES) {
            if (candidate > current) {
                next = candidate;
                break;
            }
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putFloat(PREF_SCALE, next).apply();
        return next;
    }

    /** APK ini membawa library display untuk arsitektur HP, dan Android-nya cukup baru. */
    static boolean isSupported(@NonNull Context context) {
        if (Build.VERSION.SDK_INT < 29) return false;
        String dir = context.getApplicationInfo().nativeLibraryDir;
        return new File(dir, "libcompositor.so").exists() && new File(dir, "libxwayland.so").exists()
            && new File(dir, "libxkbcomp.so").exists();
    }

    static synchronized boolean isRunning() {
        return sStarting || (sXwayland != null && isAlive(sXwayland));
    }

    private static boolean isAlive(Process process) {
        try {
            process.exitValue();
            return false;
        } catch (IllegalThreadStateException e) {
            return true;
        }
    }

    static File logFile() {
        return new File(TermuxConstants.TERMUX_HOME_DIR_PATH, ".termux-desktop/wayland.log");
    }

    /** Dipanggil di main thread setelah ukuran layar diketahui. */
    static synchronized void start(@NonNull Context context, int width, int height,
                                   @NonNull NativeBridge.Listener listener, @NonNull Callback callback) {
        Context app = context.getApplicationContext();
        try {
            NativeBridge.load(app, listener);
        } catch (UnsatisfiedLinkError e) {
            callback.onError(String.valueOf(e.getMessage()));
            return;
        }
        if (isRunning()) return;
        sStarting = true;
        sScale = scale(app);

        new Thread(() -> {
            try {
                File xwaylandDir = prepareFiles(app);
                setEnvironment(app, xwaylandDir);

                TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(app, false);
                DesktopProfile profile = DesktopProfile.fromId(prefs != null ? prefs.getDesktopProfile() : null);
                TermuxDesktopManager.writeAllScripts(profile,
                    TermuxDesktopManager.resolveResolution(profile, prefs != null ? prefs.getDesktopResolution() : null));
                // Matikan sesi lama di DISPLAY=:1.
                runScript(new File(TermuxConstants.TERMUX_HOME_DIR_PATH, ".termux-desktop/stop-desktop.sh")).waitFor();
                new File(X_SOCKET).delete();

                NativeBridge.nativeStartActivation(false);
                // Compositor bisa saja masih hidup dari sesi sebelumnya dengan skala lama.
                NativeBridge.nativeSetOutputScale(sScale);
                Process xwayland = startXwayland(app, xwaylandDir, (int) (width / sScale), (int) (height / sScale));
                synchronized (WaylandDesktop.class) {
                    sXwayland = xwayland;
                }

                for (int i = 0; i < 100 && !new File(X_SOCKET).exists(); i++) {
                    if (!isAlive(xwayland)) break;
                    Thread.sleep(150);
                }
                if (!isAlive(xwayland) || !new File(X_SOCKET).exists())
                    throw new IOException("XWayland tidak jalan.\n" + logTail());

                Process session = runScript(new File(TermuxConstants.TERMUX_HOME_DIR_PATH, ".vnc/xstartup"));
                synchronized (WaylandDesktop.class) {
                    sSession = session;
                }
            } catch (Exception e) {
                stop();
                callback.onError(e.getMessage() != null ? e.getMessage() : e.toString());
            } finally {
                synchronized (WaylandDesktop.class) {
                    sStarting = false;
                }
            }
        }, "wayland-desktop").start();
    }

    /** Dipanggil compositor saat ada klien yang menunggu (compositor berhenti sendiri kalau kosong). */
    static void startCompositor(int width, int height) {
        NativeBridge.nativeStartCompositor(sScale, width, height, false, POINTER_EMULATION_NONE);
        NativeBridge.nativeSetOutputScale(sScale);
        NativeBridge.nativeSetPointerEmulation(POINTER_EMULATION_NONE);
    }

    static synchronized void stop() {
        if (sSession != null) sSession.destroy();
        if (sXwayland != null) sXwayland.destroy();
        sSession = null;
        sXwayland = null;
        try {
            runScript(new File(TermuxConstants.TERMUX_HOME_DIR_PATH, ".termux-desktop/stop-desktop.sh"));
        } catch (IOException ignored) {
        }
    }

    /** Membongkar data keyboard dan menautkan program XWayland ke lokasi yang diharapkannya. */
    private static File prepareFiles(Context context) throws Exception {
        File dir = new File(context.getFilesDir(), "xwayland");
        File bin = new File(dir, "bin");
        File stamp = new File(dir, ".stamp-" + context.getPackageManager()
            .getPackageInfo(context.getPackageName(), 0).lastUpdateTime);
        if (!bin.isDirectory() && !bin.mkdirs()) throw new IOException("Tidak bisa membuat " + bin);

        if (!stamp.exists()) {
            File tar = new File(context.getCacheDir(), "xwayland-share.tar");
            try (InputStream in = context.getAssets().open("xwayland/share.tar");
                 OutputStream out = new FileOutputStream(tar)) {
                byte[] buffer = new byte[65536];
                for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
            }
            Process p = new ProcessBuilder("/system/bin/tar", "-xf", tar.getAbsolutePath(), "-C", dir.getAbsolutePath())
                .redirectErrorStream(true).redirectOutput(new File(context.getCacheDir(), "xwayland-tar.log")).start();
            int status = p.waitFor();
            tar.delete();
            if (status != 0) throw new IOException("Gagal membongkar data XWayland (tar " + status + ")");
            if (!stamp.createNewFile()) throw new IOException("Tidak bisa menulis " + stamp);
        }

        String libs = context.getApplicationInfo().nativeLibraryDir;
        link(new File(libs, "libxwayland.so"), new File(bin, "Xwayland"));
        link(new File(libs, "libxkbcomp.so"), new File(bin, "xkbcomp"));
        return dir;
    }

    private static void link(File target, File link) throws ErrnoException {
        // delete() pada symlink hanya menghapus tautannya.
        link.delete();
        Os.symlink(target.getAbsolutePath(), link.getAbsolutePath());
    }

    private static File shareDir() {
        // Di luar $PREFIX/tmp: soket compositor hanya dibuat sekali selama aplikasi hidup,
        // jadi tidak boleh ikut terhapus saat tmp dibersihkan.
        return new File(TermuxConstants.TERMUX_FILES_DIR_PATH, "cyberorg-wl");
    }

    private static void setEnvironment(Context context, File xwaylandDir) throws Exception {
        File share = shareDir();
        File tmp = new File(TermuxConstants.TERMUX_PREFIX_DIR_PATH, "tmp");
        // XWayland bukan root, jadi tidak mau membuat .X11-unix sendiri.
        for (File d : new File[]{share, new File(tmp, "xkb"), new File(tmp, ".X11-unix"), logFile().getParentFile()}) {
            if (!d.isDirectory() && !d.mkdirs()) throw new IOException("Tidak bisa membuat " + d);
        }
        Os.setenv("TAWC_APP_DATA_DIR", context.getApplicationInfo().dataDir, true);
        Os.setenv("TAWC_APP_FILES_DIR", context.getFilesDir().getAbsolutePath(), true);
        Os.setenv("TAWC_APP_SHARE_DIR", share.getAbsolutePath(), true);
        Os.setenv("TAWC_DISTROS_DIR", new File(context.getFilesDir(), "distros").getAbsolutePath(), true);
        Os.setenv("TAWC_XWAYLAND_DIR", xwaylandDir.getAbsolutePath(), true);
        Os.setenv("TAWC_XWAYLAND_RUNTIME_DIR", tmp.getAbsolutePath(), true);
        Os.setenv("TAWC_XKB_CONFIG_ROOT", new File(xwaylandDir, "share/X11/xkb").getAbsolutePath(), true);
        Os.setenv("TAWC_NATIVE_LIB_DIR", context.getApplicationInfo().nativeLibraryDir, true);
        Os.setenv("TAWC_XWAYLAND_ENABLED", "0", true);
    }

    private static Process startXwayland(Context context, File xwaylandDir, int width, int height) throws IOException {
        List<String> command = new ArrayList<>(Arrays.asList(
            new File(xwaylandDir, "bin/Xwayland").getAbsolutePath(), ":1",
            "-geometry", width + "x" + height, "-nolisten", "local",
            // Layar sentuh: tidak perlu panah kursor.
            "-nocursor"));
        // Tanpa libandroid-shmem, MIT-SHM memanggil shmat SysV yang diblokir seccomp Android.
        if (!new File(context.getApplicationInfo().nativeLibraryDir, "libandroid-shmem.so").exists()) {
            command.add("-extension");
            command.add("MIT-SHM");
        }
        ProcessBuilder builder = new ProcessBuilder(command);
        // Lokasi data XKB di dalam Xwayland ditulis relatif terhadap folder data aplikasi.
        builder.directory(new File(context.getApplicationInfo().dataDir));
        Map<String, String> env = builder.environment();
        env.put("WAYLAND_DISPLAY", new File(shareDir(), "wayland-0").getAbsolutePath());
        env.put("XDG_RUNTIME_DIR", TermuxConstants.TERMUX_PREFIX_DIR_PATH + "/tmp");
        env.put("LD_LIBRARY_PATH", context.getApplicationInfo().nativeLibraryDir);
        builder.redirectErrorStream(true).redirectOutput(logFile());
        return builder.start();
    }

    private static Process runScript(File script) throws IOException {
        String prefix = TermuxConstants.TERMUX_PREFIX_DIR_PATH;
        ProcessBuilder builder = new ProcessBuilder(prefix + "/bin/sh", script.getAbsolutePath());
        builder.directory(new File(TermuxConstants.TERMUX_HOME_DIR_PATH));
        Map<String, String> env = builder.environment();
        env.put("HOME", TermuxConstants.TERMUX_HOME_DIR_PATH);
        env.put("PREFIX", prefix);
        env.put("PATH", prefix + "/bin:" + env.get("PATH"));
        env.put("TMPDIR", prefix + "/tmp");
        env.put("DISPLAY", ":1");
        env.remove("LD_LIBRARY_PATH");
        env.remove("XDG_RUNTIME_DIR");
        File exec = new File(prefix, "lib/libtermux-exec.so");
        if (exec.exists()) env.put("LD_PRELOAD", exec.getAbsolutePath());
        builder.redirectErrorStream(true)
            .redirectOutput(new File(TermuxConstants.TERMUX_HOME_DIR_PATH, ".termux-desktop/wayland-session.log"));
        return builder.start();
    }

    /** Beberapa ratus karakter terakhir log XWayland, untuk ditampilkan saat gagal. */
    @NonNull
    static String logTail() {
        try (RandomAccessFile file = new RandomAccessFile(logFile(), "r")) {
            int length = (int) Math.min(file.length(), 800);
            byte[] data = new byte[length];
            file.seek(file.length() - length);
            file.readFully(data);
            return new String(data, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";
        }
    }
}
