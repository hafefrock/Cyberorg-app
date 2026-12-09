package com.termux.app.api.builtin;

import android.app.DatePickerDialog;
import android.app.NotificationManager;
import android.app.TimePickerDialog;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.termux.R;
import com.termux.app.theme.TermuxAppThemeUtils;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.TermuxLocaleUtils;
import com.termux.shared.termux.theme.TermuxThemeUtils;
import com.termux.shared.theme.NightMode;
import com.termux.shared.activity.media.AppCompatActivityUtils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * Displays interactive Material/Android dialogs for the built-in termux-dialog command
 * and writes JSON output back to the requesting CLI wrapper (or broadcasts test results).
 */
public class ApiDialogActivity extends AppCompatActivity {

    private static final String LOG_TAG = "ApiDialogActivity";

    public static final String EXTRA_WIDGET = "widget";
    public static final String EXTRA_TITLE = "title";
    public static final String EXTRA_HINT = "hint";
    public static final String EXTRA_VALUES = "values";
    public static final String EXTRA_MULTILINE = "multiline";
    public static final String EXTRA_PASSWORD = "password";
    public static final String EXTRA_NUMERIC = "numeric";
    public static final String EXTRA_DATE_FORMAT = "date_format";
    public static final String EXTRA_RANGE = "range";
    public static final String EXTRA_REPLY_FILE = "reply_file";
    public static final String EXTRA_FALLBACK_NOTIF_ID = "fallback_notif_id";
    public static final String EXTRA_RESULT_JSON = "result_json";

    private String mReplyFilePath;
    private boolean mResultWritten = false;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(TermuxLocaleUtils.wrapContext(newBase));
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        TermuxAppThemeUtils.applyDialogTranslucentTheme(this);
        AppCompatActivityUtils.setNightMode(this, NightMode.getAppNightMode().getName(), true);
        super.onCreate(savedInstanceState);

        Intent intent = getIntent();
        if (intent == null) {
            finish();
            return;
        }

        int fallbackNotifId = intent.getIntExtra(EXTRA_FALLBACK_NOTIF_ID, -1);
        if (fallbackNotifId >= 0) {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(fallbackNotifId);
        }

        mReplyFilePath = intent.getStringExtra(EXTRA_REPLY_FILE);

        String widget = intent.getStringExtra(EXTRA_WIDGET);
        if (TextUtils.isEmpty(widget)) widget = "text";
        String title = intent.getStringExtra(EXTRA_TITLE);
        String hint = intent.getStringExtra(EXTRA_HINT);
        String valuesRaw = intent.getStringExtra(EXTRA_VALUES);

        switch (widget.toLowerCase(Locale.ROOT)) {
            case "confirm":
                showConfirmDialog(title, hint);
                break;
            case "radio":
                showRadioDialog(title, parseValues(valuesRaw));
                break;
            case "sheet":
                showSheetDialog(title, parseValues(valuesRaw));
                break;
            case "spinner":
                showSpinnerDialog(title, parseValues(valuesRaw));
                break;
            case "checkbox":
                showCheckboxDialog(title, parseValues(valuesRaw));
                break;
            case "date":
                showDateDialog(title, intent.getStringExtra(EXTRA_DATE_FORMAT));
                break;
            case "time":
                showTimeDialog(title);
                break;
            case "counter":
                showCounterDialog(title, intent.getStringExtra(EXTRA_RANGE));
                break;
            case "text":
            default:
                boolean multiline = intent.getBooleanExtra(EXTRA_MULTILINE, false);
                boolean password = intent.getBooleanExtra(EXTRA_PASSWORD, false);
                boolean numeric = intent.getBooleanExtra(EXTRA_NUMERIC, false);
                showTextDialog(title, hint, multiline, password, numeric);
                break;
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (!mResultWritten && isFinishing()) {
            writeResultAndFinish(-2, "", null, null);
        }
    }

    @NonNull
    private String[] parseValues(@Nullable String raw) {
        if (TextUtils.isEmpty(raw)) return new String[0];
        String[] parts = raw.split(",");
        List<String> list = new ArrayList<>();
        for (String p : parts) {
            String trimmed = p.trim();
            if (!trimmed.isEmpty()) list.add(trimmed);
        }
        return list.toArray(new String[0]);
    }

    private void showConfirmDialog(@Nullable String title, @Nullable String message) {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle(!TextUtils.isEmpty(title) ? title : getString(R.string.api_dialog_default_confirm_title));
        if (!TextUtils.isEmpty(message)) {
            builder.setMessage(message);
        }
        builder.setPositiveButton(R.string.api_dialog_yes, (d, w) -> writeResultAndFinish(-1, "yes", null, null));
        builder.setNegativeButton(R.string.api_dialog_no, (d, w) -> writeResultAndFinish(-2, "no", null, null));
        builder.setOnCancelListener(d -> writeResultAndFinish(-2, "", null, null));
        builder.show();
    }

    private void showTextDialog(@Nullable String title,
                                @Nullable String hint,
                                boolean multiline,
                                boolean password,
                                boolean numeric) {
        float density = getResources().getDisplayMetrics().density;
        int padH = Math.round(20 * density);
        int padV = Math.round(8 * density);

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(padH, padV, padH, 0);

        final EditText input = new EditText(this);
        if (!TextUtils.isEmpty(hint)) {
            input.setHint(hint);
        }
        int inputType;
        if (numeric) {
            inputType = InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL | InputType.TYPE_NUMBER_FLAG_SIGNED;
        } else {
            inputType = InputType.TYPE_CLASS_TEXT;
        }
        if (multiline && !password) {
            inputType |= InputType.TYPE_TEXT_FLAG_MULTI_LINE;
            input.setMinLines(3);
            input.setMaxLines(8);
            input.setGravity(Gravity.TOP | Gravity.START);
        }
        if (password) {
            inputType |= numeric
                ? InputType.TYPE_NUMBER_VARIATION_PASSWORD
                : InputType.TYPE_TEXT_VARIATION_PASSWORD;
        }
        input.setInputType(inputType);
        container.addView(input);

        new AlertDialog.Builder(this)
            .setTitle(!TextUtils.isEmpty(title) ? title : getString(R.string.api_dialog_default_text_title))
            .setView(container)
            .setPositiveButton(android.R.string.ok, (d, w) ->
                writeResultAndFinish(-1, input.getText() != null ? input.getText().toString() : "", null, null))
            .setNegativeButton(android.R.string.cancel, (d, w) -> writeResultAndFinish(-2, "", null, null))
            .setOnCancelListener(d -> writeResultAndFinish(-2, "", null, null))
            .show();
    }

    private void showRadioDialog(@Nullable String title, @NonNull String[] items) {
        if (items.length == 0) {
            writeResultAndFinish(-2, "", null, null);
            return;
        }
        final int[] selected = new int[] { 0 };
        new AlertDialog.Builder(this)
            .setTitle(!TextUtils.isEmpty(title) ? title : getString(R.string.api_dialog_default_choice_title))
            .setSingleChoiceItems(items, 0, (d, which) -> selected[0] = which)
            .setPositiveButton(android.R.string.ok, (d, w) -> {
                int idx = selected[0];
                writeResultAndFinish(-1, items[idx], idx, null);
            })
            .setNegativeButton(android.R.string.cancel, (d, w) -> writeResultAndFinish(-2, "", null, null))
            .setOnCancelListener(d -> writeResultAndFinish(-2, "", null, null))
            .show();
    }

    private void showSheetDialog(@Nullable String title, @NonNull String[] items) {
        if (items.length == 0) {
            writeResultAndFinish(-2, "", null, null);
            return;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        if (!TextUtils.isEmpty(title)) {
            builder.setTitle(title);
        }
        builder.setItems(items, (d, which) -> writeResultAndFinish(0, items[which], which, null));
        builder.setNegativeButton(android.R.string.cancel, (d, w) -> writeResultAndFinish(-2, "", null, null));
        builder.setOnCancelListener(d -> writeResultAndFinish(-2, "", null, null));
        builder.show();
    }

    private void showSpinnerDialog(@Nullable String title, @NonNull String[] items) {
        if (items.length == 0) {
            writeResultAndFinish(-2, "", null, null);
            return;
        }
        float density = getResources().getDisplayMetrics().density;
        int padH = Math.round(20 * density);
        int padV = Math.round(12 * density);

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(padH, padV, padH, padV);

        Spinner spinner = new Spinner(this);
        spinner.setMinimumHeight(Math.round(48 * density));
        spinner.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, items));
        container.addView(spinner);

        new AlertDialog.Builder(this)
            .setTitle(!TextUtils.isEmpty(title) ? title : getString(R.string.api_dialog_default_choice_title))
            .setView(container)
            .setPositiveButton(android.R.string.ok, (d, w) -> {
                int idx = spinner.getSelectedItemPosition();
                if (idx >= 0 && idx < items.length) {
                    writeResultAndFinish(-1, items[idx], idx, null);
                } else {
                    writeResultAndFinish(-2, "", null, null);
                }
            })
            .setNegativeButton(android.R.string.cancel, (d, w) -> writeResultAndFinish(-2, "", null, null))
            .setOnCancelListener(d -> writeResultAndFinish(-2, "", null, null))
            .show();
    }

    private void showCheckboxDialog(@Nullable String title, @NonNull String[] items) {
        if (items.length == 0) {
            writeResultAndFinish(-2, "", null, new JSONArray());
            return;
        }
        final boolean[] checked = new boolean[items.length];
        new AlertDialog.Builder(this)
            .setTitle(!TextUtils.isEmpty(title) ? title : getString(R.string.api_dialog_default_choice_title))
            .setMultiChoiceItems(items, checked, (d, which, isChecked) -> checked[which] = isChecked)
            .setPositiveButton(android.R.string.ok, (d, w) -> {
                JSONArray valuesArray = new JSONArray();
                List<String> selectedTexts = new ArrayList<>();
                for (int i = 0; i < items.length; i++) {
                    if (checked[i]) {
                        selectedTexts.add(items[i]);
                        JSONObject itemObj = new JSONObject();
                        try {
                            itemObj.put("index", i);
                            itemObj.put("text", items[i]);
                        } catch (JSONException ignored) {
                        }
                        valuesArray.put(itemObj);
                    }
                }
                writeResultAndFinish(-1, selectedTexts.toString(), null, valuesArray);
            })
            .setNegativeButton(android.R.string.cancel, (d, w) -> writeResultAndFinish(-2, "", null, new JSONArray()))
            .setOnCancelListener(d -> writeResultAndFinish(-2, "", null, new JSONArray()))
            .show();
    }

    private void showDateDialog(@Nullable String title, @Nullable String formatPattern) {
        Calendar cal = Calendar.getInstance();
        DatePickerDialog picker = new DatePickerDialog(this, (view, year, month, dayOfMonth) -> {
            Calendar chosen = Calendar.getInstance();
            chosen.set(year, month, dayOfMonth, 0, 0, 0);
            String pattern = !TextUtils.isEmpty(formatPattern) ? formatPattern : "dd-MM-yyyy";
            String formatted;
            try {
                formatted = new SimpleDateFormat(pattern, Locale.getDefault()).format(chosen.getTime());
            } catch (IllegalArgumentException e) {
                formatted = new SimpleDateFormat("dd-MM-yyyy", Locale.getDefault()).format(chosen.getTime());
            }
            writeResultAndFinish(-1, formatted, null, null);
        }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH));

        if (!TextUtils.isEmpty(title)) {
            picker.setTitle(title);
        }
        picker.setOnCancelListener(d -> writeResultAndFinish(-2, "", null, null));
        picker.setOnDismissListener(d -> {
            if (!mResultWritten) writeResultAndFinish(-2, "", null, null);
        });
        picker.show();
    }

    private void showTimeDialog(@Nullable String title) {
        Calendar cal = Calendar.getInstance();
        TimePickerDialog picker = new TimePickerDialog(this, (view, hourOfDay, minute) -> {
            String formatted = String.format(Locale.US, "%02d:%02d", hourOfDay, minute);
            writeResultAndFinish(-1, formatted, null, null);
        }, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), true);

        if (!TextUtils.isEmpty(title)) {
            picker.setTitle(title);
        }
        picker.setOnCancelListener(d -> writeResultAndFinish(-2, "", null, null));
        picker.setOnDismissListener(d -> {
            if (!mResultWritten) writeResultAndFinish(-2, "", null, null);
        });
        picker.show();
    }

    private void showCounterDialog(@Nullable String title, @Nullable String rangeRaw) {
        int min = 0;
        int max = 100;
        int start = 0;
        if (!TextUtils.isEmpty(rangeRaw)) {
            String[] parts = rangeRaw.split(",");
            try {
                if (parts.length >= 2) {
                    min = Integer.parseInt(parts[0].trim());
                    max = Integer.parseInt(parts[1].trim());
                    if (min > max) {
                        int tmp = min;
                        min = max;
                        max = tmp;
                    }
                    start = parts.length >= 3 ? Integer.parseInt(parts[2].trim()) : min;
                    start = Math.max(min, Math.min(max, start));
                }
            } catch (NumberFormatException ignored) {
            }
        }

        final int minVal = min;
        final int maxVal = max;
        final int[] current = new int[] { start };

        float density = getResources().getDisplayMetrics().density;
        int padH = Math.round(20 * density);
        int padV = Math.round(16 * density);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        row.setPadding(padH, padV, padH, padV);

        int btnSize = Math.round(48 * density);
        TextView valueView = new TextView(this);
        valueView.setTextSize(22f);
        valueView.setGravity(Gravity.CENTER);
        valueView.setMinWidth(Math.round(72 * density));
        valueView.setText(String.valueOf(current[0]));

        Button minusBtn = new Button(this);
        minusBtn.setText("−");
        minusBtn.setTextSize(18f);
        minusBtn.setMinimumWidth(btnSize);
        minusBtn.setMinimumHeight(btnSize);
        minusBtn.setOnClickListener(v -> {
            if (current[0] > minVal) {
                current[0]--;
                valueView.setText(String.valueOf(current[0]));
            }
        });

        Button plusBtn = new Button(this);
        plusBtn.setText("+");
        plusBtn.setTextSize(18f);
        plusBtn.setMinimumWidth(btnSize);
        plusBtn.setMinimumHeight(btnSize);
        plusBtn.setOnClickListener(v -> {
            if (current[0] < maxVal) {
                current[0]++;
                valueView.setText(String.valueOf(current[0]));
            }
        });

        row.addView(minusBtn);
        row.addView(valueView);
        row.addView(plusBtn);

        new AlertDialog.Builder(this)
            .setTitle(!TextUtils.isEmpty(title) ? title : getString(R.string.api_dialog_default_counter_title))
            .setView(row)
            .setPositiveButton(android.R.string.ok, (d, w) ->
                writeResultAndFinish(-1, String.valueOf(current[0]), null, null))
            .setNegativeButton(android.R.string.cancel, (d, w) -> writeResultAndFinish(-2, "", null, null))
            .setOnCancelListener(d -> writeResultAndFinish(-2, "", null, null))
            .show();
    }

    private void writeResultAndFinish(int code,
                                      @NonNull String text,
                                      @Nullable Integer index,
                                      @Nullable JSONArray values) {
        if (mResultWritten) return;
        mResultWritten = true;

        JSONObject obj = new JSONObject();
        try {
            obj.put("code", code);
            obj.put("text", text);
            if (index != null) {
                obj.put("index", index);
            }
            if (values != null) {
                obj.put("values", values);
            }
        } catch (JSONException ignored) {
        }
        String json = obj.toString();

        if (!TextUtils.isEmpty(mReplyFilePath)) {
            File target = new File(mReplyFilePath);
            File tmp = new File(mReplyFilePath + ".tmp");
            try (FileOutputStream fos = new FileOutputStream(tmp)) {
                fos.write((json + "\n").getBytes(StandardCharsets.UTF_8));
                fos.flush();
            } catch (Exception e) {
                Logger.logError(LOG_TAG, "Failed writing dialog reply: " + e.getMessage());
            }
            if (tmp.exists()) {
                //noinspection ResultOfMethodCallIgnored
                tmp.renameTo(target);
            }
        } else {
            Intent data = new Intent();
            data.putExtra(EXTRA_RESULT_JSON, json);
            setResult(RESULT_OK, data);
        }

        if (!isFinishing()) {
            finish();
        }
    }
}
