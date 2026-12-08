package com.termux.app.automation;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.PersistableBundle;

import androidx.annotation.NonNull;

import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.util.Calendar;
import java.util.List;

/**
 * Schedules and cancels JobScheduler jobs and daily AlarmManager triggers for active automation rules.
 */
public final class AutomationScheduler {

    private static final int JOB_ID_BASE = 50000;
    private static final int ALARM_REQ_BASE = 70000;

    private AutomationScheduler() {
    }

    public static void syncAll(@NonNull Context context) {
        Context appCtx = context.getApplicationContext();
        cancelAllJobs(appCtx);
        cancelAllDailyAlarms(appCtx);

        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(appCtx, false);
        if (prefs == null || !prefs.isAutomationEnabled()) {
            return;
        }

        List<AutomationRule> rules = AutomationRepository.loadRules(appCtx);
        for (AutomationRule rule : rules) {
            if (!rule.enabled) continue;
            switch (rule.triggerType) {
                case AutomationRule.TRIGGER_DAILY:
                    scheduleDailyAlarm(appCtx, rule);
                    break;
                case AutomationRule.TRIGGER_INTERVAL:
                    scheduleIntervalJob(appCtx, rule);
                    break;
                case AutomationRule.TRIGGER_WIFI:
                    scheduleConditionJob(appCtx, rule, 2000L);
                    break;
                case AutomationRule.TRIGGER_CHARGING:
                    scheduleConditionJob(appCtx, rule, 2000L);
                    break;
                default:
                    break;
            }
        }
    }

    private static void cancelAllJobs(@NonNull Context context) {
        JobScheduler scheduler = (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (scheduler != null) {
            scheduler.cancelAll();
        }
    }

    private static void cancelAllDailyAlarms(@NonNull Context context) {
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        for (AutomationRule rule : AutomationRepository.loadRules(context)) {
            am.cancel(buildAlarmPendingIntent(context, rule));
        }
    }

    public static void scheduleDailyAlarm(@NonNull Context context, @NonNull AutomationRule rule) {
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;

        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, rule.hour);
        cal.set(Calendar.MINUTE, rule.minute);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        if (cal.getTimeInMillis() <= System.currentTimeMillis() + 5000L) {
            cal.add(Calendar.DAY_OF_YEAR, 1);
        }

        PendingIntent pi = buildAlarmPendingIntent(context, rule);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.getTimeInMillis(), pi);
        } else {
            am.set(AlarmManager.RTC_WAKEUP, cal.getTimeInMillis(), pi);
        }
    }

    private static PendingIntent buildAlarmPendingIntent(@NonNull Context context, @NonNull AutomationRule rule) {
        Intent intent = new Intent(context, AutomationAlarmReceiver.class);
        intent.setAction(AutomationAlarmReceiver.ACTION_RUN_RULE);
        intent.putExtra(AutomationAlarmReceiver.EXTRA_RULE_ID, rule.id);

        int reqCode = ALARM_REQ_BASE + (rule.id.hashCode() & 0x0FFF);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT
            | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0);
        return PendingIntent.getBroadcast(context, reqCode, intent, flags);
    }

    private static void scheduleIntervalJob(@NonNull Context context, @NonNull AutomationRule rule) {
        JobScheduler scheduler = (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (scheduler == null) return;

        PersistableBundle extras = new PersistableBundle();
        extras.putString(AutomationAlarmReceiver.EXTRA_RULE_ID, rule.id);

        int jobId = JOB_ID_BASE + (rule.id.hashCode() & 0x0FFF);
        long intervalMs = Math.max(15L, rule.intervalMinutes) * 60_000L;

        JobInfo info = new JobInfo.Builder(jobId, new ComponentName(context, AutomationJobService.class))
            .setPeriodic(intervalMs)
            .setPersisted(true)
            .setExtras(extras)
            .build();
        scheduler.schedule(info);
    }

    public static void scheduleConditionJob(@NonNull Context context,
                                            @NonNull AutomationRule rule,
                                            long minLatencyMs) {
        JobScheduler scheduler = (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (scheduler == null) return;

        PersistableBundle extras = new PersistableBundle();
        extras.putString(AutomationAlarmReceiver.EXTRA_RULE_ID, rule.id);

        int jobId = JOB_ID_BASE + (rule.id.hashCode() & 0x0FFF);
        JobInfo.Builder builder = new JobInfo.Builder(jobId, new ComponentName(context, AutomationJobService.class))
            .setMinimumLatency(minLatencyMs)
            .setPersisted(true)
            .setExtras(extras);

        if (AutomationRule.TRIGGER_WIFI.equals(rule.triggerType)) {
            builder.setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED);
        } else if (AutomationRule.TRIGGER_CHARGING.equals(rule.triggerType)) {
            builder.setRequiresCharging(true);
        }

        scheduler.schedule(builder.build());
    }
}
