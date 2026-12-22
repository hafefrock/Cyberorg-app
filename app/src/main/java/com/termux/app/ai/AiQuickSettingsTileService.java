package com.termux.app.ai;

import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import androidx.annotation.RequiresApi;

/** Tombol Quick Settings "Cyberorg AI". */
@RequiresApi(Build.VERSION_CODES.N)
public class AiQuickSettingsTileService extends TileService {

    @Override
    public void onStartListening() {
        super.onStartListening();
        Tile tile = getQsTile();
        if (tile == null) return;
        tile.setState(Tile.STATE_INACTIVE);
        tile.updateTile();
    }

    @Override
    public void onClick() {
        super.onClick();
        if (isLocked()) {
            unlockAndRun(this::openAi);
        } else {
            openAi();
        }
    }

    @SuppressWarnings("deprecation")
    private void openAi() {
        Intent intent = new Intent(this, AiEntryActivity.class);
        intent.setAction(AiEntryActivity.ACTION_OPEN_FROM_TILE);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        // Lewat activity agar panel Quick Settings tertutup sebelum jendela AI muncul.
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        } else {
            startActivityAndCollapse(intent);
        }
    }
}
