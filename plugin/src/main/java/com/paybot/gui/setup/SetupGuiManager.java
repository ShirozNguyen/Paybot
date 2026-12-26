package com.paybot.gui.setup;

import com.paybot.PayBotPlugin;
import com.paybot.utils.SchedulerUtils;
import org.bukkit.entity.Player;

/**
 * Coordinates opening admin setup menus on the player's owning scheduler thread
 * (Paper main thread or Folia entity scheduler).
 *
 * @version 2.0.0
 */
public class SetupGuiManager {

    private final PayBotPlugin plugin;

    public SetupGuiManager(PayBotPlugin plugin) {
        this.plugin = plugin;
    }

    public void openMenu(Player player, SetupMenuType type) {
        if (player == null || type == null) {
            return;
        }
        SchedulerUtils.runForPlayer(plugin, player, () -> openMenuDirect(player, type));
    }

    private void openMenuDirect(Player player, SetupMenuType type) {
        switch (type) {
            case MAIN_HUB:
                new SetupMainHubGui(plugin).open(player);
                break;
            case SEPAY:
                new SetupSePayGui(plugin).open(player);
                break;
            case CARD_PROVIDER:
                new SetupCardProviderGui(plugin).open(player);
                break;
            case REWARD_COMMAND:
                new SetupRewardCommandGui(plugin).open(player);
                break;
            case MILESTONE_LIST:
                new SetupMilestoneListGui(plugin, false, 0).open(player);
                break;
            case MILESTONE_RESET:
                new SetupMilestoneResetGui(plugin, false).open(player);
                break;
            case DATABASE_SYSTEM:
                new SetupDatabaseSystemGui(plugin).open(player);
                break;
            case PLAYER_GUI_CUSTOMIZER:
                new SetupPlayerGuiCustomizer(plugin).open(player);
                break;
            case TRANSACTION_MANAGER:
                new SetupTransactionManagerGui(plugin, "ALL", 0).open(player);
                break;
            case SIMULATION_TEST:
                new SetupSimulationTestGui(plugin).open(player);
                break;
            case DISCORD:
                new SetupDiscordGui(plugin).open(player);
                break;
            default:
                new SetupMainHubGui(plugin).open(player);
                break;
        }
    }
}
