package com.paybot.core.security;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe per-player cooldown service supporting explicit disable via 0 seconds.
 *
 * @version 1.0.0
 */
public final class PlayerCooldownService {

    private final Map<UUID, Long> qrLastUsedMs = new ConcurrentHashMap<>();
    private final Map<UUID, Long> cardLastUsedMs = new ConcurrentHashMap<>();
    private volatile int qrMapSeconds = 15;
    private volatile int cardSubmitSeconds = 30;

    public int getQrMapSeconds() {
        return qrMapSeconds;
    }

    public void setQrMapSeconds(int seconds) {
        this.qrMapSeconds = Math.max(0, seconds);
    }

    public int getCardSubmitSeconds() {
        return cardSubmitSeconds;
    }

    public void setCardSubmitSeconds(int seconds) {
        this.cardSubmitSeconds = Math.max(0, seconds);
    }

    public long getQrRemainingSeconds(UUID playerId) {
        return getRemaining(qrLastUsedMs, playerId, qrMapSeconds);
    }

    public long getCardRemainingSeconds(UUID playerId) {
        return getRemaining(cardLastUsedMs, playerId, cardSubmitSeconds);
    }

    public void markQrUsed(UUID playerId) {
        if (playerId != null && qrMapSeconds > 0) {
            qrLastUsedMs.put(playerId, System.currentTimeMillis());
        }
    }

    public void markCardUsed(UUID playerId) {
        if (playerId != null && cardSubmitSeconds > 0) {
            cardLastUsedMs.put(playerId, System.currentTimeMillis());
        }
    }

    public void clearPlayer(UUID playerId) {
        if (playerId != null) {
            qrLastUsedMs.remove(playerId);
            cardLastUsedMs.remove(playerId);
        }
    }

    private long getRemaining(Map<UUID, Long> map, UUID playerId, int cooldownSeconds) {
        if (playerId == null || cooldownSeconds <= 0) {
            return 0L;
        }
        Long last = map.get(playerId);
        if (last == null) {
            return 0L;
        }
        long elapsedMs = System.currentTimeMillis() - last;
        long totalMs = cooldownSeconds * 1000L;
        if (elapsedMs >= totalMs) {
            map.remove(playerId, last);
            return 0L;
        }
        return (totalMs - elapsedMs + 999L) / 1000L;
    }
}
