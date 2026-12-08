package com.termux.app.widget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.widget.RemoteViews;
import android.widget.Toast;

import androidx.annotation.NonNull;

import com.termux.R;
import com.termux.app.TermuxActivity;

/**
 * Built-in Home Screen List Widget displaying scripts from ~/.shortcuts and ~/.shortcuts/tasks.
 */
public class TermuxWidgetProvider extends AppWidgetProvider {

    public static final String ACTION_REFRESH_WIDGET = "com.termux.app.widget.ACTION_REFRESH_WIDGET";

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        for (int appWidgetId : appWidgetIds) {
            updateWidget(context, appWidgetManager, appWidgetId);
        }
        super.onUpdate(context, appWidgetManager, appWidgetIds);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        if (intent != null && ACTION_REFRESH_WIDGET.equals(intent.getAction())) {
            AppWidgetManager awm = AppWidgetManager.getInstance(context);
            if (awm != null) {
                int[] ids = awm.getAppWidgetIds(new ComponentName(context, TermuxWidgetProvider.class));
                if (ids != null && ids.length > 0) {
                    awm.notifyAppWidgetViewDataChanged(ids, R.id.widget_script_list);
                }
            }
            Toast.makeText(context, R.string.widget_refreshed_toast, Toast.LENGTH_SHORT).show();
        }
    }

    public static void updateWidget(@NonNull Context context,
                                    @NonNull AppWidgetManager appWidgetManager,
                                    int appWidgetId) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_list);

        Intent serviceIntent = new Intent(context, TermuxWidgetRemoteViewsService.class);
        serviceIntent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId);
        serviceIntent.setData(Uri.parse(serviceIntent.toUri(Intent.URI_INTENT_SCHEME)));
        views.setRemoteAdapter(R.id.widget_script_list, serviceIntent);
        views.setEmptyView(R.id.widget_script_list, R.id.widget_empty_view);

        // Template PendingIntent for script item clicks (requires MUTABLE on API 31+ for fillInIntent extras)
        Intent itemClickIntent = new Intent(context, WidgetScriptLauncherActivity.class);
        int templateFlags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            templateFlags |= PendingIntent.FLAG_MUTABLE;
        }
        PendingIntent itemTemplate = PendingIntent.getActivity(context, appWidgetId, itemClickIntent, templateFlags);
        views.setPendingIntentTemplate(R.id.widget_script_list, itemTemplate);

        // Refresh button
        Intent refreshIntent = new Intent(context, TermuxWidgetProvider.class);
        refreshIntent.setAction(ACTION_REFRESH_WIDGET);
        int immutableFlags = PendingIntent.FLAG_UPDATE_CURRENT
            | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent refreshPi = PendingIntent.getBroadcast(context, 1001, refreshIntent, immutableFlags);
        views.setOnClickPendingIntent(R.id.widget_refresh_button, refreshPi);

        // Header title & empty view open Dashboard in TermuxActivity
        Intent openDashboard = new Intent(context, TermuxActivity.class);
        openDashboard.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPi = PendingIntent.getActivity(context, 1002, openDashboard, immutableFlags);
        views.setOnClickPendingIntent(R.id.widget_header_title, openPi);
        views.setOnClickPendingIntent(R.id.widget_empty_view, openPi);

        appWidgetManager.updateAppWidget(appWidgetId, views);
        appWidgetManager.notifyAppWidgetViewDataChanged(appWidgetId, R.id.widget_script_list);
    }
}
