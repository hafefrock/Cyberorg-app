package com.termux.app.desktop

import android.system.Os
import android.util.Log
import com.termux.shared.termux.TermuxConstants
import java.io.File
import java.io.IOException

/**
 * Skrip pendamping sesi desktop: perintah `wl-run` (satu aplikasi sebagai klien Wayland
 * asli), penyesuaian XFCE untuk layar sentuh, dan jendela aplikasi layar penuh.
 * WAYLAND_DISPLAY sengaja tidak dipasang untuk seluruh sesi, supaya XFCE tetap di X11.
 */
object WaylandApps {

    @JvmStatic
    fun installWrapper() {
        val prefix = TermuxConstants.TERMUX_PREFIX_DIR_PATH
        val bin = File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH)
        if (!bin.isDirectory) return
        val socket = File(TermuxConstants.TERMUX_FILES_DIR_PATH, "cyberorg-wl/wayland-0")
        val wlRun = "#!$prefix/bin/sh\n" +
            "if [ \$# -eq 0 ]; then echo 'Pemakaian: wl-run <perintah>'; exit 1; fi\n" +
            "export WAYLAND_DISPLAY=\"${socket.absolutePath}\"\n" +
            "export XDG_RUNTIME_DIR=\"$prefix/tmp/xdg-termux\"\n" +
            "mkdir -p \"\$XDG_RUNTIME_DIR\" && chmod 700 \"\$XDG_RUNTIME_DIR\"\n" +
            "export GDK_BACKEND=wayland QT_QPA_PLATFORM=wayland SDL_VIDEODRIVER=wayland\n" +
            "exec \"\$@\"\n"
        try {
            write(File(bin, "wl-run"), wlRun)
            installTouchSetup(prefix)
            installMaximize(prefix)
        } catch (e: Exception) {
            Log.w("WaylandApps", "Gagal menulis skrip desktop", e)
        }
    }

    /**
     * Dijalankan XFCE saat sesi mulai (autostart). Hanya sekali, supaya perubahan pengguna
     * sesudahnya tidak ditimpa.
     */
    private fun installTouchSetup(prefix: String) {
        val script = File(directory(".termux-desktop"), "touch-xfce.sh")
        write(
            script,
            "#!$prefix/bin/sh\n" +
                "MARK=\"\$HOME/.termux-desktop/touch-v1\"\n" +
                "[ -f \"\$MARK\" ] && exit 0\n" +
                "command -v xfconf-query >/dev/null 2>&1 || exit 0\n" +
                "sleep 5\n" +
                "set_prop() { xfconf-query -c \"\$1\" -p \"\$2\" -n -t \"\$3\" -s \"\$4\" >/dev/null 2>&1; }\n" +
                "set_prop xfwm4 /general/theme string Default-hdpi\n" +
                "set_prop xfce4-desktop /desktop-icons/single-click bool true\n" +
                "set_prop xfce4-desktop /desktop-icons/icon-size uint 48\n" +
                "set_prop thunar /misc-single-click bool true\n" +
                "for p in panel-1 panel-2; do\n" +
                "  xfconf-query -c xfce4-panel -p /panels/\$p/size >/dev/null 2>&1 || continue\n" +
                "  set_prop xfce4-panel /panels/\$p/size uint 40\n" +
                "  set_prop xfce4-panel /panels/\$p/icon-size uint 32\n" +
                "done\n" +
                ": > \"\$MARK\"\n"
        )
        autostart(prefix, "cyberorg-touch", "Cyberorg Touch", script)
    }

    /**
     * Jendela aplikasi biasa (bukan dialog, panel, atau desktop) langsung dimaksimalkan.
     * Bisa dimatikan dengan membuat file ~/.termux-desktop/no-maximize.
     */
    private fun installMaximize(prefix: String) {
        val rules = directory(".config/devilspie2-cyberorg")
        File(rules, "maximize.lua").writeText(
            "if get_window_type() == \"WINDOW_TYPE_NORMAL\" then maximize() end\n"
        )
        val script = File(directory(".termux-desktop"), "maximize.sh")
        write(
            script,
            "#!$prefix/bin/sh\n" +
                "[ -f \"\$HOME/.termux-desktop/no-maximize\" ] && exit 0\n" +
                "command -v devilspie2 >/dev/null 2>&1 || exit 0\n" +
                "exec devilspie2 --folder \"${rules.absolutePath}\"\n"
        )
        autostart(prefix, "cyberorg-maximize", "Cyberorg Maximize", script)
    }

    private fun directory(relative: String): File {
        val dir = File(TermuxConstants.TERMUX_HOME_DIR_PATH, relative)
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Tidak bisa membuat $dir")
        return dir
    }

    private fun autostart(prefix: String, file: String, name: String, script: File) {
        write(
            File(directory(".config/autostart"), "$file.desktop"),
            "[Desktop Entry]\n" +
                "Type=Application\n" +
                "Name=$name\n" +
                "Exec=$prefix/bin/sh ${script.absolutePath}\n" +
                "OnlyShowIn=XFCE;\n"
        )
    }

    private fun write(file: File, content: String) {
        file.writeText(content)
        Os.chmod(file.absolutePath, 448) // 0700
    }
}
