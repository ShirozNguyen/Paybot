package com.paybot.core.qr;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;
import java.util.function.Supplier;
import javax.imageio.ImageIO;

/**
 * Multi-provider QR image fetcher centered on VietQR.io with 5 automatic fallback providers
 * and an offline local safety net. Every image is auto-cropped to remove excess white borders
 * and scaled cleanly onto a 128x128 Minecraft map canvas.
 *
 * Provider chain (all honoring PayBot's configured template):
 *   0. Primary:    img.vietqr.io Quick Link (SVG rasterized cleanly with full colors, or PNG)
 *   1. Fallback 1: api.vietqr.io/v2/generate (base64 qrDataURL PNG with template)
 *   2. Fallback 2: qr.sepay.vn/img (mapped template qronly / compact)
 *   3. Fallback 3: quickchart.io/qr (EMVCo string)
 *   4. Fallback 4: api.qrserver.com/v1/create-qr-code (EMVCo string)
 *   5. Fallback 5: bwipjs-api.metafloor.com (EMVCo string)
 *   6. Offline:    localFallback supplier (local ZXing render)
 */
public final class VietQrMultiProviderClient {

    private static final int CONNECT_TIMEOUT_MS = 6000;
    private static final int READ_TIMEOUT_MS = 8000;
    private static final int MAX_BYTES = 4 * 1024 * 1024;
    private static final String USER_AGENT = "PayBot/8.0.2";

    private VietQrMultiProviderClient() {}

    /**
     * Builds the primary img.vietqr.io Quick Link URL honoring PayBot's template setting.
     */
    public static String buildVietQrQuickLink(String bankBinOrCode, String accountNo, String accountName,
                                              int amount, String description, String rawTemplate) {
        String tpl = QrTemplateNormalizer.normalizeVietQrTemplate(rawTemplate);
        String bank = enc(safe(bankBinOrCode));
        String acc = enc(safe(accountNo));
        String des = enc(safe(description));
        StringBuilder sb = new StringBuilder("https://img.vietqr.io/image/")
                .append(bank).append("-").append(acc).append("-").append(tpl).append(".png")
                .append("?amount=").append(Math.max(0, amount))
                .append("&addInfo=").append(des);
        if (accountName != null && !accountName.isBlank()) {
            sb.append("&accountName=").append(enc(accountName.trim()));
        }
        return sb.toString();
    }

    /**
     * Fetches and auto-crops a 128x128 QR canvas using img.vietqr.io primary + 5 fallbacks + offline net.
     */
    public static BufferedImage fetchQrCanvas(String bankBin, String bankCode, String accountNo,
                                              String accountName, int amount, String description,
                                              String rawTemplate, String emvcoPayload,
                                              Supplier<BufferedImage> localFallback) {
        String tpl = QrTemplateNormalizer.normalizeVietQrTemplate(rawTemplate);
        String binOrCode = (bankBin != null && !bankBin.isBlank()) ? bankBin.trim() : safe(bankCode);

        // 0. PRIMARY: img.vietqr.io Quick Link (SVG/PNG)
        if (!binOrCode.isEmpty() && accountNo != null && !accountNo.isBlank()) {
            String quickUrl = buildVietQrQuickLink(binOrCode, accountNo, accountName, amount, description, tpl);
            BufferedImage img = downloadImageOrSvg(quickUrl);
            if (img != null) return QrImageCropper.cropAndFitTo128(img);
        }

        // 1. FALLBACK 1: api.vietqr.io/v2/generate (returns PNG data URL with template)
        if (bankBin != null && bankBin.matches("^\\d{6}$") && accountNo != null && !accountNo.isBlank()) {
            BufferedImage img = fetchFromVietQrApiV2(bankBin, accountNo, accountName, amount, description, tpl);
            if (img != null) return QrImageCropper.cropAndFitTo128(img);
        }

        // 2. FALLBACK 2: qr.sepay.vn/img
        if (bankCode != null && !bankCode.isBlank() && accountNo != null && !accountNo.isBlank()) {
            String spTpl = QrTemplateNormalizer.toSePayTemplate(tpl);
            String sepayUrl = "https://qr.sepay.vn/img?acc=" + enc(accountNo.trim())
                    + "&bank=" + enc(bankCode.trim())
                    + "&amount=" + Math.max(0, amount)
                    + "&des=" + enc(safe(description))
                    + "&template=" + spTpl;
            BufferedImage img = downloadImageOrSvg(sepayUrl);
            if (img != null) return QrImageCropper.cropAndFitTo128(img);
        }

        String qrData = (emvcoPayload != null && !emvcoPayload.isBlank()) ? emvcoPayload : "";
        if (!qrData.isEmpty()) {
            // 3. FALLBACK 3: quickchart.io
            BufferedImage qc = downloadImageOrSvg(
                    "https://quickchart.io/qr?size=512&margin=1&ecLevel=M&text=" + enc(qrData));
            if (qc != null) return QrImageCropper.cropAndFitTo128(qc);

            // 4. FALLBACK 4: api.qrserver.com (GoQR)
            BufferedImage gq = downloadImageOrSvg(
                    "https://api.qrserver.com/v1/create-qr-code/?size=512x512&margin=4&ecc=M&data=" + enc(qrData));
            if (gq != null) return QrImageCropper.cropAndFitTo128(gq);

            // 5. FALLBACK 5: bwipjs-api.metafloor.com
            BufferedImage bw = downloadImageOrSvg(
                    "https://bwipjs-api.metafloor.com/?bcid=qrcode&eclevel=M&scale=8&padding=1&text=" + enc(qrData));
            if (bw != null) return QrImageCropper.cropAndFitTo128(bw);
        }

        // 6. OFFLINE SAFETY NET: Local ZXing generator
        if (localFallback != null) {
            try {
                BufferedImage local = localFallback.get();
                if (local != null) return QrImageCropper.cropAndFitTo128(local);
            } catch (Throwable ignored) {}
        }
        return null;
    }

    /**
     * Downloads an image URL; automatically rasterizes SVG responses via VietQrSvgRasterizer.
     */
    public static BufferedImage downloadImageOrSvg(String urlStr) {
        if (urlStr == null || urlStr.isBlank()) {
            return null;
        }
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) URI.create(urlStr).toURL().openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", USER_AGENT);
            conn.setRequestProperty("Accept", "image/png,image/jpeg,image/svg+xml,*/*");

            if (conn.getResponseCode() != 200) {
                return null;
            }
            byte[] data = readBounded(conn.getInputStream());
            if (data.length == 0) {
                return null;
            }
            String contentType = safe(conn.getContentType()).toLowerCase(Locale.ROOT);
            String headText = new String(data, 0, Math.min(data.length, 512), StandardCharsets.UTF_8);
            if (contentType.contains("svg") || VietQrSvgRasterizer.looksLikeSvg(headText)) {
                return VietQrSvgRasterizer.rasterize(new String(data, StandardCharsets.UTF_8), 512);
            }
            return ImageIO.read(new ByteArrayInputStream(data));
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static BufferedImage fetchFromVietQrApiV2(String bin, String accountNo, String accountName,
                                                      int amount, String description, String template) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) URI.create("https://api.vietqr.io/v2/generate").toURL().openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            conn.setRequestProperty("User-Agent", USER_AGENT);

            String payload = "{\"accountNo\":\"" + jsonEsc(accountNo)
                    + "\",\"accountName\":\"" + jsonEsc(safe(accountName))
                    + "\",\"acqId\":" + bin
                    + ",\"amount\":" + Math.max(0, amount)
                    + ",\"addInfo\":\"" + jsonEsc(safe(description))
                    + "\",\"format\":\"text\",\"template\":\"" + jsonEsc(template) + "\"}";
            try (OutputStream os = conn.getOutputStream()) {
                os.write(payload.getBytes(StandardCharsets.UTF_8));
            }
            if (conn.getResponseCode() != 200) {
                return null;
            }
            String body = new String(readBounded(conn.getInputStream()), StandardCharsets.UTF_8);
            String marker = "\"qrDataURL\":\"";
            int idx = body.indexOf(marker);
            if (idx < 0) return null;
            int start = idx + marker.length();
            int end = body.indexOf('"', start);
            if (end <= start) return null;
            String dataUrl = body.substring(start, end).replace("\\/", "/");
            int comma = dataUrl.indexOf(',');
            if (comma < 0) return null;
            byte[] decoded = Base64.getDecoder().decode(dataUrl.substring(comma + 1));
            String head = new String(decoded, 0, Math.min(decoded.length, 256), StandardCharsets.UTF_8);
            if (VietQrSvgRasterizer.looksLikeSvg(head)) {
                return VietQrSvgRasterizer.rasterize(new String(decoded, StandardCharsets.UTF_8), 512);
            }
            return ImageIO.read(new ByteArrayInputStream(decoded));
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static byte[] readBounded(InputStream is) throws Exception {
        try (InputStream in = is; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int total = 0;
            int n;
            while ((n = in.read(buf)) != -1) {
                total += n;
                if (total > MAX_BYTES) {
                    throw new IllegalStateException("QR payload exceeded maximum allowed size");
                }
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        }
    }

    private static String safe(String s) {
        return s == null ? "" : s.trim();
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return s;
        }
    }

    private static String jsonEsc(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
