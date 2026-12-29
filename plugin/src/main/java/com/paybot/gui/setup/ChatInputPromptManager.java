package com.paybot.gui.setup;

import com.paybot.PayBotPlugin;
import com.paybot.core.brand.PaybotBrand;
import com.paybot.core.config.ConfigValueResolver;
import com.paybot.core.database.SqlIdentifierValidator;
import com.paybot.core.gui.PaybotMenuSpec;
import com.paybot.managers.PlayerCooldownManager;
import com.paybot.milestone.MilestoneManager;
import com.paybot.utils.SchedulerUtils;
import org.bukkit.entity.Player;

import java.io.File;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages private admin chat prompt sessions for setup GUI edits.
 * Persists all edits cleanly to disk and cleans up sessions on quit.
 *
 * @version 2.0.0
 */
public class ChatInputPromptManager {

    private final PayBotPlugin plugin;
    private final SetupGuiManager guiManager;
    private final Map<UUID, PromptSession> activeSessions = new ConcurrentHashMap<>();

    public ChatInputPromptManager(PayBotPlugin plugin, SetupGuiManager guiManager) {
        this.plugin = plugin;
        this.guiManager = guiManager;
    }

    public boolean isAwaitingInput(UUID playerId) {
        return playerId != null && activeSessions.containsKey(playerId);
    }

    public void clearSession(UUID playerId) {
        if (playerId != null) {
            activeSessions.remove(playerId);
        }
    }

    public void startCardConfigWithNotice(Player player, String nextPromptKey, String nextFieldName, SetupMenuType returnMenu) {
        if (player == null) return;
        activeSessions.put(player.getUniqueId(), new PromptSession("CARD_NOTICE_GATE", nextFieldName, returnMenu, nextPromptKey, null));
        SchedulerUtils.runForPlayer(plugin, player, () -> {
            player.closeInventory();
            for (String line : com.paybot.core.payment.CardCallbackNoticeGate.getNoticeLines()) {
                player.sendMessage(line);
            }
        });
    }

    public void startCardActionWithNotice(Player player, String actionTitle, SetupMenuType returnMenu, Runnable onAcknowledged) {
        if (player == null) return;
        activeSessions.put(player.getUniqueId(), new PromptSession("CARD_NOTICE_GATE", actionTitle, returnMenu, null, onAcknowledged));
        SchedulerUtils.runForPlayer(plugin, player, () -> {
            player.closeInventory();
            for (String line : com.paybot.core.payment.CardCallbackNoticeGate.getNoticeLines()) {
                player.sendMessage(line);
            }
        });
    }

    public void startSession(Player player, String promptKey, String fieldName, SetupMenuType returnMenu) {
        if (player == null) return;
        activeSessions.put(player.getUniqueId(), new PromptSession(promptKey, fieldName, returnMenu));
        SchedulerUtils.runForPlayer(plugin, player, () -> {
            player.closeInventory();
            player.sendMessage("§e[Paybot Setup] §fHãy nhập §a" + fieldName + " §fvào khung chat:");
            if ("SEPAY_TOKEN".equals(promptKey)) {
                sendSepayPartnerLink(player);
            }
            player.sendMessage("§7(Tin nhắn chỉ bạn thấy — gõ §c'huy' §7hoặc §c'cancel' §7để quay lại menu).");
        });
    }

    private void sendSepayPartnerLink(Player player) {
        String partnerUrl = PaybotBrand.SEPAY_REGISTER_URL;
        try {
            net.kyori.adventure.text.Component msg = net.kyori.adventure.text.Component.text("§fChưa có tài khoản SePay? Tạo tài khoản ")
                    .append(net.kyori.adventure.text.Component.text("tại đây")
                            .color(net.kyori.adventure.text.format.NamedTextColor.YELLOW)
                            .decorate(net.kyori.adventure.text.format.TextDecoration.UNDERLINED)
                            .clickEvent(net.kyori.adventure.text.event.ClickEvent.openUrl(partnerUrl))
                            .hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(
                                    net.kyori.adventure.text.Component.text("§eBấm để mở trang đăng ký SePay"))))
                    .append(net.kyori.adventure.text.Component.text("§f."));
            player.sendMessage(msg);
        } catch (Throwable t) {
            try {
                net.md_5.bungee.api.chat.TextComponent base = new net.md_5.bungee.api.chat.TextComponent("§fChưa có tài khoản SePay? Tạo tài khoản ");
                net.md_5.bungee.api.chat.TextComponent link = new net.md_5.bungee.api.chat.TextComponent("tại đây");
                link.setColor(net.md_5.bungee.api.ChatColor.YELLOW);
                link.setUnderlined(true);
                link.setClickEvent(new net.md_5.bungee.api.chat.ClickEvent(net.md_5.bungee.api.chat.ClickEvent.Action.OPEN_URL, partnerUrl));
                link.setHoverEvent(new net.md_5.bungee.api.chat.HoverEvent(net.md_5.bungee.api.chat.HoverEvent.Action.SHOW_TEXT,
                        new net.md_5.bungee.api.chat.ComponentBuilder("§eBấm để mở trang đăng ký SePay").create()));
                base.addExtra(link);
                base.addExtra(new net.md_5.bungee.api.chat.TextComponent("§f."));
                player.spigot().sendMessage(base);
            } catch (Throwable t2) {
                player.sendMessage("§fChưa có tài khoản SePay? Tạo tài khoản §e§ntại đây§r: §b" + partnerUrl);
            }
        }
    }

    public void handleInput(Player player, String rawInput) {
        if (player == null) return;
        PromptSession session = activeSessions.remove(player.getUniqueId());
        if (session == null) return;

        String input = rawInput != null ? rawInput.trim() : "";

        if ("CARD_NOTICE_GATE".equals(session.promptKey)) {
            if (com.paybot.core.payment.CardCallbackNoticeGate.isCancelled(input)) {
                player.sendMessage("§e[Paybot Setup] §7Đã hủy cấu hình thẻ cào. Đang quay lại menu...");
                guiManager.openMenu(player, session.returnMenu);
                return;
            }
            if (!com.paybot.core.payment.CardCallbackNoticeGate.isAcknowledged(input)) {
                activeSessions.put(player.getUniqueId(), session);
                player.sendMessage("§e[Paybot Setup] §fBạn vui lòng nhắn §a§lOk §fđể xác nhận đã đọc lưu ý Callback URL rồi mới tiếp tục (hoặc gõ §chuy§f).");
                return;
            }
            player.sendMessage("§a[Paybot Setup] §f✓ Đã xác nhận lưu ý Callback URL. Đang tiếp tục cấu hình...");
            if (session.deferredAction != null) {
                SchedulerUtils.runForPlayer(plugin, player, session.deferredAction);
                return;
            }
            if (session.nextPromptKey != null) {
                startSession(player, session.nextPromptKey, session.fieldName, session.returnMenu);
                return;
            }
            guiManager.openMenu(player, session.returnMenu);
            return;
        }

        if ("huy".equalsIgnoreCase(input) || "cancel".equalsIgnoreCase(input)) {
            player.sendMessage("§e[Paybot Setup] §7Đã hủy thao tác nhập. Đang mở lại menu...");
            guiManager.openMenu(player, session.returnMenu);
            return;
        }

        File configFile = new File(plugin.getDataFolder(), "config.yml");
        File milestoneFile = new File(plugin.getDataFolder(), "milestones.yml");
        File mysqlFile = new File(plugin.getDataFolder(), "mysql.yml");

        boolean handledDynamic = handleDynamicPrefixes(player, session.promptKey, input, configFile);
        if (!handledDynamic) {
            switch (session.promptKey) {
                case "SEPAY_TOKEN": {
                    Map<String, Object> updates = new LinkedHashMap<>();
                    updates.put("sepay.api-token", input);
                    updates.put("sepay-api.api-token", input);
                    updates.put("sepay.configured", true);
                    updates.put("sepay-api.enabled", true);
                    if (persistConfigKeys(player, configFile, updates)) {
                        player.sendMessage("§a[Paybot Setup] §f✓ Đã cập nhật API Token SePay thành công!");
                    }
                    break;
                }

                case "SEPAY_STK": {
                    Map<String, Object> updates = new LinkedHashMap<>();
                    updates.put("sepay.account-number", input);
                    updates.put("sepay.bank-account", input);
                    updates.put("sepay-api.bank-account-number", input);
                    if (persistConfigKeys(player, configFile, updates)) {
                        player.sendMessage("§a[Paybot Setup] §f✓ Đã cập nhật Số tài khoản SePay: §e" + input);
                    }
                    break;
                }

                case "SEPAY_BANK":
                    if (writeDual(player, configFile, "sepay.bank-name", "sepay-api.bank-short-name", input)) {
                        player.sendMessage("§a[Paybot Setup] §f✓ Đã cập nhật Ngân hàng SePay: §e" + input);
                    }
                    break;

                case "SEPAY_PREFIX":
                    BankPrefixValidator.ValidationResult valRes = BankPrefixValidator.validate(input);
                    if (!valRes.isValid()) {
                        player.sendMessage("§c[Paybot Setup] ✗ Lỗi: " + valRes.getErrorMessage());
                        activeSessions.put(player.getUniqueId(), session);
                        return;
                    }
                    if (writeDual(player, configFile, "sepay.prefix", "transfer-content.prefix", input)) {
                        player.sendMessage("§a[Paybot Setup] §f✓ Đã cập nhật Prefix chuyển khoản: §e" + input);
                    }
                    break;

                case "SEPAY_POLL_CUSTOM":
                    try {
                        int sec = Integer.parseInt(input);
                        if (sec < 5 || sec > 3600) {
                            player.sendMessage("§c[Paybot Setup] ✗ Tần suất quét SePay phải từ 5 đến 3600 giây!");
                            activeSessions.put(player.getUniqueId(), session);
                            return;
                        }
                        if (writeDual(player, configFile, "sepay.poll-interval-seconds", "sepay-api.poll-interval-seconds", sec)) {
                            plugin.restartSePayPollTask();
                            player.sendMessage("§a[Paybot Setup] §f✓ Đã cập nhật tần suất quét SePay: §e" + sec + " giây");
                        }
                    } catch (NumberFormatException e) {
                        player.sendMessage("§c[Paybot Setup] ✗ Vui lòng chỉ nhập số nguyên (5 - 3600)!");
                        activeSessions.put(player.getUniqueId(), session);
                        return;
                    }
                    break;

                case "DISCORD_TOKEN":
                    if (persistSingleConfigKey(player, configFile, "discord.bot-token", input)) {
                        player.sendMessage("§a[Paybot Setup] §f✓ Đã cập nhật Bot Token Discord thành công!");
                    }
                    break;

                case "DISCORD_GUILD_ID":
                    if (persistSingleConfigKey(player, configFile, "discord.guild-id", input)) {
                        player.sendMessage("§a[Paybot Setup] §f✓ Đã cập nhật Guild ID Discord: §e" + input);
                    }
                    break;

                case "DISCORD_CHANNEL_ID":
                    if (persistSingleConfigKey(player, configFile, "discord.notify-channel-id", input)) {
                        player.sendMessage("§a[Paybot Setup] §f✓ Đã cập nhật Kênh thông báo Discord: §e" + input);
                    }
                    break;

                case "DISCORD_IPC_PORT":
                    try {
                        int port = Integer.parseInt(input);
                        if (port < 1024 || port > 65535) {
                            player.sendMessage("§c[Paybot Setup] ✗ Port IPC phải nằm trong khoảng 1024 - 65535!");
                            activeSessions.put(player.getUniqueId(), session);
                            return;
                        }
                        if (persistSingleConfigKey(player, configFile, "discord.ipc-port", port)) {
                            player.sendMessage("§a[Paybot Setup] §f✓ Đã cập nhật Port IPC: §e" + port);
                        }
                    } catch (NumberFormatException e) {
                        player.sendMessage("§c[Paybot Setup] ✗ Vui lòng chỉ nhập số nguyên cho Port!");
                        activeSessions.put(player.getUniqueId(), session);
                        return;
                    }
                    break;

                case "CARD_SITE":
                case "CARD_CUSTOM_URL": {
                    String resolvedCardUrl = com.paybot.core.payment.CustomCardEndpointResolver.resolveSafeEndpoint(input);
                    if (resolvedCardUrl == null) {
                        player.sendMessage("§c[Paybot Setup] ✗ URL/Tên miền cổng thẻ không hợp lệ hoặc bị chặn (chỉ chấp nhận tên miền công khai / https://...).");
                        activeSessions.put(player.getUniqueId(), session);
                        return;
                    }
                    Map<String, Object> updates = new LinkedHashMap<>();
                    updates.put("card.site", input);
                    updates.put("card.partner-url", input);
                    updates.put("card-api.site", input);
                    if (persistConfigKeys(player, configFile, updates)) {
                        player.sendMessage("§a[Paybot Setup] §f✓ Đã lưu cổng gạch thẻ: §e" + input + " §7(Endpoint: §b" + resolvedCardUrl + "§7)");
                    }
                    break;
                }

                case "CARD_PARTNER_ID": {
                    String existingKey = ConfigValueResolver.resolveCardPartnerKey(
                            plugin.getConfig().getString("card.partner-key", ""),
                            plugin.getConfig().getString("card-api.partner-key", ""),
                            "");
                    boolean ready = ConfigValueResolver.isConfiguredValue(input)
                            && ConfigValueResolver.isConfiguredValue(existingKey);
                    Map<String, Object> updates = new LinkedHashMap<>();
                    updates.put("card.partner-id", input);
                    updates.put("card-api.partner-id", input);
                    updates.put("card.configured", ready);
                    updates.put("card-api.configured", ready);
                    if (persistConfigKeys(player, configFile, updates)) {
                        player.sendMessage("§a[Paybot Setup] §f✓ Đã cập nhật Partner ID thành công!");
                    }
                    break;
                }

                case "CARD_PARTNER_KEY": {
                    String existingId = ConfigValueResolver.resolveCardPartnerId(
                            plugin.getConfig().getString("card.partner-id", ""),
                            plugin.getConfig().getString("card-api.partner-id", ""),
                            "");
                    boolean ready = ConfigValueResolver.isConfiguredValue(existingId)
                            && ConfigValueResolver.isConfiguredValue(input);
                    Map<String, Object> updates = new LinkedHashMap<>();
                    updates.put("card.partner-key", input);
                    updates.put("card-api.partner-key", input);
                    updates.put("card.configured", ready);
                    updates.put("card-api.configured", ready);
                    if (persistConfigKeys(player, configFile, updates)) {
                        player.sendMessage("§a[Paybot Setup] §f✓ Đã cập nhật Partner Key thành công!");
                    }
                    break;
                }

                case "DB_MYSQL_HOST": {
                    boolean okMysql = CommentPreservingConfigWriter.updateKey(mysqlFile, "host", input);
                    boolean okCfg = persistSingleConfigKey(player, configFile, "mysql.host", input);
                    if (okMysql && okCfg) {
                        player.sendMessage("§a[Paybot Setup] §f✓ Đã cập nhật MySQL Host: §e" + input);
                    }
                    break;
                }

                case "DB_MYSQL_PORT":
                    try {
                        int port = Integer.parseInt(input);
                        if (port < 1 || port > 65535) {
                            player.sendMessage("§c[Paybot Setup] ✗ MySQL Port phải từ 1 đến 65535!");
                            activeSessions.put(player.getUniqueId(), session);
                            return;
                        }
                        boolean okMysql = CommentPreservingConfigWriter.updateKey(mysqlFile, "port", port);
                        boolean okCfg = persistSingleConfigKey(player, configFile, "mysql.port", port);
                        if (okMysql && okCfg) {
                            player.sendMessage("§a[Paybot Setup] §f✓ Đã cập nhật MySQL Port: §e" + port);
                        }
                    } catch (NumberFormatException e) {
                        player.sendMessage("§c[Paybot Setup] ✗ Vui lòng chỉ nhập số nguyên cho MySQL Port!");
                        activeSessions.put(player.getUniqueId(), session);
                        return;
                    }
                    break;

                case "DB_MYSQL_NAME": {
                    if (!SqlIdentifierValidator.isValid(input)) {
                        player.sendMessage("§c[Paybot Setup] ✗ Tên Database chỉ cho phép chữ cái, số và dấu gạch dưới (_).");
                        activeSessions.put(player.getUniqueId(), session);
                        return;
                    }
                    boolean okMysql = CommentPreservingConfigWriter.updateKey(mysqlFile, "database", input);
                    boolean okCfg = persistSingleConfigKey(player, configFile, "mysql.database", input);
                    if (okMysql && okCfg) {
                        player.sendMessage("§a[Paybot Setup] §f✓ Đã cập nhật MySQL Database: §e" + input);
                    }
                    break;
                }

                case "DB_MYSQL_USER": {
                    boolean okMysql = CommentPreservingConfigWriter.updateKey(mysqlFile, "username", input);
                    boolean okCfg = writeDual(player, configFile, "mysql.username", "mysql.user", input);
                    if (okMysql && okCfg) {
                        player.sendMessage("§a[Paybot Setup] §f✓ Đã cập nhật MySQL Username: §e" + input);
                    }
                    break;
                }

                case "DB_MYSQL_PASS": {
                    boolean okMysql = CommentPreservingConfigWriter.updateKey(mysqlFile, "password", input);
                    boolean okCfg = persistSingleConfigKey(player, configFile, "mysql.password", input);
                    if (okMysql && okCfg) {
                        player.sendMessage("§a[Paybot Setup] §f✓ Đã cập nhật MySQL Password thành công!");
                    }
                    break;
                }

                case "CONTAINER_TITLE_BANK":
                    if (persistSingleConfigKey(player, configFile, "gui.title-bank", input)) {
                        player.sendMessage("§a[Paybot Setup] §f✓ Đã cập nhật Tiêu đề GUI /napbank: " + input);
                    }
                    break;

                case "CONTAINER_TITLE_CARD":
                    if (persistSingleConfigKey(player, configFile, "gui.title-card", input)) {
                        player.sendMessage("§a[Paybot Setup] §f✓ Đã cập nhật Tiêu đề GUI /napthe: " + input);
                    }
                    break;

                case "REWARD_CMD_BANK":
                case "REWARD_FALLBACK_BANK":
                    if (persistSingleConfigKey(player, configFile, "reward-command-bank", input)) {
                        player.sendMessage("§a[Paybot Setup] §f✓ Đã cập nhật Lệnh thưởng Bank dự phòng: §e" + input);
                    }
                    break;

                case "REWARD_CMD_CARD":
                case "REWARD_FALLBACK_CARD":
                    if (persistSingleConfigKey(player, configFile, "reward-command-card", input)) {
                        player.sendMessage("§a[Paybot Setup] §f✓ Đã cập nhật Lệnh thưởng Thẻ Cào dự phòng: §e" + input);
                    }
                    break;

                case "REWARD_SOUND_NAME":
                    if (persistSingleConfigKey(player, configFile, "effects.sound-name", input)) {
                        player.sendMessage("§a[Paybot Setup] §f✓ Đã cập nhật Sound ID: §e" + input);
                    }
                    break;

                case "REWARD_NOTIF_MSG":
                    if (persistSingleConfigKey(player, configFile, "effects.notification-message", input)) {
                        player.sendMessage("§a[Paybot Setup] §f✓ Đã cập nhật Tin nhắn chúc mừng: §f" + input);
                    }
                    break;

                case "CUSTOM_RESET_DAYS":
                    try {
                        int days = Integer.parseInt(input);
                        if (days <= 0) {
                            player.sendMessage("§c[Paybot Setup] ✗ Số ngày phải là số nguyên dương > 0!");
                            activeSessions.put(player.getUniqueId(), session);
                            return;
                        }
                        CommentPreservingConfigWriter.updateKey(milestoneFile, "reset-cycle.custom-days", days);
                        player.sendMessage("§a[Paybot Setup] §f✓ Đã đặt chu kỳ reset mỗi §e" + days + " ngày!");
                    } catch (NumberFormatException e) {
                        player.sendMessage("§c[Paybot Setup] ✗ Vui lòng chỉ nhập số nguyên dương!");
                        activeSessions.put(player.getUniqueId(), session);
                        return;
                    }
                    break;

                case "COOLDOWN_QR_CUSTOM":
                    try {
                        int sec = Integer.parseInt(input);
                        if (sec < 0) {
                            player.sendMessage("§c[Paybot Setup] ✗ Số giây phải >= 0 (0 = TẮT)!");
                            activeSessions.put(player.getUniqueId(), session);
                            return;
                        }
                        PlayerCooldownManager.getInstance().setQrMapSeconds(sec);
                        if (writeDual(player, configFile, "cooldown.qr-map-seconds", "cooldown.qr", sec)) {
                            player.sendMessage("§a[Paybot Setup] §f✓ Đã cập nhật Cooldown QR Map: §e" + (sec == 0 ? "TẮT" : sec + " giây"));
                        }
                    } catch (NumberFormatException e) {
                        player.sendMessage("§c[Paybot Setup] ✗ Vui lòng chỉ nhập số nguyên >= 0!");
                        activeSessions.put(player.getUniqueId(), session);
                        return;
                    }
                    break;

                case "COOLDOWN_CARD_CUSTOM":
                    try {
                        int sec = Integer.parseInt(input);
                        if (sec < 0) {
                            player.sendMessage("§c[Paybot Setup] ✗ Số giây phải >= 0 (0 = TẮT)!");
                            activeSessions.put(player.getUniqueId(), session);
                            return;
                        }
                        PlayerCooldownManager.getInstance().setCardSubmitSeconds(sec);
                        if (writeDual(player, configFile, "cooldown.card-submit-seconds", "cooldown.card", sec)) {
                            player.sendMessage("§a[Paybot Setup] §f✓ Đã cập nhật Cooldown nạp thẻ: §e" + (sec == 0 ? "TẮT" : sec + " giây"));
                        }
                    } catch (NumberFormatException e) {
                        player.sendMessage("§c[Paybot Setup] ✗ Vui lòng chỉ nhập số nguyên >= 0!");
                        activeSessions.put(player.getUniqueId(), session);
                        return;
                    }
                    break;

                case "SIMULATION_TEST_AMOUNT":
                    try {
                        String clean = input.replace(".", "").replace(",", "").replace("_", "").trim();
                        int amt = Integer.parseInt(clean);
                        if (amt <= 0) {
                            player.sendMessage("§c[Paybot Setup] ✗ Số tiền test phải > 0!");
                            activeSessions.put(player.getUniqueId(), session);
                            return;
                        }
                        com.paybot.gui.GuiListener.simulateBankSuccess(plugin, player, amt);
                    } catch (NumberFormatException e) {
                        player.sendMessage("§c[Paybot Setup] ✗ Vui lòng chỉ nhập số (ví dụ: 50000)!");
                        activeSessions.put(player.getUniqueId(), session);
                        return;
                    }
                    return;

                case "MILESTONE_RESET_INTERVAL":
                    try {
                        int interval = Integer.parseInt(input);
                        if (interval <= 0) {
                            player.sendMessage("§c[Paybot Setup] ✗ Khoảng cách chu kỳ phải > 0!");
                            activeSessions.put(player.getUniqueId(), session);
                            return;
                        }
                        if (MilestoneManager.getInstance() != null) {
                            MilestoneManager.getInstance().getConfig().setResetInterval(interval);
                        }
                        player.sendMessage("§a[Paybot Setup] §f✓ Đã cập nhật Khoảng cách Reset: §e" + interval);
                    } catch (NumberFormatException e) {
                        player.sendMessage("§c[Paybot Setup] ✗ Vui lòng chỉ nhập số nguyên dương!");
                        activeSessions.put(player.getUniqueId(), session);
                        return;
                    }
                    break;

                case "MILESTONE_RESET_BROADCAST_MSG":
                    if (MilestoneManager.getInstance() != null) {
                        MilestoneManager.getInstance().getConfig().setResetBroadcastMessage(input);
                    }
                    player.sendMessage("§a[Paybot Setup] §f✓ Đã cập nhật Tin nhắn Broadcast Reset mốc nạp!");
                    break;

                default:
                    player.sendMessage("§e[Paybot Setup] §fĐã ghi nhận giá trị: §a" + input);
                    break;
            }
        }

        guiManager.openMenu(player, session.returnMenu);
    }

    private boolean handleDynamicPrefixes(Player player, String promptKey, String input, File configFile) {
        if (promptKey.startsWith("REWARD_DENOM_BANK_")) {
            String denomStr = promptKey.substring("REWARD_DENOM_BANK_".length());
            String base = "denom-rewards-bank." + denomStr;
            Map<String, Object> updates = new LinkedHashMap<>();
            updates.put(base + ".cmd", input);
            if (plugin.getConfig().contains(base + ".cmds")) {
                updates.put(base + ".cmds", java.util.Collections.emptyList());
            }
            if (persistConfigKeys(player, configFile, updates)) {
                plugin.getConfig().set(base + ".cmds", null);
                player.sendMessage("§a[Paybot Setup] §f✓ Đã cập nhật Lệnh thưởng Bank " + denomStr + " VNĐ: §b" + input);
            }
            return true;
        }
        if (promptKey.startsWith("REWARD_DENOM_CARD_")) {
            String denomStr = promptKey.substring("REWARD_DENOM_CARD_".length());
            String base = "denom-rewards-card." + denomStr;
            Map<String, Object> updates = new LinkedHashMap<>();
            updates.put(base + ".cmd", input);
            if (plugin.getConfig().contains(base + ".cmds")) {
                updates.put(base + ".cmds", java.util.Collections.emptyList());
            }
            if (persistConfigKeys(player, configFile, updates)) {
                plugin.getConfig().set(base + ".cmds", null);
                player.sendMessage("§a[Paybot Setup] §f✓ Đã cập nhật Lệnh thưởng Thẻ " + denomStr + " VNĐ: §b" + input);
            }
            return true;
        }
        if (promptKey.startsWith("CUSTOM_NAME_TELCO_")) {
            String telco = PaybotMenuSpec.normalizeTelcoKey(promptKey.substring("CUSTOM_NAME_TELCO_".length()));
            Map<String, Object> updates = new LinkedHashMap<>();
            updates.put("custom-name.enabled", true);
            updates.put("custom-name.telco." + telco, input);
            if (persistConfigKeys(player, configFile, updates)) {
                player.sendMessage("§a[Paybot Setup] §f✓ Đã đổi Tên hiển thị nhà mạng §e" + telco + "§f: " + input);
            }
            return true;
        }
        if (promptKey.startsWith("CUSTOM_LORE_TELCO_")) {
            String telco = PaybotMenuSpec.normalizeTelcoKey(promptKey.substring("CUSTOM_LORE_TELCO_".length()));
            List<String> loreLines = Arrays.asList(input.split("(?:;;|§§|;)"));
            Map<String, Object> updates = new LinkedHashMap<>();
            updates.put("custom-lore.enabled", true);
            updates.put("custom-lore.telco." + telco, loreLines);
            if (persistConfigKeys(player, configFile, updates)) {
                player.sendMessage("§a[Paybot Setup] §f✓ Đã lưu Lore nhà mạng §e" + telco + " §f(§a" + loreLines.size() + " dòng§f).");
            }
            return true;
        }
        if (promptKey.startsWith("CUSTOM_NAME_BANK_")) {
            String denom = promptKey.substring("CUSTOM_NAME_BANK_".length());
            Map<String, Object> updates = new LinkedHashMap<>();
            updates.put("custom-name.enabled", true);
            updates.put("custom-name.bank." + denom, input);
            if (persistConfigKeys(player, configFile, updates)) {
                player.sendMessage("§a[Paybot Setup] §f✓ Đã đổi Tên hiển thị Bank §e" + denom + "§f: " + input);
            }
            return true;
        }
        if (promptKey.startsWith("CUSTOM_LORE_BANK_")) {
            String denom = promptKey.substring("CUSTOM_LORE_BANK_".length());
            List<String> loreLines = Arrays.asList(input.split("(?:;;|§§|;)"));
            Map<String, Object> updates = new LinkedHashMap<>();
            updates.put("custom-lore.enabled", true);
            updates.put("custom-lore.bank." + denom, loreLines);
            if (persistConfigKeys(player, configFile, updates)) {
                player.sendMessage("§a[Paybot Setup] §f✓ Đã lưu Lore Bank §e" + denom + " §f(§a" + loreLines.size() + " dòng§f).");
            }
            return true;
        }
        return false;
    }

    private boolean writeDual(Player player, File cfg, String primaryKey, String legacyKey, Object val) {
        Map<String, Object> updates = new LinkedHashMap<>();
        updates.put(primaryKey, val);
        updates.put(legacyKey, val);
        return persistConfigKeys(player, cfg, updates);
    }

    private boolean persistSingleConfigKey(Player player, File cfg, String key, Object val) {
        Map<String, Object> updates = new LinkedHashMap<>();
        updates.put(key, val);
        return persistConfigKeys(player, cfg, updates);
    }

    private boolean persistConfigKeys(Player player, File cfg, Map<String, Object> updates) {
        boolean saved = CommentPreservingConfigWriter.updateKeys(cfg, updates);
        if (!saved) {
            if (player != null) {
                player.sendMessage("§c[Paybot Setup] ✗ Không thể ghi cấu hình xuống config.yml — kiểm tra quyền ghi file hoặc console!");
            }
            return false;
        }
        for (Map.Entry<String, Object> e : updates.entrySet()) {
            plugin.getConfig().set(e.getKey(), e.getValue());
        }
        return true;
    }

    public static class PromptSession {
        final String promptKey;
        final String fieldName;
        final SetupMenuType returnMenu;
        final String nextPromptKey;
        final Runnable deferredAction;

        public PromptSession(String promptKey, String fieldName, SetupMenuType returnMenu) {
            this(promptKey, fieldName, returnMenu, null, null);
        }

        public PromptSession(String promptKey, String fieldName, SetupMenuType returnMenu,
                             String nextPromptKey, Runnable deferredAction) {
            this.promptKey = promptKey;
            this.fieldName = fieldName;
            this.returnMenu = returnMenu;
            this.nextPromptKey = nextPromptKey;
            this.deferredAction = deferredAction;
        }
    }
}
