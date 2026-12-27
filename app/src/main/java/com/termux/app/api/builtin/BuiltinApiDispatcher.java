package com.termux.app.api.builtin;

import android.app.ActivityManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import com.termux.R;
import com.termux.shared.logger.Logger;
import com.termux.shared.notification.NotificationUtils;
import com.termux.shared.shell.am.AmSocketServer;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * In-process handler for built-in Termux:API commands (termux-toast, termux-notification,
 * termux-notification-remove, and termux-dialog) dispatched over TermuxAmSocketServer.
 */
public final class BuiltinApiDispatcher implements AmSocketServer.BuiltinCommandHandler {

    private static final String LOG_TAG = "BuiltinApiDispatcher";

    public static final String CHANNEL_DEFAULT_ID = "termux_api_notification_channel";
    public static final String CHANNEL_HIGH_ID = "termux_api_notification_high_channel";
    public static final String CHANNEL_LOW_ID = "termux_api_notification_low_channel";

    private static final AtomicInteger sAutoNotifId = new AtomicInteger(90000);
    private static final AtomicInteger sPendingRequestCode = new AtomicInteger(25000);
    private static final Handler sMainHandler = new Handler(Looper.getMainLooper());

    private static Toast sActiveToast;

    @Override
    public int handle(@NonNull Context context,
                      @NonNull String[] rawArgs,
                      @NonNull StringBuilder stdout,
                      @NonNull StringBuilder stderr) {
        if (rawArgs.length < 2) {
            stderr.append("Usage: termux-am ").append(AmSocketServer.BUILTIN_API_COMMAND_PREFIX)
                .append(" <toast|notification|notification-remove|dialog> <req-file> [reply-file]");
            return 1;
        }

        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context, false);
        if (prefs != null && !prefs.isBuiltinApiEnabled()) {
            stderr.append(context.getString(R.string.api_error_disabled_in_settings));
            return 1;
        }

        String subcommand = rawArgs[1];
        String reqFilePath = rawArgs.length >= 3 ? rawArgs[2] : null;
        String replyFilePath = rawArgs.length >= 4 ? rawArgs[3] : null;

        List<String> cmdArgs = new ArrayList<>();
        String stdinText = null;
        if (!TextUtils.isEmpty(reqFilePath)) {
            if (!isSafeRequestPath(reqFilePath)) {
                stderr.append("Invalid request file path.");
                return 1;
            }
            cmdArgs = readNullSeparatedArgs(new File(reqFilePath));
            stdinText = readOptionalStdinFile(new File(reqFilePath + ".stdin"));
        }

        switch (subcommand) {
            case "toast":
                return handleToast(context, cmdArgs, stdinText, stdout, stderr);
            case "notification":
                return handleNotification(context, cmdArgs, stdinText, stdout, stderr);
            case "notification-remove":
                return handleNotificationRemove(context, cmdArgs, stdout, stderr);
            case "dialog":
                return handleDialog(context, cmdArgs, replyFilePath, stdout, stderr);
            default:
                stderr.append("Unknown built-in API command: ").append(subcommand);
                return 1;
        }
    }

    public static void ensureChannels(@NonNull Context context) {
        NotificationUtils.setupNotificationChannel(
            context, CHANNEL_DEFAULT_ID,
            context.getString(R.string.api_notif_channel_default),
            NotificationManager.IMPORTANCE_DEFAULT);
        NotificationUtils.setupNotificationChannel(
            context, CHANNEL_HIGH_ID,
            context.getString(R.string.api_notif_channel_high),
            NotificationManager.IMPORTANCE_HIGH);
        NotificationUtils.setupNotificationChannel(
            context, CHANNEL_LOW_ID,
            context.getString(R.string.api_notif_channel_low),
            NotificationManager.IMPORTANCE_LOW);
    }

    private int handleToast(@NonNull Context context,
                            @NonNull List<String> args,
                            @Nullable String stdinText,
                            @NonNull StringBuilder stdout,
                            @NonNull StringBuilder stderr) {
        boolean shortDuration = false;
        int gravity = Gravity.BOTTOM;
        boolean customGravity = false;
        Integer bgColor = null;
        Integer textColor = null;
        StringBuilder messageBuilder = new StringBuilder();

        for (int i = 0; i < args.size(); i++) {
            String arg = args.get(i);
            if ("-h".equals(arg) || "--help".equals(arg)) {
                stdout.append("Usage: termux-toast [-h] [-b color] [-c color] [-g pos] [-s] [text]\n")
                    .append("Show text in a transient Android Toast.\n")
                    .append("  -s            Short duration\n")
                    .append("  -g top|middle|bottom  Position on screen\n")
                    .append("  -b color      Background color (API < 30)\n")
                    .append("  -c color      Text color (API < 30)\n");
                return 0;
            } else if ("-s".equals(arg)) {
                shortDuration = true;
            } else if ("-g".equals(arg) && i + 1 < args.size()) {
                String g = args.get(++i).toLowerCase(Locale.ROOT);
                customGravity = true;
                if ("top".equals(g)) gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
                else if ("middle".equals(g) || "center".equals(g)) gravity = Gravity.CENTER;
                else gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            } else if ("-b".equals(arg) && i + 1 < args.size()) {
                bgColor = parseColorSafe(args.get(++i));
            } else if ("-c".equals(arg) && i + 1 < args.size()) {
                textColor = parseColorSafe(args.get(++i));
            } else {
                if (messageBuilder.length() > 0) messageBuilder.append(" ");
                messageBuilder.append(arg);
            }
        }

        String text = messageBuilder.toString().trim();
        if (text.isEmpty() && !TextUtils.isEmpty(stdinText)) {
            text = stdinText.trim();
        }
        if (text.isEmpty()) {
            stderr.append("termux-toast: no text provided");
            return 1;
        }

        showToast(context, text, shortDuration, customGravity ? gravity : null, bgColor, textColor);
        return 0;
    }

    @SuppressWarnings("deprecation")
    public static void showToast(@NonNull Context context,
                                 @NonNull String message,
                                 boolean shortDuration,
                                 @Nullable Integer gravity,
                                 @Nullable Integer bgColor,
                                 @Nullable Integer textColor) {
        final Context appCtx = context.getApplicationContext();
        sMainHandler.post(() -> {
            try {
                if (sActiveToast != null) {
                    sActiveToast.cancel();
                }
                Toast toast = Toast.makeText(appCtx, message, shortDuration ? Toast.LENGTH_SHORT : Toast.LENGTH_LONG);
                if (gravity != null) {
                    toast.setGravity(gravity, 0, gravity == Gravity.CENTER ? 0 : 96);
                }
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R && (bgColor != null || textColor != null)) {
                    View view = toast.getView();
                    if (view != null) {
                        if (bgColor != null && view.getBackground() != null) {
                            view.getBackground().setColorFilter(bgColor, PorterDuff.Mode.SRC_IN);
                        }
                        if (textColor != null) {
                            TextView tv = view.findViewById(android.R.id.message);
                            if (tv != null) tv.setTextColor(textColor);
                        }
                    }
                }
                sActiveToast = toast;
                toast.show();
            } catch (Exception e) {
                Logger.logError(LOG_TAG, "Failed to show toast: " + e.getMessage());
            }
        });
    }

    private int handleNotification(@NonNull Context context,
                                   @NonNull List<String> args,
                                   @Nullable String stdinText,
                                   @NonNull StringBuilder stdout,
                                   @NonNull StringBuilder stderr) {
        ensureChannels(context);

        String title = com.termux.shared.termux.TermuxUtils.APP_DISPLAY_NAME;
        String content = null;
        String idString = null;
        boolean ongoing = false;
        boolean alertOnce = false;
        boolean sound = false;
        long[] vibratePattern = null;
        String priorityStr = "default";
        String actionCmd = null;
        String onDeleteCmd = null;
        String button1 = null, button1Action = null;
        String button2 = null, button2Action = null;
        String button3 = null, button3Action = null;

        for (int i = 0; i < args.size(); i++) {
            String arg = args.get(i);
            String next = (i + 1 < args.size()) ? args.get(i + 1) : null;

            if ("-h".equals(arg) || "--help".equals(arg)) {
                stdout.append("Usage: termux-notification [options]\n")
                    .append("  -t, --title <text>      Notification title\n")
                    .append("  -c, --content <text>    Notification body (or read stdin)\n")
                    .append("  -i, --id <id>           ID for updating/removing notification\n")
                    .append("  --ongoing               Keep notification pinned (ongoing)\n")
                    .append("  --alert-once            Only alert on first display\n")
                    .append("  --priority <level>      min, low, default, high, max\n")
                    .append("  --sound                 Play default notification sound\n")
                    .append("  --vibrate <ms,ms,...>   Vibration pattern in milliseconds\n")
                    .append("  --action <cmd>          Shell command when tapped\n")
                    .append("  --button1 <label>       Action button 1 label\n")
                    .append("  --button1-action <cmd>  Command for button 1\n")
                    .append("  --button2 / --button2-action, --button3 / --button3-action\n")
                    .append("  --on-delete <cmd>       Command when dismissed\n");
                return 0;
            } else if (("-t".equals(arg) || "--title".equals(arg)) && next != null) {
                title = next;
                i++;
            } else if (("-c".equals(arg) || "--content".equals(arg)) && next != null) {
                content = next;
                i++;
            } else if (("-i".equals(arg) || "--id".equals(arg)) && next != null) {
                idString = next;
                i++;
            } else if ("--ongoing".equals(arg)) {
                ongoing = true;
            } else if ("--alert-once".equals(arg)) {
                alertOnce = true;
            } else if ("--sound".equals(arg)) {
                sound = true;
            } else if ("--vibrate".equals(arg) && next != null) {
                vibratePattern = parseVibratePattern(next);
                i++;
            } else if ("--priority".equals(arg) && next != null) {
                priorityStr = next.toLowerCase(Locale.ROOT);
                i++;
            } else if ("--action".equals(arg) && next != null) {
                actionCmd = next;
                i++;
            } else if ("--on-delete".equals(arg) && next != null) {
                onDeleteCmd = next;
                i++;
            } else if ("--button1".equals(arg) && next != null) {
                button1 = next;
                i++;
            } else if ("--button1-action".equals(arg) && next != null) {
                button1Action = next;
                i++;
            } else if ("--button2".equals(arg) && next != null) {
                button2 = next;
                i++;
            } else if ("--button2-action".equals(arg) && next != null) {
                button2Action = next;
                i++;
            } else if ("--button3".equals(arg) && next != null) {
                button3 = next;
                i++;
            } else if ("--button3-action".equals(arg) && next != null) {
                button3Action = next;
                i++;
            }
        }

        if (content == null) {
            content = !TextUtils.isEmpty(stdinText) ? stdinText.trim() : "";
        }

        int notifId = !TextUtils.isEmpty(idString) ? resolveNotificationId(idString) : sAutoNotifId.incrementAndGet();
        String notifTag = !TextUtils.isEmpty(idString) ? resolveNotificationTag(idString) : "termux-api-auto";

        String channelId = CHANNEL_DEFAULT_ID;
        int compatPriority = NotificationCompat.PRIORITY_DEFAULT;
        if ("high".equals(priorityStr) || "max".equals(priorityStr)) {
            channelId = CHANNEL_HIGH_ID;
            compatPriority = "max".equals(priorityStr) ? NotificationCompat.PRIORITY_MAX : NotificationCompat.PRIORITY_HIGH;
        } else if ("low".equals(priorityStr) || "min".equals(priorityStr)) {
            channelId = CHANNEL_LOW_ID;
            compatPriority = "min".equals(priorityStr) ? NotificationCompat.PRIORITY_MIN : NotificationCompat.PRIORITY_LOW;
        }

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_service_notification)
            .setContentTitle(title)
            .setContentText(content)
            .setStyle(new NotificationCompat.BigTextStyle().bigText(content))
            .setPriority(compatPriority)
            .setOngoing(ongoing)
            .setOnlyAlertOnce(alertOnce)
            .setAutoCancel(!ongoing && actionCmd != null);

        int defaults = 0;
        if (sound) defaults |= Notification.DEFAULT_SOUND;
        if (vibratePattern != null) {
            if (vibratePattern.length > 1) {
                builder.setVibrate(vibratePattern);
            } else {
                defaults |= Notification.DEFAULT_VIBRATE;
            }
        }
        if (defaults != 0) builder.setDefaults(defaults);

        if (!TextUtils.isEmpty(actionCmd)) {
            builder.setContentIntent(buildActionPendingIntent(context, actionCmd, notifTag, notifId, !ongoing));
        }
        if (!TextUtils.isEmpty(onDeleteCmd)) {
            builder.setDeleteIntent(buildActionPendingIntent(context, onDeleteCmd, notifTag, notifId, false));
        }

        addButtonIfPresent(context, builder, button1, button1Action, notifTag, notifId);
        addButtonIfPresent(context, builder, button2, button2Action, notifTag, notifId);
        addButtonIfPresent(context, builder, button3, button3Action, notifTag, notifId);

        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) {
            stderr.append("NotificationManager unavailable");
            return 1;
        }
        nm.notify(notifTag, notifId, builder.build());
        return 0;
    }

    private int handleNotificationRemove(@NonNull Context context,
                                         @NonNull List<String> args,
                                         @NonNull StringBuilder stdout,
                                         @NonNull StringBuilder stderr) {
        String idString = null;
        for (int i = 0; i < args.size(); i++) {
            String arg = args.get(i);
            if ("-h".equals(arg) || "--help".equals(arg)) {
                stdout.append("Usage: termux-notification-remove <id>\n");
                return 0;
            } else if ("-i".equals(arg) || "--id".equals(arg)) {
                if (i + 1 < args.size()) idString = args.get(++i);
            } else if (!arg.startsWith("-")) {
                idString = arg;
            }
        }

        if (TextUtils.isEmpty(idString)) {
            stderr.append("termux-notification-remove: missing notification id");
            return 1;
        }

        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            nm.cancel(resolveNotificationTag(idString), resolveNotificationId(idString));
        }
        return 0;
    }

    private int handleDialog(@NonNull Context context,
                             @NonNull List<String> args,
                             @Nullable String replyFilePath,
                             @NonNull StringBuilder stdout,
                             @NonNull StringBuilder stderr) {
        String widget = "text";
        String title = null;
        String hint = null;
        String values = null;
        String dateFormat = null;
        String range = null;
        boolean multiline = false;
        boolean password = false;
        boolean numeric = false;

        for (int i = 0; i < args.size(); i++) {
            String arg = args.get(i);
            String next = (i + 1 < args.size()) ? args.get(i + 1) : null;

            if ("-h".equals(arg) || "--help".equals(arg)) {
                if (replyFilePath != null) {
                    writeImmediateReply(replyFilePath, "{\"code\":-1,\"text\":\"\"}");
                }
                stdout.append("Usage: termux-dialog <widget> [options]\n")
                    .append("Widgets: confirm, text, radio, sheet, spinner, checkbox, date, time, counter\n")
                    .append("  -t <title>    Dialog title\n")
                    .append("  -i <hint>     Hint or confirm message\n")
                    .append("  -v <a,b,c>    Comma-separated choices (radio/sheet/spinner/checkbox)\n")
                    .append("  -m            Multiline text input\n")
                    .append("  -p            Password input\n")
                    .append("  -n            Numeric input\n")
                    .append("  -d <format>   Date format pattern (e.g. yyyy-MM-dd)\n")
                    .append("  -r <min,max,start>  Counter range\n");
                return 0;
            } else if (("-t".equals(arg) || "--title".equals(arg)) && next != null) {
                title = next;
                i++;
            } else if ("-i".equals(arg) && next != null) {
                hint = next;
                i++;
            } else if ("-v".equals(arg) && next != null) {
                values = next;
                i++;
            } else if ("-d".equals(arg) && next != null) {
                dateFormat = next;
                i++;
            } else if ("-r".equals(arg) && next != null) {
                range = next;
                i++;
            } else if ("-m".equals(arg)) {
                multiline = true;
            } else if ("-p".equals(arg)) {
                password = true;
            } else if ("-n".equals(arg)) {
                numeric = true;
            } else if (!arg.startsWith("-")) {
                widget = arg;
            }
        }

        Intent dialogIntent = new Intent(context, ApiDialogActivity.class);
        dialogIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_MULTIPLE_TASK);
        dialogIntent.putExtra(ApiDialogActivity.EXTRA_WIDGET, widget);
        dialogIntent.putExtra(ApiDialogActivity.EXTRA_TITLE, title);
        dialogIntent.putExtra(ApiDialogActivity.EXTRA_HINT, hint);
        dialogIntent.putExtra(ApiDialogActivity.EXTRA_VALUES, values);
        dialogIntent.putExtra(ApiDialogActivity.EXTRA_MULTILINE, multiline);
        dialogIntent.putExtra(ApiDialogActivity.EXTRA_PASSWORD, password);
        dialogIntent.putExtra(ApiDialogActivity.EXTRA_NUMERIC, numeric);
        dialogIntent.putExtra(ApiDialogActivity.EXTRA_DATE_FORMAT, dateFormat);
        dialogIntent.putExtra(ApiDialogActivity.EXTRA_RANGE, range);
        if (!TextUtils.isEmpty(replyFilePath)) {
            dialogIntent.putExtra(ApiDialogActivity.EXTRA_REPLY_FILE, replyFilePath);
        }

        boolean canLaunchDirectly = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
            || Settings.canDrawOverlays(context)
            || isAppInForeground(context);

        if (!canLaunchDirectly) {
            postDialogPromptNotification(context, dialogIntent, title);
        }

        try {
            context.startActivity(dialogIntent);
        } catch (Exception e) {
            Logger.logWarn(LOG_TAG, "Direct dialog start restricted: " + e.getMessage());
            postDialogPromptNotification(context, dialogIntent, title);
        }
        return 0;
    }

    public static void sendTestNotification(@NonNull Context context) {
        ensureChannels(context);
        int notifId = 88991;
        String notifTag = "termux-api-test";
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_HIGH_ID)
            .setSmallIcon(R.drawable.ic_service_notification)
            .setContentTitle(context.getString(R.string.api_test_notif_title))
            .setContentText(context.getString(R.string.api_test_notif_body))
            .setStyle(new NotificationCompat.BigTextStyle().bigText(context.getString(R.string.api_test_notif_body)))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .addAction(0, context.getString(R.string.api_test_notif_btn),
                buildActionPendingIntent(context, "termux-toast \"" + context.getString(R.string.api_test_notif_btn_toast) + "\"",
                    notifTag, notifId, true));

        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            nm.notify(notifTag, notifId, builder.build());
        }
    }

    private void postDialogPromptNotification(@NonNull Context context,
                                              @NonNull Intent dialogIntent,
                                              @Nullable String title) {
        ensureChannels(context);
        int promptId = sAutoNotifId.incrementAndGet();
        dialogIntent.putExtra(ApiDialogActivity.EXTRA_FALLBACK_NOTIF_ID, promptId);

        int flags = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
            ? PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
            : PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent pi = PendingIntent.getActivity(
            context, sPendingRequestCode.incrementAndGet(), dialogIntent, flags);

        String displayTitle = !TextUtils.isEmpty(title) ? title : context.getString(R.string.api_dialog_prompt_title);
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_HIGH_ID)
            .setSmallIcon(R.drawable.ic_service_notification)
            .setContentTitle(displayTitle)
            .setContentText(context.getString(R.string.api_dialog_prompt_body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pi)
            .setAutoCancel(true);

        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            nm.notify(promptId, builder.build());
        }
    }

    private static void addButtonIfPresent(@NonNull Context context,
                                           @NonNull NotificationCompat.Builder builder,
                                           @Nullable String label,
                                           @Nullable String command,
                                           @NonNull String notifTag,
                                           int notifId) {
        if (TextUtils.isEmpty(label)) return;
        String safeCmd = command != null ? command : "";
        builder.addAction(0, label, buildActionPendingIntent(context, safeCmd, notifTag, notifId, false));
    }

    @NonNull
    private static PendingIntent buildActionPendingIntent(@NonNull Context context,
                                                          @NonNull String command,
                                                          @NonNull String notifTag,
                                                          int notifId,
                                                          boolean cancelOnAction) {
        Intent receiverIntent = new Intent(context.getApplicationContext(), ApiNotificationActionReceiver.class);
        receiverIntent.putExtra(ApiNotificationActionReceiver.EXTRA_COMMAND, command);
        receiverIntent.putExtra(ApiNotificationActionReceiver.EXTRA_NOTIFICATION_TAG, notifTag);
        receiverIntent.putExtra(ApiNotificationActionReceiver.EXTRA_NOTIFICATION_ID, notifId);
        receiverIntent.putExtra(ApiNotificationActionReceiver.EXTRA_CANCEL_ON_ACTION, cancelOnAction);

        int flags = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
            ? PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
            : PendingIntent.FLAG_UPDATE_CURRENT;
        return PendingIntent.getBroadcast(
            context.getApplicationContext(),
            sPendingRequestCode.incrementAndGet(),
            receiverIntent,
            flags);
    }

    private static boolean isAppInForeground(@NonNull Context context) {
        ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        if (am == null) return false;
        List<ActivityManager.RunningAppProcessInfo> procs = am.getRunningAppProcesses();
        if (procs == null) return false;
        String pkg = context.getPackageName();
        for (ActivityManager.RunningAppProcessInfo p : procs) {
            if (p.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
                && pkg.equals(p.processName)) {
                return true;
            }
        }
        return false;
    }

    private static int resolveNotificationId(@NonNull String idString) {
        return 10000 + Math.abs(idString.hashCode() % 70000);
    }

    @NonNull
    private static String resolveNotificationTag(@NonNull String idString) {
        return "termux-api:" + idString;
    }

    @Nullable
    private static Integer parseColorSafe(@NonNull String value) {
        try {
            return Color.parseColor(value.trim());
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    @Nullable
    private static long[] parseVibratePattern(@NonNull String raw) {
        String[] parts = raw.split(",");
        List<Long> values = new ArrayList<>();
        values.add(0L);
        for (String p : parts) {
            try {
                long ms = Long.parseLong(p.trim());
                if (ms > 0) values.add(ms);
            } catch (NumberFormatException ignored) {
            }
        }
        if (values.size() <= 1) return new long[] { 0L };
        long[] res = new long[values.size()];
        for (int i = 0; i < values.size(); i++) res[i] = values.get(i);
        return res;
    }

    private static boolean isSafeRequestPath(@NonNull String path) {
        try {
            String canonical = new File(path).getCanonicalPath();
            return canonical.startsWith(TermuxConstants.TERMUX_FILES_DIR_PATH)
                || canonical.startsWith(TermuxConstants.TERMUX_TMP_PREFIX_DIR_PATH)
                || canonical.startsWith("/data/data/")
                || canonical.startsWith("/data/user/");
        } catch (IOException e) {
            return false;
        }
    }

    @NonNull
    private static List<String> readNullSeparatedArgs(@NonNull File file) {
        List<String> list = new ArrayList<>();
        if (!file.isFile() || !file.canRead()) return list;
        byte[] bytes = readAllBytes(file, 256 * 1024);
        if (bytes.length == 0) return list;

        int start = 0;
        for (int i = 0; i < bytes.length; i++) {
            if (bytes[i] == 0) {
                list.add(new String(Arrays.copyOfRange(bytes, start, i), StandardCharsets.UTF_8));
                start = i + 1;
            }
        }
        if (start < bytes.length) {
            list.add(new String(Arrays.copyOfRange(bytes, start, bytes.length), StandardCharsets.UTF_8));
        }
        return list;
    }

    @Nullable
    private static String readOptionalStdinFile(@NonNull File file) {
        if (!file.isFile() || !file.canRead()) return null;
        byte[] bytes = readAllBytes(file, 256 * 1024);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    @NonNull
    private static byte[] readAllBytes(@NonNull File file, int maxBytes) {
        try (FileInputStream fis = new FileInputStream(file);
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int read;
            int total = 0;
            while ((read = fis.read(buf)) != -1 && total < maxBytes) {
                int toWrite = Math.min(read, maxBytes - total);
                bos.write(buf, 0, toWrite);
                total += toWrite;
            }
            return bos.toByteArray();
        } catch (IOException e) {
            return new byte[0];
        }
    }

    private static void writeImmediateReply(@NonNull String replyFilePath, @NonNull String json) {
        try {
            File target = new File(replyFilePath);
            java.io.FileOutputStream fos = new java.io.FileOutputStream(target);
            fos.write((json + "\n").getBytes(StandardCharsets.UTF_8));
            fos.close();
        } catch (IOException ignored) {
        }
    }
}
