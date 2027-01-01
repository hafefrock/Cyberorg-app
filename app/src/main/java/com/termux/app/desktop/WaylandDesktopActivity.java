package com.termux.app.desktop;

import android.annotation.SuppressLint;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.termux.R;
import com.termux.shared.termux.TermuxLocaleUtils;

import java.util.ArrayList;
import java.util.List;

import me.phie.tawc.compositor.NativeBridge;

/** Layar untuk sesi {@link WaylandDesktop}. */
public class WaylandDesktopActivity extends AppCompatActivity
    implements SurfaceHolder.Callback, NativeBridge.Listener {

    /** tawc PointerEmulation.HOVER: sentuhan asli (wl_touch), kursor ikut jari pertama. */
    private static final int POINTER_EMULATION_HOVER = 1;
    private static final String PREFS = "wayland_desktop";
    private static final String PREF_MOUSE_MODE = "mouse_mode";

    /** Jendela dari compositor, urut sesuai kemunculan; bertahan selama proses hidup. */
    private static final List<String> sWindows = new ArrayList<>();
    /** Jendela yang sedang ditampilkan. */
    private static String sWindowId;

    private DisplayView mSurface;
    private TextView mStatus;
    private boolean mSurfaceReady;
    private boolean mRegistered;
    /** true: gestur ditiru jadi mouse; false: sentuhan asli diteruskan ke aplikasi. */
    private boolean mMouseMode;
    private int mWidth;
    private int mHeight;
    private final Runnable mTimeout = () -> {
        if (!mRegistered && mSurfaceReady)
            mStatus.setText(getString(R.string.wayland_failed, WaylandDesktop.logTail()));
    };

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(TermuxLocaleUtils.wrapContext(newBase));
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        setTheme(R.style.Theme_TermuxApp_DayNight_NoActionBar);
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WaylandApps.installWrapper();
        mMouseMode = getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(PREF_MOUSE_MODE, false);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        mSurface = new DisplayView(this);
        mSurface.getHolder().addCallback(this);
        root.addView(mSurface, new FrameLayout.LayoutParams(-1, -1));

        mStatus = new TextView(this);
        mStatus.setTextColor(0xFFF0F6FC);
        mStatus.setPadding(32, 32, 32, 32);
        mStatus.setText(R.string.wayland_starting);
        root.addView(mStatus, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

        LinearLayout bar = new LinearLayout(this);
        bar.addView(button(R.string.wayland_keyboard, v -> showKeyboard()));
        Button paste = button(R.string.wayland_keyboard, v -> pasteClipboard());
        paste.setText("Tempel");
        bar.addView(paste);
        Button mode = button(R.string.wayland_keyboard, v -> toggleMouseMode((Button) v));
        mode.setText(mMouseMode ? "Mouse" : "Sentuh");
        bar.addView(mode);
        Button windows = button(R.string.wayland_keyboard, v -> nextWindow());
        windows.setText("Jendela");
        bar.addView(windows);
        bar.addView(button(R.string.wayland_stop, v -> {
            WaylandDesktop.stop();
            sWindows.clear();
            sWindowId = null;
            finish();
        }));
        // Tombol disembunyikan supaya tidak menutupi tombol jendela desktop; ☰ untuk membukanya.
        bar.setVisibility(View.GONE);
        Button menu = button(R.string.wayland_keyboard,
            v -> bar.setVisibility(bar.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE));
        menu.setText("☰");
        menu.setAlpha(0.4f);
        menu.setMinWidth(0);
        menu.setMinimumWidth(0);
        LinearLayout corner = new LinearLayout(this);
        corner.addView(bar);
        corner.addView(menu, new LinearLayout.LayoutParams(
            (int) (44 * getResources().getDisplayMetrics().density), -2));
        root.addView(corner, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END));
        setContentView(root);

        WindowInsetsControllerCompat insets =
            WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        if (insets != null) {
            insets.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            insets.hide(WindowInsetsCompat.Type.statusBars());
        }
    }

    private Button button(int text, View.OnClickListener listener) {
        Button button = new Button(this);
        button.setText(text);
        button.setAllCaps(false);
        button.setAlpha(0.7f);
        button.setFocusable(false);
        button.setOnClickListener(listener);
        return button;
    }

    private void toggleMouseMode(Button button) {
        mSurface.mGestures.cancel();
        mMouseMode = !mMouseMode;
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(PREF_MOUSE_MODE, mMouseMode).apply();
        button.setText(mMouseMode ? "Mouse" : "Sentuh");
        applyTouchMode();
    }

    /** Mode mouse tidak memakai nativeOnTouchEvent, jadi pengaturan ini hanya berarti untuk mode sentuh. */
    private void applyTouchMode() {
        if (mRegistered) NativeBridge.nativeSetPointerEmulation(POINTER_EMULATION_HOVER);
    }

    private void showKeyboard() {
        mSurface.requestFocus();
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.showSoftInput(mSurface, InputMethodManager.SHOW_FORCED);
    }

    /** Mengetikkan isi clipboard Android ke jendela aktif. */
    private void pasteClipboard() {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        ClipData clip = clipboard != null ? clipboard.getPrimaryClip() : null;
        CharSequence text = clip != null && clip.getItemCount() > 0 ? clip.getItemAt(0).coerceToText(this) : null;
        if (text == null || text.length() == 0) {
            Toast.makeText(this, "Clipboard kosong", Toast.LENGTH_SHORT).show();
        } else if (!typeText(text)) {
            Toast.makeText(this, "Ada karakter yang tidak bisa diketik", Toast.LENGTH_LONG).show();
        }
    }

    private boolean typeText(CharSequence text) {
        KeyEvent[] events = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD)
            .getEvents(text.toString().toCharArray());
        if (events == null) return false;
        for (KeyEvent event : events) sendKey(event);
        return true;
    }

    @Override
    public void surfaceCreated(@NonNull SurfaceHolder holder) {}

    @Override
    public void surfaceChanged(@NonNull SurfaceHolder holder, int format, int width, int height) {
        mWidth = width;
        mHeight = height;
        mSurfaceReady = true;
        if (mRegistered) {
            NativeBridge.nativeOnActivitySurfaceChanged(sWindowId, width, height);
            return;
        }
        if (!WaylandDesktop.isRunning()) {
            sWindows.clear();
            sWindowId = null;
        }
        WaylandDesktop.start(this, width, height, this, message -> runOnUiThread(() -> {
            mStatus.setVisibility(View.VISIBLE);
            mStatus.setText(getString(R.string.wayland_failed, message));
        }));
        attachWindow();
        // Kalau jendela tidak muncul juga, tampilkan log supaya penyebabnya bisa dilaporkan.
        mStatus.removeCallbacks(mTimeout);
        mStatus.postDelayed(mTimeout, 20000);
    }

    @Override
    public void surfaceDestroyed(@NonNull SurfaceHolder holder) {
        mSurfaceReady = false;
        detachWindow();
    }

    private void attachWindow() {
        if (!mSurfaceReady || mRegistered || sWindowId == null) return;
        NativeBridge.nativeRegisterActivitySurface(sWindowId, mSurface.getHolder().getSurface(), mWidth, mHeight);
        NativeBridge.nativeOnActivityFocusChanged(sWindowId, hasWindowFocus());
        mRegistered = true;
        applyTouchMode();
        mStatus.setVisibility(View.GONE);
    }

    private void detachWindow() {
        mSurface.mGestures.cancel();
        if (mRegistered) NativeBridge.nativeOnActivitySurfaceDestroyed(sWindowId);
        mRegistered = false;
    }

    private void showWindow(String activityId) {
        if (!activityId.equals(sWindowId)) {
            detachWindow();
            sWindowId = activityId;
        }
        attachWindow();
    }

    /** Berpindah bergiliran antara desktop X11 dan jendela Wayland. */
    private void nextWindow() {
        if (sWindows.size() < 2) return;
        showWindow(sWindows.get((sWindows.indexOf(sWindowId) + 1) % sWindows.size()));
    }

    @Override
    public void onActivationRequested() {
        if (mWidth <= 0) return;
        WaylandDesktop.startCompositor(mWidth, mHeight);
        // startCompositor memasang mode bawaannya sendiri.
        NativeBridge.nativeSetPointerEmulation(POINTER_EMULATION_HOVER);
    }

    @Override
    public void onSpawnActivity(String activityId) {
        if (!sWindows.contains(activityId)) sWindows.add(activityId);
        showWindow(activityId);
    }

    @Override
    public void onFinishActivity(String activityId) {
        sWindows.remove(activityId);
        if (!activityId.equals(sWindowId)) return;
        detachWindow();
        sWindowId = null;
        if (!sWindows.isEmpty()) {
            showWindow(sWindows.get(sWindows.size() - 1));
            return;
        }
        mStatus.setVisibility(View.VISIBLE);
        mStatus.setText(getString(R.string.wayland_failed, WaylandDesktop.logTail()));
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (mRegistered) NativeBridge.nativeOnActivityFocusChanged(sWindowId, hasFocus);
    }

    private boolean sendKey(KeyEvent event) {
        if (!mRegistered) return false;
        if (event.getAction() != KeyEvent.ACTION_DOWN && event.getAction() != KeyEvent.ACTION_UP) return false;
        // Tombol Back tetap milik Android supaya pengguna bisa keluar.
        if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) return false;
        return NativeBridge.nativeOnHardwareKeyEvent(sWindowId, event.getKeyCode(),
            event.getAction() == KeyEvent.ACTION_DOWN, event.getRepeatCount());
    }

    /** Permukaan gambar yang meneruskan sentuhan dan ketikan ke compositor. */
    private final class DisplayView extends SurfaceView implements TouchGestures.Host {

        final TouchGestures mGestures;

        DisplayView(Context context) {
            super(context);
            setFocusable(true);
            setFocusableInTouchMode(true);
            mGestures = new TouchGestures(this, this);
        }

        @Override
        public String windowId() {
            return mRegistered ? sWindowId : null;
        }

        @Override
        public void ctrl(boolean down) {
            if (mRegistered) NativeBridge.nativeOnHardwareKeyEvent(sWindowId, KeyEvent.KEYCODE_CTRL_LEFT, down, 0);
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (!mRegistered || event.isFromSource(InputDevice.SOURCE_MOUSE)) return true;
            if (mMouseMode) {
                mGestures.onTouch(event);
                return true;
            }
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_CANCEL) {
                int sent = action == MotionEvent.ACTION_CANCEL ? MotionEvent.ACTION_UP : action;
                for (int i = 0; i < event.getPointerCount(); i++) send(event, sent, i);
            } else {
                send(event, action, event.getActionIndex());
            }
            return true;
        }

        private void send(MotionEvent event, int action, int index) {
            NativeBridge.nativeOnTouchEvent(sWindowId, action, event.getPointerId(index),
                event.getX(index), event.getY(index), event.getEventTime());
        }

        @Override
        public boolean onKeyDown(int keyCode, KeyEvent event) {
            return sendKey(event) || super.onKeyDown(keyCode, event);
        }

        @Override
        public boolean onKeyUp(int keyCode, KeyEvent event) {
            return sendKey(event) || super.onKeyUp(keyCode, event);
        }

        @Override
        public boolean onCheckIsTextEditor() {
            return true;
        }

        @Override
        public InputConnection onCreateInputConnection(EditorInfo outAttrs) {
            outAttrs.inputType = InputType.TYPE_NULL;
            outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN;
            return new BaseInputConnection(this, false) {
                @Override
                public boolean commitText(CharSequence text, int newCursorPosition) {
                    typeText(text);
                    return true;
                }

                @Override
                public boolean sendKeyEvent(KeyEvent event) {
                    return sendKey(event) || super.sendKeyEvent(event);
                }
            };
        }
    }
}
