package com.termux.app.automation;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.widget.WidgetScript;
import com.termux.app.widget.WidgetScriptRepository;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import io.github.hafefrock.mcpbase.apps.AutomationHostBridge;
import io.github.hafefrock.mcpbase.apps.AutomationRuleInfo;
import io.github.hafefrock.mcpbase.apps.WidgetScriptInfo;

/** Lets the AI tools manage ~/.shortcuts widget scripts and built-in automation rules. */
public final class TermuxAutomationHost implements AutomationHostBridge {

    private final Context mContext;

    public TermuxAutomationHost(@NonNull Context context) {
        mContext = context.getApplicationContext();
    }

    @Override
    public boolean isAutomationEnabled() {
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(mContext, false);
        return prefs != null && prefs.isAutomationEnabled();
    }

    @NonNull
    @Override
    public List<WidgetScriptInfo> listScripts() {
        List<WidgetScriptInfo> result = new ArrayList<>();
        for (WidgetScript script : WidgetScriptRepository.discoverScripts()) {
            result.add(new WidgetScriptInfo(script.name, script.isBackgroundTask));
        }
        return result;
    }

    @Nullable
    @Override
    public String readScript(@NonNull String name, boolean background) {
        File file = new File(background
            ? TermuxConstants.TERMUX_SHORTCUT_TASKS_SCRIPTS_DIR
            : TermuxConstants.TERMUX_SHORTCUT_SCRIPTS_DIR, name);
        if (!file.isFile()) return null;
        try (InputStream in = new FileInputStream(file)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int count;
            while ((count = in.read(buffer)) != -1) {
                out.write(buffer, 0, count);
                if (out.size() > 512 * 1024) throw new IOException("Script too large");
            }
            return out.toString("UTF-8");
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read " + name, e);
        }
    }

    @NonNull
    @Override
    public String saveScript(@NonNull String name, @NonNull String content, boolean background) {
        if (!WidgetScriptRepository.isBootstrapReady()) {
            throw new IllegalStateException("Terminal belum selesai dipasang. Buka tab Terminal lebih dulu.");
        }
        try {
            return WidgetScriptRepository.saveScript(mContext, null, name, content, background)
                .file.getAbsolutePath();
        } catch (IOException e) {
            throw new IllegalStateException(e.getMessage(), e);
        }
    }

    @NonNull
    @Override
    public List<AutomationRuleInfo> listRules() {
        List<AutomationRuleInfo> result = new ArrayList<>();
        for (AutomationRule rule : AutomationRepository.loadRules(mContext)) {
            result.add(new AutomationRuleInfo(rule.id, rule.name, rule.triggerType, rule.command,
                rule.hour, rule.minute, rule.intervalMinutes, rule.enabled));
        }
        return result;
    }

    @Override
    public void saveRule(@NonNull AutomationRuleInfo rule) {
        AutomationRepository.upsertRule(mContext, new AutomationRule(rule.getId(), rule.getName(),
            rule.getTrigger(), rule.getCommand(), rule.getHour(), rule.getMinute(),
            rule.getIntervalMinutes(), rule.getEnabled()));
    }

    @Override
    public boolean deleteRule(@NonNull String id) {
        if (AutomationRepository.findRuleById(mContext, id) == null) return false;
        AutomationRepository.deleteRule(mContext, id);
        return true;
    }
}
