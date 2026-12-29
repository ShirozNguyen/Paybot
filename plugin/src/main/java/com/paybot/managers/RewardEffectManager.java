// v5.5.5 Part 93: Folia and Folia-forks (Canvas) full audit and thread-safety compliance
package com.paybot.managers;

import com.paybot.PayBotPlugin;
import com.paybot.utils.SchedulerUtils;
import org.bukkit.*;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.inventory.meta.FireworkMeta;

import java.util.concurrent.ThreadLocalRandom;

/**
 * RewardEffectManager — hiệu ứng pháo hoa, âm thanh và thông báo action-bar
 * khi player nạp thành công.
 *
 * Config keys:
 *   Reward_Firework:     true/false  — bắn 2 quả pháo hoa (cách nhau 2 giây)
 *   Reward_Sound:        true/false  — âm thanh level-up (<100k) hoặc epic (≥100k)
 *   Reward_Notification: true/false  — thông báo action-bar màu xanh lá
 *
 * Changelog:
 *   v4.1.0 — Tái tạo từ .class (file nguồn gốc không có trong ZIP)
 *   v5.0.0 — Gọi qua NotificationManager (toggle "firework-fail" trong notifications:).
 *            Lưu ý: trigger() chỉ được gọi khi player ĐÃ XÁC NHẬN online (xem RewardDispatcher) —
 *            đơn duyệt lúc player offline sẽ KHÔNG gọi method này (xử lý ở RewardDispatcher).
 */
public class RewardEffectManager {

    private RewardEffectManager() {}

    /**
     * Kích hoạt tất cả hiệu ứng được cấu hình cho player vừa nạp thành công.
     * Phải gọi từ main thread hoặc entity scheduler của player.
     *
     * @param plugin  plugin instance
     * @param player  người chơi nhận thưởng
     * @param amount  số tiền nạp (VND), dùng để chọn hiệu ứng phù hợp
     */
    public static void trigger(PayBotPlugin plugin, Player player, int amount) {
        if (player == null || !player.isOnline()) return;
        boolean firework = plugin.getConfig().contains("effects.firework")
                ? plugin.getConfig().getBoolean("effects.firework", true)
                : plugin.getConfig().getBoolean("Reward_Firework", true);
        boolean sound = plugin.getConfig().contains("effects.sound")
                ? plugin.getConfig().getBoolean("effects.sound", true)
                : plugin.getConfig().getBoolean("Reward_Sound", true);
        boolean notification = plugin.getConfig().contains("effects.notification")
                ? plugin.getConfig().getBoolean("effects.notification", true)
                : plugin.getConfig().getBoolean("Reward_Notification", true);

        if (notification) {
            String customMsg = com.paybot.core.config.ConfigValueResolver.firstNonBlank(
                    "", plugin.getConfig().getString("effects.notification-message", ""));
            if (!customMsg.isEmpty()) {
                String formatted = customMsg
                        .replace("{player}", player.getName())
                        .replace("[playername]", player.getName())
                        .replace("{amount}", formatVnd(amount))
                        .replace("[amount]", formatVnd(amount));
                player.sendMessage(com.paybot.utils.ColorGradientUtil.colorize(formatted));
            }
            player.sendTitle("", "§a§l✓ Nạp " + formatVnd(amount) + " VND thành công!", 5, 40, 15);
        }

        if (sound) {
            String customSound = com.paybot.core.config.ConfigValueResolver.firstNonBlank(
                    "", plugin.getConfig().getString("effects.sound-name", ""));
            if (!customSound.isEmpty() && !"ui.toast.challenge_complete".equalsIgnoreCase(customSound)) {
                try {
                    player.playSound(player.getLocation(), customSound, 1f, 1f);
                } catch (Throwable ignored) {
                    player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f);
                }
            } else if (amount >= 100_000) {
                player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 0.8f);
                SchedulerUtils.runForPlayerLater(plugin, player, () -> {
                    if (player.isOnline())
                        player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.5f, 1.2f);
                }, 10L);
            } else {
                player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f);
            }
        }

        if (firework) {
            spawnFirework(plugin, player);
            // [Part 45] spawnFirework spawn entity tại location player → runForPlayerLater.
            SchedulerUtils.runForPlayerLater(plugin, player, () -> {
                if (player.isOnline()) spawnFirework(plugin, player);
            }, 40L); // 2 giây sau
        }
    }

    // ─── Helpers ──────────────────────────────────────────────────────────────

    private static void spawnFirework(PayBotPlugin plugin, Player player) {
        if (player == null || !player.isOnline()) return;
        try {
            Firework fw = player.getWorld().spawn(player.getLocation(), Firework.class);
            FireworkMeta meta = fw.getFireworkMeta();
            meta.addEffect(FireworkEffect.builder()
                    .withColor(randomColor(), Color.YELLOW)
                    .withFade(Color.WHITE)
                    .with(FireworkEffect.Type.BALL_LARGE)
                    .trail(true)
                    .flicker(true)
                    .build());
            meta.setPower(1);
            fw.setFireworkMeta(meta);
        } catch (Exception e) {
            NotificationManager.warn(plugin, "firework-fail",
                    "[RewardEffect] Không thể tạo firework/thành tựu epic: " + e.getMessage());
        }
    }

    private static Color randomColor() {
        Color[] colors = {Color.RED, Color.BLUE, Color.GREEN, Color.AQUA,
                          Color.PURPLE, Color.ORANGE, Color.LIME};
        return colors[ThreadLocalRandom.current().nextInt(colors.length)];
    }

    /**
     * v5.0.0 — Hiện thông báo on-screen (sendTitle) NGAY khi plugin xác nhận NHẬN ĐƯỢC
     * thanh toán thật (card/bank), TRƯỚC khi admin duyệt và phần thưởng thực sự được cấp.
     * <p>
     * Trước đây bước này chỉ gửi 1 dòng chat thường — khiến nạp thật "kém cảm giác" hơn
     * hẳn so với /testnapbank, /testnapthe (giả lập đi thẳng tới trigger() ở trên, có
     * popup to ngay). Method này KHÔNG thay thế trigger() (vẫn chạy đầy đủ khi admin
     * duyệt xong — xem RewardDispatcher), chỉ thêm phản hồi tức thì tại thời điểm phát
     * hiện thanh toán, dùng CHUNG toggle "Reward_Notification" để admin có thể tắt nếu
     * không muốn 2 lần popup (lúc nhận + lúc duyệt).
     *
     * @param plugin  plugin instance
     * @param player  người chơi vừa thanh toán (null/offline → bỏ qua an toàn)
     * @param amount  số tiền đã thanh toán (VND)
     */
    public static void notifyPaymentReceived(PayBotPlugin plugin, Player player, int amount) {
        if (player == null || !player.isOnline()) return;
        boolean notification = plugin.getConfig().contains("effects.notification")
                ? plugin.getConfig().getBoolean("effects.notification", true)
                : plugin.getConfig().getBoolean("Reward_Notification", true);
        if (!notification) return;
        // [Part 45] sendTitle đụng entity player → tự dispatch, không giả định caller
        // đã ở đúng thread (audit phát hiện cả 3 nơi gọi hiện tại đều gọi qua runSync/Global).
        SchedulerUtils.runForPlayer(plugin, player, () ->
            player.sendTitle("§a§l✓ Đã nhận thanh toán!", "§7" + formatVnd(amount) + " VND — đang chờ admin duyệt...", 5, 50, 15));
    }

    private static String formatVnd(int amount) {
        StringBuilder sb = new StringBuilder(String.valueOf(amount));
        int len = sb.length();
        for (int i = len - 3; i > 0; i -= 3) sb.insert(i, '.');
        return sb.toString();
    }
}
