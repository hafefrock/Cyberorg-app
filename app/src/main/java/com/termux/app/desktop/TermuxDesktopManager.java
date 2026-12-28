package com.termux.app.desktop;

import android.os.Handler;
import android.os.Looper;
import android.system.Os;
import android.text.TextUtils;

import androidx.annotation.NonNull;

import com.termux.app.TermuxActivity;
import com.termux.app.TermuxService;
import com.termux.shared.shell.command.ExecutionCommand;
import com.termux.shared.shell.command.ExecutionCommand.Runner;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.shell.TermuxShellManager;
import com.termux.terminal.TerminalSession;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/**
 * Manages real Linux desktop packages and configuration scripts inside Termux $PREFIX/$HOME.
 */
public final class TermuxDesktopManager {

    private static final String DESKTOP_DIR_NAME = ".termux-desktop";
    /** Nama folder lama dipertahankan; di sini hanya skrip sesi xstartup. */
    private static final String SESSION_DIR_NAME = ".vnc";
    private static final Pattern RESOLUTION_PATTERN = Pattern.compile("^\\d{3,4}x\\d{3,4}$");

    public static final class DesktopStatus {
        public final boolean bootstrapReady;
        public final boolean vncInstalled;
        public final boolean desktopInstalled;
        public final boolean running;

        public DesktopStatus(boolean bootstrapReady, boolean vncInstalled, boolean desktopInstalled, boolean running) {
            this.bootstrapReady = bootstrapReady;
            this.vncInstalled = vncInstalled;
            this.desktopInstalled = desktopInstalled;
            this.running = running;
        }
    }

    public interface StartCallback {
        void onStarted();
        void onFailed(@NonNull String reason);
    }

    private TermuxDesktopManager() {
    }

    @NonNull
    public static String resolveResolution(@NonNull DesktopProfile profile, String resolutionPref) {
        if (!TextUtils.isEmpty(resolutionPref) && RESOLUTION_PATTERN.matcher(resolutionPref.trim()).matches()) {
            return resolutionPref.trim();
        }
        return profile.defaultResolution;
    }

    public static boolean isBootstrapReady() {
        File sh = new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, "sh");
        return sh.exists() && sh.canExecute();
    }

    /** VNC tidak dipakai lagi; server tampilan sudah ada di dalam APK. */
    public static boolean isVncInstalled() {
        return isBootstrapReady();
    }

    public static boolean isProfileEnvironmentInstalled(@NonNull DesktopProfile profile) {
        if (profile == DesktopProfile.LITE) {
            return new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, "openbox-session").exists()
                || new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, "startxfce4").exists();
        }
        return new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, "startxfce4").exists()
            || new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, "openbox-session").exists();
    }

    @NonNull
    public static DesktopStatus probeStatus(@NonNull DesktopProfile profile) {
        boolean bootstrap = isBootstrapReady();
        boolean de = bootstrap && isProfileEnvironmentInstalled(profile);
        return new DesktopStatus(bootstrap, bootstrap, de, WaylandDesktop.isRunning());
    }

    private static File getDesktopDir() {
        return new File(TermuxConstants.TERMUX_HOME_DIR_PATH, DESKTOP_DIR_NAME);
    }

    private static File getSessionDir() {
        return new File(TermuxConstants.TERMUX_HOME_DIR_PATH, SESSION_DIR_NAME);
    }

    public static void writeAllScripts(@NonNull DesktopProfile profile, @NonNull String resolution) throws IOException {
        File desktopDir = getDesktopDir();
        File sessionDir = getSessionDir();
        if (!desktopDir.exists() && !desktopDir.mkdirs()) {
            throw new IOException("Unable to create " + desktopDir.getAbsolutePath());
        }
        if (!sessionDir.exists() && !sessionDir.mkdirs()) {
            throw new IOException("Unable to create " + sessionDir.getAbsolutePath());
        }

        String resolvedRes = resolveResolution(profile, resolution);
        String shBin = TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/sh";
        String bashBin = TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/bash";
        String prefix = TermuxConstants.TERMUX_PREFIX_DIR_PATH;
        String home = TermuxConstants.TERMUX_HOME_DIR_PATH;

        // ~/.vnc/xstartup
        String envType = (profile == DesktopProfile.LITE) ? "openbox" : "xfce";
        String xstartup = "#!" + shBin + "\n"
            + "unset SESSION_MANAGER\n"
            + "unset DBUS_SESSION_BUS_ADDRESS\n"
            + "export HOME=\"" + home + "\"\n"
            + "export PREFIX=\"" + prefix + "\"\n"
            + "export PATH=\"$PREFIX/bin:$PATH\"\n"
            + "export XDG_RUNTIME_DIR=\"$PREFIX/tmp/xdg-termux\"\n"
            + "mkdir -p \"$XDG_RUNTIME_DIR\"\n"
            + "chmod 700 \"$XDG_RUNTIME_DIR\"\n"
            + "if command -v xrdb >/dev/null 2>&1; then\n"
            + "  printf 'Xft.dpi: " + profile.dpi + "\\n' | xrdb -merge >/dev/null 2>&1 || true\n"
            + "fi\n"
            + "launch_xfce() {\n"
            + "  if command -v xfconf-query >/dev/null 2>&1; then\n"
            + "    (sleep 3 && DISPLAY=:1 xfconf-query -c xfwm4 -p /general/use_compositing -s "
            + (profile.compositorEnabled ? "true" : "false") + " >/dev/null 2>&1) &\n"
            + "  fi\n"
            + "  exec dbus-launch --exit-with-session startxfce4\n"
            + "}\n"
            + "launch_openbox() {\n"
            + "  if command -v tint2 >/dev/null 2>&1; then tint2 >/dev/null 2>&1 & fi\n"
            + "  if command -v pcmanfm >/dev/null 2>&1; then pcmanfm --desktop >/dev/null 2>&1 & fi\n"
            + "  exec dbus-launch --exit-with-session openbox-session\n"
            + "}\n"
            + "if [ \"" + envType + "\" = \"openbox\" ] && command -v openbox-session >/dev/null 2>&1; then\n"
            + "  launch_openbox\n"
            + "elif command -v startxfce4 >/dev/null 2>&1; then\n"
            + "  launch_xfce\n"
            + "elif command -v openbox-session >/dev/null 2>&1; then\n"
            + "  launch_openbox\n"
            + "else\n"
            + "  exec xterm\n"
            + "fi\n";
        writeExecutableFile(new File(sessionDir, "xstartup"), xstartup);

        // ~/.termux-desktop/stop-desktop.sh
        String stopScript = "#!" + shBin + "\n"
            + "export PREFIX=\"" + prefix + "\"\n"
            + "export PATH=\"$PREFIX/bin:$PATH\"\n"
            + "export TMPDIR=\"$PREFIX/tmp\"\n"
            + "pkill -f \"startxfce4|xfce4-session|xfwm4|openbox|tint2|pcmanfm\" >/dev/null 2>&1 || true\n"
            + "rm -f \"$TMPDIR/.X1-lock\" \"$TMPDIR/.X11-unix/X1\"\n";
        writeExecutableFile(new File(desktopDir, "stop-desktop.sh"), stopScript);

        // ~/.termux-desktop/install-desktop.sh
        String installScript = "#!" + bashBin + "\n"
            + "set -e\n"
            + "echo '=========================================='\n"
            + "echo ' Termux Linux Desktop Setup (" + profile.environmentName + ")'\n"
            + "echo ' Profile: " + profile.id + " | Res: " + resolvedRes + "'\n"
            + "echo '=========================================='\n"
            + "pkg update -y\n"
            + "pkg install -y x11-repo\n"
            + "pkg update -y\n"
            + "pkg install -y " + profile.aptPackages + "\n"
            + "echo ''\n"
            + "echo 'Desktop packages installed successfully!'\n"
            + "echo 'You can now return to the Dashboard tab and tap Open Desktop.'\n";
        writeExecutableFile(new File(desktopDir, "install-desktop.sh"), installScript);
    }

    private static void writeExecutableFile(@NonNull File file, @NonNull String content) throws IOException {
        try (FileOutputStream fos = new FileOutputStream(file)) {
            fos.write(content.getBytes(StandardCharsets.UTF_8));
        }
        try {
            Os.chmod(file.getAbsolutePath(), 0700);
        } catch (Exception e) {
            // Fallback
            //noinspection ResultOfMethodCallIgnored
            file.setExecutable(true, true);
        }
    }

    public static void installDesktopInWorkspace(@NonNull TermuxActivity activity,
                                                 @NonNull DesktopProfile profile,
                                                 @NonNull String resolution) {
        try {
            writeAllScripts(profile, resolution);
        } catch (IOException e) {
            activity.showToast("Desktop script error: " + e.getMessage(), true);
            return;
        }

        File installScript = new File(getDesktopDir(), "install-desktop.sh");
        String cmd = "bash \"" + installScript.getAbsolutePath() + "\"";

        activity.ensureTermuxServiceBound(() -> {
            if (activity.getTermuxTerminalSessionClient() != null) {
                activity.getTermuxTerminalSessionClient().addNewSession(false, "Desktop Setup");
            }
            activity.switchToWorkspaceTab();
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                TerminalSession session = activity.getCurrentSession();
                if (session != null && session.isRunning()) {
                    session.write(cmd + "\n");
                }
            }, 400);
        });
    }

    /** Sesi dinyalakan oleh layar Wayland sendiri, jadi di sini cukup membuka layarnya. */
    public static void startDesktop(@NonNull TermuxActivity activity,
                                    @NonNull DesktopProfile profile,
                                    @NonNull String resolution,
                                    @NonNull StartCallback callback) {
        callback.onStarted();
    }

    public static void stopDesktop(@NonNull TermuxActivity activity, @NonNull Runnable onDone) {
        WaylandDesktop.stop();
        activity.ensureTermuxServiceBound(
            () -> stopDesktopWithService(activity.getTermuxService(), onDone),
            onDone
        );
    }

    private static void stopDesktopWithService(TermuxService service, @NonNull Runnable onDone) {
        if (service == null) {
            onDone.run();
            return;
        }

        new Thread(() -> {
            try {
                File stopScript = new File(getDesktopDir(), "stop-desktop.sh");
                if (stopScript.exists()) {
                    ExecutionCommand exec = new ExecutionCommand(
                        TermuxShellManager.getNextShellId(),
                        TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/sh",
                        new String[]{stopScript.getAbsolutePath()},
                        null,
                        TermuxConstants.TERMUX_HOME_DIR_PATH,
                        Runner.APP_SHELL.getName(),
                        false
                    );
                    exec.shellName = "desktop-stop";
                    service.createTermuxTask(exec);
                }
                Thread.sleep(450);
            } catch (Exception ignored) {
            }
            new Handler(Looper.getMainLooper()).post(onDone);
        }).start();
    }
}
