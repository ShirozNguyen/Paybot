package com.paybot.core.gui;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Shared GUI specification constants ensuring 100% parity across Plugin, Mod loaders,
 * and interactive documentation UI.
 *
 * @version 1.0.0
 */
public final class PaybotMenuSpec {

    public static final List<Integer> ALL_DENOMINATIONS = Collections.unmodifiableList(Arrays.asList(
            10_000, 20_000, 30_000, 50_000, 100_000, 200_000, 300_000, 500_000, 1_000_000
    ));

    public static final List<String> TELCO_KEYS = Collections.unmodifiableList(Arrays.asList(
            "Viettel", "Vinaphone", "Mobifone", "Vietnamobile", "Zing", "Gate", "Garena", "Vcoin", "Appota"
    ));

    public static final int[] QR_COOLDOWN_STEPS = {0, 5, 10, 15, 30, 60};
    public static final int[] CARD_COOLDOWN_STEPS = {0, 10, 15, 30, 60, 120};
    public static final int[] SEPAY_POLL_STEPS = {5, 10, 15, 30, 45, 60, 120, 300, 600};
    public static final double[] REWARD_MULTIPLIER_STEPS = {1.0, 1.5, 2.0, 3.0};
    public static final List<String> TRANSACTION_FILTERS = Collections.unmodifiableList(Arrays.asList(
            "ALL", "PENDING", "SUCCESS", "FAILED"
    ));

    private PaybotMenuSpec() {
    }

    public static int nextCycleValue(int current, int[] steps) {
        for (int i = 0; i < steps.length; i++) {
            if (steps[i] == current) {
                return steps[(i + 1) % steps.length];
            }
        }
        return steps[0];
    }

    public static String normalizeTelcoKey(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return "Viettel";
        }
        String trimmed = raw.trim();
        for (String canonical : TELCO_KEYS) {
            if (canonical.equalsIgnoreCase(trimmed)) {
                return canonical;
            }
        }
        return trimmed;
    }

    public static String formatVndShort(int amount) {
        if (amount >= 1_000_000 && amount % 1_000_000 == 0) {
            return (amount / 1_000_000) + "tr";
        }
        if (amount >= 1_000 && amount % 1_000 == 0) {
            return (amount / 1_000) + "k";
        }
        return String.valueOf(amount);
    }
}
