package com.termux.app.widget;

import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.ListView;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.appbar.MaterialToolbar;
import com.termux.R;
import com.termux.app.theme.TermuxAppThemeUtils;
import com.termux.shared.termux.TermuxLocaleUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * Configuration Activity shown when placing a 1x1 Termux Shortcut Widget on the Home Screen.
 */
public class WidgetConfigureActivity extends AppCompatActivity {

    private int mAppWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
    private ListView mListView;
    private TextView mEmptyText;
    private List<WidgetScript> mScripts = new ArrayList<>();

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(TermuxLocaleUtils.wrapContext(newBase));
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        TermuxAppThemeUtils.applyNoActionBarTheme(this);
        super.onCreate(savedInstanceState);
        setResult(RESULT_CANCELED);
        setContentView(R.layout.activity_widget_configure);

        Intent intent = getIntent();
        if (intent != null && intent.getExtras() != null) {
            mAppWidgetId = intent.getExtras().getInt(
                AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        }
        if (mAppWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish();
            return;
        }

        MaterialToolbar toolbar = findViewById(R.id.widget_config_toolbar);
        toolbar.setNavigationIcon(R.drawable.ic_arrow_back);
        toolbar.setNavigationOnClickListener(v -> finish());

        mListView = findViewById(R.id.widget_config_list);
        mEmptyText = findViewById(R.id.widget_config_empty);

        findViewById(R.id.widget_config_create_button).setOnClickListener(v ->
            WidgetDialogs.showCreateOrEditDialog(this, null, savedScript -> selectScript(savedScript)));

        mListView.setOnItemClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < mScripts.size()) {
                selectScript(mScripts.get(position));
            }
        });

        refreshScripts();
    }

    private void refreshScripts() {
        mScripts = WidgetScriptRepository.discoverScripts();
        if (mScripts.isEmpty()) {
            mEmptyText.setVisibility(View.VISIBLE);
            mListView.setVisibility(View.GONE);
            return;
        }
        mEmptyText.setVisibility(View.GONE);
        mListView.setVisibility(View.VISIBLE);

        List<String> labels = new ArrayList<>();
        for (WidgetScript s : mScripts) {
            labels.add(s.isBackgroundTask ? "[BG] " + s.name : s.name);
        }
        mListView.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, labels));
    }

    private void selectScript(WidgetScript script) {
        TermuxShortcutWidgetProvider.saveWidgetScriptPath(this, mAppWidgetId, script.getPath());
        AppWidgetManager awm = AppWidgetManager.getInstance(this);
        if (awm != null) {
            TermuxShortcutWidgetProvider.updateShortcutWidget(this, awm, mAppWidgetId);
        }
        Intent result = new Intent();
        result.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, mAppWidgetId);
        setResult(RESULT_OK, result);
        finish();
    }
}
