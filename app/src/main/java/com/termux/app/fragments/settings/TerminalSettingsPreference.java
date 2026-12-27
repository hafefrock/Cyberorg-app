package com.termux.app.fragments.settings;

import android.content.Context;
import android.util.AttributeSet;
import android.view.ViewGroup;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.termux.R;

/** Shows the Terminal settings inside the Settings page. */
@Keep
public class TerminalSettingsPreference extends Preference {

    @Nullable
    private TerminalSettingsController mController;

    public TerminalSettingsPreference(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setLayoutResource(R.layout.preference_compose_host);
        setSelectable(false);
    }

    /** Must be called by the hosting settings fragment before the row is shown. */
    public void attach(@NonNull Fragment host) {
        mController = new TerminalSettingsController(host);
    }

    public void onHostResume() {
        if (mController != null) mController.onResume();
    }

    @Override
    public void onBindViewHolder(@NonNull PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        holder.setIsRecyclable(false);
        ViewGroup host = (ViewGroup) holder.itemView;
        if (host.getChildCount() == 0 && mController != null) host.addView(mController.createView());
    }
}
