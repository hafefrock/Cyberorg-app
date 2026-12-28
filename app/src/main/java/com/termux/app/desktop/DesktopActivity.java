package com.termux.app.desktop;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

/** Pintu masuk Desktop: meneruskan ke layar Wayland. */
public class DesktopActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (WaylandDesktop.isSupported(this)) {
            startActivity(new Intent(this, WaylandDesktopActivity.class));
        } else {
            Toast.makeText(this, "Desktop memerlukan Android 10 atau lebih baru", Toast.LENGTH_LONG).show();
        }
        finish();
    }
}
