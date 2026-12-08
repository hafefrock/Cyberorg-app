package com.termux.app.fragments.settings;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.core.app.NotificationManagerCompat;
import androidx.preference.Preference;
import androidx.preference.PreferenceDataStore;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceManager;
import androidx.preference.SwitchPreferenceCompat;

import com.termux.R;
import com.termux.app.api.builtin.ApiDialogActivity;
import com.termux.app.api.builtin.BuiltinApiCliInstaller;
import com.termux.app.api.builtin.BuiltinApiDispatcher;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

@Keep
public class TermuxAPIPreferencesFragment extends PreferenceFragmentCompat {

    private ActivityResultLauncher<Intent> mDialogTestLauncher;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mDialogTestLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                Context context = getContext();
                if (context == null) return;
                if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                    String json = result.getData().getStringExtra(ApiDialogActivity.EXTRA_RESULT_JSON);
                    if (json != null) {
                        new AlertDialog.Builder(context)
                            .setTitle(R.string.api_test_dialog_result_title)
                            .setMessage(json)
                            .setPositiveButton(android.R.string.ok, null)
                            .show();
                    }
                }
            });
    }

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        Context context = getContext();
        if (context == null) return;

        PreferenceManager preferenceManager = getPreferenceManager();
        preferenceManager.setPreferenceDataStore(new BuiltinApiDataStore(context));

        setPreferencesFromResource(R.xml.termux_api_preferences, rootKey);
        bindPreferences(context);
    }

    @Override
    public void onResume() {
        super.onResume();
        Context context = getContext();
        if (context != null) {
            refreshStatuses(context);
        }
    }

    private void bindPreferences(@NonNull Context context) {
        SwitchPreferenceCompat enabledSwitch = findPreference(TERMUX_APP.KEY_BUILTIN_API_ENABLED);
        if (enabledSwitch != null) {
            TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context, false);
            enabledSwitch.setChecked(prefs == null || prefs.isBuiltinApiEnabled());
        }

        Preference permPref = findPreference("api_notification_permission");
        if (permPref != null) {
            permPref.setOnPreferenceClickListener(p -> {
                openAppNotificationSettings(context);
                return true;
            });
        }

        Preference testToast = findPreference("api_test_toast");
        if (testToast != null) {
            testToast.setOnPreferenceClickListener(p -> {
                BuiltinApiDispatcher.showToast(
                    context,
                    context.getString(R.string.api_test_toast_message),
                    false,
                    null,
                    null,
                    null);
                return true;
            });
        }

        Preference testNotif = findPreference("api_test_notification");
        if (testNotif != null) {
            testNotif.setOnPreferenceClickListener(p -> {
                if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
                    Toast.makeText(context, R.string.api_notif_perm_blocked_toast, Toast.LENGTH_LONG).show();
                    openAppNotificationSettings(context);
                    return true;
                }
                BuiltinApiDispatcher.sendTestNotification(context);
                Toast.makeText(context, R.string.api_test_notif_sent_toast, Toast.LENGTH_SHORT).show();
                return true;
            });
        }

        Preference testDialog = findPreference("api_test_dialog");
        if (testDialog != null) {
            testDialog.setOnPreferenceClickListener(p -> {
                showDialogTestPicker(context);
                return true;
            });
        }

        Preference installCli = findPreference("api_install_cli");
        if (installCli != null) {
            installCli.setOnPreferenceClickListener(p -> {
                if (!BuiltinApiCliInstaller.isBootstrapBinReady()) {
                    Toast.makeText(context, R.string.api_cli_bootstrap_not_ready, Toast.LENGTH_SHORT).show();
                    return true;
                }
                BuiltinApiCliInstaller.ensureInstalled(true);
                refreshStatuses(context);
                Toast.makeText(context, R.string.api_cli_installed_toast, Toast.LENGTH_SHORT).show();
                return true;
            });
        }

        Preference guidePref = findPreference("api_examples_guide");
        if (guidePref != null) {
            guidePref.setOnPreferenceClickListener(p -> {
                showGuideDialog(context);
                return true;
            });
        }

        refreshStatuses(context);
    }

    private void refreshStatuses(@NonNull Context context) {
        Preference permPref = findPreference("api_notification_permission");
        if (permPref != null) {
            boolean enabled = NotificationManagerCompat.from(context).areNotificationsEnabled();
            permPref.setSummary(enabled
                ? R.string.api_pref_notif_perm_granted
                : R.string.api_pref_notif_perm_denied);
        }

        Preference installCli = findPreference("api_install_cli");
        if (installCli != null) {
            if (!BuiltinApiCliInstaller.isBootstrapBinReady()) {
                installCli.setSummary(R.string.api_cli_bootstrap_not_ready);
            } else {
                int installed = BuiltinApiCliInstaller.countInstalledCommands();
                int total = BuiltinApiCliInstaller.getTotalCommandCount();
                installCli.setSummary(context.getString(R.string.api_pref_install_cli_summary_fmt, installed, total));
            }
        }
    }

    private void showDialogTestPicker(@NonNull Context context) {
        String[] labels = new String[] {
            context.getString(R.string.api_test_dialog_mode_text),
            context.getString(R.string.api_test_dialog_mode_confirm),
            context.getString(R.string.api_test_dialog_mode_radio),
            context.getString(R.string.api_test_dialog_mode_checkbox),
            context.getString(R.string.api_test_dialog_mode_time),
            context.getString(R.string.api_test_dialog_mode_counter)
        };
        String[] modes = new String[] { "text", "confirm", "radio", "checkbox", "time", "counter" };

        new AlertDialog.Builder(context)
            .setTitle(R.string.api_test_dialog_picker_title)
            .setItems(labels, (d, which) -> {
                Intent intent = new Intent(context, ApiDialogActivity.class);
                intent.putExtra(ApiDialogActivity.EXTRA_WIDGET, modes[which]);
                intent.putExtra(ApiDialogActivity.EXTRA_TITLE, labels[which]);
                if ("text".equals(modes[which])) {
                    intent.putExtra(ApiDialogActivity.EXTRA_HINT, context.getString(R.string.api_test_dialog_hint));
                } else if ("confirm".equals(modes[which])) {
                    intent.putExtra(ApiDialogActivity.EXTRA_HINT, context.getString(R.string.api_test_dialog_confirm_msg));
                } else if ("radio".equals(modes[which]) || "checkbox".equals(modes[which])) {
                    intent.putExtra(ApiDialogActivity.EXTRA_VALUES, "Backup,Restart,Status");
                } else if ("counter".equals(modes[which])) {
                    intent.putExtra(ApiDialogActivity.EXTRA_RANGE, "1,10,3");
                }
                mDialogTestLauncher.launch(intent);
            })
            .show();
    }

    private void showGuideDialog(@NonNull Context context) {
        float density = context.getResources().getDisplayMetrics().density;
        int pad = Math.round(20 * density);
        TextView tv = new TextView(context);
        tv.setText(R.string.api_guide_dialog_body);
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setTextSize(12.5f);
        tv.setPadding(pad, Math.round(12 * density), pad, Math.round(4 * density));
        tv.setTextIsSelectable(true);

        new AlertDialog.Builder(context)
            .setTitle(R.string.api_pref_guide_title)
            .setView(tv)
            .setPositiveButton(android.R.string.ok, null)
            .show();
    }

    private static void openAppNotificationSettings(@NonNull Context context) {
        Intent intent = new Intent();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            intent.setAction(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
            intent.putExtra(Settings.EXTRA_APP_PACKAGE, context.getPackageName());
        } else {
            intent.setAction(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            intent.setData(Uri.fromParts("package", context.getPackageName(), null));
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            context.startActivity(intent);
        } catch (Exception ignored) {
        }
    }

    private static class BuiltinApiDataStore extends PreferenceDataStore {
        private final TermuxAppSharedPreferences mPreferences;

        BuiltinApiDataStore(@NonNull Context context) {
            mPreferences = TermuxAppSharedPreferences.build(context, false);
        }

        @Override
        public void putBoolean(String key, boolean value) {
            if (mPreferences == null) return;
            if (TERMUX_APP.KEY_BUILTIN_API_ENABLED.equals(key)) {
                mPreferences.setBuiltinApiEnabled(value);
            }
        }

        @Override
        public boolean getBoolean(String key, boolean defValue) {
            if (mPreferences == null) return defValue;
            if (TERMUX_APP.KEY_BUILTIN_API_ENABLED.equals(key)) {
                return mPreferences.isBuiltinApiEnabled();
            }
            return defValue;
        }
    }
}
