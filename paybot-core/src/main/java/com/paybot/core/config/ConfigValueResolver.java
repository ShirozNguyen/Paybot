package com.paybot.core.config;

/**
 * Resolves configuration values with proper blank-string fallback and secret masking.
 * Prevents empty YAML strings (e.g. '') from shadowing populated legacy or site-specific keys.
 *
 * @version 1.0.0
 */
public final class ConfigValueResolver {

    public static final String UNSET_LABEL = "(Chưa đặt)";

    private ConfigValueResolver() {
    }

    /**
     * Returns the first non-blank, non-placeholder candidate value, or defaultValue if none match.
     */
    public static String firstNonBlank(String defaultValue, String... candidates) {
        if (candidates != null) {
            for (String candidate : candidates) {
                if (isConfiguredValue(candidate)) {
                    return candidate.trim();
                }
            }
        }
        return defaultValue;
    }

    /**
     * Checks whether a configuration string represents an actually configured value.
     */
    public static boolean isConfiguredValue(String value) {
        if (value == null) {
            return false;
        }
        String trimmed = value.trim();
        return !trimmed.isEmpty() && !UNSET_LABEL.equals(trimmed);
    }

    /**
     * Masks sensitive keys/tokens for UI display without misreporting short secrets as unset.
     */
    public static String maskSecret(String secret, int prefixLen, int suffixLen, String emptyLabel) {
        if (!isConfiguredValue(secret)) {
            return emptyLabel;
        }
        String trimmed = secret.trim();
        int minReveal = Math.max(1, prefixLen) + Math.max(0, suffixLen) + 2;
        if (trimmed.length() <= minReveal) {
            return "••••••";
        }
        StringBuilder sb = new StringBuilder();
        if (prefixLen > 0) {
            sb.append(trimmed, 0, Math.min(prefixLen, trimmed.length()));
        }
        sb.append("••••••");
        if (suffixLen > 0 && trimmed.length() > suffixLen) {
            sb.append(trimmed.substring(trimmed.length() - suffixLen));
        }
        return sb.toString();
    }

    public static String resolveCardSite(String cardSite, String cardPartnerUrl, String cardApiSite, String fallback) {
        return firstNonBlank(fallback, cardSite, cardPartnerUrl, cardApiSite);
    }

    public static String resolveCardPartnerId(String cardPartnerId, String cardApiPartnerId, String sitePartnerId) {
        return firstNonBlank("", cardPartnerId, cardApiPartnerId, sitePartnerId);
    }

    public static String resolveCardPartnerKey(String cardPartnerKey, String cardApiPartnerKey, String sitePartnerKey) {
        return firstNonBlank("", cardPartnerKey, cardApiPartnerKey, sitePartnerKey);
    }
}
