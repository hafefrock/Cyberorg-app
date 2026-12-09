package com.termux.shared.termux.settings.preferences;

import android.content.Context;
import android.util.TypedValue;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.android.PackageUtils;
import com.termux.shared.settings.preferences.AppSharedPreferences;
import com.termux.shared.settings.preferences.SharedPreferenceUtils;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.logger.Logger;
import com.termux.shared.data.DataUtils;
import com.termux.shared.termux.TermuxUtils;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

public class TermuxAppSharedPreferences extends AppSharedPreferences {

    private int MIN_FONTSIZE;
    private int MAX_FONTSIZE;
    private int DEFAULT_FONTSIZE;

    private static final String LOG_TAG = "TermuxAppSharedPreferences";

    private TermuxAppSharedPreferences(@NonNull Context context) {
        super(context,
            SharedPreferenceUtils.getPrivateSharedPreferences(context,
                TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION),
            SharedPreferenceUtils.getPrivateAndMultiProcessSharedPreferences(context,
                TermuxConstants.TERMUX_DEFAULT_PREFERENCES_FILE_BASENAME_WITHOUT_EXTENSION));

        setFontVariables(context);
    }

    /**
     * Get {@link TermuxAppSharedPreferences}.
     *
     * @param context The {@link Context} to use to get the {@link Context} of the
     *                {@link TermuxConstants#TERMUX_PACKAGE_NAME}.
     * @return Returns the {@link TermuxAppSharedPreferences}. This will {@code null} if an exception is raised.
     */
    @Nullable
    public static TermuxAppSharedPreferences build(@NonNull final Context context) {
        Context termuxPackageContext = PackageUtils.getContextForPackage(context, TermuxConstants.TERMUX_PACKAGE_NAME);
        if (termuxPackageContext == null)
            return null;
        else
            return new TermuxAppSharedPreferences(termuxPackageContext);
    }

    /**
     * Get {@link TermuxAppSharedPreferences}.
     *
     * @param context The {@link Context} to use to get the {@link Context} of the
     *                {@link TermuxConstants#TERMUX_PACKAGE_NAME}.
     * @param exitAppOnError If {@code true} and failed to get package context, then a dialog will
     *                       be shown which when dismissed will exit the app.
     * @return Returns the {@link TermuxAppSharedPreferences}. This will {@code null} if an exception is raised.
     */
    public static TermuxAppSharedPreferences build(@NonNull final Context context, final boolean exitAppOnError) {
        Context termuxPackageContext = TermuxUtils.getContextForPackageOrExitApp(context, TermuxConstants.TERMUX_PACKAGE_NAME, exitAppOnError);
        if (termuxPackageContext == null)
            return null;
        else
            return new TermuxAppSharedPreferences(termuxPackageContext);
    }



    public boolean shouldShowTerminalToolbar() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_SHOW_TERMINAL_TOOLBAR, TERMUX_APP.DEFAULT_VALUE_SHOW_TERMINAL_TOOLBAR);
    }

    public void setShowTerminalToolbar(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_SHOW_TERMINAL_TOOLBAR, value, false);
    }

    public boolean toogleShowTerminalToolbar() {
        boolean currentValue = shouldShowTerminalToolbar();
        setShowTerminalToolbar(!currentValue);
        return !currentValue;
    }



    public boolean isTerminalMarginAdjustmentEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_MARGIN_ADJUSTMENT, TERMUX_APP.DEFAULT_TERMINAL_MARGIN_ADJUSTMENT);
    }

    public void setTerminalMarginAdjustment(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_MARGIN_ADJUSTMENT, value, false);
    }



    public boolean isSoftKeyboardEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_SOFT_KEYBOARD_ENABLED, TERMUX_APP.DEFAULT_VALUE_KEY_SOFT_KEYBOARD_ENABLED);
    }

    public void setSoftKeyboardEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_SOFT_KEYBOARD_ENABLED, value, false);
    }

    public boolean isSoftKeyboardEnabledOnlyIfNoHardware() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_SOFT_KEYBOARD_ENABLED_ONLY_IF_NO_HARDWARE, TERMUX_APP.DEFAULT_VALUE_KEY_SOFT_KEYBOARD_ENABLED_ONLY_IF_NO_HARDWARE);
    }

    public void setSoftKeyboardEnabledOnlyIfNoHardware(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_SOFT_KEYBOARD_ENABLED_ONLY_IF_NO_HARDWARE, value, false);
    }



    public boolean shouldKeepScreenOn() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_KEEP_SCREEN_ON, TERMUX_APP.DEFAULT_VALUE_KEEP_SCREEN_ON);
    }

    public void setKeepScreenOn(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_KEEP_SCREEN_ON, value, false);
    }



    public static int[] getDefaultFontSizes(Context context) {
        float dipInPixels = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 1, context.getResources().getDisplayMetrics());

        int[] sizes = new int[3];

        // This is a bit arbitrary and sub-optimal. We want to give a sensible default for minimum font size
        // to prevent invisible text due to zoom be mistake:
        sizes[1] = (int) (4f * dipInPixels); // min

        // http://www.google.com/design/spec/style/typography.html#typography-line-height
        int defaultFontSize = Math.round(12 * dipInPixels);
        // Make it divisible by 2 since that is the minimal adjustment step:
        if (defaultFontSize % 2 == 1) defaultFontSize--;

        sizes[0] = defaultFontSize; // default

        sizes[2] = 256; // max

        return sizes;
    }

    public void setFontVariables(Context context) {
        int[] sizes = getDefaultFontSizes(context);

        DEFAULT_FONTSIZE = sizes[0];
        MIN_FONTSIZE = sizes[1];
        MAX_FONTSIZE = sizes[2];
    }

    public int getFontSize() {
        int fontSize = SharedPreferenceUtils.getIntStoredAsString(mSharedPreferences, TERMUX_APP.KEY_FONTSIZE, DEFAULT_FONTSIZE);
        return DataUtils.clamp(fontSize, MIN_FONTSIZE, MAX_FONTSIZE);
    }

    public void setFontSize(int value) {
        SharedPreferenceUtils.setIntStoredAsString(mSharedPreferences, TERMUX_APP.KEY_FONTSIZE, value, false);
    }

    public void changeFontSize(boolean increase) {
        int fontSize = getFontSize();

        fontSize += (increase ? 1 : -1) * 2;
        fontSize = Math.max(MIN_FONTSIZE, Math.min(fontSize, MAX_FONTSIZE));

        setFontSize(fontSize);
    }



    public String getCurrentSession() {
        return SharedPreferenceUtils.getString(mSharedPreferences, TERMUX_APP.KEY_CURRENT_SESSION, null, true);
    }

    public void setCurrentSession(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_CURRENT_SESSION, value, false);
    }



    public int getLogLevel() {
        return SharedPreferenceUtils.getInt(mSharedPreferences, TERMUX_APP.KEY_LOG_LEVEL, Logger.DEFAULT_LOG_LEVEL);
    }

    public void setLogLevel(Context context, int logLevel) {
        logLevel = Logger.setLogLevel(context, logLevel);
        SharedPreferenceUtils.setInt(mSharedPreferences, TERMUX_APP.KEY_LOG_LEVEL, logLevel, false);
    }



    public int getLastNotificationId() {
        return SharedPreferenceUtils.getInt(mSharedPreferences, TERMUX_APP.KEY_LAST_NOTIFICATION_ID, TERMUX_APP.DEFAULT_VALUE_KEY_LAST_NOTIFICATION_ID);
    }

    public void setLastNotificationId(int notificationId) {
        SharedPreferenceUtils.setInt(mSharedPreferences, TERMUX_APP.KEY_LAST_NOTIFICATION_ID, notificationId, false);
    }


    public synchronized int getAndIncrementAppShellNumberSinceBoot() {
        // Keep value at MAX_VALUE on integer overflow and not 0, since not first shell
        return SharedPreferenceUtils.getAndIncrementInt(mSharedPreferences, TERMUX_APP.KEY_APP_SHELL_NUMBER_SINCE_BOOT,
            TERMUX_APP.DEFAULT_VALUE_APP_SHELL_NUMBER_SINCE_BOOT, true, Integer.MAX_VALUE);
    }

    public synchronized void resetAppShellNumberSinceBoot() {
        SharedPreferenceUtils.setInt(mSharedPreferences, TERMUX_APP.KEY_APP_SHELL_NUMBER_SINCE_BOOT,
            TERMUX_APP.DEFAULT_VALUE_APP_SHELL_NUMBER_SINCE_BOOT, true);
    }

    public synchronized int getAndIncrementTerminalSessionNumberSinceBoot() {
        // Keep value at MAX_VALUE on integer overflow and not 0, since not first shell
        return SharedPreferenceUtils.getAndIncrementInt(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_SESSION_NUMBER_SINCE_BOOT,
            TERMUX_APP.DEFAULT_VALUE_TERMINAL_SESSION_NUMBER_SINCE_BOOT, true, Integer.MAX_VALUE);
    }

    public synchronized void resetTerminalSessionNumberSinceBoot() {
        SharedPreferenceUtils.setInt(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_SESSION_NUMBER_SINCE_BOOT,
            TERMUX_APP.DEFAULT_VALUE_TERMINAL_SESSION_NUMBER_SINCE_BOOT, true);
    }


    public boolean isTerminalViewKeyLoggingEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_VIEW_KEY_LOGGING_ENABLED, TERMUX_APP.DEFAULT_VALUE_TERMINAL_VIEW_KEY_LOGGING_ENABLED);
    }

    public void setTerminalViewKeyLoggingEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_TERMINAL_VIEW_KEY_LOGGING_ENABLED, value, false);
    }



    public boolean arePluginErrorNotificationsEnabled(boolean readFromFile) {
        if (readFromFile)
            return SharedPreferenceUtils.getBoolean(mMultiProcessSharedPreferences, TERMUX_APP.KEY_PLUGIN_ERROR_NOTIFICATIONS_ENABLED, TERMUX_APP.DEFAULT_VALUE_PLUGIN_ERROR_NOTIFICATIONS_ENABLED);
        else
            return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_PLUGIN_ERROR_NOTIFICATIONS_ENABLED, TERMUX_APP.DEFAULT_VALUE_PLUGIN_ERROR_NOTIFICATIONS_ENABLED);
    }

    public void setPluginErrorNotificationsEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_PLUGIN_ERROR_NOTIFICATIONS_ENABLED, value, false);
    }



    public boolean areCrashReportNotificationsEnabled(boolean readFromFile) {
        if (readFromFile)
            return SharedPreferenceUtils.getBoolean(mMultiProcessSharedPreferences, TERMUX_APP.KEY_CRASH_REPORT_NOTIFICATIONS_ENABLED, TERMUX_APP.DEFAULT_VALUE_CRASH_REPORT_NOTIFICATIONS_ENABLED);
       else
            return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_CRASH_REPORT_NOTIFICATIONS_ENABLED, TERMUX_APP.DEFAULT_VALUE_CRASH_REPORT_NOTIFICATIONS_ENABLED);
    }

    public void setCrashReportNotificationsEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_CRASH_REPORT_NOTIFICATIONS_ENABLED, value, false);
    }



    public String getStartScreen() {
        return SharedPreferenceUtils.getString(mSharedPreferences, TERMUX_APP.KEY_START_SCREEN, TERMUX_APP.DEFAULT_VALUE_START_SCREEN, true);
    }

    public void setStartScreen(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_START_SCREEN, value, false);
    }

    public boolean isAutoHideBottomBarEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_AUTO_HIDE_BOTTOM_BAR, TERMUX_APP.DEFAULT_VALUE_AUTO_HIDE_BOTTOM_BAR);
    }

    public void setAutoHideBottomBarEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_AUTO_HIDE_BOTTOM_BAR, value, false);
    }

    public boolean shouldShowWorkspaceHeader() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_SHOW_WORKSPACE_HEADER, TERMUX_APP.DEFAULT_VALUE_SHOW_WORKSPACE_HEADER);
    }

    public void setShowWorkspaceHeader(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_SHOW_WORKSPACE_HEADER, value, false);
    }

    public String getCustomQuickCommandsJson() {
        return SharedPreferenceUtils.getString(mSharedPreferences, TERMUX_APP.KEY_CUSTOM_QUICK_COMMANDS, "[]", true);
    }

    public void setCustomQuickCommandsJson(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_CUSTOM_QUICK_COMMANDS, value, false);
    }

    public String getAppLanguage() {
        return SharedPreferenceUtils.getString(mSharedPreferences, TERMUX_APP.KEY_APP_LANGUAGE, TERMUX_APP.DEFAULT_VALUE_APP_LANGUAGE, true);
    }

    public void setAppLanguage(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_APP_LANGUAGE, value, true);
    }

    public String getAppTheme() {
        return SharedPreferenceUtils.getString(mSharedPreferences, TERMUX_APP.KEY_APP_THEME, TERMUX_APP.DEFAULT_VALUE_APP_THEME, true);
    }

    public void setAppTheme(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_APP_THEME, value, true);
    }

    public boolean isHardwareScanCompleted() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_HARDWARE_SCAN_COMPLETED, TERMUX_APP.DEFAULT_VALUE_HARDWARE_SCAN_COMPLETED);
    }

    public void setHardwareScanCompleted(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_HARDWARE_SCAN_COMPLETED, value, false);
    }

    public String getDesktopProfile() {
        return SharedPreferenceUtils.getString(mSharedPreferences, TERMUX_APP.KEY_DESKTOP_PROFILE, TERMUX_APP.DEFAULT_VALUE_DESKTOP_PROFILE, true);
    }

    public void setDesktopProfile(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_DESKTOP_PROFILE, value, false);
    }

    public String getDesktopResolution() {
        return SharedPreferenceUtils.getString(mSharedPreferences, TERMUX_APP.KEY_DESKTOP_RESOLUTION, TERMUX_APP.DEFAULT_VALUE_DESKTOP_RESOLUTION, true);
    }

    public void setDesktopResolution(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_DESKTOP_RESOLUTION, value, false);
    }

    public boolean isFloatingTerminalEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_FLOATING_TERMINAL_ENABLED, TERMUX_APP.DEFAULT_VALUE_FLOATING_TERMINAL_ENABLED);
    }

    public void setFloatingTerminalEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_FLOATING_TERMINAL_ENABLED, value, false);
    }

    public String getFloatingTerminalMode() {
        return SharedPreferenceUtils.getString(mSharedPreferences, TERMUX_APP.KEY_FLOATING_TERMINAL_MODE, TERMUX_APP.DEFAULT_VALUE_FLOATING_TERMINAL_MODE, true);
    }

    public void setFloatingTerminalMode(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_FLOATING_TERMINAL_MODE, value, false);
    }

    public String getFloatingTerminalOpacity() {
        return SharedPreferenceUtils.getString(mSharedPreferences, TERMUX_APP.KEY_FLOATING_TERMINAL_OPACITY, TERMUX_APP.DEFAULT_VALUE_FLOATING_TERMINAL_OPACITY, true);
    }

    public void setFloatingTerminalOpacity(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_FLOATING_TERMINAL_OPACITY, value, false);
    }

    public int getFloatingWindowX(int defaultValue) {
        return SharedPreferenceUtils.getInt(mSharedPreferences, TERMUX_APP.KEY_FLOATING_WINDOW_X, defaultValue);
    }

    public int getFloatingWindowY(int defaultValue) {
        return SharedPreferenceUtils.getInt(mSharedPreferences, TERMUX_APP.KEY_FLOATING_WINDOW_Y, defaultValue);
    }

    public int getFloatingWindowWidth(int defaultValue) {
        return SharedPreferenceUtils.getInt(mSharedPreferences, TERMUX_APP.KEY_FLOATING_WINDOW_W, defaultValue);
    }

    public int getFloatingWindowHeight(int defaultValue) {
        return SharedPreferenceUtils.getInt(mSharedPreferences, TERMUX_APP.KEY_FLOATING_WINDOW_H, defaultValue);
    }

    public void setFloatingWindowBounds(int x, int y, int width, int height) {
        SharedPreferenceUtils.setInt(mSharedPreferences, TERMUX_APP.KEY_FLOATING_WINDOW_X, x, false);
        SharedPreferenceUtils.setInt(mSharedPreferences, TERMUX_APP.KEY_FLOATING_WINDOW_Y, y, false);
        SharedPreferenceUtils.setInt(mSharedPreferences, TERMUX_APP.KEY_FLOATING_WINDOW_W, width, false);
        SharedPreferenceUtils.setInt(mSharedPreferences, TERMUX_APP.KEY_FLOATING_WINDOW_H, height, false);
    }

    public String getWidgetRunTarget() {
        return SharedPreferenceUtils.getString(mSharedPreferences, TERMUX_APP.KEY_WIDGET_RUN_TARGET, TERMUX_APP.DEFAULT_VALUE_WIDGET_RUN_TARGET, true);
    }

    public void setWidgetRunTarget(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_WIDGET_RUN_TARGET, value, false);
    }

    public boolean isAutomationEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_AUTOMATION_ENABLED, TERMUX_APP.DEFAULT_VALUE_AUTOMATION_ENABLED);
    }

    public void setAutomationEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_AUTOMATION_ENABLED, value, false);
    }

    public boolean isAutomationRunOnBootEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_AUTOMATION_RUN_ON_BOOT, TERMUX_APP.DEFAULT_VALUE_AUTOMATION_RUN_ON_BOOT);
    }

    public void setAutomationRunOnBootEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_AUTOMATION_RUN_ON_BOOT, value, false);
    }

    public String getAutomationRulesJson() {
        return SharedPreferenceUtils.getString(mSharedPreferences, TERMUX_APP.KEY_AUTOMATION_RULES_JSON, "[]", true);
    }

    public void setAutomationRulesJson(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_AUTOMATION_RULES_JSON, value, false);
    }

    public String getAutomationLastLog() {
        return SharedPreferenceUtils.getString(mSharedPreferences, TERMUX_APP.KEY_AUTOMATION_LAST_LOG, "", true);
    }

    public void setAutomationLastLog(String value) {
        SharedPreferenceUtils.setString(mSharedPreferences, TERMUX_APP.KEY_AUTOMATION_LAST_LOG, value, false);
    }

    public boolean isBuiltinApiEnabled() {
        return SharedPreferenceUtils.getBoolean(mSharedPreferences, TERMUX_APP.KEY_BUILTIN_API_ENABLED, TERMUX_APP.DEFAULT_VALUE_BUILTIN_API_ENABLED);
    }

    public void setBuiltinApiEnabled(boolean value) {
        SharedPreferenceUtils.setBoolean(mSharedPreferences, TERMUX_APP.KEY_BUILTIN_API_ENABLED, value, false);
    }

}
