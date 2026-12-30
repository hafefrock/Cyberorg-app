package me.phie.tawc.compositor;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.Surface;

/**
 * Jembatan JNI ke libcompositor.so (server Wayland dari tawc, https://github.com/wmww/tawc,
 * lisensi MIT, lihat ../LICENSE-tawc.txt). Nama paket, kelas, dan tanda tangan method HARUS
 * sama dengan yang diharapkan library tersebut, jadi jangan diganti.
 */
public final class NativeBridge {

    /** Penerima permintaan dari compositor; semua dipanggil di main thread. */
    public interface Listener {
        void onActivationRequested();
        void onSpawnActivity(String activityId);
        void onFinishActivity(String activityId);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile Listener sListener;

    private NativeBridge() {}

    /** Memuat library. Melempar UnsatisfiedLinkError kalau APK tidak membawanya. */
    public static void load(Context context, Listener listener) {
        sListener = listener;
        System.loadLibrary("compositor");
        // Matikan pewarnaan debug (tepi ungu pada gambar SHM); bawaannya menyala.
        nativeSetTintBuffersByType(false);
    }

    public static native boolean nativeStartCompositor(float outputScale, int displayWidthPx,
            int displayHeightPx, boolean xwayland, int pointerEmulation);
    public static native void nativeStopCompositor();
    public static native void nativeStartActivation(boolean xwayland);
    public static native void nativeSetTintBuffersByType(boolean enabled);
    public static native void nativeSetOutputScale(float scale);
    public static native void nativeSetPointerEmulation(int mode);
    public static native void nativeRegisterActivitySurface(String activityId, Surface surface, int width, int height);
    public static native void nativeOnActivitySurfaceChanged(String activityId, int width, int height);
    public static native void nativeOnActivitySurfaceDestroyed(String activityId);
    public static native void nativeOnActivityFocusChanged(String activityId, boolean hasFocus);
    public static native void nativeOnTouchEvent(String activityId, int action, int pointerId, float x, float y, long eventTime);
    /** kind: 0 = gerak, 1 = tombol (MotionEvent.BUTTON_*), 2 = gulir (takik roda). */
    public static native void nativeOnPointerEvent(String activityId, int kind, float x, float y, int button,
            boolean pressed, float vscroll, float hscroll, boolean fromTouchpad, boolean stop, long eventTime);
    public static native boolean nativeOnHardwareKeyEvent(String activityId, int keycode, boolean pressed, int repeatCount);

    // --- Dipanggil oleh library ---

    public static void onActivationRequested() {
        MAIN.post(() -> { if (sListener != null) sListener.onActivationRequested(); });
    }

    public static void spawnActivity(String activityId) {
        MAIN.post(() -> { if (sListener != null) sListener.onSpawnActivity(activityId); });
    }

    public static void finishActivity(String activityId) {
        MAIN.post(() -> { if (sListener != null) sListener.onFinishActivity(activityId); });
    }

    // Fitur tawc yang belum dipakai Cyberorg. Method tetap harus ada.
    public static void onShowKeyboard(String activityId) {}
    public static void onHideKeyboard(String activityId) {}
    public static void onContentTypeChanged(String activityId, int inputType, int imeFlags) {}
    public static void onUpdateEditableText(String activityId, String text, int selStart, int selEnd, boolean authoritative) {}
    public static void onLaunchMatched(String launchId) {}
    public static void onLaunchShown(String launchId) {}
    public static void activateActivity(String activityId) {}
    public static void setActivityFullscreen(String activityId, boolean fullscreen) {}
    public static void setPointerIcon(String activityId, String shape) {}
    public static void setPointerIconBitmap(String activityId, int[] pixels, int width, int height,
            int dstWidth, int dstHeight, int hotspotX, int hotspotY) {}
    public static void updateWindowMetadata(String activityId, String title, String appId,
            String desktopId, String desktopName, String iconPath) {}
    public static void onToplevelCountChanged(int count) {}
    public static void onRemoteEvent(String json) {}
    public static void onCompositorStopped() {}
    public static void onSetAndroidClipboardText(String text) {}
    public static String fetchClipboardText() { return null; }
    public static int focusedTerminalTty() { return 0; }
}
