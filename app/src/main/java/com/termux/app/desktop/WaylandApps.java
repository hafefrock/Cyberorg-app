package com.termux.app.desktop;

import android.system.Os;
import android.util.Log;

import com.termux.shared.termux.TermuxConstants;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Skrip pendamping sesi desktop: perintah {@code wl-run} (satu aplikasi sebagai klien Wayland
 * asli) dan penyesuaian XFCE untuk layar sentuh.
 * WAYLAND_DISPLAY sengaja tidak dipasang untuk seluruh sesi, supaya XFCE tetap di X11.
 */
final class WaylandApps {

    private WaylandApps() {}

    static void installWrapper() {
        String prefix = TermuxConstants.TERMUX_PREFIX_DIR_PATH;
        File bin = new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH);
        if (!bin.isDirectory()) return;
        File socket = new File(TermuxConstants.TERMUX_FILES_DIR_PATH, "cyberorg-wl/wayland-0");
        String wlRun = "#!" + prefix + "/bin/sh\n"
            + "if [ $# -eq 0 ]; then echo 'Pemakaian: wl-run <perintah>'; exit 1; fi\n"
            + "export WAYLAND_DISPLAY=\"" + socket.getAbsolutePath() + "\"\n"
            + "export XDG_RUNTIME_DIR=\"" + prefix + "/tmp/xdg-termux\"\n"
            + "mkdir -p \"$XDG_RUNTIME_DIR\" && chmod 700 \"$XDG_RUNTIME_DIR\"\n"
            + "export GDK_BACKEND=wayland QT_QPA_PLATFORM=wayland SDL_VIDEODRIVER=wayland\n"
            + "exec \"$@\"\n";
        try {
            write(new File(bin, "wl-run"), wlRun);
            installTouchSetup(prefix);
        } catch (Exception e) {
            Log.w("WaylandApps", "Gagal menulis skrip desktop", e);
        }
    }

    /**
     * Dijalankan XFCE saat sesi mulai (autostart). Hanya sekali, supaya perubahan pengguna
     * sesudahnya tidak ditimpa.
     */
    private static void installTouchSetup(String prefix) throws Exception {
        String home = TermuxConstants.TERMUX_HOME_DIR_PATH;
        File desktopDir = new File(home, ".termux-desktop");
        File autostartDir = new File(home, ".config/autostart");
        for (File dir : new File[]{desktopDir, autostartDir}) {
            if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Tidak bisa membuat " + dir);
        }
        File script = new File(desktopDir, "touch-xfce.sh");
        write(script, "#!" + prefix + "/bin/sh\n"
            + "MARK=\"$HOME/.termux-desktop/touch-v1\"\n"
            + "[ -f \"$MARK\" ] && exit 0\n"
            + "command -v xfconf-query >/dev/null 2>&1 || exit 0\n"
            + "sleep 5\n"
            + "set_prop() { xfconf-query -c \"$1\" -p \"$2\" -n -t \"$3\" -s \"$4\" >/dev/null 2>&1; }\n"
            + "set_prop xfwm4 /general/theme string Default-hdpi\n"
            + "set_prop xfce4-desktop /desktop-icons/single-click bool true\n"
            + "set_prop xfce4-desktop /desktop-icons/icon-size uint 48\n"
            + "set_prop thunar /misc-single-click bool true\n"
            + "for p in panel-1 panel-2; do\n"
            + "  xfconf-query -c xfce4-panel -p /panels/$p/size >/dev/null 2>&1 || continue\n"
            + "  set_prop xfce4-panel /panels/$p/size uint 40\n"
            + "  set_prop xfce4-panel /panels/$p/icon-size uint 32\n"
            + "done\n"
            + ": > \"$MARK\"\n");
        write(new File(autostartDir, "cyberorg-touch.desktop"), "[Desktop Entry]\n"
            + "Type=Application\n"
            + "Name=Cyberorg Touch\n"
            + "Exec=" + prefix + "/bin/sh " + script.getAbsolutePath() + "\n"
            + "OnlyShowIn=XFCE;\n");
    }

    private static void write(File file, String content) throws Exception {
        try (OutputStream out = new FileOutputStream(file)) {
            out.write(content.getBytes(StandardCharsets.UTF_8));
        }
        Os.chmod(file.getAbsolutePath(), 0700);
    }
}
