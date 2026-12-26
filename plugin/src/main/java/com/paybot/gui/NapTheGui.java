package com.paybot.gui;

import com.paybot.utils.VersionCompat;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;

import java.util.*;

import static com.paybot.gui.GuiUtil.*;

/**
 * GUI for /napthe — telco selection → denom selection → chat for serial/code → /ok
 */
public final class NapTheGui {

    private NapTheGui() {}

    // ── Telco definitions ─────────────────────────────────────────────────────

    /**
     * {@code woolData} = 1.12 wool damage value (0-15).
     * VersionCompat.makeWoolItem() converts this to the correct Material on any version:
     * 1.13+ → flat name (RED_WOOL etc.), 1.12 → WOOL with data value.
     *
     * Reference: 0=white 1=orange 3=light_blue 4=yellow 6=pink 9=cyan 10=purple
     *            11=blue 13=green(dark) 14=red
     */
    public record TelcoEntry(String name, int woolData, String color, String denomRange, int slot) {}

    public static final List<TelcoEntry> TELCOS = List.of(
        new TelcoEntry("Viettel",      14, "§c§l", "10k - 1000k", 9),   // RED_WOOL
        new TelcoEntry("Vinaphone",    11, "§9§l", "10k - 500k",  10),  // BLUE_WOOL
        new TelcoEntry("Mobifone",     13, "§a§l", "10k - 500k",  11),  // GREEN_WOOL (dark)
        new TelcoEntry("Zing",          4, "§e§l", "10k - 1000k", 12),  // YELLOW_WOOL
        new TelcoEntry("Gate",          9, "§b§l", "10k - 500k",  13),  // CYAN_WOOL
        new TelcoEntry("Garena",        1, "§6§l", "20k - 500k",  14),  // ORANGE_WOOL
        new TelcoEntry("Vcoin",        10, "§5§l", "10k - 1000k", 15),  // PURPLE_WOOL
        new TelcoEntry("Appota",        6, "§d§l", "10k - 500k",  16),  // PINK_WOOL
        new TelcoEntry("Vietnamobile",  3, "§3§l", "10k - 500k",  17)   // LIGHT_BLUE_WOOL
    );

    // Slots for 9 denominations (row 3 of 54-slot inv: slots 18-26)
    private static final int[] DENOM_SLOTS = {18, 19, 20, 21, 22, 23, 24, 25, 26};

    // ─── Open telco GUI ───────────────────────────────────────────────────────
    public static void openTelcoGui(Player player) {
        PayBotGuiHolder holder = new PayBotGuiHolder(PayBotGuiHolder.GuiType.NAP_THE_TELCO);
        com.paybot.PayBotPlugin plugin = com.paybot.PayBotPlugin.getInstance();
        String customTitle = (plugin != null) ? plugin.getConfig().getString("gui.title-card", "§6§lChọn nhà mạng") : "§6§lChọn nhà mạng";
        if (customTitle == null || customTitle.trim().isEmpty()) customTitle = "§6§lChọn nhà mạng";
        customTitle = org.bukkit.ChatColor.translateAlternateColorCodes('&', customTitle);
        Inventory inv = Bukkit.createInventory(holder, 27, customTitle);
        holder.setInventory(inv);
        fillGlass(inv);

        boolean customLoreEnabled = plugin != null && plugin.getConfig().getBoolean("custom-lore.enabled", false);
        boolean customNameEnabled = plugin != null && plugin.getConfig().getBoolean("custom-name.enabled", false);

        for (TelcoEntry t : TELCOS) {
            // 1. Tên hiển thị Custom Name cho nhà mạng
            String customName = (customNameEnabled && plugin != null) ? plugin.getConfig().getString("custom-name.telco." + t.name(), "") : "";
            String displayName = (customName != null && !customName.trim().isEmpty())
                    ? com.paybot.utils.CustomNameFormatter.formatName(player, customName, 0, null)
                    : t.color() + t.name();

            // 2. Chú thích Custom Lore
            List<String> lore = null;
            if (customLoreEnabled) {
                List<String> rawLore = plugin.getConfig().getStringList("custom-lore.telco." + t.name());
                if (rawLore != null && !rawLore.isEmpty()) {
                    lore = com.paybot.utils.CustomLoreFormatter.formatLore(player, rawLore, 0, null);
                }
            }
            if (lore == null || lore.isEmpty()) {
                lore = Arrays.asList(
                        "§7Click để chọn " + t.name(),
                        "§aMệnh giá: §f" + t.denomRange()
                );
            }

            inv.setItem(t.slot(), VersionCompat.makeWoolItem(
                    t.woolData(),
                    displayName,
                    lore
            ));
        }

        GuiSession s = GuiSession.get(player.getUniqueId());
        s.stage = GuiSession.Stage.CARD_TELCO;
        player.openInventory(inv);
        player.playSound(player.getLocation(), org.bukkit.Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 1f);
    }

    // ─── Open denom GUI ───────────────────────────────────────────────────────
    public static void openDenomGui(Player player, String telco) {
        PayBotGuiHolder holder = new PayBotGuiHolder(PayBotGuiHolder.GuiType.NAP_THE_DENOM, telco);
        Inventory inv = Bukkit.createInventory(holder, 54, "§6§lChọn mệnh giá - §e" + telco);
        holder.setInventory(inv);
        fillGlass(inv);

        com.paybot.PayBotPlugin plugin = com.paybot.PayBotPlugin.getInstance();
        boolean customLoreEnabled = plugin != null && plugin.getConfig().getBoolean("custom-lore.enabled", false);
        boolean customNameEnabled = plugin != null && plugin.getConfig().getBoolean("custom-name.enabled", false);

        int i = 0;
        for (Map.Entry<String, Integer> e : DENOMS.entrySet()) {
            if (i >= DENOM_SLOTS.length) break;
            int denom = e.getValue();
            String coinAmt = plugin != null ? plugin.getConfig().getString("denom-rewards-card." + denom + ".amt", "") : "";

            // 1. Tên hiển thị Custom Name cho mệnh giá thẻ
            String customName = (customNameEnabled && plugin != null) ? plugin.getConfig().getString("custom-name.card." + denom, "") : "";
            String displayName = (customName != null && !customName.trim().isEmpty())
                    ? com.paybot.utils.CustomNameFormatter.formatName(player, customName, denom, coinAmt)
                    : "§e§l" + formatVnd(denom) + " VND";

            // 2. Chú thích Custom Lore
            List<String> lore = null;
            if (customLoreEnabled) {
                List<String> rawLore = plugin.getConfig().getStringList("custom-lore.card." + denom);
                if (rawLore != null && !rawLore.isEmpty()) {
                    lore = com.paybot.utils.CustomLoreFormatter.formatLore(player, rawLore, denom, coinAmt);
                }
            }
            if (lore == null || lore.isEmpty()) {
                lore = Arrays.asList(
                        "§7Click để chọn mệnh giá này",
                        "§aNhà mạng: §f" + telco
                );
            }

            inv.setItem(DENOM_SLOTS[i++], makeDenomItem(
                    denom,
                    displayName,
                    lore
            ));
        }


        // Back button
        inv.setItem(49, makeItem(Material.BARRIER, "§c§lQuay lại",
                List.of("§7Click để quay lại chọn nhà mạng")));

        GuiSession s = GuiSession.get(player.getUniqueId());
        s.stage = GuiSession.Stage.CARD_DENOM;
        s.telco = telco;
        player.openInventory(inv);
    }

    // ─── Slot → TelcoEntry ────────────────────────────────────────────────────
    public static TelcoEntry getTelcoBySlot(int slot) {
        for (TelcoEntry t : TELCOS) {
            if (t.slot() == slot) return t;
        }
        return null;
    }

    // ─── Slot → denom entry ───────────────────────────────────────────────────
    public static Map.Entry<String, Integer> getDenomBySlot(int slot) {
        int i = 0;
        for (Map.Entry<String, Integer> e : DENOMS.entrySet()) {
            if (DENOM_SLOTS[i] == slot) return e;
            i++;
            if (i >= DENOM_SLOTS.length) break;
        }
        return null;
    }
}
