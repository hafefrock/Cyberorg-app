package com.termux.app.widget;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import java.io.IOException;

/**
 * Dialog helpers for creating, editing, deleting, and pinning ~/.shortcuts widget scripts.
 */
public final class WidgetDialogs {

    public interface OnScriptSavedListener {
        void onSaved(@NonNull WidgetScript script);
    }

    private WidgetDialogs() {
    }

    public static void showCreateOrEditDialog(@NonNull Context context,
                                              @Nullable WidgetScript existing,
                                              @Nullable OnScriptSavedListener listener) {
        float density = context.getResources().getDisplayMetrics().density;
        int padH = Math.round(20 * density);
        int padV = Math.round(8 * density);

        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(padH, padV, padH, 0);

        final EditText nameInput = new EditText(context);
        nameInput.setHint(R.string.widget_dialog_name_hint);
        nameInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        if (existing != null) {
            nameInput.setText(existing.name);
        }
        container.addView(nameInput);

        final CheckBox bgCheckbox = new CheckBox(context);
        bgCheckbox.setText(R.string.widget_dialog_background_task);
        bgCheckbox.setChecked(existing != null && existing.isBackgroundTask);
        bgCheckbox.setPadding(0, Math.round(6 * density), 0, Math.round(6 * density));
        container.addView(bgCheckbox);

        TextView codeLabel = new TextView(context);
        codeLabel.setText(R.string.widget_dialog_code_label);
        codeLabel.setTextSize(12f);
        codeLabel.setPadding(0, Math.round(4 * density), 0, Math.round(4 * density));
        container.addView(codeLabel);

        final EditText codeInput = new EditText(context);
        codeInput.setHint(R.string.widget_dialog_code_hint);
        codeInput.setTypeface(Typeface.MONOSPACE);
        codeInput.setTextSize(13f);
        codeInput.setMinLines(5);
        codeInput.setMaxLines(10);
        codeInput.setGravity(Gravity.TOP | Gravity.START);
        codeInput.setInputType(InputType.TYPE_CLASS_TEXT
            | InputType.TYPE_TEXT_FLAG_MULTI_LINE
            | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        if (existing != null) {
            codeInput.setText(WidgetScriptRepository.readScriptContent(existing.file));
        } else {
            codeInput.setText(WidgetScriptRepository.getDefaultScriptHeader());
            codeInput.setSelection(codeInput.getText().length());
        }
        container.addView(codeInput);

        Button templateBtn = new Button(context);
        templateBtn.setAllCaps(false);
        templateBtn.setText(R.string.widget_dialog_insert_template);
        templateBtn.setOnClickListener(v -> {
            String[] templates = new String[] {
                context.getString(R.string.widget_tpl_quick_note),
                context.getString(R.string.widget_tpl_confirm_notify),
                context.getString(R.string.widget_tpl_radio_menu)
            };
            String header = WidgetScriptRepository.getDefaultScriptHeader();
            new AlertDialog.Builder(context)
                .setTitle(R.string.widget_dialog_insert_template)
                .setItems(templates, (d, which) -> {
                    if (which == 0) {
                        if (TextUtils.isEmpty(nameInput.getText().toString().trim())) {
                            nameInput.setText("quick-note");
                        }
                        codeInput.setText(header
                            + "RES=$(termux-dialog text -t \"Catatan Cepat\" -i \"Tulis catatan...\")\n"
                            + "TEXT=$(echo \"$RES\" | sed -n 's/.*\"text\":\"\\([^\"]*\\)\".*/\\1/p')\n"
                            + "if [ -n \"$TEXT\" ]; then\n"
                            + "  echo \"$(date '+%d/%m %H:%M') - $TEXT\" >> \"$HOME/notes.txt\"\n"
                            + "  termux-toast \"Tersimpan ke ~/notes.txt\"\n"
                            + "fi\n");
                    } else if (which == 1) {
                        if (TextUtils.isEmpty(nameInput.getText().toString().trim())) {
                            nameInput.setText("run-and-notify");
                        }
                        codeInput.setText(header
                            + "RES=$(termux-dialog confirm -t \"Jalankan Tugas?\" -i \"Notifikasi akan muncul saat selesai.\")\n"
                            + "echo \"$RES\" | grep -q '\"yes\"' || exit 0\n"
                            + "termux-toast \"Memulai tugas...\"\n"
                            + "# Tambahkan perintah di bawah ini\n"
                            + "termux-notification -t \"Tugas Widget\" -c \"Berhasil dijalankan!\"\n");
                    } else {
                        if (TextUtils.isEmpty(nameInput.getText().toString().trim())) {
                            nameInput.setText("quick-menu");
                        }
                        codeInput.setText(header
                            + "RES=$(termux-dialog radio -t \"Menu Cepat\" -v \"Cek Penyimpanan,Info Sistem\")\n"
                            + "CHOICE=$(echo \"$RES\" | sed -n 's/.*\"text\":\"\\([^\"]*\\)\".*/\\1/p')\n"
                            + "[ -z \"$CHOICE\" ] && exit 0\n"
                            + "case \"$CHOICE\" in\n"
                            + "  \"Cek Penyimpanan\") termux-notification -t \"Penyimpanan\" -c \"$(df -h \"$HOME\" | tail -n 1)\" ;;\n"
                            + "  *) termux-toast \"$(uname -sm)\" ;;\n"
                            + "esac\n");
                    }
                    codeInput.setSelection(codeInput.getText().length());
                })
                .show();
        });
        container.addView(templateBtn);

        new AlertDialog.Builder(context)
            .setTitle(existing == null ? R.string.widget_dialog_create_title : R.string.widget_dialog_edit_title)
            .setView(container)
            .setPositiveButton(R.string.dashboard_custom_command_save, (d, w) -> {
                String name = nameInput.getText().toString().trim();
                String code = codeInput.getText().toString();
                if (TextUtils.isEmpty(name) || TextUtils.isEmpty(code.trim())) {
                    Toast.makeText(context, R.string.widget_dialog_empty_error, Toast.LENGTH_SHORT).show();
                    return;
                }
                try {
                    WidgetScript saved = WidgetScriptRepository.saveScript(
                        context, existing, name, code, bgCheckbox.isChecked());
                    Toast.makeText(context,
                        context.getString(R.string.widget_saved_toast, saved.name),
                        Toast.LENGTH_SHORT).show();
                    if (listener != null) {
                        listener.onSaved(saved);
                    }
                } catch (IOException e) {
                    Toast.makeText(context, e.getMessage(), Toast.LENGTH_LONG).show();
                }
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    public static void showScriptOptionsDialog(@NonNull Context context,
                                               @NonNull WidgetScript script,
                                               @NonNull Runnable onRefresh) {
        String[] options = new String[] {
            context.getString(R.string.widget_opt_run_workspace),
            context.getString(R.string.widget_opt_run_floating),
            context.getString(R.string.widget_opt_run_background),
            context.getString(R.string.widget_opt_pin_home),
            context.getString(R.string.widget_opt_edit),
            context.getString(R.string.widget_opt_delete)
        };

        new AlertDialog.Builder(context)
            .setTitle(script.name)
            .setItems(options, (dialog, which) -> {
                switch (which) {
                    case 0:
                        WidgetScriptRepository.launchScript(context, script, TERMUX_APP.VALUE_WIDGET_TARGET_WORKSPACE);
                        break;
                    case 1:
                        WidgetScriptRepository.launchScript(context, script, TERMUX_APP.VALUE_WIDGET_TARGET_FLOATING);
                        break;
                    case 2:
                        WidgetScriptRepository.launchScript(context, script, TERMUX_APP.VALUE_WIDGET_TARGET_BACKGROUND);
                        break;
                    case 3:
                        WidgetScriptRepository.pinScriptToHomeScreen(context, script);
                        break;
                    case 4:
                        showCreateOrEditDialog(context, script, s -> onRefresh.run());
                        break;
                    case 5:
                        confirmDeleteScript(context, script, onRefresh);
                        break;
                }
            })
            .show();
    }

    private static void confirmDeleteScript(@NonNull Context context,
                                            @NonNull WidgetScript script,
                                            @NonNull Runnable onRefresh) {
        new AlertDialog.Builder(context)
            .setTitle(R.string.widget_delete_title)
            .setMessage(context.getString(R.string.widget_delete_msg, script.name))
            .setPositiveButton(android.R.string.ok, (d, w) -> {
                WidgetScriptRepository.deleteScript(context, script);
                onRefresh.run();
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    public static void showAddHomeWidgetHelper(@NonNull Context context) {
        if (WidgetScriptRepository.requestPinListWidget(context)) {
            return;
        }
        new AlertDialog.Builder(context)
            .setTitle(R.string.widget_add_homescreen_title)
            .setMessage(R.string.widget_add_homescreen_guide)
            .setPositiveButton(android.R.string.ok, null)
            .show();
    }
}
