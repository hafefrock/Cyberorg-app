package com.termux.app.desktop;

import androidx.annotation.NonNull;

import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

/**
 * Hardware-tuned Linux desktop environment profiles.
 */
public enum DesktopProfile {
    LITE(
        TERMUX_APP.VALUE_DESKTOP_PROFILE_LITE,
        "Openbox",
        "1024x576",
        16,
        96,
        false,
        "tigervnc dbus openbox tint2 pcmanfm aterm"
    ),
    BALANCED(
        TERMUX_APP.VALUE_DESKTOP_PROFILE_BALANCED,
        "XFCE4",
        "1280x720",
        24,
        96,
        false,
        "tigervnc dbus xfce4 xfce4-terminal"
    ),
    PERFORMANCE(
        TERMUX_APP.VALUE_DESKTOP_PROFILE_PERFORMANCE,
        "XFCE4 Full",
        "1600x900",
        24,
        112,
        true,
        "tigervnc dbus xfce4 xfce4-terminal xfce4-whiskermenu-plugin"
    );

    public final String id;
    public final String environmentName;
    public final String defaultResolution;
    public final int colorDepth;
    public final int dpi;
    public final boolean compositorEnabled;
    public final String aptPackages;

    DesktopProfile(String id, String environmentName, String defaultResolution,
                   int colorDepth, int dpi, boolean compositorEnabled, String aptPackages) {
        this.id = id;
        this.environmentName = environmentName;
        this.defaultResolution = defaultResolution;
        this.colorDepth = colorDepth;
        this.dpi = dpi;
        this.compositorEnabled = compositorEnabled;
        this.aptPackages = aptPackages;
    }

    @NonNull
    public static DesktopProfile fromId(String id) {
        if (LITE.id.equalsIgnoreCase(id)) return LITE;
        if (PERFORMANCE.id.equalsIgnoreCase(id)) return PERFORMANCE;
        return BALANCED;
    }
}
