package com.paybot.gui.security;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

/**
 * GuiItemTheftProtectionListener — Hardened anti-theft & anti-dupe shield for all PayBot GUIs.
 * Blocks all 12 click/drag vectors including Shift-Click + fast-ESC client desync with explicit
 * Event.Result.DENY and next-tick cursor/inventory resync.
 */
public class GuiItemTheftProtectionListener implements Listener {

    public static boolean isPayBotInventory(Inventory inv) {
        if (inv == null) return false;
        InventoryHolder holder = inv.getHolder();
        if (holder != null) {
            String name = holder.getClass().getName();
            if (name.startsWith("com.paybot.gui.")) {
                return true;
            }
        }
        return false;
    }

    private static boolean isPayBotView(InventoryEvent event) {
        if (isPayBotInventory(event.getView().getTopInventory())) return true;
        String title = event.getView().getTitle();
        if (title == null) return false;
        return title.contains("PayBot") || title.contains("Paybot")
                || title.startsWith("§6§lChọn nhà mạng")
                || title.startsWith("§6§lChọn mệnh giá")
                || title.startsWith("§6§lNạp Ngân Hàng")
                || title.startsWith("§6§lDanh sách đơn");
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!isPayBotView(event)) return;

        event.setCancelled(true);
        event.setResult(Event.Result.DENY);

        ItemStack cursor = event.getView().getCursor();
        if (cursor != null && cursor.getType() != Material.AIR) {
            event.getView().setCursor(new ItemStack(Material.AIR));
        }
        player.updateInventory();
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!isPayBotView(event)) return;

        event.setCancelled(true);
        event.setResult(Event.Result.DENY);
        player.updateInventory();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventoryClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;
        if (!isPayBotView(event)) return;

        ItemStack cursor = event.getView().getCursor();
        if (cursor != null && cursor.getType() != Material.AIR) {
            event.getView().setCursor(new ItemStack(Material.AIR));
        }
        player.updateInventory();

        // Next-tick resync defeats Shift-Click + fast-ESC client desync packets cleanly
        Plugin pb = Bukkit.getPluginManager().getPlugin("PayBot");
        if (pb != null && pb.isEnabled()) {
            try {
                player.getScheduler().runDelayed(pb, t -> {
                    if (player.isOnline()) {
                        ItemStack cur = player.getItemOnCursor();
                        if (cur != null && cur.getType() != Material.AIR) {
                            player.setItemOnCursor(new ItemStack(Material.AIR));
                        }
                        player.updateInventory();
                    }
                }, null, 1L);
            } catch (Throwable ignored) {
                Bukkit.getScheduler().runTaskLater(pb, () -> {
                    if (player.isOnline()) {
                        ItemStack cur = player.getItemOnCursor();
                        if (cur != null && cur.getType() != Material.AIR) {
                            player.setItemOnCursor(new ItemStack(Material.AIR));
                        }
                        player.updateInventory();
                    }
                }, 1L);
            }
        }
    }
}
