package com.termux.app.automation;

import android.app.job.JobParameters;
import android.app.job.JobService;

import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

/**
 * JobService handling periodic intervals, Wi-Fi connected, and charging connected automation triggers.
 */
public class AutomationJobService extends JobService {

    private static final long CONDITION_COOLDOWN_MS = 15L * 60_000L;

    @Override
    public boolean onStartJob(JobParameters params) {
        if (params == null) return false;
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(this, false);
        if (prefs == null || !prefs.isAutomationEnabled()) {
            return false;
        }

        String ruleId = params.getExtras().getString(AutomationAlarmReceiver.EXTRA_RULE_ID);
        AutomationRule rule = AutomationRepository.findRuleById(this, ruleId);
        if (rule == null || !rule.enabled) {
            return false;
        }

        AutomationRepository.executeRule(this, rule);

        // Re-arm one-shot condition triggers with a cooldown so they don't loop continuously
        if (AutomationRule.TRIGGER_WIFI.equals(rule.triggerType)
            || AutomationRule.TRIGGER_CHARGING.equals(rule.triggerType)) {
            AutomationScheduler.scheduleConditionJob(this, rule, CONDITION_COOLDOWN_MS);
        }

        return false;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return false;
    }
}
