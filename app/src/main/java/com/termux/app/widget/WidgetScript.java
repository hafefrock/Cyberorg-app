package com.termux.app.widget;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;

/**
 * Model representing a user shortcut script in ~/.shortcuts or ~/.shortcuts/tasks.
 */
public final class WidgetScript {

    @NonNull
    public final File file;

    @NonNull
    public final String name;

    public final boolean isBackgroundTask;

    @Nullable
    public final File customIconFile;

    @NonNull
    public final String previewLine;

    public WidgetScript(@NonNull File file,
                        @NonNull String name,
                        boolean isBackgroundTask,
                        @Nullable File customIconFile,
                        @NonNull String previewLine) {
        this.file = file;
        this.name = name;
        this.isBackgroundTask = isBackgroundTask;
        this.customIconFile = customIconFile;
        this.previewLine = previewLine;
    }

    @NonNull
    public String getPath() {
        return file.getAbsolutePath();
    }
}
