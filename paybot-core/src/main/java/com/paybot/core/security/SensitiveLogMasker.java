package com.paybot.core.security;

import java.util.regex.Pattern;

/**
 * Redacts sensitive tokens, partner keys, and card PIN/serial payloads in logs
 * without swallowing unrelated 13-digit epoch timestamps.
 *
 * @version 1.0.0
 */
public final class SensitiveLogMasker {

    private static final Pattern DISCORD_TOKEN_PATTERN =
            Pattern.compile("[MN][A-Za-z\\d_-]{23,28}\\.[A-Za-z\\d_-]{6}\\.[A-Za-z\\d_-]{27,45}");
    private static final Pattern SEPAY_KEY_PATTERN =
            Pattern.compile("(?i)(spsk|spak)_[A-Za-z0-9_]{8,}");
    private static final Pattern KEY_VALUE_SECRET_PATTERN =
            Pattern.compile("(?i)(api[-_]?token|partner[-_]?key|secret[-_]?key|password|authorization|x-secret-key|card[_-]?code|pin|serial)\\s*([=:])\\s*[\"']?([^\\s,\"'&}{]+)[\"']?");

    private SensitiveLogMasker() {
    }

    public static String mask(String input) {
        if (input == null || input.isEmpty()) {
            return input;
        }
        String out = DISCORD_TOKEN_PATTERN.matcher(input).replaceAll("[REDACTED_DISCORD_TOKEN]");
        out = SEPAY_KEY_PATTERN.matcher(out).replaceAll("[REDACTED_SEPAY_KEY]");
        out = KEY_VALUE_SECRET_PATTERN.matcher(out).replaceAll("$1$2[REDACTED]");
        return out;
    }

    public static boolean containsSecret(String input) {
        if (input == null || input.isEmpty()) {
            return false;
        }
        return DISCORD_TOKEN_PATTERN.matcher(input).find()
                || SEPAY_KEY_PATTERN.matcher(input).find()
                || KEY_VALUE_SECRET_PATTERN.matcher(input).find();
    }
}
