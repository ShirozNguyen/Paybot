package com.paybot.gui.setup;

import com.paybot.PayBotPlugin;
import com.paybot.commands.DynamicPaymentCommandRegistry;
import com.paybot.core.config.ConfigValueResolver;
import com.paybot.core.gui.PaybotMenuSpec;
import com.paybot.core.payment.GatewayConnectivityVerifier;
import com.paybot.gui.setup.TransactionQueryService.UnifiedOrder;
import com.paybot.managers.PlayerCooldownManager;
import com.paybot.milestone.MilestoneConfig;
import com.paybot.milestone.MilestoneManager;
import com.paybot.milestone.MilestoneResetUnit;
import com.paybot.utils.SchedulerUtils;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.InventoryHolder;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Handles all click events for the Paybot Master Setup Hub and sub-menus.
 * Enforces top-inventory click boundaries, Folia-safe navigation, and live connectivity tests.
 *
 * @version 2.0.0
 */
public class SetupGuiListener implements Listener {

    private final PayBotPlugin plugin;
    private final SetupGuiManager guiManager;
    private final ChatInputPromptManager promptManager;

    public SetupGuiListener(PayBotPlugin plugin, SetupGuiManager guiManager, ChatInputPromptManager promptManager) {
        this.plugin = plugin;
        this.guiManager = guiManager;
        this.promptManager = promptManager;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        Player player = (Player) event.getWhoClicked();

        InventoryHolder holder = event.getView().getTopInventory().getHolder();
        if (!isSetupHolder(holder)) return;

        // Always cancel interaction while any Paybot setup GUI is open
        event.setCancelled(true);

        // Ignore clicks outside the top setup inventory (e.g. player's own inventory)
        if (event.getClickedInventory() == null
                || event.getClickedInventory() != event.getView().getTopInventory()) {
            return;
        }

        int slot = event.getSlot();
        File cfg = new File(plugin.getDataFolder(), "config.yml");

        // 1. SetupMainHubGui
        if (holder instanceof SetupMainHubGui) {
            switch (slot) {
                case 10: guiManager.openMenu(player, SetupMenuType.SEPAY); break;
                case 12: guiManager.openMenu(player, SetupMenuType.CARD_PROVIDER); break;
                case 14: guiManager.openMenu(player, SetupMenuType.REWARD_COMMAND); break;
                case 16: guiManager.openMenu(player, SetupMenuType.MILESTONE_LIST); break;
                case 19: guiManager.openMenu(player, SetupMenuType.DATABASE_SYSTEM); break;
                case 21: guiManager.openMenu(player, SetupMenuType.PLAYER_GUI_CUSTOMIZER); break;
                case 23: guiManager.openMenu(player, SetupMenuType.TRANSACTION_MANAGER); break;
                case 25: guiManager.openMenu(player, SetupMenuType.SIMULATION_TEST); break;
                case 29:
                    if (event.isShiftClick()) {
                        promptManager.startSession(player, "COOLDOWN_QR_CUSTOM", "Số giây Cooldown tạo QR Map (0 = TẮT)", SetupMenuType.MAIN_HUB);
                    } else {
                        int cur = PlayerCooldownManager.getInstance().getQrMapSeconds();
                        int next = PaybotMenuSpec.nextCycleValue(cur, PaybotMenuSpec.QR_COOLDOWN_STEPS);
                        if (persistKeys(player, cfg, mapOf("cooldown.qr-map-seconds", next, "cooldown.qr", next))) {
                            PlayerCooldownManager.getInstance().setQrMapSeconds(next);
                            player.sendMessage("§a[Paybot Setup] §f✓ Đã đặt Cooldown QR Map: §e" + (next == 0 ? "TẮT" : next + " giây"));
                        }
                        guiManager.openMenu(player, SetupMenuType.MAIN_HUB);
                    }
                    break;
                case 31:
                    if (event.isShiftClick()) {
                        promptManager.startSession(player, "COOLDOWN_CARD_CUSTOM", "Số giây Cooldown gửi thẻ (0 = TẮT)", SetupMenuType.MAIN_HUB);
                    } else {
                        int cur = PlayerCooldownManager.getInstance().getCardSubmitSeconds();
                        int next = PaybotMenuSpec.nextCycleValue(cur, PaybotMenuSpec.CARD_COOLDOWN_STEPS);
                        if (persistKeys(player, cfg, mapOf("cooldown.card-submit-seconds", next, "cooldown.card", next))) {
                            PlayerCooldownManager.getInstance().setCardSubmitSeconds(next);
                            player.sendMessage("§a[Paybot Setup] §f✓ Đã đặt Cooldown nạp thẻ: §e" + (next == 0 ? "TẮT" : next + " giây"));
                        }
                        guiManager.openMenu(player, SetupMenuType.MAIN_HUB);
                    }
                    break;
                case 33:
                    guiManager.openMenu(player, SetupMenuType.DISCORD);
                    break;
                case 47:
                    plugin.applyReloadedConfig();
                    PlayerCooldownManager.getInstance().loadFromConfig(plugin.getConfig());
                    player.sendMessage("§a[Paybot Setup] §f✓ Đã nạp lại toàn bộ cấu hình từ ổ đĩa thành công!");
                    guiManager.openMenu(player, SetupMenuType.MAIN_HUB);
                    break;
                case 49:
                    player.closeInventory();
                    player.sendMessage("§a[Paybot Setup] §fĐã đóng Master Setup Hub.");
                    break;
                case 51:
                    player.sendMessage("§b[Paybot Setup] §f✓ Bảo mật ẩn chat & tự động lưu cấu hình đang hoạt động bình thường.");
                    break;
                default: break;
            }
            return;
        }

        // 2. SetupSePayGui
        if (holder instanceof SetupSePayGui) {
            switch (slot) {
                case 10:
                    boolean newB = !DynamicPaymentCommandRegistry.getInstance().isBankEnabled();
                    Map<String, Object> bankToggle = mapOf("features.sepay-enabled", newB, "sepay.enabled", newB);
                    bankToggle.put("sepay-api.enabled", newB);
                    if (persistKeys(player, cfg, bankToggle)) {
                        DynamicPaymentCommandRegistry.getInstance().setBankEnabled(newB);
                        player.sendMessage("§a[Paybot Setup] §f✓ Đã " + (newB ? "§aBẬT (/napbank MỞ)" : "§cTẮT (/napbank ĐÓNG)") + " §fcổng SePay!");
                    }
                    guiManager.openMenu(player, SetupMenuType.SEPAY);
                    break;
                case 12: promptManager.startSession(player, "SEPAY_TOKEN", "API Token SePay", SetupMenuType.SEPAY); break;
                case 14: promptManager.startSession(player, "SEPAY_STK", "Số tài khoản SePay", SetupMenuType.SEPAY); break;
                case 16: promptManager.startSession(player, "SEPAY_BANK", "Tên ngân hàng SePay", SetupMenuType.SEPAY); break;
                case 28:
                    if (event.isShiftClick()) {
                        promptManager.startSession(player, "SEPAY_POLL_CUSTOM", "Tần suất quét SePay (5 - 3600 giây)", SetupMenuType.SEPAY);
                    } else {
                        int cur = plugin.getConfig().getInt("sepay.poll-interval-seconds",
                                plugin.getConfig().getInt("sepay-api.poll-interval-seconds", 10));
                        int next = PaybotMenuSpec.nextCycleValue(cur, PaybotMenuSpec.SEPAY_POLL_STEPS);
                        if (persistKeys(player, cfg, mapOf("sepay.poll-interval-seconds", next, "sepay-api.poll-interval-seconds", next))) {
                            plugin.restartSePayPollTask();
                            player.sendMessage("§a[Paybot Setup] §f✓ Đã đặt tần suất quét SePay: §e" + (next >= 60 ? (next / 60) + " phút" : next + " giây"));
                        }
                        guiManager.openMenu(player, SetupMenuType.SEPAY);
                    }
                    break;
                case 30:
                    String[] templates = {"qr_only", "compact", "compact2", "print"};
                    String curT = ConfigValueResolver.firstNonBlank("qr_only",
                            plugin.getConfig().getString("sepay.qr-template", ""),
                            plugin.getConfig().getString("vietqr-template", ""));
                    String nextT = templates[0];
                    for (int i = 0; i < templates.length; i++) {
                        if (templates[i].equalsIgnoreCase(curT)) {
                            nextT = templates[(i + 1) % templates.length];
                            break;
                        }
                    }
                    if (persistKeys(player, cfg, mapOf("vietqr-template", nextT, "sepay.qr-template", nextT))) {
                        player.sendMessage("§a[Paybot Setup] §f✓ Đã chuyển mẫu ảnh VietQR sang: §e" + nextT);
                    }
                    guiManager.openMenu(player, SetupMenuType.SEPAY);
                    break;
                case 32: promptManager.startSession(player, "SEPAY_PREFIX", "Prefix nội dung chuyển khoản", SetupMenuType.SEPAY); break;
                case 34:
                    player.sendMessage("§e[Paybot Setup] §fĐang gửi yêu cầu kiểm tra kết nối thật tới SePay API...");
                    String apiToken = ConfigValueResolver.firstNonBlank("",
                            plugin.getConfig().getString("sepay.api-token", ""),
                            plugin.getConfig().getString("sepay-api.api-token", ""));
                    boolean sandbox = plugin.getConfig().getBoolean("sepay-api.sandbox", false);
                    SchedulerUtils.runAsync(plugin, () -> {
                        GatewayConnectivityVerifier.VerificationResult res =
                                GatewayConnectivityVerifier.verifySePayToken(apiToken, sandbox);
                        SchedulerUtils.runForPlayer(plugin, player, () -> {
                            if (res.isSuccess()) {
                                player.sendMessage("§a[Paybot Setup] §f✓ " + res.getMessage());
                            } else {
                                player.sendMessage("§c[Paybot Setup] ✗ " + res.getMessage());
                            }
                        });
                    });
                    break;
                case 49: guiManager.openMenu(player, SetupMenuType.MAIN_HUB); break;
                default: break;
            }
            return;
        }

        // 3. SetupCardProviderGui
        if (holder instanceof SetupCardProviderGui) {
            switch (slot) {
                case 10:
                    boolean newC = !DynamicPaymentCommandRegistry.getInstance().isCardEnabled();
                    if (persistKeys(player, cfg, mapOf("features.card-enabled", newC, "card.enabled", newC))) {
                        DynamicPaymentCommandRegistry.getInstance().setCardEnabled(newC);
                        player.sendMessage("§a[Paybot Setup] §f✓ Đã " + (newC ? "§aBẬT (/napthe MỞ)" : "§cTẮT (/napthe ĐÓNG)") + " §fcổng gạch thẻ!");
                    }
                    guiManager.openMenu(player, SetupMenuType.CARD_PROVIDER);
                    break;
                case 12:
                    String[] sites = {"thesieure.com", "gachthepro.com", "gachthefast.com", "gachthe1s.com", "card2k.net"};
                    String curSite = ConfigValueResolver.resolveCardSite(
                            plugin.getConfig().getString("card.site", ""),
                            plugin.getConfig().getString("card.partner-url", ""),
                            plugin.getConfig().getString("card-api.site", ""),
                            "thesieure.com");
                    String nextSite = sites[0];
                    for (int i = 0; i < sites.length; i++) {
                        if (sites[i].equalsIgnoreCase(curSite)) {
                            nextSite = sites[(i + 1) % sites.length];
                            break;
                        }
                    }
                    final String chosenSite = nextSite;
                    promptManager.startCardActionWithNotice(player, "Đổi Site gạch thẻ sang " + chosenSite, SetupMenuType.CARD_PROVIDER, () -> {
                        Map<String, Object> siteUpdates = mapOf("card-api.site", chosenSite, "card.partner-url", chosenSite);
                        siteUpdates.put("card.site", chosenSite);
                        if (persistKeys(player, cfg, siteUpdates)) {
                            player.sendMessage("§a[Paybot Setup] §f✓ Đã đổi Website gạch thẻ sang: §e" + chosenSite);
                        }
                        guiManager.openMenu(player, SetupMenuType.CARD_PROVIDER);
                    });
                    break;
                case 14: promptManager.startCardConfigWithNotice(player, "CARD_PARTNER_ID", "Partner ID thẻ cào", SetupMenuType.CARD_PROVIDER); break;
                case 16: promptManager.startCardConfigWithNotice(player, "CARD_PARTNER_KEY", "Partner Key thẻ cào", SetupMenuType.CARD_PROVIDER); break;
                case 28: promptManager.startSession(player, "DISCORD_CHANNEL_ID", "Discord Channel ID", SetupMenuType.CARD_PROVIDER); break;
                case 30: guiManager.openMenu(player, SetupMenuType.PLAYER_GUI_CUSTOMIZER); break;
                case 32: promptManager.startCardConfigWithNotice(player, "CARD_CUSTOM_URL", "Endpoint API cổng thẻ tùy chỉnh (https://...)", SetupMenuType.CARD_PROVIDER); break;
                case 34:
                    player.sendMessage("§e[Paybot Setup] §fĐang kiểm tra kết nối thật tới cổng gạch thẻ...");
                    String siteCfg = ConfigValueResolver.resolveCardSite(
                            plugin.getConfig().getString("card.site", ""),
                            plugin.getConfig().getString("card.partner-url", ""),
                            plugin.getConfig().getString("card-api.site", ""),
                            "thesieure.com");
                    String endpoint = com.paybot.core.payment.CustomCardEndpointResolver.resolveSafeEndpoint(siteCfg);
                    if (endpoint == null) {
                        player.sendMessage("§c[Paybot Setup] ✗ URL/Domain cổng gạch thẻ không hợp lệ hoặc bị chặn: §e" + siteCfg);
                        break;
                    }
                    String pId = ConfigValueResolver.resolveCardPartnerId(
                            plugin.getConfig().getString("card.partner-id", ""),
                            plugin.getConfig().getString("card-api.partner-id", ""),
                            "");
                    String pKey = ConfigValueResolver.resolveCardPartnerKey(
                            plugin.getConfig().getString("card.partner-key", ""),
                            plugin.getConfig().getString("card-api.partner-key", ""),
                            "");
                    SchedulerUtils.runAsync(plugin, () -> {
                        GatewayConnectivityVerifier.VerificationResult res =
                                GatewayConnectivityVerifier.verifyCardGateway(endpoint, pId, pKey);
                        SchedulerUtils.runForPlayer(plugin, player, () -> {
                            if (res.isSuccess()) {
                                player.sendMessage("§a[Paybot Setup] §f✓ " + res.getMessage());
                            } else {
                                player.sendMessage("§c[Paybot Setup] ✗ " + res.getMessage());
                            }
                        });
                    });
                    break;
                case 49: guiManager.openMenu(player, SetupMenuType.MAIN_HUB); break;
                default: break;
            }
            return;
        }

        // 4. SetupDatabaseSystemGui (exact slot alignment: 11,13,15,29,31,33,35,47,49,51)
        if (holder instanceof SetupDatabaseSystemGui) {
            switch (slot) {
                case 11:
                    String curDb = plugin.getConfig().getString("database-type", "SQLite");
                    String nextDb = "sqlite".equalsIgnoreCase(curDb) ? "MySQL" : "SQLite";
                    CommentPreservingConfigWriter.updateKey(cfg, "database-type", nextDb);
                    plugin.getConfig().set("database-type", nextDb);
                    player.sendMessage("§a[Paybot Setup] §f✓ Đã đổi loại CSDL sang: §e" + nextDb);
                    guiManager.openMenu(player, SetupMenuType.DATABASE_SYSTEM);
                    break;
                case 13: promptManager.startSession(player, "DB_MYSQL_HOST", "MySQL Host/IP", SetupMenuType.DATABASE_SYSTEM); break;
                case 15: promptManager.startSession(player, "DB_MYSQL_PORT", "MySQL Port (mặc định 3306)", SetupMenuType.DATABASE_SYSTEM); break;
                case 29: promptManager.startSession(player, "DB_MYSQL_NAME", "MySQL Database Name", SetupMenuType.DATABASE_SYSTEM); break;
                case 31: promptManager.startSession(player, "DB_MYSQL_USER", "MySQL Username", SetupMenuType.DATABASE_SYSTEM); break;
                case 33: promptManager.startSession(player, "DB_MYSQL_PASS", "MySQL Password", SetupMenuType.DATABASE_SYSTEM); break;
                case 35:
                    player.sendMessage("§e[Paybot Setup] §fĐang kiểm tra kết nối CSDL theo cấu hình hiện tại...");
                    SchedulerUtils.runAsync(plugin, () -> {
                        String testError = plugin.getDatabaseManager() != null
                                ? plugin.getDatabaseManager().testConfiguredConnection()
                                : "DatabaseManager chưa được khởi tạo.";
                        SchedulerUtils.runForPlayer(plugin, player, () -> {
                            if (testError == null) {
                                player.sendMessage("§a[Paybot Setup] §f✓ Kết nối CSDL theo cấu hình hiện tại THÀNH CÔNG!");
                            } else {
                                player.sendMessage("§c[Paybot Setup] ✗ Kết nối CSDL thất bại: §e" + testError);
                            }
                        });
                    });
                    break;
                case 47:
                    plugin.applyReloadedConfig();
                    player.sendMessage("§a[Paybot Setup] §f✓ Đã đồng bộ cấu hình CSDL! §7(Nếu vừa đổi giữa SQLite ↔ MySQL hoặc đổi Host/DB, hãy khởi động lại server để chuyển kết nối an toàn).");
                    guiManager.openMenu(player, SetupMenuType.DATABASE_SYSTEM);
                    break;
                case 49: guiManager.openMenu(player, SetupMenuType.MAIN_HUB); break;
                case 51:
                    plugin.reloadConfig();
                    player.sendMessage("§e[Paybot Setup] §f✓ Đã tải lại thông số CSDL gốc từ ổ đĩa.");
                    guiManager.openMenu(player, SetupMenuType.DATABASE_SYSTEM);
                    break;
                default: break;
            }
            return;
        }

        // 5. SetupRewardCommandGui
        if (holder instanceof SetupRewardCommandGui) {
            SetupRewardCommandGui rGui = (SetupRewardCommandGui) holder;
            boolean isCard = rGui.isCardTab();
            switch (slot) {
                case 1:
                    if (isCard) {
                        SchedulerUtils.runForPlayer(plugin, player, () -> new SetupRewardCommandGui(plugin, false).open(player));
                    }
                    break;
                case 3:
                    if (!isCard) {
                        SchedulerUtils.runForPlayer(plugin, player, () -> new SetupRewardCommandGui(plugin, true).open(player));
                    }
                    break;
                case 5:
                    String promptKey = isCard ? "REWARD_FALLBACK_CARD" : "REWARD_FALLBACK_BANK";
                    String name = isCard ? "Lệnh thưởng dự phòng Thẻ Cào" : "Lệnh thưởng dự phòng Bank";
                    promptManager.startSession(player, promptKey, name, SetupMenuType.REWARD_COMMAND);
                    break;
                case 7:
                    double[] mults = PaybotMenuSpec.REWARD_MULTIPLIER_STEPS;
                    double curM = plugin.getConfig().getDouble("reward-multiplier", 1.0);
                    double nextM = mults[0];
                    for (int i = 0; i < mults.length; i++) {
                        if (Math.abs(mults[i] - curM) < 0.05) {
                            nextM = mults[(i + 1) % mults.length];
                            break;
                        }
                    }
                    CommentPreservingConfigWriter.updateKey(cfg, "reward-multiplier", nextM);
                    plugin.getConfig().set("reward-multiplier", nextM);
                    player.sendMessage("§a[Paybot Setup] §f✓ Đã đặt Hệ số nhân thưởng: §e" + nextM + "x");
                    SchedulerUtils.runForPlayer(plugin, player, () -> new SetupRewardCommandGui(plugin, isCard).open(player));
                    break;
                case 10: case 11: case 12: case 13: case 14: case 15: case 16: case 19: case 20:
                    int[] denomSlots = {10, 11, 12, 13, 14, 15, 16, 19, 20};
                    List<Integer> denoms = PaybotMenuSpec.ALL_DENOMINATIONS;
                    int chosenVal = 10_000;
                    for (int i = 0; i < denomSlots.length && i < denoms.size(); i++) {
                        if (denomSlots[i] == slot) {
                            chosenVal = denoms.get(i);
                            break;
                        }
                    }
                    String pKey = (isCard ? "REWARD_DENOM_CARD_" : "REWARD_DENOM_BANK_") + chosenVal;
                    String fName = "Lệnh thưởng " + String.format("%,d", chosenVal) + " VNĐ (" + (isCard ? "Thẻ Cào" : "Bank") + ")";
                    promptManager.startSession(player, pKey, fName, SetupMenuType.REWARD_COMMAND);
                    break;
                case 38:
                    boolean fw = !plugin.getConfig().getBoolean("effects.firework",
                            plugin.getConfig().getBoolean("Reward_Firework", true));
                    CommentPreservingConfigWriter.updateKey(cfg, "effects.firework", fw);
                    CommentPreservingConfigWriter.updateKey(cfg, "Reward_Firework", fw);
                    plugin.getConfig().set("effects.firework", fw);
                    plugin.getConfig().set("Reward_Firework", fw);
                    player.sendMessage("§a[Paybot Setup] §f✓ Đã " + (fw ? "§aBẬT" : "§cTẮT") + " §fhiệu ứng pháo hoa!");
                    SchedulerUtils.runForPlayer(plugin, player, () -> new SetupRewardCommandGui(plugin, isCard).open(player));
                    break;
                case 40:
                    if (event.isShiftClick()) {
                        promptManager.startSession(player, "REWARD_SOUND_NAME", "Sound ID Vanilla (VD: ui.toast.challenge_complete)", SetupMenuType.REWARD_COMMAND);
                    } else {
                        boolean snd = !plugin.getConfig().getBoolean("effects.sound",
                                plugin.getConfig().getBoolean("Reward_Sound", true));
                        CommentPreservingConfigWriter.updateKey(cfg, "effects.sound", snd);
                        CommentPreservingConfigWriter.updateKey(cfg, "Reward_Sound", snd);
                        plugin.getConfig().set("effects.sound", snd);
                        plugin.getConfig().set("Reward_Sound", snd);
                        player.sendMessage("§a[Paybot Setup] §f✓ Đã " + (snd ? "§aBẬT" : "§cTẮT") + " §fâm thanh chúc mừng!");
                        SchedulerUtils.runForPlayer(plugin, player, () -> new SetupRewardCommandGui(plugin, isCard).open(player));
                    }
                    break;
                case 42:
                    if (event.isShiftClick()) {
                        promptManager.startSession(player, "REWARD_NOTIF_MSG", "Tin nhắn chúc mừng nạp thành công", SetupMenuType.REWARD_COMMAND);
                    } else {
                        boolean ntf = !plugin.getConfig().getBoolean("effects.notification",
                                plugin.getConfig().getBoolean("Reward_Notification", true));
                        CommentPreservingConfigWriter.updateKey(cfg, "effects.notification", ntf);
                        CommentPreservingConfigWriter.updateKey(cfg, "Reward_Notification", ntf);
                        plugin.getConfig().set("effects.notification", ntf);
                        plugin.getConfig().set("Reward_Notification", ntf);
                        player.sendMessage("§a[Paybot Setup] §f✓ Đã " + (ntf ? "§aBẬT" : "§cTẮT") + " §fthông báo chúc mừng!");
                        SchedulerUtils.runForPlayer(plugin, player, () -> new SetupRewardCommandGui(plugin, isCard).open(player));
                    }
                    break;
                case 49:
                case 45:
                    guiManager.openMenu(player, SetupMenuType.MAIN_HUB);
                    break;
                default: break;
            }
            return;
        }

        // 6. SetupPlayerGuiCustomizer
        if (holder instanceof SetupPlayerGuiCustomizer) {
            if (slot >= 9 && slot <= 17) {
                String telco = PaybotMenuSpec.TELCO_KEYS.get(slot - 9);
                if (event.isShiftClick() || event.isRightClick()) {
                    promptManager.startSession(player, "CUSTOM_LORE_TELCO_" + telco, "Dòng Lore cho nhà mạng " + telco + " (cách nhau bằng ;)", SetupMenuType.PLAYER_GUI_CUSTOMIZER);
                } else {
                    promptManager.startSession(player, "CUSTOM_NAME_TELCO_" + telco, "Tên hiển thị cho nhà mạng " + telco, SetupMenuType.PLAYER_GUI_CUSTOMIZER);
                }
                return;
            }
            if (slot >= 27 && slot <= 35) {
                int val = PaybotMenuSpec.ALL_DENOMINATIONS.get(slot - 27);
                if (event.isShiftClick() || event.isRightClick()) {
                    promptManager.startSession(player, "CUSTOM_LORE_BANK_" + val, "Dòng Lore cho Bank " + String.format("%,d", val) + " VNĐ (cách nhau bằng ;)", SetupMenuType.PLAYER_GUI_CUSTOMIZER);
                } else {
                    promptManager.startSession(player, "CUSTOM_NAME_BANK_" + val, "Tên hiển thị cho Bank " + String.format("%,d", val) + " VNĐ", SetupMenuType.PLAYER_GUI_CUSTOMIZER);
                }
                return;
            }
            switch (slot) {
                case 38: promptManager.startSession(player, "CONTAINER_TITLE_BANK", "Tiêu đề Container /napbank", SetupMenuType.PLAYER_GUI_CUSTOMIZER); break;
                case 42: promptManager.startSession(player, "CONTAINER_TITLE_CARD", "Tiêu đề Container /napthe", SetupMenuType.PLAYER_GUI_CUSTOMIZER); break;
                case 49:
                case 45: guiManager.openMenu(player, SetupMenuType.MAIN_HUB); break;
                default: break;
            }
            return;
        }

        // 7. SetupSimulationTestGui (All 9 denominations: 9..17 Bank, 27..35 Card)
        if (holder instanceof SetupSimulationTestGui) {
            List<Integer> denoms = PaybotMenuSpec.ALL_DENOMINATIONS;
            if (slot >= 9 && slot <= 17 && (slot - 9) < denoms.size()) {
                int amt = denoms.get(slot - 9);
                player.closeInventory();
                com.paybot.gui.GuiListener.simulateBankSuccess(plugin, player, amt);
            } else if (slot >= 27 && slot <= 35 && (slot - 27) < denoms.size()) {
                int amt = denoms.get(slot - 27);
                player.closeInventory();
                com.paybot.gui.GuiListener.simulateCardSuccess(plugin, player, "Viettel", amt);
            } else if (slot == 40) {
                promptManager.startSession(player, "SIMULATION_TEST_AMOUNT", "Số tiền test nạp tùy ý (VNĐ)", SetupMenuType.SIMULATION_TEST);
            } else if (slot == 45 || slot == 49) {
                guiManager.openMenu(player, SetupMenuType.MAIN_HUB);
            }
            return;
        }

        // 8. SetupDiscordGui
        if (holder instanceof SetupDiscordGui) {
            switch (slot) {
                case 11:
                    boolean newDis = !plugin.getConfig().getBoolean("discord.enabled", false);
                    CommentPreservingConfigWriter.updateKey(cfg, "discord.enabled", newDis);
                    plugin.getConfig().set("discord.enabled", newDis);
                    player.sendMessage("§a[Paybot Setup] §f✓ Đã " + (newDis ? "§aBẬT" : "§cTẮT") + " §ftính năng Bot Discord!");
                    guiManager.openMenu(player, SetupMenuType.DISCORD);
                    break;
                case 13: promptManager.startSession(player, "DISCORD_TOKEN", "Bot Token Discord", SetupMenuType.DISCORD); break;
                case 15: promptManager.startSession(player, "DISCORD_GUILD_ID", "Guild ID Discord", SetupMenuType.DISCORD); break;
                case 29: promptManager.startSession(player, "DISCORD_CHANNEL_ID", "Kênh thông báo Discord", SetupMenuType.DISCORD); break;
                case 31: promptManager.startSession(player, "DISCORD_IPC_PORT", "Port IPC Localhost", SetupMenuType.DISCORD); break;
                case 33:
                    player.sendMessage("§e[Paybot Setup] §fĐang kiểm tra kết nối IPC tới Bot Discord...");
                    if (!plugin.isStandaloneMode() && plugin.getBotHttpClient() != null) {
                        plugin.getBotHttpClient().pingBot();
                        player.sendMessage("§a[Paybot Setup] §f✓ Đã gửi lệnh Ping tới Bot Discord!");
                    } else {
                        player.sendMessage("§e[Paybot Setup] §fServer đang ở chế độ Standalone (hoặc Bot Discord chưa bật).");
                    }
                    break;
                case 45:
                case 49: guiManager.openMenu(player, SetupMenuType.MAIN_HUB); break;
                default: break;
            }
            return;
        }

        // 9. SetupTransactionManagerGui (Filters: 1=ALL, 3=PENDING, 5=SUCCESS, 7=FAILED)
        if (holder instanceof SetupTransactionManagerGui) {
            SetupTransactionManagerGui txGui = (SetupTransactionManagerGui) holder;
            switch (slot) {
                case 1: SchedulerUtils.runForPlayer(plugin, player, () -> new SetupTransactionManagerGui(plugin, "ALL", 0).open(player)); break;
                case 3: SchedulerUtils.runForPlayer(plugin, player, () -> new SetupTransactionManagerGui(plugin, "PENDING", 0).open(player)); break;
                case 5: SchedulerUtils.runForPlayer(plugin, player, () -> new SetupTransactionManagerGui(plugin, "SUCCESS", 0).open(player)); break;
                case 7: SchedulerUtils.runForPlayer(plugin, player, () -> new SetupTransactionManagerGui(plugin, "FAILED", 0).open(player)); break;
                case 45:
                case 49: guiManager.openMenu(player, SetupMenuType.MAIN_HUB); break;
                case 47:
                    if (txGui.getPage() > 0) {
                        SchedulerUtils.runForPlayer(plugin, player, () -> new SetupTransactionManagerGui(plugin, txGui.getStatusFilter(), txGui.getPage() - 1).open(player));
                    }
                    break;
                case 51:
                    if (txGui.hasNextPage()) {
                        SchedulerUtils.runForPlayer(plugin, player, () -> new SetupTransactionManagerGui(plugin, txGui.getStatusFilter(), txGui.getPage() + 1).open(player));
                    }
                    break;
                default:
                    UnifiedOrder order = txGui.getOrderBySlot(slot);
                    if (order != null) {
                        if (event.isShiftClick() && order.isApprovable()) {
                            SchedulerUtils.runForPlayer(plugin, player, () ->
                                    new TransactionApproveConfirmGui(plugin, order, txGui.getStatusFilter(), txGui.getPage()).open(player));
                        } else {
                            player.sendMessage("§e[Paybot Đơn Nạp] §fMã đơn: §b" + order.getOrderId()
                                    + " §8| §fNgười nạp: §a" + order.getPlayerName()
                                    + " §8| §fSố tiền: §e" + String.format("%,d", order.getAmount()) + " VNĐ"
                                    + " §8| §fTrạng thái: §f" + order.getRawStatus());
                        }
                    }
                    break;
            }
            return;
        }

        // 10. TransactionApproveConfirmGui
        if (holder instanceof TransactionApproveConfirmGui) {
            TransactionApproveConfirmGui confirmGui = (TransactionApproveConfirmGui) holder;
            switch (slot) {
                case 11: confirmGui.executeApproval(player); break;
                case 15:
                    SchedulerUtils.runForPlayer(plugin, player, () ->
                            new SetupTransactionManagerGui(plugin, confirmGui.getReturnFilter(), confirmGui.getReturnPage()).open(player));
                    break;
                default: break;
            }
            return;
        }

        // 11. SetupMilestoneListGui
        if (holder instanceof SetupMilestoneListGui) {
            SetupMilestoneListGui mGui = (SetupMilestoneListGui) holder;
            switch (slot) {
                case 2:
                    if (mGui.isServerMode()) {
                        SchedulerUtils.runForPlayer(plugin, player, () -> new SetupMilestoneListGui(plugin, false, 0).open(player));
                    }
                    break;
                case 6:
                    if (!mGui.isServerMode()) {
                        SchedulerUtils.runForPlayer(plugin, player, () -> new SetupMilestoneListGui(plugin, true, 0).open(player));
                    }
                    break;
                case 45: guiManager.openMenu(player, SetupMenuType.MAIN_HUB); break;
                case 47:
                    if (mGui.getPage() > 0) {
                        SchedulerUtils.runForPlayer(plugin, player, () -> new SetupMilestoneListGui(plugin, mGui.isServerMode(), mGui.getPage() - 1).open(player));
                    }
                    break;
                case 49: MilestonePromptSessionHandler.startAddMilestone(player, mGui.isServerMode()); break;
                case 51:
                    if (event.getCurrentItem() != null && event.getCurrentItem().getType().name().contains("ARROW")) {
                        SchedulerUtils.runForPlayer(plugin, player, () -> new SetupMilestoneListGui(plugin, mGui.isServerMode(), mGui.getPage() + 1).open(player));
                    }
                    break;
                case 53:
                    SchedulerUtils.runForPlayer(plugin, player, () -> new SetupMilestoneResetGui(plugin, mGui.isServerMode()).open(player));
                    break;
                default:
                    Long amt = mGui.getAmountAtSlot(slot);
                    if (amt != null) {
                        if (event.isShiftClick() && event.isRightClick()) {
                            if (MilestoneManager.getInstance() != null) {
                                if (mGui.isServerMode()) {
                                    MilestoneManager.getInstance().getConfig().deleteGlobalMilestone(amt);
                                } else {
                                    MilestoneManager.getInstance().getConfig().deleteSingleMilestone(amt);
                                }
                            }
                            player.sendMessage("§a[Paybot Mốc Nạp] §f✓ Đã xóa mốc §6" + String.format("%,d", amt) + " VNĐ§f.");
                            SchedulerUtils.runForPlayer(plugin, player, () -> new SetupMilestoneListGui(plugin, mGui.isServerMode(), mGui.getPage()).open(player));
                        } else if (event.isShiftClick()) {
                            MilestonePromptSessionHandler.startEditCommands(player, mGui.isServerMode(), amt);
                        } else {
                            MilestonePromptSessionHandler.startEditAmount(player, mGui.isServerMode(), amt);
                        }
                    }
                    break;
            }
            return;
        }

        // 12. SetupMilestoneResetGui
        if (holder instanceof SetupMilestoneResetGui) {
            SetupMilestoneResetGui rGui = (SetupMilestoneResetGui) holder;
            MilestoneConfig mConfig = (MilestoneManager.getInstance() != null) ? MilestoneManager.getInstance().getConfig() : null;
            switch (slot) {
                case 10:
                    if (mConfig != null) {
                        boolean newEn = !mConfig.isScheduledResetEnabled();
                        mConfig.setScheduledResetEnabled(newEn);
                        player.sendMessage("§a[Paybot Setup] §f✓ Đã " + (newEn ? "§aBẬT" : "§cTẮT") + " §ftự động Reset mốc nạp!");
                        SchedulerUtils.runForPlayer(plugin, player, () -> new SetupMilestoneResetGui(plugin, rGui.isServerMode()).open(player));
                    }
                    break;
                case 12:
                    if (mConfig != null) {
                        MilestoneResetUnit[] allUnits = MilestoneResetUnit.values();
                        MilestoneResetUnit nextU = allUnits[(mConfig.getResetUnit().ordinal() + 1) % allUnits.length];
                        mConfig.setResetUnit(nextU);
                        player.sendMessage("§a[Paybot Setup] §f✓ Đã chuyển Đơn vị Chu kỳ sang: §e" + nextU.name());
                        SchedulerUtils.runForPlayer(plugin, player, () -> new SetupMilestoneResetGui(plugin, rGui.isServerMode()).open(player));
                    }
                    break;
                case 14:
                    promptManager.startSession(player, "MILESTONE_RESET_INTERVAL", "Khoảng cách chu kỳ Reset (số nguyên > 0)", SetupMenuType.MILESTONE_RESET);
                    break;
                case 16:
                    if (mConfig != null) {
                        if (event.isShiftClick()) {
                            if (mConfig.isBroadcastOnReset()) {
                                promptManager.startSession(player, "MILESTONE_RESET_BROADCAST_MSG", "Nội dung tin nhắn Broadcast khi Reset", SetupMenuType.MILESTONE_RESET);
                            } else {
                                player.sendMessage("§c[Paybot Setup] ✗ Cần BẬT thông báo trước khi chỉnh nội dung.");
                            }
                        } else {
                            boolean newBcast = !mConfig.isBroadcastOnReset();
                            mConfig.setBroadcastOnReset(newBcast);
                            player.sendMessage("§a[Paybot Setup] §f✓ Đã " + (newBcast ? "§aBẬT" : "§cTẮT") + " §fthông báo Broadcast khi Reset!");
                            SchedulerUtils.runForPlayer(plugin, player, () -> new SetupMilestoneResetGui(plugin, rGui.isServerMode()).open(player));
                        }
                    }
                    break;
                case 31:
                    if (event.isShiftClick()) {
                        if (MilestoneManager.getInstance() != null) {
                            MilestoneManager.getInstance().triggerManualReset();
                            player.sendMessage("§c[Paybot Setup] §f✓ Đã thực hiện RESET NGAY LẬP TỨC toàn bộ tiến trình mốc nạp!");
                        }
                    } else {
                        player.sendMessage("§e[Paybot Setup] §7Bấm §cShift + Click §7để xác nhận Reset mốc nạp ngay lập tức.");
                    }
                    break;
                case 45:
                case 49:
                    SchedulerUtils.runForPlayer(plugin, player, () -> new SetupMilestoneListGui(plugin, rGui.isServerMode(), 0).open(player));
                    break;
                default: break;
            }
        }
    }

    private Map<String, Object> mapOf(String k1, Object v1, String k2, Object v2) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put(k1, v1);
        m.put(k2, v2);
        return m;
    }

    private boolean persistKeys(Player player, File cfg, Map<String, Object> updates) {
        if (!CommentPreservingConfigWriter.updateKeys(cfg, updates)) {
            player.sendMessage("§c[Paybot Setup] ✗ Không thể ghi cấu hình xuống config.yml — kiểm tra quyền ghi file!");
            return false;
        }
        for (Map.Entry<String, Object> e : updates.entrySet()) {
            plugin.getConfig().set(e.getKey(), e.getValue());
        }
        return true;
    }

    private boolean isSetupHolder(InventoryHolder holder) {
        return holder instanceof SetupMainHubGui
                || holder instanceof SetupSePayGui
                || holder instanceof SetupCardProviderGui
                || holder instanceof SetupDatabaseSystemGui
                || holder instanceof SetupRewardCommandGui
                || holder instanceof SetupPlayerGuiCustomizer
                || holder instanceof SetupSimulationTestGui
                || holder instanceof SetupDiscordGui
                || holder instanceof SetupTransactionManagerGui
                || holder instanceof TransactionApproveConfirmGui
                || holder instanceof SetupMilestoneListGui
                || holder instanceof SetupMilestoneResetGui;
    }
}
