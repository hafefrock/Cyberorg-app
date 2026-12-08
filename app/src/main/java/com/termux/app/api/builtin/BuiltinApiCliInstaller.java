package com.termux.app.api.builtin;

import androidx.annotation.NonNull;

import com.termux.shared.logger.Logger;
import com.termux.shared.shell.am.AmSocketServer;
import com.termux.shared.termux.TermuxConstants;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * Installs lightweight shell wrappers for built-in Termux:API commands into $PREFIX/bin
 * once Termux bootstrap is ready.
 */
public final class BuiltinApiCliInstaller {

    private static final String LOG_TAG = "BuiltinApiCliInstaller";
    private static final String VERSION_MARKER = "# termux-builtin-api-v1";

    private static final String[] COMMAND_NAMES = new String[] {
        "termux-toast",
        "termux-notification",
        "termux-notification-remove",
        "termux-dialog"
    };

    private BuiltinApiCliInstaller() {
    }

    public static boolean isBootstrapBinReady() {
        File binDir = new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH);
        File sh = new File(binDir, "sh");
        return binDir.isDirectory() && sh.exists() && sh.canExecute();
    }

    public static int countInstalledCommands() {
        if (!isBootstrapBinReady()) return 0;
        File binDir = new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH);
        int count = 0;
        for (String name : COMMAND_NAMES) {
            File f = new File(binDir, name);
            if (f.isFile() && f.canExecute() && hasCurrentMarker(f)) {
                count++;
            }
        }
        return count;
    }

    public static int getTotalCommandCount() {
        return COMMAND_NAMES.length;
    }

    /**
     * Installs or updates all built-in CLI wrappers if bootstrap is ready. Safe to call on startup.
     */
    public static void ensureInstalled(boolean forceOverwrite) {
        if (!isBootstrapBinReady()) return;

        File binDir = new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH);
        try {
            writeScriptIfNeeded(new File(binDir, "termux-toast"), buildToastScript(), forceOverwrite);
            writeScriptIfNeeded(new File(binDir, "termux-notification"), buildNotificationScript(), forceOverwrite);
            writeScriptIfNeeded(new File(binDir, "termux-notification-remove"), buildNotificationRemoveScript(), forceOverwrite);
            writeScriptIfNeeded(new File(binDir, "termux-dialog"), buildDialogScript(), forceOverwrite);
        } catch (IOException e) {
            Logger.logError(LOG_TAG, "Failed installing built-in API wrappers: " + e.getMessage());
        }
    }

    private static void writeScriptIfNeeded(@NonNull File target,
                                            @NonNull String content,
                                            boolean forceOverwrite) throws IOException {
        if (!forceOverwrite && target.isFile() && target.canExecute() && hasCurrentMarker(target)) {
            return;
        }
        try (FileOutputStream fos = new FileOutputStream(target)) {
            fos.write(content.getBytes(StandardCharsets.UTF_8));
            fos.flush();
        }
        //noinspection ResultOfMethodCallIgnored
        target.setExecutable(true, true);
    }

    private static boolean hasCurrentMarker(@NonNull File file) {
        try (BufferedReader reader = new BufferedReader(
            new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            for (int i = 0; i < 4; i++) {
                String line = reader.readLine();
                if (line == null) break;
                if (line.contains(VERSION_MARKER)) return true;
            }
        } catch (IOException ignored) {
        }
        return false;
    }

    @NonNull
    private static String buildToastScript() {
        String prefix = TermuxConstants.TERMUX_PREFIX_DIR_PATH;
        return "#!" + prefix + "/bin/bash\n"
            + VERSION_MARKER + "\n"
            + "PREFIX=\"${PREFIX:-" + prefix + "}\"\n"
            + "TMPDIR=\"${TMPDIR:-$PREFIX/tmp}\"\n"
            + "mkdir -p \"$TMPDIR\" 2>/dev/null\n"
            + "REQ_FILE=\"$(mktemp \"$TMPDIR/tapi-req.XXXXXX\")\" || exit 1\n"
            + "trap 'rm -f \"$REQ_FILE\" \"${REQ_FILE}.stdin\"' EXIT INT TERM\n"
            + "printf '%s\\0' \"$@\" > \"$REQ_FILE\"\n"
            + "HAS_TEXT=0\n"
            + "SKIP_NEXT=0\n"
            + "for arg in \"$@\"; do\n"
            + "  if [ \"$SKIP_NEXT\" -eq 1 ]; then SKIP_NEXT=0; continue; fi\n"
            + "  case \"$arg\" in\n"
            + "    -h|--help) HAS_TEXT=1 ;;\n"
            + "    -g|-b|-c) SKIP_NEXT=1 ;;\n"
            + "    -*) ;;\n"
            + "    *) HAS_TEXT=1 ;;\n"
            + "  esac\n"
            + "done\n"
            + "if [ \"$HAS_TEXT\" -eq 0 ] && [ ! -t 0 ]; then\n"
            + "  cat > \"${REQ_FILE}.stdin\"\n"
            + "fi\n"
            + "exec \"$PREFIX/bin/termux-am\" " + AmSocketServer.BUILTIN_API_COMMAND_PREFIX + " toast \"$REQ_FILE\"\n";
    }

    @NonNull
    private static String buildNotificationScript() {
        String prefix = TermuxConstants.TERMUX_PREFIX_DIR_PATH;
        return "#!" + prefix + "/bin/bash\n"
            + VERSION_MARKER + "\n"
            + "PREFIX=\"${PREFIX:-" + prefix + "}\"\n"
            + "TMPDIR=\"${TMPDIR:-$PREFIX/tmp}\"\n"
            + "mkdir -p \"$TMPDIR\" 2>/dev/null\n"
            + "REQ_FILE=\"$(mktemp \"$TMPDIR/tapi-req.XXXXXX\")\" || exit 1\n"
            + "trap 'rm -f \"$REQ_FILE\" \"${REQ_FILE}.stdin\"' EXIT INT TERM\n"
            + "printf '%s\\0' \"$@\" > \"$REQ_FILE\"\n"
            + "HAS_CONTENT=0\n"
            + "for arg in \"$@\"; do\n"
            + "  case \"$arg\" in\n"
            + "    -c|--content|-h|--help) HAS_CONTENT=1 ;;\n"
            + "  esac\n"
            + "done\n"
            + "if [ \"$HAS_CONTENT\" -eq 0 ] && [ ! -t 0 ]; then\n"
            + "  cat > \"${REQ_FILE}.stdin\"\n"
            + "fi\n"
            + "exec \"$PREFIX/bin/termux-am\" " + AmSocketServer.BUILTIN_API_COMMAND_PREFIX + " notification \"$REQ_FILE\"\n";
    }

    @NonNull
    private static String buildNotificationRemoveScript() {
        String prefix = TermuxConstants.TERMUX_PREFIX_DIR_PATH;
        return "#!" + prefix + "/bin/bash\n"
            + VERSION_MARKER + "\n"
            + "PREFIX=\"${PREFIX:-" + prefix + "}\"\n"
            + "TMPDIR=\"${TMPDIR:-$PREFIX/tmp}\"\n"
            + "mkdir -p \"$TMPDIR\" 2>/dev/null\n"
            + "REQ_FILE=\"$(mktemp \"$TMPDIR/tapi-req.XXXXXX\")\" || exit 1\n"
            + "trap 'rm -f \"$REQ_FILE\"' EXIT INT TERM\n"
            + "printf '%s\\0' \"$@\" > \"$REQ_FILE\"\n"
            + "exec \"$PREFIX/bin/termux-am\" " + AmSocketServer.BUILTIN_API_COMMAND_PREFIX + " notification-remove \"$REQ_FILE\"\n";
    }

    @NonNull
    private static String buildDialogScript() {
        String prefix = TermuxConstants.TERMUX_PREFIX_DIR_PATH;
        return "#!" + prefix + "/bin/bash\n"
            + VERSION_MARKER + "\n"
            + "PREFIX=\"${PREFIX:-" + prefix + "}\"\n"
            + "TMPDIR=\"${TMPDIR:-$PREFIX/tmp}\"\n"
            + "mkdir -p \"$TMPDIR\" 2>/dev/null\n"
            + "REQ_FILE=\"$(mktemp \"$TMPDIR/tapi-req.XXXXXX\")\" || exit 1\n"
            + "REPLY_FILE=\"${REQ_FILE}.reply\"\n"
            + "trap 'rm -f \"$REQ_FILE\" \"$REPLY_FILE\" \"${REPLY_FILE}.tmp\"' EXIT INT TERM\n"
            + "printf '%s\\0' \"$@\" > \"$REQ_FILE\"\n"
            + "\"$PREFIX/bin/termux-am\" " + AmSocketServer.BUILTIN_API_COMMAND_PREFIX + " dialog \"$REQ_FILE\" \"$REPLY_FILE\"\n"
            + "RET=$?\n"
            + "if [ \"$RET\" -ne 0 ]; then exit \"$RET\"; fi\n"
            + "while [ ! -f \"$REPLY_FILE\" ]; do\n"
            + "  sleep 0.1 2>/dev/null || sleep 1\n"
            + "done\n"
            + "cat \"$REPLY_FILE\"\n";
    }
}
