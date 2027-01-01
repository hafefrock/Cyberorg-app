package com.termux.app.desktop

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

/** Pintu masuk Desktop: meneruskan ke layar Wayland. */
class DesktopActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (WaylandDesktop.isSupported(this)) {
            startActivity(Intent(this, WaylandDesktopActivity::class.java))
        } else {
            Toast.makeText(this, "Desktop memerlukan Android 10 atau lebih baru", Toast.LENGTH_LONG).show()
        }
        finish()
    }
}
