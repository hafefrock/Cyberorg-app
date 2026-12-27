package com.termux.app.desktop;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.google.android.material.button.MaterialButton;
import com.termux.R;
import com.termux.app.theme.TermuxAppThemeUtils;
import com.termux.shared.termux.TermuxLocaleUtils;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

/**
 * Built-in full Linux desktop viewer running directly inside the app via loopback VNC.
 */
public class DesktopActivity extends AppCompatActivity implements VncClient.Listener {

    private static final int KEYSYM_CTRL_L = 0xffe3;
    private static final int KEYSYM_ALT_L = 0xffe9;
    private static final int KEYSYM_ESCAPE = 0xff1b;
    private static final int KEYSYM_TAB = 0xff09;
    private static final int KEYSYM_SUPER_L = 0xffeb;

    private VncCanvasView mCanvasView;
    private VncClient mVncClient;

    private View mStatusOverlay;
    private ProgressBar mStatusProgress;
    private TextView mStatusText;
    private MaterialButton mRetryButton;

    private View mHudPanel;
    private MaterialButton mHudCollapseButton;
    private MaterialButton mTouchModeButton;
    private MaterialButton mCtrlButton;
    private MaterialButton mAltButton;
    private MaterialButton mSuperButton;

    private boolean mHudExpanded = true;
    private boolean mForcePortrait = false;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(TermuxLocaleUtils.wrapContext(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        TermuxAppThemeUtils.applyNoActionBarTheme(this);
        super.onCreate(savedInstanceState);

        // Wayland adalah tampilan bawaan; VNC dipakai kalau HP tidak mendukung atau dipilih pengguna.
        if (!WaylandDesktopActivity.sPreferVnc && WaylandDesktop.isSupported(this)) {
            startActivity(new Intent(this, WaylandDesktopActivity.class));
            finish();
            return;
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        setContentView(R.layout.activity_desktop);
        enableImmersiveDisplay();

        mCanvasView = findViewById(R.id.desktop_vnc_canvas);
        mStatusOverlay = findViewById(R.id.desktop_status_overlay);
        mStatusProgress = findViewById(R.id.desktop_status_progress);
        mStatusText = findViewById(R.id.desktop_status_text);
        mRetryButton = findViewById(R.id.desktop_retry_button);

        mHudPanel = findViewById(R.id.desktop_hud_panel);
        mHudCollapseButton = findViewById(R.id.desktop_hud_toggle_button);
        mTouchModeButton = findViewById(R.id.desktop_touch_mode_button);
        mCtrlButton = findViewById(R.id.desktop_key_ctrl_button);
        mAltButton = findViewById(R.id.desktop_key_alt_button);
        mSuperButton = findViewById(R.id.desktop_key_super_button);

        setupControls();
        connectVnc();
    }

    private void enableImmersiveDisplay() {
        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        if (controller != null) {
            controller.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            controller.hide(WindowInsetsCompat.Type.statusBars());
        }
    }

    private void setupControls() {
        mCanvasView.setModifierListener((ctrl, alt, sup) -> {
            styleToggleButton(mCtrlButton, ctrl);
            styleToggleButton(mAltButton, alt);
            styleToggleButton(mSuperButton, sup);
        });

        mHudCollapseButton.setOnClickListener(v -> {
            mHudExpanded = !mHudExpanded;
            mHudPanel.setVisibility(mHudExpanded ? View.VISIBLE : View.GONE);
            mHudCollapseButton.setText(mHudExpanded ? R.string.desktop_hud_hide : R.string.desktop_hud_show);
        });

        findViewById(R.id.desktop_back_dashboard_button).setOnClickListener(v -> finish());

        findViewById(R.id.desktop_keyboard_button).setOnClickListener(v -> toggleSoftKeyboard());

        mTouchModeButton.setOnClickListener(v -> {
            boolean trackpad = !mCanvasView.isTrackpadMode();
            mCanvasView.setTrackpadMode(trackpad);
            mTouchModeButton.setText(trackpad ? R.string.desktop_mode_trackpad : R.string.desktop_mode_touch);
        });

        findViewById(R.id.desktop_right_click_button).setOnClickListener(v -> mCanvasView.sendRightClickAtCursor());
        findViewById(R.id.desktop_fit_screen_button).setOnClickListener(v -> mCanvasView.resetZoomAndPan());

        findViewById(R.id.desktop_rotate_button).setOnClickListener(v -> {
            mForcePortrait = !mForcePortrait;
            setRequestedOrientation(mForcePortrait
                ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        });

        mCtrlButton.setOnClickListener(v -> mCanvasView.toggleCtrlSticky());
        mAltButton.setOnClickListener(v -> mCanvasView.toggleAltSticky());
        mSuperButton.setOnClickListener(v -> mCanvasView.sendKeySymTap(KEYSYM_SUPER_L));
        findViewById(R.id.desktop_key_esc_button).setOnClickListener(v -> mCanvasView.sendKeySymTap(KEYSYM_ESCAPE));
        findViewById(R.id.desktop_key_tab_button).setOnClickListener(v -> mCanvasView.sendKeySymTap(KEYSYM_TAB));
        findViewById(R.id.desktop_key_terminal_button).setOnClickListener(v ->
            mCanvasView.sendKeyCombo(KEYSYM_CTRL_L, KEYSYM_ALT_L, 't'));

        mRetryButton.setOnClickListener(v -> connectVnc());

        View waylandButton = findViewById(R.id.desktop_wayland_button);
        waylandButton.setVisibility(WaylandDesktop.isSupported(this) ? View.VISIBLE : View.GONE);
        waylandButton.setOnClickListener(v -> {
            startActivity(new Intent(this, WaylandDesktopActivity.class));
            finish();
        });
        findViewById(R.id.desktop_close_error_button).setOnClickListener(v -> finish());
    }

    private void styleToggleButton(MaterialButton button, boolean active) {
        if (button == null) return;
        int accent = TermuxAppThemeUtils.getThemeColor(this, R.attr.consoleAccent, R.color.console_accent);
        int normalText = TermuxAppThemeUtils.getThemeColor(this, R.attr.consoleWorkspaceBarText, R.color.console_workspace_bar_text);
        int onAccent = TermuxAppThemeUtils.getThemeColor(this, R.attr.consoleOnAccent, R.color.console_on_accent);
        button.setBackgroundTintList(ColorStateList.valueOf(
            active ? accent : TermuxAppThemeUtils.getThemeColor(this, R.attr.consoleSurfaceAlt, R.color.console_surface_alt)));
        button.setTextColor(active ? onAccent : normalText);
    }

    private void toggleSoftKeyboard() {
        mCanvasView.requestFocus();
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.toggleSoftInput(InputMethodManager.SHOW_FORCED, 0);
        }
    }

    private void connectVnc() {
        if (mVncClient != null) {
            mVncClient.stop();
        }
        mStatusOverlay.setVisibility(View.VISIBLE);
        mStatusProgress.setVisibility(View.VISIBLE);
        mRetryButton.setVisibility(View.GONE);

        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(this, false);
        DesktopProfile profile = DesktopProfile.fromId(prefs != null ? prefs.getDesktopProfile() : null);
        mStatusText.setText(getString(R.string.desktop_connecting_fmt, profile.environmentName));

        mVncClient = new VncClient(TermuxDesktopManager.VNC_HOST, TermuxDesktopManager.VNC_PORT, this);
        mCanvasView.setVncClient(mVncClient);
        mVncClient.start();
    }

    @Override
    public void onConnected(int width, int height, @NonNull String desktopName) {
        runOnUiThread(() -> {
            mStatusOverlay.setVisibility(View.GONE);
            Toast.makeText(this, getString(R.string.desktop_connected_fmt, width, height), Toast.LENGTH_SHORT).show();
        });
    }

    @Override
    public void onFramebufferResized(int width, int height) {
        mCanvasView.onFramebufferResized(width, height);
    }

    @Override
    public void onFramebufferUpdated(@NonNull int[] pixels, int width, int height) {
        mCanvasView.updateFramebuffer(pixels, width, height);
    }

    @Override
    public void onServerClipboard(@NonNull String text) {
        if (TextUtils.isEmpty(text)) return;
        runOnUiThread(() -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("Linux Desktop", text));
            }
        });
    }

    @Override
    public void onDisconnected(String errorMessage) {
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            mStatusOverlay.setVisibility(View.VISIBLE);
            mStatusProgress.setVisibility(View.GONE);
            mRetryButton.setVisibility(View.VISIBLE);
            mStatusText.setText(!TextUtils.isEmpty(errorMessage)
                ? getString(R.string.desktop_disconnected_err_fmt, errorMessage)
                : getString(R.string.desktop_disconnected));
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (mVncClient != null) {
            mVncClient.stop();
            mVncClient = null;
        }
    }
}
