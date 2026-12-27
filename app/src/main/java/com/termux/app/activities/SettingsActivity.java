package com.termux.app.activities;

import android.Manifest;
import android.app.Activity;
import android.app.AppOpsManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Process;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextUtils;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.preference.Preference;
import androidx.preference.PreferenceDataStore;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceManager;
import androidx.preference.SwitchPreferenceCompat;

import com.termux.R;
import com.termux.app.TermuxActivity;
import com.termux.app.TermuxInstaller;
import com.termux.app.fragments.settings.TerminalSettingsPreference;
import com.termux.app.theme.TermuxAppThemeUtils;
import com.termux.shared.activities.ReportActivity;
import com.termux.shared.activity.ActivityUtils;
import com.termux.shared.android.PermissionUtils;
import com.termux.shared.file.FileUtils;
import com.termux.shared.models.ReportInfo;
import com.termux.app.models.UserAction;
import com.termux.shared.termux.file.TermuxFileUtils;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;
import com.termux.shared.termux.settings.properties.TermuxAppSharedProperties;
import com.termux.shared.android.AndroidUtils;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.TermuxLocaleUtils;
import com.termux.shared.termux.TermuxUtils;
import com.termux.shared.activity.media.AppCompatActivityUtils;
import com.termux.shared.theme.NightMode;

import io.github.hafefrock.mcpbase.McpBaseRuntime;
import java.util.ArrayList;

public class SettingsActivity extends AppCompatActivity implements PreferenceFragmentCompat.OnPreferenceStartFragmentCallback {

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(TermuxLocaleUtils.wrapContext(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        TermuxAppThemeUtils.applyNoActionBarTheme(this);
        McpBaseRuntime.syncAppTheme(this, TermuxAppThemeUtils.getSavedAppTheme(this));
        super.onCreate(savedInstanceState);

        AppCompatActivityUtils.setNightMode(this, NightMode.getAppNightMode().getName(), true);

        setContentView(R.layout.activity_settings);
        if (savedInstanceState == null) {
            getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.settings, new RootPreferencesFragment())
                .commit();
        }

        AppCompatActivityUtils.setToolbar(this, com.termux.shared.R.id.toolbar);
        AppCompatActivityUtils.setShowBackButtonInActionBar(this, true);
        getSupportFragmentManager().addOnBackStackChangedListener(this::updateToolbarTitleFromBackStack);
        updateToolbarTitleFromBackStack();
    }

    private void updateToolbarTitleFromBackStack() {
        int count = getSupportFragmentManager().getBackStackEntryCount();
        if (count > 0) {
            CharSequence title = getSupportFragmentManager().getBackStackEntryAt(count - 1).getBreadCrumbTitle();
            setTitle(!TextUtils.isEmpty(title) ? title : getString(R.string.title_activity_termux_settings));
        } else {
            setTitle(R.string.title_activity_termux_settings);
        }
    }

    @Override
    public boolean onSupportNavigateUp() {
        onBackPressed();
        return true;
    }

    @Override
    public boolean onPreferenceStartFragment(@NonNull PreferenceFragmentCompat caller, @NonNull Preference pref) {
        if (pref.getFragment() == null) return false;
        final Bundle args = pref.getExtras();
        final Fragment fragment = getSupportFragmentManager().getFragmentFactory().instantiate(
            getClassLoader(), pref.getFragment());
        fragment.setArguments(args);
        fragment.setTargetFragment(caller, 0);
        getSupportFragmentManager().beginTransaction()
            .replace(R.id.settings, fragment)
            .setBreadCrumbTitle(pref.getTitle())
            .addToBackStack(null)
            .commit();
        return true;
    }

    public static class RootPreferencesFragment extends PreferenceFragmentCompat {

        private static final String STATE_EXPANDED_GROUPS = "expanded_settings_groups";

        private static final String[][] GROUPS = {
            {"group_appearance", TERMUX_APP.KEY_APP_LANGUAGE, TERMUX_APP.KEY_APP_THEME, TERMUX_APP.KEY_START_SCREEN},
            {"group_ai", "ai_inline", "lan_gateway"},
            {"group_terminal", "terminal_inline", TERMUX_APP.KEY_ALLOW_EXTERNAL_APPS, TERMUX_APP.KEY_UNIFIED_WAKE_LOCK},
            {"group_mcp", "mcp_inline"},
            {"group_permissions", "all_files_access", "battery_unrestricted", "notifications_permission",
                "accessibility_permission", "usage_stats_permission", "write_settings_permission", "overlay_permission"},
        };

        private final ArrayList<String> mExpandedGroups = new ArrayList<>();
        private boolean mPendingAllFilesPermission = false;
        private long mNotificationPermissionRequestStartMs = 0L;
        private ActivityResultLauncher<String> mNotificationPermissionLauncher;

        /** Grup yang sudah terbuka saat halaman pertama kali dibuat; dipakai oleh pintasan. */
        @Nullable
        protected String initiallyExpandedGroup() {
            return null;
        }

        @Override
        public void onCreate(Bundle savedInstanceState) {
            if (savedInstanceState != null) {
                ArrayList<String> expanded = savedInstanceState.getStringArrayList(STATE_EXPANDED_GROUPS);
                if (expanded != null) mExpandedGroups.addAll(expanded);
            } else if (initiallyExpandedGroup() != null) {
                mExpandedGroups.add(initiallyExpandedGroup());
            }
            super.onCreate(savedInstanceState);
            mNotificationPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                granted -> {
                    Context context = getContext();
                    if (context == null) return;
                    McpBaseRuntime.onNotificationPermissionResult(context, granted);
                    syncSystemAccessPreferences(context);
                    if (!granted && (SystemClock.elapsedRealtime() - mNotificationPermissionRequestStartMs) < 350L) {
                        openAppNotificationSettings(context);
                    }
                });
        }

        @Override
        public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
            Context context = getContext();
            if (context == null) return;

            PreferenceManager preferenceManager = getPreferenceManager();
            preferenceManager.setPreferenceDataStore(new RootPreferencesDataStore(context, getActivity(), () -> {
                if (getActivity() instanceof TermuxActivity) {
                    ((TermuxActivity) getActivity()).onUiNavigationPreferencesChanged();
                }
            }));

            setPreferencesFromResource(R.xml.root_preferences, rootKey);
            configureSystemAccessPreferences(context);
            TerminalSettingsPreference terminalSettings = findPreference("terminal_inline");
            if (terminalSettings != null) terminalSettings.attach(this);

            configureGroups();

            new Thread() {
                @Override
                public void run() {
                    configureAboutPreference(context);
                }
            }.start();
        }

        @Override
        public void onSaveInstanceState(@NonNull Bundle outState) {
            super.onSaveInstanceState(outState);
            outState.putStringArrayList(STATE_EXPANDED_GROUPS, mExpandedGroups);
        }

        private void configureGroups() {
            for (String[] group : GROUPS) {
                GroupHeaderPreference header = findPreference(group[0]);
                if (header == null) continue;
                setGroupExpanded(header, group, mExpandedGroups.contains(group[0]));
                header.setOnPreferenceClickListener(preference -> {
                    setGroupExpanded(header, group, !header.isExpanded());
                    return true;
                });
            }
        }

        private void setGroupExpanded(@NonNull GroupHeaderPreference header, @NonNull String[] group, boolean expanded) {
            header.setExpanded(expanded);
            mExpandedGroups.remove(group[0]);
            if (expanded) mExpandedGroups.add(group[0]);
            for (int i = 1; i < group.length; i++) {
                Preference child = findPreference(group[i]);
                if (child != null) child.setVisible(expanded);
            }
        }

        @Override
        public void onResume() {
            super.onResume();
            Context context = getContext();
            if (context == null) return;
            syncSystemAccessPreferences(context);
            TerminalSettingsPreference terminalSettings = findPreference("terminal_inline");
            if (terminalSettings != null) terminalSettings.onHostResume();
        }

        private void configureSystemAccessPreferences(@NonNull Context context) {
            for (String key : GROUPS[GROUPS.length - 1]) {
                Preference permissionSwitch = findPreference(key);
                if (permissionSwitch != null && !key.startsWith("group_")) {
                    permissionSwitch.setOnPreferenceChangeListener((preference, value) -> false);
                }
            }

            setSettingsPageOpener("accessibility_permission", Settings.ACTION_ACCESSIBILITY_SETTINGS, false);
            setSettingsPageOpener("usage_stats_permission", Settings.ACTION_USAGE_ACCESS_SETTINGS, false);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                setSettingsPageOpener("write_settings_permission", Settings.ACTION_MANAGE_WRITE_SETTINGS, true);
                setSettingsPageOpener("overlay_permission", Settings.ACTION_MANAGE_OVERLAY_PERMISSION, true);
            }

            Preference allFilesPref = findPreference("all_files_access");
            if (allFilesPref != null) {
                allFilesPref.setOnPreferenceClickListener(preference -> {
                    Activity activity = getActivity();
                    if (activity == null) return false;
                    mPendingAllFilesPermission = true;
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !PermissionUtils.isLegacyExternalStoragePossible(context)) {
                        if (PermissionUtils.requestManageStorageExternalPermission(activity, PermissionUtils.REQUEST_GRANT_STORAGE_PERMISSION) != null) {
                            openSystemSettingsWithFallback(
                                activity,
                                Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION,
                                false,
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS
                            );
                        }
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        PermissionUtils.requestLegacyStorageExternalPermission(activity, PermissionUtils.REQUEST_GRANT_STORAGE_PERMISSION);
                    } else {
                        openSystemSettingsWithFallback(
                            activity,
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            true,
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS
                        );
                    }
                    return true;
                });
            }

            Preference batteryPref = findPreference("battery_unrestricted");
            if (batteryPref != null) {
                batteryPref.setOnPreferenceClickListener(preference -> {
                    Activity activity = getActivity();
                    if (activity == null) return false;
                    if (!PermissionUtils.checkIfBatteryOptimizationsDisabled(context)) {
                        if (PermissionUtils.requestDisableBatteryOptimizations(activity) != null) {
                            openSystemSettingsWithFallback(
                                activity,
                                Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS,
                                false,
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS
                            );
                        }
                    } else {
                        openSystemSettingsWithFallback(
                            activity,
                            Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS,
                            false,
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS
                        );
                    }
                    return true;
                });
            }

            Preference notificationsPref = findPreference("notifications_permission");
            if (notificationsPref != null) {
                notificationsPref.setOnPreferenceClickListener(preference -> {
                    boolean notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled();
                    if (!notificationsEnabled
                        && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                        && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        && mNotificationPermissionLauncher != null) {
                        mNotificationPermissionRequestStartMs = SystemClock.elapsedRealtime();
                        mNotificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
                    } else {
                        openAppNotificationSettings(context);
                    }
                    return true;
                });
            }
        }

        private void setSettingsPageOpener(@NonNull String key, @NonNull String action, boolean withPackageUri) {
            Preference preference = findPreference(key);
            if (preference == null) return;
            preference.setOnPreferenceClickListener(clicked -> {
                Activity activity = getActivity();
                if (activity == null) return false;
                openSystemSettingsWithFallback(activity, action, withPackageUri,
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                return true;
            });
        }

        private void setSwitchState(@NonNull String key, boolean checked) {
            SwitchPreferenceCompat preference = findPreference(key);
            if (preference != null) preference.setChecked(checked);
        }

        private boolean isAccessibilityEnabled(@NonNull Context context) {
            String enabled = Settings.Secure.getString(context.getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (enabled == null) return false;
            for (String name : enabled.split(":")) {
                ComponentName component = ComponentName.unflattenFromString(name);
                if (component != null && context.getPackageName().equals(component.getPackageName())
                    && component.getClassName().endsWith(".McpAccessibilityService")) {
                    return true;
                }
            }
            return false;
        }

        @SuppressWarnings("deprecation")
        private boolean hasUsageStatsAccess(@NonNull Context context) {
            AppOpsManager appOps = (AppOpsManager) context.getSystemService(Context.APP_OPS_SERVICE);
            if (appOps == null) return false;
            return appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(),
                context.getPackageName()) == AppOpsManager.MODE_ALLOWED;
        }

        private void openAppNotificationSettings(@NonNull Context context) {
            Intent intent = new Intent();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                intent.setAction(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                intent.putExtra(Settings.EXTRA_APP_PACKAGE, context.getPackageName());
            } else {
                intent.setAction(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                intent.setData(Uri.fromParts("package", context.getPackageName(), null));
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ActivityUtils.startActivity(context, intent);
        }

        private void openSystemSettingsWithFallback(@NonNull Context context,
                                                    @NonNull String primaryAction,
                                                    boolean withPackageUri,
                                                    @NonNull String fallbackAction) {
            Uri pkgUri = Uri.fromParts("package", context.getPackageName(), null);
            Intent primary = new Intent(primaryAction);
            if (withPackageUri) {
                primary.setData(pkgUri);
            }
            if (ActivityUtils.startActivity(context, primary) == null) {
                return;
            }
            Intent fallback = new Intent(fallbackAction);
            fallback.setData(pkgUri);
            ActivityUtils.startActivity(context, fallback);
        }

        private void syncSystemAccessPreferences(@NonNull Context context) {
            boolean allowExternalEnabled = TermuxAppSharedProperties.isAllowExternalAppsEnabled(context, true);
            SwitchPreferenceCompat allowSwitch = findPreference(TERMUX_APP.KEY_ALLOW_EXTERNAL_APPS);
            if (allowSwitch != null && allowSwitch.isChecked() != allowExternalEnabled) {
                allowSwitch.setChecked(allowExternalEnabled);
            }
            McpBaseRuntime.syncTerminalControlEnabled(context, allowExternalEnabled);

            boolean wakeLockEnabled = McpBaseRuntime.isWakeLockEnabled(context);
            SwitchPreferenceCompat wakeLockSwitch = findPreference(TERMUX_APP.KEY_UNIFIED_WAKE_LOCK);
            if (wakeLockSwitch != null && wakeLockSwitch.isChecked() != wakeLockEnabled) {
                wakeLockSwitch.setChecked(wakeLockEnabled);
            }

            boolean allFilesGranted = PermissionUtils.checkStoragePermission(
                context,
                PermissionUtils.isLegacyExternalStoragePossible(context)
            );
            McpBaseRuntime.syncAllFilesAccess(context, allFilesGranted);
            if (allFilesGranted && (mPendingAllFilesPermission || !TermuxConstants.TERMUX_STORAGE_HOME_DIR.exists())) {
                if (TermuxFileUtils.isTermuxFilesDirectoryAccessible(context, false, false) == null) {
                    TermuxInstaller.setupStorageSymlinks(context);
                }
            }
            mPendingAllFilesPermission = false;

            setSwitchState("all_files_access", allFilesGranted);
            setSwitchState("battery_unrestricted", PermissionUtils.checkIfBatteryOptimizationsDisabled(context));

            boolean notificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled();
            McpBaseRuntime.onNotificationPermissionResult(context, notificationsEnabled);
            setSwitchState("notifications_permission", notificationsEnabled);

            setSwitchState("accessibility_permission", isAccessibilityEnabled(context));
            setSwitchState("usage_stats_permission", hasUsageStatsAccess(context));
            boolean atLeastM = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M;
            setSwitchState("write_settings_permission", !atLeastM || Settings.System.canWrite(context));
            setSwitchState("overlay_permission", !atLeastM || Settings.canDrawOverlays(context));
        }

        private void configureAboutPreference(@NonNull Context context) {
            Preference aboutPreference = findPreference("about");
            if (aboutPreference != null) {
                aboutPreference.setOnPreferenceClickListener(preference -> {
                    new Thread() {
                        @Override
                        public void run() {
                            String title = context.getString(R.string.about_preference_title);

                            StringBuilder aboutString = new StringBuilder();
                            aboutString.append(TermuxUtils.getAppInfoMarkdownString(context, TermuxUtils.AppInfoMode.TERMUX_AND_PLUGIN_PACKAGES));
                            aboutString.append("\n\n").append(AndroidUtils.getDeviceInfoMarkdownString(context, true));
                            aboutString.append("\n\n").append(TermuxUtils.getImportantLinksMarkdownString(context));

                            String userActionName = UserAction.ABOUT.getName();

                            ReportInfo reportInfo = new ReportInfo(userActionName,
                                TermuxConstants.TERMUX_APP.TERMUX_SETTINGS_ACTIVITY_NAME, title);
                            reportInfo.setReportString(aboutString.toString());
                            reportInfo.setReportSaveFileLabelAndPath(userActionName,
                                Environment.getExternalStorageDirectory() + "/" +
                                    FileUtils.sanitizeFileName(TermuxConstants.TERMUX_APP_NAME + "-" + userActionName + ".log", true, true));

                            ReportActivity.startReportActivity(context, reportInfo);
                        }
                    }.start();

                    return true;
                });
            }
        }
    }

    private static class RootPreferencesDataStore extends PreferenceDataStore {

        private final Context mContext;
        private final Activity mActivity;
        private final TermuxAppSharedPreferences mPreferences;
        private final Runnable mOnPreferenceChanged;

        RootPreferencesDataStore(@NonNull Context context, Activity activity, Runnable onPreferenceChanged) {
            mContext = context.getApplicationContext();
            mActivity = activity;
            mPreferences = TermuxAppSharedPreferences.build(context, false);
            mOnPreferenceChanged = onPreferenceChanged;
        }

        @Override
        public void putString(String key, String value) {
            if (mPreferences == null || key == null) return;
            if (TERMUX_APP.KEY_START_SCREEN.equals(key)) {
                mPreferences.setStartScreen(value);
                if (mOnPreferenceChanged != null) mOnPreferenceChanged.run();
            } else if (TERMUX_APP.KEY_APP_LANGUAGE.equals(key)) {
                String previous = mPreferences.getAppLanguage();
                mPreferences.setAppLanguage(value);
                TermuxLocaleUtils.applyLocaleToResources(mContext);
                McpBaseRuntime.refreshLocale(mContext);
                boolean recreatedByAppCompat = TermuxActivity.applyAppLanguage(value);
                if (!TextUtils.equals(previous, value) && !recreatedByAppCompat && mActivity != null) {
                    mActivity.recreate();
                }
            } else if (TERMUX_APP.KEY_APP_THEME.equals(key)) {
                String previous = mPreferences.getAppTheme();
                mPreferences.setAppTheme(value);
                McpBaseRuntime.syncAppTheme(mContext, value);
                if (!TextUtils.equals(previous, value) && mActivity != null) {
                    mActivity.recreate();
                }
            }
        }

        @Override
        public String getString(String key, String defValue) {
            if (mPreferences == null || key == null) return defValue;
            if (TERMUX_APP.KEY_START_SCREEN.equals(key)) {
                return mPreferences.getStartScreen();
            } else if (TERMUX_APP.KEY_APP_LANGUAGE.equals(key)) {
                return mPreferences.getAppLanguage();
            } else if (TERMUX_APP.KEY_APP_THEME.equals(key)) {
                return mPreferences.getAppTheme();
            }
            return defValue;
        }

        @Override
        public void putBoolean(String key, boolean value) {
            if (mPreferences == null || key == null) return;
            switch (key) {
                case TERMUX_APP.KEY_AUTO_HIDE_BOTTOM_BAR:
                    mPreferences.setAutoHideBottomBarEnabled(value);
                    if (mOnPreferenceChanged != null) mOnPreferenceChanged.run();
                    break;
                case TERMUX_APP.KEY_ALLOW_EXTERNAL_APPS:
                    TermuxAppSharedProperties.setAllowExternalAppsEnabled(mContext, value);
                    McpBaseRuntime.syncTerminalControlEnabled(mContext, value);
                    break;
                case TERMUX_APP.KEY_UNIFIED_WAKE_LOCK:
                    McpBaseRuntime.setWakeLockEnabled(mContext, value);
                    break;
            }
        }

        @Override
        public boolean getBoolean(String key, boolean defValue) {
            if (key == null) return defValue;
            if (TERMUX_APP.KEY_ALLOW_EXTERNAL_APPS.equals(key)) {
                return TermuxAppSharedProperties.isAllowExternalAppsEnabled(mContext, false);
            }
            if (TERMUX_APP.KEY_UNIFIED_WAKE_LOCK.equals(key)) {
                return McpBaseRuntime.isWakeLockEnabled(mContext);
            }
            if (mPreferences == null) return defValue;
            if (TERMUX_APP.KEY_AUTO_HIDE_BOTTOM_BAR.equals(key)) {
                return mPreferences.isAutoHideBottomBarEnabled();
            }
            return defValue;
        }
    }

}
