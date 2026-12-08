package com.termux.app.widget;

import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.system.Os;
import android.text.TextUtils;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.content.pm.ShortcutInfoCompat;
import androidx.core.content.pm.ShortcutManagerCompat;
import androidx.core.graphics.drawable.IconCompat;

import com.termux.R;
import com.termux.app.TermuxActivity;
import com.termux.app.TermuxService;
import com.termux.app.floating.FloatingTerminalService;
import com.termux.shared.shell.command.ExecutionCommand.Runner;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.TermuxConstants.TERMUX_APP.TERMUX_SERVICE;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Discovers, creates, edits, deletes, pins, and executes Termux shortcut scripts
 * stored in ~/.shortcuts and ~/.shortcuts/tasks.
 */
public final class WidgetScriptRepository {

    private WidgetScriptRepository() {
    }

    public static void ensureDirectoriesExist() {
        File shortcutsDir = TermuxConstants.TERMUX_SHORTCUT_SCRIPTS_DIR;
        File tasksDir = TermuxConstants.TERMUX_SHORTCUT_TASKS_SCRIPTS_DIR;
        File iconsDir = TermuxConstants.TERMUX_SHORTCUT_SCRIPT_ICONS_DIR;
        if (!shortcutsDir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            shortcutsDir.mkdirs();
        }
        if (!tasksDir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            tasksDir.mkdirs();
        }
        if (!iconsDir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            iconsDir.mkdirs();
        }
    }

    @NonNull
    public static List<WidgetScript> discoverScripts() {
        List<WidgetScript> result = new ArrayList<>();
        if (!TermuxConstants.TERMUX_HOME_DIR.exists()) {
            return result;
        }
        ensureDirectoriesExist();

        scanDirectory(TermuxConstants.TERMUX_SHORTCUT_SCRIPTS_DIR, false, result);
        scanDirectory(TermuxConstants.TERMUX_SHORTCUT_TASKS_SCRIPTS_DIR, true, result);
        return result;
    }

    private static void scanDirectory(@NonNull File dir, boolean isBackgroundTask, @NonNull List<WidgetScript> out) {
        if (!dir.exists() || !dir.isDirectory()) return;
        File[] files = dir.listFiles();
        if (files == null || files.length == 0) return;

        Arrays.sort(files, Comparator.comparing(File::getName, String.CASE_INSENSITIVE_ORDER));
        for (File file : files) {
            if (!file.isFile()) continue;
            String name = file.getName();
            if (name.startsWith(".")) continue;
            File iconFile = resolveCustomIconFile(name);
            String preview = readPreviewLine(file);
            out.add(new WidgetScript(file, name, isBackgroundTask, iconFile, preview));
        }
    }

    @Nullable
    private static File resolveCustomIconFile(@NonNull String scriptName) {
        File png = new File(TermuxConstants.TERMUX_SHORTCUT_SCRIPT_ICONS_DIR, scriptName + ".png");
        if (png.isFile()) return png;
        int dot = scriptName.lastIndexOf('.');
        if (dot > 0) {
            File basePng = new File(TermuxConstants.TERMUX_SHORTCUT_SCRIPT_ICONS_DIR,
                scriptName.substring(0, dot) + ".png");
            if (basePng.isFile()) return basePng;
        }
        return null;
    }

    @NonNull
    private static String readPreviewLine(@NonNull File file) {
        try (BufferedReader reader = new BufferedReader(
            new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.startsWith("#!")) continue;
                return trimmed;
            }
        } catch (IOException ignored) {
        }
        return file.getName();
    }

    @NonNull
    public static String readScriptContent(@NonNull File file) {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
            new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (sb.length() > 0) sb.append('\n');
                sb.append(line);
            }
        } catch (IOException ignored) {
        }
        return sb.toString();
    }

    @NonNull
    public static String getDefaultScriptHeader() {
        return "#!" + TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/bash\n";
    }

    @NonNull
    public static WidgetScript saveScript(@NonNull Context context,
                                          @Nullable WidgetScript existing,
                                          @NonNull String rawName,
                                          @NonNull String content,
                                          boolean isBackgroundTask) throws IOException {
        ensureDirectoriesExist();

        String cleanName = sanitizeScriptName(rawName);
        if (cleanName.isEmpty()) {
            throw new IOException("Script name is empty");
        }

        File targetDir = isBackgroundTask
            ? TermuxConstants.TERMUX_SHORTCUT_TASKS_SCRIPTS_DIR
            : TermuxConstants.TERMUX_SHORTCUT_SCRIPTS_DIR;
        File targetFile = new File(targetDir, cleanName);

        if (existing != null && !existing.file.getAbsolutePath().equals(targetFile.getAbsolutePath())) {
            //noinspection ResultOfMethodCallIgnored
            existing.file.delete();
        }

        String normalizedContent = content.replace("\r\n", "\n");
        if (!normalizedContent.startsWith("#!")) {
            normalizedContent = getDefaultScriptHeader() + normalizedContent;
        }
        if (!normalizedContent.endsWith("\n")) {
            normalizedContent += "\n";
        }

        try (FileOutputStream fos = new FileOutputStream(targetFile)) {
            fos.write(normalizedContent.getBytes(StandardCharsets.UTF_8));
        }

        ensureExecutable(targetFile);
        notifyWidgetsChanged(context);

        return new WidgetScript(targetFile, cleanName, isBackgroundTask,
            resolveCustomIconFile(cleanName), readPreviewLine(targetFile));
    }

    public static void deleteScript(@NonNull Context context, @NonNull WidgetScript script) {
        if (script.file.exists()) {
            //noinspection ResultOfMethodCallIgnored
            script.file.delete();
        }
        notifyWidgetsChanged(context);
    }

    @NonNull
    public static String sanitizeScriptName(@NonNull String input) {
        String trimmed = input.trim()
            .replace("/", "_")
            .replace("\\", "_")
            .replace("\n", "")
            .replace("\r", "");
        while (trimmed.startsWith(".")) {
            trimmed = trimmed.substring(1);
        }
        return trimmed;
    }

    public static void ensureExecutable(@NonNull File file) {
        try {
            Os.chmod(file.getAbsolutePath(), 0700);
        } catch (Exception e) {
            //noinspection ResultOfMethodCallIgnored
            file.setExecutable(true, true);
        }
    }

    @Nullable
    public static WidgetScript findByPath(@Nullable String path) {
        if (TextUtils.isEmpty(path)) return null;
        try {
            File file = new File(path);
            if (!file.isFile()) return null;
            String canonicalFile = file.getCanonicalPath();
            String canonicalRoot = TermuxConstants.TERMUX_SHORTCUT_SCRIPTS_DIR.getCanonicalPath();
            if (!canonicalFile.startsWith(canonicalRoot + File.separator)) {
                return null;
            }
            boolean isBg = canonicalFile.startsWith(
                TermuxConstants.TERMUX_SHORTCUT_TASKS_SCRIPTS_DIR.getCanonicalPath() + File.separator);
            String name = file.getName();
            return new WidgetScript(file, name, isBg, resolveCustomIconFile(name), readPreviewLine(file));
        } catch (IOException e) {
            return null;
        }
    }

    public static boolean isBootstrapReady() {
        File sh = new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, "sh");
        return sh.exists() && sh.canExecute();
    }

    public static void launchScript(@NonNull Context context,
                                    @NonNull WidgetScript script,
                                    @Nullable String overrideTarget) {
        if (!script.file.exists()) {
            Toast.makeText(context, R.string.widget_script_missing, Toast.LENGTH_SHORT).show();
            notifyWidgetsChanged(context);
            return;
        }

        if (!isBootstrapReady()) {
            Intent openApp = new Intent(context, TermuxActivity.class);
            openApp.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            context.startActivity(openApp);
            return;
        }

        ensureExecutable(script.file);

        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context, false);
        String target = !TextUtils.isEmpty(overrideTarget)
            ? overrideTarget
            : (prefs != null ? prefs.getWidgetRunTarget() : TERMUX_APP.DEFAULT_VALUE_WIDGET_RUN_TARGET);

        if (script.isBackgroundTask || TERMUX_APP.VALUE_WIDGET_TARGET_BACKGROUND.equals(target)) {
            executeInBackgroundService(context, script);
            return;
        }

        if (TERMUX_APP.VALUE_WIDGET_TARGET_FLOATING.equals(target)) {
            if (FloatingTerminalService.canDrawOverlays(context)) {
                executeInFloatingTerminal(context, script);
                return;
            } else {
                Toast.makeText(context, R.string.widget_floating_fallback_toast, Toast.LENGTH_SHORT).show();
            }
        }

        Intent intent = new Intent(context, TermuxActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
            | Intent.FLAG_ACTIVITY_SINGLE_TOP
            | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        intent.putExtra(TermuxActivity.EXTRA_OPEN_WORKSPACE_TAB, true);
        intent.putExtra(TermuxActivity.EXTRA_WIDGET_SCRIPT_PATH, script.file.getAbsolutePath());
        context.startActivity(intent);
    }

    private static void executeInBackgroundService(@NonNull Context context, @NonNull WidgetScript script) {
        Uri uri = new Uri.Builder()
            .scheme(TERMUX_SERVICE.URI_SCHEME_SERVICE_EXECUTE)
            .path(script.file.getAbsolutePath())
            .build();
        Intent serviceIntent = new Intent(context, TermuxService.class);
        serviceIntent.setAction(TERMUX_SERVICE.ACTION_SERVICE_EXECUTE);
        serviceIntent.setData(uri);
        serviceIntent.putExtra(TERMUX_SERVICE.EXTRA_RUNNER, Runner.APP_SHELL.getName());
        serviceIntent.putExtra(TERMUX_SERVICE.EXTRA_WORKDIR, TermuxConstants.TERMUX_HOME_DIR_PATH);
        serviceIntent.putExtra(TERMUX_SERVICE.EXTRA_SHELL_NAME, script.name);
        serviceIntent.putExtra(TERMUX_SERVICE.EXTRA_COMMAND_LABEL, script.name);

        ContextCompat.startForegroundService(context, serviceIntent);
        Toast.makeText(context,
            context.getString(R.string.widget_running_bg_toast, script.name),
            Toast.LENGTH_SHORT).show();
    }

    private static void executeInFloatingTerminal(@NonNull Context context, @NonNull WidgetScript script) {
        Context appCtx = context.getApplicationContext();
        Uri uri = new Uri.Builder()
            .scheme(TERMUX_SERVICE.URI_SCHEME_SERVICE_EXECUTE)
            .path(script.file.getAbsolutePath())
            .build();
        Intent serviceIntent = new Intent(appCtx, TermuxService.class);
        serviceIntent.setAction(TERMUX_SERVICE.ACTION_SERVICE_EXECUTE);
        serviceIntent.setData(uri);
        serviceIntent.putExtra(TERMUX_SERVICE.EXTRA_RUNNER, Runner.TERMINAL_SESSION.getName());
        serviceIntent.putExtra(TERMUX_SERVICE.EXTRA_SESSION_ACTION,
            String.valueOf(TERMUX_SERVICE.VALUE_EXTRA_SESSION_ACTION_SWITCH_TO_NEW_SESSION_AND_DONT_OPEN_ACTIVITY));
        serviceIntent.putExtra(TERMUX_SERVICE.EXTRA_WORKDIR, TermuxConstants.TERMUX_HOME_DIR_PATH);
        serviceIntent.putExtra(TERMUX_SERVICE.EXTRA_SHELL_NAME, script.name);
        serviceIntent.putExtra(TERMUX_SERVICE.EXTRA_COMMAND_LABEL, script.name);

        ContextCompat.startForegroundService(appCtx, serviceIntent);
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            FloatingTerminalService.showWindow(appCtx, true);
        }, 160);
    }

    public static void pinScriptToHomeScreen(@NonNull Context context, @NonNull WidgetScript script) {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) {
            Toast.makeText(context, R.string.widget_pin_unsupported, Toast.LENGTH_LONG).show();
            return;
        }

        Intent launchIntent = new Intent(context, WidgetScriptLauncherActivity.class);
        launchIntent.setAction(Intent.ACTION_VIEW);
        launchIntent.putExtra(WidgetScriptLauncherActivity.EXTRA_SCRIPT_PATH, script.file.getAbsolutePath());

        IconCompat icon = null;
        if (script.customIconFile != null && script.customIconFile.isFile()) {
            Bitmap bmp = BitmapFactory.decodeFile(script.customIconFile.getAbsolutePath());
            if (bmp != null) {
                icon = IconCompat.createWithBitmap(bmp);
            }
        }
        if (icon == null) {
            icon = IconCompat.createWithResource(context, R.mipmap.ic_launcher_round);
        }

        String id = "widget_script_" + Integer.toHexString(script.file.getAbsolutePath().hashCode());
        ShortcutInfoCompat shortcutInfo = new ShortcutInfoCompat.Builder(context, id)
            .setShortLabel(script.name)
            .setLongLabel(script.name)
            .setIcon(icon)
            .setIntent(launchIntent)
            .build();

        ShortcutManagerCompat.requestPinShortcut(context, shortcutInfo, null);
        Toast.makeText(context,
            context.getString(R.string.widget_pin_requested, script.name),
            Toast.LENGTH_SHORT).show();
    }

    public static boolean requestPinListWidget(@NonNull Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            AppWidgetManager awm = AppWidgetManager.getInstance(context);
            if (awm != null && awm.isRequestPinAppWidgetSupported()) {
                ComponentName provider = new ComponentName(context, TermuxWidgetProvider.class);
                return awm.requestPinAppWidget(provider, null, null);
            }
        }
        return false;
    }

    public static void notifyWidgetsChanged(@NonNull Context context) {
        Context appCtx = context.getApplicationContext();
        AppWidgetManager awm = AppWidgetManager.getInstance(appCtx);
        if (awm == null) return;

        int[] listIds = awm.getAppWidgetIds(new ComponentName(appCtx, TermuxWidgetProvider.class));
        if (listIds != null && listIds.length > 0) {
            awm.notifyAppWidgetViewDataChanged(listIds, R.id.widget_script_list);
        }

        Intent updateShortcutIntent = new Intent(appCtx, TermuxShortcutWidgetProvider.class);
        updateShortcutIntent.setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE);
        int[] singleIds = awm.getAppWidgetIds(new ComponentName(appCtx, TermuxShortcutWidgetProvider.class));
        if (singleIds != null && singleIds.length > 0) {
            updateShortcutIntent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, singleIds);
            appCtx.sendBroadcast(updateShortcutIntent);
        }
    }
}
