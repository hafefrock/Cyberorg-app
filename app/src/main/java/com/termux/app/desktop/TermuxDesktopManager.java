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
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/**
 * Manages real Linux desktop packages, configuration scripts, and VNC server lifecycle inside Termux $PREFIX/$HOME.
 */
public final class TermuxDesktopManager {

    public static final String VNC_HOST = "127.0.0.1";
    public static final int VNC_PORT = 5901;

    private static final String DESKTOP_DIR_NAME = ".termux-desktop";
    private static final String VNC_DIR_NAME = ".vnc";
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

    public static boolean isVncInstalled() {
        return new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, "Xvnc").exists();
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
        boolean vnc = bootstrap && isVncInstalled();
        boolean de = bootstrap && isProfileEnvironmentInstalled(profile);
        boolean running = vnc && isPortOpen(VNC_HOST, VNC_PORT, 160);
        return new DesktopStatus(bootstrap, vnc, de, running);
    }

    public static boolean isPortOpen(@NonNull String host, int port, int timeoutMs) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), timeoutMs);
            return true;
        } catch (IOException ignored) {
            return false;
        }
    }

    private static File getDesktopDir() {
        return new File(TermuxConstants.TERMUX_HOME_DIR_PATH, DESKTOP_DIR_NAME);
    }

    private static File getVncDir() {
        return new File(TermuxConstants.TERMUX_HOME_DIR_PATH, VNC_DIR_NAME);
    }

    public static void writeAllScripts(@NonNull DesktopProfile profile, @NonNull String resolution) throws IOException {
        File desktopDir = getDesktopDir();
        File vncDir = getVncDir();
        if (!desktopDir.exists() && !desktopDir.mkdirs()) {
            throw new IOException("Unable to create " + desktopDir.getAbsolutePath());
        }
        if (!vncDir.exists() && !vncDir.mkdirs()) {
            throw new IOException("Unable to create " + vncDir.getAbsolutePath());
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
        writeExecutableFile(new File(vncDir, "xstartup"), xstartup);

        // ~/.termux-desktop/start-desktop.sh
        String startScript = "#!" + shBin + "\n"
            + "export HOME=\"" + home + "\"\n"
            + "export PREFIX=\"" + prefix + "\"\n"
            + "export PATH=\"$PREFIX/bin:$PATH\"\n"
            + "export TMPDIR=\"$PREFIX/tmp\"\n"
            + "mkdir -p \"$HOME/.termux-desktop\" \"$HOME/.vnc\" \"$TMPDIR/.X11-unix\"\n"
            + "pkill -f \"Xvnc :1\" >/dev/null 2>&1 || true\n"
            + "rm -f \"$TMPDIR/.X1-lock\" \"$TMPDIR/.X11-unix/X1\"\n"
            + "nohup Xvnc :1 -geometry " + resolvedRes + " -depth " + profile.colorDepth
            + " -dpi " + profile.dpi
            + " -localhost yes -SecurityTypes None -AlwaysShared -AcceptSetDesktopSize=1 -rfbport " + VNC_PORT
            + " >\"$HOME/.termux-desktop/xvnc.log\" 2>&1 </dev/null &\n"
            + "i=0\n"
            + "while [ $i -lt 30 ]; do\n"
            + "  if [ -S \"$TMPDIR/.X11-unix/X1\" ]; then break; fi\n"
            + "  sleep 0.1\n"
            + "  i=$((i + 1))\n"
            + "done\n"
            + "export DISPLAY=:1\n"
            + "nohup \"$HOME/.vnc/xstartup\" >\"$HOME/.termux-desktop/desktop.log\" 2>&1 </dev/null &\n";
        writeExecutableFile(new File(desktopDir, "start-desktop.sh"), startScript);

        // ~/.termux-desktop/stop-desktop.sh
        String stopScript = "#!" + shBin + "\n"
            + "export PREFIX=\"" + prefix + "\"\n"
            + "export PATH=\"$PREFIX/bin:$PATH\"\n"
            + "export TMPDIR=\"$PREFIX/tmp\"\n"
            + "pkill -f \"startxfce4|xfce4-session|xfwm4|openbox|tint2|pcmanfm|Xvnc :1\" >/dev/null 2>&1 || true\n"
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

    public static void startDesktop(@NonNull TermuxActivity activity,
                                    @NonNull DesktopProfile profile,
                                    @NonNull String resolution,
                                    @NonNull StartCallback callback) {
        activity.ensureTermuxServiceBound(
            () -> startDesktopWithService(activity.getTermuxService(), profile, resolution, callback),
            () -> callback.onFailed("Termux service failed to start.")
        );
    }

    private static void startDesktopWithService(TermuxService service,
                                                @NonNull DesktopProfile profile,
                                                @NonNull String resolution,
                                                @NonNull StartCallback callback) {
        if (service == null) {
            callback.onFailed("Termux service is not ready yet.");
            return;
        }

        new Thread(() -> {
            try {
                writeAllScripts(profile, resolution);

                if (isPortOpen(VNC_HOST, VNC_PORT, 160)) {
                    new Handler(Looper.getMainLooper()).post(callback::onStarted);
                    return;
                }

                File startScript = new File(getDesktopDir(), "start-desktop.sh");
                ExecutionCommand exec = new ExecutionCommand(
                    TermuxShellManager.getNextShellId(),
                    TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/sh",
                    new String[]{startScript.getAbsolutePath()},
                    null,
                    TermuxConstants.TERMUX_HOME_DIR_PATH,
                    Runner.APP_SHELL.getName(),
                    false
                );
                exec.shellName = "desktop-start";
                service.createTermuxTask(exec);

                boolean ready = false;
                for (int i = 0; i < 40; i++) {
                    if (isPortOpen(VNC_HOST, VNC_PORT, 150)) {
                        ready = true;
                        break;
                    }
                    try {
                        Thread.sleep(200);
                    } catch (InterruptedException ignored) {
                        break;
                    }
                }

                if (ready) {
                    try {
                        Thread.sleep(350);
                    } catch (InterruptedException ignored) {
                    }
                    new Handler(Looper.getMainLooper()).post(callback::onStarted);
                } else {
                    new Handler(Looper.getMainLooper()).post(() ->
                        callback.onFailed("VNC display server did not start on port " + VNC_PORT + "."));
                }
            } catch (Exception e) {
                new Handler(Looper.getMainLooper()).post(() ->
                    callback.onFailed(e.getMessage() != null ? e.getMessage() : "Failed to start desktop."));
            }
        }).start();
    }

    public static void stopDesktop(@NonNull TermuxActivity activity, @NonNull Runnable onDone) {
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
