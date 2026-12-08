package com.termux.app.desktop;

import android.app.AlertDialog;
import android.content.Context;

import androidx.annotation.NonNull;

import com.termux.R;
import com.termux.app.TermuxActivity;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

/**
 * Dialog helpers for presenting hardware scan results, desktop performance profiles,
 * and virtual resolution selection on the Dashboard.
 */
public final class DesktopDialogs {

    private DesktopDialogs() {
    }

    @NonNull
    public static String getProfileDisplayName(@NonNull Context context, @NonNull DesktopProfile profile) {
        switch (profile) {
            case LITE:
                return context.getString(R.string.desktop_profile_lite_name);
            case PERFORMANCE:
                return context.getString(R.string.desktop_profile_performance_name);
            case BALANCED:
            default:
                return context.getString(R.string.desktop_profile_balanced_name);
        }
    }

    @NonNull
    public static String getProfileReason(@NonNull Context context, @NonNull DesktopProfile profile) {
        switch (profile) {
            case LITE:
                return context.getString(R.string.desktop_profile_lite_reason);
            case PERFORMANCE:
                return context.getString(R.string.desktop_profile_performance_reason);
            case BALANCED:
            default:
                return context.getString(R.string.desktop_profile_balanced_reason);
        }
    }

    public static void showHardwareScanResultDialog(@NonNull TermuxActivity activity,
                                                    @NonNull DeviceHardwareScanner.HardwareReport report,
                                                    boolean isFirstAutoScan,
                                                    @NonNull Runnable onApplied,
                                                    @NonNull Runnable onInstallRequested) {
        if (activity.isFinishing() || activity.isDestroyed()) return;

        DesktopProfile rec = report.recommendedProfile;
        String profileName = getProfileDisplayName(activity, rec);
        String reason = getProfileReason(activity, rec);

        String cpuFreqText = report.maxCpuMhz > 0 ? " (" + report.maxCpuMhz + " MHz)" : "";
        String message = activity.getString(
            R.string.desktop_scan_result_message_fmt,
            report.deviceName,
            report.primaryAbi,
            report.formatTotalRam(),
            report.cpuCores,
            cpuFreqText,
            report.formatFreeStorage(activity),
            profileName,
            rec.environmentName,
            rec.defaultResolution,
            reason
        );

        AlertDialog.Builder builder = new AlertDialog.Builder(activity)
            .setTitle(isFirstAutoScan ? R.string.desktop_scan_auto_title : R.string.desktop_scan_manual_title)
            .setMessage(message)
            .setNeutralButton(R.string.desktop_scan_change_profile, (d, w) ->
                showProfilePickerDialog(activity, report, onApplied))
            .setNegativeButton(isFirstAutoScan ? R.string.desktop_scan_later : android.R.string.ok,
                (d, w) -> onApplied.run());

        boolean installed = TermuxDesktopManager.isVncInstalled()
            && TermuxDesktopManager.isProfileEnvironmentInstalled(rec);
        if (!installed) {
            builder.setPositiveButton(R.string.desktop_scan_install_now, (d, w) -> {
                applyRecommended(activity, rec);
                onApplied.run();
                onInstallRequested.run();
            });
        } else {
            builder.setPositiveButton(R.string.desktop_scan_apply_recommended, (d, w) -> {
                applyRecommended(activity, rec);
                onApplied.run();
            });
        }

        builder.show();
    }

    public static void showProfilePickerDialog(@NonNull TermuxActivity activity,
                                               @NonNull DeviceHardwareScanner.HardwareReport report,
                                               @NonNull Runnable onChanged) {
        TermuxAppSharedPreferences prefs = activity.getPreferences();
        if (prefs == null) return;

        DesktopProfile current = DesktopProfile.fromId(prefs.getDesktopProfile());
        final DesktopProfile[] profiles = new DesktopProfile[]{
            DesktopProfile.LITE,
            DesktopProfile.BALANCED,
            DesktopProfile.PERFORMANCE
        };

        String[] labels = new String[]{
            getProfileLabelWithRec(activity, DesktopProfile.LITE, report.recommendedProfile),
            getProfileLabelWithRec(activity, DesktopProfile.BALANCED, report.recommendedProfile),
            getProfileLabelWithRec(activity, DesktopProfile.PERFORMANCE, report.recommendedProfile)
        };

        int checked = 1;
        for (int i = 0; i < profiles.length; i++) {
            if (profiles[i] == current) {
                checked = i;
                break;
            }
        }

        new AlertDialog.Builder(activity)
            .setTitle(R.string.desktop_profile_picker_title)
            .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                prefs.setDesktopProfile(profiles[which].id);
                prefs.setHardwareScanCompleted(true);
                dialog.dismiss();
                onChanged.run();
            })
            .setNeutralButton(R.string.desktop_resolution_picker_button, (dialog, which) ->
                showResolutionPickerDialog(activity, onChanged))
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    public static void showResolutionPickerDialog(@NonNull TermuxActivity activity, @NonNull Runnable onChanged) {
        TermuxAppSharedPreferences prefs = activity.getPreferences();
        if (prefs == null) return;

        final String[] values = new String[]{
            TERMUX_APP.VALUE_DESKTOP_RESOLUTION_AUTO,
            "1024x576",
            "1280x720",
            "1600x900",
            "1920x1080"
        };
        final String[] labels = new String[]{
            activity.getString(R.string.desktop_resolution_auto),
            "1024 × 576 (Lite)",
            "1280 × 720 (HD)",
            "1600 × 900 (HD+)",
            "1920 × 1080 (Full HD)"
        };

        String current = prefs.getDesktopResolution();
        int checked = 0;
        for (int i = 0; i < values.length; i++) {
            if (values[i].equalsIgnoreCase(current)) {
                checked = i;
                break;
            }
        }

        new AlertDialog.Builder(activity)
            .setTitle(R.string.desktop_resolution_picker_title)
            .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                prefs.setDesktopResolution(values[which]);
                dialog.dismiss();
                onChanged.run();
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private static String getProfileLabelWithRec(@NonNull Context context,
                                                 @NonNull DesktopProfile profile,
                                                 @NonNull DesktopProfile recommended) {
        String base = getProfileDisplayName(context, profile)
            + " (" + profile.environmentName + " • " + profile.defaultResolution + ")";
        if (profile == recommended) {
            return base + " ★";
        }
        return base;
    }

    private static void applyRecommended(@NonNull TermuxActivity activity, @NonNull DesktopProfile rec) {
        TermuxAppSharedPreferences prefs = activity.getPreferences();
        if (prefs != null) {
            prefs.setDesktopProfile(rec.id);
            prefs.setDesktopResolution(TERMUX_APP.VALUE_DESKTOP_RESOLUTION_AUTO);
            prefs.setHardwareScanCompleted(true);
        }
    }
}
