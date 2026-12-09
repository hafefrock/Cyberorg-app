package com.termux.app.theme;

import android.app.Activity;
import android.content.Context;
import android.util.TypedValue;

import androidx.annotation.AttrRes;
import androidx.annotation.ColorRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.termux.R;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

/**
 * Resolves and applies the selected application UI theme (Default, Cyberpunk, or Hacker) while
 * preserving DayNight automatic light/dark adaptation.
 */
public final class TermuxAppThemeUtils {

    private TermuxAppThemeUtils() {
    }

    @NonNull
    public static String getSavedAppTheme(@Nullable Context context) {
        if (context == null) return TERMUX_APP.DEFAULT_VALUE_APP_THEME;
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context, false);
        if (prefs == null) return TERMUX_APP.DEFAULT_VALUE_APP_THEME;
        String theme = prefs.getAppTheme();
        if (TERMUX_APP.VALUE_APP_THEME_CYBERPUNK.equals(theme)) {
            return TERMUX_APP.VALUE_APP_THEME_CYBERPUNK;
        }
        if (TERMUX_APP.VALUE_APP_THEME_HACKER.equals(theme)) {
            return TERMUX_APP.VALUE_APP_THEME_HACKER;
        }
        return TERMUX_APP.VALUE_APP_THEME_DEFAULT;
    }

    public static void applyTermuxActivityTheme(@NonNull Activity activity) {
        switch (getSavedAppTheme(activity)) {
            case TERMUX_APP.VALUE_APP_THEME_CYBERPUNK:
                activity.setTheme(R.style.Theme_TermuxActivity_Cyberpunk_DayNight_NoActionBar);
                break;
            case TERMUX_APP.VALUE_APP_THEME_HACKER:
                activity.setTheme(R.style.Theme_TermuxActivity_Hacker_DayNight_NoActionBar);
                break;
            default:
                activity.setTheme(R.style.Theme_TermuxActivity_DayNight_NoActionBar);
                break;
        }
    }

    public static void applyNoActionBarTheme(@NonNull Activity activity) {
        switch (getSavedAppTheme(activity)) {
            case TERMUX_APP.VALUE_APP_THEME_CYBERPUNK:
                activity.setTheme(R.style.Theme_TermuxApp_Cyberpunk_DayNight_NoActionBar);
                break;
            case TERMUX_APP.VALUE_APP_THEME_HACKER:
                activity.setTheme(R.style.Theme_TermuxApp_Hacker_DayNight_NoActionBar);
                break;
            default:
                activity.setTheme(R.style.Theme_TermuxApp_DayNight_NoActionBar);
                break;
        }
    }

    public static void applyDarkActionBarTheme(@NonNull Activity activity) {
        switch (getSavedAppTheme(activity)) {
            case TERMUX_APP.VALUE_APP_THEME_CYBERPUNK:
                activity.setTheme(R.style.Theme_TermuxApp_Cyberpunk_DayNight_DarkActionBar);
                break;
            case TERMUX_APP.VALUE_APP_THEME_HACKER:
                activity.setTheme(R.style.Theme_TermuxApp_Hacker_DayNight_DarkActionBar);
                break;
            default:
                activity.setTheme(R.style.Theme_TermuxApp_DayNight_DarkActionBar);
                break;
        }
    }

    public static void applyDialogTranslucentTheme(@NonNull Activity activity) {
        switch (getSavedAppTheme(activity)) {
            case TERMUX_APP.VALUE_APP_THEME_CYBERPUNK:
                activity.setTheme(R.style.Theme_TermuxApiDialog_Cyberpunk_Translucent);
                break;
            case TERMUX_APP.VALUE_APP_THEME_HACKER:
                activity.setTheme(R.style.Theme_TermuxApiDialog_Hacker_Translucent);
                break;
            default:
                activity.setTheme(R.style.Theme_TermuxApiDialog_Translucent);
                break;
        }
    }

    public static int getThemeColor(@NonNull Context context, @AttrRes int attrResId, @ColorRes int fallbackColorResId) {
        TypedValue typedValue = new TypedValue();
        if (context.getTheme().resolveAttribute(attrResId, typedValue, true)) {
            if (typedValue.resourceId != 0) {
                return ContextCompat.getColor(context, typedValue.resourceId);
            }
            return typedValue.data;
        }
        return ContextCompat.getColor(context, fallbackColorResId);
    }
}
