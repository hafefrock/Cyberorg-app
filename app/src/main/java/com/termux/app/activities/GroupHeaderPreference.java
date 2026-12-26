package com.termux.app.activities;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.termux.R;

/** Judul kelompok di halaman Pengaturan: bisa dibuka-tutup, atau membuka halaman lain. */
public class GroupHeaderPreference extends Preference {

    private boolean mExpanded;

    public GroupHeaderPreference(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setLayoutResource(R.layout.preference_group_header);
    }

    public boolean isExpanded() {
        return mExpanded;
    }

    public void setExpanded(boolean expanded) {
        mExpanded = expanded;
        notifyChanged();
    }

    @Override
    public void onBindViewHolder(@NonNull PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        TextView chevron = (TextView) holder.findViewById(R.id.settings_group_chevron);
        if (chevron == null) return;
        boolean opensPage = getFragment() != null || "about".equals(getKey());
        chevron.setText(opensPage ? "\u203A" : mExpanded ? "\u25B4" : "\u25BE");
    }
}
