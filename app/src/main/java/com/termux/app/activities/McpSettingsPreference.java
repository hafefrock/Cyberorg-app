package com.termux.app.activities;

import android.content.Context;
import android.util.AttributeSet;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.termux.R;

import io.github.hafefrock.mcpbase.McpBaseRuntime;

/** Menampilkan pengaturan MCP (Compose) langsung di dalam daftar Pengaturan. */
public class McpSettingsPreference extends Preference {

    public McpSettingsPreference(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setLayoutResource(R.layout.preference_compose_host);
        setSelectable(false);
    }

    @Override
    public void onBindViewHolder(@NonNull PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        holder.setIsRecyclable(false);
        holder.itemView.setClickable(false);
        ViewGroup host = (ViewGroup) holder.itemView;
        if (host.getChildCount() == 0) {
            host.addView(McpBaseRuntime.createMcpSettingsSectionView(getContext()));
        }
    }
}
