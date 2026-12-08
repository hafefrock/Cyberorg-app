package com.termux.app.automation;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import androidx.annotation.NonNull;

import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

/**
 * Receives daily AlarmManager triggers for automation rules and schedules the next day's run.
 */
public class AutomationAlarmReceiver extends BroadcastReceiver {

    public static final String ACTION_RUN_RULE = "com.termux.app.automation.ACTION_RUN_RULE";
    public static final String EXTRA_RULE_ID = "rule_id";

    @Override
    public void onReceive(@NonNull Context context, Intent intent) {
        if (intent == null || !ACTION_RUN_RULE.equals(intent.getAction())) return;

        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context, false);
        if (prefs == null || !prefs.isAutomationEnabled()) return;

        String ruleId = intent.getStringExtra(EXTRA_RULE_ID);
        AutomationRule rule = AutomationRepository.findRuleById(context, ruleId);
        if (rule == null || !rule.enabled) return;

        AutomationRepository.executeRule(context, rule);

        if (AutomationRule.TRIGGER_DAILY.equals(rule.triggerType)) {
            AutomationScheduler.scheduleDailyAlarm(context, rule);
        }
    }
}
