package com.paybot.managers;

import com.paybot.PayBotPlugin;
import com.paybot.core.config.CommentPreservingYamlWriter;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.logging.Level;

/**
 * SmartConfigMerger — v5.0.2
 * <p>
 * Bukkit's built-in {@code YamlConfiguration.saveConfig()} STRIPS tất cả comment khi ghi file.
 * Điều đó có nghĩa: khi admin upgrade plugin lên bản mới có thêm key, migrateConfig() thêm được
 * value nhưng KHÔNG có comment đi kèm — admin không biết key đó để làm gì, không có hướng dẫn.
 * <p>
 * SmartConfigMerger giải quyết bằng cách:
 * <ol>
 *   <li>Đọc template config.yml TỪNG DÒNG từ resources JAR (giữ nguyên comment và format)</li>
 *   <li>Parse thành danh sách "block": mỗi block = [dòng comment + blank] + [dòng key-value đầu tiên
 *       ở indent-0 + tất cả dòng con indent > 0 ngay sau]</li>
 *   <li>Với mỗi block có top-level key CHƯA CÓ trong file live của admin → append nguyên khối block
 *       vào cuối file live (giữ comment, giữ format, giữ indent)</li>
 *   <li>Không bao giờ đụng vào dòng đã có trong file live — giá trị admin tự chỉnh luôn được giữ</li>
 * </ol>
 * Cơ chế này bổ sung cho {@code migrateConfig()} (vẫn chạy trước để thêm key vào bộ nhớ): sau khi
 * migrateConfig() thêm value, SmartConfigMerger thêm BLOCK KÈM COMMENT vào file vật lý.
 * <p>
 * <b>Quan trọng:</b> SmartConfigMerger chỉ xét top-level key (indent 0). Các sub-key của 1 section
 * đã có được merge qua migrateConfig() bình thường (Bukkit YamlConfiguration đệ quy). Điều này
 * đủ vì trong thực tế thêm một hẳn top-level section mới mới cần comment hướng dẫn — thêm sub-key
 * nhỏ vào section cũ thì chỉ cần value là đủ.
 */
public class SmartConfigMerger {

    private SmartConfigMerger() {}

    /**
     * Chạy merge: đọc template từ JAR, tìm top-level key còn thiếu trong liveFile,
     * append block (kèm comment) vào cuối liveFile.
     *
     * @param plugin    instance plugin (để đọc resource + log)
     * @param liveFile  file config.yml thực tế của server này
     * @return số top-level block đã được thêm mới (0 = không có gì thay đổi)
     */
    public static int mergeWithComments(PayBotPlugin plugin, File liveFile) {
        synchronized (CommentPreservingYamlWriter.getFileLock()) {
            try (InputStream tplStream = plugin.getResource("config.yml")) {
                if (tplStream == null) return 0;

                // Read template blocks
                List<Block> templateBlocks = parseBlocks(tplStream);

                // Read existing top-level keys
                Set<String> existingTopKeys = readTopLevelKeys(liveFile);

                // Append missing blocks
                int added = 0;
                List<String> toAppend = new ArrayList<>();
                for (Block block : templateBlocks) {
                    if (block.topKey == null) continue;
                    if (existingTopKeys.contains(block.topKey)) continue;

                    if (toAppend.isEmpty()) toAppend.add("");
                    toAppend.addAll(block.lines);
                    toAppend.add("");

                    existingTopKeys.add(block.topKey);
                    added++;
                    plugin.getLogger().info("[Paybot] SmartConfigMerger: added new key '" + block.topKey
                            + "' (with comments) to config.yml.");
                }

                if (!toAppend.isEmpty()) {
                    try (PrintWriter pw = new PrintWriter(new OutputStreamWriter(new FileOutputStream(liveFile, true), StandardCharsets.UTF_8))) {
                        for (String line : toAppend) pw.println(line);
                    }
                    plugin.markConfigWritten(liveFile);
                }
                return added;

            } catch (Exception e) {
                plugin.getLogger().log(Level.WARNING, "[Paybot] SmartConfigMerger error: " + e.getMessage(), e);
                return 0;
            }
        }
    }

    /**
     * v5.0.3 [Part 18]: Chạy CẢ add lẫn remove trong 1 lần — dùng cho watcher 10s
     * (PayBotPlugin.startConfigWatcher()) để tự đồng bộ config.yml định kỳ, không
     * chỉ lúc khởi động. Trả int[]{added, removed}.
     *
     * Remove: block nào trong file live có topKey KHÔNG còn tồn tại trong template
     * hiện tại (config.yml đóng gói sẵn trong jar bản NÀY) → coi là key thừa từ bản
     * cũ, không còn tác dụng gì với plugin nữa → xoá cả key lẫn comment đi kèm.
     * Log rõ nội dung trước khi xoá (key + toàn bộ dòng) để admin xem lại log nếu
     * cần khôi phục tay. KHÔNG đụng vào key nào còn nằm trong template — an toàn
     * cho mọi giá trị admin tự chỉnh (chỉ đổi VALUE, không đổi KEY thì không sao).
     */
    public static int[] sync(PayBotPlugin plugin, File liveFile) {
        synchronized (CommentPreservingYamlWriter.getFileLock()) {
            if (liveFile == null || !liveFile.exists() || liveFile.length() == 0L) {
                return new int[]{0, 0};
            }
            try (InputStream tplStream = plugin.getResource("config.yml")) {
                if (tplStream == null) return new int[]{0, 0};

                List<Block> templateBlocks = parseBlocks(tplStream);
                Set<String> templateTopKeys = new LinkedHashSet<>();
                for (Block b : templateBlocks) if (b.topKey != null) templateTopKeys.add(b.topKey);

                List<Block> liveBlocks;
                try (InputStream liveStream = new FileInputStream(liveFile)) {
                    liveBlocks = parseBlocks(liveStream);
                }
                if (liveBlocks.isEmpty()) {
                    return new int[]{0, 0};
                }
                Set<String> existingTopKeys = new LinkedHashSet<>();
                for (Block b : liveBlocks) if (b.topKey != null) existingTopKeys.add(b.topKey);

                int removed = 0;
                int commentsRestored = 0;
                Map<String, Block> templateBlockMap = new HashMap<>();
                for (Block b : templateBlocks) if (b.topKey != null) templateBlockMap.put(b.topKey, b);

                List<String> keptLines = new ArrayList<>();
                for (Block b : liveBlocks) {
                    if (b.topKey != null && !templateTopKeys.contains(b.topKey)) {
                        boolean hasRealData = checkBlockHasRealData(b.lines);
                        if (hasRealData) {
                            plugin.getLogger().info("[Paybot] SmartConfigMerger: keeping key '" + b.topKey
                                    + "' (not in template but contains user data).");
                            keptLines.addAll(b.lines);
                            continue;
                        }
                        plugin.getLogger().info("[Paybot] SmartConfigMerger: removing unused key '" + b.topKey + "'.");
                        removed++;
                        continue;
                    }

                    if (b.topKey != null && templateBlockMap.containsKey(b.topKey)) {
                        Block tplBlock = templateBlockMap.get(b.topKey);
                        if (restoreComments(b, tplBlock)) {
                            commentsRestored++;
                            plugin.getLogger().info("[Paybot] SmartConfigMerger: restored comments for key '"
                                    + b.topKey + "'.");
                        }
                    }

                    keptLines.addAll(b.lines);
                }

                int added = 0;
                List<String> toAppend = new ArrayList<>();
                for (Block block : templateBlocks) {
                    if (block.topKey == null) continue;
                    if (existingTopKeys.contains(block.topKey)) continue;
                    if (toAppend.isEmpty()) toAppend.add("");
                    toAppend.addAll(block.lines);
                    toAppend.add("");
                    added++;
                    plugin.getLogger().info("[Paybot] SmartConfigMerger: added new key '" + block.topKey
                            + "' (with comments) to config.yml.");
                }

                if (added > 0 || removed > 0 || commentsRestored > 0) {
                    keptLines.addAll(toAppend);
                    writeLinesAtomically(liveFile.toPath(), keptLines);
                    plugin.markConfigWritten(liveFile);
                }
                return new int[]{added, removed};

            } catch (Exception e) {
                plugin.getLogger().log(Level.WARNING, "[Paybot] SmartConfigMerger.sync error: " + e.getMessage(), e);
                return new int[]{0, 0};
            }
        }
    }

    private static void writeLinesAtomically(Path target, List<String> lines) throws IOException {
        Path parent = target.getParent();
        Path tempFile = (parent != null)
                ? Files.createTempFile(parent, ".paybot-merge-", ".tmp")
                : Files.createTempFile(".paybot-merge-", ".tmp");
        try {
            String joined = String.join(System.lineSeparator(), lines) + System.lineSeparator();
            Files.write(tempFile, joined.getBytes(StandardCharsets.UTF_8));
            try {
                Files.move(tempFile, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException fallback) {
                Files.move(tempFile, target, StandardCopyOption.REPLACE_EXISTING);
            }
            tempFile = null;
        } finally {
            if (tempFile != null) {
                try { Files.deleteIfExists(tempFile); } catch (IOException ignored) {}
            }
        }
    }

    /** Tự động bổ sung các dòng comment/note bị xoá từ templateBlock vào liveBlock mà giữ nguyên giá trị cấu hình live. */
    private static boolean restoreComments(Block liveBlock, Block tplBlock) {
        if (liveBlock == null || tplBlock == null) return false;
        boolean modified = false;

        // 1. Phục hồi comment top-level trước key
        List<String> tplPreComments = new ArrayList<>();
        for (String line : tplBlock.lines) {
            if (line.trim().startsWith("#")) {
                tplPreComments.add(line);
            } else if (line.contains(":") && !line.startsWith(" ")) {
                break;
            }
        }

        boolean liveHasTopComments = false;
        for (String line : liveBlock.lines) {
            if (line.trim().startsWith("#")) {
                liveHasTopComments = true;
                break;
            } else if (line.contains(":") && !line.startsWith(" ")) {
                break;
            }
        }

        if (!liveHasTopComments && !tplPreComments.isEmpty()) {
            int topKeyIdx = 0;
            for (int i = 0; i < liveBlock.lines.size(); i++) {
                String line = liveBlock.lines.get(i);
                if (line.contains(":") && !line.startsWith(" ") && !line.trim().startsWith("#")) {
                    topKeyIdx = i;
                    break;
                }
            }
            liveBlock.lines.addAll(topKeyIdx, tplPreComments);
            modified = true;
        }

        // 2. Phục hồi comment cho các sub-key
        for (int i = 0; i < tplBlock.lines.size(); i++) {
            String tplLine = tplBlock.lines.get(i);
            if (tplLine.trim().startsWith("#") && i + 1 < tplBlock.lines.size()) {
                String nextTplLine = tplBlock.lines.get(i + 1);
                if (nextTplLine.startsWith(" ") && nextTplLine.contains(":") && !nextTplLine.trim().startsWith("#")) {
                    String subKey = extractKey(nextTplLine);
                    if (!subKey.isEmpty()) {
                        for (int j = 0; j < liveBlock.lines.size(); j++) {
                            String liveLine = liveBlock.lines.get(j);
                            if (liveLine.startsWith(" ") && liveLine.contains(":") && !liveLine.trim().startsWith("#") && extractKey(liveLine).equals(subKey)) {
                                boolean commentPresent = (j > 0 && liveBlock.lines.get(j - 1).trim().startsWith("#"));
                                if (!commentPresent) {
                                    liveBlock.lines.add(j, tplLine);
                                    modified = true;
                                }
                                break;
                            }
                        }
                    }
                }
            }
        }
        return modified;
    }

    // ─── Parsing ──────────────────────────────────────────────────────────────

    /** Một "block" trong config.yml template = các dòng comment/blank phía trước + dòng key + các dòng con. */
    private static class Block {
        String       topKey; // top-level key (không có indent, không có #), null nếu chỉ comment header
        List<String> lines = new ArrayList<>(); // TẤT CẢ dòng tạo nên block này (comment + key + children)
    }

    /**
     * Đọc InputStream của template, trả về list Block.
     * Logic:
     *   - Dòng bắt đầu bằng #, khoảng trắng, hoặc blank → pending lines (có thể là comment cho block tiếp theo)
     *   - Dòng bắt đầu bằng ký tự non-space, non-# → top-level key → bắt đầu block mới
     *   - Dòng có indent > 0 (bắt đầu bằng space) ngay sau key → thuộc block hiện tại
     */
    private static List<Block> parseBlocks(InputStream tplStream) throws IOException {
        List<String> allLines;
        try (BufferedReader br = new BufferedReader(new InputStreamReader(tplStream, StandardCharsets.UTF_8))) {
            allLines = new ArrayList<>();
            String line;
            while ((line = br.readLine()) != null) allLines.add(line);
        }

        List<Block> blocks = new ArrayList<>();
        Block current = null;
        List<String> pending = new ArrayList<>(); // comment/blank dòng chờ gắn vào block tiếp theo

        for (String line : allLines) {
            boolean isBlank   = line.isBlank();
            boolean isComment = line.startsWith("#");
            boolean isIndented = !isBlank && !isComment && line.startsWith(" ");
            boolean isTopKey  = !isBlank && !isComment && !isIndented
                    && !line.trim().startsWith("-") && line.contains(":");

            if (isTopKey) {
                // Bắt đầu block mới
                current = new Block();
                current.topKey = extractKey(line);
                current.lines.addAll(pending);
                current.lines.add(line);
                pending.clear();
                blocks.add(current);
            } else if (isIndented && current != null) {
                // Dòng con thuộc block đang mở
                current.lines.add(line);
            } else {
                // blank hoặc comment → pending (chờ xem có block tiếp theo không)
                if (current != null && !isBlank) {
                    // Comment ngay sau indented lines → thuộc block hiện tại thực ra là comment cho block MỚI
                    // Ta không gắn vào block cũ, để nó vào pending
                }
                pending.add(line);
            }
        }
        return blocks;
    }

    /** Lấy tên key từ dòng YAML top-level ("key: value" → "key", "key:" → "key"). */
    private static String extractKey(String line) {
        int colon = line.indexOf(':');
        return colon > 0 ? line.substring(0, colon).trim() : line.trim();
    }

    /** Đọc file live config.yml, trả về set tất cả top-level key đang có. */
    private static Set<String> readTopLevelKeys(File liveFile) throws IOException {
        Set<String> keys = new LinkedHashSet<>();
        if (!liveFile.exists()) return keys;
        try (BufferedReader br = new BufferedReader(new InputStreamReader(
                new FileInputStream(liveFile), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (line.isBlank() || line.startsWith("#") || line.startsWith(" ")
                        || line.trim().startsWith("-")) continue;
                String key = extractKey(line);
                if (!key.isEmpty()) keys.add(key);
            }
        }
        return keys;
    }

    private static boolean checkBlockHasRealData(List<String> lines) {
        if (lines == null || lines.isEmpty()) return false;
        if (lines.size() == 1) {
            String line = lines.get(0);
            if (!line.contains(":")) return false;
            String val = line.substring(line.indexOf(':') + 1).trim();
            return isRealValue(val);
        }
        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i).trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            if (line.startsWith("-")) {
                String val = line.substring(1).trim();
                if (val.isEmpty()) continue;
                if (val.contains(":")) {
                    String subVal = val.substring(val.indexOf(':') + 1).trim();
                    if (isRealValue(subVal)) return true;
                } else {
                    if (isRealValue(val)) return true;
                }
            } else if (line.contains(":")) {
                String val = line.substring(line.indexOf(':') + 1).trim();
                if (isRealValue(val)) return true;
            }
        }
        return false;
    }

    private static boolean isRealValue(String val) {
        return !val.isEmpty()
                && !val.equals("\"\"")
                && !val.equals("''")
                && !val.equals("false")
                && !val.equals("0")
                && !val.equals("[]");
    }
}
