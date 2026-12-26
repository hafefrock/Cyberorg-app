package com.termux.app;

import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.drawerlayout.widget.DrawerLayout;

import com.termux.R;
import com.termux.app.theme.TermuxAppThemeUtils;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession;
import com.termux.terminal.TerminalSession;

/** Daftar sesi terminal yang bisa dibuka-tutup di sidebar aplikasi. */
final class AppSidebarSessions {

    private final TermuxActivity mActivity;
    private final DrawerLayout mDrawer;
    private final TextView mHeader;
    private final LinearLayout mList;
    private boolean mExpanded;

    AppSidebarSessions(@NonNull TermuxActivity activity, @NonNull DrawerLayout drawer) {
        mActivity = activity;
        mDrawer = drawer;
        mHeader = activity.findViewById(R.id.sidebar_sessions);
        mList = activity.findViewById(R.id.sidebar_sessions_list);
        mHeader.setOnClickListener(v -> {
            mExpanded = !mExpanded;
            update();
        });
    }

    /** Dipanggil saat sidebar akan terlihat; di layar Terminal daftarnya langsung terbuka. */
    void onSidebarShowing(boolean onTerminal) {
        if (onTerminal) mExpanded = true;
        update();
    }

    private void update() {
        TermuxService service = mActivity.getTermuxService();
        int count = service != null ? service.getTermuxSessionsSize() : 0;
        mHeader.setText(mActivity.getString(R.string.sidebar_sessions_format, count)
            + (mExpanded ? "  \u25BE" : "  \u25B8"));
        mList.removeAllViews();
        mList.setVisibility(mExpanded ? View.VISIBLE : View.GONE);
        if (!mExpanded || service == null) return;

        TerminalSession current = mActivity.getCurrentSession();
        int index = 0;
        for (TermuxSession termuxSession : service.getTermuxSessions()) {
            index++;
            TerminalSession session = termuxSession.getTerminalSession();
            if (session == null) continue;
            String name = session.mSessionName;
            String title = session.getTitle();
            String label = !TextUtils.isEmpty(name) ? name : (!TextUtils.isEmpty(title) ? title : "bash");
            if (!session.isRunning()) label += " (" + session.getExitStatus() + ")";

            TextView item = addItem(index + ". " + label, R.attr.consoleTextPrimary, R.color.console_text_primary);
            item.setSelected(session.equals(current));
            item.setOnClickListener(v -> {
                mDrawer.closeDrawers();
                if (mActivity.getTermuxTerminalSessionClient() != null) {
                    mActivity.getTermuxTerminalSessionClient().setCurrentSession(session);
                }
                mActivity.switchToWorkspaceTab();
            });
            item.setOnLongClickListener(v -> {
                mDrawer.closeDrawers();
                if (mActivity.getTermuxTerminalSessionClient() != null) {
                    mActivity.getTermuxTerminalSessionClient().renameSession(session);
                }
                return true;
            });
        }

        TextView add = addItem("+ " + mActivity.getString(R.string.action_new_session),
            R.attr.consoleAccent, R.color.console_accent);
        add.setOnClickListener(v -> {
            mDrawer.closeDrawers();
            mActivity.openNewSessionInWorkspace(false, null);
        });
    }

    private TextView addItem(String text, int colorAttr, int fallbackColor) {
        int height = Math.round(44 * mActivity.getResources().getDisplayMetrics().density);
        TextView item = new TextView(mActivity);
        item.setText(text);
        item.setSingleLine(true);
        item.setEllipsize(TextUtils.TruncateAt.END);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(height / 4, 0, height / 4, 0);
        item.setTextSize(14);
        item.setTextColor(TermuxAppThemeUtils.getThemeColor(mActivity, colorAttr, fallbackColor));
        item.setBackgroundResource(R.drawable.sidebar_item_bg);
        mList.addView(item, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, height));
        return item;
    }
}
