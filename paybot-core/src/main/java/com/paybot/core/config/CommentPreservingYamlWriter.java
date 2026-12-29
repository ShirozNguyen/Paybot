package com.paybot.core.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Thread-safe, atomic UTF-8 YAML writer that preserves comments, line endings,
 * and section structure while supporting updating existing keys and inserting
 * missing keys into their exact hierarchy.
 *
 * @version 2.0.0
 */
public final class CommentPreservingYamlWriter {

    private static final Object FILE_IO_LOCK = new Object();

    private CommentPreservingYamlWriter() {
    }

    /**
     * Returns the shared file synchronization lock used to coordinate atomic YAML
     * updates with external config watchers and mergers.
     */
    public static Object getFileLock() {
        return FILE_IO_LOCK;
    }

    public static boolean setKey(Path yamlFile, String dottedKey, Object value) {
        if (yamlFile == null || dottedKey == null || dottedKey.trim().isEmpty()) {
            return false;
        }
        Map<String, Object> single = new LinkedHashMap<>();
        single.put(dottedKey, value);
        return setKeys(yamlFile, single);
    }

    /**
     * Applies multiple key updates in a single atomic file write so concurrent
     * watchers never observe partially written or truncated YAML files.
     */
    public static boolean setKeys(Path yamlFile, Map<String, Object> updates) {
        if (yamlFile == null || updates == null || updates.isEmpty()) {
            return false;
        }
        synchronized (FILE_IO_LOCK) {
            Path tempFile = null;
            try {
                String lineSep = System.lineSeparator();
                List<String> lines;
                if (Files.exists(yamlFile)) {
                    byte[] rawBytes = Files.readAllBytes(yamlFile);
                    String rawText = new String(rawBytes, StandardCharsets.UTF_8);
                    if (rawText.startsWith("\uFEFF")) {
                        rawText = rawText.substring(1);
                    }
                    if (rawText.contains("\r\n")) {
                        lineSep = "\r\n";
                    } else if (rawText.contains("\n")) {
                        lineSep = "\n";
                    }
                    lines = splitLines(rawText);
                } else {
                    if (yamlFile.getParent() != null) {
                        Files.createDirectories(yamlFile.getParent());
                    }
                    lines = new ArrayList<>();
                }

                List<String> updated = lines;
                boolean appliedAny = false;
                for (Map.Entry<String, Object> entry : updates.entrySet()) {
                    String key = entry.getKey();
                    if (key == null || key.trim().isEmpty()) {
                        continue;
                    }
                    String[] parts = key.trim().split("\\.");
                    Object val = entry.getValue();
                    if (val instanceof List<?>) {
                        updated = applySetList(updated, parts, (List<?>) val);
                    } else {
                        String formattedVal = formatYamlScalar(val);
                        updated = applySetKey(updated, parts, formattedVal);
                    }
                    appliedAny = true;
                }
                if (!appliedAny) {
                    return false;
                }

                String joined = String.join(lineSep, updated) + lineSep;
                byte[] outBytes = joined.getBytes(StandardCharsets.UTF_8);
                Path parent = yamlFile.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                    tempFile = Files.createTempFile(parent, ".paybot-cfg-", ".tmp");
                } else {
                    tempFile = Files.createTempFile(".paybot-cfg-", ".tmp");
                }
                Files.write(tempFile, outBytes);
                try {
                    Files.move(tempFile, yamlFile,
                            StandardCopyOption.REPLACE_EXISTING,
                            StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException fallback) {
                    Files.move(tempFile, yamlFile, StandardCopyOption.REPLACE_EXISTING);
                }
                tempFile = null;
                return true;
            } catch (IOException e) {
                System.err.println("[Paybot] Failed to write YAML file "
                        + yamlFile.getFileName() + ": " + e.getMessage());
                return false;
            } finally {
                if (tempFile != null) {
                    try {
                        Files.deleteIfExists(tempFile);
                    } catch (IOException ignored) {
                    }
                }
            }
        }
    }

    static List<String> applySetKey(List<String> originalLines, String[] parts, String formattedVal) {
        List<String> lines = new ArrayList<>(originalLines);
        List<String> activePath = new ArrayList<>();
        List<Integer> activeIndents = new ArrayList<>();

        int deepestMatchedLevel = -1;
        int matchedParentLineIdx = -1;
        int insertIndexForParent = -1;
        int parentIndent = -2;

        for (int i = 0; i < lines.size(); i++) {
            String raw = lines.get(i);
            String trimmed = raw.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#") || isListItem(trimmed)) {
                continue;
            }
            int colonIdx = findKeyColonIndex(trimmed);
            if (colonIdx <= 0) {
                continue;
            }
            int indent = countLeadingSpaces(raw);
            String rawKeyToken = trimmed.substring(0, colonIdx).trim();
            String keyName = unquoteKey(rawKeyToken);

            while (!activeIndents.isEmpty() && indent <= activeIndents.get(activeIndents.size() - 1)) {
                activeIndents.remove(activeIndents.size() - 1);
                activePath.remove(activePath.size() - 1);
            }
            activePath.add(keyName);
            activeIndents.add(indent);

            if (pathEquals(activePath, parts)) {
                String prefix = repeatSpaces(indent) + rawKeyToken + ": " + formattedVal;
                lines.set(i, prefix);
                return lines;
            }

            int matchedPrefixLen = matchedPrefixLength(activePath, parts);
            if (matchedPrefixLen > 0 && matchedPrefixLen < parts.length) {
                if (matchedPrefixLen - 1 >= deepestMatchedLevel) {
                    deepestMatchedLevel = matchedPrefixLen - 1;
                    matchedParentLineIdx = i;
                    parentIndent = indent;
                    insertIndexForParent = findSectionEnd(lines, i, indent);
                }
            }
        }

        // Convert inline empty/null parent mapping (e.g. "card: {}") to block header before inserting children
        int childIndentStep = 2;
        if (matchedParentLineIdx >= 0 && matchedParentLineIdx < lines.size()) {
            String parentRaw = lines.get(matchedParentLineIdx);
            String parentTrimmed = parentRaw.trim();
            int colonIdx = findKeyColonIndex(parentTrimmed);
            if (colonIdx > 0) {
                String afterColon = stripInlineComment(parentTrimmed.substring(colonIdx + 1)).trim();
                if (!afterColon.isEmpty()) {
                    String rawParentKey = parentTrimmed.substring(0, colonIdx).trim();
                    lines.set(matchedParentLineIdx, repeatSpaces(parentIndent) + rawParentKey + ":");
                }
            }
            childIndentStep = detectChildIndentStep(lines, matchedParentLineIdx, parentIndent);
        }

        List<String> toInsert = new ArrayList<>();
        int startDepth = deepestMatchedLevel + 1;
        int baseIndent = (deepestMatchedLevel < 0) ? 0 : parentIndent + childIndentStep;

        for (int d = startDepth; d < parts.length; d++) {
            int curIndent = baseIndent + (d - startDepth) * 2;
            String keyToken = formatYamlKey(parts[d]);
            if (d == parts.length - 1) {
                toInsert.add(repeatSpaces(curIndent) + keyToken + ": " + formattedVal);
            } else {
                toInsert.add(repeatSpaces(curIndent) + keyToken + ":");
            }
        }

        if (insertIndexForParent >= 0 && insertIndexForParent <= lines.size()) {
            lines.addAll(insertIndexForParent, toInsert);
        } else {
            lines.addAll(toInsert);
        }
        return lines;
    }

    static List<String> applySetList(List<String> originalLines, String[] parts, List<?> items) {
        List<String> lines = new ArrayList<>(originalLines);
        List<String> activePath = new ArrayList<>();
        List<Integer> activeIndents = new ArrayList<>();

        int deepestMatchedLevel = -1;
        int matchedParentLineIdx = -1;
        int insertIndexForParent = -1;
        int parentIndent = -2;

        for (int i = 0; i < lines.size(); i++) {
            String raw = lines.get(i);
            String trimmed = raw.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#") || isListItem(trimmed)) {
                continue;
            }
            int colonIdx = findKeyColonIndex(trimmed);
            if (colonIdx <= 0) {
                continue;
            }
            int indent = countLeadingSpaces(raw);
            String rawKeyToken = trimmed.substring(0, colonIdx).trim();
            String keyName = unquoteKey(rawKeyToken);

            while (!activeIndents.isEmpty() && indent <= activeIndents.get(activeIndents.size() - 1)) {
                activeIndents.remove(activeIndents.size() - 1);
                activePath.remove(activePath.size() - 1);
            }
            activePath.add(keyName);
            activeIndents.add(indent);

            if (pathEquals(activePath, parts)) {
                int sectionEnd = findSectionEnd(lines, i, indent);
                List<String> replacement = buildYamlListBlock(indent, rawKeyToken, items);
                for (int removeIdx = sectionEnd - 1; removeIdx >= i; removeIdx--) {
                    lines.remove(removeIdx);
                }
                lines.addAll(i, replacement);
                return lines;
            }

            int matchedPrefixLen = matchedPrefixLength(activePath, parts);
            if (matchedPrefixLen > 0 && matchedPrefixLen < parts.length) {
                if (matchedPrefixLen - 1 >= deepestMatchedLevel) {
                    deepestMatchedLevel = matchedPrefixLen - 1;
                    matchedParentLineIdx = i;
                    parentIndent = indent;
                    insertIndexForParent = findSectionEnd(lines, i, indent);
                }
            }
        }

        int childIndentStep = 2;
        if (matchedParentLineIdx >= 0 && matchedParentLineIdx < lines.size()) {
            String parentRaw = lines.get(matchedParentLineIdx);
            String parentTrimmed = parentRaw.trim();
            int colonIdx = findKeyColonIndex(parentTrimmed);
            if (colonIdx > 0) {
                String afterColon = stripInlineComment(parentTrimmed.substring(colonIdx + 1)).trim();
                if (!afterColon.isEmpty()) {
                    String rawParentKey = parentTrimmed.substring(0, colonIdx).trim();
                    lines.set(matchedParentLineIdx, repeatSpaces(parentIndent) + rawParentKey + ":");
                }
            }
            childIndentStep = detectChildIndentStep(lines, matchedParentLineIdx, parentIndent);
        }

        List<String> toInsert = new ArrayList<>();
        int startDepth = deepestMatchedLevel + 1;
        int baseIndent = (deepestMatchedLevel < 0) ? 0 : parentIndent + childIndentStep;

        for (int d = startDepth; d < parts.length; d++) {
            int curIndent = baseIndent + (d - startDepth) * 2;
            String keyToken = formatYamlKey(parts[d]);
            if (d == parts.length - 1) {
                toInsert.addAll(buildYamlListBlock(curIndent, keyToken, items));
            } else {
                toInsert.add(repeatSpaces(curIndent) + keyToken + ":");
            }
        }

        if (insertIndexForParent >= 0 && insertIndexForParent <= lines.size()) {
            lines.addAll(insertIndexForParent, toInsert);
        } else {
            lines.addAll(toInsert);
        }
        return lines;
    }

    private static List<String> buildYamlListBlock(int keyIndent, String keyToken, List<?> items) {
        List<String> block = new ArrayList<>();
        if (items == null || items.isEmpty()) {
            block.add(repeatSpaces(keyIndent) + keyToken + ": []");
            return block;
        }
        block.add(repeatSpaces(keyIndent) + keyToken + ":");
        String itemPrefix = repeatSpaces(keyIndent + 2) + "- ";
        for (Object item : items) {
            block.add(itemPrefix + formatYamlScalar(item));
        }
        return block;
    }

    private static List<String> splitLines(String text) {
        if (text == null || text.isEmpty()) {
            return new ArrayList<>();
        }
        String normalized = text.replace("\r\n", "\n").replace("\r", "\n");
        if (normalized.endsWith("\n")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        if (normalized.isEmpty()) {
            return new ArrayList<>();
        }
        String[] split = normalized.split("\n", -1);
        List<String> list = new ArrayList<>(split.length);
        Collections.addAll(list, split);
        return list;
    }

    private static int detectChildIndentStep(List<String> lines, int sectionLineIdx, int sectionIndent) {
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
            return ind - sectionIndent;
        }
        return 2;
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

    private static boolean isListItem(String trimmed) {
        return "-".equals(trimmed) || trimmed.startsWith("- ");
    }

    private static int findKeyColonIndex(String trimmed) {
        if (trimmed.startsWith("'") || trimmed.startsWith("\"")) {
            char quote = trimmed.charAt(0);
            int endQuote = trimmed.indexOf(quote, 1);
            if (endQuote > 0) {
                return trimmed.indexOf(':', endQuote + 1);
            }
        }
        return trimmed.indexOf(':');
    }

    private static String stripInlineComment(String valuePart) {
        if (valuePart == null) {
            return "";
        }
        int hashIdx = valuePart.indexOf('#');
        return hashIdx >= 0 ? valuePart.substring(0, hashIdx) : valuePart;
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

    private static String formatYamlKey(String key) {
        if (key == null || key.isEmpty()) {
            return "''";
        }
        boolean allDigits = true;
        for (int i = 0; i < key.length(); i++) {
            if (!Character.isDigit(key.charAt(i))) {
                allDigits = false;
                break;
            }
        }
        if (allDigits || key.contains(":") || key.contains(" ") || key.contains("#")) {
            return "'" + key.replace("'", "''") + "'";
        }
        return key;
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
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (ch == ' ') {
                c++;
            } else if (ch == '\t') {
                c += 2;
            } else {
                break;
            }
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
