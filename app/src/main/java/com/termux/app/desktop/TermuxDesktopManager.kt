package com.termux.app.desktop

import android.os.Handler
import android.os.Looper
import android.system.Os
import com.termux.app.TermuxActivity
import com.termux.app.TermuxService
import com.termux.shared.shell.command.ExecutionCommand
import com.termux.shared.termux.TermuxConstants
import com.termux.shared.termux.shell.TermuxShellManager
import java.io.File
import java.io.IOException

/**
 * Manages real Linux desktop packages and configuration scripts inside Termux \$PREFIX/\$HOME.
 */
object TermuxDesktopManager {

    private const val DESKTOP_DIR_NAME = ".termux-desktop"

    /** Nama folder lama dipertahankan; di sini hanya skrip sesi xstartup. */
    private const val SESSION_DIR_NAME = ".vnc"
    private val RESOLUTION_PATTERN = Regex("^\\d{3,4}x\\d{3,4}$")

    class DesktopStatus(
        @JvmField val bootstrapReady: Boolean,
        @JvmField val vncInstalled: Boolean,
        @JvmField val desktopInstalled: Boolean,
        @JvmField val running: Boolean
    )

    interface StartCallback {
        fun onStarted()
        fun onFailed(reason: String)
    }

    @JvmStatic
    fun resolveResolution(profile: DesktopProfile, resolutionPref: String?): String {
        val wanted = resolutionPref?.trim()
        return if (wanted != null && RESOLUTION_PATTERN.matches(wanted)) wanted else profile.defaultResolution
    }

    @JvmStatic
    fun isBootstrapReady(): Boolean {
        val sh = File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, "sh")
        return sh.exists() && sh.canExecute()
    }

    /** VNC tidak dipakai lagi; server tampilan sudah ada di dalam APK. */
    @JvmStatic
    fun isVncInstalled(): Boolean = isBootstrapReady()

    @JvmStatic
    fun isProfileEnvironmentInstalled(profile: DesktopProfile): Boolean =
        File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, "startxfce4").exists() ||
            File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, "openbox-session").exists()

    @JvmStatic
    fun probeStatus(profile: DesktopProfile): DesktopStatus {
        val bootstrap = isBootstrapReady()
        val de = bootstrap && isProfileEnvironmentInstalled(profile)
        return DesktopStatus(bootstrap, bootstrap, de, WaylandDesktop.isRunning())
    }

    private fun desktopDir() = File(TermuxConstants.TERMUX_HOME_DIR_PATH, DESKTOP_DIR_NAME)

    private fun sessionDir() = File(TermuxConstants.TERMUX_HOME_DIR_PATH, SESSION_DIR_NAME)

    @JvmStatic
    @Throws(IOException::class)
    fun writeAllScripts(profile: DesktopProfile, resolution: String?) {
        val desktopDir = desktopDir()
        val sessionDir = sessionDir()
        if (!desktopDir.exists() && !desktopDir.mkdirs()) {
            throw IOException("Unable to create ${desktopDir.absolutePath}")
        }
        if (!sessionDir.exists() && !sessionDir.mkdirs()) {
            throw IOException("Unable to create ${sessionDir.absolutePath}")
        }

        val resolvedRes = resolveResolution(profile, resolution)
        val shBin = TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/sh"
        val bashBin = TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/bash"
        val prefix = TermuxConstants.TERMUX_PREFIX_DIR_PATH
        val home = TermuxConstants.TERMUX_HOME_DIR_PATH

        // ~/.vnc/xstartup
        val envType = if (profile == DesktopProfile.LITE) "openbox" else "xfce"
        val xstartup = "#!$shBin\n" +
            "unset SESSION_MANAGER\n" +
            "unset DBUS_SESSION_BUS_ADDRESS\n" +
            "export HOME=\"$home\"\n" +
            "export PREFIX=\"$prefix\"\n" +
            "export PATH=\"\$PREFIX/bin:\$PATH\"\n" +
            "export XDG_RUNTIME_DIR=\"\$PREFIX/tmp/xdg-termux\"\n" +
            "mkdir -p \"\$XDG_RUNTIME_DIR\"\n" +
            "chmod 700 \"\$XDG_RUNTIME_DIR\"\n" +
            "if command -v xrdb >/dev/null 2>&1; then\n" +
            "  printf 'Xft.dpi: ${profile.dpi}\\n' | xrdb -merge >/dev/null 2>&1 || true\n" +
            "fi\n" +
            "launch_xfce() {\n" +
            "  if command -v xfconf-query >/dev/null 2>&1; then\n" +
            "    (sleep 3 && DISPLAY=:1 xfconf-query -c xfwm4 -p /general/use_compositing -s " +
            "${profile.compositorEnabled} >/dev/null 2>&1) &\n" +
            "  fi\n" +
            "  exec dbus-launch --exit-with-session startxfce4\n" +
            "}\n" +
            "launch_openbox() {\n" +
            "  if command -v tint2 >/dev/null 2>&1; then tint2 >/dev/null 2>&1 & fi\n" +
            "  if command -v pcmanfm >/dev/null 2>&1; then pcmanfm --desktop >/dev/null 2>&1 & fi\n" +
            "  exec dbus-launch --exit-with-session openbox-session\n" +
            "}\n" +
            "if [ \"$envType\" = \"openbox\" ] && command -v openbox-session >/dev/null 2>&1; then\n" +
            "  launch_openbox\n" +
            "elif command -v startxfce4 >/dev/null 2>&1; then\n" +
            "  launch_xfce\n" +
            "elif command -v openbox-session >/dev/null 2>&1; then\n" +
            "  launch_openbox\n" +
            "else\n" +
            "  exec xterm\n" +
            "fi\n"
        writeExecutableFile(File(sessionDir, "xstartup"), xstartup)

        // ~/.termux-desktop/stop-desktop.sh
        val stopScript = "#!$shBin\n" +
            "export PREFIX=\"$prefix\"\n" +
            "export PATH=\"\$PREFIX/bin:\$PATH\"\n" +
            "export TMPDIR=\"\$PREFIX/tmp\"\n" +
            "pkill -f \"startxfce4|xfce4-session|xfwm4|openbox|tint2|pcmanfm\" >/dev/null 2>&1 || true\n" +
            "rm -f \"\$TMPDIR/.X1-lock\" \"\$TMPDIR/.X11-unix/X1\"\n"
        writeExecutableFile(File(desktopDir, "stop-desktop.sh"), stopScript)

        // ~/.termux-desktop/install-desktop.sh
        val installScript = "#!$bashBin\n" +
            "set -e\n" +
            "echo '=========================================='\n" +
            "echo ' Termux Linux Desktop Setup (${profile.environmentName})'\n" +
            "echo ' Profile: ${profile.id} | Res: $resolvedRes'\n" +
            "echo '=========================================='\n" +
            "pkg update -y\n" +
            "pkg install -y x11-repo\n" +
            "pkg update -y\n" +
            "pkg install -y ${profile.aptPackages}\n" +
            "echo ''\n" +
            "echo 'Desktop packages installed successfully!'\n" +
            "echo 'You can now return to the Dashboard tab and tap Open Desktop.'\n"
        writeExecutableFile(File(desktopDir, "install-desktop.sh"), installScript)
    }

    private fun writeExecutableFile(file: File, content: String) {
        file.writeText(content)
        try {
            Os.chmod(file.absolutePath, 448) // 0700
        } catch (e: Exception) {
            file.setExecutable(true, true)
        }
    }

    @JvmStatic
    fun installDesktopInWorkspace(activity: TermuxActivity, profile: DesktopProfile, resolution: String?) {
        try {
            writeAllScripts(profile, resolution)
        } catch (e: IOException) {
            activity.showToast("Desktop script error: ${e.message}", true)
            return
        }

        val installScript = File(desktopDir(), "install-desktop.sh")
        val cmd = "bash \"${installScript.absolutePath}\""

        activity.ensureTermuxServiceBound {
            activity.termuxTerminalSessionClient?.addNewSession(false, "Desktop Setup")
            activity.switchToWorkspaceTab()
            Handler(Looper.getMainLooper()).postDelayed({
                val session = activity.currentSession
                if (session != null && session.isRunning) {
                    session.write(cmd + "\n")
                }
            }, 400)
        }
    }

    /** Sesi dinyalakan oleh layar Wayland sendiri, jadi di sini cukup membuka layarnya. */
    @JvmStatic
    fun startDesktop(
        activity: TermuxActivity,
        profile: DesktopProfile,
        resolution: String?,
        callback: StartCallback
    ) {
        callback.onStarted()
    }

    @JvmStatic
    fun stopDesktop(activity: TermuxActivity, onDone: Runnable) {
        WaylandDesktop.stop()
        activity.ensureTermuxServiceBound(
            { stopDesktopWithService(activity.termuxService, onDone) },
            onDone
        )
    }

    private fun stopDesktopWithService(service: TermuxService?, onDone: Runnable) {
        if (service == null) {
            onDone.run()
            return
        }

        Thread {
            try {
                val stopScript = File(desktopDir(), "stop-desktop.sh")
                if (stopScript.exists()) {
                    val exec = ExecutionCommand(
                        TermuxShellManager.getNextShellId(),
                        TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/sh",
                        arrayOf(stopScript.absolutePath),
                        null,
                        TermuxConstants.TERMUX_HOME_DIR_PATH,
                        ExecutionCommand.Runner.APP_SHELL.getName(),
                        false
                    )
                    exec.shellName = "desktop-stop"
                    service.createTermuxTask(exec)
                }
                Thread.sleep(450)
            } catch (ignored: Exception) {
            }
            Handler(Looper.getMainLooper()).post(onDone)
        }.start()
    }
}
