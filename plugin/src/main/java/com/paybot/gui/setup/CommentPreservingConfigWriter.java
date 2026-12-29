package com.paybot.gui.setup;

import com.paybot.PayBotPlugin;
import com.paybot.core.config.CommentPreservingYamlWriter;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Updates YAML configuration keys atomically in place while preserving comments,
 * indentation, and UTF-8 encoding. Notifies the plugin config watcher after writes
 * to prevent spurious self-reloads.
 *
 * @version 2.1.0
 */
public final class CommentPreservingConfigWriter {

    private CommentPreservingConfigWriter() {
    }

    public static boolean updateKey(File file, String keyPath, Object newValue) {
        if (file == null || keyPath == null || keyPath.trim().isEmpty()) {
            return false;
        }
        Map<String, Object> single = new LinkedHashMap<>();
        single.put(keyPath, newValue);
        return updateKeys(file, single);
    }

    public static boolean updateKeys(File file, Map<String, Object> updates) {
        if (file == null || updates == null || updates.isEmpty()) {
            return false;
        }
        synchronized (CommentPreservingYamlWriter.getFileLock()) {
            boolean ok = CommentPreservingYamlWriter.setKeys(file.toPath(), updates);
            if (ok) {
                PayBotPlugin plugin = PayBotPlugin.getInstance();
                if (plugin != null) {
                    plugin.markConfigWritten(file);
                }
            }
            return ok;
        }
    }
}
