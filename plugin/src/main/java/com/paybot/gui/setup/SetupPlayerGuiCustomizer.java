package com.paybot.gui.setup;

import com.paybot.PayBotPlugin;
import com.paybot.compat.SafeItemFallbackResolver;
import com.paybot.core.gui.PaybotMenuSpec;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.Arrays;
import java.util.List;

/**
 * 54-slot customizer for player-facing /napbank and /napthe GUI items and titles.
 * Uses canonical TitleCase telco keys matching NapTheGui.
 *
 * @version 2.0.0
 */
public class SetupPlayerGuiCustomizer implements InventoryHolder {

    public static final String TITLE = "§a§lTùy Biến Giao Diện Player GUI";

    private final PayBotPlugin plugin;
    private final Inventory inventory;

    public SetupPlayerGuiCustomizer(PayBotPlugin plugin) {
        this.plugin = plugin;
        this.inventory = Bukkit.createInventory(this, 54, TITLE);
        buildLayout();
    }

    private void buildLayout() {
        ItemStack border = createBorder();
        for (int i = 0; i < 54; i++) {
            inventory.setItem(i, border);
        }

        String titleBank = plugin.getConfig().getString("gui.title-bank", "§6§lNạp tiền ngân hàng");
        String titleCard = plugin.getConfig().getString("gui.title-card", "§6§lChọn nhà mạng");

        List<String> telcos = PaybotMenuSpec.TELCO_KEYS;
        String[] woolColors = {
                "red_wool", "blue_wool", "green_wool", "light_blue_wool",
                "yellow_wool", "cyan_wool", "orange_wool", "purple_wool", "pink_wool"
        };

        for (int i = 0; i < telcos.size() && i < 9; i++) {
            String telco = telcos.get(i);
            inventory.setItem(9 + i, createGuiItem(woolColors[i], "wool", "wool",
                    "§f§lNhà Mạng: §e" + telco,
                    Arrays.asList(
                            "§7Tùy biến Tên hiển thị và Lore của nhà mạng " + telco + ".",
                            "§7Hỗ trợ mã màu Hex, Gradient (#RRGGBB, &a, &e...).",
                            "",
                            "§e▶ [Click Trái] sửa Tên hiển thị",
                            "§e▶ [Click Phải / Shift + Click] sửa Dòng Lore"
                    )));
        }

        List<Integer> bankDenoms = PaybotMenuSpec.ALL_DENOMINATIONS;
        String[] bankItems = {
                "coal", "iron_ingot", "gold_ingot", "redstone", "lapis_lazuli",
                "diamond", "emerald", "netherite_ingot", "nether_star"
        };

        for (int i = 0; i < bankDenoms.size() && i < 9; i++) {
            int val = bankDenoms.get(i);
            inventory.setItem(27 + i, createGuiItem(bankItems[i], "paper", "paper",
                    "§a§lMệnh Giá Bank: §e" + String.format("%,d", val) + " VNĐ",
                    Arrays.asList(
                            "§7Tùy biến hiển thị ô mệnh giá " + String.format("%,d", val) + " VNĐ trong /napbank.",
                            "",
                            "§e▶ [Click Trái] sửa Tên hiển thị",
                            "§e▶ [Click Phải / Shift + Click] sửa Dòng Lore"
                    )));
        }

        inventory.setItem(38, createGuiItem("chest", "chest", "ender_chest",
                "§6§lTiêu Đề Container /napbank",
                Arrays.asList(
                        "§7Tiêu đề hiển thị trên khung menu /napbank.",
                        "§7Hiện tại: " + titleBank,
                        "",
                        "§e▶ [Click] để sửa Tiêu đề Container Nạp Bank"
                )));

        inventory.setItem(42, createGuiItem("book", "book", "paper",
                "§e§lTiêu Đề Container /napthe",
                Arrays.asList(
                        "§7Tiêu đề hiển thị trên khung menu /napthe.",
                        "§7Hiện tại: " + titleCard,
                        "",
                        "§e▶ [Click] để sửa Tiêu đề Container Nạp Thẻ"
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
