package com.termux.app.desktop;

import android.system.Os;
import android.util.Log;

import com.termux.shared.termux.TermuxConstants;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Perintah {@code wl-run}: menjalankan satu aplikasi sebagai klien Wayland asli.
 * WAYLAND_DISPLAY sengaja tidak dipasang untuk seluruh sesi, supaya XFCE tetap di X11.
 */
final class WaylandApps {

    private WaylandApps() {}

    static void installWrapper() {
        String prefix = TermuxConstants.TERMUX_PREFIX_DIR_PATH;
        File bin = new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH);
        if (!bin.isDirectory()) return;
        File socket = new File(TermuxConstants.TERMUX_FILES_DIR_PATH, "cyberorg-wl/wayland-0");
        String script = "#!" + prefix + "/bin/sh\n"
            + "if [ $# -eq 0 ]; then echo 'Pemakaian: wl-run <perintah>'; exit 1; fi\n"
            + "export WAYLAND_DISPLAY=\"" + socket.getAbsolutePath() + "\"\n"
            + "export XDG_RUNTIME_DIR=\"" + prefix + "/tmp/xdg-termux\"\n"
            + "mkdir -p \"$XDG_RUNTIME_DIR\" && chmod 700 \"$XDG_RUNTIME_DIR\"\n"
            + "export GDK_BACKEND=wayland QT_QPA_PLATFORM=wayland SDL_VIDEODRIVER=wayland\n"
            + "exec \"$@\"\n";
        File file = new File(bin, "wl-run");
        try (OutputStream out = new FileOutputStream(file)) {
            out.write(script.getBytes(StandardCharsets.UTF_8));
            Os.chmod(file.getAbsolutePath(), 0700);
        } catch (Exception e) {
            Log.w("WaylandApps", "Gagal menulis wl-run", e);
        }
    }
}
