package com.paybot.core.qr;

import java.util.Locale;

/**
 * Normalizes QR display template names across VietQR.io, VietQR API v2, and SePay QR.
 */
public final class QrTemplateNormalizer {

    public static final String DEFAULT_TEMPLATE = "qr_only";

    private QrTemplateNormalizer() {}

    /**
     * Returns a normalized VietQR template name: qr_only, compact, compact2, or print.
     */
    public static String normalizeVietQrTemplate(String raw) {
        if (raw == null) {
            return DEFAULT_TEMPLATE;
        }
        String t = raw.trim().toLowerCase(Locale.ROOT);
        if (t.isEmpty()) {
            return DEFAULT_TEMPLATE;
        }
        return switch (t) {
            case "qr_only", "qronly", "qr-only", "qr" -> "qr_only";
            case "compact" -> "compact";
            case "compact2" -> "compact2";
            case "print" -> "print";
            default -> DEFAULT_TEMPLATE;
        };
    }

    /**
     * Maps PayBot's template name to SePay's expected query parameter value (qronly or compact).
     */
    public static String toSePayTemplate(String vietQrTemplate) {
        String norm = normalizeVietQrTemplate(vietQrTemplate);
        return "qr_only".equals(norm) ? "qronly" : "compact";
    }

    /**
     * Returns true when the template includes extra bank/frame details beyond a bare QR square.
     */
    public static boolean isFramedTemplate(String vietQrTemplate) {
        return !"qr_only".equals(normalizeVietQrTemplate(vietQrTemplate));
    }
}
