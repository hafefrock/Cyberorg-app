package com.termux.app.widget;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.shared.termux.TermuxLocaleUtils;

/**
 * Lightweight trampoline activity triggered by Home Screen widgets and pinned shortcuts so that
 * foreground sessions and floating windows launch cleanly without Android 10+ background launch blocks.
 */
public class WidgetScriptLauncherActivity extends Activity {

    public static final String EXTRA_SCRIPT_PATH = "com.termux.app.widget.EXTRA_SCRIPT_PATH";
    public static final String EXTRA_TARGET_OVERRIDE = "com.termux.app.widget.EXTRA_TARGET_OVERRIDE";

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(TermuxLocaleUtils.wrapContext(newBase));
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Intent intent = getIntent();
        String scriptPath = intent != null ? intent.getStringExtra(EXTRA_SCRIPT_PATH) : null;
        String overrideTarget = intent != null ? intent.getStringExtra(EXTRA_TARGET_OVERRIDE) : null;

        WidgetScript script = WidgetScriptRepository.findByPath(scriptPath);
        if (script == null) {
            Toast.makeText(this, R.string.widget_script_missing, Toast.LENGTH_SHORT).show();
            WidgetScriptRepository.notifyWidgetsChanged(this);
        } else {
            WidgetScriptRepository.launchScript(this, script, overrideTarget);
        }

        finish();
        overridePendingTransition(0, 0);
    }
}
