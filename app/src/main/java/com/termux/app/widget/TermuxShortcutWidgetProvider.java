package com.termux.app.widget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Build;
import android.text.TextUtils;
import android.widget.RemoteViews;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;

/**
 * Built-in 1x1 Home Screen Shortcut Widget bound to a chosen script from ~/.shortcuts.
 */
public class TermuxShortcutWidgetProvider extends AppWidgetProvider {

    private static final String PREFS_NAME = "termux_widget_shortcuts";
    private static final String KEY_PREFIX = "widget_script_";

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        for (int appWidgetId : appWidgetIds) {
            updateShortcutWidget(context, appWidgetManager, appWidgetId);
        }
    }

    @Override
    public void onDeleted(Context context, int[] appWidgetIds) {
        SharedPreferences.Editor editor = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit();
        for (int appWidgetId : appWidgetIds) {
            editor.remove(KEY_PREFIX + appWidgetId);
        }
        editor.apply();
    }

    public static void saveWidgetScriptPath(@NonNull Context context, int appWidgetId, @NonNull String scriptPath) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PREFIX + appWidgetId, scriptPath)
            .apply();
    }

    @Nullable
    public static String getWidgetScriptPath(@NonNull Context context, int appWidgetId) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PREFIX + appWidgetId, null);
    }

    public static void updateShortcutWidget(@NonNull Context context,
                                            @NonNull AppWidgetManager appWidgetManager,
                                            int appWidgetId) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_shortcut);
        String scriptPath = getWidgetScriptPath(context, appWidgetId);
        WidgetScript script = !TextUtils.isEmpty(scriptPath) ? WidgetScriptRepository.findByPath(scriptPath) : null;

        int immutableFlags = PendingIntent.FLAG_UPDATE_CURRENT
            | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0);

        if (script != null) {
            views.setTextViewText(R.id.widget_shortcut_label, script.name);
            if (script.customIconFile != null && script.customIconFile.isFile()) {
                Bitmap bmp = BitmapFactory.decodeFile(script.customIconFile.getAbsolutePath());
                if (bmp != null) {
                    views.setImageViewBitmap(R.id.widget_shortcut_icon, bmp);
                } else {
                    views.setImageViewResource(R.id.widget_shortcut_icon, R.mipmap.ic_launcher_round);
                }
            } else {
                views.setImageViewResource(R.id.widget_shortcut_icon, R.mipmap.ic_launcher_round);
            }

            Intent launchIntent = new Intent(context, WidgetScriptLauncherActivity.class);
            launchIntent.putExtra(WidgetScriptLauncherActivity.EXTRA_SCRIPT_PATH, script.getPath());
            PendingIntent pi = PendingIntent.getActivity(context, appWidgetId, launchIntent, immutableFlags);
            views.setOnClickPendingIntent(R.id.widget_shortcut_root, pi);
        } else {
            views.setTextViewText(R.id.widget_shortcut_label,
                context.getString(R.string.widget_shortcut_unconfigured));
            views.setImageViewResource(R.id.widget_shortcut_icon, R.drawable.ic_code_script);

            Intent configIntent = new Intent(context, WidgetConfigureActivity.class);
            configIntent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId);
            PendingIntent pi = PendingIntent.getActivity(context, appWidgetId, configIntent, immutableFlags);
            views.setOnClickPendingIntent(R.id.widget_shortcut_root, pi);
        }

        appWidgetManager.updateAppWidget(appWidgetId, views);
    }
}
