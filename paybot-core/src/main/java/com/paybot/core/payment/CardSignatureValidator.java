package com.paybot.core.payment;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * Fail-closed MD5 callback signature validator for card exchange IPN requests.
 * Rejects any request missing partner key, callback signature, code, or serial.
 *
 * @version 1.0.0
 */
public final class CardSignatureValidator {

    private CardSignatureValidator() {
    }

    /**
     * Computes lowercase hex MD5 digest of partnerKey + code + serial.
     */
    public static String computeSignature(String partnerKey, String code, String serial) {
        if (partnerKey == null || code == null || serial == null) {
            return "";
        }
        String raw = partnerKey + code + serial;
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] digest = md.digest(raw.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(32);
            for (byte b : digest) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16));
                hex.append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("MD5 algorithm unavailable", e);
        }
    }

    /**
     * Strictly verifies callback signature using constant-time comparison.
     * Returns false on any missing/blank input (fail-closed).
     */
    public static boolean verifyFailClosed(String partnerKey, String code, String serial, String providedSignature) {
        if (isBlank(partnerKey) || isBlank(code) || isBlank(serial) || isBlank(providedSignature)) {
            return false;
        }
        String expected = computeSignature(partnerKey.trim(), code.trim(), serial.trim());
        String actual = providedSignature.trim().toLowerCase();
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                actual.getBytes(StandardCharsets.UTF_8));
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
