package com.termux.shared.termux;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.Build;
import android.os.LocaleList;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import java.util.Locale;

/**
 * Helper to apply the user-selected app language ("id", "en", or "system") synchronously
 * during {@link android.content.ContextWrapper#attachBaseContext(Context)} and onto
 * application resources so the first launch immediately renders in the configured language.
 */
public final class TermuxLocaleUtils {

    private TermuxLocaleUtils() {
    }

    @NonNull
    public static String getSavedLanguage(@NonNull Context context) {
        try {
            SharedPreferences prefs = context.getSharedPreferences(
                TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION,
                Context.MODE_PRIVATE);
            String value = prefs.getString(TERMUX_APP.KEY_APP_LANGUAGE, TERMUX_APP.DEFAULT_VALUE_APP_LANGUAGE);
            return value != null ? value : TERMUX_APP.DEFAULT_VALUE_APP_LANGUAGE;
        } catch (Exception ignored) {
            return TERMUX_APP.DEFAULT_VALUE_APP_LANGUAGE;
        }
    }

    @Nullable
    public static Locale getTargetLocale(@Nullable String language) {
        if (TERMUX_APP.VALUE_APP_LANGUAGE_ENGLISH.equals(language)) {
            return Locale.ENGLISH;
        } else if (TERMUX_APP.VALUE_APP_LANGUAGE_INDONESIAN.equals(language)) {
            return new Locale("in");
        }
        return null;
    }

    @NonNull
    public static Locale getSystemDefaultLocale() {
        Configuration sysConfig = Resources.getSystem().getConfiguration();
        Locale sysLocale = null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            LocaleList locales = sysConfig.getLocales();
            if (!locales.isEmpty()) {
                sysLocale = locales.get(0);
            }
        } else {
            sysLocale = sysConfig.locale;
        }
        return sysLocale != null ? sysLocale : Locale.getDefault();
    }

    @NonNull
    public static Context wrapContext(@NonNull Context base) {
        String language = getSavedLanguage(base);
        Locale targetLocale = getTargetLocale(language);
        if (targetLocale == null) {
            Locale.setDefault(getSystemDefaultLocale());
            return base;
        }

        Locale.setDefault(targetLocale);
        Configuration config = new Configuration(base.getResources().getConfiguration());
        config.setLocale(targetLocale);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            config.setLocales(new LocaleList(targetLocale));
        }
        return base.createConfigurationContext(config);
    }

    @SuppressWarnings("deprecation")
    public static void applyLocaleToResources(@NonNull Context context) {
        String language = getSavedLanguage(context);
        Locale targetLocale = getTargetLocale(language);
        if (targetLocale == null) {
            targetLocale = getSystemDefaultLocale();
        }
        Locale.setDefault(targetLocale);
        Resources res = context.getResources();
        Configuration config = new Configuration(res.getConfiguration());
        config.setLocale(targetLocale);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            config.setLocales(new LocaleList(targetLocale));
        }
        res.updateConfiguration(config, res.getDisplayMetrics());
    }
}
