package com.termux.app.automation;

import android.content.Context;
import android.os.Bundle;
import android.text.TextUtils;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceDataStore;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceManager;

import com.termux.R;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import java.util.List;

/**
 * Settings sub-screen for built-in Automation Rules and Boot scripts (~/.termux/boot).
 */
@Keep
public class AutomationPreferencesFragment extends PreferenceFragmentCompat {

    private PreferenceCategory mRulesCategory;
    private Preference mBootPref;
    private Preference mLastLogPref;

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        Context context = getContext();
        if (context == null) return;

        PreferenceManager preferenceManager = getPreferenceManager();
        preferenceManager.setPreferenceDataStore(new AutomationPreferencesDataStore(context, this::refreshDynamicState));

        setPreferencesFromResource(R.xml.automation_preferences, rootKey);

        mBootPref = findPreference(TERMUX_APP.KEY_AUTOMATION_RUN_ON_BOOT);
        mRulesCategory = findPreference("automation_rules_category");
        mLastLogPref = findPreference("automation_last_log_pref");

        Preference addRulePref = findPreference("automation_add_rule_pref");
        if (addRulePref != null) {
            addRulePref.setOnPreferenceClickListener(preference -> {
                AutomationDialogs.showCreateOrEditRuleDialog(context, null, this::refreshDynamicState);
                return true;
            });
        }

        if (mLastLogPref != null) {
            mLastLogPref.setOnPreferenceClickListener(preference -> {
                TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context, false);
                if (prefs != null && !TextUtils.isEmpty(prefs.getAutomationLastLog())) {
                    prefs.setAutomationLastLog("");
                    refreshDynamicState();
                }
                return true;
            });
        }

        AutomationRepository.ensureBootDirExists();
        refreshDynamicState();
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshDynamicState();
    }

    private void refreshDynamicState() {
        Context context = getContext();
        if (context == null) return;
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context, false);
        boolean masterEnabled = prefs != null && prefs.isAutomationEnabled();

        if (mBootPref != null) {
            int bootCount = AutomationRepository.countBootScripts();
            mBootPref.setSummary(context.getString(R.string.pref_automation_boot_summary_fmt, bootCount));
        }

        if (mLastLogPref != null) {
            String log = prefs != null ? prefs.getAutomationLastLog() : "";
            mLastLogPref.setSummary(!TextUtils.isEmpty(log)
                ? log
                : context.getString(R.string.pref_automation_last_log_empty));
        }

        if (mRulesCategory != null) {
            mRulesCategory.removeAll();
            List<AutomationRule> rules = AutomationRepository.loadRules(context);
            if (rules.isEmpty()) {
                Preference emptyPref = new Preference(context);
                emptyPref.setSelectable(false);
                emptyPref.setTitle(R.string.automation_rules_empty_title);
                emptyPref.setIconSpaceReserved(false);
                mRulesCategory.addPreference(emptyPref);
            } else {
                for (AutomationRule rule : rules) {
                    Preference item = new Preference(context);
                    item.setKey("rule_" + rule.id);
                    item.setIconSpaceReserved(false);
                    item.setTitle(rule.name);
                    item.setSummary(AutomationDialogs.formatRuleSummary(context, rule));
                    item.setEnabled(masterEnabled);
                    item.setOnPreferenceClickListener(p -> {
                        AutomationDialogs.showRuleOptionsDialog(context, rule, this::refreshDynamicState);
                        return true;
                    });
                    mRulesCategory.addPreference(item);
                }
            }
        }
    }

    private static class AutomationPreferencesDataStore extends PreferenceDataStore {

        private final Context mContext;
        private final TermuxAppSharedPreferences mPreferences;
        private final Runnable mOnChanged;

        AutomationPreferencesDataStore(@NonNull Context context, @NonNull Runnable onChanged) {
            mContext = context.getApplicationContext();
            mPreferences = TermuxAppSharedPreferences.build(context, false);
            mOnChanged = onChanged;
        }

        @Override
        public void putBoolean(String key, boolean value) {
            if (mPreferences == null || key == null) return;
            if (TERMUX_APP.KEY_AUTOMATION_ENABLED.equals(key)) {
                mPreferences.setAutomationEnabled(value);
                AutomationScheduler.syncAll(mContext);
                mOnChanged.run();
            } else if (TERMUX_APP.KEY_AUTOMATION_RUN_ON_BOOT.equals(key)) {
                mPreferences.setAutomationRunOnBootEnabled(value);
                mOnChanged.run();
            }
        }

        @Override
        public boolean getBoolean(String key, boolean defValue) {
            if (mPreferences == null || key == null) return defValue;
            if (TERMUX_APP.KEY_AUTOMATION_ENABLED.equals(key)) {
                return mPreferences.isAutomationEnabled();
            } else if (TERMUX_APP.KEY_AUTOMATION_RUN_ON_BOOT.equals(key)) {
                return mPreferences.isAutomationRunOnBootEnabled();
            }
            return defValue;
        }
    }
}
