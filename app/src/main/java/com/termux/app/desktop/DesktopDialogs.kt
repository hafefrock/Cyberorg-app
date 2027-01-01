package com.termux.app.desktop

import android.app.AlertDialog
import android.content.Context
import com.termux.R
import com.termux.app.TermuxActivity
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP

/**
 * Dialog helpers for presenting hardware scan results, desktop performance profiles,
 * and virtual resolution selection on the Dashboard.
 */
object DesktopDialogs {

    @JvmStatic
    fun getProfileDisplayName(context: Context, profile: DesktopProfile): String = context.getString(
        when (profile) {
            DesktopProfile.LITE -> R.string.desktop_profile_lite_name
            DesktopProfile.PERFORMANCE -> R.string.desktop_profile_performance_name
            DesktopProfile.BALANCED -> R.string.desktop_profile_balanced_name
        }
    )

    @JvmStatic
    fun getProfileReason(context: Context, profile: DesktopProfile): String = context.getString(
        when (profile) {
            DesktopProfile.LITE -> R.string.desktop_profile_lite_reason
            DesktopProfile.PERFORMANCE -> R.string.desktop_profile_performance_reason
            DesktopProfile.BALANCED -> R.string.desktop_profile_balanced_reason
        }
    )

    @JvmStatic
    fun showHardwareScanResultDialog(
        activity: TermuxActivity,
        report: DeviceHardwareScanner.HardwareReport,
        isFirstAutoScan: Boolean,
        onApplied: Runnable,
        onInstallRequested: Runnable
    ) {
        if (activity.isFinishing || activity.isDestroyed) return

        val rec = report.recommendedProfile
        val cpuFreqText = if (report.maxCpuMhz > 0) " (${report.maxCpuMhz} MHz)" else ""
        val message = activity.getString(
            R.string.desktop_scan_result_message_fmt,
            report.deviceName,
            report.primaryAbi,
            report.formatTotalRam(),
            report.cpuCores,
            cpuFreqText,
            report.formatFreeStorage(activity),
            getProfileDisplayName(activity, rec),
            rec.environmentName,
            rec.defaultResolution,
            getProfileReason(activity, rec)
        )

        val builder = AlertDialog.Builder(activity)
            .setTitle(if (isFirstAutoScan) R.string.desktop_scan_auto_title else R.string.desktop_scan_manual_title)
            .setMessage(message)
            .setNeutralButton(R.string.desktop_scan_change_profile) { _, _ ->
                showProfilePickerDialog(activity, report, onApplied)
            }
            .setNegativeButton(if (isFirstAutoScan) R.string.desktop_scan_later else android.R.string.ok) { _, _ ->
                onApplied.run()
            }

        val installed = TermuxDesktopManager.isVncInstalled() &&
            TermuxDesktopManager.isProfileEnvironmentInstalled(rec)
        if (!installed) {
            builder.setPositiveButton(R.string.desktop_scan_install_now) { _, _ ->
                applyRecommended(activity, rec)
                onApplied.run()
                onInstallRequested.run()
            }
        } else {
            builder.setPositiveButton(R.string.desktop_scan_apply_recommended) { _, _ ->
                applyRecommended(activity, rec)
                onApplied.run()
            }
        }

        builder.show()
    }

    @JvmStatic
    fun showProfilePickerDialog(
        activity: TermuxActivity,
        report: DeviceHardwareScanner.HardwareReport,
        onChanged: Runnable
    ) {
        val prefs = activity.preferences ?: return
        val current = DesktopProfile.fromId(prefs.desktopProfile)
        val profiles = arrayOf(DesktopProfile.LITE, DesktopProfile.BALANCED, DesktopProfile.PERFORMANCE)
        val labels = profiles
            .map { getProfileLabelWithRec(activity, it, report.recommendedProfile) }
            .toTypedArray()

        AlertDialog.Builder(activity)
            .setTitle(R.string.desktop_profile_picker_title)
            .setSingleChoiceItems(labels, profiles.indexOf(current).coerceAtLeast(0)) { dialog, which ->
                prefs.setDesktopProfile(profiles[which].id)
                prefs.setHardwareScanCompleted(true)
                dialog.dismiss()
                onChanged.run()
            }
            .setNeutralButton(R.string.desktop_resolution_picker_button) { _, _ ->
                showResolutionPickerDialog(activity, onChanged)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    @JvmStatic
    fun showResolutionPickerDialog(activity: TermuxActivity, onChanged: Runnable) {
        val prefs = activity.preferences ?: return
        val values = arrayOf(
            TERMUX_APP.VALUE_DESKTOP_RESOLUTION_AUTO,
            "1024x576",
            "1280x720",
            "1600x900",
            "1920x1080"
        )
        val labels = arrayOf(
            activity.getString(R.string.desktop_resolution_auto),
            "1024 × 576 (Lite)",
            "1280 × 720 (HD)",
            "1600 × 900 (HD+)",
            "1920 × 1080 (Full HD)"
        )
        val current = prefs.desktopResolution
        val checked = values.indexOfFirst { it.equals(current, ignoreCase = true) }.coerceAtLeast(0)

        AlertDialog.Builder(activity)
            .setTitle(R.string.desktop_resolution_picker_title)
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                prefs.setDesktopResolution(values[which])
                dialog.dismiss()
                onChanged.run()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun getProfileLabelWithRec(
        context: Context,
        profile: DesktopProfile,
        recommended: DesktopProfile
    ): String {
        val base = getProfileDisplayName(context, profile) +
            " (${profile.environmentName} • ${profile.defaultResolution})"
        return if (profile == recommended) "$base ★" else base
    }

    private fun applyRecommended(activity: TermuxActivity, rec: DesktopProfile) {
        val prefs = activity.preferences ?: return
        prefs.setDesktopProfile(rec.id)
        prefs.setDesktopResolution(TERMUX_APP.VALUE_DESKTOP_RESOLUTION_AUTO)
        prefs.setHardwareScanCompleted(true)
    }
}
