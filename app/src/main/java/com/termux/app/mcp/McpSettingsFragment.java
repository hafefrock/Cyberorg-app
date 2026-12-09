package com.termux.app.mcp;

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
 * Hosts the full MCP Base settings Compose screen inside App Settings.
 */
@Keep
public class McpSettingsFragment extends Fragment {

    @Nullable
    @Override
    public View onCreateView(
        @NonNull LayoutInflater inflater,
        @Nullable ViewGroup container,
        @Nullable Bundle savedInstanceState
    ) {
        return McpBaseRuntime.createMcpSettingsComposeView(requireContext());
    }
}
