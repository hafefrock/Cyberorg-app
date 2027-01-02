package com.termux.app.desktop

import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.termux.R
import com.termux.shared.termux.TermuxLocaleUtils
import me.phie.tawc.compositor.NativeBridge

/** Layar untuk sesi [WaylandDesktop]. */
class WaylandDesktopActivity : AppCompatActivity(), SurfaceHolder.Callback, NativeBridge.Listener {

    private lateinit var mSurface: DisplayView
    private lateinit var mStatus: TextView
    private var mSurfaceReady = false
    private var mRegistered = false
    private var mWidth = 0
    private var mHeight = 0
    private val mTimeout = Runnable {
        if (!mRegistered && mSurfaceReady) showFailure(WaylandDesktop.logTail())
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(TermuxLocaleUtils.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_TermuxApp_DayNight_NoActionBar)
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WaylandApps.installWrapper()

        val root = FrameLayout(this)
        root.setBackgroundColor(0xFF000000.toInt())
        mSurface = DisplayView(this)
        mSurface.holder.addCallback(this)
        root.addView(mSurface, FrameLayout.LayoutParams(-1, -1))

        mStatus = TextView(this)
        mStatus.setTextColor(0xFFF0F6FC.toInt())
        mStatus.setPadding(32, 32, 32, 32)
        mStatus.setText(R.string.wayland_starting)
        root.addView(mStatus, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))

        val bar = LinearLayout(this)
        bar.addView(button(getString(R.string.wayland_keyboard)) { showKeyboard() })
        bar.addView(button("Tempel") { pasteClipboard() })
        bar.addView(button("Skala ${WaylandDesktop.scale(this)}") { changeScale() })
        bar.addView(button("Jendela") { nextWindow() })
        // Pintasan bawaan XFCE: ubah ukuran dengan geser di mana saja, dan maksimalkan/pulihkan.
        bar.addView(button("Ukuran") { altShortcut(KeyEvent.KEYCODE_F8) })
        bar.addView(button("Maks") { altShortcut(KeyEvent.KEYCODE_F10) })
        bar.addView(button(getString(R.string.wayland_stop)) {
            stopSession()
            finish()
        })
        // Tombol disembunyikan supaya tidak menutupi tombol jendela desktop; ☰ untuk membukanya.
        bar.visibility = View.GONE
        val menu = button("☰") {
            bar.visibility = if (bar.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
        menu.alpha = 0.4f
        menu.minWidth = 0
        menu.minimumWidth = 0
        val corner = LinearLayout(this)
        corner.addView(bar)
        corner.addView(menu, LinearLayout.LayoutParams((44 * resources.displayMetrics.density).toInt(), -2))
        root.addView(corner, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END))
        setContentView(root)

        val insets = WindowCompat.getInsetsController(window, window.decorView)
        insets.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insets.hide(WindowInsetsCompat.Type.statusBars())
    }

    private fun button(label: String, onClick: () -> Unit): Button {
        val button = Button(this)
        button.text = label
        button.isAllCaps = false
        button.alpha = 0.7f
        button.isFocusable = false
        button.setOnClickListener { onClick() }
        return button
    }

    private fun showFailure(message: String) {
        mStatus.visibility = View.VISIBLE
        mStatus.text = getString(R.string.wayland_failed, message)
    }

    private fun stopSession() {
        WaylandDesktop.stop()
        sWindows.clear()
        sWindowId = null
    }

    /** Skala baru baru berlaku setelah layar X dibuat ulang, jadi sesi dimatikan. */
    private fun changeScale() {
        val scale = WaylandDesktop.nextScale(this)
        stopSession()
        Toast.makeText(this, "Skala $scale. Buka Desktop lagi.", Toast.LENGTH_LONG).show()
        finish()
    }

    private fun altShortcut(key: Int) {
        sendKey(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ALT_LEFT))
        sendKey(KeyEvent(KeyEvent.ACTION_DOWN, key))
        sendKey(KeyEvent(KeyEvent.ACTION_UP, key))
        sendKey(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ALT_LEFT))
    }

    private fun showKeyboard() {
        mSurface.requestFocus()
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager?
        imm?.showSoftInput(mSurface, InputMethodManager.SHOW_FORCED)
    }

    /** Mengetikkan isi clipboard Android ke jendela aktif. */
    private fun pasteClipboard() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager?
        val clip = clipboard?.primaryClip
        val text = if (clip != null && clip.itemCount > 0) clip.getItemAt(0).coerceToText(this) else null
        if (text.isNullOrEmpty()) {
            Toast.makeText(this, "Clipboard kosong", Toast.LENGTH_SHORT).show()
        } else if (!typeText(text)) {
            Toast.makeText(this, "Ada karakter yang tidak bisa diketik", Toast.LENGTH_LONG).show()
        }
    }

    private fun typeText(text: CharSequence): Boolean {
        val events = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD)
            .getEvents(text.toString().toCharArray()) ?: return false
        for (event in events) sendKey(event)
        return true
    }

    override fun surfaceCreated(holder: SurfaceHolder) {}

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        mWidth = width
        mHeight = height
        mSurfaceReady = true
        val current = sWindowId
        if (mRegistered && current != null) {
            NativeBridge.nativeOnActivitySurfaceChanged(current, width, height)
            return
        }
        if (!WaylandDesktop.isRunning()) {
            sWindows.clear()
            sWindowId = null
        }
        WaylandDesktop.start(this, width, height, this) { message -> runOnUiThread { showFailure(message) } }
        attachWindow()
        // Kalau jendela tidak muncul juga, tampilkan log supaya penyebabnya bisa dilaporkan.
        mStatus.removeCallbacks(mTimeout)
        mStatus.postDelayed(mTimeout, 20000)
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        mSurfaceReady = false
        detachWindow()
    }

    private fun attachWindow() {
        val id = sWindowId
        if (!mSurfaceReady || mRegistered || id == null) return
        NativeBridge.nativeRegisterActivitySurface(id, mSurface.holder.surface, mWidth, mHeight)
        NativeBridge.nativeOnActivityFocusChanged(id, hasWindowFocus())
        mRegistered = true
        NativeBridge.nativeSetPointerEmulation(POINTER_EMULATION_NONE)
        mStatus.visibility = View.GONE
    }

    private fun detachWindow() {
        val id = sWindowId
        if (mRegistered && id != null) NativeBridge.nativeOnActivitySurfaceDestroyed(id)
        mRegistered = false
    }

    private fun showWindow(activityId: String) {
        if (activityId != sWindowId) {
            detachWindow()
            sWindowId = activityId
        }
        attachWindow()
    }

    /** Berpindah bergiliran antara desktop X11 dan jendela Wayland. */
    private fun nextWindow() {
        if (sWindows.size < 2) return
        showWindow(sWindows[(sWindows.indexOf(sWindowId) + 1) % sWindows.size])
    }

    override fun onActivationRequested() {
        if (mWidth <= 0) return
        WaylandDesktop.startCompositor(mWidth, mHeight)
        // startCompositor memasang mode bawaannya sendiri.
        NativeBridge.nativeSetPointerEmulation(POINTER_EMULATION_NONE)
    }

    override fun onSpawnActivity(activityId: String) {
        if (activityId !in sWindows) sWindows.add(activityId)
        showWindow(activityId)
    }

    override fun onFinishActivity(activityId: String) {
        sWindows.remove(activityId)
        if (activityId != sWindowId) return
        detachWindow()
        sWindowId = null
        val previous = sWindows.lastOrNull()
        if (previous != null) showWindow(previous) else showFailure(WaylandDesktop.logTail())
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        val id = sWindowId
        if (mRegistered && id != null) NativeBridge.nativeOnActivityFocusChanged(id, hasFocus)
    }

    private fun sendKey(event: KeyEvent): Boolean {
        val id = sWindowId
        if (!mRegistered || id == null) return false
        if (event.action != KeyEvent.ACTION_DOWN && event.action != KeyEvent.ACTION_UP) return false
        // Tombol Back tetap milik Android supaya pengguna bisa keluar.
        if (event.keyCode == KeyEvent.KEYCODE_BACK) return false
        return NativeBridge.nativeOnHardwareKeyEvent(
            id, event.keyCode, event.action == KeyEvent.ACTION_DOWN, event.repeatCount
        )
    }

    /** Permukaan gambar yang meneruskan sentuhan dan ketikan ke compositor. */
    private inner class DisplayView(context: Context) : SurfaceView(context) {

        init {
            isFocusable = true
            isFocusableInTouchMode = true
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            val id = sWindowId
            if (!mRegistered || id == null || event.isFromSource(InputDevice.SOURCE_MOUSE)) return true
            val action = event.actionMasked
            if (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_CANCEL) {
                val sent = if (action == MotionEvent.ACTION_CANCEL) MotionEvent.ACTION_UP else action
                for (i in 0 until event.pointerCount) send(id, event, sent, i)
            } else {
                send(id, event, action, event.actionIndex)
            }
            return true
        }

        private fun send(id: String, event: MotionEvent, action: Int, index: Int) {
            NativeBridge.nativeOnTouchEvent(
                id, action, event.getPointerId(index), event.getX(index), event.getY(index), event.eventTime
            )
        }

        override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean =
            sendKey(event) || super.onKeyDown(keyCode, event)

        override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean =
            sendKey(event) || super.onKeyUp(keyCode, event)

        override fun onCheckIsTextEditor(): Boolean = true

        override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
            outAttrs.inputType = InputType.TYPE_NULL
            outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN
            return object : BaseInputConnection(this, false) {
                override fun commitText(text: CharSequence, newCursorPosition: Int): Boolean {
                    typeText(text)
                    return true
                }

                override fun sendKeyEvent(event: KeyEvent): Boolean =
                    sendKey(event) || super.sendKeyEvent(event)
            }
        }
    }

    private companion object {
        /** tawc PointerEmulation.NONE: hanya sentuhan asli (wl_touch), tanpa tiruan mouse. */
        const val POINTER_EMULATION_NONE = 0

        /** Jendela dari compositor, urut sesuai kemunculan; bertahan selama proses hidup. */
        val sWindows = mutableListOf<String>()

        /** Jendela yang sedang ditampilkan. */
        var sWindowId: String? = null
    }
}
