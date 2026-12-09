package com.termux.shared.termux.settings.properties;

import android.content.Context;

import androidx.annotation.NonNull;

import com.termux.shared.logger.Logger;
import com.termux.shared.settings.properties.SharedProperties;
import com.termux.shared.termux.TermuxConstants;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

public class TermuxAppSharedProperties extends TermuxSharedProperties {

    private static TermuxAppSharedProperties properties;

    private static final String LOG_TAG = "TermuxAppSharedProperties";
    private static final Pattern ACTIVE_ALLOW_EXTERNAL_APPS_PATTERN =
        Pattern.compile("^\\s*allow-external-apps\\s*[:=].*$");
    private static final Pattern COMMENTED_ALLOW_EXTERNAL_APPS_PATTERN =
        Pattern.compile("^\\s*#\\s*allow-external-apps\\s*[:=].*$");


    private TermuxAppSharedProperties(@NonNull Context context) {
        super(context, TermuxConstants.TERMUX_APP_NAME,
            TermuxConstants.TERMUX_PROPERTIES_FILE_PATHS_LIST, TermuxPropertyConstants.TERMUX_APP_PROPERTIES_LIST,
            new TermuxSharedProperties.SharedPropertiesParserClient());
    }

    /**
     * Initialize the {@link #properties} and load properties from disk.
     *
     * @param context The {@link Context} for operations.
     * @return Returns the {@link TermuxAppSharedProperties}.
     */
    public static TermuxAppSharedProperties init(@NonNull Context context) {
        if (properties == null)
            properties = new TermuxAppSharedProperties(context);

        return properties;
    }

    /**
     * Get the {@link #properties}.
     *
     * @return Returns the {@link TermuxAppSharedProperties}.
     */
    public static TermuxAppSharedProperties getProperties() {
        return properties;
    }

    /**
     * Returns whether {@link TermuxConstants#PROP_ALLOW_EXTERNAL_APPS} is currently enabled.
     */
    public static boolean isAllowExternalAppsEnabled(@NonNull Context context, boolean reloadFromDisk) {
        TermuxAppSharedProperties props = getProperties();
        if (props == null) {
            props = init(context);
        } else if (reloadFromDisk) {
            props.loadTermuxPropertiesFromDisk();
        }
        return props != null && props.shouldAllowExternalApps();
    }

    /**
     * Updates {@code allow-external-apps} inside the active {@code termux.properties} file and
     * reloads {@link TermuxAppSharedProperties} in memory.
     */
    public static synchronized boolean setAllowExternalAppsEnabled(@NonNull Context context, boolean enabled) {
        File targetFile = SharedProperties.getPropertiesFileFromList(TermuxConstants.TERMUX_PROPERTIES_FILE_PATHS_LIST, LOG_TAG);
        if (targetFile == null) {
            targetFile = TermuxConstants.TERMUX_PROPERTIES_PRIMARY_FILE;
        }

        File parentDir = targetFile.getParentFile();
        if (parentDir != null && !parentDir.exists() && !parentDir.mkdirs()) {
            Logger.logError(LOG_TAG, "Failed to create parent directory for " + targetFile.getAbsolutePath());
            return false;
        }

        String desiredLine = TermuxConstants.PROP_ALLOW_EXTERNAL_APPS + " = " + enabled;
        List<String> lines = new ArrayList<>();
        boolean replacedActive = false;
        int firstCommentedIndex = -1;

        if (targetFile.exists()) {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(new FileInputStream(targetFile), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (ACTIVE_ALLOW_EXTERNAL_APPS_PATTERN.matcher(line).matches()) {
                        if (!replacedActive) {
                            lines.add(desiredLine);
                            replacedActive = true;
                        }
                        // Drop duplicate active lines if any exist
                    } else {
                        if (firstCommentedIndex < 0 && COMMENTED_ALLOW_EXTERNAL_APPS_PATTERN.matcher(line).matches()) {
                            firstCommentedIndex = lines.size();
                        }
                        lines.add(line);
                    }
                }
            } catch (IOException e) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Failed reading " + targetFile.getAbsolutePath(), e);
                return false;
            }
        }

        if (!replacedActive) {
            if (firstCommentedIndex >= 0) {
                lines.set(firstCommentedIndex, desiredLine);
            } else {
                lines.add(desiredLine);
            }
        }

        try (BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(targetFile, false), StandardCharsets.UTF_8))) {
            for (int i = 0; i < lines.size(); i++) {
                if (i > 0) writer.newLine();
                writer.write(lines.get(i));
            }
            writer.newLine();
        } catch (IOException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "Failed writing " + targetFile.getAbsolutePath(), e);
            return false;
        }

        TermuxAppSharedProperties props = getProperties();
        if (props == null) {
            init(context);
        } else {
            props.loadTermuxPropertiesFromDisk();
        }
        return true;
    }

}
