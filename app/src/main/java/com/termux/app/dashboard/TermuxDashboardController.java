package com.termux.app.dashboard;

import android.app.ActivityManager;
import android.content.Context;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.view.Gravity;
import android.view.inputmethod.EditorInfo;
import androidx.drawerlayout.widget.DrawerLayout;
import com.termux.shared.view.KeyboardUtils;
import kotlin.Pair;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.text.TextUtils;
import android.text.format.Formatter;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.termux.BuildConfig;
import com.termux.R;
import com.termux.app.TermuxActivity;
import com.termux.app.TermuxService;
import com.termux.app.activities.HelpActivity;
import com.termux.app.desktop.DesktopActivity;
import com.termux.app.desktop.DesktopDialogs;
import com.termux.app.desktop.DesktopProfile;
import com.termux.app.desktop.DeviceHardwareScanner;
import com.termux.app.desktop.TermuxDesktopManager;
import com.termux.app.models.UserAction;
import com.termux.app.theme.TermuxAppThemeUtils;
import com.termux.app.widget.WidgetDialogs;
import com.termux.app.widget.WidgetScript;
import com.termux.app.widget.WidgetScriptRepository;
import com.termux.shared.activities.ReportActivity;
import com.termux.shared.activity.ActivityUtils;
import com.termux.shared.android.AndroidUtils;
import com.termux.shared.android.PermissionUtils;
import com.termux.shared.file.FileUtils;
import com.termux.shared.models.ReportInfo;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.TermuxConstants.TERMUX_APP.TERMUX_SERVICE;
import com.termux.shared.termux.TermuxUtils;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession;
import com.termux.terminal.TerminalSession;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import io.github.hafefrock.mcpbase.McpBaseRuntime;
import io.github.hafefrock.mcpbase.McpDashboardSnapshot;
import io.github.hafefrock.mcpbase.server.ServerStatus;
import io.github.hafefrock.mcpbase.tunnel.TunnelState;

/**
 * Controller for the Dashboard tab inside {@link TermuxActivity}.
 * Surfaces live service/wake-lock state, storage metrics, built-in Linux Desktop controls,
 * active terminal sessions, quick-launch shell commands, and diagnostics.
 */
public class TermuxDashboardController {

    private static final class QuickCommand {
        final String label;
        final String command;
        final boolean isCustom;
        final Runnable customAction;

        QuickCommand(String label, String command, boolean isCustom, Runnable customAction) {
            this.label = label;
            this.command = command;
            this.isCustom = isCustom;
            this.customAction = customAction;
        }
    }

    private final TermuxActivity mActivity;
    private final Handler mUiHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService mBgExecutor = Executors.newSingleThreadExecutor();

    private TextView mEnvSubtitle;
    private TextView mServiceBadge;
    private MaterialButton mOpenWorkspaceButton;
    private MaterialButton mWakeLockButton;
    private MaterialButton mFloatButton;
    private TextView mStorageValue;
    private TextView mStorageStatus;
    private TextView mSessionsCountValue;
    private TextView mTasksDetail;

    private TextView mDesktopStatusBadge;
    private TextView mDesktopHwSpecs;
    private TextView mDesktopProfileSummary;
    private MaterialButton mDesktopPrimaryButton;
    private MaterialButton mDesktopStopButton;
    private View mDesktopScanButton;
    private boolean mDesktopStarting = false;
    private boolean mAutoScanTriggeredThisSession = false;

    private TextView mMcpStatusBadge;
    private TextView mMcpSummary;
    private TextView mMcpTunnelStatus;
    private MaterialButton mMcpToggleButton;
    private MaterialButton mMcpOpenTabButton;

    private TextView mSessionsEmptyText;
    private LinearLayout mSessionsListContainer;
    private LinearLayout mQuickCommandsContainer;
    private TextView mWidgetCountBadge;
    private TextView mWidgetEmptyText;
    private LinearLayout mWidgetScriptsContainer;

    public TermuxDashboardController(@NonNull TermuxActivity activity) {
        this.mActivity = activity;
    }

    public void initViews() {
        mEnvSubtitle = mActivity.findViewById(R.id.dashboard_env_subtitle);
        mServiceBadge = mActivity.findViewById(R.id.dashboard_service_badge);
        mOpenWorkspaceButton = mActivity.findViewById(R.id.dashboard_open_workspace_button);
        mWakeLockButton = mActivity.findViewById(R.id.dashboard_wakelock_button);
        mFloatButton = mActivity.findViewById(R.id.dashboard_float_button);
        mStorageValue = mActivity.findViewById(R.id.dashboard_storage_value);
        mStorageStatus = mActivity.findViewById(R.id.dashboard_storage_status);
        mSessionsCountValue = mActivity.findViewById(R.id.dashboard_sessions_count_value);
        mTasksDetail = mActivity.findViewById(R.id.dashboard_tasks_detail);

        mDesktopStatusBadge = mActivity.findViewById(R.id.dashboard_desktop_status_badge);
        mDesktopHwSpecs = mActivity.findViewById(R.id.dashboard_desktop_hw_specs);
        mDesktopProfileSummary = mActivity.findViewById(R.id.dashboard_desktop_profile_summary);
        mDesktopPrimaryButton = mActivity.findViewById(R.id.dashboard_desktop_primary_button);
        mDesktopStopButton = mActivity.findViewById(R.id.dashboard_desktop_stop_button);
        mDesktopScanButton = mActivity.findViewById(R.id.dashboard_desktop_scan_button);

        mMcpStatusBadge = mActivity.findViewById(R.id.dashboard_mcp_status_badge);
        mMcpSummary = mActivity.findViewById(R.id.dashboard_mcp_summary);
        mMcpTunnelStatus = mActivity.findViewById(R.id.dashboard_mcp_tunnel_status);
        mMcpToggleButton = mActivity.findViewById(R.id.dashboard_mcp_toggle_button);
        mMcpOpenTabButton = mActivity.findViewById(R.id.dashboard_mcp_open_tab_button);

        mSessionsEmptyText = mActivity.findViewById(R.id.dashboard_sessions_empty_text);
        mSessionsListContainer = mActivity.findViewById(R.id.dashboard_sessions_list_container);
        mQuickCommandsContainer = mActivity.findViewById(R.id.dashboard_quick_commands_container);
        mWidgetCountBadge = mActivity.findViewById(R.id.dashboard_widget_count_badge);
        mWidgetEmptyText = mActivity.findViewById(R.id.dashboard_widget_empty_text);
        mWidgetScriptsContainer = mActivity.findViewById(R.id.dashboard_widget_scripts_container);

        String primaryAbi = (Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0)
            ? Build.SUPPORTED_ABIS[0] : "unknown";
        if (mEnvSubtitle != null) {
            mEnvSubtitle.setText(mActivity.getString(R.string.dashboard_header_subtitle)
                + " • " + primaryAbi + " • " + BuildConfig.TERMUX_PACKAGE_VARIANT);
        }

        if (mOpenWorkspaceButton != null) {
            mOpenWorkspaceButton.setOnClickListener(v -> mActivity.switchToWorkspaceTab());
        }

        if (mWakeLockButton != null) {
            mWakeLockButton.setOnClickListener(v -> toggleWakeLock());
        }

        if (mFloatButton != null) {
            mFloatButton.setOnClickListener(v -> mActivity.launchFloatingTerminalFromUi());
        }

        View storageCard = mActivity.findViewById(R.id.dashboard_storage_card);
        if (storageCard != null) {
            storageCard.setOnClickListener(v -> {
                File storageSymlinkDir = new File(TermuxConstants.TERMUX_HOME_DIR_PATH, "storage");
                if (!storageSymlinkDir.exists()) {
                    mActivity.requestStoragePermission(false);
                } else {
                    runCommandInWorkspace("ls -la ~/storage");
                }
            });
        }

        if (mDesktopPrimaryButton != null) {
            mDesktopPrimaryButton.setOnClickListener(v -> handleDesktopPrimaryClick());
        }
        if (mDesktopStopButton != null) {
            mDesktopStopButton.setOnClickListener(v -> handleDesktopStopClick());
        }
        if (mDesktopScanButton != null) {
            mDesktopScanButton.setOnClickListener(v -> handleDesktopScanClick());
        }

        if (mMcpToggleButton != null) {
            mMcpToggleButton.setOnClickListener(v -> mActivity.toggleMcpServerFromDashboard());
        }
        if (mMcpOpenTabButton != null) {
            mMcpOpenTabButton.setOnClickListener(v -> mActivity.switchToMcpTab());
        }
        McpBaseRuntime.observeDashboardState(mActivity, mActivity, this::applyMcpUiState);

        View newSessionBtn = mActivity.findViewById(R.id.dashboard_new_session_button);
        if (newSessionBtn != null) {
            newSessionBtn.setOnClickListener(v -> mActivity.openNewSessionInWorkspace(false, null));
        }

        View failsafeBtn = mActivity.findViewById(R.id.dashboard_failsafe_session_button);
        if (failsafeBtn != null) {
            failsafeBtn.setOnClickListener(v -> mActivity.openNewSessionInWorkspace(true, null));
        }

        View addQuickCmdBtn = mActivity.findViewById(R.id.dashboard_add_quick_command_button);
        if (addQuickCmdBtn != null) {
            addQuickCmdBtn.setOnClickListener(v -> showAddCustomCommandDialog());
        }

        View createWidgetBtn = mActivity.findViewById(R.id.dashboard_widget_create_button);
        if (createWidgetBtn != null) {
            createWidgetBtn.setOnClickListener(v ->
                WidgetDialogs.showCreateOrEditDialog(mActivity, null, s -> updateWidgetScriptsSection()));
        }

        View pinWidgetListBtn = mActivity.findViewById(R.id.dashboard_widget_pin_list_button);
        if (pinWidgetListBtn != null) {
            pinWidgetListBtn.setOnClickListener(v -> WidgetDialogs.showAddHomeWidgetHelper(mActivity));
        }

        View helpBtn = mActivity.findViewById(R.id.dashboard_help_button);
        if (helpBtn != null) {
            helpBtn.setOnClickListener(v ->
                ActivityUtils.startActivity(mActivity, new Intent(mActivity, HelpActivity.class)));
        }

        View diagnosticsBtn = mActivity.findViewById(R.id.dashboard_diagnostics_button);
        if (diagnosticsBtn != null) {
            diagnosticsBtn.setOnClickListener(v -> openSystemDiagnosticsReport());
        }

        setupFeatureTiles();
        setupAskAi();
        setupRecentChats();

        refresh();
    }

    /** Kotak fitur membuka/menutup rinciannya; hanya satu yang terbuka sekaligus. */
    private void setupFeatureTiles() {
        bindTile(R.id.dashboard_tile_desktop, R.id.dashboard_desktop_card);
        bindTile(R.id.dashboard_tile_mcp, R.id.dashboard_mcp_card);
        bindTile(R.id.dashboard_tile_scripts, R.id.dashboard_widget_card);
        bindTile(R.id.dashboard_sessions_card, R.id.dashboard_sessions_section);
    }

    private void bindTile(int tileId, int sectionId) {
        View tile = mActivity.findViewById(tileId);
        if (tile == null) return;
        tile.setOnClickListener(v -> {
            View section = mActivity.findViewById(sectionId);
            boolean open = section.getVisibility() != View.VISIBLE;
            mActivity.findViewById(R.id.dashboard_desktop_card).setVisibility(View.GONE);
            mActivity.findViewById(R.id.dashboard_mcp_card).setVisibility(View.GONE);
            mActivity.findViewById(R.id.dashboard_widget_card).setVisibility(View.GONE);
            mActivity.findViewById(R.id.dashboard_sessions_section).setVisibility(View.GONE);
            section.setVisibility(open ? View.VISIBLE : View.GONE);
        });
    }

    private void setupAskAi() {
        EditText input = mActivity.findViewById(R.id.dashboard_ask_input);
        View send = mActivity.findViewById(R.id.dashboard_ask_send);
        if (input == null || send == null) return;
        send.setOnClickListener(v -> sendAskAi(input));
        input.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId != EditorInfo.IME_ACTION_SEND) return false;
            sendAskAi(input);
            return true;
        });
    }

    private void sendAskAi(@NonNull EditText input) {
        String prompt = input.getText().toString().trim();
        if (prompt.isEmpty()) return;
        input.setText("");
        input.clearFocus();
        KeyboardUtils.hideSoftKeyboard(mActivity, input);
        McpBaseRuntime.startAiChat(mActivity, prompt);
        mActivity.switchToAiTab();
    }

    /** Daftar "Chat terbaru" di sidebar diisi ulang tiap kali sidebar mulai bergerak. */
    private void setupRecentChats() {
        DrawerLayout drawer = mActivity.findViewById(R.id.app_drawer);
        LinearLayout list = mActivity.findViewById(R.id.sidebar_recent_chats);
        View allHistory = mActivity.findViewById(R.id.sidebar_all_history);
        if (drawer == null || list == null || allHistory == null) return;
        drawer.addDrawerListener(new DrawerLayout.SimpleDrawerListener() {
            @Override
            public void onDrawerStateChanged(int newState) {
                if (newState != DrawerLayout.STATE_IDLE) updateRecentChats(drawer, list);
            }
        });
        allHistory.setOnClickListener(v -> {
            drawer.closeDrawers();
            McpBaseRuntime.requestAiHistory();
            mActivity.switchToAiTab();
        });
    }

    private void updateRecentChats(@NonNull DrawerLayout drawer, @NonNull LinearLayout list) {
        list.removeAllViews();
        int height = Math.round(44 * mActivity.getResources().getDisplayMetrics().density);
        for (Pair<String, String> chat : McpBaseRuntime.recentAiChats(mActivity, 3)) {
            TextView item = new TextView(mActivity);
            item.setText(chat.getSecond());
            item.setSingleLine(true);
            item.setEllipsize(TextUtils.TruncateAt.END);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(height / 4, 0, height / 4, 0);
            item.setTextSize(14);
            item.setTextColor(TermuxAppThemeUtils.getThemeColor(mActivity, R.attr.consoleTextPrimary, R.color.console_text_primary));
            item.setBackgroundResource(R.drawable.sidebar_item_bg);
            item.setOnClickListener(v -> {
                drawer.closeDrawers();
                McpBaseRuntime.openAiChat(mActivity, chat.getFirst());
                mActivity.switchToAiTab();
            });
            list.addView(item, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, height));
        }
    }

    private void updateDeviceStats() {
        TextView ram = mActivity.findViewById(R.id.dashboard_ram_value);
        ActivityManager manager = (ActivityManager) mActivity.getSystemService(Context.ACTIVITY_SERVICE);
        if (ram != null && manager != null) {
            ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
            manager.getMemoryInfo(info);
            ram.setText(Formatter.formatShortFileSize(mActivity, info.availMem));
        }
        TextView battery = mActivity.findViewById(R.id.dashboard_battery_value);
        Intent status = mActivity.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (battery != null && status != null) {
            int level = status.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = status.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
            if (level >= 0 && scale > 0) battery.setText((level * 100 / scale) + "%");
        }
    }

    private void setTileStatus(int viewId, CharSequence text) {
        TextView view = mActivity.findViewById(viewId);
        if (view != null) view.setText(text);
    }

    public void refresh() {
        if (mServiceBadge == null) return;

        TermuxService service = mActivity.getTermuxService();
        boolean serviceConnected = service != null;

        if (serviceConnected) {
            mServiceBadge.setText(R.string.dashboard_service_active);
            mServiceBadge.setTextColor(TermuxAppThemeUtils.getThemeColor(mActivity, R.attr.consoleAccent, R.color.console_accent));
        } else if (mActivity.isTermuxServiceConnecting()) {
            mServiceBadge.setText(R.string.dashboard_service_connecting);
            mServiceBadge.setTextColor(TermuxAppThemeUtils.getThemeColor(mActivity, R.attr.consoleWarning, R.color.console_warning));
        } else {
            mServiceBadge.setText(R.string.dashboard_service_standby);
            mServiceBadge.setTextColor(TermuxAppThemeUtils.getThemeColor(mActivity, R.attr.consoleTextSecondary, R.color.console_text_secondary));
        }

        updateWakeLockButton(McpBaseRuntime.isWakeLockEnabled(mActivity));
        if (mFloatButton != null) {
            TermuxAppSharedPreferences prefs = mActivity.getPreferences();
            mFloatButton.setVisibility(prefs != null && prefs.isFloatingTerminalEnabled() ? View.VISIBLE : View.GONE);
        }
        updateDeviceStats();
        updateStorageMetrics();
        refreshDesktopCard();
        applyMcpUiState(McpBaseRuntime.getDashboardSnapshot(mActivity));
        updateSessionsSection(service);
        updateQuickCommandsSection();
        updateWidgetScriptsSection();
        runInitialHardwareScanIfNeeded();
    }

    private void applyMcpUiState(@NonNull McpDashboardSnapshot snapshot) {
        if (mMcpStatusBadge == null || mActivity.isFinishing()) return;

        updateWakeLockButton(snapshot.getWakeLockEnabled());

        ServerStatus status = snapshot.getStatus();
        int accentColor = TermuxAppThemeUtils.getThemeColor(mActivity, R.attr.consoleAccent, R.color.console_accent);
        int warningColor = TermuxAppThemeUtils.getThemeColor(mActivity, R.attr.consoleWarning, R.color.console_warning);
        int errorColor = TermuxAppThemeUtils.getThemeColor(mActivity, R.attr.consoleError, R.color.console_error);
        int secondaryColor = TermuxAppThemeUtils.getThemeColor(mActivity, R.attr.consoleTextSecondary, R.color.console_text_secondary);
        int onAccentColor = TermuxAppThemeUtils.getThemeColor(mActivity, R.attr.consoleOnAccent, R.color.console_on_accent);

        if (status == ServerStatus.RUNNING) {
            mMcpStatusBadge.setText(R.string.dashboard_mcp_status_running);
            mMcpStatusBadge.setTextColor(accentColor);
        } else if (status == ServerStatus.STARTING) {
            mMcpStatusBadge.setText(R.string.dashboard_mcp_status_starting);
            mMcpStatusBadge.setTextColor(warningColor);
        } else if (status == ServerStatus.ERROR) {
            mMcpStatusBadge.setText(R.string.dashboard_mcp_status_error);
            mMcpStatusBadge.setTextColor(errorColor);
        } else {
            mMcpStatusBadge.setText(R.string.dashboard_mcp_status_stopped);
            mMcpStatusBadge.setTextColor(secondaryColor);
        }

        setTileStatus(R.id.dashboard_tile_mcp_status, mMcpStatusBadge.getText());

        if (mMcpSummary != null) {
            mMcpSummary.setText(mActivity.getString(
                R.string.dashboard_mcp_summary_fmt,
                snapshot.getHost(),
                snapshot.getPort(),
                snapshot.getActiveAppsCount(),
                snapshot.getActiveToolsCount()
            ));
        }

        if (mMcpTunnelStatus != null) {
            TunnelState tunnel = snapshot.getTunnelState();
            String tunnelName = snapshot.getTunnelDisplayName();
            if (tunnel instanceof TunnelState.Running) {
                String url = ((TunnelState.Running) tunnel).getPublicUrl();
                mMcpTunnelStatus.setText(mActivity.getString(R.string.dashboard_mcp_tunnel_connected_fmt, tunnelName, url));
                mMcpTunnelStatus.setTextColor(accentColor);
            } else if (tunnel instanceof TunnelState.Starting) {
                mMcpTunnelStatus.setText(mActivity.getString(R.string.dashboard_mcp_tunnel_starting_fmt, tunnelName));
                mMcpTunnelStatus.setTextColor(warningColor);
            } else if (tunnel instanceof TunnelState.Error) {
                String msg = ((TunnelState.Error) tunnel).getMessage();
                mMcpTunnelStatus.setText(mActivity.getString(R.string.dashboard_mcp_tunnel_error_fmt, tunnelName, msg));
                mMcpTunnelStatus.setTextColor(errorColor);
            } else {
                mMcpTunnelStatus.setText(mActivity.getString(R.string.dashboard_mcp_tunnel_local_fmt, tunnelName));
                mMcpTunnelStatus.setTextColor(secondaryColor);
            }
        }

        if (mMcpToggleButton != null) {
            boolean isActive = status == ServerStatus.RUNNING || status == ServerStatus.STARTING;
            mMcpToggleButton.setText(isActive ? R.string.dashboard_mcp_action_stop : R.string.dashboard_mcp_action_start);
            int btnBg = isActive ? errorColor : accentColor;
            mMcpToggleButton.setBackgroundTintList(ColorStateList.valueOf(btnBg));
            mMcpToggleButton.setTextColor(onAccentColor);
            mMcpToggleButton.setIconTint(ColorStateList.valueOf(onAccentColor));
        }
    }

    public void runInitialHardwareScanIfNeeded() {
        TermuxAppSharedPreferences prefs = mActivity.getPreferences();
        if (prefs == null || prefs.isHardwareScanCompleted() || mAutoScanTriggeredThisSession) return;
        if (!TermuxDesktopManager.isBootstrapReady()) return;

        mAutoScanTriggeredThisSession = true;
        mBgExecutor.execute(() -> {
            DeviceHardwareScanner.HardwareReport report = DeviceHardwareScanner.scan(mActivity);
            mUiHandler.post(() -> {
                if (mActivity.isFinishing() || mActivity.isDestroyed()) return;
                prefs.setDesktopProfile(report.recommendedProfile.id);
                prefs.setDesktopResolution(TERMUX_APP.VALUE_DESKTOP_RESOLUTION_AUTO);
                prefs.setHardwareScanCompleted(true);
                refreshDesktopCard();
                DesktopDialogs.showHardwareScanResultDialog(
                    mActivity,
                    report,
                    true,
                    this::refreshDesktopCard,
                    () -> TermuxDesktopManager.installDesktopInWorkspace(
                        mActivity,
                        DesktopProfile.fromId(prefs.getDesktopProfile()),
                        prefs.getDesktopResolution()
                    )
                );
            });
        });
    }

    private void refreshDesktopCard() {
        if (mDesktopStatusBadge == null) return;
        TermuxAppSharedPreferences prefs = mActivity.getPreferences();
        final DesktopProfile activeProfile = DesktopProfile.fromId(
            prefs != null ? prefs.getDesktopProfile() : TERMUX_APP.DEFAULT_VALUE_DESKTOP_PROFILE);
        final String resolutionPref = prefs != null
            ? prefs.getDesktopResolution() : TERMUX_APP.DEFAULT_VALUE_DESKTOP_RESOLUTION;
        final String resolvedRes = TermuxDesktopManager.resolveResolution(activeProfile, resolutionPref);

        mBgExecutor.execute(() -> {
            DeviceHardwareScanner.HardwareReport hw = DeviceHardwareScanner.scan(mActivity);
            TermuxDesktopManager.DesktopStatus status = TermuxDesktopManager.probeStatus(activeProfile);
            mUiHandler.post(() -> applyDesktopUiState(hw, activeProfile, resolvedRes, status));
        });
    }

    private void applyDesktopUiState(@NonNull DeviceHardwareScanner.HardwareReport hw,
                                     @NonNull DesktopProfile profile,
                                     @NonNull String resolvedRes,
                                     @NonNull TermuxDesktopManager.DesktopStatus status) {
        if (mDesktopStatusBadge == null || mActivity.isFinishing()) return;

        if (mDesktopHwSpecs != null) {
            mDesktopHwSpecs.setText(mActivity.getString(
                R.string.desktop_hw_specs_fmt,
                hw.formatTotalRam(),
                hw.cpuCores,
                hw.primaryAbi
            ));
        }
        if (mDesktopProfileSummary != null) {
            String profileTitle = DesktopDialogs.getProfileDisplayName(mActivity, profile);
            mDesktopProfileSummary.setText(mActivity.getString(
                R.string.desktop_profile_summary_fmt,
                profileTitle,
                profile.environmentName,
                resolvedRes
            ));
        }

        boolean installed = status.vncInstalled && status.desktopInstalled;

        if (mDesktopStarting) {
            mDesktopStatusBadge.setText(R.string.desktop_status_starting);
            mDesktopStatusBadge.setTextColor(TermuxAppThemeUtils.getThemeColor(mActivity, R.attr.consoleWarning, R.color.console_warning));
            mDesktopPrimaryButton.setEnabled(false);
            mDesktopPrimaryButton.setText(R.string.desktop_status_starting);
            mDesktopStopButton.setVisibility(View.GONE);
            setTileStatus(R.id.dashboard_tile_desktop_status, mDesktopStatusBadge.getText());
            return;
        }

        mDesktopPrimaryButton.setEnabled(status.bootstrapReady);

        if (!installed) {
            mDesktopStatusBadge.setText(R.string.desktop_status_not_installed);
            mDesktopStatusBadge.setTextColor(TermuxAppThemeUtils.getThemeColor(mActivity, R.attr.consoleTextSecondary, R.color.console_text_secondary));
            mDesktopPrimaryButton.setText(mActivity.getString(
                R.string.desktop_action_install_fmt,
                DesktopDialogs.getProfileDisplayName(mActivity, profile)
            ));
            mDesktopPrimaryButton.setBackgroundTintList(ColorStateList.valueOf(
                TermuxAppThemeUtils.getThemeColor(mActivity, R.attr.consoleBlue, R.color.console_blue)));
            mDesktopStopButton.setVisibility(View.GONE);
        } else if (status.running) {
            mDesktopStatusBadge.setText(R.string.desktop_status_running);
            mDesktopStatusBadge.setTextColor(TermuxAppThemeUtils.getThemeColor(mActivity, R.attr.consoleAccent, R.color.console_accent));
            mDesktopPrimaryButton.setText(R.string.desktop_action_open);
            mDesktopPrimaryButton.setBackgroundTintList(ColorStateList.valueOf(
                TermuxAppThemeUtils.getThemeColor(mActivity, R.attr.consoleAccent, R.color.console_accent)));
            mDesktopStopButton.setVisibility(View.VISIBLE);
        } else {
            mDesktopStatusBadge.setText(R.string.desktop_status_ready);
            mDesktopStatusBadge.setTextColor(TermuxAppThemeUtils.getThemeColor(mActivity, R.attr.consoleBlue, R.color.console_blue));
            mDesktopPrimaryButton.setText(R.string.desktop_action_start_open);
            mDesktopPrimaryButton.setBackgroundTintList(ColorStateList.valueOf(
                TermuxAppThemeUtils.getThemeColor(mActivity, R.attr.consoleBlue, R.color.console_blue)));
            mDesktopStopButton.setVisibility(View.GONE);
        }
        setTileStatus(R.id.dashboard_tile_desktop_status, mDesktopStatusBadge.getText());
    }

    private void handleDesktopPrimaryClick() {
        TermuxAppSharedPreferences prefs = mActivity.getPreferences();
        DesktopProfile profile = DesktopProfile.fromId(prefs != null ? prefs.getDesktopProfile() : null);
        String resPref = prefs != null ? prefs.getDesktopResolution() : TERMUX_APP.VALUE_DESKTOP_RESOLUTION_AUTO;

        mBgExecutor.execute(() -> {
            TermuxDesktopManager.DesktopStatus status = TermuxDesktopManager.probeStatus(profile);
            mUiHandler.post(() -> {
                if (!status.bootstrapReady) {
                    Toast.makeText(mActivity, R.string.bootstrap_installer_body, Toast.LENGTH_SHORT).show();
                    return;
                }
                if (!status.vncInstalled || !status.desktopInstalled) {
                    new AlertDialog.Builder(mActivity)
                        .setTitle(R.string.desktop_install_confirm_title)
                        .setMessage(mActivity.getString(
                            R.string.desktop_install_confirm_msg_fmt,
                            DesktopDialogs.getProfileDisplayName(mActivity, profile),
                            profile.environmentName,
                            profile.aptPackages
                        ))
                        .setPositiveButton(R.string.desktop_scan_install_now, (d, w) ->
                            TermuxDesktopManager.installDesktopInWorkspace(mActivity, profile, resPref))
                        .setNegativeButton(android.R.string.cancel, null)
                        .show();
                } else if (status.running) {
                    ActivityUtils.startActivity(mActivity, new Intent(mActivity, DesktopActivity.class));
                } else {
                    mDesktopStarting = true;
                    refreshDesktopCard();
                    TermuxDesktopManager.startDesktop(mActivity, profile, resPref, new TermuxDesktopManager.StartCallback() {
                        @Override
                        public void onStarted() {
                            mDesktopStarting = false;
                            refreshDesktopCard();
                            ActivityUtils.startActivity(mActivity, new Intent(mActivity, DesktopActivity.class));
                        }

                        @Override
                        public void onFailed(@NonNull String reason) {
                            mDesktopStarting = false;
                            refreshDesktopCard();
                            Toast.makeText(mActivity, reason, Toast.LENGTH_LONG).show();
                        }
                    });
                }
            });
        });
    }

    private void handleDesktopStopClick() {
        Toast.makeText(mActivity, R.string.desktop_stopping_toast, Toast.LENGTH_SHORT).show();
        TermuxDesktopManager.stopDesktop(mActivity, this::refreshDesktopCard);
    }

    private void handleDesktopScanClick() {
        TermuxAppSharedPreferences prefs = mActivity.getPreferences();
        mBgExecutor.execute(() -> {
            DeviceHardwareScanner.HardwareReport report = DeviceHardwareScanner.scan(mActivity);
            mUiHandler.post(() -> DesktopDialogs.showHardwareScanResultDialog(
                mActivity,
                report,
                false,
                this::refreshDesktopCard,
                () -> {
                    DesktopProfile profile = DesktopProfile.fromId(prefs != null ? prefs.getDesktopProfile() : null);
                    String resPref = prefs != null ? prefs.getDesktopResolution() : TERMUX_APP.VALUE_DESKTOP_RESOLUTION_AUTO;
                    TermuxDesktopManager.installDesktopInWorkspace(mActivity, profile, resPref);
                }
            ));
        });
    }

    private void updateWakeLockButton(boolean held) {
        if (mWakeLockButton == null) return;
        mWakeLockButton.setText(held ? R.string.dashboard_wakelock_on : R.string.dashboard_wakelock_off);
        int tintColor = TermuxAppThemeUtils.getThemeColor(mActivity,
            held ? R.attr.consoleAccent : R.attr.consoleTextSecondary,
            held ? R.color.console_accent : R.color.console_text_secondary);
        mWakeLockButton.setIconTint(ColorStateList.valueOf(tintColor));
        mWakeLockButton.setStrokeColor(ColorStateList.valueOf(TermuxAppThemeUtils.getThemeColor(mActivity,
            held ? R.attr.consoleAccent : R.attr.consoleBorder,
            held ? R.color.console_accent : R.color.console_border)));
    }

    private void toggleWakeLock() {
        boolean nextEnabled = !McpBaseRuntime.isWakeLockEnabled(mActivity);
        McpBaseRuntime.setWakeLockEnabled(mActivity, nextEnabled);
        if (nextEnabled && !PermissionUtils.checkIfBatteryOptimizationsDisabled(mActivity)) {
            PermissionUtils.requestDisableBatteryOptimizations(mActivity);
        }
        updateWakeLockButton(nextEnabled);
        mUiHandler.postDelayed(this::refresh, 150);
    }

    private void updateStorageMetrics() {
        if (mStorageValue == null || mStorageStatus == null) return;
        try {
            File targetDir = new File(TermuxConstants.TERMUX_FILES_DIR_PATH);
            if (!targetDir.exists()) {
                targetDir = mActivity.getFilesDir();
            }
            StatFs statFs = new StatFs(targetDir.getAbsolutePath());
            long availableBytes = statFs.getAvailableBytes();
            mStorageValue.setText(mActivity.getString(R.string.dashboard_storage_free_fmt,
                Formatter.formatShortFileSize(mActivity, availableBytes)));
        } catch (Exception e) {
            mStorageValue.setText("—");
        }

        File storageSymlinkDir = new File(TermuxConstants.TERMUX_HOME_DIR_PATH, "storage");
        if (storageSymlinkDir.exists()) {
            mStorageStatus.setText(R.string.dashboard_storage_ready);
            mStorageStatus.setTextColor(TermuxAppThemeUtils.getThemeColor(mActivity, R.attr.consoleAccent, R.color.console_accent));
        } else {
            mStorageStatus.setText(R.string.dashboard_storage_setup_needed);
            mStorageStatus.setTextColor(TermuxAppThemeUtils.getThemeColor(mActivity, R.attr.consoleTextSecondary, R.color.console_text_secondary));
        }
    }

    private void updateSessionsSection(TermuxService service) {
        if (mSessionsListContainer == null || mSessionsEmptyText == null) return;

        int sessionCount = service != null ? service.getTermuxSessionsSize() : 0;
        int taskCount = service != null ? service.getTermuxTasksSize() : 0;

        if (mSessionsCountValue != null) {
            mSessionsCountValue.setText(String.valueOf(sessionCount));
        }
        if (mTasksDetail != null) {
            mTasksDetail.setText(mActivity.getString(R.string.dashboard_tasks_detail_fmt, sessionCount, taskCount));
        }

        mSessionsListContainer.removeAllViews();

        if (service == null || sessionCount == 0) {
            mSessionsEmptyText.setVisibility(View.VISIBLE);
            return;
        }

        mSessionsEmptyText.setVisibility(View.GONE);
        LayoutInflater inflater = LayoutInflater.from(mActivity);
        List<TermuxSession> sessions = service.getTermuxSessions();
        TerminalSession currentSession = mActivity.getCurrentSession();

        for (int i = 0; i < sessions.size(); i++) {
            TermuxSession termuxSession = sessions.get(i);
            final TerminalSession terminalSession = termuxSession.getTerminalSession();
            if (terminalSession == null) continue;

            View itemView = inflater.inflate(R.layout.item_dashboard_session, mSessionsListContainer, false);
            View dotView = itemView.findViewById(R.id.dashboard_session_status_dot);
            TextView nameView = itemView.findViewById(R.id.dashboard_session_name);
            TextView subtitleView = itemView.findViewById(R.id.dashboard_session_subtitle);
            TextView badgeView = itemView.findViewById(R.id.dashboard_session_badge);

            String rawName = terminalSession.mSessionName;
            String title = terminalSession.getTitle();
            String displayName = "[" + (i + 1) + "] " + (!TextUtils.isEmpty(rawName) ? rawName
                : (!TextUtils.isEmpty(title) ? title : "bash"));
            nameView.setText(displayName);

            String cwd = terminalSession.getCwd();
            String subText = !TextUtils.isEmpty(title) && !title.equals(rawName) ? title
                : (!TextUtils.isEmpty(cwd) ? cwd : TermuxConstants.TERMUX_HOME_DIR_PATH);
            subtitleView.setText(subText);

            boolean running = terminalSession.isRunning();
            boolean isCurrent = terminalSession.equals(currentSession);

            if (running) {
                badgeView.setText(R.string.dashboard_session_running);
                badgeView.setTextColor(TermuxAppThemeUtils.getThemeColor(mActivity, R.attr.consoleAccent, R.color.console_accent));
                dotView.setBackgroundTintList(ColorStateList.valueOf(
                    TermuxAppThemeUtils.getThemeColor(mActivity,
                        isCurrent ? R.attr.consoleAccent : R.attr.consoleBlue,
                        isCurrent ? R.color.console_accent : R.color.console_blue)));
            } else {
                badgeView.setText(mActivity.getString(R.string.dashboard_session_exited, terminalSession.getExitStatus()));
                badgeView.setTextColor(TermuxAppThemeUtils.getThemeColor(mActivity, R.attr.consoleError, R.color.console_error));
                dotView.setBackgroundTintList(ColorStateList.valueOf(
                    TermuxAppThemeUtils.getThemeColor(mActivity, R.attr.consoleError, R.color.console_error)));
            }

            itemView.setOnClickListener(v -> {
                if (mActivity.getTermuxTerminalSessionClient() != null) {
                    mActivity.getTermuxTerminalSessionClient().setCurrentSession(terminalSession);
                }
                mActivity.switchToWorkspaceTab();
            });

            itemView.setOnLongClickListener(v -> {
                if (mActivity.getTermuxTerminalSessionClient() != null) {
                    mActivity.getTermuxTerminalSessionClient().renameSession(terminalSession);
                }
                return true;
            });

            if (mSessionsListContainer.getChildCount() > 0) {
                mSessionsListContainer.addView(createHairlineDivider());
            }
            mSessionsListContainer.addView(itemView);
        }
    }

    private void updateQuickCommandsSection() {
        if (mQuickCommandsContainer == null) return;
        mQuickCommandsContainer.removeAllViews();

        List<QuickCommand> commands = new ArrayList<>();
        commands.add(new QuickCommand(
            mActivity.getString(R.string.dashboard_quick_cmd_update),
            "pkg update && pkg upgrade",
            false, null));
        commands.add(new QuickCommand(
            mActivity.getString(R.string.dashboard_quick_cmd_sysinfo),
            "uname -a && pwd && ls -la",
            false, null));
        commands.add(new QuickCommand(
            mActivity.getString(R.string.dashboard_quick_cmd_storage),
            mActivity.getString(R.string.dashboard_quick_cmd_storage_desc),
            false, () -> mActivity.requestStoragePermission(false)));
        commands.add(new QuickCommand(
            mActivity.getString(R.string.dashboard_quick_cmd_files),
            "ls -la ~",
            false, null));

        List<QuickCommand> customCommands = loadCustomQuickCommands();
        commands.addAll(customCommands);

        LayoutInflater inflater = LayoutInflater.from(mActivity);
        float density = mActivity.getResources().getDisplayMetrics().density;
        int gapPx = Math.round(8 * density);

        for (int i = 0; i < commands.size(); i += 2) {
            LinearLayout rowLayout = new LinearLayout(mActivity);
            rowLayout.setOrientation(LinearLayout.HORIZONTAL);
            rowLayout.setBaselineAligned(false);
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            );
            if (i + 2 < commands.size()) {
                rowParams.bottomMargin = gapPx;
            }
            rowLayout.setLayoutParams(rowParams);

            for (int col = 0; col < 2; col++) {
                int idx = i + col;
                if (idx < commands.size()) {
                    final QuickCommand qc = commands.get(idx);
                    View itemView = inflater.inflate(R.layout.item_dashboard_quick_command, rowLayout, false);
                    TextView labelView = itemView.findViewById(R.id.quick_cmd_label);
                    TextView cmdView = itemView.findViewById(R.id.quick_cmd_command);

                    labelView.setText(qc.label);
                    cmdView.setText(qc.command);

                    itemView.setOnClickListener(v -> {
                        if (qc.customAction != null) {
                            qc.customAction.run();
                        } else {
                            runCommandInWorkspace(qc.command);
                        }
                    });

                    if (qc.isCustom) {
                        itemView.setOnLongClickListener(v -> {
                            confirmDeleteCustomCommand(qc.label, qc.command);
                            return true;
                        });
                    }

                    LinearLayout.LayoutParams tileParams = new LinearLayout.LayoutParams(
                        0,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        1f
                    );
                    if (col == 0) {
                        tileParams.setMarginEnd(gapPx / 2);
                    } else {
                        tileParams.setMarginStart(gapPx / 2);
                    }
                    itemView.setLayoutParams(tileParams);
                    rowLayout.addView(itemView);
                } else {
                    View spacer = new View(mActivity);
                    LinearLayout.LayoutParams spacerParams = new LinearLayout.LayoutParams(
                        0,
                        0,
                        1f
                    );
                    spacerParams.setMarginStart(gapPx / 2);
                    spacer.setLayoutParams(spacerParams);
                    rowLayout.addView(spacer);
                }
            }

            mQuickCommandsContainer.addView(rowLayout);
        }
    }

    private void updateWidgetScriptsSection() {
        if (mWidgetScriptsContainer == null) return;
        mBgExecutor.execute(() -> {
            List<WidgetScript> scripts = WidgetScriptRepository.discoverScripts();
            mUiHandler.post(() -> {
                if (mWidgetScriptsContainer == null || mActivity.isFinishing()) return;
                if (mWidgetCountBadge != null) {
                    mWidgetCountBadge.setText(mActivity.getString(R.string.widget_count_fmt, scripts.size()));
                }
                setTileStatus(R.id.dashboard_tile_scripts_status,
                    mActivity.getString(R.string.widget_count_fmt, scripts.size()));
                mWidgetScriptsContainer.removeAllViews();
                if (scripts.isEmpty()) {
                    if (mWidgetEmptyText != null) mWidgetEmptyText.setVisibility(View.VISIBLE);
                    return;
                }
                if (mWidgetEmptyText != null) mWidgetEmptyText.setVisibility(View.GONE);

                LayoutInflater inflater = LayoutInflater.from(mActivity);
                for (WidgetScript script : scripts) {
                    View row = inflater.inflate(R.layout.item_dashboard_widget_script, mWidgetScriptsContainer, false);
                    TextView nameView = row.findViewById(R.id.widget_script_item_name);
                    TextView modeView = row.findViewById(R.id.widget_script_item_mode);
                    TextView previewView = row.findViewById(R.id.widget_script_item_preview);
                    View pinBtn = row.findViewById(R.id.widget_script_pin_button);
                    View moreBtn = row.findViewById(R.id.widget_script_more_button);

                    nameView.setText(script.name);
                    previewView.setText(script.previewLine);
                    modeView.setText(script.isBackgroundTask
                        ? R.string.widget_badge_background
                        : R.string.widget_badge_foreground);
                    modeView.setTextColor(TermuxAppThemeUtils.getThemeColor(mActivity,
                        script.isBackgroundTask ? R.attr.consoleBlue : R.attr.consoleAccent,
                        script.isBackgroundTask ? R.color.console_blue : R.color.console_accent));

                    row.setOnClickListener(v -> WidgetScriptRepository.launchScript(mActivity, script, null));
                    row.setOnLongClickListener(v -> {
                        WidgetDialogs.showScriptOptionsDialog(mActivity, script, this::updateWidgetScriptsSection);
                        return true;
                    });
                    pinBtn.setOnClickListener(v -> WidgetScriptRepository.pinScriptToHomeScreen(mActivity, script));
                    moreBtn.setOnClickListener(v ->
                        WidgetDialogs.showScriptOptionsDialog(mActivity, script, this::updateWidgetScriptsSection));

                    if (mWidgetScriptsContainer.getChildCount() > 0) {
                        mWidgetScriptsContainer.addView(createHairlineDivider());
                    }
                    mWidgetScriptsContainer.addView(row);
                }
            });
        });
    }

    private View createHairlineDivider() {
        View divider = new View(mActivity);
        int heightPx = Math.max(1, Math.round(mActivity.getResources().getDisplayMetrics().density * 0.75f));
        divider.setLayoutParams(new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            heightPx
        ));
        divider.setBackgroundColor(TermuxAppThemeUtils.getThemeColor(
            mActivity, R.attr.consoleBorder, R.color.console_border));
        divider.setAlpha(0.5f);
        return divider;
    }

    private void runCommandInWorkspace(String command) {
        if (TextUtils.isEmpty(command)) return;
        mActivity.runCommandInWorkspace(command);
    }

    private List<QuickCommand> loadCustomQuickCommands() {
        List<QuickCommand> list = new ArrayList<>();
        TermuxAppSharedPreferences prefs = mActivity.getPreferences();
        if (prefs == null) return list;

        String raw = prefs.getCustomQuickCommandsJson();
        if (TextUtils.isEmpty(raw)) return list;

        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                JSONObject obj = array.optJSONObject(i);
                if (obj == null) continue;
                String label = obj.optString("label", "");
                String cmd = obj.optString("command", "");
                if (!TextUtils.isEmpty(label) && !TextUtils.isEmpty(cmd)) {
                    list.add(new QuickCommand(label, cmd, true, null));
                }
            }
        } catch (JSONException ignored) {
        }
        return list;
    }

    private void saveCustomQuickCommand(String label, String command) {
        TermuxAppSharedPreferences prefs = mActivity.getPreferences();
        if (prefs == null) return;

        JSONArray array;
        try {
            array = new JSONArray(prefs.getCustomQuickCommandsJson());
        } catch (JSONException e) {
            array = new JSONArray();
        }

        try {
            JSONObject obj = new JSONObject();
            obj.put("label", label);
            obj.put("command", command);
            array.put(obj);
            prefs.setCustomQuickCommandsJson(array.toString());
            updateQuickCommandsSection();
        } catch (JSONException ignored) {
        }
    }

    private void confirmDeleteCustomCommand(String label, String command) {
        new AlertDialog.Builder(mActivity)
            .setTitle(R.string.dashboard_custom_command_delete_title)
            .setMessage(mActivity.getString(R.string.dashboard_custom_command_delete_msg, label))
            .setPositiveButton(android.R.string.ok, (d, w) -> {
                TermuxAppSharedPreferences prefs = mActivity.getPreferences();
                if (prefs == null) return;
                try {
                    JSONArray array = new JSONArray(prefs.getCustomQuickCommandsJson());
                    JSONArray updated = new JSONArray();
                    boolean removed = false;
                    for (int i = 0; i < array.length(); i++) {
                        JSONObject obj = array.optJSONObject(i);
                        if (!removed && obj != null
                            && label.equals(obj.optString("label"))
                            && command.equals(obj.optString("command"))) {
                            removed = true;
                            continue;
                        }
                        if (obj != null) updated.put(obj);
                    }
                    prefs.setCustomQuickCommandsJson(updated.toString());
                    updateQuickCommandsSection();
                } catch (JSONException ignored) {
                }
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private void showAddCustomCommandDialog() {
        LinearLayout container = new LinearLayout(mActivity);
        container.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(20 * mActivity.getResources().getDisplayMetrics().density);
        container.setPadding(pad, pad / 2, pad, 0);

        final EditText labelInput = new EditText(mActivity);
        labelInput.setHint(R.string.dashboard_custom_command_label_hint);
        container.addView(labelInput);

        final EditText cmdInput = new EditText(mActivity);
        cmdInput.setHint(R.string.dashboard_custom_command_cmd_hint);
        container.addView(cmdInput);

        new AlertDialog.Builder(mActivity)
            .setTitle(R.string.dashboard_custom_command_title)
            .setView(container)
            .setPositiveButton(R.string.dashboard_custom_command_save, (dialog, which) -> {
                String label = labelInput.getText().toString().trim();
                String cmd = cmdInput.getText().toString().trim();
                if (label.isEmpty() || cmd.isEmpty()) {
                    Toast.makeText(mActivity, R.string.dashboard_custom_command_empty_error, Toast.LENGTH_SHORT).show();
                    return;
                }
                saveCustomQuickCommand(label, cmd);
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private void openSystemDiagnosticsReport() {
        new Thread(() -> {
            String title = mActivity.getString(R.string.about_preference_title);
            StringBuilder aboutString = new StringBuilder();
            aboutString.append(TermuxUtils.getAppInfoMarkdownString(mActivity, TermuxUtils.AppInfoMode.TERMUX_AND_PLUGIN_PACKAGES));
            aboutString.append("\n\n").append(AndroidUtils.getDeviceInfoMarkdownString(mActivity, true));
            aboutString.append("\n\n").append(TermuxUtils.getImportantLinksMarkdownString(mActivity));

            String userActionName = UserAction.ABOUT.getName();
            ReportInfo reportInfo = new ReportInfo(userActionName,
                TermuxConstants.TERMUX_APP.TERMUX_ACTIVITY_NAME, title);
            reportInfo.setReportString(aboutString.toString());
            reportInfo.setReportSaveFileLabelAndPath(userActionName,
                Environment.getExternalStorageDirectory() + "/" +
                    FileUtils.sanitizeFileName(TermuxConstants.TERMUX_APP_NAME + "-" + userActionName + ".log", true, true));

            ReportActivity.startReportActivity(mActivity, reportInfo);
        }).start();
    }
}
