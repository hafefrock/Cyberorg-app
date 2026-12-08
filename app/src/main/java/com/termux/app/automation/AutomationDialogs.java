package com.termux.app.automation;

import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.widget.WidgetScript;
import com.termux.app.widget.WidgetScriptRepository;

import java.util.List;
import java.util.Locale;

/**
 * Dialog helpers for creating, editing, testing, and managing built-in Automation rules in Settings.
 */
public final class AutomationDialogs {

    private static final String[] TRIGGER_TYPES = new String[] {
        AutomationRule.TRIGGER_DAILY,
        AutomationRule.TRIGGER_INTERVAL,
        AutomationRule.TRIGGER_WIFI,
        AutomationRule.TRIGGER_CHARGING,
        AutomationRule.TRIGGER_BOOT
    };

    private static final int[] INTERVAL_MINUTES = new int[] { 15, 30, 60, 180, 360, 720, 1440 };

    private AutomationDialogs() {
    }

    @NonNull
    public static String getTriggerLabel(@NonNull Context context, @NonNull String triggerType) {
        switch (triggerType) {
            case AutomationRule.TRIGGER_DAILY:
                return context.getString(R.string.automation_trigger_daily);
            case AutomationRule.TRIGGER_INTERVAL:
                return context.getString(R.string.automation_trigger_interval);
            case AutomationRule.TRIGGER_WIFI:
                return context.getString(R.string.automation_trigger_wifi);
            case AutomationRule.TRIGGER_CHARGING:
                return context.getString(R.string.automation_trigger_charging);
            case AutomationRule.TRIGGER_BOOT:
                return context.getString(R.string.automation_trigger_boot);
            default:
                return triggerType;
        }
    }

    @NonNull
    public static String formatRuleSummary(@NonNull Context context, @NonNull AutomationRule rule) {
        String triggerDesc;
        switch (rule.triggerType) {
            case AutomationRule.TRIGGER_DAILY:
                triggerDesc = String.format(Locale.getDefault(), "%s (%02d:%02d)",
                    getTriggerLabel(context, rule.triggerType), rule.hour, rule.minute);
                break;
            case AutomationRule.TRIGGER_INTERVAL:
                triggerDesc = getTriggerLabel(context, rule.triggerType) + " (" + formatInterval(context, rule.intervalMinutes) + ")";
                break;
            default:
                triggerDesc = getTriggerLabel(context, rule.triggerType);
                break;
        }
        String status = rule.enabled
            ? context.getString(R.string.automation_rule_active)
            : context.getString(R.string.automation_rule_paused);
        return "[" + status + "] " + triggerDesc + "\n" + rule.command;
    }

    @NonNull
    private static String formatInterval(@NonNull Context context, int minutes) {
        if (minutes >= 60 && minutes % 60 == 0) {
            return context.getString(R.string.automation_interval_hours_fmt, minutes / 60);
        }
        return context.getString(R.string.automation_interval_mins_fmt, minutes);
    }

    public static void showCreateOrEditRuleDialog(@NonNull Context context,
                                                  @Nullable AutomationRule existing,
                                                  @NonNull Runnable onSaved) {
        float density = context.getResources().getDisplayMetrics().density;
        int padH = Math.round(20 * density);
        int padV = Math.round(10 * density);

        ScrollView scroll = new ScrollView(context);
        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(padH, padV, padH, 0);
        scroll.addView(container);

        final EditText nameInput = new EditText(context);
        nameInput.setHint(R.string.automation_rule_name_hint);
        if (existing != null) nameInput.setText(existing.name);
        container.addView(nameInput);

        TextView triggerLabel = new TextView(context);
        triggerLabel.setText(R.string.automation_rule_trigger_label);
        triggerLabel.setTextSize(12f);
        triggerLabel.setPadding(0, Math.round(8 * density), 0, Math.round(4 * density));
        container.addView(triggerLabel);

        String[] triggerLabels = new String[TRIGGER_TYPES.length];
        int initialTriggerIdx = 0;
        for (int i = 0; i < TRIGGER_TYPES.length; i++) {
            triggerLabels[i] = getTriggerLabel(context, TRIGGER_TYPES[i]);
            if (existing != null && TRIGGER_TYPES[i].equals(existing.triggerType)) {
                initialTriggerIdx = i;
            }
        }

        final Spinner triggerSpinner = new Spinner(context);
        triggerSpinner.setAdapter(new ArrayAdapter<>(context, android.R.layout.simple_spinner_dropdown_item, triggerLabels));
        triggerSpinner.setSelection(initialTriggerIdx);
        container.addView(triggerSpinner);

        final int[] selectedHour = new int[] { existing != null ? existing.hour : 2 };
        final int[] selectedMinute = new int[] { existing != null ? existing.minute : 0 };

        final Button timePickerButton = new Button(context);
        timePickerButton.setAllCaps(false);
        timePickerButton.setText(context.getString(R.string.automation_time_fmt, selectedHour[0], selectedMinute[0]));
        timePickerButton.setOnClickListener(v -> new TimePickerDialog(
            context,
            (view, hourOfDay, minute) -> {
                selectedHour[0] = hourOfDay;
                selectedMinute[0] = minute;
                timePickerButton.setText(context.getString(R.string.automation_time_fmt, hourOfDay, minute));
            },
            selectedHour[0],
            selectedMinute[0],
            true
        ).show());
        container.addView(timePickerButton);

        final Spinner intervalSpinner = new Spinner(context);
        String[] intervalLabels = new String[INTERVAL_MINUTES.length];
        int initialIntervalIdx = 2; // 60m
        for (int i = 0; i < INTERVAL_MINUTES.length; i++) {
            intervalLabels[i] = formatInterval(context, INTERVAL_MINUTES[i]);
            if (existing != null && INTERVAL_MINUTES[i] == existing.intervalMinutes) {
                initialIntervalIdx = i;
            }
        }
        intervalSpinner.setAdapter(new ArrayAdapter<>(context, android.R.layout.simple_spinner_dropdown_item, intervalLabels));
        intervalSpinner.setSelection(initialIntervalIdx);
        container.addView(intervalSpinner);

        Runnable updateTriggerExtrasVisibility = () -> {
            String selectedType = TRIGGER_TYPES[triggerSpinner.getSelectedItemPosition()];
            timePickerButton.setVisibility(AutomationRule.TRIGGER_DAILY.equals(selectedType) ? View.VISIBLE : View.GONE);
            intervalSpinner.setVisibility(AutomationRule.TRIGGER_INTERVAL.equals(selectedType) ? View.VISIBLE : View.GONE);
        };
        updateTriggerExtrasVisibility.run();
        triggerSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                updateTriggerExtrasVisibility.run();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        TextView cmdLabel = new TextView(context);
        cmdLabel.setText(R.string.automation_rule_command_label);
        cmdLabel.setTextSize(12f);
        cmdLabel.setPadding(0, Math.round(10 * density), 0, Math.round(4 * density));
        container.addView(cmdLabel);

        final EditText cmdInput = new EditText(context);
        cmdInput.setHint(R.string.automation_rule_command_hint);
        cmdInput.setTypeface(Typeface.MONOSPACE);
        cmdInput.setTextSize(13f);
        cmdInput.setMinLines(2);
        cmdInput.setMaxLines(5);
        cmdInput.setGravity(Gravity.TOP | Gravity.START);
        cmdInput.setInputType(InputType.TYPE_CLASS_TEXT
            | InputType.TYPE_TEXT_FLAG_MULTI_LINE
            | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        if (existing != null) cmdInput.setText(existing.command);
        container.addView(cmdInput);

        final List<WidgetScript> widgetScripts = WidgetScriptRepository.discoverScripts();
        if (!widgetScripts.isEmpty()) {
            Button pickScriptBtn = new Button(context);
            pickScriptBtn.setAllCaps(false);
            pickScriptBtn.setText(R.string.automation_pick_widget_script);
            pickScriptBtn.setOnClickListener(v -> {
                String[] scriptNames = new String[widgetScripts.size()];
                for (int i = 0; i < widgetScripts.size(); i++) {
                    scriptNames[i] = widgetScripts.get(i).name;
                }
                new AlertDialog.Builder(context)
                    .setTitle(R.string.automation_pick_widget_script)
                    .setItems(scriptNames, (d, which) -> {
                        WidgetScript ws = widgetScripts.get(which);
                        if (TextUtils.isEmpty(nameInput.getText().toString().trim())) {
                            nameInput.setText(ws.name);
                        }
                        cmdInput.setText("\"" + ws.getPath() + "\"");
                    })
                    .show();
            });
            container.addView(pickScriptBtn);
        }

        Button apiFeedbackBtn = new Button(context);
        apiFeedbackBtn.setAllCaps(false);
        apiFeedbackBtn.setText(R.string.automation_insert_api_feedback);
        apiFeedbackBtn.setOnClickListener(v -> {
            String[] choices = new String[] {
                context.getString(R.string.automation_api_opt_notify_done),
                context.getString(R.string.automation_api_opt_toast_done),
                context.getString(R.string.automation_api_opt_notify_only)
            };
            new AlertDialog.Builder(context)
                .setTitle(R.string.automation_insert_api_feedback)
                .setItems(choices, (d, which) -> {
                    String current = cmdInput.getText().toString().trim();
                    String ruleTitle = nameInput.getText().toString().trim();
                    if (ruleTitle.isEmpty()) ruleTitle = context.getString(R.string.automation_default_notif_title);
                    if (which == 0) {
                        String suffix = "termux-notification -t \"" + ruleTitle + "\" -c \"" + context.getString(R.string.automation_api_sample_done) + "\"";
                        cmdInput.setText(current.isEmpty() ? suffix : current + " && " + suffix);
                    } else if (which == 1) {
                        String suffix = "termux-toast \"" + ruleTitle + ": " + context.getString(R.string.automation_api_sample_done) + "\"";
                        cmdInput.setText(current.isEmpty() ? suffix : current + " && " + suffix);
                    } else {
                        if (TextUtils.isEmpty(nameInput.getText().toString().trim())) {
                            nameInput.setText(context.getString(R.string.automation_api_sample_reminder_name));
                        }
                        cmdInput.setText("termux-notification -t \"" + context.getString(R.string.automation_api_sample_reminder_name)
                            + "\" -c \"" + context.getString(R.string.automation_api_sample_reminder_body) + "\"");
                    }
                    cmdInput.setSelection(cmdInput.getText().length());
                })
                .show();
        });
        container.addView(apiFeedbackBtn);

        final CheckBox enabledBox = new CheckBox(context);
        enabledBox.setText(R.string.automation_rule_enable_switch);
        enabledBox.setChecked(existing == null || existing.enabled);
        container.addView(enabledBox);

        new AlertDialog.Builder(context)
            .setTitle(existing == null ? R.string.automation_add_rule_title : R.string.automation_edit_rule_title)
            .setView(scroll)
            .setPositiveButton(R.string.dashboard_custom_command_save, (d, w) -> {
                String name = nameInput.getText().toString().trim();
                String cmd = cmdInput.getText().toString().trim();
                if (name.isEmpty() || cmd.isEmpty()) {
                    Toast.makeText(context, R.string.automation_rule_empty_error, Toast.LENGTH_SHORT).show();
                    return;
                }
                String trigger = TRIGGER_TYPES[triggerSpinner.getSelectedItemPosition()];
                int interval = INTERVAL_MINUTES[intervalSpinner.getSelectedItemPosition()];
                String id = existing != null ? existing.id : ("rule_" + System.currentTimeMillis());

                AutomationRule rule = new AutomationRule(
                    id, name, trigger, cmd, selectedHour[0], selectedMinute[0], interval, enabledBox.isChecked());
                AutomationRepository.upsertRule(context, rule);
                Toast.makeText(context, R.string.automation_rule_saved_toast, Toast.LENGTH_SHORT).show();
                onSaved.run();
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    public static void showRuleOptionsDialog(@NonNull Context context,
                                             @NonNull AutomationRule rule,
                                             @NonNull Runnable onRefresh) {
        String toggleLabel = context.getString(
            rule.enabled ? R.string.automation_opt_disable : R.string.automation_opt_enable);
        String[] options = new String[] {
            context.getString(R.string.automation_opt_run_now),
            toggleLabel,
            context.getString(R.string.automation_opt_edit),
            context.getString(R.string.automation_opt_delete)
        };

        new AlertDialog.Builder(context)
            .setTitle(rule.name)
            .setItems(options, (dialog, which) -> {
                switch (which) {
                    case 0:
                        AutomationRepository.executeRule(context, rule);
                        Toast.makeText(context,
                            context.getString(R.string.automation_running_now_toast, rule.name),
                            Toast.LENGTH_SHORT).show();
                        onRefresh.run();
                        break;
                    case 1:
                        AutomationRepository.upsertRule(context, rule.withEnabled(!rule.enabled));
                        onRefresh.run();
                        break;
                    case 2:
                        showCreateOrEditRuleDialog(context, rule, onRefresh);
                        break;
                    case 3:
                        new AlertDialog.Builder(context)
                            .setTitle(R.string.automation_delete_title)
                            .setMessage(context.getString(R.string.automation_delete_msg, rule.name))
                            .setPositiveButton(android.R.string.ok, (d, w) -> {
                                AutomationRepository.deleteRule(context, rule.id);
                                onRefresh.run();
                            })
                            .setNegativeButton(android.R.string.cancel, null)
                            .show();
                        break;
                }
            })
            .show();
    }
}
