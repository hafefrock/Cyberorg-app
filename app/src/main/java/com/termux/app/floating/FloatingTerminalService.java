package com.termux.app.floating;

import android.annotation.SuppressLint;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.TermuxActivity;
import com.termux.app.TermuxService;
import com.termux.shared.shell.command.ExecutionCommand;
import com.termux.shared.shell.command.ExecutionCommand.Runner;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.TermuxLocaleUtils;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.shell.TermuxShellManager;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession;
import com.termux.shared.termux.terminal.TermuxTerminalViewClientBase;
import com.termux.terminal.TerminalSession;
import com.termux.view.TerminalView;

import java.lang.ref.WeakReference;
import java.util.List;

/**
 * Built-in floating terminal overlay service (similar to Termux:Float) sharing active sessions
 * directly inside the main Termux process via {@link WindowManager}.
 */
public class FloatingTerminalService extends Service {

    public static final String ACTION_SHOW_WINDOW = "com.termux.app.floating.SHOW_WINDOW";
    public static final String ACTION_SHOW_BUBBLE = "com.termux.app.floating.SHOW_BUBBLE";
    public static final String ACTION_HIDE = "com.termux.app.floating.HIDE";
    public static final String ACTION_REFRESH_CONFIG = "com.termux.app.floating.REFRESH_CONFIG";
    public static final String EXTRA_REATTACH_LATEST = "com.termux.app.floating.EXTRA_REATTACH_LATEST";

    private static WeakReference<FloatingTerminalService> sInstance = new WeakReference<>(null);

    private WindowManager mWindowManager;
    private TermuxAppSharedPreferences mPreferences;
    private final Handler mUiHandler = new Handler(Looper.getMainLooper());

    private View mWindowView;
    private WindowManager.LayoutParams mWindowParams;
    private TerminalView mTerminalView;
    private TextView mTitleText;
    private TextView mCtrlButton;

    private View mBubbleView;
    private WindowManager.LayoutParams mBubbleParams;

    private TerminalSession mAttachedSession;
    private boolean mFocusable = false;
    private boolean mCtrlSticky = false;
    private boolean mShowingBubble = false;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(TermuxLocaleUtils.wrapContext(newBase));
    }

    public static boolean canDrawOverlays(@NonNull Context context) {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context);
    }

    public static void openOverlayPermissionSettings(@NonNull Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:" + context.getPackageName()));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
        }
    }

    public static boolean isRunning() {
        return sInstance.get() != null;
    }

    public static void showWindow(@NonNull Context context) {
        showWindow(context, false);
    }

    public static void showWindow(@NonNull Context context, boolean reattachLatest) {
        if (!canDrawOverlays(context)) return;
        Intent intent = new Intent(context, FloatingTerminalService.class);
        intent.setAction(ACTION_SHOW_WINDOW);
        intent.putExtra(EXTRA_REATTACH_LATEST, reattachLatest);
        context.startService(intent);
    }

    public static void showBubble(@NonNull Context context) {
        if (!canDrawOverlays(context)) return;
        Intent intent = new Intent(context, FloatingTerminalService.class);
        intent.setAction(ACTION_SHOW_BUBBLE);
        context.startService(intent);
    }

    public static void hideOverlay(@NonNull Context context) {
        if (!isRunning()) return;
        Intent intent = new Intent(context, FloatingTerminalService.class);
        intent.setAction(ACTION_HIDE);
        context.startService(intent);
    }

    public static void refreshOverlayConfig(@NonNull Context context) {
        if (!isRunning()) return;
        Intent intent = new Intent(context, FloatingTerminalService.class);
        intent.setAction(ACTION_REFRESH_CONFIG);
        context.startService(intent);
    }

    public static void notifySessionChanged(@Nullable TerminalSession session) {
        FloatingTerminalService svc = sInstance.get();
        if (svc == null || session == null) return;
        svc.mUiHandler.post(() -> svc.onActiveSessionUpdated(session));
    }

    public static void notifySessionFinished(@Nullable TerminalSession session) {
        FloatingTerminalService svc = sInstance.get();
        if (svc == null || session == null) return;
        svc.mUiHandler.post(() -> svc.onSessionEnded(session));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        sInstance = new WeakReference<>(this);
        mWindowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        mPreferences = TermuxAppSharedPreferences.build(this, false);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!canDrawOverlays(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }

        String action = intent != null ? intent.getAction() : ACTION_SHOW_WINDOW;
        if (ACTION_HIDE.equals(action)) {
            stopSelf();
            return START_NOT_STICKY;
        } else if (ACTION_REFRESH_CONFIG.equals(action)) {
            applyOpacityAndFont();
            return START_NOT_STICKY;
        } else if (ACTION_SHOW_BUBBLE.equals(action)) {
            showBubbleInternal();
        } else {
            boolean reattach = intent != null && intent.getBooleanExtra(EXTRA_REATTACH_LATEST, false);
            if (reattach) {
                mAttachedSession = null;
            }
            showWindowInternal();
        }
        return START_NOT_STICKY;
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        hideKeyboard();
        removeWindowView();
        removeBubbleView();
        if (sInstance.get() == this) {
            sInstance = new WeakReference<>(null);
        }
    }

    private int getOverlayWindowType() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
            ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            : WindowManager.LayoutParams.TYPE_PHONE;
    }

    @SuppressLint("ClickableViewAccessibility")
    private void showWindowInternal() {
        removeBubbleView();
        mShowingBubble = false;

        if (mWindowView != null) {
            attachBestAvailableSession();
            applyOpacityAndFont();
            return;
        }

        DisplayMetrics dm = getResources().getDisplayMetrics();
        int defaultW = Math.round(Math.min(dm.widthPixels * 0.85f, 340 * dm.density));
        int defaultH = Math.round(Math.min(dm.heightPixels * 0.42f, 260 * dm.density));
        int minW = Math.round(230 * dm.density);
        int minH = Math.round(160 * dm.density);

        int width = mPreferences != null ? Math.max(minW, Math.min(dm.widthPixels - 24, mPreferences.getFloatingWindowWidth(defaultW))) : defaultW;
        int height = mPreferences != null ? Math.max(minH, Math.min(dm.heightPixels - 80, mPreferences.getFloatingWindowHeight(defaultH))) : defaultH;
        int posX = mPreferences != null ? mPreferences.getFloatingWindowX(Math.round(16 * dm.density)) : Math.round(16 * dm.density);
        int posY = mPreferences != null ? mPreferences.getFloatingWindowY(Math.round(80 * dm.density)) : Math.round(80 * dm.density);

        mFocusable = false;
        mWindowParams = new WindowManager.LayoutParams(
            width,
            height,
            getOverlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        );
        mWindowParams.gravity = Gravity.TOP | Gravity.START;
        mWindowParams.x = posX;
        mWindowParams.y = posY;
        mWindowParams.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;

        mWindowView = LayoutInflater.from(this).inflate(R.layout.overlay_floating_terminal, null);
        mTitleText = mWindowView.findViewById(R.id.floating_title_text);
        mCtrlButton = mWindowView.findViewById(R.id.floating_ctrl_button);
        mTerminalView = mWindowView.findViewById(R.id.floating_terminal_view);

        mTerminalView.setTerminalViewClient(new FloatingTerminalViewClient());
        mTerminalView.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                setWindowFocusable(true);
            }
            return false;
        });

        // Unfocus when user touches outside floating window so background apps respond normally
        mWindowView.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_OUTSIDE) {
                setWindowFocusable(false);
            }
            return false;
        });

        setupTitleBarControls(minW, minH, dm);
        applyOpacityAndFont();
        attachBestAvailableSession();

        mWindowManager.addView(mWindowView, mWindowParams);
    }

    @SuppressLint("ClickableViewAccessibility")
    private void setupTitleBarControls(int minW, int minH, DisplayMetrics dm) {
        View dragHandle = mWindowView.findViewById(R.id.floating_drag_handle);
        dragHandle.setOnTouchListener(new View.OnTouchListener() {
            private int startX, startY;
            private float touchX, touchY;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (mWindowParams == null || mWindowView == null) return false;
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = mWindowParams.x;
                        startY = mWindowParams.y;
                        touchX = event.getRawX();
                        touchY = event.getRawY();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        mWindowParams.x = Math.max(0, Math.min(dm.widthPixels - mWindowParams.width,
                            startX + Math.round(event.getRawX() - touchX)));
                        mWindowParams.y = Math.max(0, Math.min(dm.heightPixels - mWindowParams.height,
                            startY + Math.round(event.getRawY() - touchY)));
                        mWindowManager.updateViewLayout(mWindowView, mWindowParams);
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        saveCurrentBounds();
                        return true;
                }
                return false;
            }
        });

        View resizeHandle = mWindowView.findViewById(R.id.floating_resize_handle);
        resizeHandle.setOnTouchListener(new View.OnTouchListener() {
            private int startW, startH;
            private float touchX, touchY;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (mWindowParams == null || mWindowView == null) return false;
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startW = mWindowParams.width;
                        startH = mWindowParams.height;
                        touchX = event.getRawX();
                        touchY = event.getRawY();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int maxW = Math.max(minW, dm.widthPixels - mWindowParams.x);
                        int maxH = Math.max(minH, dm.heightPixels - mWindowParams.y);
                        mWindowParams.width = Math.max(minW, Math.min(maxW, startW + Math.round(event.getRawX() - touchX)));
                        mWindowParams.height = Math.max(minH, Math.min(maxH, startH + Math.round(event.getRawY() - touchY)));
                        mWindowManager.updateViewLayout(mWindowView, mWindowParams);
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        saveCurrentBounds();
                        if (mTerminalView != null) {
                            mTerminalView.updateSize();
                        }
                        return true;
                }
                return false;
            }
        });

        mCtrlButton.setOnClickListener(v -> {
            mCtrlSticky = !mCtrlSticky;
            updateCtrlButtonStyle();
        });

        ImageButton keyboardBtn = mWindowView.findViewById(R.id.floating_keyboard_button);
        keyboardBtn.setOnClickListener(v -> toggleSoftKeyboard());

        ImageButton minimizeBtn = mWindowView.findViewById(R.id.floating_minimize_button);
        minimizeBtn.setOnClickListener(v -> showBubbleInternal());

        ImageButton expandBtn = mWindowView.findViewById(R.id.floating_expand_button);
        expandBtn.setOnClickListener(v -> expandToWorkspace());

        ImageButton closeBtn = mWindowView.findViewById(R.id.floating_close_button);
        closeBtn.setOnClickListener(v -> stopSelf());
    }

    @SuppressLint("ClickableViewAccessibility")
    private void showBubbleInternal() {
        hideKeyboard();
        removeWindowView();
        mShowingBubble = true;

        if (mBubbleView != null) return;

        DisplayMetrics dm = getResources().getDisplayMetrics();
        int size = Math.round(54 * dm.density);
        mBubbleParams = new WindowManager.LayoutParams(
            size,
            size,
            getOverlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        );
        mBubbleParams.gravity = Gravity.TOP | Gravity.START;
        mBubbleParams.x = dm.widthPixels - size - Math.round(16 * dm.density);
        mBubbleParams.y = Math.round(140 * dm.density);

        mBubbleView = LayoutInflater.from(this).inflate(R.layout.overlay_floating_bubble, null);
        mBubbleView.setOnTouchListener(new View.OnTouchListener() {
            private int startX, startY;
            private float touchX, touchY;
            private boolean moved;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (mBubbleParams == null || mBubbleView == null) return false;
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = mBubbleParams.x;
                        startY = mBubbleParams.y;
                        touchX = event.getRawX();
                        touchY = event.getRawY();
                        moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = event.getRawX() - touchX;
                        float dy = event.getRawY() - touchY;
                        if (Math.hypot(dx, dy) > 10f) moved = true;
                        mBubbleParams.x = Math.max(0, Math.min(dm.widthPixels - size, startX + Math.round(dx)));
                        mBubbleParams.y = Math.max(0, Math.min(dm.heightPixels - size, startY + Math.round(dy)));
                        mWindowManager.updateViewLayout(mBubbleView, mBubbleParams);
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!moved) {
                            showWindowInternal();
                        }
                        return true;
                }
                return false;
            }
        });

        mWindowManager.addView(mBubbleView, mBubbleParams);
    }

    private void expandToWorkspace() {
        Intent intent = new Intent(this, TermuxActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        intent.putExtra(TermuxActivity.EXTRA_OPEN_WORKSPACE_TAB, true);
        startActivity(intent);
        stopSelf();
    }

    private void setWindowFocusable(boolean focusable) {
        if (mWindowView == null || mWindowParams == null || mFocusable == focusable) return;
        mFocusable = focusable;
        if (focusable) {
            mWindowParams.flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH;
        } else {
            hideKeyboard();
            mWindowParams.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH;
        }
        try {
            mWindowManager.updateViewLayout(mWindowView, mWindowParams);
            if (focusable && mTerminalView != null) {
                mTerminalView.requestFocus();
            }
        } catch (Exception ignored) {
        }
    }

    private void toggleSoftKeyboard() {
        if (mTerminalView == null) return;
        if (!mFocusable) {
            setWindowFocusable(true);
            mUiHandler.postDelayed(() -> {
                if (mTerminalView == null) return;
                mTerminalView.requestFocus();
                InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                if (imm != null) {
                    imm.showSoftInput(mTerminalView, InputMethodManager.SHOW_IMPLICIT);
                }
            }, 60);
        } else {
            setWindowFocusable(false);
        }
    }

    private void hideKeyboard() {
        if (mTerminalView == null) return;
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(mTerminalView.getWindowToken(), 0);
        }
    }

    private void applyOpacityAndFont() {
        if (mPreferences == null) mPreferences = TermuxAppSharedPreferences.build(this, false);
        if (mWindowView != null && mPreferences != null) {
            int pct = 90;
            try {
                pct = Integer.parseInt(mPreferences.getFloatingTerminalOpacity());
            } catch (NumberFormatException ignored) {
            }
            pct = Math.max(50, Math.min(100, pct));
            mWindowView.setAlpha(pct / 100f);
        }
        if (mTerminalView != null && mPreferences != null) {
            int fontSize = Math.max(12, mPreferences.getFontSize() - 2);
            mTerminalView.setTextSize(fontSize);
        }
    }

    private void updateCtrlButtonStyle() {
        if (mCtrlButton == null) return;
        mCtrlButton.setBackgroundColor(mCtrlSticky ? 0xFF3FB950 : 0xFF21262D);
        mCtrlButton.setTextColor(mCtrlSticky ? 0xFF0D1117 : 0xFFF0F6FC);
    }

    private void saveCurrentBounds() {
        if (mPreferences != null && mWindowParams != null) {
            mPreferences.setFloatingWindowBounds(
                mWindowParams.x, mWindowParams.y, mWindowParams.width, mWindowParams.height);
        }
    }

    private void attachBestAvailableSession() {
        if (mTerminalView == null) return;
        TermuxShellManager shellManager = TermuxShellManager.getShellManager();
        List<TermuxSession> sessions = shellManager != null ? shellManager.mTermuxSessions : null;
        TerminalSession target = null;

        if (sessions != null && !sessions.isEmpty()) {
            String storedHandle = mPreferences != null ? mPreferences.getCurrentSession() : null;
            if (!TextUtils.isEmpty(storedHandle)) {
                for (TermuxSession ts : sessions) {
                    if (ts.getTerminalSession() != null && storedHandle.equals(ts.getTerminalSession().mHandle)) {
                        target = ts.getTerminalSession();
                        break;
                    }
                }
            }
            if (target == null) {
                for (int i = sessions.size() - 1; i >= 0; i--) {
                    TerminalSession s = sessions.get(i).getTerminalSession();
                    if (s != null && s.isRunning()) {
                        target = s;
                        break;
                    }
                }
            }
            if (target == null) {
                target = sessions.get(sessions.size() - 1).getTerminalSession();
            }
        }

        if (target == null) {
            Toast.makeText(this, R.string.workspace_no_session, Toast.LENGTH_SHORT).show();
            return;
        }

        mAttachedSession = target;
        mTerminalView.attachSession(target);
        mTerminalView.onScreenUpdated();
        updateTitle();
    }

    private void updateTitle() {
        if (mTitleText == null) return;
        if (mAttachedSession == null) {
            mTitleText.setText(R.string.floating_window_title_default);
            return;
        }
        String label = !TextUtils.isEmpty(mAttachedSession.mSessionName)
            ? mAttachedSession.mSessionName
            : (!TextUtils.isEmpty(mAttachedSession.getTitle()) ? mAttachedSession.getTitle() : "bash");
        mTitleText.setText(getString(R.string.floating_window_title_fmt, label));
    }

    private void onActiveSessionUpdated(@NonNull TerminalSession session) {
        if (mWindowView == null || mShowingBubble || mTerminalView == null) return;
        if (mAttachedSession == null) {
            attachBestAvailableSession();
        } else if (mAttachedSession == session) {
            mTerminalView.onScreenUpdated();
            updateTitle();
        }
    }

    private void onSessionEnded(@NonNull TerminalSession session) {
        if (mAttachedSession == session) {
            mAttachedSession = null;
            attachBestAvailableSession();
        }
    }

    private void removeWindowView() {
        if (mWindowView != null && mWindowManager != null) {
            saveCurrentBounds();
            try {
                mWindowManager.removeView(mWindowView);
            } catch (Exception ignored) {
            }
            mWindowView = null;
            mTerminalView = null;
        }
    }

    private void removeBubbleView() {
        if (mBubbleView != null && mWindowManager != null) {
            try {
                mWindowManager.removeView(mBubbleView);
            } catch (Exception ignored) {
            }
            mBubbleView = null;
        }
    }

    private final class FloatingTerminalViewClient extends TermuxTerminalViewClientBase {
        @Override
        public float onScale(float scale) {
            return 1.0f;
        }

        @Override
        public void onSingleTapUp(MotionEvent e) {
            setWindowFocusable(true);
            if (mTerminalView != null && !e.isFromSource(InputDevice.SOURCE_MOUSE)) {
                mTerminalView.requestFocus();
                InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                if (imm != null) {
                    imm.showSoftInput(mTerminalView, InputMethodManager.SHOW_IMPLICIT);
                }
            }
        }

        @Override
        public boolean shouldBackButtonBeMappedToEscape() {
            return false;
        }

        @Override
        public boolean shouldEnforceCharBasedInput() {
            return false;
        }

        @Override
        public boolean shouldUseCtrlSpaceWorkaround() {
            return false;
        }

        @Override
        public boolean isTerminalViewSelected() {
            return mWindowView != null && !mShowingBubble;
        }

        @Override
        public void copyModeChanged(boolean copyMode) {
        }

        @Override
        public boolean onKeyDown(int keyCode, KeyEvent e, TerminalSession session) {
            if (keyCode == KeyEvent.KEYCODE_BACK) {
                setWindowFocusable(false);
                return true;
            }
            return false;
        }

        @Override
        public boolean onKeyUp(int keyCode, KeyEvent e) {
            return false;
        }

        @Override
        public boolean onLongPress(MotionEvent event) {
            return false;
        }

        @Override
        public boolean readControlKey() {
            boolean was = mCtrlSticky;
            if (was) {
                mCtrlSticky = false;
                mUiHandler.post(FloatingTerminalService.this::updateCtrlButtonStyle);
            }
            return was;
        }

        @Override
        public boolean readAltKey() {
            return false;
        }

        @Override
        public boolean readShiftKey() {
            return false;
        }

        @Override
        public boolean readFnKey() {
            return false;
        }

        @Override
        public boolean onCodePoint(int codePoint, boolean ctrlDown, TerminalSession session) {
            return false;
        }

        @Override
        public void onEmulatorSet() {
        }
    }
}
