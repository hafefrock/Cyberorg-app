package com.termux.app.automation;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.termux.R;
import com.termux.app.TermuxService;
import com.termux.shared.logger.Logger;
import com.termux.shared.shell.command.ExecutionCommand.Runner;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.TermuxConstants.TERMUX_APP.TERMUX_SERVICE;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Persists and executes built-in automation rules and ~/.termux/boot scripts.
 */
public final class AutomationRepository {

    private static final String LOG_TAG = "AutomationRepository";

    private AutomationRepository() {
    }

    @NonNull
    public static List<AutomationRule> loadRules(@NonNull Context context) {
        List<AutomationRule> list = new ArrayList<>();
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context, false);
        if (prefs == null) return list;

        String raw = prefs.getAutomationRulesJson();
        if (TextUtils.isEmpty(raw)) return list;

        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                JSONObject obj = array.optJSONObject(i);
                if (obj != null) {
                    list.add(AutomationRule.fromJson(obj));
                }
            }
        } catch (JSONException e) {
            Logger.logError(LOG_TAG, "Failed to parse automation rules: " + e.getMessage());
        }
        return list;
    }

    public static void saveRules(@NonNull Context context, @NonNull List<AutomationRule> rules) {
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context, false);
        if (prefs == null) return;

        JSONArray array = new JSONArray();
        for (AutomationRule rule : rules) {
            try {
                array.put(rule.toJson());
            } catch (JSONException ignored) {
            }
        }
        prefs.setAutomationRulesJson(array.toString());
        AutomationScheduler.syncAll(context);
    }

    public static void upsertRule(@NonNull Context context, @NonNull AutomationRule rule) {
        List<AutomationRule> rules = loadRules(context);
        boolean replaced = false;
        for (int i = 0; i < rules.size(); i++) {
            if (rules.get(i).id.equals(rule.id)) {
                rules.set(i, rule);
                replaced = true;
                break;
            }
        }
        if (!replaced) {
            rules.add(rule);
        }
        saveRules(context, rules);
    }

    public static void deleteRule(@NonNull Context context, @NonNull String ruleId) {
        List<AutomationRule> rules = loadRules(context);
        List<AutomationRule> updated = new ArrayList<>();
        for (AutomationRule rule : rules) {
            if (!rule.id.equals(ruleId)) {
                updated.add(rule);
            }
        }
        saveRules(context, updated);
    }

    @Nullable
    public static AutomationRule findRuleById(@NonNull Context context, @Nullable String ruleId) {
        if (TextUtils.isEmpty(ruleId)) return null;
        for (AutomationRule rule : loadRules(context)) {
            if (rule.id.equals(ruleId)) {
                return rule;
            }
        }
        return null;
    }

    public static void ensureBootDirExists() {
        File bootDir = TermuxConstants.TERMUX_BOOT_SCRIPTS_DIR;
        if (TermuxConstants.TERMUX_DATA_HOME_DIR.exists() && !bootDir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            bootDir.mkdirs();
        }
    }

    public static int countBootScripts() {
        File bootDir = TermuxConstants.TERMUX_BOOT_SCRIPTS_DIR;
        if (!bootDir.exists() || !bootDir.isDirectory()) return 0;
        File[] files = bootDir.listFiles();
        if (files == null) return 0;
        int count = 0;
        for (File f : files) {
            if (f.isFile() && !f.getName().startsWith(".")) {
                count++;
            }
        }
        return count;
    }

    public static void onDeviceBoot(@NonNull Context context) {
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context, false);
        if (prefs == null || !prefs.isAutomationEnabled()) return;

        AutomationScheduler.syncAll(context);

        if (prefs.isAutomationRunOnBootEnabled()) {
            executeBootDirectoryScripts(context);
        }

        List<AutomationRule> rules = loadRules(context);
        for (AutomationRule rule : rules) {
            if (rule.enabled && AutomationRule.TRIGGER_BOOT.equals(rule.triggerType)) {
                executeRule(context, rule);
            }
        }
    }

    private static void executeBootDirectoryScripts(@NonNull Context context) {
        File bootDir = TermuxConstants.TERMUX_BOOT_SCRIPTS_DIR;
        if (!bootDir.exists() || !bootDir.isDirectory()) return;
        File[] files = bootDir.listFiles();
        if (files == null || files.length == 0) return;

        Arrays.sort(files, Comparator.comparing(File::getName, String.CASE_INSENSITIVE_ORDER));
        for (File file : files) {
            if (!file.isFile() || file.getName().startsWith(".")) continue;
            //noinspection ResultOfMethodCallIgnored
            file.setExecutable(true, true);
            executeShellCommand(context, "Boot: " + file.getName(), "\"" + file.getAbsolutePath() + "\"");
        }
    }

    public static void executeRule(@NonNull Context context, @NonNull AutomationRule rule) {
        executeShellCommand(context, rule.name, rule.command);
    }

    public static void executeShellCommand(@NonNull Context context,
                                           @NonNull String label,
                                           @NonNull String command) {
        if (TextUtils.isEmpty(command.trim())) return;

        File bash = new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, "bash");
        File execBin = bash.exists() ? bash : new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, "sh");
        if (!execBin.exists() || !execBin.canExecute()) {
            recordLastLog(context, label, false, "Bootstrap not ready");
            return;
        }

        Uri uri = new Uri.Builder()
            .scheme(TERMUX_SERVICE.URI_SCHEME_SERVICE_EXECUTE)
            .path(execBin.getAbsolutePath())
            .build();

        Intent serviceIntent = new Intent(context.getApplicationContext(), TermuxService.class);
        serviceIntent.setAction(TERMUX_SERVICE.ACTION_SERVICE_EXECUTE);
        serviceIntent.setData(uri);
        serviceIntent.putExtra(TERMUX_SERVICE.EXTRA_RUNNER, Runner.APP_SHELL.getName());
        serviceIntent.putExtra(TERMUX_SERVICE.EXTRA_ARGUMENTS, new String[] { "-lc", command });
        serviceIntent.putExtra(TERMUX_SERVICE.EXTRA_WORKDIR, TermuxConstants.TERMUX_HOME_DIR_PATH);
        serviceIntent.putExtra(TERMUX_SERVICE.EXTRA_SHELL_NAME, label);
        serviceIntent.putExtra(TERMUX_SERVICE.EXTRA_COMMAND_LABEL, label);

        try {
            ContextCompat.startForegroundService(context.getApplicationContext(), serviceIntent);
            recordLastLog(context, label, true, null);
        } catch (Exception e) {
            Logger.logError(LOG_TAG, "Failed executing automation \"" + label + "\": " + e.getMessage());
            recordLastLog(context, label, false, e.getMessage());
        }
    }

    private static void recordLastLog(@NonNull Context context,
                                      @NonNull String label,
                                      boolean success,
                                      @Nullable String err) {
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context, false);
        if (prefs == null) return;
        String time = new SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault()).format(new Date());
        String status = success
            ? context.getString(R.string.automation_log_ok)
            : context.getString(R.string.automation_log_err_fmt, err != null ? err : "error");
        prefs.setAutomationLastLog(time + " • " + label + " (" + status + ")");
    }
}
