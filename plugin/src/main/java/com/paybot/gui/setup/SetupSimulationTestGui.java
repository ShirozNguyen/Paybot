package com.paybot.gui.setup;

import com.paybot.PayBotPlugin;
import com.paybot.core.gui.PaybotMenuSpec;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.List;

/**
 * 54-slot simulation test GUI covering all 9 standard denominations for both Bank and Card.
 *
 * @version 2.0.0
 */
public class SetupSimulationTestGui implements InventoryHolder {

    public static final String TITLE = "§c§lGiả Lập Nạp Ảo (Simulation Test) §8(v8.0.0)";

    private final PayBotPlugin plugin;
    private final Inventory inventory;

    public SetupSimulationTestGui(PayBotPlugin plugin) {
        this.plugin = plugin;
        this.inventory = Bukkit.createInventory(this, 54, TITLE);
        buildLayout();
    }

    private void buildLayout() {
        ItemStack border = VanillaItemRegistry.createBorderPane();
        for (int i = 0; i < 54; i++) {
            inventory.setItem(i, border);
        }

        List<Integer> denoms = PaybotMenuSpec.ALL_DENOMINATIONS;

        // Row 2 (slots 9..17): All 9 Bank simulation denominations
        Material gold = VanillaItemRegistry.resolveMaterial("GOLD_INGOT", "EMERALD");
        for (int i = 0; i < denoms.size() && i < 9; i++) {
            int amt = denoms.get(i);
            String label = PaybotMenuSpec.formatVndShort(amt).toUpperCase();
            inventory.setItem(9 + i, VanillaItemRegistry.createItem(gold, "§6§lTest Nạp Bank: §e" + label,
                    "§7Giả lập nhận tiền ngân hàng " + String.format("%,d", amt) + " VNĐ.",
                    "§7Kiểm tra ngay: Lệnh thưởng, pháo hoa, âm thanh.",
                    "",
                    "§e▶ [Click] để kích hoạt giả lập nạp Bank"));
        }

        // Row 4 (slots 27..35): All 9 Card simulation denominations
        Material redstone = VanillaItemRegistry.resolveMaterial("REDSTONE", "REDSTONE_BLOCK");
        for (int i = 0; i < denoms.size() && i < 9; i++) {
            int amt = denoms.get(i);
            String label = PaybotMenuSpec.formatVndShort(amt).toUpperCase();
            inventory.setItem(27 + i, VanillaItemRegistry.createItem(redstone, "§c§lTest Nạp Thẻ: §e" + label,
                    "§7Giả lập web gạch thẻ duyệt thành công " + String.format("%,d", amt) + " VNĐ.",
                    "§7Kiểm tra ngay: Lệnh thưởng, pháo hoa, âm thanh.",
                    "",
                    "§e▶ [Click] để kích hoạt giả lập nạp Thẻ"));
        }

        Material diamond = VanillaItemRegistry.resolveMaterial("DIAMOND", "EMERALD");
        inventory.setItem(40, VanillaItemRegistry.createItem(diamond, "§b§l+ Nạp Mệnh Giá Tùy Ý",
                "§7Nhập số tiền bất kỳ qua chat để test nạp.",
                "",
                "§e▶ [Click] để nhập số tiền"));

        Material door = VanillaItemRegistry.resolveMaterial("OAK_DOOR", "WOODEN_DOOR", "ARROW");
        inventory.setItem(45, VanillaItemRegistry.createItem(door, "§c§l◀ Quay Lại Menu Chính",
                "§7Trở về Master Setup Hub."));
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
