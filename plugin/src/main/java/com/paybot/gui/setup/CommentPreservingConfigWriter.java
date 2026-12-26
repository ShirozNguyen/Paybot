package com.paybot.gui.setup;

import com.paybot.core.config.CommentPreservingYamlWriter;

import java.io.File;

/**
 * Updates YAML configuration keys in place while preserving comments, indentation,
 * and UTF-8 encoding. Inserts missing keys cleanly into their exact section path.
 *
 * @version 2.0.0
 */
public final class CommentPreservingConfigWriter {

    private CommentPreservingConfigWriter() {
    }

    public static synchronized boolean updateKey(File file, String keyPath, Object newValue) {
        if (file == null || keyPath == null || keyPath.trim().isEmpty()) {
            return false;
        }
        return CommentPreservingYamlWriter.setKey(file.toPath(), keyPath, newValue);
    }
}
