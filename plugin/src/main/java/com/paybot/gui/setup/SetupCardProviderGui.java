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
 * 54-slot configuration menu for prepaid card exchange gateways.
 *
 * @version 2.0.0
 */
public class SetupCardProviderGui implements InventoryHolder {

    public static final String TITLE = "§6§lCài Đặt Thẻ Cào (Web Chuẩn)";

    private final PayBotPlugin plugin;
    private final Inventory inventory;

    public SetupCardProviderGui(PayBotPlugin plugin) {
        this.plugin = plugin;
        this.inventory = Bukkit.createInventory(this, 54, TITLE);
        buildLayout();
    }

    private void buildLayout() {
        ItemStack border = createBorder();
        for (int i = 0; i < 54; i++) {
            inventory.setItem(i, border);
        }

        boolean cardOn = DynamicPaymentCommandRegistry.getInstance().isCardEnabled();
        String site = ConfigValueResolver.resolveCardSite(
                plugin.getConfig().getString("card.site", ""),
                plugin.getConfig().getString("card.partner-url", ""),
                plugin.getConfig().getString("card-api.site", ""),
                "thesieure.com");
        String rawPartnerId = ConfigValueResolver.resolveCardPartnerId(
                plugin.getConfig().getString("card.partner-id", ""),
                plugin.getConfig().getString("card-api.partner-id", ""),
                "");
        String partnerId = ConfigValueResolver.firstNonBlank(ConfigValueResolver.UNSET_LABEL, rawPartnerId);
        String partnerKey = ConfigValueResolver.resolveCardPartnerKey(
                plugin.getConfig().getString("card.partner-key", ""),
                plugin.getConfig().getString("card-api.partner-key", ""),
                "");
        String displayKey = ConfigValueResolver.maskSecret(partnerKey, 3, 0, ConfigValueResolver.UNSET_LABEL);
        String channelId = ConfigValueResolver.firstNonBlank(
                ConfigValueResolver.UNSET_LABEL,
                plugin.getConfig().getString("discord.notify-channel-id", ""));

        String dyeItem = cardOn ? "lime_dye" : "gray_dye";
        inventory.setItem(10, createGuiItem(dyeItem, "ink_sack", "wool",
                "§e§lTrạng Thái Nạp Thẻ: " + (cardOn ? "§aĐang BẬT" : "§cĐang TẮT"),
                Arrays.asList(
                        "§7Bật hoặc tắt hệ thống gạch thẻ cào tự động.",
                        "",
                        "§f• Trạng thái: " + (cardOn ? "§aBẬT (/napthe MỞ)" : "§cTẮT (/napthe ĐÓNG)"),
                        "§c• Khi tắt: Lệnh /napthe sẽ bị tạm khóa.",
                        "",
                        "§e▶ [Click] để Bật/Tắt cổng Thẻ cào"
                )));

        inventory.setItem(12, createGuiItem("beacon", "diamond_block", "glass",
                "§e§lSite Đối Tác Gạch Thẻ",
                Arrays.asList(
                        "§7Các cổng gợi ý sẵn (chuẩn API v2):",
                        "§7• thesieure.com · gachthepro.com · gachthefast.com",
                        "§7• gachthe1s.com · card2k.net",
                        "§c⚖ Miễn trừ pháp lý: §7Paybot không liên kết và không chịu",
                        "§7trách nhiệm về uy tín, chiết khấu hay rủi ro từ web thứ 3.",
                        "",
                        "§aSite đang dùng: §b" + site,
                        "",
                        "§e▶ [Click] để đổi Site đối tác"
                )));

        inventory.setItem(14, createGuiItem("paper", "paper", "book",
                "§b§lPartner ID",
                Arrays.asList(
                        "§7Mã đối tác do web gạch thẻ cấp.",
                        "",
                        "§7Partner ID: §f" + partnerId,
                        "",
                        "§e▶ [Click] để sửa Partner ID"
                )));

        inventory.setItem(16, createGuiItem("tripwire_hook", "lever", "iron_ingot",
                "§c§lPartner Key (Mật Khẩu API)",
                Arrays.asList(
                        "§7Khóa bí mật dùng xác thực chữ ký MD5 gạch thẻ.",
                        "",
                        "§7Partner Key: §f" + displayKey,
                        "",
                        "§e▶ [Click] để nhập Partner Key mới"
                )));

        inventory.setItem(28, createGuiItem("book", "book", "paper",
                "§9§lDiscord Channel ID",
                Arrays.asList(
                        "§7ID kênh Discord thông báo kết quả gạch thẻ.",
                        "",
                        "§7Channel ID: §f" + channelId,
                        "",
                        "§e▶ [Click] để sửa Discord Channel ID"
                )));

        inventory.setItem(30, createGuiItem("white_wool", "wool", "wool",
                "§a§lQuản Lý 9 Nhà Mạng Hỗ Trợ",
                Arrays.asList(
                        "§7Xem danh sách & tùy chỉnh 9 nhà mạng trên 1 hàng ngang.",
                        "",
                        "§e▶ [Click] để mở Menu Tùy biến Player GUI"
                )));

        inventory.setItem(32, createGuiItem("hopper", "chest", "chest",
                "§f§lNhập Site Tùy Chỉnh (Custom URL)",
                Arrays.asList(
                        "§7Nhập endpoint API gạch thẻ riêng (https://...).",
                        "",
                        "§e▶ [Click] để nhập URL cổng thẻ tùy chỉnh"
                )));

        inventory.setItem(34, createGuiItem("redstone_torch", "torch", "lever",
                "§a§lKiểm Tra Kết Nối Cổng Thẻ",
                Arrays.asList(
                        "§7Kiểm tra thực tế khả năng kết nối tới endpoint gạch thẻ",
                        "§7và xác nhận đã cấu hình đủ Partner ID & Key.",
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
