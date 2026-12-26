package com.paybot.core.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * UTF-8 YAML writer that preserves comments and section structure while supporting
 * both updating existing keys and inserting missing keys into the exact section path.
 *
 * @version 1.0.0
 */
public final class CommentPreservingYamlWriter {

    private CommentPreservingYamlWriter() {
    }

    public static boolean setKey(Path yamlFile, String dottedKey, Object value) {
        if (yamlFile == null || dottedKey == null || dottedKey.trim().isEmpty()) {
            return false;
        }
        try {
            List<String> lines;
            if (Files.exists(yamlFile)) {
                lines = new ArrayList<>(Files.readAllLines(yamlFile, StandardCharsets.UTF_8));
            } else {
                if (yamlFile.getParent() != null) {
                    Files.createDirectories(yamlFile.getParent());
                }
                lines = new ArrayList<>();
            }

            String[] parts = dottedKey.split("\\.");
            String formattedVal = formatYamlScalar(value);
            List<String> updated = applySetKey(lines, parts, formattedVal);
            String joined = String.join(System.lineSeparator(), updated) + System.lineSeparator();
            Files.write(yamlFile, joined.getBytes(StandardCharsets.UTF_8));
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    static List<String> applySetKey(List<String> originalLines, String[] parts, String formattedVal) {
        List<String> lines = new ArrayList<>(originalLines);
        List<String> activePath = new ArrayList<>();
        List<Integer> activeIndents = new ArrayList<>();

        int deepestMatchedLevel = -1;
        int insertIndexForParent = -1;
        int parentIndent = -2;

        for (int i = 0; i < lines.size(); i++) {
            String raw = lines.get(i);
            String trimmed = raw.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith("- ")) {
                continue;
            }
            int colonIdx = trimmed.indexOf(':');
            if (colonIdx <= 0) {
                continue;
            }
            int indent = countLeadingSpaces(raw);
            String keyName = unquoteKey(trimmed.substring(0, colonIdx).trim());

            while (!activeIndents.isEmpty() && indent <= activeIndents.get(activeIndents.size() - 1)) {
                activeIndents.remove(activeIndents.size() - 1);
                activePath.remove(activePath.size() - 1);
            }
            activePath.add(keyName);
            activeIndents.add(indent);

            if (pathEquals(activePath, parts)) {
                String prefix = repeatSpaces(indent) + keyName + ": " + formattedVal;
                lines.set(i, prefix);
                return lines;
            }

            int matchedPrefixLen = matchedPrefixLength(activePath, parts);
            if (matchedPrefixLen > 0 && matchedPrefixLen < parts.length) {
                if (matchedPrefixLen - 1 >= deepestMatchedLevel) {
                    deepestMatchedLevel = matchedPrefixLen - 1;
                    parentIndent = indent;
                    insertIndexForParent = findSectionEnd(lines, i, indent);
                }
            }
        }

        // Key did not exist; insert missing hierarchy cleanly under deepest matched parent
        List<String> toInsert = new ArrayList<>();
        int startDepth = deepestMatchedLevel + 1;
        int baseIndent = (deepestMatchedLevel < 0) ? 0 : parentIndent + 2;

        for (int d = startDepth; d < parts.length; d++) {
            int curIndent = baseIndent + (d - startDepth) * 2;
            if (d == parts.length - 1) {
                toInsert.add(repeatSpaces(curIndent) + parts[d] + ": " + formattedVal);
            } else {
                toInsert.add(repeatSpaces(curIndent) + parts[d] + ":");
            }
        }

        if (insertIndexForParent >= 0 && insertIndexForParent <= lines.size()) {
            lines.addAll(insertIndexForParent, toInsert);
        } else {
            lines.addAll(toInsert);
        }
        return lines;
    }

    private static int findSectionEnd(List<String> lines, int sectionLineIdx, int sectionIndent) {
        int lastContentIdx = sectionLineIdx + 1;
        for (int j = sectionLineIdx + 1; j < lines.size(); j++) {
            String raw = lines.get(j);
            String trimmed = raw.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            int ind = countLeadingSpaces(raw);
            if (ind <= sectionIndent) {
                break;
            }
            lastContentIdx = j + 1;
        }
        return lastContentIdx;
    }

    private static boolean pathEquals(List<String> active, String[] target) {
        if (active.size() != target.length) {
            return false;
        }
        for (int i = 0; i < target.length; i++) {
            if (!active.get(i).equals(target[i])) {
                return false;
            }
        }
        return true;
    }

    private static int matchedPrefixLength(List<String> active, String[] target) {
        if (active.size() >= target.length) {
            return 0;
        }
        for (int i = 0; i < active.size(); i++) {
            if (!active.get(i).equals(target[i])) {
                return 0;
            }
        }
        return active.size();
    }

    public static String formatYamlScalar(Object value) {
        if (value == null) {
            return "\"\"";
        }
        if (value instanceof Boolean || value instanceof Number) {
            return String.valueOf(value);
        }
        String str = String.valueOf(value);
        String escaped = str
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\r", "")
                .replace("\n", "\\n");
        return "\"" + escaped + "\"";
    }

    private static String unquoteKey(String key) {
        if (key.length() >= 2 && ((key.startsWith("\"") && key.endsWith("\""))
                || (key.startsWith("'") && key.endsWith("'")))) {
            return key.substring(1, key.length() - 1);
        }
        return key;
    }

    private static int countLeadingSpaces(String line) {
        int c = 0;
        while (c < line.length() && line.charAt(c) == ' ') {
            c++;
        }
        return c;
    }

    private static String repeatSpaces(int count) {
        StringBuilder sb = new StringBuilder(Math.max(0, count));
        for (int i = 0; i < count; i++) {
            sb.append(' ');
        }
        return sb.toString();
    }
}
