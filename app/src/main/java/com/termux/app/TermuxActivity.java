package com.termux.app;

import com.termux.shared.shell.ShellUtils;
import android.Manifest;
import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.text.TextUtils;
import android.view.ContextMenu;
import android.view.ContextMenu.ContextMenuInfo;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ListView;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.termux.R;
import com.termux.app.activities.HelpActivity;
import com.termux.app.activities.SettingsActivity;
import com.termux.app.api.file.FileReceiverActivity;
import com.termux.app.dashboard.TermuxDashboardController;
import com.termux.app.floating.FloatingAiService;
import com.termux.app.floating.FloatingTerminalService;
import com.termux.app.terminal.TermuxActivityRootView;
import com.termux.app.terminal.TermuxSessionsListViewController;
import com.termux.app.terminal.TermuxTerminalSessionActivityClient;
import com.termux.app.terminal.TermuxTerminalViewClient;
import com.termux.app.widget.WidgetScript;
import com.termux.app.widget.WidgetScriptRepository;
import com.termux.app.terminal.io.TerminalToolbarViewPager;
import com.termux.app.terminal.io.TermuxTerminalExtraKeys;
import com.termux.app.theme.TermuxAppThemeUtils;
import com.termux.shared.activities.ReportActivity;
import com.termux.shared.activity.ActivityUtils;
import com.termux.shared.activity.media.AppCompatActivityUtils;
import com.termux.shared.android.PermissionUtils;
import com.termux.shared.data.DataUtils;
import com.termux.shared.data.IntentUtils;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.TermuxConstants.TERMUX_APP.TERMUX_ACTIVITY;
import com.termux.shared.termux.TermuxLocaleUtils;
import com.termux.shared.termux.TermuxUtils;
import com.termux.shared.termux.crash.TermuxCrashUtils;
import com.termux.shared.termux.extrakeys.ExtraKeysView;
import com.termux.shared.termux.interact.TextInputDialogUtils;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;
import com.termux.shared.termux.settings.properties.TermuxAppSharedProperties;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession;
import com.termux.shared.termux.theme.TermuxThemeUtils;
import com.termux.shared.theme.NightMode;
import com.termux.shared.view.KeyboardUtils;
import com.termux.shared.view.ViewUtils;
import com.termux.terminal.TerminalSession;
import com.termux.terminal.TerminalSessionClient;
import com.termux.view.TerminalView;
import com.termux.view.textselection.TextSelectionCursorController;
import com.termux.view.TerminalViewClient;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;
import androidx.core.os.LocaleListCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.viewpager.widget.ViewPager;

import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import io.github.hafefrock.mcpbase.McpBaseRuntime;
import io.github.hafefrock.mcpbase.McpDashboardSnapshot;
import io.github.hafefrock.mcpbase.server.ServerStatus;

/**
 * A terminal emulator activity.
 * <p/>
 * See
 * <ul>
 * <li>http://www.mongrel-phones.com.au/default/how_to_make_a_local_service_and_bind_to_it_in_android</li>
 * <li>https://code.google.com/p/android/issues/detail?id=6426</li>
 * </ul>
 * about memory leaks.
 */
public final class TermuxActivity extends AppCompatActivity implements ServiceConnection, PreferenceFragmentCompat.OnPreferenceStartFragmentCallback {

    /**
     * The connection to the {@link TermuxService}. Requested in {@link #onCreate(Bundle)} with a call to
     * {@link #bindService(Intent, ServiceConnection, int)}, and obtained and stored in
     * {@link #onServiceConnected(ComponentName, IBinder)}.
     */
    TermuxService mTermuxService;

    /**
     * The {@link TerminalView} shown in  {@link TermuxActivity} that displays the terminal.
     */
    TerminalView mTerminalView;

    /**
     *  The {@link TerminalViewClient} interface implementation to allow for communication between
     *  {@link TerminalView} and {@link TermuxActivity}.
     */
    TermuxTerminalViewClient mTermuxTerminalViewClient;

    /**
     *  The {@link TerminalSessionClient} interface implementation to allow for communication between
     *  {@link TerminalSession} and {@link TermuxActivity}.
     */
    TermuxTerminalSessionActivityClient mTermuxTerminalSessionActivityClient;

    /**
     * Termux app shared preferences manager.
     */
    private TermuxAppSharedPreferences mPreferences;

    /**
     * Termux app SharedProperties loaded from termux.properties
     */
    private TermuxAppSharedProperties mProperties;

    /**
     * The root view of the {@link TermuxActivity}.
     */
    TermuxActivityRootView mTermuxActivityRootView;

    /**
     * The space at the bottom of {@link @mTermuxActivityRootView} of the {@link TermuxActivity}.
     */
    View mTermuxActivityBottomSpaceView;

    /**
     * The terminal extra keys view.
     */
    ExtraKeysView mExtraKeysView;

    /**
     * The client for the {@link #mExtraKeysView}.
     */
    TermuxTerminalExtraKeys mTermuxTerminalExtraKeys;

    /**
     * The termux sessions list controller.
     */
    TermuxSessionsListViewController mTermuxSessionListViewController;

    /**
     * The {@link TermuxActivity} broadcast receiver for various things like terminal style configuration changes.
     */
    private final BroadcastReceiver mTermuxActivityBroadcastReceiver = new TermuxActivityBroadcastReceiver();

    /**
     * The last toast shown, used cancel current toast before showing new in {@link #showToast(String, boolean)}.
     */
    Toast mLastToast;

    /**
     * If between onResume() and onStop(). Note that only one session is in the foreground of the terminal view at the
     * time, so if the session causing a change is not in the foreground it should probably be treated as background.
     */
    private boolean mIsVisible;

    /**
     * If onResume() was called after onCreate().
     */
    private boolean mIsOnResumeAfterOnCreate = false;

    /**
     * If activity was restarted like due to call to {@link #recreate()} after receiving
     * {@link TERMUX_ACTIVITY#ACTION_RELOAD_STYLE}, system dark night mode was changed or activity
     * was killed by android.
     */
    private boolean mIsActivityRecreated = false;

    /**
     * The {@link TermuxActivity} is in an invalid state and must not be run.
     */
    private boolean mIsInvalidState;

    private int mNavBarHeight;

    private float mTerminalToolbarDefaultHeight;


    private static final int CONTEXT_MENU_SELECT_URL_ID = 0;
    private static final int CONTEXT_MENU_SHARE_TRANSCRIPT_ID = 1;
    private static final int CONTEXT_MENU_SHARE_SELECTED_TEXT = 10;
    private static final int CONTEXT_MENU_AUTOFILL_USERNAME = 11;
    private static final int CONTEXT_MENU_AUTOFILL_PASSWORD = 2;
    private static final int CONTEXT_MENU_RESET_TERMINAL_ID = 3;
    private static final int CONTEXT_MENU_KILL_PROCESS_ID = 4;
    private static final int CONTEXT_MENU_TOGGLE_KEEP_SCREEN_ON = 6;
    private static final int CONTEXT_MENU_ASK_AI_ID = 12;
    private static final int CONTEXT_MENU_KEYBOARD_ID = 13;
    private static final int CONTEXT_MENU_EXTRA_KEYS_ID = 14;
    private static final int CONTEXT_MENU_FLOATING_ID = 15;

    private static final String ARG_TERMINAL_TOOLBAR_TEXT_INPUT = "terminal_toolbar_text_input";
    private static final String ARG_ACTIVITY_RECREATED = "activity_recreated";
    private static final String ARG_CURRENT_TAB = "current_tab";

    public static final String EXTRA_OPEN_WORKSPACE_TAB = "com.termux.app.OPEN_WORKSPACE_TAB";
    public static final String EXTRA_OPEN_MCP_TAB = "com.termux.app.OPEN_MCP_TAB";
    public static final String EXTRA_OPEN_AI_TAB = "com.termux.app.OPEN_AI_TAB";
    public static final String EXTRA_OPEN_AI_SETTINGS = "com.termux.app.OPEN_AI_SETTINGS";
    public static final String EXTRA_REQUEST_AI_OVERLAY_PERMISSION = "com.termux.app.REQUEST_AI_OVERLAY_PERMISSION";
    public static final String EXTRA_WIDGET_SCRIPT_PATH = "com.termux.app.WIDGET_SCRIPT_PATH";

    public static final int TAB_DASHBOARD = 0;
    public static final int TAB_WORKSPACE = 1;
    public static final int TAB_SETTINGS = 2;
    public static final int TAB_MCP = 3;
    public static final int TAB_AI = 4;

    private int mCurrentTab = TAB_DASHBOARD;
    private int mTabBeforeAi = TAB_DASHBOARD;
    private static final String ARG_TAB_BEFORE_AI = "tab_before_ai";
    private boolean mTabsInitialized = false;
    private boolean mIsSoftKeyboardVisible = false;

    private View mDashboardView;
    private View mWorkspaceContainer;
    private FrameLayout mAiContainer;
    private boolean mAiViewMounted = false;
    private FrameLayout mMcpContainer;
    private boolean mMcpViewMounted = false;
    private View mSettingsContainer;
    private View mWorkspaceTopBar;
    private TextView mWorkspaceSessionTitle;
    private DrawerLayout mAppDrawer;
    private ImageButton mSettingsTabBackButton;
    private TextView mSettingsTabTitle;
    private TermuxDashboardController mDashboardController;
    private String mAppliedAppTheme;
    private String mAppliedAppLanguage;

    private boolean mIsServiceBound = false;
    private boolean mIsServiceConnecting = false;
    private boolean mBootstrapInProgress = false;
    private boolean mPendingShortcutActionRun = false;
    private boolean mPendingFailsafeSession = false;
    private boolean mPendingAiOverlayPermissionPrompt = false;
    private boolean mPendingOpenAiSettings = false;
    @Nullable
    private String mPendingWidgetScriptPath;
    /** Intent peluncuran, disimpan karena getIntent() dikosongkan sebelum tab disiapkan. */
    @Nullable
    private Intent mLaunchIntent;
    private final List<Runnable> mPendingServiceActions = new ArrayList<>();
    private final List<Runnable> mPendingServiceFailureActions = new ArrayList<>();
    private final Handler mUiHandler = new Handler(Looper.getMainLooper());

    private final ActivityResultLauncher<String> mMcpNotificationPermissionLauncher =
        registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
            McpBaseRuntime.onNotificationPermissionResult(this, granted);
            McpBaseRuntime.startServer(this);
        });

    private static final String LOG_TAG = "TermuxActivity";

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(TermuxLocaleUtils.wrapContext(newBase));
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        Logger.logDebug(LOG_TAG, "onCreate");
        mIsOnResumeAfterOnCreate = true;

        if (savedInstanceState != null)
            mIsActivityRecreated = savedInstanceState.getBoolean(ARG_ACTIVITY_RECREATED, false);

        // Delete ReportInfo serialized object files from cache older than 14 days
        ReportActivity.deleteReportInfoFilesOlderThanXDays(this, 14, false);

        // Load Termux app SharedProperties from disk
        mProperties = TermuxAppSharedProperties.getProperties();
        reloadProperties();

        mAppliedAppLanguage = TermuxLocaleUtils.getSavedLanguage(this);
        setActivityTheme();

        super.onCreate(savedInstanceState);

        setContentView(R.layout.activity_termux);

        // Load termux shared preferences
        // This will also fail if TermuxConstants.TERMUX_PACKAGE_NAME does not equal applicationId
        mPreferences = TermuxAppSharedPreferences.build(this, true);
        if (mPreferences == null) {
            // An AlertDialog should have shown to kill the app, so we don't continue running activity code
            mIsInvalidState = true;
            return;
        }

        setMargins();

        mTermuxActivityRootView = findViewById(R.id.activity_termux_root_view);
        mTermuxActivityRootView.setActivity(this);
        mTermuxActivityBottomSpaceView = findViewById(R.id.activity_termux_bottom_space_view);
        mTermuxActivityRootView.setOnApplyWindowInsetsListener(new TermuxActivityRootView.WindowInsetsListener());

        View content = findViewById(android.R.id.content);
        content.setOnApplyWindowInsetsListener((v, insets) -> {
            mNavBarHeight = insets.getSystemWindowInsetBottom();
            return insets;
        });

        if (mProperties.isUsingFullScreen()) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        }

        setTermuxTerminalViewAndClients();

        setTerminalToolbarView(savedInstanceState);

        setSettingsButtonView();

        setNewSessionButtonView();

        setToggleKeyboardView();

        captureInitialLaunchExtras(getIntent());

        setupThreeTabUi(savedInstanceState);

        registerForContextMenu(mTerminalView);

        FileReceiverActivity.updateFileReceiverActivityComponentsState(this);

        runStartupBootstrapAndMaybeConnect();

        // Send the {@link TermuxConstants#BROADCAST_TERMUX_OPENED} broadcast to notify apps that Termux
        // app has been opened.
        TermuxUtils.sendTermuxOpenedBroadcast(this);
    }

    private void captureInitialLaunchExtras(@Nullable Intent launchIntent) {
        if (launchIntent == null) return;
        mLaunchIntent = launchIntent;
        mPendingShortcutActionRun = !mIsActivityRecreated && Intent.ACTION_RUN.equals(launchIntent.getAction());
        mPendingFailsafeSession = launchIntent.getBooleanExtra(TERMUX_ACTIVITY.EXTRA_FAILSAFE_SESSION, false);
        mPendingAiOverlayPermissionPrompt = launchIntent.getBooleanExtra(EXTRA_REQUEST_AI_OVERLAY_PERMISSION, false);
        mPendingOpenAiSettings = launchIntent.getBooleanExtra(EXTRA_OPEN_AI_SETTINGS, false);
        mPendingWidgetScriptPath = launchIntent.getStringExtra(EXTRA_WIDGET_SCRIPT_PATH);
        setIntent(null);
    }

    private void runStartupBootstrapAndMaybeConnect() {
        mBootstrapInProgress = true;
        TermuxInstaller.setupBootstrapIfNeeded(this, () -> {
            mBootstrapInProgress = false;
            if (isFinishing() || isDestroyed()) return;

            if (mDashboardController != null) {
                mDashboardController.refresh();
            }

            boolean shouldConnectEagerly = TermuxService.isRunning()
                || mCurrentTab == TAB_WORKSPACE
                || mPendingShortcutActionRun
                || !TextUtils.isEmpty(mPendingWidgetScriptPath);

            if (shouldConnectEagerly) {
                ensureTermuxServiceBound(null, null);
            }
        });
    }

    @Override
    public void onStart() {
        super.onStart();

        Logger.logDebug(LOG_TAG, "onStart");

        if (mIsInvalidState) return;

        mIsVisible = true;

        if (mTermuxTerminalSessionActivityClient != null)
            mTermuxTerminalSessionActivityClient.onStart();

        if (mTermuxTerminalViewClient != null)
            mTermuxTerminalViewClient.onStart();

        if (mPreferences.isTerminalMarginAdjustmentEnabled())
            addTermuxActivityRootViewGlobalLayoutListener();

        registerTermuxActivityBroadcastReceiver();
    }

    @Override
    public void onResume() {
        super.onResume();

        if (!TextUtils.equals(mAppliedAppTheme, TermuxAppThemeUtils.getSavedAppTheme(this)) ||
                !TextUtils.equals(mAppliedAppLanguage, TermuxLocaleUtils.getSavedLanguage(this))) {
            recreate();
            return;
        }

        Logger.logVerbose(LOG_TAG, "onResume");

        if (mIsInvalidState) return;

        if (mTermuxTerminalSessionActivityClient != null)
            mTermuxTerminalSessionActivityClient.onResume();

        if (mTermuxTerminalViewClient != null)
            mTermuxTerminalViewClient.onResume();

        // Check if a crash happened on last run of the app or if a plugin crashed and show a
        // notification with the crash details if it did
        TermuxCrashUtils.notifyAppCrashFromCrashLogFile(this, LOG_TAG);

        applyUiNavigationPreferences();
        updateWorkspaceHeader();
        if (mDashboardController != null) {
            mDashboardController.refresh();
        }

        if (mPreferences != null && mPreferences.isFloatingTerminalEnabled()
            && TERMUX_APP.VALUE_FLOATING_MODE_AUTO_LEAVE.equals(mPreferences.getFloatingTerminalMode())) {
            FloatingTerminalService.hideOverlay(this);
        }

        if (mPendingAiOverlayPermissionPrompt) {
            mPendingAiOverlayPermissionPrompt = false;
            launchFloatingAiFromUi();
        }

        mIsOnResumeAfterOnCreate = false;
    }

    @Override
    protected void onStop() {
        super.onStop();

        Logger.logDebug(LOG_TAG, "onStop");

        if (mIsInvalidState) return;

        mIsVisible = false;

        if (mTermuxTerminalSessionActivityClient != null)
            mTermuxTerminalSessionActivityClient.onStop();

        if (mTermuxTerminalViewClient != null)
            mTermuxTerminalViewClient.onStop();

        removeTermuxActivityRootViewGlobalLayoutListener();

        unregisterTermuxActivityBroadcastReceiver();
        getDrawer().closeDrawers();

        if (mPreferences != null && mPreferences.isFloatingTerminalEnabled()
            && !isChangingConfigurations() && !isFinishing()
            && FloatingTerminalService.canDrawOverlays(this)) {
            String mode = mPreferences.getFloatingTerminalMode();
            if (TERMUX_APP.VALUE_FLOATING_MODE_AUTO_LEAVE.equals(mode)
                && mTermuxService != null && !mTermuxService.isTermuxSessionsEmpty()) {
                FloatingTerminalService.showWindow(this);
            } else if (TERMUX_APP.VALUE_FLOATING_MODE_BUBBLE.equals(mode) && !FloatingTerminalService.isRunning()) {
                FloatingTerminalService.showBubble(this);
            }
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();

        Logger.logDebug(LOG_TAG, "onDestroy");

        if (mIsInvalidState) return;

        mUiHandler.removeCallbacksAndMessages(null);
        mPendingServiceActions.clear();
        mPendingServiceFailureActions.clear();

        if (mTermuxService != null) {
            // Do not leave service and session clients with references to activity.
            mTermuxService.unsetTermuxTerminalSessionClient();
            mTermuxService = null;
        }

        if (mIsServiceBound) {
            try {
                unbindService(this);
            } catch (Exception e) {
                // ignore.
            }
            mIsServiceBound = false;
        }
        mIsServiceConnecting = false;
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle savedInstanceState) {
        Logger.logVerbose(LOG_TAG, "onSaveInstanceState");

        super.onSaveInstanceState(savedInstanceState);
        saveTerminalToolbarTextInput(savedInstanceState);
        savedInstanceState.putBoolean(ARG_ACTIVITY_RECREATED, true);
        savedInstanceState.putInt(ARG_CURRENT_TAB, mCurrentTab);
        savedInstanceState.putInt(ARG_TAB_BEFORE_AI, mTabBeforeAi);
    }





    public boolean isTermuxServiceConnecting() {
        return mIsServiceConnecting;
    }

    public void ensureTermuxServiceBound(@Nullable Runnable onReady) {
        ensureTermuxServiceBound(onReady, null);
    }

    public void ensureTermuxServiceBound(@Nullable Runnable onReady, @Nullable Runnable onFailed) {
        if (mIsInvalidState || isFinishing() || isDestroyed()) {
            if (onFailed != null) onFailed.run();
            return;
        }

        if (mTermuxService != null) {
            if (onReady != null) onReady.run();
            return;
        }

        if (onReady != null) {
            mPendingServiceActions.add(onReady);
        }
        if (onFailed != null) {
            mPendingServiceFailureActions.add(onFailed);
        }

        if (mIsServiceConnecting) {
            if (mDashboardController != null) {
                mDashboardController.refresh();
            }
            return;
        }

        try {
            mIsServiceConnecting = true;
            if (mDashboardController != null) {
                mDashboardController.refresh();
            }

            // Start the {@link TermuxService} and make it run regardless of who is bound to it
            Intent serviceIntent = new Intent(this, TermuxService.class);
            startService(serviceIntent);

            // Attempt to bind to the service, this will call the {@link #onServiceConnected(ComponentName, IBinder)}
            // callback if it succeeds.
            if (!bindService(serviceIntent, this, 0)) {
                throw new RuntimeException("bindService() failed");
            }
            mIsServiceBound = true;
        } catch (Exception e) {
            mIsServiceConnecting = false;
            mIsServiceBound = false;
            mPendingServiceActions.clear();
            List<Runnable> failureActions = new ArrayList<>(mPendingServiceFailureActions);
            mPendingServiceFailureActions.clear();
            Logger.logStackTraceWithMessage(LOG_TAG, "TermuxActivity failed to start TermuxService", e);
            Logger.showToast(this,
                getString(e.getMessage() != null && e.getMessage().contains("app is in background") ?
                    R.string.error_termux_service_start_failed_bg : R.string.error_termux_service_start_failed_general),
                true);
            if (mDashboardController != null) {
                mDashboardController.refresh();
            }
            for (Runnable failAction : failureActions) {
                failAction.run();
            }
        }
    }

    public void openNewSessionInWorkspace(boolean isFailSafe, @Nullable String sessionName) {
        ensureTermuxServiceBound(() -> {
            if (mTermuxTerminalSessionActivityClient != null) {
                mTermuxTerminalSessionActivityClient.addNewSession(isFailSafe, sessionName);
            }
            switchToWorkspaceTab();
        }, null);
    }

    public void runCommandInWorkspace(@NonNull String command) {
        if (TextUtils.isEmpty(command)) return;
        ensureTermuxServiceBound(() -> {
            TerminalSession session = getCurrentSession();
            if (session == null || !session.isRunning()) {
                if (mTermuxTerminalSessionActivityClient != null) {
                    mTermuxTerminalSessionActivityClient.addNewSession(false, null);
                }
                switchToWorkspaceTab();
                mUiHandler.postDelayed(() -> {
                    TerminalSession newSession = getCurrentSession();
                    if (newSession != null && newSession.isRunning()) {
                        newSession.write(command + "\n");
                    }
                }, 350);
            } else {
                switchToWorkspaceTab();
                session.write(command + "\n");
            }
        }, null);
    }

    /**
     * Part of the {@link ServiceConnection} interface. The service is bound with
     * {@link #bindService(Intent, ServiceConnection, int)} on demand or at startup, which invokes
     * this callback method.
     */
    @Override
    public void onServiceConnected(ComponentName componentName, IBinder service) {
        Logger.logDebug(LOG_TAG, "onServiceConnected");

        mIsServiceConnecting = false;
        mTermuxService = ((TermuxService.LocalBinder) service).service;
        mTermuxService.setTermuxTerminalSessionClient(mTermuxTerminalSessionActivityClient);

        setTermuxSessionsListView();

        final boolean shortcutActionRun = mPendingShortcutActionRun;
        final boolean launchFailsafe = mPendingFailsafeSession;
        final String widgetScriptPath = mPendingWidgetScriptPath;
        mPendingShortcutActionRun = false;
        mPendingFailsafeSession = false;
        mPendingWidgetScriptPath = null;

        mPendingServiceFailureActions.clear();
        List<Runnable> pendingActions = new ArrayList<>(mPendingServiceActions);
        mPendingServiceActions.clear();
        for (Runnable action : pendingActions) {
            action.run();
        }

        if (!TextUtils.isEmpty(widgetScriptPath)) {
            executeWidgetScriptInWorkspace(widgetScriptPath);
        } else if (shortcutActionRun) {
            if (mTermuxTerminalSessionActivityClient != null) {
                mTermuxTerminalSessionActivityClient.addNewSession(launchFailsafe, null);
            }
        } else if (mTermuxService.isTermuxSessionsEmpty()) {
            if (mCurrentTab == TAB_WORKSPACE) {
                if (mIsVisible) {
                    TermuxInstaller.setupBootstrapIfNeeded(TermuxActivity.this, () -> {
                        if (mTermuxService == null || isFinishing() || isDestroyed()) return; // Activity might have been destroyed.
                        try {
                            if (mTermuxService.isTermuxSessionsEmpty() && mTermuxTerminalSessionActivityClient != null) {
                                mTermuxTerminalSessionActivityClient.addNewSession(launchFailsafe, null);
                            }
                            if (mDashboardController != null) {
                                mDashboardController.runInitialHardwareScanIfNeeded();
                            }
                        } catch (WindowManager.BadTokenException e) {
                            // Activity finished - ignore.
                        }
                    });
                } else {
                    // The service connected while not in foreground - just bail out.
                    finishActivityIfNotFinishing();
                }
            }
        } else {
            mTermuxTerminalSessionActivityClient.setCurrentSession(mTermuxTerminalSessionActivityClient.getCurrentStoredSessionOrLast());
        }

        if (mCurrentTab == TAB_WORKSPACE && mTermuxTerminalViewClient != null) {
            mTermuxTerminalViewClient.onWorkspaceTabShown();
        }

        updateWorkspaceHeader();
        if (mDashboardController != null) {
            mDashboardController.refresh();
        }
    }

    @Override
    public void onServiceDisconnected(ComponentName name) {
        Logger.logDebug(LOG_TAG, "onServiceDisconnected");

        // Respect being stopped from the {@link TermuxService} notification action.
        finishActivityIfNotFinishing();
    }






    private void reloadProperties() {
        mProperties.loadTermuxPropertiesFromDisk();

        if (mTermuxTerminalViewClient != null)
            mTermuxTerminalViewClient.onReloadProperties();
    }



    private void setActivityTheme() {
        mAppliedAppTheme = TermuxAppThemeUtils.getSavedAppTheme(this);
        TermuxAppThemeUtils.applyTermuxActivityTheme(this);
        McpBaseRuntime.syncAppTheme(this, mAppliedAppTheme);

        // Update NightMode.APP_NIGHT_MODE
        TermuxThemeUtils.setAppNightMode(mProperties.getNightMode());

        // Set activity night mode. If NightMode.SYSTEM is set, then android will automatically
        // trigger recreation of activity when uiMode/dark mode configuration is changed so that
        // day or night theme takes affect.
        AppCompatActivityUtils.setNightMode(this, NightMode.getAppNightMode().getName(), true);
    }

    private void setMargins() {
        RelativeLayout relativeLayout = findViewById(R.id.activity_termux_root_relative_layout);
        int marginHorizontal = mProperties.getTerminalMarginHorizontal();
        int marginVertical = mProperties.getTerminalMarginVertical();
        ViewUtils.setLayoutMarginsInDp(relativeLayout, marginHorizontal, marginVertical, marginHorizontal, marginVertical);
    }



    public void addTermuxActivityRootViewGlobalLayoutListener() {
        getTermuxActivityRootView().getViewTreeObserver().addOnGlobalLayoutListener(getTermuxActivityRootView());
    }

    public void removeTermuxActivityRootViewGlobalLayoutListener() {
        if (getTermuxActivityRootView() != null)
            getTermuxActivityRootView().getViewTreeObserver().removeOnGlobalLayoutListener(getTermuxActivityRootView());
    }



    private void setTermuxTerminalViewAndClients() {
        // Set termux terminal view and session clients
        mTermuxTerminalSessionActivityClient = new TermuxTerminalSessionActivityClient(this);
        mTermuxTerminalViewClient = new TermuxTerminalViewClient(this, mTermuxTerminalSessionActivityClient);

        // Set termux terminal view
        mTerminalView = findViewById(R.id.terminal_view);
        mTerminalView.setTerminalViewClient(mTermuxTerminalViewClient);

        if (mTermuxTerminalViewClient != null)
            mTermuxTerminalViewClient.onCreate();

        if (mTermuxTerminalSessionActivityClient != null)
            mTermuxTerminalSessionActivityClient.onCreate();
    }

    private void setTermuxSessionsListView() {
        ListView termuxSessionsListView = findViewById(R.id.terminal_sessions_list);
        mTermuxSessionListViewController = new TermuxSessionsListViewController(this, mTermuxService.getTermuxSessions());
        termuxSessionsListView.setAdapter(mTermuxSessionListViewController);
        termuxSessionsListView.setOnItemClickListener(mTermuxSessionListViewController);
        termuxSessionsListView.setOnItemLongClickListener(mTermuxSessionListViewController);
    }



    private void setTerminalToolbarView(Bundle savedInstanceState) {
        mTermuxTerminalExtraKeys = new TermuxTerminalExtraKeys(this, mTerminalView,
            mTermuxTerminalViewClient, mTermuxTerminalSessionActivityClient);

        final ViewPager terminalToolbarViewPager = getTerminalToolbarViewPager();
        if (mPreferences.shouldShowTerminalToolbar()) terminalToolbarViewPager.setVisibility(View.VISIBLE);

        ViewGroup.LayoutParams layoutParams = terminalToolbarViewPager.getLayoutParams();
        mTerminalToolbarDefaultHeight = layoutParams.height;

        setTerminalToolbarHeight();

        String savedTextInput = null;
        if (savedInstanceState != null)
            savedTextInput = savedInstanceState.getString(ARG_TERMINAL_TOOLBAR_TEXT_INPUT);

        terminalToolbarViewPager.setAdapter(new TerminalToolbarViewPager.PageAdapter(this, savedTextInput));
        terminalToolbarViewPager.addOnPageChangeListener(new TerminalToolbarViewPager.OnPageChangeListener(this, terminalToolbarViewPager));
    }

    private void setTerminalToolbarHeight() {
        final ViewPager terminalToolbarViewPager = getTerminalToolbarViewPager();
        if (terminalToolbarViewPager == null) return;

        ViewGroup.LayoutParams layoutParams = terminalToolbarViewPager.getLayoutParams();
        layoutParams.height = Math.round(mTerminalToolbarDefaultHeight *
            (mTermuxTerminalExtraKeys.getExtraKeysInfo() == null ? 0 : mTermuxTerminalExtraKeys.getExtraKeysInfo().getMatrix().length) *
            mProperties.getTerminalToolbarHeightScaleFactor());
        terminalToolbarViewPager.setLayoutParams(layoutParams);
    }

    public void toggleTerminalToolbar() {
        final ViewPager terminalToolbarViewPager = getTerminalToolbarViewPager();
        if (terminalToolbarViewPager == null) return;

        final boolean showNow = mPreferences.toogleShowTerminalToolbar();
        Logger.showToast(this, (showNow ? getString(R.string.msg_enabling_terminal_toolbar) : getString(R.string.msg_disabling_terminal_toolbar)), true);
        terminalToolbarViewPager.setVisibility(showNow ? View.VISIBLE : View.GONE);
        if (showNow && isTerminalToolbarTextInputViewSelected()) {
            // Focus the text input view if just revealed.
            findViewById(R.id.terminal_toolbar_text_input).requestFocus();
        }
    }

    private void saveTerminalToolbarTextInput(Bundle savedInstanceState) {
        if (savedInstanceState == null) return;

        final EditText textInputView = findViewById(R.id.terminal_toolbar_text_input);
        if (textInputView != null) {
            String textInput = textInputView.getText().toString();
            if (!textInput.isEmpty()) savedInstanceState.putString(ARG_TERMINAL_TOOLBAR_TEXT_INPUT, textInput);
        }
    }



    private void setSettingsButtonView() {
        ImageButton settingsButton = findViewById(R.id.settings_button);
        settingsButton.setOnClickListener(v -> {
            getDrawer().closeDrawers();
            switchTab(TAB_SETTINGS);
        });
    }

    private void setNewSessionButtonView() {
        View newSessionButton = findViewById(R.id.new_session_button);
        newSessionButton.setOnClickListener(v -> mTermuxTerminalSessionActivityClient.addNewSession(false, null));
        newSessionButton.setOnLongClickListener(v -> {
            TextInputDialogUtils.textInput(TermuxActivity.this, R.string.title_create_named_session, null,
                R.string.action_create_named_session_confirm, text -> mTermuxTerminalSessionActivityClient.addNewSession(false, text),
                R.string.action_new_session_failsafe, text -> mTermuxTerminalSessionActivityClient.addNewSession(true, text),
                -1, null, null);
            return true;
        });
    }

    private void setToggleKeyboardView() {
        findViewById(R.id.toggle_keyboard_button).setOnClickListener(v -> {
            mTermuxTerminalViewClient.onToggleSoftKeyboardRequest();
            getDrawer().closeDrawers();
        });

        findViewById(R.id.toggle_keyboard_button).setOnLongClickListener(v -> {
            toggleTerminalToolbar();
            return true;
        });
    }

    private void setupThreeTabUi(Bundle savedInstanceState) {
        mDashboardView = findViewById(R.id.tab_dashboard_container);
        mWorkspaceContainer = findViewById(R.id.tab_workspace_container);
        mAiContainer = findViewById(R.id.tab_ai_container);
        mMcpContainer = findViewById(R.id.tab_mcp_container);
        mSettingsContainer = findViewById(R.id.tab_settings_container);
        mWorkspaceTopBar = findViewById(R.id.workspace_top_bar);
        mWorkspaceSessionTitle = findViewById(R.id.workspace_session_title);
        mSettingsTabBackButton = findViewById(R.id.settings_tab_back_button);
        mSettingsTabTitle = findViewById(R.id.settings_tab_title);

        mDashboardController = new TermuxDashboardController(this);
        mDashboardController.initViews();

        setupWorkspaceTopBar();
        setupSettingsTab(savedInstanceState);

        setupAppSidebar();

        int initialTab;
        if (savedInstanceState != null) {
            initialTab = savedInstanceState.getInt(ARG_CURRENT_TAB, TAB_DASHBOARD);
        } else {
            Intent launchIntent = mLaunchIntent;
            boolean launchedFromShortcut = launchIntent != null && Intent.ACTION_RUN.equals(launchIntent.getAction());
            boolean openWorkspaceExtra = launchIntent != null && launchIntent.getBooleanExtra(EXTRA_OPEN_WORKSPACE_TAB, false);
            boolean openMcpExtra = launchIntent != null && launchIntent.getBooleanExtra(EXTRA_OPEN_MCP_TAB, false);
            boolean openAiExtra = launchIntent != null && launchIntent.getBooleanExtra(EXTRA_OPEN_AI_TAB, false);
            if (openAiExtra) {
                initialTab = TAB_AI;
            } else if (openMcpExtra) {
                initialTab = TAB_MCP;
            } else if (launchedFromShortcut || openWorkspaceExtra || TERMUX_APP.VALUE_START_SCREEN_WORKSPACE.equals(mPreferences.getStartScreen())) {
                initialTab = TAB_WORKSPACE;
            } else {
                initialTab = TAB_DASHBOARD;
            }
        }

        applyUiNavigationPreferences();
        switchTab(initialTab);
        if (savedInstanceState != null) {
            mTabBeforeAi = savedInstanceState.getInt(ARG_TAB_BEFORE_AI, TAB_DASHBOARD);
        }
        mTabsInitialized = true;
        if (mPendingOpenAiSettings) {
            mPendingOpenAiSettings = false;
            openAiSettingsInTab();
        }
    }

    /**
     * Sidebar aplikasi, satu untuk semua layar. Di Terminal bisa digeser dari tepi kiri; di layar
     * lain hanya lewat tombol menu agar tidak bentrok dengan gestur "kembali" Android.
     */
    private void setupAppSidebar() {
        mAppDrawer = findViewById(R.id.app_drawer);
        // Laci sesi lama tidak dipakai lagi; daftar sesinya ada di sidebar.
        ((DrawerLayout) findViewById(R.id.drawer_layout))
            .setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_CLOSED);
        AppSidebarSessions sessions = new AppSidebarSessions(this, mAppDrawer);
        mAppDrawer.addDrawerListener(new DrawerLayout.SimpleDrawerListener() {
            @Override
            public void onDrawerStateChanged(int newState) {
                if (newState == DrawerLayout.STATE_IDLE) {
                    updateSidebarLock();
                    return;
                }
                if (!mAppDrawer.isDrawerOpen(Gravity.LEFT)) {
                    onSidebarShowing();
                    sessions.onSidebarShowing(mCurrentTab == TAB_WORKSPACE);
                }
            }
        });
        updateSidebarLock();

        findViewById(R.id.dashboard_menu_button).setOnClickListener(v -> openAppSidebar());
        findViewById(R.id.settings_menu_button).setOnClickListener(v -> openAppSidebar());

        bindSidebarTab(R.id.sidebar_dashboard, TAB_DASHBOARD);
        bindSidebarTab(R.id.sidebar_terminal, TAB_WORKSPACE);
        bindSidebarTab(R.id.sidebar_ai, TAB_AI);
        bindSidebarTab(R.id.sidebar_mcp, TAB_MCP);
        bindSidebarTab(R.id.sidebar_settings, TAB_SETTINGS);
    }

    private void updateSidebarLock() {
        if (mAppDrawer == null) return;
        boolean swipeable = mCurrentTab == TAB_WORKSPACE || mAppDrawer.isDrawerOpen(Gravity.LEFT);
        mAppDrawer.setDrawerLockMode(swipeable
            ? DrawerLayout.LOCK_MODE_UNLOCKED : DrawerLayout.LOCK_MODE_LOCKED_CLOSED);
    }

    private void onSidebarShowing() {
        View focused = getCurrentFocus();
        if (focused != null) {
            KeyboardUtils.hideSoftKeyboard(this, focused);
        }
        findViewById(R.id.sidebar_dashboard).setSelected(mCurrentTab == TAB_DASHBOARD);
        findViewById(R.id.sidebar_terminal).setSelected(mCurrentTab == TAB_WORKSPACE);
        findViewById(R.id.sidebar_ai).setSelected(mCurrentTab == TAB_AI);
        findViewById(R.id.sidebar_mcp).setSelected(mCurrentTab == TAB_MCP);
        findViewById(R.id.sidebar_settings).setSelected(mCurrentTab == TAB_SETTINGS);
    }

    private void bindSidebarTab(int viewId, int tab) {
        findViewById(viewId).setOnClickListener(v -> {
            mAppDrawer.closeDrawers();
            if (tab == TAB_SETTINGS && mCurrentTab == TAB_SETTINGS) {
                resetSettingsTabToRoot();
            } else if (tab != mCurrentTab) {
                switchTab(tab);
            }
        });
    }

    public void openAppSidebar() {
        if (mAppDrawer != null) mAppDrawer.openDrawer(Gravity.LEFT);
    }

    @SuppressLint("RtlHardcoded")
    private void setupWorkspaceTopBar() {
        View menuBtn = findViewById(R.id.workspace_menu_button);
        if (menuBtn != null) {
            menuBtn.setOnClickListener(v -> openAppSidebar());
        }

        View newSessionBtn = findViewById(R.id.workspace_new_session_button);
        if (newSessionBtn != null) {
            newSessionBtn.setOnClickListener(v -> {
                if (mTermuxTerminalSessionActivityClient != null) {
                    mTermuxTerminalSessionActivityClient.addNewSession(false, null);
                }
            });
            newSessionBtn.setOnLongClickListener(v -> {
                TextInputDialogUtils.textInput(TermuxActivity.this, R.string.title_create_named_session, null,
                    R.string.action_create_named_session_confirm, text -> mTermuxTerminalSessionActivityClient.addNewSession(false, text),
                    R.string.action_new_session_failsafe, text -> mTermuxTerminalSessionActivityClient.addNewSession(true, text),
                    -1, null, null);
                return true;
            });
        }

        View moreBtn = findViewById(R.id.workspace_more_button);
        if (moreBtn != null) {
            moreBtn.setOnClickListener(v -> {
                if (mTerminalView != null) {
                    // Menutup seleksi menyimpan teksnya untuk "Tanya AI" dan "Bagikan teks".
                    if (mTerminalView.isSelectingText()) {
                        mTerminalView.stopTextSelectionMode();
                    } else {
                        mTerminalView.unsetStoredSelectedText();
                    }
                    mTerminalView.showContextMenu();
                }
            });
        }
    }

    private void setupSettingsTab(Bundle savedInstanceState) {
        if (savedInstanceState == null && getSupportFragmentManager().findFragmentById(R.id.settings_container) == null) {
            getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.settings_container, new SettingsActivity.RootPreferencesFragment())
                .commit();
        }

        if (mSettingsTabBackButton != null) {
            mSettingsTabBackButton.setOnClickListener(v -> {
                if (getSupportFragmentManager().getBackStackEntryCount() > 0) {
                    getSupportFragmentManager().popBackStack();
                }
            });
        }

        getSupportFragmentManager().addOnBackStackChangedListener(this::updateSettingsTabHeader);
        updateSettingsTabHeader();
    }

    private void resetSettingsTabToRoot() {
        FragmentManager fm = getSupportFragmentManager();
        if (!fm.isStateSaved() && fm.getBackStackEntryCount() > 0) {
            fm.popBackStack(null, FragmentManager.POP_BACK_STACK_INCLUSIVE);
        }
    }

    private void updateSettingsTabHeader() {
        int backStackCount = getSupportFragmentManager().getBackStackEntryCount();
        if (mSettingsTabBackButton != null) {
            mSettingsTabBackButton.setVisibility(backStackCount > 0 ? View.VISIBLE : View.GONE);
        }
        if (mSettingsTabTitle != null) {
            if (backStackCount > 0) {
                CharSequence title = getSupportFragmentManager().getBackStackEntryAt(backStackCount - 1).getBreadCrumbTitle();
                mSettingsTabTitle.setText(!TextUtils.isEmpty(title) ? title : getString(R.string.tab_settings));
            } else {
                mSettingsTabTitle.setText(R.string.tab_settings);
            }
        }
    }

    @Override
    public boolean onPreferenceStartFragment(@NonNull PreferenceFragmentCompat caller, @NonNull Preference pref) {
        if (pref.getFragment() == null) return false;
        final Bundle args = pref.getExtras();
        final Fragment fragment = getSupportFragmentManager().getFragmentFactory().instantiate(
            getClassLoader(), pref.getFragment());
        fragment.setArguments(args);
        fragment.setTargetFragment(caller, 0);
        getSupportFragmentManager().beginTransaction()
            .replace(R.id.settings_container, fragment)
            .setBreadCrumbTitle(pref.getTitle())
            .addToBackStack(null)
            .commit();
        return true;
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && Intent.ACTION_RUN.equals(intent.getAction())) {
            boolean isFailSafe = intent.getBooleanExtra(TERMUX_ACTIVITY.EXTRA_FAILSAFE_SESSION, false);
            openNewSessionInWorkspace(isFailSafe, null);
        } else if (intent != null && intent.hasExtra(EXTRA_WIDGET_SCRIPT_PATH)) {
            String path = intent.getStringExtra(EXTRA_WIDGET_SCRIPT_PATH);
            if (!TextUtils.isEmpty(path)) {
                ensureTermuxServiceBound(() -> executeWidgetScriptInWorkspace(path), null);
            } else {
                switchTab(TAB_WORKSPACE);
            }
        } else if (intent != null && intent.getBooleanExtra(EXTRA_OPEN_WORKSPACE_TAB, false)) {
            switchTab(TAB_WORKSPACE);
        } else if (intent != null && intent.getBooleanExtra(EXTRA_OPEN_AI_TAB, false)) {
            switchTab(TAB_AI);
            if (intent.getBooleanExtra(EXTRA_REQUEST_AI_OVERLAY_PERMISSION, false)) {
                launchFloatingAiFromUi();
            }
        } else if (intent != null && intent.getBooleanExtra(EXTRA_OPEN_AI_SETTINGS, false)) {
            openAiSettingsInTab();
        } else if (intent != null && intent.getBooleanExtra(EXTRA_OPEN_MCP_TAB, false)) {
            switchTab(TAB_MCP);
        }
    }

    public void openAiSettingsInTab() {
        switchTab(TAB_SETTINGS);
        FragmentManager fm = getSupportFragmentManager();
        if (fm.isStateSaved()) return;
        Fragment existing = fm.findFragmentById(R.id.settings_container);
        if (existing instanceof com.termux.app.ai.AiSettingsFragment) return;
        fm.beginTransaction()
            .replace(R.id.settings_container, new com.termux.app.ai.AiSettingsFragment())
            .setBreadCrumbTitle(getString(R.string.pref_ai_entry_title))
            .addToBackStack(null)
            .commit();
    }

    public void executeWidgetScriptInWorkspace(@NonNull String scriptPath) {
        if (mTermuxService == null || mTermuxTerminalSessionActivityClient == null) return;
        WidgetScript script = WidgetScriptRepository.findByPath(scriptPath);
        if (script == null) {
            showToast(getString(R.string.widget_script_missing), false);
            return;
        }
        WidgetScriptRepository.ensureExecutable(script.file);
        TermuxSession session = mTermuxService.createTermuxSession(
            script.file.getAbsolutePath(),
            null,
            null,
            TermuxConstants.TERMUX_HOME_DIR_PATH,
            false,
            script.name
        );
        if (session != null && session.getTerminalSession() != null) {
            mTermuxTerminalSessionActivityClient.setCurrentSession(session.getTerminalSession());
        }
        switchTab(TAB_WORKSPACE);
    }

    public void switchToWorkspaceTab() {
        switchTab(TAB_WORKSPACE);
    }

    public void switchToAiTab() {
        switchTab(TAB_AI);
    }

    public void switchToMcpTab() {
        switchTab(TAB_MCP);
    }

    private void ensureAiViewMounted() {
        if (mAiViewMounted || mAiContainer == null) return;
        mAiViewMounted = true;
        View aiComposeView = McpBaseRuntime.createAiTabComposeView(this, this::openAppSidebar);
        mAiContainer.addView(aiComposeView, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ));
    }

    private void ensureMcpViewMounted() {
        if (mMcpViewMounted || mMcpContainer == null) return;
        mMcpViewMounted = true;
        View mcpComposeView = McpBaseRuntime.createMcpTabComposeView(this, this::openAppSidebar);
        mMcpContainer.addView(mcpComposeView, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ));
    }

    public void switchTab(int tab) {
        int previousTab = mCurrentTab;
        mCurrentTab = tab;
        updateSidebarLock();
        if (tab == TAB_AI && previousTab != TAB_AI) {
            mTabBeforeAi = previousTab;
        }

        if (mTabsInitialized && ((previousTab == TAB_SETTINGS && tab != TAB_SETTINGS)
            || (previousTab != TAB_SETTINGS && tab == TAB_SETTINGS))) {
            resetSettingsTabToRoot();
        }

        if (tab == TAB_AI) {
            ensureAiViewMounted();
        } else if (tab == TAB_MCP) {
            ensureMcpViewMounted();
        }

        if (mDashboardView != null) {
            mDashboardView.setVisibility(tab == TAB_DASHBOARD ? View.VISIBLE : View.GONE);
        }
        if (mWorkspaceContainer != null) {
            mWorkspaceContainer.setVisibility(tab == TAB_WORKSPACE ? View.VISIBLE : View.GONE);
        }
        if (mAiContainer != null) {
            mAiContainer.setVisibility(tab == TAB_AI ? View.VISIBLE : View.GONE);
        }
        if (mMcpContainer != null) {
            mMcpContainer.setVisibility(tab == TAB_MCP ? View.VISIBLE : View.GONE);
        }
        if (mSettingsContainer != null) {
            mSettingsContainer.setVisibility(tab == TAB_SETTINGS ? View.VISIBLE : View.GONE);
        }

        if (tab != TAB_WORKSPACE) {
            getDrawer().closeDrawers();
            if (mTerminalView != null) {
                KeyboardUtils.hideSoftKeyboard(this, mTerminalView);
            }
            mIsSoftKeyboardVisible = false;
        } else {
            if (mTerminalView != null) {
                mTerminalView.onScreenUpdated();
            }
            if (mTermuxTerminalViewClient != null) {
                mTermuxTerminalViewClient.onWorkspaceTabShown();
            }
            if (mTabsInitialized) {
                if (mTermuxService == null) {
                    if (!mBootstrapInProgress) {
                        ensureTermuxServiceBound(null, null);
                    }
                } else if (mTermuxService.isTermuxSessionsEmpty() && mTermuxTerminalSessionActivityClient != null) {
                    mTermuxTerminalSessionActivityClient.addNewSession(false, null);
                }
            }
        }

        if (tab == TAB_DASHBOARD && mDashboardController != null) {
            mDashboardController.refresh();
        }

        updateWorkspaceHeader();
    }

    public boolean isWorkspaceTabActive() {
        return mCurrentTab == TAB_WORKSPACE;
    }

    public void onUiNavigationPreferencesChanged() {
        applyUiNavigationPreferences();
        if (mDashboardController != null) {
            mDashboardController.refresh();
        }
    }

    private void applyUiNavigationPreferences() {
        if (mWorkspaceTopBar != null && mPreferences != null) {
            mWorkspaceTopBar.setVisibility(mPreferences.shouldShowWorkspaceHeader() ? View.VISIBLE : View.GONE);
            TextSelectionCursorController.sMoreEnabled = !mPreferences.shouldShowWorkspaceHeader();
        }
    }

    public void launchFloatingTerminalFromUi() {
        if (!FloatingTerminalService.canDrawOverlays(this)) {
            new AlertDialog.Builder(this)
                .setTitle(R.string.floating_permission_title)
                .setMessage(R.string.floating_permission_message)
                .setPositiveButton(R.string.floating_permission_open_settings, (d, w) ->
                    FloatingTerminalService.openOverlayPermissionSettings(this))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
            return;
        }
        ensureTermuxServiceBound(() -> {
            if (mTermuxService != null && mTermuxService.isTermuxSessionsEmpty()
                && mTermuxTerminalSessionActivityClient != null) {
                mTermuxTerminalSessionActivityClient.addNewSession(false, null);
            }
            FloatingTerminalService.showWindow(this);
            moveTaskToBack(true);
        }, null);
    }

    public void launchFloatingAiFromUi() {
        if (!FloatingTerminalService.canDrawOverlays(this)) {
            new AlertDialog.Builder(this)
                .setTitle(R.string.floating_permission_title)
                .setMessage(R.string.floating_ai_permission_message)
                .setPositiveButton(R.string.floating_permission_open_settings, (d, w) ->
                    FloatingTerminalService.openOverlayPermissionSettings(this))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
            return;
        }
        FloatingAiService.showWindow(this);
        moveTaskToBack(true);
    }

    public void onSoftKeyboardVisibilityChanged(boolean visible) {
        if (mIsSoftKeyboardVisible != visible) {
            mIsSoftKeyboardVisible = visible;
        }
    }

    public void updateWorkspaceHeader() {
        if (mWorkspaceSessionTitle == null) return;
        TerminalSession session = getCurrentSession();
        if (session == null) {
            mWorkspaceSessionTitle.setText(R.string.workspace_no_session);
            return;
        }

        String name = session.mSessionName;
        String title = session.getTitle();
        int idx = mTermuxService != null ? mTermuxService.getIndexOfSession(session) : -1;
        String prefix = idx >= 0 ? "#" + (idx + 1) + " • " : "";
        String label = !TextUtils.isEmpty(name) ? name : (!TextUtils.isEmpty(title) ? title : "bash");
        mWorkspaceSessionTitle.setText(prefix + label);
    }





    @SuppressLint("RtlHardcoded")
    @Override
    public void onBackPressed() {
        if (mAppDrawer != null && mAppDrawer.isDrawerOpen(Gravity.LEFT)) {
            mAppDrawer.closeDrawers();
        } else if (getDrawer().isDrawerOpen(Gravity.LEFT)) {
            getDrawer().closeDrawers();
        } else if (mCurrentTab == TAB_AI) {
            switchTab(mTabBeforeAi);
        } else if (mCurrentTab == TAB_SETTINGS && getSupportFragmentManager().getBackStackEntryCount() > 0) {
            getSupportFragmentManager().popBackStack();
        } else if (mCurrentTab != TAB_DASHBOARD) {
            switchTab(TAB_DASHBOARD);
        } else {
            finishActivityIfNotFinishing();
        }
    }

    public void finishActivityIfNotFinishing() {
        // prevent duplicate calls to finish() if called from multiple places
        if (!TermuxActivity.this.isFinishing()) {
            finish();
        }
    }

    /** Show a toast and dismiss the last one if still visible. */
    public void showToast(String text, boolean longDuration) {
        if (text == null || text.isEmpty()) return;
        if (mLastToast != null) mLastToast.cancel();
        mLastToast = Toast.makeText(TermuxActivity.this, text, longDuration ? Toast.LENGTH_LONG : Toast.LENGTH_SHORT);
        mLastToast.setGravity(Gravity.TOP, 0, 0);
        mLastToast.show();
    }



    @Override
    public void onCreateContextMenu(ContextMenu menu, View v, ContextMenuInfo menuInfo) {
        TerminalSession currentSession = getCurrentSession();
        if (currentSession == null) return;

        boolean autoFillEnabled = mTerminalView.isAutoFillEnabled();

        menu.add(Menu.NONE, CONTEXT_MENU_ASK_AI_ID, Menu.NONE, R.string.action_ask_ai);
        menu.add(Menu.NONE, CONTEXT_MENU_KEYBOARD_ID, Menu.NONE, R.string.workspace_keyboard_desc);
        menu.add(Menu.NONE, CONTEXT_MENU_EXTRA_KEYS_ID, Menu.NONE, R.string.action_toggle_extra_keys);
        if (mPreferences.isFloatingTerminalEnabled())
            menu.add(Menu.NONE, CONTEXT_MENU_FLOATING_ID, Menu.NONE, R.string.workspace_float_desc);
        menu.add(Menu.NONE, CONTEXT_MENU_SELECT_URL_ID, Menu.NONE, R.string.action_select_url);
        menu.add(Menu.NONE, CONTEXT_MENU_SHARE_TRANSCRIPT_ID, Menu.NONE, R.string.action_share_transcript);
        if (!DataUtils.isNullOrEmpty(mTerminalView.getStoredSelectedText()))
            menu.add(Menu.NONE, CONTEXT_MENU_SHARE_SELECTED_TEXT, Menu.NONE, R.string.action_share_selected_text);
        if (autoFillEnabled)
            menu.add(Menu.NONE, CONTEXT_MENU_AUTOFILL_USERNAME, Menu.NONE, R.string.action_autofill_username);
        if (autoFillEnabled)
            menu.add(Menu.NONE, CONTEXT_MENU_AUTOFILL_PASSWORD, Menu.NONE, R.string.action_autofill_password);
        menu.add(Menu.NONE, CONTEXT_MENU_RESET_TERMINAL_ID, Menu.NONE, R.string.action_reset_terminal);
        menu.add(Menu.NONE, CONTEXT_MENU_KILL_PROCESS_ID, Menu.NONE, getResources().getString(R.string.action_kill_process, getCurrentSession().getPid())).setEnabled(currentSession.isRunning());
        menu.add(Menu.NONE, CONTEXT_MENU_TOGGLE_KEEP_SCREEN_ON, Menu.NONE, R.string.action_toggle_keep_screen_on).setCheckable(true).setChecked(mPreferences.shouldKeepScreenOn());
    }

    /** Hook system menu to show context menu instead. */
    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        mTerminalView.showContextMenu();
        return false;
    }

    @Override
    public boolean onContextItemSelected(MenuItem item) {
        TerminalSession session = getCurrentSession();

        switch (item.getItemId()) {
            case CONTEXT_MENU_ASK_AI_ID:
                askAiAboutTerminal(session);
                return true;
            case CONTEXT_MENU_KEYBOARD_ID:
                mTermuxTerminalViewClient.onToggleSoftKeyboardRequest();
                return true;
            case CONTEXT_MENU_EXTRA_KEYS_ID:
                toggleTerminalToolbar();
                return true;
            case CONTEXT_MENU_FLOATING_ID:
                launchFloatingTerminalFromUi();
                return true;
            case CONTEXT_MENU_SELECT_URL_ID:
                mTermuxTerminalViewClient.showUrlSelection();
                return true;
            case CONTEXT_MENU_SHARE_TRANSCRIPT_ID:
                mTermuxTerminalViewClient.shareSessionTranscript();
                return true;
            case CONTEXT_MENU_SHARE_SELECTED_TEXT:
                mTermuxTerminalViewClient.shareSelectedText();
                return true;
            case CONTEXT_MENU_AUTOFILL_USERNAME:
                mTerminalView.requestAutoFillUsername();
                return true;
            case CONTEXT_MENU_AUTOFILL_PASSWORD:
                mTerminalView.requestAutoFillPassword();
                return true;
            case CONTEXT_MENU_RESET_TERMINAL_ID:
                onResetTerminalSession(session);
                return true;
            case CONTEXT_MENU_KILL_PROCESS_ID:
                showKillSessionDialog(session);
                return true;
            case CONTEXT_MENU_TOGGLE_KEEP_SCREEN_ON:
                toggleKeepScreenOn();
                return true;
            default:
                return super.onContextItemSelected(item);
        }
    }

    @Override
    public void onContextMenuClosed(Menu menu) {
        super.onContextMenuClosed(menu);
        // onContextMenuClosed() is triggered twice if back button is pressed to dismiss instead of tap for some reason
        mTerminalView.onContextMenuClosed(menu);
    }

    /** Membuka chat AI baru dengan teks terminal sebagai draf; pengguna yang memutuskan mengirim. */
    private void askAiAboutTerminal(TerminalSession session) {
        String text = mTerminalView.getStoredSelectedText();
        if (TextUtils.isEmpty(text) && session != null) {
            String transcript = ShellUtils.getTerminalSessionTranscriptText(session, true, true);
            if (transcript != null) {
                String[] lines = transcript.trim().split("\n");
                text = TextUtils.join("\n",
                    Arrays.copyOfRange(lines, Math.max(0, lines.length - 40), lines.length));
            }
        }
        if (TextUtils.isEmpty(text)) return;
        McpBaseRuntime.draftAiChat(this, getString(R.string.ask_ai_terminal_prefix) + "\n" + text);
        switchToAiTab();
    }

    private void showKillSessionDialog(TerminalSession session) {
        if (session == null) return;

        final AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setIcon(android.R.drawable.ic_dialog_alert);
        b.setMessage(R.string.title_confirm_kill_process);
        b.setPositiveButton(android.R.string.yes, (dialog, id) -> {
            dialog.dismiss();
            session.finishIfRunning();
        });
        b.setNegativeButton(android.R.string.no, null);
        b.show();
    }

    private void onResetTerminalSession(TerminalSession session) {
        if (session != null) {
            session.reset();
            showToast(getResources().getString(R.string.msg_terminal_reset), true);

            if (mTermuxTerminalSessionActivityClient != null)
                mTermuxTerminalSessionActivityClient.onResetTerminalSession();
        }
    }

    private void showStylingDialog() {
        Intent stylingIntent = new Intent();
        stylingIntent.setClassName(TermuxConstants.TERMUX_STYLING_PACKAGE_NAME, TermuxConstants.TERMUX_STYLING_APP.TERMUX_STYLING_ACTIVITY_NAME);
        try {
            startActivity(stylingIntent);
        } catch (ActivityNotFoundException | IllegalArgumentException e) {
            // The startActivity() call is not documented to throw IllegalArgumentException.
            // However, crash reporting shows that it sometimes does, so catch it here.
            new AlertDialog.Builder(this).setMessage(getString(R.string.error_styling_not_installed))
                .setPositiveButton(R.string.action_styling_install,
                    (dialog, which) -> ActivityUtils.startActivity(this, new Intent(Intent.ACTION_VIEW, Uri.parse(TermuxConstants.TERMUX_STYLING_FDROID_PACKAGE_URL))))
                .setNegativeButton(android.R.string.cancel, null).show();
        }
    }
    private void toggleKeepScreenOn() {
        if (mTerminalView.getKeepScreenOn()) {
            mTerminalView.setKeepScreenOn(false);
            mPreferences.setKeepScreenOn(false);
        } else {
            mTerminalView.setKeepScreenOn(true);
            mPreferences.setKeepScreenOn(true);
        }
    }



    /**
     * For processes to access primary external storage (/sdcard, /storage/emulated/0, ~/storage/shared),
     * termux needs to be granted legacy WRITE_EXTERNAL_STORAGE or MANAGE_EXTERNAL_STORAGE permissions
     * if targeting targetSdkVersion 30 (android 11) and running on sdk 30 (android 11) and higher.
     */
    public void requestStoragePermission(boolean isPermissionCallback) {
        new Thread() {
            @Override
            public void run() {
                // Do not ask for permission again
                int requestCode = isPermissionCallback ? -1 : PermissionUtils.REQUEST_GRANT_STORAGE_PERMISSION;

                // If permission is granted, then also setup storage symlinks.
                if(PermissionUtils.checkAndRequestLegacyOrManageExternalStoragePermission(
                    TermuxActivity.this, requestCode, !isPermissionCallback)) {
                    if (isPermissionCallback)
                        Logger.logInfoAndShowToast(TermuxActivity.this, LOG_TAG,
                            getString(com.termux.shared.R.string.msg_storage_permission_granted_on_request));

                    McpBaseRuntime.syncAllFilesAccess(TermuxActivity.this, true);
                    TermuxInstaller.setupStorageSymlinks(TermuxActivity.this);
                } else {
                    if (isPermissionCallback)
                        Logger.logInfoAndShowToast(TermuxActivity.this, LOG_TAG,
                            getString(com.termux.shared.R.string.msg_storage_permission_not_granted_on_request));
                }
            }
        }.start();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        Logger.logVerbose(LOG_TAG, "onActivityResult: requestCode: " + requestCode + ", resultCode: "  + resultCode + ", data: "  + IntentUtils.getIntentString(data));
        if (requestCode == PermissionUtils.REQUEST_GRANT_STORAGE_PERMISSION) {
            requestStoragePermission(true);
        }
    }

    public void toggleMcpServerFromDashboard() {
        McpDashboardSnapshot snapshot = McpBaseRuntime.getDashboardSnapshot(this);
        ServerStatus status = snapshot.getStatus();
        if (status == ServerStatus.RUNNING || status == ServerStatus.STARTING) {
            McpBaseRuntime.stopServer(this);
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            boolean granted = ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED;
            if (granted) {
                McpBaseRuntime.onNotificationPermissionResult(this, true);
                McpBaseRuntime.startServer(this);
            } else {
                mMcpNotificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
            }
        } else {
            McpBaseRuntime.startServer(this);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        Logger.logVerbose(LOG_TAG, "onRequestPermissionsResult: requestCode: " + requestCode + ", permissions: "  + Arrays.toString(permissions) + ", grantResults: "  + Arrays.toString(grantResults));
        if (requestCode == PermissionUtils.REQUEST_GRANT_STORAGE_PERMISSION) {
            requestStoragePermission(true);
        }
    }



    public int getNavBarHeight() {
        return mNavBarHeight;
    }

    public TermuxActivityRootView getTermuxActivityRootView() {
        return mTermuxActivityRootView;
    }

    public View getTermuxActivityBottomSpaceView() {
        return mTermuxActivityBottomSpaceView;
    }

    public ExtraKeysView getExtraKeysView() {
        return mExtraKeysView;
    }

    public TermuxTerminalExtraKeys getTermuxTerminalExtraKeys() {
        return mTermuxTerminalExtraKeys;
    }

    public void setExtraKeysView(ExtraKeysView extraKeysView) {
        mExtraKeysView = extraKeysView;
    }

    public DrawerLayout getDrawer() {
        return (DrawerLayout) findViewById(R.id.app_drawer);
    }


    public ViewPager getTerminalToolbarViewPager() {
        return (ViewPager) findViewById(R.id.terminal_toolbar_view_pager);
    }

    public float getTerminalToolbarDefaultHeight() {
        return mTerminalToolbarDefaultHeight;
    }

    public boolean isTerminalViewSelected() {
        return getTerminalToolbarViewPager().getCurrentItem() == 0;
    }

    public boolean isTerminalToolbarTextInputViewSelected() {
        return getTerminalToolbarViewPager().getCurrentItem() == 1;
    }


    public void termuxSessionListNotifyUpdated() {
        mTermuxSessionListViewController.notifyDataSetChanged();
        updateWorkspaceHeader();
        if (mDashboardController != null) {
            mDashboardController.refresh();
        }
    }

    public boolean isVisible() {
        return mIsVisible;
    }

    public boolean isOnResumeAfterOnCreate() {
        return mIsOnResumeAfterOnCreate;
    }

    public boolean isActivityRecreated() {
        return mIsActivityRecreated;
    }



    public TermuxService getTermuxService() {
        return mTermuxService;
    }

    public TerminalView getTerminalView() {
        return mTerminalView;
    }

    public TermuxTerminalViewClient getTermuxTerminalViewClient() {
        return mTermuxTerminalViewClient;
    }

    public TermuxTerminalSessionActivityClient getTermuxTerminalSessionClient() {
        return mTermuxTerminalSessionActivityClient;
    }

    @Nullable
    public TerminalSession getCurrentSession() {
        if (mTerminalView != null)
            return mTerminalView.getCurrentSession();
        else
            return null;
    }

    public TermuxAppSharedPreferences getPreferences() {
        return mPreferences;
    }

    public TermuxAppSharedProperties getProperties() {
        return mProperties;
    }




    public static void updateTermuxActivityStyling(Context context, boolean recreateActivity) {
        // Make sure that terminal styling is always applied.
        Intent stylingIntent = new Intent(TERMUX_ACTIVITY.ACTION_RELOAD_STYLE);
        stylingIntent.putExtra(TERMUX_ACTIVITY.EXTRA_RECREATE_ACTIVITY, recreateActivity);
        context.sendBroadcast(stylingIntent);
    }

    private void registerTermuxActivityBroadcastReceiver() {
        IntentFilter intentFilter = new IntentFilter();
        intentFilter.addAction(TERMUX_ACTIVITY.ACTION_NOTIFY_APP_CRASH);
        intentFilter.addAction(TERMUX_ACTIVITY.ACTION_RELOAD_STYLE);
        intentFilter.addAction(TERMUX_ACTIVITY.ACTION_REQUEST_PERMISSIONS);

        registerReceiver(mTermuxActivityBroadcastReceiver, intentFilter);
    }

    private void unregisterTermuxActivityBroadcastReceiver() {
        unregisterReceiver(mTermuxActivityBroadcastReceiver);
    }

    private void fixTermuxActivityBroadcastReceiverIntent(Intent intent) {
        if (intent == null) return;

        String extraReloadStyle = intent.getStringExtra(TERMUX_ACTIVITY.EXTRA_RELOAD_STYLE);
        if ("storage".equals(extraReloadStyle)) {
            intent.removeExtra(TERMUX_ACTIVITY.EXTRA_RELOAD_STYLE);
            intent.setAction(TERMUX_ACTIVITY.ACTION_REQUEST_PERMISSIONS);
        }
    }

    class TermuxActivityBroadcastReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null) return;

            if (mIsVisible) {
                fixTermuxActivityBroadcastReceiverIntent(intent);

                switch (intent.getAction()) {
                    case TERMUX_ACTIVITY.ACTION_NOTIFY_APP_CRASH:
                        Logger.logDebug(LOG_TAG, "Received intent to notify app crash");
                        TermuxCrashUtils.notifyAppCrashFromCrashLogFile(context, LOG_TAG);
                        return;
                    case TERMUX_ACTIVITY.ACTION_RELOAD_STYLE:
                        Logger.logDebug(LOG_TAG, "Received intent to reload styling");
                        reloadActivityStyling(intent.getBooleanExtra(TERMUX_ACTIVITY.EXTRA_RECREATE_ACTIVITY, true));
                        return;
                    case TERMUX_ACTIVITY.ACTION_REQUEST_PERMISSIONS:
                        Logger.logDebug(LOG_TAG, "Received intent to request storage permissions");
                        requestStoragePermission(false);
                        return;
                    default:
                }
            }
        }
    }

    private void reloadActivityStyling(boolean recreateActivity) {
        if (mProperties != null) {
            reloadProperties();

            if (mExtraKeysView != null) {
                mExtraKeysView.setButtonTextAllCaps(mProperties.shouldExtraKeysTextBeAllCaps());
                mExtraKeysView.reload(mTermuxTerminalExtraKeys.getExtraKeysInfo(), mTerminalToolbarDefaultHeight);
            }

            // Update NightMode.APP_NIGHT_MODE
            TermuxThemeUtils.setAppNightMode(mProperties.getNightMode());
        }

        setMargins();
        setTerminalToolbarHeight();

        FileReceiverActivity.updateFileReceiverActivityComponentsState(this);

        if (mTermuxTerminalSessionActivityClient != null)
            mTermuxTerminalSessionActivityClient.onReloadActivityStyling();

        if (mTermuxTerminalViewClient != null)
            mTermuxTerminalViewClient.onReloadActivityStyling();

        // To change the activity and drawer theme, activity needs to be recreated.
        // It will destroy the activity, including all stored variables and views, and onCreate()
        // will be called again. Extra keys input text, terminal sessions and transcripts will be preserved.
        if (recreateActivity) {
            Logger.logDebug(LOG_TAG, "Recreating activity");
            TermuxActivity.this.recreate();
        }
    }



    public static boolean applyAppLanguage(@Nullable String language) {
        LocaleListCompat localeList;
        if (TERMUX_APP.VALUE_APP_LANGUAGE_ENGLISH.equals(language)) {
            localeList = LocaleListCompat.forLanguageTags("en");
        } else if (TERMUX_APP.VALUE_APP_LANGUAGE_INDONESIAN.equals(language)) {
            localeList = LocaleListCompat.forLanguageTags("id");
        } else {
            localeList = LocaleListCompat.getEmptyLocaleList();
        }
        if (!localeList.equals(AppCompatDelegate.getApplicationLocales())) {
            AppCompatDelegate.setApplicationLocales(localeList);
            return true;
        }
        return false;
    }

    public static void startTermuxActivity(@NonNull final Context context) {
        ActivityUtils.startActivity(context, newInstance(context));
    }

    public static Intent newInstance(@NonNull final Context context) {
        Intent intent = new Intent(context, TermuxActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return intent;
    }

}
