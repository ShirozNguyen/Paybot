package com.paybot.managers;

import com.paybot.core.security.PlayerCooldownService;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.UUID;

/**
 * Manages per-player rate limiting for QR map generation and card submissions.
 * Supports explicit disable via 0 seconds and configuration synchronization.
 *
 * @version 2.0.0
 */
public final class PlayerCooldownManager {

    private static final PlayerCooldownManager INSTANCE = new PlayerCooldownManager();
    private final PlayerCooldownService service = new PlayerCooldownService();

    private PlayerCooldownManager() {
    }

    public static PlayerCooldownManager getInstance() {
        return INSTANCE;
    }

    public static final class CooldownCheckResult {
        private final boolean allowed;
        private final int remainingSeconds;

        public CooldownCheckResult(boolean allowed, int remainingSeconds) {
            this.allowed = allowed;
            this.remainingSeconds = remainingSeconds;
        }

        public boolean isAllowed() {
            return allowed;
        }

        public int getRemainingSeconds() {
            return remainingSeconds;
        }
    }

    public void loadFromConfig(FileConfiguration config) {
        if (config == null) {
            return;
        }
        int qrSec = config.contains("cooldown.qr-map-seconds")
                ? config.getInt("cooldown.qr-map-seconds", 10)
                : config.getInt("cooldown.qr", 10);
        int cardSec = config.contains("cooldown.card-submit-seconds")
                ? config.getInt("cooldown.card-submit-seconds", 30)
                : config.getInt("cooldown.card", 30);
        service.setQrMapSeconds(Math.max(0, qrSec));
        service.setCardSubmitSeconds(Math.max(0, cardSec));
    }

    public CooldownCheckResult checkQrMapCooldown(UUID uuid) {
        long rem = service.getQrRemainingSeconds(uuid);
        return rem > 0 ? new CooldownCheckResult(false, (int) rem) : new CooldownCheckResult(true, 0);
    }

    public void recordQrMapCreation(UUID uuid) {
        service.markQrUsed(uuid);
    }

    public CooldownCheckResult checkCardSubmitCooldown(UUID uuid) {
        long rem = service.getCardRemainingSeconds(uuid);
        return rem > 0 ? new CooldownCheckResult(false, (int) rem) : new CooldownCheckResult(true, 0);
    }

    public void recordCardSubmit(UUID uuid) {
        service.markCardUsed(uuid);
    }

    public int getQrMapSeconds() {
        return service.getQrMapSeconds();
    }

    public void setQrMapSeconds(int seconds) {
        service.setQrMapSeconds(Math.max(0, seconds));
    }

    public int getCardSubmitSeconds() {
        return service.getCardSubmitSeconds();
    }

    public void setCardSubmitSeconds(int seconds) {
        service.setCardSubmitSeconds(Math.max(0, seconds));
    }

    public void clearPlayer(UUID uuid) {
        service.clearPlayer(uuid);
    }

    public void clearAll() {
        // Reset active windows without altering configured durations
        service.setQrMapSeconds(service.getQrMapSeconds());
    }
}
