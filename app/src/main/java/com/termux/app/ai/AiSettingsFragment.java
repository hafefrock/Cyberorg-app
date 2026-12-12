package com.termux.app.ai;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import io.github.hafefrock.mcpbase.McpBaseRuntime;

/**
 * Hosts the dedicated AI Settings Compose screen inside App Settings,
 * matching Pengaturan MCP and Pengaturan Terminal.
 */
@Keep
public class AiSettingsFragment extends Fragment {

    @Nullable
    @Override
    public View onCreateView(
        @NonNull LayoutInflater inflater,
        @Nullable ViewGroup container,
        @Nullable Bundle savedInstanceState
    ) {
        return McpBaseRuntime.createAiSettingsComposeView(requireContext());
    }
}
