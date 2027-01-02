package com.termux.app.desktop

import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP

/** Hardware-tuned Linux desktop environment profiles. */
enum class DesktopProfile(
    @JvmField val id: String,
    @JvmField val environmentName: String,
    @JvmField val defaultResolution: String,
    @JvmField val colorDepth: Int,
    @JvmField val dpi: Int,
    @JvmField val compositorEnabled: Boolean,
    @JvmField val aptPackages: String
) {
    LITE(
        TERMUX_APP.VALUE_DESKTOP_PROFILE_LITE,
        "Openbox",
        "1024x576",
        16,
        96,
        false,
        "dbus openbox tint2 pcmanfm aterm"
    ),
    BALANCED(
        TERMUX_APP.VALUE_DESKTOP_PROFILE_BALANCED,
        "XFCE4",
        "1280x720",
        24,
        96,
        false,
        "dbus xfce4 xfce4-terminal devilspie2"
    ),
    PERFORMANCE(
        TERMUX_APP.VALUE_DESKTOP_PROFILE_PERFORMANCE,
        "XFCE4 Full",
        "1600x900",
        24,
        112,
        true,
        "dbus xfce4 xfce4-terminal xfce4-whiskermenu-plugin devilspie2"
    );

    companion object {
        @JvmStatic
        fun fromId(id: String?): DesktopProfile = when {
            LITE.id.equals(id, ignoreCase = true) -> LITE
            PERFORMANCE.id.equals(id, ignoreCase = true) -> PERFORMANCE
            else -> BALANCED
        }
    }
}
