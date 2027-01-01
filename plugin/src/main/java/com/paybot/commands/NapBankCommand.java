package com.paybot.commands;

import com.paybot.PayBotPlugin;
import com.paybot.gui.NapBankGui;
import com.paybot.utils.SchedulerUtils;
import org.bukkit.command.*;
import org.bukkit.entity.Player;

/**
 * /napbank — opens the bank transfer GUI directly.
 * Text-mode fallback: /napbank <amount>
 *
 * Changelog:
 *   v5.0.0 — Đổi QR primary sang VietQR template "qr_only" (không logo, không
 *            tên ngân hàng) thay cho qr.sepay.vn; thêm BANK_BIN_MAP để map
 *            tên ngân hàng admin nhập (VD: "MB", "Vietcombank") sang đúng
 *            BIN code NAPAS mà VietQR yêu cầu. qr.sepay.vn lùi xuống làm fallback.
 */
public final class NapBankCommand implements CommandExecutor {

    private final PayBotPlugin plugin;

    public NapBankCommand(PayBotPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(PayBotPlugin.f("§c[PayBot] §fLệnh này chỉ dành cho player!"));
            return true;
        }
        if (!DynamicPaymentCommandRegistry.getInstance().isBankEnabled() && !player.hasPermission("naptien.admin")) {
            player.sendMessage("§c[Paybot] Lệnh này hiện đang được tạm khóa bởi quản trị viên!");
            return true;
        }

        if (args.length == 0) {
            NapBankGui.open(player, plugin);
            return true;
        }

        int amount;
        try {
            String raw = args[0].toLowerCase().trim();
            if (raw.endsWith("k"))  amount = (int)(Double.parseDouble(raw.replace("k",""))  * 1_000);
            else if (raw.endsWith("tr")) amount = (int)(Double.parseDouble(raw.replace("tr","")) * 1_000_000);
            else amount = Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            player.sendMessage(PayBotPlugin.f("§c[PayBot] §fSố tiền không hợp lệ! VD: §e/napbank 50000 §fhoặc §e/napbank 50k"));
            return true;
        }

        requestAndGiveQR(player, amount);
        return true;
    }

    /**
     * Called both from command (shorthand /napbank <amount>) and from NapBankGui click.
     * Creates QR order and sends it to the player.
     * <p>
     * v5.0.0 (fix Thứ 7): TRƯỚC ĐÂY validate (10k-50tr bounds + isSepayConfigured) chỉ nằm
     * trong onCommand() — đường GUI-click (GuiListener gọi trực tiếp method này) hoàn toàn
     * KHÔNG qua check nào, dẫn tới 2 đường vào (GUI vs lệnh tắt) không đồng nhất validate.
     * Giờ validate nằm DUY NHẤT ở đây — áp dụng như nhau cho cả 2 đường vào.
     * Cũng thêm log rõ "mode=STANDALONE/BOT-CONNECTED" để chẩn đoán trực tiếp qua console
     * nếu nghi ngờ server bị rơi vào standalone dù đang connect bot (báo cáo trước đó).
     */
    public void requestAndGiveQR(Player player, int amount) {
        if (amount < 10_000) {
            player.sendMessage(PayBotPlugin.f("§c[PayBot] §fSố tiền tối thiểu là §e10,000 VND§f."));
            return;
        }
        if (amount > 50_000_000) {
            player.sendMessage(PayBotPlugin.f("§c[PayBot] §fSố tiền quá lớn! Vui lòng liên hệ admin."));
            return;
        }
        if (!isSepayConfigured()) {
            player.sendMessage(PayBotPlugin.f("§c[PayBot] §fServer chưa được cấu hình SePay."));
            player.sendMessage("§7Admin dùng §e/paybot setup §7để cấu hình.");
            return;
        }

        boolean standalone = plugin.isStandaloneMode();
        plugin.getLogger().info("[PayBot] /napbank: player=" + player.getName() + " amount=" + amount
                + " mode=" + (standalone ? "STANDALONE" : "BOT-CONNECTED"));

        // v5.1.0: Luôn tạo QR trực tiếp qua SePay/VietQR (không phụ thuộc bot).
        // Nếu bot-connected → notify bot sau khi tạo đơn (fire-and-forget) để Discord thông báo.
        SchedulerUtils.runAsync(plugin, () -> {
            String invoiceId   = com.paybot.managers.TransferContentGenerator.generate(plugin);
            String bankAccount = plugin.getConfig().getString("sepay.account-number", "").trim();
            if (bankAccount.isEmpty() || "(Chưa đặt)".equals(bankAccount)) bankAccount = plugin.getConfig().getString("sepay.bank-account", "").trim();
            if (bankAccount.isEmpty()) bankAccount = plugin.getConfig().getString("sepay-api.bank-account-number", "").trim();

            String bankName = plugin.getConfig().getString("sepay.bank-name", "").trim();
            if (bankName.isEmpty()) bankName = plugin.getConfig().getString("sepay-api.bank-short-name", "").trim();

            String accountName = plugin.getConfig().getString("sepay.account-name", "").trim();
            if (accountName.isEmpty()) accountName = plugin.getConfig().getString("sepay-api.account-holder-name", "").trim();

            if (bankAccount.isEmpty() || bankName.isEmpty()) {
                SchedulerUtils.runForPlayer(plugin, player, () ->
                    player.sendMessage(PayBotPlugin.f("§c[PayBot] §fChưa cấu hình SePay! Admin dùng §e/paybot setup§f.")));
                return;
            }

            plugin.getLocalOrderManager().createBankOrder(invoiceId, player.getName(), amount);
            // v5.1.0: không cần registerOrder lên bot nữa — tự poll SePay API trực tiếp.
            // Nếu bot-connected, tự notify sau khi có thanh toán (trong pollSePayApiTransactions).

            // v5.0.0: VietQR (qr_only, không logo) làm PRIMARY, qr.sepay.vn làm fallback
            String qrPrimary  = buildVietQRUrl(plugin, bankName, bankAccount, amount, invoiceId);
            String qrFallback = buildSepayQRUrl(bankName, bankAccount, accountName, amount, invoiceId);

            boolean showOverlay = plugin.getConfig().getBoolean("qr-show-info-overlay", false);
            final String finalBankAccount = bankAccount;
            final String finalBankName = bankName;
            final String finalAccountName = accountName;

            SchedulerUtils.runForPlayer(plugin, player, () -> {
                player.sendMessage(PayBotPlugin.f("§e[PayBot] §fĐang tạo QR chuyển khoản..."));
                plugin.getQRMapManager().giveQRMap(player, qrPrimary, qrFallback, invoiceId,
                        finalBankName, finalBankAccount, finalAccountName, amount);
                player.sendMessage("§7Số tiền: §f" + formatVnd(amount) + " VND");
                player.sendMessage("§7Nội dung CK: §e" + invoiceId);
                player.sendMessage("§7QR hết hạn sau §e30 phút§7.");
                sendClickableQrLink(player, qrPrimary);
            });
        });
    }

    // v5.0.0: generateInvoiceId() cố định "PB"+12 số đã được thay bằng
    // TransferContentGenerator.generate(plugin) (tuỳ biến qua config transfer-content.*).

    // ── Bank BIN map (NAPAS) — public reference data, không phải secret ────────
    // Dùng để VietQR.io nhận diện đúng ngân hàng dù admin nhập tên/viết tắt khác nhau.
    private static final java.util.Map<String, String> BANK_BIN_MAP = new java.util.HashMap<>();
    static {
        String[][] groups = {
            {"VCB,VIETCOMBANK",                  "970436"},
            {"ICB,CTG,VIETINBANK",                "970415"},
            {"BIDV",                              "970418"},
            {"AGRIBANK,VBA",                      "970405"},
            {"MB,MBB,MBBANK",                     "970422"},
            {"TCB,TECHCOMBANK",                   "970407"},
            {"ACB",                                "970416"},
            {"VPB,VPBANK",                          "970432"},
            {"TPB,TPBANK",                          "970423"},
            {"STB,SACOMBANK",                       "970403"},
            {"HDB,HDBANK",                          "970437"},
            {"VIB",                                  "970441"},
            {"SHB",                                  "970443"},
            {"OCB",                                  "970448"},
            {"MSB,MARITIMEBANK",                     "970426"},
            {"SEAB,SEABANK",                         "970440"},
            {"EIB,EXIMBANK",                         "970431"},
            {"LPB,LIENVIETPOSTBANK,LVB",             "970449"},
            {"NAB,NAMABANK",                         "970428"},
            {"PVCOMBANK,PVCB",                       "970412"},
            {"BAB,BACABANK",                         "970409"},
            {"BVB,BAOVIETBANK",                      "970438"},
            {"VCCB,BANVIET,VIETCAPITALBANK",         "970454"},
            {"SCB",                                  "970429"},
            {"ABB,ABBANK",                           "970425"},
            {"VAB,VIETABANK",                        "970427"},
            {"PGB,PGBANK",                           "970430"},
            {"KLB,KIENLONGBANK",                     "970452"},
            {"DAB,DONGABANK",                        "970406"},
            {"NCB",                                  "970419"},
            {"PBVN,PUBLICBANK",                      "970439"},
            {"WOORI",                                "970457"},
            {"SHBVN,SHINHAN",                        "970424"},
            {"SCVN,STANDARDCHARTERED",               "970410"},
            {"COOPBANK",                             "970446"},
            {"GPB,GPBANK",                           "970408"},
            {"VRB",                                  "970421"},
            {"IVB",                                  "970434"},
            {"CIMB",                                 "422589"},
            {"CAKE",                                 "546034"},
            {"UBANK",                                "546035"},
            {"TIMO",                                 "963388"},
        };
        for (String[] pair : groups) {
            for (String alias : pair[0].split(",")) {
                BANK_BIN_MAP.put(alias, pair[1]);
            }
        }
    }

    /** Chuẩn hoá tên ngân hàng admin nhập (bỏ khoảng trắng/dấu câu, in hoa) → tra BIN qua BankBinResolver. */
    private static String resolveBankBin(String bankName) {
        String bin = com.paybot.utils.BankBinResolver.resolveBin(bankName);
        return (bin != null && !bin.isEmpty()) ? bin : null;
    }

    /**
     * Primary VietQR.io image template ("qr_only") without API key requirement.
     * Reference: https://vietqr.io
     */
    private static String buildVietQRUrl(PayBotPlugin plugin, String bankName, String bankAccount, int amount, String invoiceId) {
        try {
            String bin      = resolveBankBin(bankName);
            String bankId   = (bin != null) ? bin : bankName.trim();
            String template = plugin.getConfig().getString("sepay.qr-template",
                    plugin.getConfig().getString("vietqr-template", "qr_only")).trim();
            if (template.isEmpty()) template = "qr_only";
            template = com.paybot.core.qr.QrTemplateNormalizer.normalizeVietQrTemplate(template);
            String accountName = plugin.getConfig().getString("sepay-api.account-holder-name",
                    plugin.getConfig().getString("sepay.account-name", "")).trim();
            return com.paybot.core.qr.VietQrMultiProviderClient.buildVietQrQuickLink(
                    bankId, bankAccount, accountName, amount, invoiceId, template);
        } catch (Exception e) {
            return "";
        }
    }

    /** FALLBACK (v5.0.0): qr.sepay.vn — dùng khi VietQR không khả dụng. */
    private static String buildSepayQRUrl(String bankName, String bankAccount,
                                           String accountName, int amount, String invoiceId) {
        try {
            StringBuilder sb = new StringBuilder("https://qr.sepay.vn/img?");
            sb.append("acc=").append(java.net.URLEncoder.encode(bankAccount, "UTF-8"));
            sb.append("&bank=").append(java.net.URLEncoder.encode(bankName, "UTF-8"));
            sb.append("&amount=").append(amount);
            sb.append("&des=").append(java.net.URLEncoder.encode(invoiceId, "UTF-8"));
            if (!accountName.isEmpty()) {
                sb.append("&accountName=").append(java.net.URLEncoder.encode(accountName, "UTF-8"));
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private static String formatVnd(int amount) {
        StringBuilder sb = new StringBuilder(String.valueOf(amount));
        int len = sb.length();
        for (int i = len - 3; i > 0; i -= 3) sb.insert(i, '.');
        return sb.toString();
    }

    private void sendClickableQrLink(Player player, String qrUrl) {
        if (qrUrl == null || qrUrl.isEmpty()) return;
        try {
            net.kyori.adventure.text.Component msg = net.kyori.adventure.text.Component.text("§a[PayBot] §fNếu không thấy bản đồ QR, bấm ")
                    .append(net.kyori.adventure.text.Component.text("TẠI ĐÂY")
                            .color(net.kyori.adventure.text.format.NamedTextColor.YELLOW)
                            .decorate(net.kyori.adventure.text.format.TextDecoration.UNDERLINED)
                            .decorate(net.kyori.adventure.text.format.TextDecoration.BOLD)
                            .clickEvent(net.kyori.adventure.text.event.ClickEvent.openUrl(qrUrl))
                            .hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(
                                    net.kyori.adventure.text.Component.text("§eBấm để mở ảnh mã QR VietQR trên trình duyệt"))))
                    .append(net.kyori.adventure.text.Component.text(" §fđể quét mã thanh toán."));
            player.sendMessage(msg);
        } catch (Throwable t) {
            try {
                net.md_5.bungee.api.chat.TextComponent base = new net.md_5.bungee.api.chat.TextComponent("§a[PayBot] §fNếu không thấy bản đồ QR, bấm ");
                net.md_5.bungee.api.chat.TextComponent link = new net.md_5.bungee.api.chat.TextComponent("TẠI ĐÂY");
                link.setColor(net.md_5.bungee.api.ChatColor.YELLOW);
                link.setBold(true);
                link.setUnderlined(true);
                link.setClickEvent(new net.md_5.bungee.api.chat.ClickEvent(net.md_5.bungee.api.chat.ClickEvent.Action.OPEN_URL, qrUrl));
                link.setHoverEvent(new net.md_5.bungee.api.chat.HoverEvent(net.md_5.bungee.api.chat.HoverEvent.Action.SHOW_TEXT,
                        new net.md_5.bungee.api.chat.ComponentBuilder("§eBấm để mở ảnh mã QR VietQR trên trình duyệt").create()));
                base.addExtra(link);
                base.addExtra(new net.md_5.bungee.api.chat.TextComponent(" §fđể quét mã thanh toán."));
                player.spigot().sendMessage(base);
            } catch (Throwable t2) {
                player.sendMessage("§a[PayBot] §fLink quét mã QR VietQR: §b" + qrUrl);
            }
        }
    }

    private boolean isSepayConfigured() {
        return plugin.getSetupManager().isSePayConfigured();
    }
}
