package com.termux.app.api.builtin;

import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.termux.app.TermuxService;
import com.termux.shared.logger.Logger;
import com.termux.shared.shell.command.ExecutionCommand.Runner;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.TermuxConstants.TERMUX_APP.TERMUX_SERVICE;

import java.io.File;

/**
 * Executes shell commands attached to built-in termux-notification tap, action buttons, or dismissal.
 */
public class ApiNotificationActionReceiver extends BroadcastReceiver {

    private static final String LOG_TAG = "ApiNotificationAction";

    public static final String EXTRA_COMMAND = "com.termux.api.EXTRA_COMMAND";
    public static final String EXTRA_NOTIFICATION_TAG = "com.termux.api.EXTRA_NOTIFICATION_TAG";
    public static final String EXTRA_NOTIFICATION_ID = "com.termux.api.EXTRA_NOTIFICATION_ID";
    public static final String EXTRA_CANCEL_ON_ACTION = "com.termux.api.EXTRA_CANCEL_ON_ACTION";

    @Override
    public void onReceive(@NonNull Context context, Intent intent) {
        if (intent == null) return;

        if (intent.getBooleanExtra(EXTRA_CANCEL_ON_ACTION, false)) {
            int notifId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1);
            String tag = intent.getStringExtra(EXTRA_NOTIFICATION_TAG);
            NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null && notifId >= 0) {
                if (tag != null) {
                    nm.cancel(tag, notifId);
                } else {
                    nm.cancel(notifId);
                }
            }
        }

        String command = intent.getStringExtra(EXTRA_COMMAND);
        if (TextUtils.isEmpty(command)) return;

        File bash = new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, "bash");
        File execBin = bash.exists() ? bash : new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, "sh");
        if (!execBin.exists() || !execBin.canExecute()) {
            Logger.logError(LOG_TAG, "Cannot run notification action: shell binary unavailable");
            return;
        }

        Uri uri = new Uri.Builder()
            .scheme(TERMUX_SERVICE.URI_SCHEME_SERVICE_EXECUTE)
            .path(execBin.getAbsolutePath())
            .build();

        Intent serviceIntent = new Intent(context.getApplicationContext(), TermuxService.class);
        serviceIntent.setAction(TERMUX_SERVICE.ACTION_SERVICE_EXECUTE);
        serviceIntent.setData(uri);
        serviceIntent.putExtra(TERMUX_SERVICE.EXTRA_RUNNER, Runner.APP_SHELL.getName());
        serviceIntent.putExtra(TERMUX_SERVICE.EXTRA_ARGUMENTS, new String[] { "-lc", command });
        serviceIntent.putExtra(TERMUX_SERVICE.EXTRA_WORKDIR, TermuxConstants.TERMUX_HOME_DIR_PATH);
        serviceIntent.putExtra(TERMUX_SERVICE.EXTRA_SHELL_NAME, "Notification Action");
        serviceIntent.putExtra(TERMUX_SERVICE.EXTRA_COMMAND_LABEL, "Notification Action");

        try {
            ContextCompat.startForegroundService(context.getApplicationContext(), serviceIntent);
        } catch (Exception e) {
            Logger.logError(LOG_TAG, "Failed executing notification action: " + e.getMessage());
        }
    }
}
