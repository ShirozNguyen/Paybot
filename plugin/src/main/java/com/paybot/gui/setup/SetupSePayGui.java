package com.paybot.gui.setup;

import com.paybot.PayBotPlugin;
import com.paybot.commands.DynamicPaymentCommandRegistry;
import com.paybot.compat.SafeItemFallbackResolver;
import com.paybot.core.config.ConfigValueResolver;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.Arrays;
import java.util.List;

/**
 * 54-slot configuration menu for SePay and VietQR bank deposits.
 *
 * @version 2.0.0
 */
public class SetupSePayGui implements InventoryHolder {

    public static final String TITLE = "§6§lCài Đặt SePay & Ngân Hàng";

    private final PayBotPlugin plugin;
    private final Inventory inventory;

    public SetupSePayGui(PayBotPlugin plugin) {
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
        String token = ConfigValueResolver.firstNonBlank("",
                plugin.getConfig().getString("sepay.api-token", ""),
                plugin.getConfig().getString("sepay-api.api-token", ""));
        String displayToken = ConfigValueResolver.maskSecret(token, 4, 4, ConfigValueResolver.UNSET_LABEL);
        String stk = ConfigValueResolver.firstNonBlank(ConfigValueResolver.UNSET_LABEL,
                plugin.getConfig().getString("sepay.account-number", ""),
                plugin.getConfig().getString("sepay.bank-account", ""),
                plugin.getConfig().getString("sepay-api.bank-account-number", ""));
        String bank = ConfigValueResolver.firstNonBlank("MBBank",
                plugin.getConfig().getString("sepay.bank-name", ""),
                plugin.getConfig().getString("sepay-api.bank-short-name", ""));
        String prefix = ConfigValueResolver.firstNonBlank("NAP",
                plugin.getConfig().getString("sepay.prefix", ""),
                plugin.getConfig().getString("transfer-content.prefix", ""));
        int poll = plugin.getConfig().getInt("sepay.poll-interval-seconds",
                plugin.getConfig().getInt("sepay-api.poll-interval-seconds", 10));
        String pollStr = poll >= 60 ? (poll / 60) + " phút" : poll + " giây";
        String template = ConfigValueResolver.firstNonBlank("qr_only",
                plugin.getConfig().getString("sepay.qr-template", ""),
                plugin.getConfig().getString("vietqr-template", ""));

        String dyeItem = bankOn ? "lime_dye" : "gray_dye";
        inventory.setItem(10, createGuiItem(dyeItem, "ink_sack", "wool",
                "§e§lTrạng Thái SePay API: " + (bankOn ? "§aĐang BẬT" : "§cĐang TẮT"),
                Arrays.asList(
                        "§7Bật hoặc tắt hệ thống nạp ngân hàng tự động.",
                        "",
                        "§f• Trạng thái: " + (bankOn ? "§aBẬT (/napbank MỞ)" : "§cTẮT (/napbank ĐÓNG)"),
                        "§c• Khi tắt: Lệnh /napbank sẽ bị tạm khóa.",
                        "",
                        "§e▶ [Click] để Bật/Tắt cổng SePay"
                )));

        inventory.setItem(12, createGuiItem("tripwire_hook", "lever", "iron_ingot",
                "§b§lAPI Token SePay",
                Arrays.asList(
                        "§7Mã token API từ my.sepay.vn.",
                        "",
                        "§7Token: §f" + displayToken,
                        "",
                        "§e▶ [Click] để nhập Token mới qua chat"
                )));

        inventory.setItem(14, createGuiItem("paper", "paper", "book",
                "§a§lSố Tài Khoản (STK)",
                Arrays.asList(
                        "§7Số tài khoản nhận tiền chuyển khoản.",
                        "",
                        "§7STK: §f" + stk,
                        "",
                        "§e▶ [Click] để sửa Số tài khoản"
                )));

        inventory.setItem(16, createGuiItem("gold_ingot", "iron_ingot", "iron_ingot",
                "§e§lTên Ngân Hàng Nhận",
                Arrays.asList(
                        "§7Tên ngân hàng (MBBank, VCB, Techcombank...).",
                        "",
                        "§7Ngân hàng: §f" + bank,
                        "",
                        "§e▶ [Click] để sửa Tên ngân hàng"
                )));

        inventory.setItem(28, createGuiItem("clock", "compass", "watch",
                "§d§lTần Suất Quét Giao Dịch: §b" + pollStr,
                Arrays.asList(
                        "§7Thời gian giãn cách giữa các lần quét API SePay.",
                        "§7(Xoay vòng: 5s → 10s → 15s → 30s → 45s → 1p → 2p → 5p → 10p)",
                        "",
                        "§e▶ [Click Trái] chuyển sang mốc tiếp theo",
                        "§b▶ [Shift + Click] nhập số giây tùy ý qua Chat"
                )));

        inventory.setItem(30, createGuiItem("filled_map", "map", "paper",
                "§e§lMẫu Ảnh VietQR: §b" + template,
                Arrays.asList(
                        "§7Giao diện ảnh VietQR từ qr.sepay.vn.",
                        "§7(Xoay vòng: qr_only → compact → compact2 → print)",
                        "",
                        "§e▶ [Click] để đổi mẫu VietQR"
                )));

        inventory.setItem(32, createGuiItem("name_tag", "paper", "sign",
                "§b§lTiền Tố Chuyển Khoản (Prefix)",
                Arrays.asList(
                        "§7Tiền tố trong nội dung chuyển khoản (VD: NAP, PAYBOT).",
                        "",
                        "§7Prefix hiện tại: §e" + prefix,
                        "§c• Bắt buộc: Không dấu, không khoảng trắng.",
                        "",
                        "§e▶ [Click] để đổi Prefix"
                )));

        inventory.setItem(34, createGuiItem("emerald", "diamond", "gold_ingot",
                "§a§lKiểm Tra Kết Nối SePay",
                Arrays.asList(
                        "§7Gửi yêu cầu kiểm tra thực tế đến API my.sepay.vn.",
                        "§7Kết quả chỉ gửi riêng cho bạn trong khung chat.",
                        "",
                        "§e▶ [Click] để kiểm tra kết nối ngay"
                )));

        inventory.setItem(49, createGuiItem("arrow", "arrow", "bedrock",
                "§c§l◀ Quay Lại Menu Chính",
                Arrays.asList("§7Trở về Master Setup Hub.")
        ));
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
