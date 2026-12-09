package com.termux.app.mcp;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.termux.app.TermuxService;
import com.termux.shared.errors.Error;
import com.termux.shared.file.FileUtils;
import com.termux.shared.file.filesystem.FileType;
import com.termux.shared.shell.command.ExecutionCommand.Runner;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.TermuxConstants.TERMUX_APP.TERMUX_SERVICE;
import com.termux.shared.termux.file.TermuxFileUtils;
import com.termux.shared.termux.settings.properties.TermuxAppSharedProperties;

import java.io.File;

import io.github.hafefrock.mcpbase.apps.TermuxCommandResolution;
import io.github.hafefrock.mcpbase.apps.TermuxHostBridge;

/**
 * Internal host bridge allowing embedded MCP tools to execute commands directly inside
 * {@link TermuxService} without requiring external-app {@code RUN_COMMAND} permission, while
 * respecting the unified Main Settings switch ({@code allow-external-apps}).
 */
public final class TermuxMcpHost implements TermuxHostBridge {

    private final Context mContext;

    public TermuxMcpHost(@NonNull Context context) {
        mContext = context.getApplicationContext();
    }

    @Override
    public boolean isTerminalControlEnabled() {
        return TermuxAppSharedProperties.isAllowExternalAppsEnabled(mContext, false);
    }

    @NonNull
    @Override
    public TermuxCommandResolution resolveCommand(
        @Nullable String command,
        @Nullable String executable,
        @NonNull String[] args,
        @Nullable String workdir
    ) {
        String resolvedExecutable;
        String[] resolvedArgs;

        String trimmedExecutable = executable != null ? executable.trim() : "";
        String trimmedCommand = command != null ? command.trim() : "";

        if (!trimmedExecutable.isEmpty()) {
            resolvedExecutable = TermuxFileUtils.getCanonicalPath(trimmedExecutable, null, true);
            Error execError = FileUtils.validateRegularFileExistenceAndPermissions(
                "executable",
                resolvedExecutable,
                null,
                FileUtils.APP_EXECUTABLE_FILE_PERMISSIONS,
                true,
                true,
                false
            );
            if (execError != null) {
                return new TermuxCommandResolution(null, new String[0], null, execError.getMessage());
            }

            String expandedExecutable = TermuxFileUtils.getExpandedTermuxPath(trimmedExecutable);
            if (FileUtils.getFileType(expandedExecutable, false) == FileType.SYMLINK) {
                resolvedExecutable = expandedExecutable;
            }
            resolvedArgs = args;
        } else if (!trimmedCommand.isEmpty()) {
            File bash = new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, "bash");
            File shellBin = bash.exists() ? bash : new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, "sh");
            if (!shellBin.exists() || !shellBin.canExecute()) {
                return new TermuxCommandResolution(
                    null,
                    new String[0],
                    null,
                    "Shell Termux belum siap (" + shellBin.getAbsolutePath() + "). Buka terminal Termux terlebih dahulu."
                );
            }
            resolvedExecutable = shellBin.getAbsolutePath();
            resolvedArgs = new String[] { "-lc", command };
        } else {
            return new TermuxCommandResolution(
                null,
                new String[0],
                null,
                "Berikan parameter 'command' atau 'executable'."
            );
        }

        String trimmedWorkdir = workdir != null ? workdir.trim() : "";
        String resolvedWorkdir;
        if (!trimmedWorkdir.isEmpty()) {
            resolvedWorkdir = TermuxFileUtils.getCanonicalPath(trimmedWorkdir, null, true);
            Error dirError = TermuxFileUtils.validateDirectoryFileExistenceAndPermissions(
                "working",
                resolvedWorkdir,
                true,
                true,
                true,
                false,
                true
            );
            if (dirError != null) {
                return new TermuxCommandResolution(null, new String[0], null, dirError.getMessage());
            }
        } else {
            resolvedWorkdir = TermuxConstants.TERMUX_HOME_DIR_PATH;
        }

        return new TermuxCommandResolution(resolvedExecutable, resolvedArgs, resolvedWorkdir, null);
    }

    @Nullable
    @Override
    public String startExecution(
        @NonNull String executablePath,
        @NonNull String[] arguments,
        @NonNull String workingDirectory,
        boolean background,
        @Nullable PendingIntent pendingIntent
    ) {
        Uri executableUri = new Uri.Builder()
            .scheme(TERMUX_SERVICE.URI_SCHEME_SERVICE_EXECUTE)
            .path(executablePath)
            .build();

        Intent serviceIntent = new Intent(mContext, TermuxService.class);
        serviceIntent.setAction(TERMUX_SERVICE.ACTION_SERVICE_EXECUTE);
        serviceIntent.setData(executableUri);
        serviceIntent.putExtra(TERMUX_SERVICE.EXTRA_ARGUMENTS, arguments);
        serviceIntent.putExtra(TERMUX_SERVICE.EXTRA_WORKDIR, workingDirectory);
        serviceIntent.putExtra(
            TERMUX_SERVICE.EXTRA_RUNNER,
            background ? Runner.APP_SHELL.getName() : Runner.TERMINAL_SESSION.getName()
        );
        serviceIntent.putExtra(TERMUX_SERVICE.EXTRA_COMMAND_LABEL, "MCP Terminal");
        if (!background) {
            serviceIntent.putExtra(
                TERMUX_SERVICE.EXTRA_SESSION_ACTION,
                String.valueOf(TERMUX_SERVICE.VALUE_EXTRA_SESSION_ACTION_SWITCH_TO_NEW_SESSION_AND_OPEN_ACTIVITY)
            );
        }
        if (pendingIntent != null) {
            serviceIntent.putExtra(TERMUX_SERVICE.EXTRA_PENDING_INTENT, pendingIntent);
        }

        try {
            ContextCompat.startForegroundService(mContext, serviceIntent);
            return null;
        } catch (Exception e) {
            return e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
        }
    }
}
