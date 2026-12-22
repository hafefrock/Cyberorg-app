package com.termux.app.ai;

import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.TermuxActivity;
import com.termux.app.floating.FloatingAiService;
import com.termux.app.floating.FloatingTerminalService;

import io.github.hafefrock.mcpbase.ai.AiSharedDraft;

/**
 * Pintu masuk tanpa tampilan ke AI: menu "Bagikan" Android (teks) dan tombol Quick Settings.
 */
public class AiEntryActivity extends Activity {

    public static final String ACTION_OPEN_FROM_TILE = "com.termux.app.ai.OPEN_FROM_TILE";

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState == null) handle(getIntent());
        finish();
    }

    private void handle(@Nullable Intent intent) {
        if (intent == null) return;
        if (Intent.ACTION_SEND.equals(intent.getAction())) {
            CharSequence text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
            if (!AiSharedDraft.offer(text)) {
                Toast.makeText(this, R.string.ai_share_no_text, Toast.LENGTH_LONG).show();
                return;
            }
            if (text.length() > AiSharedDraft.MAX_CHARS) {
                Toast.makeText(this, R.string.ai_share_truncated, Toast.LENGTH_LONG).show();
            }
            openAiTab();
        } else if (ACTION_OPEN_FROM_TILE.equals(intent.getAction())) {
            // Jendela mengambang hanya bila izinnya sudah ada; tile tidak pernah memaksa meminta izin.
            if (FloatingTerminalService.canDrawOverlays(this)) {
                FloatingAiService.showWindow(this);
            } else {
                openAiTab();
            }
        }
    }

    private void openAiTab() {
        selectAiTabOnResume(getApplication());
        Intent open = new Intent(this, TermuxActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        open.putExtra(TermuxActivity.EXTRA_OPEN_AI_TAB, true);
        startActivity(open);
    }

    /**
     * Saat aplikasi belum berjalan, TermuxActivity mengosongkan intent peluncuran sebelum membacanya
     * sehingga EXTRA_OPEN_AI_TAB terlewat. Karena itu tab AI dipilih sekali lagi begitu activity tampil.
     */
    private static void selectAiTabOnResume(@NonNull Application app) {
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override
            public void onActivityResumed(@NonNull Activity activity) {
                if (!(activity instanceof TermuxActivity)) return;
                app.unregisterActivityLifecycleCallbacks(this);
                ((TermuxActivity) activity).switchToAiTab();
            }

            @Override public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle state) {}
            @Override public void onActivityStarted(@NonNull Activity activity) {}
            @Override public void onActivityPaused(@NonNull Activity activity) {}
            @Override public void onActivityStopped(@NonNull Activity activity) {}
            @Override public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle state) {}
            @Override public void onActivityDestroyed(@NonNull Activity activity) {}
        });
    }
}
