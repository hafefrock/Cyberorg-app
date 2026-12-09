package com.termux.app.widget;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.view.View;
import android.widget.RemoteViews;
import android.widget.RemoteViewsService;

import androidx.annotation.NonNull;

import com.termux.R;
import com.termux.shared.termux.TermuxLocaleUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * RemoteViewsService supplying ~/.shortcuts scripts to the Home Screen List Widget.
 */
public class TermuxWidgetRemoteViewsService extends RemoteViewsService {

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(TermuxLocaleUtils.wrapContext(newBase));
    }

    @Override
    public RemoteViewsFactory onGetViewFactory(Intent intent) {
        return new WidgetRemoteViewsFactory(TermuxLocaleUtils.wrapContext(getApplicationContext()));
    }

    private static final class WidgetRemoteViewsFactory implements RemoteViewsFactory {

        private final Context mContext;
        private List<WidgetScript> mScripts = new ArrayList<>();

        WidgetRemoteViewsFactory(@NonNull Context context) {
            mContext = context;
        }

        @Override
        public void onCreate() {
            mScripts = WidgetScriptRepository.discoverScripts();
        }

        @Override
        public void onDataSetChanged() {
            mScripts = WidgetScriptRepository.discoverScripts();
        }

        @Override
        public void onDestroy() {
            mScripts.clear();
        }

        @Override
        public int getCount() {
            return mScripts.size();
        }

        @Override
        public RemoteViews getViewAt(int position) {
            if (position < 0 || position >= mScripts.size()) {
                return null;
            }

            WidgetScript script = mScripts.get(position);
            RemoteViews rv = new RemoteViews(mContext.getPackageName(), R.layout.widget_list_item);

            rv.setTextViewText(R.id.widget_item_name, script.name);
            rv.setTextViewText(R.id.widget_item_preview, script.previewLine);
            rv.setViewVisibility(R.id.widget_item_badge, script.isBackgroundTask ? View.VISIBLE : View.GONE);

            Bitmap customBmp = loadScaledIcon(script);
            if (customBmp != null) {
                rv.setImageViewBitmap(R.id.widget_item_icon, customBmp);
            } else {
                rv.setImageViewResource(R.id.widget_item_icon, R.drawable.ic_code_script);
            }

            Intent fillIn = new Intent();
            fillIn.putExtra(WidgetScriptLauncherActivity.EXTRA_SCRIPT_PATH, script.getPath());
            rv.setOnClickFillInIntent(R.id.widget_item_root, fillIn);

            return rv;
        }

        private Bitmap loadScaledIcon(@NonNull WidgetScript script) {
            if (script.customIconFile == null || !script.customIconFile.isFile()) return null;
            try {
                BitmapFactory.Options bounds = new BitmapFactory.Options();
                bounds.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(script.customIconFile.getAbsolutePath(), bounds);
                int maxDim = Math.max(bounds.outWidth, bounds.outHeight);
                int sample = 1;
                while (maxDim / sample > 96) {
                    sample *= 2;
                }
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inSampleSize = sample;
                return BitmapFactory.decodeFile(script.customIconFile.getAbsolutePath(), opts);
            } catch (Exception ignored) {
                return null;
            }
        }

        @Override
        public RemoteViews getLoadingView() {
            return null;
        }

        @Override
        public int getViewTypeCount() {
            return 1;
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public boolean hasStableIds() {
            return false;
        }
    }
}
