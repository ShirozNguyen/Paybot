package com.paybot.gui;

import com.paybot.PayBotPlugin;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

import java.util.Arrays;
import java.util.List;

import static com.paybot.gui.GuiUtil.*;

/**
 * GUI for /napbank — denom selection → create QR.
 * "Nhập tuỳ chọn" replaced with "Đóng UI".
 */
public final class NapBankGui {

    private NapBankGui() {}

    private static final int CLOSE_SLOT = 49;

    public static void open(Player player, PayBotPlugin plugin) {
        List<Integer> amounts = new java.util.ArrayList<>(parseAmountList(
                plugin.getConfig().getList("quick-amounts",
                        Arrays.asList(10000, 20000, 50000, 100000, 200000, 500000, 1000000))
        ));
        // Đảm bảo 1tr luôn có dù config.yml cũ không có
        if (!amounts.contains(1_000_000)) {
            amounts.add(1_000_000);
            java.util.Collections.sort(amounts);
        }

        PayBotGuiHolder holder = new PayBotGuiHolder(PayBotGuiHolder.GuiType.NAP_BANK);
        String customTitle = plugin.getConfig().getString("gui.title-bank", "§6§lNạp tiền ngân hàng");
        if (customTitle == null || customTitle.trim().isEmpty()) customTitle = "§6§lNạp tiền ngân hàng";
        customTitle = org.bukkit.ChatColor.translateAlternateColorCodes('&', customTitle);
        Inventory inv = Bukkit.createInventory(holder, 54, customTitle);
        holder.setInventory(inv);
        fillGlass(inv);

        // Center amounts in row 3 (slots 18-26)
        boolean customLoreEnabled = plugin.getConfig().getBoolean("custom-lore.enabled", false);
        boolean customNameEnabled = plugin.getConfig().getBoolean("custom-name.enabled", false);
        int start = centerStart(18, amounts.size());
        for (int i = 0; i < amounts.size() && i < 9; i++) {
            int amt = amounts.get(i);
            String coinAmt = plugin.getConfig().getString("denom-rewards-bank." + amt + ".amt", "");

            // 1. Tên hiển thị Custom Name
            String customName = customNameEnabled ? plugin.getConfig().getString("custom-name.bank." + amt, "") : "";
            String displayName = (customName != null && !customName.trim().isEmpty())
                    ? com.paybot.utils.CustomNameFormatter.formatName(player, customName, amt, coinAmt)
                    : "§e§l" + formatVnd(amt) + " VND";

            // 2. Chú thích Custom Lore
            List<String> lore = null;
            if (customLoreEnabled) {
                List<String> rawLore = plugin.getConfig().getStringList("custom-lore.bank." + amt);
                if (rawLore != null && !rawLore.isEmpty()) {
                    lore = com.paybot.utils.CustomLoreFormatter.formatLore(player, rawLore, amt, coinAmt);
                }
            }
            if (lore == null || lore.isEmpty()) {
                lore = Arrays.asList(
                        "§7Click để chọn mệnh giá này",
                        "§aNạp tiền qua chuyển khoản"
                );
            }
            inv.setItem(start + i, makeDenomItem(
                    amt,
                    displayName,
                    lore
            ));
        }


        // Close button
        inv.setItem(CLOSE_SLOT, makeItem(Material.BARRIER, "§c§lĐóng UI",
                List.of("§7Click để đóng giao diện")));

        GuiSession s = GuiSession.get(player.getUniqueId());
        s.stage = GuiSession.Stage.BANK_DENOM;
        player.openInventory(inv);
        player.playSound(player.getLocation(), org.bukkit.Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 1f);
    }

    public static int getCloseSlot() { return CLOSE_SLOT; }

    /** Find amount by slot index given the config list. */
    public static int getAmountBySlot(int slot, List<Integer> amounts) {
        int start = centerStart(18, amounts.size());
        for (int i = 0; i < amounts.size() && i < 9; i++) {
            if (start + i == slot) return amounts.get(i);
        }
        return -1;
    }
}
