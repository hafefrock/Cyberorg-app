package com.termux.app.activities;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.os.Bundle;
import android.os.Environment;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.preference.Preference;
import androidx.preference.PreferenceDataStore;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceManager;
import androidx.preference.SwitchPreferenceCompat;

import com.termux.R;
import com.termux.app.TermuxActivity;
import com.termux.app.automation.AutomationRepository;
import com.termux.app.floating.FloatingTerminalService;
import com.termux.app.theme.TermuxAppThemeUtils;
import com.termux.shared.activities.ReportActivity;
import com.termux.shared.file.FileUtils;
import com.termux.shared.models.ReportInfo;
import com.termux.app.models.UserAction;
import com.termux.shared.interact.ShareUtils;
import com.termux.shared.android.PackageUtils;
import com.termux.shared.termux.settings.preferences.TermuxAPIAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxFloatAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;
import com.termux.shared.termux.settings.preferences.TermuxTaskerAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxWidgetAppSharedPreferences;
import com.termux.shared.android.AndroidUtils;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.TermuxLocaleUtils;
import com.termux.shared.termux.TermuxUtils;
import com.termux.shared.activity.media.AppCompatActivityUtils;
import com.termux.shared.theme.NightMode;

public class SettingsActivity extends AppCompatActivity implements PreferenceFragmentCompat.OnPreferenceStartFragmentCallback {

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(TermuxLocaleUtils.wrapContext(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        TermuxAppThemeUtils.applyNoActionBarTheme(this);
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

        private boolean mPendingFloatingPermission = false;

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
            configureFloatingTerminalPreference(context);

            new Thread() {
                @Override
                public void run() {
                    configureTermuxAPIPreference(context);
                    configureTermuxFloatPreference(context);
                    configureTermuxTaskerPreference(context);
                    configureTermuxWidgetPreference(context);
                    configureAboutPreference(context);
                    configureDonatePreference(context);
                }
            }.start();
        }

        @Override
        public void onResume() {
            super.onResume();
            Context context = getContext();
            if (context == null) return;
            if (mPendingFloatingPermission && FloatingTerminalService.canDrawOverlays(context)) {
                mPendingFloatingPermission = false;
                SwitchPreferenceCompat floatingSwitch = findPreference(TERMUX_APP.KEY_FLOATING_TERMINAL_ENABLED);
                if (floatingSwitch != null) {
                    floatingSwitch.setChecked(true);
                }
                applyFloatingActivation(context);
            } else {
                mPendingFloatingPermission = false;
            }
            updateAutomationEntrySummary(context);
            updateTermuxApiEntrySummary(context);
        }

        private void updateTermuxApiEntrySummary(@NonNull Context context) {
            Preference apiPref = findPreference("termux_api");
            if (apiPref == null) return;
            TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context, false);
            if (prefs != null && !prefs.isBuiltinApiEnabled()) {
                apiPref.setSummary(R.string.pref_builtin_api_entry_off);
            } else {
                apiPref.setSummary(R.string.pref_builtin_api_entry_on);
            }
        }

        private void updateAutomationEntrySummary(@NonNull Context context) {
            Preference autoPref = findPreference("automation_preferences");
            if (autoPref == null) return;
            TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context, false);
            if (prefs == null || !prefs.isAutomationEnabled()) {
                autoPref.setSummary(R.string.pref_automation_entry_off);
                return;
            }
            int ruleCount = AutomationRepository.loadRules(context).size();
            autoPref.setSummary(context.getString(R.string.pref_automation_entry_on_fmt, ruleCount));
        }

        private void configureFloatingTerminalPreference(@NonNull Context context) {
            SwitchPreferenceCompat floatingSwitch = findPreference(TERMUX_APP.KEY_FLOATING_TERMINAL_ENABLED);
            if (floatingSwitch == null) return;

            floatingSwitch.setOnPreferenceChangeListener((preference, newValue) -> {
                boolean enabled = Boolean.TRUE.equals(newValue);
                if (!enabled) {
                    FloatingTerminalService.hideOverlay(context);
                    return true;
                }

                if (!FloatingTerminalService.canDrawOverlays(context)) {
                    new AlertDialog.Builder(context)
                        .setTitle(R.string.floating_permission_title)
                        .setMessage(R.string.floating_permission_message)
                        .setPositiveButton(R.string.floating_permission_open_settings, (d, w) -> {
                            mPendingFloatingPermission = true;
                            FloatingTerminalService.openOverlayPermissionSettings(context);
                        })
                        .setNegativeButton(android.R.string.cancel, null)
                        .show();
                    return false;
                }

                applyFloatingActivation(context);
                return true;
            });
        }

        private void applyFloatingActivation(@NonNull Context context) {
            TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context, false);
            if (prefs == null) return;
            prefs.setFloatingTerminalEnabled(true);
            if (getActivity() instanceof TermuxActivity) {
                ((TermuxActivity) getActivity()).onUiNavigationPreferencesChanged();
            }
            if (TERMUX_APP.VALUE_FLOATING_MODE_BUBBLE.equals(prefs.getFloatingTerminalMode())) {
                FloatingTerminalService.showBubble(context);
            }
        }

        private void configureTermuxAPIPreference(@NonNull Context context) {
            Preference termuxAPIPreference = findPreference("termux_api");
            if (termuxAPIPreference != null) {
                termuxAPIPreference.setVisible(true);
            }
        }

        private void configureTermuxFloatPreference(@NonNull Context context) {
            Preference termuxFloatPreference = findPreference("termux_float");
            if (termuxFloatPreference != null) {
                TermuxFloatAppSharedPreferences preferences = TermuxFloatAppSharedPreferences.build(context, false);
                // If failed to get app preferences, then likely app is not installed, so do not show its preference
                termuxFloatPreference.setVisible(preferences != null);
            }
        }

        private void configureTermuxTaskerPreference(@NonNull Context context) {
            Preference termuxTaskerPreference = findPreference("termux_tasker");
            if (termuxTaskerPreference != null) {
                TermuxTaskerAppSharedPreferences preferences = TermuxTaskerAppSharedPreferences.build(context, false);
                // If failed to get app preferences, then likely app is not installed, so do not show its preference
                termuxTaskerPreference.setVisible(preferences != null);
            }
        }

        private void configureTermuxWidgetPreference(@NonNull Context context) {
            Preference termuxWidgetPreference = findPreference("termux_widget");
            if (termuxWidgetPreference != null) {
                TermuxWidgetAppSharedPreferences preferences = TermuxWidgetAppSharedPreferences.build(context, false);
                // If failed to get app preferences, then likely app is not installed, so do not show its preference
                termuxWidgetPreference.setVisible(preferences != null);
            }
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

        private void configureDonatePreference(@NonNull Context context) {
            Preference donatePreference = findPreference("donate");
            if (donatePreference != null) {
                String signingCertificateSHA256Digest = PackageUtils.getSigningCertificateSHA256DigestForPackage(context);
                if (signingCertificateSHA256Digest != null) {
                    // If APK is a Google Playstore release, then do not show the donation link
                    // since Termux isn't exempted from the playstore policy donation links restriction
                    // Check Fund solicitations: https://pay.google.com/intl/en_in/about/policy/
                    String apkRelease = TermuxUtils.getAPKRelease(signingCertificateSHA256Digest);
                    if (apkRelease == null || apkRelease.equals(TermuxConstants.APK_RELEASE_GOOGLE_PLAYSTORE_SIGNING_CERTIFICATE_SHA256_DIGEST)) {
                        donatePreference.setVisible(false);
                        return;
                    } else {
                        donatePreference.setVisible(true);
                    }
                }

                donatePreference.setOnPreferenceClickListener(preference -> {
                    ShareUtils.openUrl(context, TermuxConstants.TERMUX_DONATE_URL);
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
                boolean recreatedByAppCompat = TermuxActivity.applyAppLanguage(value);
                if (!TextUtils.equals(previous, value) && !recreatedByAppCompat && mActivity != null) {
                    mActivity.recreate();
                }
            } else if (TERMUX_APP.KEY_APP_THEME.equals(key)) {
                String previous = mPreferences.getAppTheme();
                mPreferences.setAppTheme(value);
                if (!TextUtils.equals(previous, value) && mActivity != null) {
                    mActivity.recreate();
                }
            } else if (TERMUX_APP.KEY_FLOATING_TERMINAL_MODE.equals(key)) {
                mPreferences.setFloatingTerminalMode(value);
                if (mPreferences.isFloatingTerminalEnabled() && FloatingTerminalService.canDrawOverlays(mContext)) {
                    if (TERMUX_APP.VALUE_FLOATING_MODE_BUBBLE.equals(value)) {
                        FloatingTerminalService.showBubble(mContext);
                    } else if (TERMUX_APP.VALUE_FLOATING_MODE_MANUAL.equals(value)) {
                        FloatingTerminalService.hideOverlay(mContext);
                    }
                }
                if (mOnPreferenceChanged != null) mOnPreferenceChanged.run();
            } else if (TERMUX_APP.KEY_FLOATING_TERMINAL_OPACITY.equals(key)) {
                mPreferences.setFloatingTerminalOpacity(value);
                FloatingTerminalService.refreshOverlayConfig(mContext);
            } else if (TERMUX_APP.KEY_WIDGET_RUN_TARGET.equals(key)) {
                mPreferences.setWidgetRunTarget(value);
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
            } else if (TERMUX_APP.KEY_FLOATING_TERMINAL_MODE.equals(key)) {
                return mPreferences.getFloatingTerminalMode();
            } else if (TERMUX_APP.KEY_FLOATING_TERMINAL_OPACITY.equals(key)) {
                return mPreferences.getFloatingTerminalOpacity();
            } else if (TERMUX_APP.KEY_WIDGET_RUN_TARGET.equals(key)) {
                return mPreferences.getWidgetRunTarget();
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
                case TERMUX_APP.KEY_SHOW_WORKSPACE_HEADER:
                    mPreferences.setShowWorkspaceHeader(value);
                    if (mOnPreferenceChanged != null) mOnPreferenceChanged.run();
                    break;
                case TERMUX_APP.KEY_FLOATING_TERMINAL_ENABLED:
                    mPreferences.setFloatingTerminalEnabled(value);
                    if (mOnPreferenceChanged != null) mOnPreferenceChanged.run();
                    break;
            }
        }

        @Override
        public boolean getBoolean(String key, boolean defValue) {
            if (mPreferences == null || key == null) return defValue;
            switch (key) {
                case TERMUX_APP.KEY_AUTO_HIDE_BOTTOM_BAR:
                    return mPreferences.isAutoHideBottomBarEnabled();
                case TERMUX_APP.KEY_SHOW_WORKSPACE_HEADER:
                    return mPreferences.shouldShowWorkspaceHeader();
                case TERMUX_APP.KEY_FLOATING_TERMINAL_ENABLED:
                    return mPreferences.isFloatingTerminalEnabled();
                default:
                    return defValue;
            }
        }
    }

}
