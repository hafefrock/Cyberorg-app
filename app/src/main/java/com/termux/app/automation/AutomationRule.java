package com.termux.app.automation;

import androidx.annotation.NonNull;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * Represents a single built-in automation rule configured in Termux Settings.
 */
public final class AutomationRule {

    public static final String TRIGGER_BOOT = "boot";
    public static final String TRIGGER_DAILY = "schedule_daily";
    public static final String TRIGGER_INTERVAL = "interval";
    public static final String TRIGGER_WIFI = "wifi_connected";
    public static final String TRIGGER_CHARGING = "power_connected";

    @NonNull
    public final String id;

    @NonNull
    public final String name;

    @NonNull
    public final String triggerType;

    @NonNull
    public final String command;

    public final int hour;
    public final int minute;
    public final int intervalMinutes;
    public final boolean enabled;

    public AutomationRule(@NonNull String id,
                          @NonNull String name,
                          @NonNull String triggerType,
                          @NonNull String command,
                          int hour,
                          int minute,
                          int intervalMinutes,
                          boolean enabled) {
        this.id = id;
        this.name = name;
        this.triggerType = triggerType;
        this.command = command;
        this.hour = hour;
        this.minute = minute;
        this.intervalMinutes = Math.max(15, intervalMinutes);
        this.enabled = enabled;
    }

    @NonNull
    public AutomationRule withEnabled(boolean newEnabled) {
        return new AutomationRule(id, name, triggerType, command, hour, minute, intervalMinutes, newEnabled);
    }

    @NonNull
    public JSONObject toJson() throws JSONException {
        JSONObject obj = new JSONObject();
        obj.put("id", id);
        obj.put("name", name);
        obj.put("triggerType", triggerType);
        obj.put("command", command);
        obj.put("hour", hour);
        obj.put("minute", minute);
        obj.put("intervalMinutes", intervalMinutes);
        obj.put("enabled", enabled);
        return obj;
    }

    @NonNull
    public static AutomationRule fromJson(@NonNull JSONObject obj) {
        String id = obj.optString("id", String.valueOf(System.currentTimeMillis()));
        String name = obj.optString("name", "Rule");
        String trigger = obj.optString("triggerType", TRIGGER_DAILY);
        String command = obj.optString("command", "");
        int hour = obj.optInt("hour", 2);
        int minute = obj.optInt("minute", 0);
        int interval = obj.optInt("intervalMinutes", 60);
        boolean enabled = obj.optBoolean("enabled", true);
        return new AutomationRule(id, name, trigger, command, hour, minute, interval, enabled);
    }
}
