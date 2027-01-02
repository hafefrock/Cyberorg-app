package me.phie.tawc.compositor

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Surface

/**
 * Jembatan JNI ke libcompositor.so (server Wayland dari tawc, https://github.com/wmww/tawc,
 * lisensi MIT, lihat ../LICENSE-tawc.txt). Nama paket, kelas, dan tanda tangan method HARUS
 * sama dengan yang diharapkan library tersebut, jadi jangan diganti. Semua method wajib
 * `@JvmStatic` karena library memanggilnya sebagai method statis.
 */
object NativeBridge {

    /** Penerima permintaan dari compositor; semua dipanggil di main thread. */
    interface Listener {
        fun onActivationRequested()
        fun onSpawnActivity(activityId: String)
        fun onFinishActivity(activityId: String)
    }

    private val MAIN = Handler(Looper.getMainLooper())

    @Volatile
    private var sListener: Listener? = null

    /** Memuat library. Melempar UnsatisfiedLinkError kalau APK tidak membawanya. */
    @JvmStatic
    fun load(context: Context, listener: Listener) {
        sListener = listener
        System.loadLibrary("compositor")
        // Matikan pewarnaan debug (tepi ungu pada gambar SHM); bawaannya menyala.
        nativeSetTintBuffersByType(false)
    }

    @JvmStatic
    external fun nativeStartCompositor(
        outputScale: Float, displayWidthPx: Int, displayHeightPx: Int, xwayland: Boolean, pointerEmulation: Int
    ): Boolean

    @JvmStatic external fun nativeStopCompositor()
    @JvmStatic external fun nativeStartActivation(xwayland: Boolean)
    @JvmStatic external fun nativeSetTintBuffersByType(enabled: Boolean)
    @JvmStatic external fun nativeSetOutputScale(scale: Float)
    @JvmStatic external fun nativeSetPointerEmulation(mode: Int)
    @JvmStatic external fun nativeRegisterActivitySurface(activityId: String, surface: Surface, width: Int, height: Int)
    @JvmStatic external fun nativeOnActivitySurfaceChanged(activityId: String, width: Int, height: Int)
    @JvmStatic external fun nativeOnActivitySurfaceDestroyed(activityId: String)
    @JvmStatic external fun nativeOnActivityFocusChanged(activityId: String, hasFocus: Boolean)

    @JvmStatic
    external fun nativeOnTouchEvent(
        activityId: String, action: Int, pointerId: Int, x: Float, y: Float, eventTime: Long
    )

    @JvmStatic
    external fun nativeOnHardwareKeyEvent(activityId: String, keycode: Int, pressed: Boolean, repeatCount: Int): Boolean

    // --- Dipanggil oleh library ---

    @JvmStatic
    fun onActivationRequested() {
        MAIN.post { sListener?.onActivationRequested() }
    }

    @JvmStatic
    fun spawnActivity(activityId: String?) {
        if (activityId != null) MAIN.post { sListener?.onSpawnActivity(activityId) }
    }

    @JvmStatic
    fun finishActivity(activityId: String?) {
        if (activityId != null) MAIN.post { sListener?.onFinishActivity(activityId) }
    }

    // Fitur tawc yang belum dipakai Cyberorg. Method tetap harus ada.
    @JvmStatic fun onShowKeyboard(activityId: String?) {}
    @JvmStatic fun onHideKeyboard(activityId: String?) {}
    @JvmStatic fun onContentTypeChanged(activityId: String?, inputType: Int, imeFlags: Int) {}
    @JvmStatic fun onUpdateEditableText(
        activityId: String?, text: String?, selStart: Int, selEnd: Int, authoritative: Boolean
    ) {}
    @JvmStatic fun onLaunchMatched(launchId: String?) {}
    @JvmStatic fun onLaunchShown(launchId: String?) {}
    @JvmStatic fun activateActivity(activityId: String?) {}
    @JvmStatic fun setActivityFullscreen(activityId: String?, fullscreen: Boolean) {}
    @JvmStatic fun setPointerIcon(activityId: String?, shape: String?) {}
    @JvmStatic fun setPointerIconBitmap(
        activityId: String?, pixels: IntArray?, width: Int, height: Int,
        dstWidth: Int, dstHeight: Int, hotspotX: Int, hotspotY: Int
    ) {}
    @JvmStatic fun updateWindowMetadata(
        activityId: String?, title: String?, appId: String?,
        desktopId: String?, desktopName: String?, iconPath: String?
    ) {}
    @JvmStatic fun onToplevelCountChanged(count: Int) {}
    @JvmStatic fun onRemoteEvent(json: String?) {}
    @JvmStatic fun onCompositorStopped() {}
    @JvmStatic fun onSetAndroidClipboardText(text: String?) {}
    @JvmStatic fun fetchClipboardText(): String? = null
    @JvmStatic fun focusedTerminalTty(): Int = 0
}
