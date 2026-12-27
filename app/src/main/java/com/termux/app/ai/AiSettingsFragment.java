package com.termux.app.ai;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;

import com.termux.app.activities.SettingsActivity;

/**
 * Pintasan "Pengaturan AI": halaman Pengaturan yang sama, dengan grup AI sudah terbuka.
 */
@Keep
public class AiSettingsFragment extends SettingsActivity.RootPreferencesFragment {

    @NonNull
    @Override
    protected String initiallyExpandedGroup() {
        return "group_ai";
    }
}
