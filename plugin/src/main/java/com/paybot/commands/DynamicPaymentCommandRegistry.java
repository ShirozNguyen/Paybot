package com.paybot.commands;

import com.paybot.PayBotPlugin;
import org.bukkit.configuration.file.FileConfiguration;

/**
 * Manages O(1) runtime enable/disable state for bank and card payment commands.
 *
 * @version 2.1.0
 */
public final class DynamicPaymentCommandRegistry {

    private static final DynamicPaymentCommandRegistry INSTANCE = new DynamicPaymentCommandRegistry();

    private volatile boolean bankEnabled = true;
    private volatile boolean cardEnabled = true;

    private DynamicPaymentCommandRegistry() {
    }

    public static DynamicPaymentCommandRegistry getInstance() {
        return INSTANCE;
    }

    public void init(PayBotPlugin plugin) {
        if (plugin != null && plugin.getConfig() != null) {
            FileConfiguration cfg = plugin.getConfig();
            boolean sepayFlag = cfg.contains("features.sepay-enabled")
                    ? cfg.getBoolean("features.sepay-enabled", true)
                    : cfg.getBoolean("sepay.enabled", true);
            boolean cardFlag = cfg.contains("features.card-enabled")
                    ? cfg.getBoolean("features.card-enabled", true)
                    : cfg.getBoolean("card.enabled", true);
            this.bankEnabled = sepayFlag && cfg.getBoolean("sepay.enabled", true);
            this.cardEnabled = cardFlag && cfg.getBoolean("card.enabled", true);
        }
    }

    public boolean isBankEnabled() {
        return bankEnabled;
    }

    public void setBankEnabled(boolean bankEnabled) {
        this.bankEnabled = bankEnabled;
    }

    public boolean isCardEnabled() {
        return cardEnabled;
    }

    public void setCardEnabled(boolean cardEnabled) {
        this.cardEnabled = cardEnabled;
    }
}
