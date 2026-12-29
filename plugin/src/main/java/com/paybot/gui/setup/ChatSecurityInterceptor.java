package com.paybot.gui.setup;

import com.paybot.PayBotPlugin;
import com.paybot.utils.SchedulerUtils;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Intercepts private admin chat inputs during setup sessions, preventing broadcast
 * leakage and dispatching callbacks safely on Paper and Folia.
 *
 * @version 2.0.0
 */
public class ChatSecurityInterceptor implements Listener {

    private final PayBotPlugin plugin;
    private final ChatInputPromptManager promptManager;

    public ChatSecurityInterceptor(PayBotPlugin plugin, ChatInputPromptManager promptManager) {
        this.plugin = plugin;
        this.promptManager = promptManager;
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void onPlayerChat(AsyncPlayerChatEvent event) {
        Player player = event.getPlayer();
        if (player == null) return;

        if (MilestonePromptSessionHandler.isHandling(player.getUniqueId())) {
            event.setCancelled(true);
            String message = event.getMessage();
            SchedulerUtils.runForPlayer(plugin, player, () ->
                    MilestonePromptSessionHandler.handleChatInput(plugin, player, message));
            return;
        }

        if (promptManager.isAwaitingInput(player.getUniqueId())) {
            event.setCancelled(true);
            String message = event.getMessage();
            SchedulerUtils.runForPlayer(plugin, player, () ->
                    promptManager.handleInput(player, message));
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        if (event.getPlayer() != null) {
            promptManager.clearSession(event.getPlayer().getUniqueId());
            MilestonePromptSessionHandler.clearSession(event.getPlayer().getUniqueId());
        }
    }
}
