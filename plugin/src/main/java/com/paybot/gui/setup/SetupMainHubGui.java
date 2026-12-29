package com.paybot.gui.setup;

import com.paybot.PayBotPlugin;
import com.paybot.commands.DynamicPaymentCommandRegistry;
import com.paybot.compat.SafeItemFallbackResolver;
import com.paybot.core.config.ConfigValueResolver;
import com.paybot.managers.PlayerCooldownManager;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.Arrays;
import java.util.List;

/**
 * Master 54-slot administrative setup hub for Paybot.
 *
 * @version 2.0.0
 */
public class SetupMainHubGui implements InventoryHolder {

    public static final String TITLE = "§6§lPaybot Master Setup Hub";

    private final PayBotPlugin plugin;
    private final Inventory inventory;

    public SetupMainHubGui(PayBotPlugin plugin) {
        this.plugin = plugin;
        this.inventory = Bukkit.createInventory(this, 54, TITLE);
        buildLayout();
    }

    private void buildLayout() {
        ItemStack border = createBorder();
        for (int i = 0; i < 54; i++) {
            inventory.setItem(i, border);
        }

        boolean bankOn = DynamicPaymentCommandRegistry.getInstance().isBankEnabled();
        boolean cardOn = DynamicPaymentCommandRegistry.getInstance().isCardEnabled();
        String prefix = ConfigValueResolver.firstNonBlank("NAP",
                plugin.getConfig().getString("sepay.prefix", ""),
                plugin.getConfig().getString("transfer-content.prefix", ""));
        int pollSec = plugin.getConfig().getInt("sepay.poll-interval-seconds",
                plugin.getConfig().getInt("sepay-api.poll-interval-seconds", 10));
        String cardSite = ConfigValueResolver.resolveCardSite(
                plugin.getConfig().getString("card.site", ""),
                plugin.getConfig().getString("card.partner-url", ""),
                plugin.getConfig().getString("card-api.site", ""),
                "thesieure.com");
        String partnerId = ConfigValueResolver.firstNonBlank(ConfigValueResolver.UNSET_LABEL,
                ConfigValueResolver.resolveCardPartnerId(
                        plugin.getConfig().getString("card.partner-id", ""),
                        plugin.getConfig().getString("card-api.partner-id", ""),
                        ""));
        String dbType = plugin.getConfig().getString("database-type", "SQLite");
        int cdQr = PlayerCooldownManager.getInstance().getQrMapSeconds();
        int cdCard = PlayerCooldownManager.getInstance().getCardSubmitSeconds();
        boolean msEnabled = com.paybot.milestone.MilestoneManager.getInstance() != null
                && com.paybot.milestone.MilestoneManager.getInstance().getConfig().isEnabled();
        boolean discordOn = plugin.getConfig().getBoolean("discord.enabled", false);

        // Row 2: Payment gateways, rewards, milestones
        inventory.setItem(10, createGuiItem("emerald_block", "emerald", "gold_block",
                "§e§lCài Đặt SePay & Ngân Hàng",
                Arrays.asList(
                        "§7Cấu hình API Token, Ngân hàng, STK,",
                        "§7Prefix mã nạp và định dạng VietQR.",
                        "",
                        "§a• Trạng thái: " + (bankOn ? "§aBẬT (/napbank MỞ)" : "§cTẮT (/napbank ĐÓNG)"),
                        "§a• Prefix: §f" + prefix,
                        "§a• Tần suất quét: §b" + pollSec + "s",
                        "",
                        "§e▶ [Click] để mở menu SePay"
                )));

        inventory.setItem(12, createGuiItem("gold_block", "gold_ingot", "iron_block",
                "§6§lCài Đặt Thẻ Cào (Web Chuẩn)",
                Arrays.asList(
                        "§7Tích hợp cổng gạch thẻ tự động.",
                        "§7Tự động đối soát và trao thưởng.",
                        "",
                        "§a• Trạng thái: " + (cardOn ? "§aBẬT (/napthe MỞ)" : "§cTẮT (/napthe ĐÓNG)"),
                        "§a• Site đối tác: §b" + cardSite,
                        "§a• Partner ID: §f" + partnerId,
                        "",
                        "§e▶ [Click] để mở menu Thẻ Cào"
                )));

        inventory.setItem(14, createGuiItem("diamond", "emerald", "gold_ingot",
                "§a§lLệnh Thưởng Nạp Thành Công",
                Arrays.asList(
                        "§7Cấu hình chuỗi lệnh console chạy khi nạp tiền.",
                        "§e• Tách biệt cấu hình riêng Bank và Thẻ Cào.",
                        "§e• Hỗ trợ cấu hình riêng cho từng mệnh giá (;;).",
                        "",
                        "§e▶ [Click] để cài đặt Lệnh Thưởng"
                )));

        inventory.setItem(16, createGuiItem("nether_star", "diamond", "diamond",
                "§d§lQuản Lý Mốc Nạp (Milestones)",
                Arrays.asList(
                        "§7Thiết lập các mốc nạp tích lũy và phần thưởng.",
                        "§7Hỗ trợ phân chia Mốc Cá Nhân & Mốc Server.",
                        "§7Chu kỳ tự động Reset định kỳ hoặc Reset ngay.",
                        "",
                        "§f• Trạng thái hệ thống: " + (msEnabled ? "§aBẬT" : "§cTẮT"),
                        "",
                        "§e▶ [Click] để quản lý Mốc Nạp"
                )));

        // Row 3: System & Administration
        inventory.setItem(19, createGuiItem("redstone_block", "redstone", "redstone",
                "§b§lCơ Sở Dữ Liệu & Hệ Thống",
                Arrays.asList(
                        "§7Cấu hình SQLite / MySQL (Host, Port, DB, User, Pass).",
                        "§7Kiểm tra kết nối trực tiếp trước khi lưu.",
                        "",
                        "§a• CSDL đang dùng: §f" + dbType,
                        "",
                        "§e▶ [Click] để vào cấu hình CSDL"
                )));

        inventory.setItem(21, createGuiItem("painting", "item_frame", "book",
                "§a§lTùy Biến Giao Diện Player GUI",
                Arrays.asList(
                        "§7Tùy biến Tên hiển thị & Lore 9 nhà mạng và 9 mệnh giá Bank.",
                        "§7Tùy chỉnh riêng tiêu đề Container /napbank & /napthe.",
                        "§7Hỗ trợ mã màu Hex, Gradient và PlaceholderAPI.",
                        "",
                        "§e▶ [Click] để tùy biến Player GUI"
                )));

        inventory.setItem(23, createGuiItem("writable_book", "book", "paper",
                "§e§lLịch Sử & Bộ Lọc Đơn Nạp",
                Arrays.asList(
                        "§7Bộ lọc động: Tất cả, Chờ duyệt, Thành công, Thất bại.",
                        "§7Xem chi tiết đơn và duyệt thủ công an toàn.",
                        "",
                        "§e▶ [Click] để mở Lịch sử Đơn nạp"
                )));

        inventory.setItem(25, createGuiItem("brewing_stand", "potion", "glass_bottle",
                "§c§lGiả Lập Nạp Thử (Test Simulation)",
                Arrays.asList(
                        "§7Mô phỏng nạp tiền ảo cho cả Bank & Thẻ cào.",
                        "§7Đầy đủ 9 mệnh giá (10k → 1 triệu) & số tiền tùy ý.",
                        "",
                        "§e▶ [Click] để vào Giả lập nạp ảo"
                )));

        // Row 4: Cooldowns & Discord Bridge (exact slot parity with SetupGuiListener)
        inventory.setItem(29, createGuiItem("clock", "compass", "paper",
                "§e§lCooldown Tạo QR Map: §b" + (cdQr == 0 ? "TẮT" : cdQr + " giây"),
                Arrays.asList(
                        "§7Thời gian giãn cách giữa 2 lần tạo mã VietQR (/napbank).",
                        "§a• Hiện tại: §e" + (cdQr == 0 ? "TẮT (0s)" : cdQr + "s"),
                        "",
                        "§e▶ [Click Trái] xoay vòng 0s → 5s → 10s → 15s → 30s → 60s",
                        "§b▶ [Shift + Click] nhập số giây tùy ý qua Chat"
                )));

        inventory.setItem(31, createGuiItem("repeater", "redstone_torch", "lever",
                "§6§lCooldown Gửi Thẻ Cào: §b" + (cdCard == 0 ? "TẮT" : cdCard + " giây"),
                Arrays.asList(
                        "§7Thời gian giãn cách giữa 2 lần gửi thẻ cào (/napthe).",
                        "§a• Hiện tại: §e" + (cdCard == 0 ? "TẮT (0s)" : cdCard + "s"),
                        "",
                        "§e▶ [Click Trái] xoay vòng 0s → 10s → 15s → 30s → 60s → 120s",
                        "§b▶ [Shift + Click] nhập số giây tùy ý qua Chat"
                )));

        inventory.setItem(33, createGuiItem("ender_eye", "ender_pearl", "book",
                "§9§lCấu Hình Bot Discord",
                Arrays.asList(
                        "§7Kết nối Paybot với Bot Discord thông báo giao dịch.",
                        "§a• Trạng thái: " + (discordOn ? "§aĐang BẬT" : "§cĐang TẮT"),
                        "",
                        "§e▶ [Click] để cấu hình Bot Discord"
                )));

        // Row 6: Reload, Close, Status
        inventory.setItem(47, createGuiItem("nether_star", "command_block", "compass",
                "§a§lNạp Lại Toàn Bộ Cấu Hình (/paybot reload)",
                Arrays.asList(
                        "§7Đọc lại toàn bộ cấu hình từ ổ đĩa và áp dụng ngay.",
                        "§f• Lệnh chat: §b/paybot reload",
                        "",
                        "§e▶ [Click] để Nạp lại ngay"
                )));

        inventory.setItem(49, createGuiItem("barrier", "redstone_block", "bedrock",
                "§c§lĐóng Menu",
                Arrays.asList("§7Nhấn để thoát giao diện cài đặt.")
        ));

        inventory.setItem(51, createGuiItem("shield", "book", "paper",
                "§b§lBảo Mật & Trạng Thái Đồng Bộ",
                Arrays.asList(
                        "§7• Bảo mật ẩn dữ liệu nhạy cảm khi nhập chat: §aBẬT",
                        "§7• Tự động lưu và đồng bộ cấu hình trực tiếp: §aBẬT",
                        "§7• Phiên bản hiện tại: §ePaybot v8.0.0"
                )));
    }

    private ItemStack createBorder() {
        return createGuiItem("gray_stained_glass_pane", "stained_glass_pane", "glass", "§8", null);
    }

    private ItemStack createGuiItem(String p, String s, String u, String name, List<String> lore) {
        ItemStack item = SafeItemFallbackResolver.resolveItemStack(p, s, u, 1);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            if (lore != null) {
                meta.setLore(lore);
            }
            item.setItemMeta(meta);
        }
        return item;
    }

    public void open(Player player) {
        if (player != null) {
            player.openInventory(this.inventory);
        }
    }

    @Override
    public Inventory getInventory() {
        return this.inventory;
    }
}
