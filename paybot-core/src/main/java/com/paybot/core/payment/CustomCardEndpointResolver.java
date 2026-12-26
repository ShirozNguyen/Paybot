package com.paybot.core.payment;

import java.net.URI;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Resolves and validates both built-in and custom third-party card gateway URLs.
 * Normalizes bare domains to standard chargingws/v2 endpoints and blocks SSRF
 * targets (localhost, loopback, link-local, RFC1918 private networks).
 *
 * @version 1.0.0
 */
public final class CustomCardEndpointResolver {

    private static final Map<String, String> BUILTIN_SITES;
    static {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("thesieure.com",   "https://thesieure.com/chargingws/v2");
        m.put("gachthepro.com",  "https://gachthepro.com/chargingws/v2");
        m.put("gachthefast.com", "https://gachthefast.com/chargingws/v2");
        m.put("gachthe1s.com",   "https://gachthe1s.com/chargingws/v2");
        m.put("card2k.net",      "https://card2k.net/chargingws/v2");
        BUILTIN_SITES = Collections.unmodifiableMap(m);
    }

    private CustomCardEndpointResolver() {
    }

    public static Map<String, String> getBuiltinSites() {
        return BUILTIN_SITES;
    }

    /**
     * Resolves a site key, bare domain, or full custom URL into a safe executable HTTPS/HTTP endpoint.
     * Returns null if blank, malformed, or pointing to a disallowed local/private network address.
     */
    public static String resolveSafeEndpoint(String rawSiteOrUrl) {
        if (rawSiteOrUrl == null) {
            return null;
        }
        String trimmed = rawSiteOrUrl.trim();
        if (trimmed.isEmpty() || "(Chưa đặt)".equals(trimmed)) {
            return null;
        }

        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (BUILTIN_SITES.containsKey(lower)) {
            return BUILTIN_SITES.get(lower);
        }

        String candidate;
        if (lower.startsWith("https://") || lower.startsWith("http://")) {
            candidate = trimmed;
        } else if (lower.contains("://")) {
            // Reject non-HTTP schemes (file://, ftp://, etc.)
            return null;
        } else {
            // Bare domain or domain/path
            candidate = "https://" + trimmed + (trimmed.contains("/") ? "" : "/chargingws/v2");
        }

        try {
            URI uri = URI.create(candidate);
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (scheme == null || host == null || host.isEmpty()) {
                return null;
            }
            if (!"https".equalsIgnoreCase(scheme) && !"http".equalsIgnoreCase(scheme)) {
                return null;
            }
            if (isDisallowedHost(host)) {
                return null;
            }
            // Must look like a valid public hostname (contains at least one dot)
            if (!host.contains(".")) {
                return null;
            }
            return uri.toString();
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public static boolean isValidEndpointOrDomain(String rawSiteOrUrl) {
        return resolveSafeEndpoint(rawSiteOrUrl) != null;
    }

    private static boolean isDisallowedHost(String host) {
        String h = host.toLowerCase(Locale.ROOT);
        if ("localhost".equals(h) || h.endsWith(".localhost") || h.endsWith(".local") || h.endsWith(".internal")) {
            return true;
        }
        if ("0.0.0.0".equals(h) || "::1".equals(h) || "[::1]".equals(h)) {
            return true;
        }
        if (h.startsWith("127.") || h.startsWith("10.") || h.startsWith("169.254.") || h.startsWith("192.168.")) {
            return true;
        }
        if (h.startsWith("172.")) {
            String[] parts = h.split("\\.");
            if (parts.length >= 2) {
                try {
                    int second = Integer.parseInt(parts[1]);
                    if (second >= 16 && second <= 31) {
                        return true;
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return false;
    }
}
