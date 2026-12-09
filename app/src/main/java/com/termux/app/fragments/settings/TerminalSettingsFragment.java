package com.termux.app.fragments.settings;

import android.app.AlertDialog;
import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.termux.R;
import com.termux.app.TermuxActivity;
import com.termux.app.TermuxService;
import com.termux.app.automation.AutomationPreferencesFragment;
import com.termux.app.automation.AutomationRepository;
import com.termux.app.floating.FloatingTerminalService;
import com.termux.app.fragments.settings.termux.DebuggingPreferencesFragment;
import com.termux.app.fragments.settings.termux.TerminalIOPreferencesFragment;
import com.termux.app.fragments.settings.termux.TerminalViewPreferencesFragment;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxFloatAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;
import com.termux.shared.termux.settings.preferences.TermuxTaskerAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxWidgetAppSharedPreferences;

import java.util.ArrayList;
import java.util.List;

import io.github.hafefrock.mcpbase.McpBaseRuntime;
import io.github.hafefrock.mcpbase.ui.TerminalSettingOption;
import io.github.hafefrock.mcpbase.ui.TerminalSettingsCallbacks;
import io.github.hafefrock.mcpbase.ui.TerminalSettingsStateHolder;
import io.github.hafefrock.mcpbase.ui.TerminalSettingsUiState;

/**
 * Hosts the Terminal settings Compose screen inside App Settings, organizing
 * Termux-specific options cleanly like Pengaturan MCP.
 */
@Keep
public class TerminalSettingsFragment extends Fragment {

    @Nullable
    private TerminalSettingsStateHolder mStateHolder;
    private boolean mPendingFloatingPermission = false;

    @Nullable
    @Override
    public View onCreateView(
        @NonNull LayoutInflater inflater,
        @Nullable ViewGroup container,
        @Nullable Bundle savedInstanceState
    ) {
        Context context = requireContext();
        TerminalSettingsStateHolder holder = new TerminalSettingsStateHolder(buildUiState(context));
        mStateHolder = holder;

        return McpBaseRuntime.createTerminalSettingsComposeView(
            context,
            holder,
            new TerminalSettingsCallbacks() {
                @Override
                public void onToggleWorkspaceHeader(boolean enabled) {
                    TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context, false);
                    if (prefs != null) {
                        prefs.setShowWorkspaceHeader(enabled);
                        notifyUiNavigationChanged();
                    }
                    refreshState();
                }

                @Override
                public void onToggleFloatingTerminal(boolean enabled) {
                    if (!enabled) {
                        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context, false);
                        if (prefs != null) {
                            prefs.setFloatingTerminalEnabled(false);
                        }
                        FloatingTerminalService.hideOverlay(context);
                        notifyUiNavigationChanged();
                        refreshState();
                        return;
                    }

                    if (!FloatingTerminalService.canDrawOverlays(context)) {
                        new AlertDialog.Builder(context)
                            .setTitle(R.string.floating_permission_title)
                            .setMessage(R.string.floating_permission_message)
                            .setPositiveButton(R.string.floating_permission_open_settings, (d, w) -> {
                                mPendingFloatingPermission = true;
                                FloatingTerminalService.openOverlayPermissionSettings(context);
                            })
                            .setNegativeButton(android.R.string.cancel, null)
                            .show();
                        return;
                    }

                    applyFloatingActivation(context);
                    refreshState();
                }

                @Override
                public void onSelectFloatingMode(@NonNull String modeValue) {
                    TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context, false);
                    if (prefs != null) {
                        prefs.setFloatingTerminalMode(modeValue);
                        if (prefs.isFloatingTerminalEnabled() && FloatingTerminalService.canDrawOverlays(context)) {
                            if (TERMUX_APP.VALUE_FLOATING_MODE_BUBBLE.equals(modeValue)) {
                                FloatingTerminalService.showBubble(context);
                            } else if (TERMUX_APP.VALUE_FLOATING_MODE_MANUAL.equals(modeValue)) {
                                FloatingTerminalService.hideOverlay(context);
                            }
                        }
                        notifyUiNavigationChanged();
                    }
                    refreshState();
                }

                @Override
                public void onSelectFloatingOpacity(@NonNull String opacityValue) {
                    TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context, false);
                    if (prefs != null) {
                        prefs.setFloatingTerminalOpacity(opacityValue);
                        FloatingTerminalService.refreshOverlayConfig(context);
                    }
                    refreshState();
                }

                @Override
                public void onOpenFloatingOverlayPermission() {
                    mPendingFloatingPermission = true;
                    FloatingTerminalService.openOverlayPermissionSettings(context);
                }

                @Override
                public void onSelectWidgetRunTarget(@NonNull String targetValue) {
                    TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context, false);
                    if (prefs != null) {
                        prefs.setWidgetRunTarget(targetValue);
                    }
                    refreshState();
                }

                @Override
                public void onOpenAutomation() {
                    navigateToSubFragment(
                        new AutomationPreferencesFragment(),
                        context.getString(R.string.pref_automation_entry_title)
                    );
                }

                @Override
                public void onOpenTermuxApi() {
                    navigateToSubFragment(
                        new TermuxAPIPreferencesFragment(),
                        context.getString(R.string.pref_builtin_api_entry_title)
                    );
                }

                @Override
                public void onOpenDebugging() {
                    navigateToSubFragment(
                        new DebuggingPreferencesFragment(),
                        context.getString(R.string.termux_debugging_preferences_title)
                    );
                }

                @Override
                public void onOpenTerminalIo() {
                    navigateToSubFragment(
                        new TerminalIOPreferencesFragment(),
                        context.getString(R.string.termux_terminal_io_preferences_title)
                    );
                }

                @Override
                public void onOpenTerminalView() {
                    navigateToSubFragment(
                        new TerminalViewPreferencesFragment(),
                        context.getString(R.string.termux_terminal_view_preferences_title)
                    );
                }

                @Override
                public void onOpenTermuxFloatPlugin() {
                    navigateToSubFragment(
                        new TermuxFloatPreferencesFragment(),
                        context.getString(R.string.termux_float_preferences_title)
                    );
                }

                @Override
                public void onOpenTermuxTaskerPlugin() {
                    navigateToSubFragment(
                        new TermuxTaskerPreferencesFragment(),
                        context.getString(R.string.termux_tasker_preferences_title)
                    );
                }

                @Override
                public void onOpenTermuxWidgetPlugin() {
                    navigateToSubFragment(
                        new TermuxWidgetPreferencesFragment(),
                        context.getString(R.string.termux_widget_preferences_title)
                    );
                }
            }
        );
    }

    @Override
    public void onResume() {
        super.onResume();
        Context context = getContext();
        if (context == null) return;
        if (mPendingFloatingPermission && FloatingTerminalService.canDrawOverlays(context)) {
            mPendingFloatingPermission = false;
            applyFloatingActivation(context);
        } else {
            mPendingFloatingPermission = false;
        }
        refreshState();
    }

    @Override
    public void onDestroyView() {
        mStateHolder = null;
        super.onDestroyView();
    }

    private void refreshState() {
        Context context = getContext();
        TerminalSettingsStateHolder holder = mStateHolder;
        if (context == null || holder == null) return;
        holder.update(buildUiState(context));
    }

    private void applyFloatingActivation(@NonNull Context context) {
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context, false);
        if (prefs == null) return;
        prefs.setFloatingTerminalEnabled(true);
        notifyUiNavigationChanged();
        if (TERMUX_APP.VALUE_FLOATING_MODE_BUBBLE.equals(prefs.getFloatingTerminalMode())) {
            FloatingTerminalService.showBubble(context);
        }
    }

    private void notifyUiNavigationChanged() {
        if (getActivity() instanceof TermuxActivity) {
            ((TermuxActivity) getActivity()).onUiNavigationPreferencesChanged();
        }
    }

    private void navigateToSubFragment(@NonNull Fragment fragment, @NonNull CharSequence title) {
        View view = getView();
        if (view == null || !(view.getParent() instanceof ViewGroup)) return;
        int containerId = ((ViewGroup) view.getParent()).getId();
        if (containerId == View.NO_ID) return;
        getParentFragmentManager().beginTransaction()
            .replace(containerId, fragment)
            .setBreadCrumbTitle(title)
            .addToBackStack(null)
            .commit();
    }

    @NonNull
    private TerminalSettingsUiState buildUiState(@NonNull Context context) {
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(context, false);
        int activeSessions = TermuxService.getActiveSessionsCount();
        boolean showWorkspaceHeader = prefs == null || prefs.shouldShowWorkspaceHeader();
        boolean floatingEnabled = prefs != null && prefs.isFloatingTerminalEnabled();
        boolean floatingOverlayGranted = FloatingTerminalService.canDrawOverlays(context);
        String floatingMode = prefs != null ? prefs.getFloatingTerminalMode() : TERMUX_APP.DEFAULT_VALUE_FLOATING_TERMINAL_MODE;
        String floatingOpacity = prefs != null ? prefs.getFloatingTerminalOpacity() : TERMUX_APP.DEFAULT_VALUE_FLOATING_TERMINAL_OPACITY;
        String widgetTarget = prefs != null ? prefs.getWidgetRunTarget() : TERMUX_APP.DEFAULT_VALUE_WIDGET_RUN_TARGET;

        boolean automationEnabled = prefs != null && prefs.isAutomationEnabled();
        int ruleCount = AutomationRepository.loadRules(context).size();
        String automationSummary = automationEnabled
            ? context.getString(R.string.pref_automation_entry_on_fmt, ruleCount)
            : context.getString(R.string.pref_automation_entry_off);

        boolean builtinApiEnabled = prefs == null || prefs.isBuiltinApiEnabled();
        String builtinApiSummary = builtinApiEnabled
            ? context.getString(R.string.pref_builtin_api_entry_on)
            : context.getString(R.string.pref_builtin_api_entry_off);

        boolean showFloatPlugin = TermuxFloatAppSharedPreferences.build(context, false) != null;
        boolean showTaskerPlugin = TermuxTaskerAppSharedPreferences.build(context, false) != null;
        boolean showWidgetPlugin = TermuxWidgetAppSharedPreferences.build(context, false) != null;

        String statusActive = context.getString(R.string.terminal_settings_status_active);
        String statusInactive = context.getString(R.string.terminal_settings_status_inactive);
        String floatingOverlayStatus = floatingEnabled ? statusActive : statusInactive;

        String overviewTitle = activeSessions > 0
            ? context.getString(R.string.terminal_settings_overview_active_fmt, activeSessions)
            : context.getString(R.string.terminal_settings_overview_idle);
        String overviewSubtitle = context.getString(
            R.string.terminal_settings_overview_subtitle_fmt,
            floatingOverlayStatus,
            ruleCount
        );
        String overviewBadge = activeSessions > 0
            ? context.getString(R.string.terminal_settings_badge_sessions_fmt, activeSessions)
            : context.getString(R.string.terminal_settings_badge_ready);

        return new TerminalSettingsUiState(
            activeSessions,
            showWorkspaceHeader,
            floatingEnabled,
            floatingOverlayGranted,
            floatingMode,
            floatingOpacity,
            widgetTarget,
            automationEnabled,
            automationSummary,
            builtinApiEnabled,
            builtinApiSummary,
            showFloatPlugin,
            showTaskerPlugin,
            showWidgetPlugin,
            buildOptions(context, R.array.pref_floating_mode_values, R.array.pref_floating_mode_entries),
            buildOptions(context, R.array.pref_floating_opacity_values, R.array.pref_floating_opacity_entries),
            buildOptions(context, R.array.pref_widget_target_values, R.array.pref_widget_target_entries),
            overviewTitle,
            overviewSubtitle,
            overviewBadge,
            statusActive,
            statusInactive,
            context.getString(R.string.terminal_settings_status_needs_permission),
            context.getString(R.string.terminal_settings_section_display),
            context.getString(R.string.pref_show_workspace_header_title),
            showWorkspaceHeader
                ? context.getString(R.string.pref_show_workspace_header_on)
                : context.getString(R.string.pref_show_workspace_header_off),
            context.getString(R.string.pref_floating_header),
            context.getString(R.string.pref_floating_enabled_title),
            floatingEnabled
                ? context.getString(R.string.pref_floating_enabled_on)
                : context.getString(R.string.pref_floating_enabled_off),
            context.getString(R.string.pref_floating_mode_title),
            context.getString(R.string.pref_floating_opacity_title),
            context.getString(R.string.terminal_settings_overlay_perm_title),
            floatingOverlayGranted
                ? context.getString(R.string.terminal_settings_overlay_perm_granted)
                : context.getString(R.string.terminal_settings_overlay_perm_missing),
            context.getString(R.string.pref_widget_header),
            context.getString(R.string.pref_widget_target_title),
            context.getString(R.string.terminal_settings_section_automation_api),
            context.getString(R.string.pref_automation_entry_title),
            context.getString(R.string.pref_builtin_api_entry_title),
            context.getString(R.string.terminal_settings_section_core),
            context.getString(R.string.termux_debugging_preferences_title),
            context.getString(R.string.termux_debugging_preferences_summary),
            context.getString(R.string.termux_terminal_io_preferences_title),
            context.getString(R.string.termux_terminal_io_preferences_summary),
            context.getString(R.string.termux_terminal_view_preferences_title),
            context.getString(R.string.termux_terminal_view_preferences_summary),
            context.getString(R.string.terminal_settings_section_plugins),
            context.getString(R.string.termux_float_preferences_title),
            context.getString(R.string.termux_float_preferences_summary),
            context.getString(R.string.termux_tasker_preferences_title),
            context.getString(R.string.termux_tasker_preferences_summary),
            context.getString(R.string.termux_widget_preferences_title),
            context.getString(R.string.termux_widget_preferences_summary)
        );
    }

    @NonNull
    private static List<TerminalSettingOption> buildOptions(
        @NonNull Context context,
        int valuesResId,
        int entriesResId
    ) {
        String[] values = context.getResources().getStringArray(valuesResId);
        String[] entries = context.getResources().getStringArray(entriesResId);
        int count = Math.min(values.length, entries.length);
        List<TerminalSettingOption> options = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            options.add(new TerminalSettingOption(values[i], entries[i]));
        }
        return options;
    }
}
