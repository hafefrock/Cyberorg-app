package com.termux.app.activities;

import android.content.Context;
import android.util.AttributeSet;
import android.view.ViewGroup;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.termux.R;

import io.github.hafefrock.mcpbase.McpBaseRuntime;

/** Shows the AI settings inside the Settings page. */
@Keep
public class AiSettingsPreference extends Preference {

    public AiSettingsPreference(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setLayoutResource(R.layout.preference_compose_host);
        setSelectable(false);
    }

    @Override
    public void onBindViewHolder(@NonNull PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        // Jangan pakai setIsRecyclable(false): baris yang ditutup akan tertinggal dan menumpuk di layar.
        ViewGroup host = (ViewGroup) holder.itemView;
        if (host.getChildCount() == 0) {
            host.addView(McpBaseRuntime.createAiSettingsComposeView(getContext(), true));
        }
    }
}
