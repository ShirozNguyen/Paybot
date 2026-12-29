// v5.5.5 Part 93: Folia and Folia-forks (Canvas) full audit and thread-safety compliance
package com.paybot.managers;

import com.paybot.PayBotPlugin;
import com.paybot.utils.SchedulerUtils;
import com.paybot.utils.SecuritySanitizer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/**
 * RewardDispatcher — Nơi DUY NHẤT build + thực thi lệnh thưởng cho toàn plugin.
 * <p>
 * Trước v5.0.0 (đợt fix này), logic build placeholder + dispatch command + gửi tin nhắn
 * bị copy-paste riêng ở 5 nơi khác nhau (GuiListener, PayBotPlugin x2, ApproveCommand,
 * PluginHttpServer) và mỗi nơi có 1 bug khác nhau (thiếu {player}, thiếu pháo hoa, thiếu
 * fallback offline,...). Class này gộp lại 1 chỗ duy nhất để sửa 1 lần là sửa hết.
 * <p>
 * Quy tắc bắn hiệu ứng (pháo hoa / sound / action-bar) — theo yêu cầu:
 *   - Đơn được DUYỆT (admin GUI, /approve, hoặc bot tự duyệt) MÀ player đang ONLINE
 *     tại đúng thời điểm đó → bắn hiệu ứng ngay (tier theo mệnh giá nạp).
 *   - Đơn được duyệt nhưng player OFFLINE → chỉ lưu vào hàng chờ (OfflineRewardManager),
 *     KHÔNG bắn hiệu ứng, KHÔNG spam thông báo/log (admin đã biết là duyệt rồi).
 *   - Khi player join lại và reward được giao trễ → bắn hiệu ứng tại thời điểm giao
 *     (vì lúc này player chắc chắn đang online để thấy).
 * <p>
 * Hỗ trợ NHIỀU lệnh thưởng / mệnh giá (tối đa 10, xem ChinhSuaGui + GuiListener chat-flow):
 * mỗi đơn có thể chạy 1..10 lệnh, nhưng hiệu ứng/thông báo chỉ bắn 1 LẦN cho toàn bộ đơn
 * (không bắn lại theo từng lệnh).
 *
 * Changelog:
 *   v5.0.0 — Thêm mới, gộp logic từ 5 nơi cũ + hỗ trợ thêm placeholder {player}/{amount}
 *            (Thứ 6) + offline-queue cho mọi đường duyệt (GUI/approve/webhook) (firework
 *            condition) + hook NotificationManager cho toàn bộ log/thông báo lỗi.
 *   v5.0.0 (fix 2) — Hỗ trợ multi-command (tối đa 10 lệnh/mệnh giá), đọc cả field mới
 *            "cmds" (list) và field cũ "cmd" (string) để tương thích ngược.
 */
public final class RewardDispatcher {

    private RewardDispatcher() {}

    /** Số lệnh tối đa cho phép cấu hình trên 1 mệnh giá. */
    public static final int MAX_CMDS = 30;

    /**
     * Dùng làm dấu phân tách khi LƯU TẠM nhiều lệnh thành 1 chuỗi đơn (vd. khi đưa vào
     * OfflineRewardManager — file đó đang lưu field "rewardCmd" dạng String đơn, không phải
     * List, nên ta nối nhiều lệnh lại bằng dấu này rồi tách ra lúc đọc, để KHÔNG phải đổi
     * format file offline-rewards.yml đã có từ trước (giữ tương thích ngược dữ liệu cũ)).
     */
    private static final String CMD_SEP = "\n";

    public static String joinCmds(List<String> cmds) {
        return String.join(CMD_SEP, cmds);
    }

    public static List<String> splitCmds(String joined) {
        List<String> out = new ArrayList<>();
        if (joined == null || joined.isEmpty()) return out;
        for (String s : joined.split(CMD_SEP)) {
            if (!s.isBlank()) out.add(s);
        }
        return out;
    }

    /**
     * Đọc danh sách lệnh thưởng đã cấu hình cho 1 mệnh giá + loại (card/bank).
     * Ưu tiên field mới {@code <section>.<denom>.cmds} (list, tối đa 10 lệnh — cấu hình
     * qua /chinhsuamenhgianap). Nếu không có, fallback field cũ {@code <section>.<denom>.cmd}
     * (string đơn — tương thích config cũ / config được bot Discord push xuống qua
     * receive-config, bot hiện chỉ hỗ trợ 1 lệnh/mệnh giá). Cuối cùng fallback
     * {@code reward-command} (lệnh chung toàn server).
     */
    /**
     * Parse hệ số thưởng (Rewards_Bank_Mode / Rewards_Card_Mode):
     * - Hỗ trợ "2x", 2, 2.2, "2,2" -> tự làm tròn với Math.round()
     * - Cảnh báo WARNING lên log nếu giá trị là số lẻ.
     * - Đảm bảo giá trị >= 1.
     */
    public static int parseRewardMode(PayBotPlugin plugin, String type) {
        String key = "bank".equalsIgnoreCase(type) ? "Rewards_Bank_Mode" : "Rewards_Card_Mode";
        Object raw = plugin.getConfig().get(key);
        if (raw == null) return 1;
        String rawStr = String.valueOf(raw).trim().replace(',', '.');
        if (rawStr.endsWith("x") || rawStr.endsWith("X")) {
            rawStr = rawStr.substring(0, rawStr.length() - 1).trim();
        }
        try {
            double val = Double.parseDouble(rawStr);
            int mode = (int) Math.round(val);
            if (mode < 1) mode = 1;
            if (Math.abs(val - mode) > 0.001) {
                plugin.getLogger().warning("[PayBot] CẢNH BÁO: " + key + " có giá trị lẻ '" + raw + "', đã tự động làm tròn thành " + mode + ".");
            }
            return mode;
        } catch (Exception e) {
            // v5.5.5 Part 52 [BUG NHỎ — audit]: TRƯỚC ĐÂY return 1 im lặng khi rawStr KHÔNG
            // parse được số nào cả (vd admin gõ nhầm "abc"/"2x2") — ngược đời so với nhánh phía
            // trên: giá trị CHỈ LẺ SỐ (vd "2.5", vẫn parse được) thì CÓ cảnh báo, còn giá trị SAI
            // HẲN ĐỊNH DẠNG (nặng hơn) lại KHÔNG cảnh báo gì. Thêm cảnh báo cho nhất quán.
            plugin.getLogger().warning("[PayBot] CẢNH BÁO: " + key + " có giá trị KHÔNG hợp lệ '"
                    + raw + "' (không parse được thành số), đã tự động dùng mặc định 1x.");
            return 1;
        }
    }

    /**
     * Đọc danh sách lệnh thưởng đã cấu hình cho 1 mệnh giá + loại (card/bank).
     * Hỗ trợ tách nhiều lệnh trong 1 chuỗi bằng dấu ; hoặc \n hoặc ;; hoặc §§.
     */
    public static List<String> resolveRewardCmds(PayBotPlugin plugin, int amount, String type) {
        String section = "bank".equalsIgnoreCase(type) ? "denom-rewards-bank" : "denom-rewards-card";
        List<String> list = new ArrayList<>();

        List<?> rawList = plugin.getConfig().getList(section + "." + amount + ".cmds");
        if (rawList != null) {
            for (Object o : rawList) {
                if (o == null) continue;
                String s = String.valueOf(o).trim();
                if (!s.isEmpty()) {
                    for (String part : s.split("(?:;;|§§|;|\n)")) {
                        String t = part.trim();
                        if (!t.isEmpty()) list.add(t);
                    }
                }
            }
        }
        if (list.isEmpty()) {
            String single = plugin.getConfig().getString(section + "." + amount + ".cmd", "").trim();
            if (!single.isEmpty()) {
                for (String part : single.split("(?:;;|§§|;|\n)")) {
                    String t = part.trim();
                    if (!t.isEmpty()) list.add(t);
                }
            }
        }
        if (list.isEmpty()) {
            String fallbackKey = "bank".equalsIgnoreCase(type) ? "reward-command-bank" : "reward-command-card";
            String fallback = plugin.getConfig().getString(fallbackKey, "").trim();
            if (fallback.isEmpty()) {
                fallback = plugin.getConfig().getString("reward-command", "").trim();
            }
            if (!fallback.isEmpty()) {
                for (String part : fallback.split("(?:;;|§§|;|\n)")) {
                    String t = part.trim();
                    if (!t.isEmpty()) list.add(t);
                }
            }
        }
        if (list.size() > MAX_CMDS) list = list.subList(0, MAX_CMDS);
        return list;
    }

    /**
     * Build lệnh cuối cùng từ template thô.
     */
    public static String buildFinalCmd(String rawCmdTemplate, String playerName, String rewardAmt) {
        String safePlayer = SecuritySanitizer.sanitizePlayerName(playerName);
        String safeAmt    = SecuritySanitizer.sanitizeAmount(rewardAmt);
        String cmd = rawCmdTemplate.replaceAll("\"([^\"]*)\"", "$1").trim();
        cmd = cmd.replace("[playername]", safePlayer)   // placeholder chuẩn (plugin)
                 .replace("{player}",     safePlayer)    // placeholder chuẩn (bot Discord)
                 .replace("%player_name%",safePlayer)    // PlaceholderAPI chuẩn
                 .replace("%player%",     safePlayer)    // placeholder phổ biến
                 .replace("{playername}", safePlayer)    // alias
                 .replace("[player]",     safePlayer)    // alias
                 .replace("[amount]",     safeAmt)       // placeholder chuẩn
                 .replace("{amount}",     safeAmt)       // alias bot Discord
                 .replace("%amount%",     safeAmt)       // placeholder phổ biến
                 .replace("[So luong]",   safeAmt)
                 .replace("[Số lượng]",   safeAmt);
        if (cmd.startsWith("/")) cmd = cmd.substring(1);
        return cmd;
    }

    /** Tính số lượng thưởng hiển thị/thực thi cho 1 mệnh giá, áp dụng reward-multiplier nếu có. */
    public static String computeRewardAmt(PayBotPlugin plugin, int amount, String type) {
        String section = "bank".equalsIgnoreCase(type) ? "denom-rewards-bank" : "denom-rewards-card";
        String baseStr = com.paybot.core.config.ConfigValueResolver.firstNonBlank(
                String.valueOf(amount),
                plugin.getConfig().getString(section + "." + amount + ".amt", ""));
        double mult = plugin.getConfig().getDouble("reward-multiplier", 1.0);
        if (mult > 0.0 && Math.abs(mult - 1.0) > 0.001) {
            try {
                double baseNum = Double.parseDouble(baseStr);
                long scaled = Math.max(1L, Math.round(baseNum * mult));
                return String.valueOf(scaled);
            } catch (NumberFormatException ignored) {
            }
        }
        return baseStr;
    }

    // ─── Multi-command entry points ───────────────────────────────────────────

    public static boolean dispatchOrQueue(PayBotPlugin plugin, String rewardId, String playerName,
                                           List<String> rawCmds, String rewardAmt, String denomVnd,
                                           String type, String invoiceId, String discordUid) {
        Player target = Bukkit.getPlayerExact(playerName);
        int mode = parseRewardMode(plugin, type);
        List<String> modeCmds = new ArrayList<>();
        for (int m = 0; m < mode; m++) {
            modeCmds.addAll(rawCmds);
        }

        if (target == null || !target.isOnline()) {
            plugin.getOfflineRewardManager().addReward(rewardId, playerName, joinCmds(modeCmds), rewardAmt,
                    denomVnd != null ? denomVnd : "", type, invoiceId, discordUid);
            return false;
        }
        deliverNow(plugin, target, modeCmds, rewardAmt, denomVnd, type, invoiceId, false);
        return true;
    }

    public static boolean dispatchOrQueue(PayBotPlugin plugin, String rewardId, String playerName,
                                           String singleRawCmd, String rewardAmt, String denomVnd,
                                           String type, String invoiceId, String discordUid) {
        List<String> cmds = new ArrayList<>();
        if (singleRawCmd != null && !singleRawCmd.isBlank()) {
            for (String part : singleRawCmd.split("(?:;;|§§|;|\n)")) {
                String t = part.trim();
                if (!t.isEmpty()) cmds.add(t);
            }
        }
        return dispatchOrQueue(plugin, rewardId, playerName, cmds,
                rewardAmt, denomVnd, type, invoiceId, discordUid);
    }

    /**
     * [Part 93] Chuẩn hóa tương thích 100% Folia / Canvas / Paper / Purpur:
     * - Phase 1 (Console Command): Lệnh console (Bukkit.dispatchCommand(ConsoleSender, ...))
     *   bắt buộc phải chạy trên GlobalRegionScheduler (Folia) hoặc Server Main Thread (Paper/Bukkit)
     *   thông qua SchedulerUtils.runSync().
     * - Phase 2 (Player Actions & Effects): Gửi tin nhắn (sendMessage), xóa QR map trong balo,
     *   hiệu ứng pháo hoa/sound (RewardEffectManager.trigger), ghi nhận thống kê (recordTopup),
     *   và bắn PayBotTopupEvent bắt buộc phải chạy trên EntityScheduler của target
     *   thông qua SchedulerUtils.runForPlayer().
     */
    public static void deliverNow(PayBotPlugin plugin, Player target, List<String> rawCmds, String rewardAmt,
                                   String denomVnd, String type, String invoiceId, boolean isLate) {
        if (target == null) return;

        // Phase 1: Thực thi lệnh thưởng console trên Global Region / Main thread
        SchedulerUtils.runSync(plugin, () -> {
            boolean anyFail = false;
            for (String rawCmd : rawCmds) {
                if (rawCmd == null || rawCmd.isBlank()) continue;
                String finalCmd = buildFinalCmd(rawCmd, target.getName(), rewardAmt);
                boolean ok = Bukkit.dispatchCommand(Bukkit.getConsoleSender(), finalCmd);
                NotificationManager.log(plugin, "reward-dispatch",
                        "[PayBot] Reward: /" + finalCmd + " -> " + ok + " (player=" + target.getName() + ")");
                if (!ok) {
                    anyFail = true;
                    NotificationManager.warn(plugin, "reward-invalid",
                            "[PayBot] Reward command THẤT BẠI cho " + target.getName() + ": /" + finalCmd);
                }
            }
            if (anyFail) {
                NotificationManager.notifyAdmins(plugin, "reward-invalid",
                        "§c[PayBot] §fCó §e1+ §flệnh reward lỗi cho §e" + target.getName()
                                + "§f — kiểm tra console!");
            }

            // Phase 2: Dispatch các thao tác đụng tới Player / Inventory sang EntityScheduler của player
            SchedulerUtils.runForPlayer(plugin, target, () ->
                deliverPlayerEffectsSync(plugin, target, rewardAmt, denomVnd, type, invoiceId, isLate));
        });
    }

    private static void deliverPlayerEffectsSync(PayBotPlugin plugin, Player target, String rewardAmt,
                                                 String denomVnd, String type, String invoiceId, boolean isLate) {
        if (!target.isOnline()) return;
        boolean isBank = "bank".equalsIgnoreCase(type);

        String lateSuffix = isLate ? " (Xử lý trễ)" : "";
        if (isBank) {
            target.sendMessage(PayBotPlugin.f("§a§l[PayBot] §r§aThanh toán thành công!" + lateSuffix));
            if (denomVnd != null && !denomVnd.isEmpty()) {
                try {
                    target.sendMessage("§7Số tiền: §f" + formatVnd(Integer.parseInt(denomVnd)) + " VND");
                } catch (NumberFormatException ignored) {}
            }
            if (invoiceId != null && !invoiceId.isEmpty()) {
                plugin.getQRMapManager().removeQRMap(target, invoiceId);
            }
        } else {
            target.sendMessage(PayBotPlugin.f("§a[PayBot] §fThẻ của bạn đã được xử lý thành công!" + lateSuffix));
        }

        int tierAmount = parseAmountForTier(denomVnd, rewardAmt);
        RewardEffectManager.trigger(plugin, target, tierAmount);

        // v5.0.0 (Phase B): ghi nhận thống kê tổng nạp cho PlaceholderAPI và bắn PayBotTopupEvent
        if (denomVnd != null && !denomVnd.isEmpty()) {
            try {
                long parsedVnd = Long.parseLong(denomVnd.trim());
                plugin.getTopupStatsManager().recordTopup(target.getName(), parsedVnd, type != null ? type.toUpperCase() : "BANK");
                Bukkit.getPluginManager().callEvent(new com.paybot.events.PayBotTopupEvent(
                        target.getName(), parsedVnd, type != null ? type.toUpperCase() : "BANK", invoiceId
                ));
                // v7.0.0 (Part 161): Phat song IPC sang Bot Discord
                try {
                    plugin.getDiscordIpcClient().notifyPaymentAsync(target.getName(), type != null ? type.toUpperCase() : "BANK", (int) parsedVnd, invoiceId != null ? invoiceId : "");
                } catch (Throwable ignored) {}
            } catch (NumberFormatException e) {
                plugin.getLogger().warning("[PayBot] deliverPlayerEffectsSync: denomVnd='" + denomVnd
                        + "' không parse được — BỎ QUA ghi thống kê topup + PayBotTopupEvent cho "
                        + target.getName() + " (reward vẫn đã phát bình thường, chỉ thống kê bị thiếu).");
            }
        }
    }

    /** Overload tiện lợi cho nơi chỉ có 1 lệnh đơn. */
    public static void deliverNow(PayBotPlugin plugin, Player target, String singleRawCmd, String rewardAmt,
                                   String denomVnd, String type, String invoiceId, boolean isLate) {
        deliverNow(plugin, target, List.of(singleRawCmd), rewardAmt, denomVnd, type, invoiceId, isLate);
    }

    private static int parseAmountForTier(String denomVnd, String rewardAmt) {
        try {
            if (denomVnd != null && !denomVnd.isEmpty()) return Integer.parseInt(denomVnd.trim());
        } catch (NumberFormatException ignored) {}
        try {
            return Integer.parseInt(rewardAmt.trim());
        } catch (Exception ignored) {
            return 0;
        }
    }

    private static String formatVnd(int amount) {
        StringBuilder sb = new StringBuilder(String.valueOf(amount));
        for (int i = sb.length() - 3; i > 0; i -= 3) sb.insert(i, '.');
        return sb.toString();
    }
}
