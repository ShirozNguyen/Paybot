// v5.5.5 Part 85: Sync 1.16.5 Mojang API for forge-1.16.5
package com.paybot.managers;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.paybot.PayBotMod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * DirectCardSubmitHandler (Common / ModLoader) — Lớp chuyên biệt xử lý gửi thẻ cào trực tiếp tới các Web thứ 3.
 * Hỗ trợ tất cả các trang web gạch thẻ chiết khấu (gachthepro.com, card2k.net, thesieure.com, gachthefast.com, gachthe1s.com).
 *
 * Thực hiện quy trình retry linh hoạt (v5.5.5 — đổi từ 5×POST→1×GET sang 5×POST→5×GET theo yêu cầu):
 *   - Thử gửi 5 lần riêng biệt bằng phương thức POST, có backoff tăng dần (1s/2s/4s/8s/8s).
 *   - Nếu cả 5 lần POST đều không thành công -> Chuyển sang phương thức GET, cũng thử 5 lần với backoff riêng.
 *   - Toàn bộ lỗi (trước đây chỉ log ở mức DEBUG — hiệu quả im lặng vì cấu hình log mặc định không in
 *     DEBUG) giờ được route qua PayBotDebug, bật/tắt bằng đúng config "debug-mode" của PayBot (độc lập
 *     với cấu hình logging framework của server).
 *
 * Bắt buộc tuân thủ Quy tắc 17: Tách biệt hoàn toàn xử lý nộp thẻ trực tiếp tới Web thứ 3.
 */
public class DirectCardSubmitHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger("PayBot-DirectCardSubmit");
    private static final int TIMEOUT_MS = 10_000;
    private static final int MAX_ATTEMPTS_PER_METHOD = 5;
    /** Backoff (ms) theo thứ tự lần thử 1..5 — tăng dần rồi giữ trần ở 8s. */
    private static final int[] BACKOFF_MS = {1000, 2000, 4000, 8000, 8000};
    private static final Gson GSON = new Gson();

    private static final Map<String, String> SUPPORTED_SITES = new LinkedHashMap<>();
    static {
        SUPPORTED_SITES.put("thesieure.com",   "https://thesieure.com/chargingws/v2");
        SUPPORTED_SITES.put("gachthepro.com",  "https://gachthepro.com/chargingws/v2");
        SUPPORTED_SITES.put("gachthefast.com", "https://gachthefast.com/chargingws/v2");
        SUPPORTED_SITES.put("gachthe1s.com",   "https://gachthe1s.com/chargingws/v2");
        SUPPORTED_SITES.put("card2k.net",      "https://card2k.net/chargingws/v2");
    }

    private DirectCardSubmitHandler() {}

    public static Map<String, String> getSupportedSites() {
        return SUPPORTED_SITES;
    }

    /**
     * Tra cứu thông tin partner-id và partner-key linh hoạt từ config.
     */
    public static String[] resolveCredentials(PayBotMod mod, String site) {
        String domainKey = site != null ? site.toLowerCase().replace(".com", "").replace(".net", "") : "";
        String sitePid = domainKey.isEmpty() ? "" : com.paybot.core.config.ConfigValueResolver.firstNonBlank("",
                mod.getConfig().getString("card-api-sites." + domainKey + ".com.partner-id", ""),
                mod.getConfig().getString("card-api-sites." + domainKey + ".net.partner-id", ""));
        String sitePkey = domainKey.isEmpty() ? "" : com.paybot.core.config.ConfigValueResolver.firstNonBlank("",
                mod.getConfig().getString("card-api-sites." + domainKey + ".com.partner-key", ""),
                mod.getConfig().getString("card-api-sites." + domainKey + ".net.partner-key", ""));

        String pid = com.paybot.core.config.ConfigValueResolver.resolveCardPartnerId(
                mod.getConfig().getString("card.partner-id", ""),
                mod.getConfig().getString("card-api.partner-id", ""),
                sitePid);
        String pkey = com.paybot.core.config.ConfigValueResolver.resolveCardPartnerKey(
                mod.getConfig().getString("card.partner-key", ""),
                mod.getConfig().getString("card-api.partner-key", ""),
                sitePkey);

        return new String[]{pid, pkey};
    }

    /**
     * Gửi thẻ cào trực tiếp tới Web thứ 3 (5 lần POST -> 5 lần GET Fallback, có backoff).
     *
     * @return JsonObject chứa response kết quả từ Web thứ 3 (hoặc null nếu thất bại toàn bộ)
     */
    public static JsonObject submitDirectly(String siteUrl, String partnerId, String partnerKey,
                                           String telco, int amount, String cardCode, String cardSerial, String requestId) {
        String normalizedUrl = siteUrl != null ? siteUrl.trim() : "";
        if (!normalizedUrl.startsWith("http://") && !normalizedUrl.startsWith("https://")) {
            normalizedUrl = SUPPORTED_SITES.getOrDefault(normalizedUrl.toLowerCase(),
                    "https://" + normalizedUrl + (normalizedUrl.contains("/") ? "" : "/chargingws/v2"));
        }
        String sign = md5(partnerKey + cardCode + cardSerial);
        String ua = "PayBot-DirectSubmit/" + PayBotMod.getModVersion();

        String lastFailReason = "";
        for (int attempt = 1; attempt <= MAX_ATTEMPTS_PER_METHOD; attempt++) {
            LOGGER.info("[DirectCardSubmit] Thử nộp thẻ lần {}/{} bằng phương thức POST tới {}...",
                    attempt, MAX_ATTEMPTS_PER_METHOD, normalizedUrl);
            AttemptResult r = tryPostSubmit(normalizedUrl, partnerId, partnerKey, telco, amount, cardCode, cardSerial, requestId, sign, ua);
            if (r.body != null && r.body.has("status")) {
                LOGGER.info("[DirectCardSubmit] 🟢 Gửi POST thành công ở lần thử {}/{}! Kết quả status: {}",
                        attempt, MAX_ATTEMPTS_PER_METHOD, r.body.get("status").getAsString());
                return r.body;
            }
            lastFailReason = r.failReason;
            if (attempt < MAX_ATTEMPTS_PER_METHOD) sleepBackoff(attempt);
        }

        LOGGER.warn("[DirectCardSubmit] ⚠️ Cả {} lần thử POST đều thất bại (lần cuối: {}). Chuyển sang phương thức GET...",
                MAX_ATTEMPTS_PER_METHOD, lastFailReason);
        for (int attempt = 1; attempt <= MAX_ATTEMPTS_PER_METHOD; attempt++) {
            LOGGER.info("[DirectCardSubmit] Thử nộp thẻ lần {}/{} bằng phương thức GET tới {}...",
                    attempt, MAX_ATTEMPTS_PER_METHOD, normalizedUrl);
            AttemptResult r = tryGetSubmit(normalizedUrl, partnerId, partnerKey, telco, amount, cardCode, cardSerial, requestId, sign, ua);
            if (r.body != null && r.body.has("status")) {
                LOGGER.info("[DirectCardSubmit] 🟢 Gửi GET thành công ở lần thử {}/{}! Kết quả status: {}",
                        attempt, MAX_ATTEMPTS_PER_METHOD, r.body.get("status").getAsString());
                return r.body;
            }
            lastFailReason = r.failReason;
            if (attempt < MAX_ATTEMPTS_PER_METHOD) sleepBackoff(attempt);
        }

        LOGGER.error("[DirectCardSubmit] ❌ Gửi thẻ thất bại hoàn toàn sau {} lần POST và {} lần GET tới {}. Lỗi cuối: {}{}",
                MAX_ATTEMPTS_PER_METHOD, MAX_ATTEMPTS_PER_METHOD, normalizedUrl, lastFailReason,
                com.paybot.utils.PayBotDebug.isEnabled() ? "" : " (bật \"debug-mode: true\" trong config để xem chi tiết từng lần thử)");
        return null;
    }

    private static void sleepBackoff(int attemptJustFinished) {
        int idx = Math.min(attemptJustFinished - 1, BACKOFF_MS.length - 1);
        try {
            Thread.sleep(BACKOFF_MS[idx]);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static final class AttemptResult {
        final JsonObject body;
        final String failReason;
        AttemptResult(JsonObject body, String failReason) { this.body = body; this.failReason = failReason; }
    }

    private static AttemptResult tryPostSubmit(String siteUrl, String partnerId, String partnerKey,
                                             String telco, int amount, String cardCode, String cardSerial, String requestId,
                                             String sign, String userAgent) {
        try {
            URL url = URI.create(siteUrl).toURL();
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(TIMEOUT_MS);
            conn.setReadTimeout(TIMEOUT_MS);
            conn.setDoOutput(true);

            String formBody = "request_id=" + URLEncoder.encode(requestId, StandardCharsets.UTF_8)
                    + "&code=" + URLEncoder.encode(cardCode, StandardCharsets.UTF_8)
                    + "&partner_id=" + URLEncoder.encode(partnerId, StandardCharsets.UTF_8)
                    + "&serial=" + URLEncoder.encode(cardSerial, StandardCharsets.UTF_8)
                    + "&telco=" + URLEncoder.encode(telco.toUpperCase(), StandardCharsets.UTF_8)
                    + "&amount=" + amount
                    + "&sign=" + URLEncoder.encode(sign, StandardCharsets.UTF_8)
                    + "&command=charging";

            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            conn.setRequestProperty("User-Agent", userAgent);

            try (OutputStream os = conn.getOutputStream()) {
                os.write(formBody.getBytes(StandardCharsets.UTF_8));
            }

            int code = conn.getResponseCode();
            if (code == 200) {
                try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                    return new AttemptResult(GSON.fromJson(br, JsonObject.class), null);
                }
            }
            String errBody = readErrorBodySafely(conn);
            String reason = "HTTP " + code + (errBody.isEmpty() ? "" : " — " + errBody);
            com.paybot.utils.PayBotDebug.logSwallowed("DirectCardSubmit POST tới " + siteUrl + ": " + reason, null);
            return new AttemptResult(null, reason);
        } catch (Throwable t) {
            com.paybot.utils.PayBotDebug.logSwallowed("DirectCardSubmit POST tới " + siteUrl + " ném exception", t);
            return new AttemptResult(null, t.getClass().getSimpleName() + ": " + t.getMessage());
        }
    }

    private static AttemptResult tryGetSubmit(String siteUrl, String partnerId, String partnerKey,
                                            String telco, int amount, String cardCode, String cardSerial, String requestId,
                                            String sign, String userAgent) {
        try {
            String queryUrl = siteUrl + "?request_id=" + URLEncoder.encode(requestId, StandardCharsets.UTF_8)
                    + "&code=" + URLEncoder.encode(cardCode, StandardCharsets.UTF_8)
                    + "&partner_id=" + URLEncoder.encode(partnerId, StandardCharsets.UTF_8)
                    + "&serial=" + URLEncoder.encode(cardSerial, StandardCharsets.UTF_8)
                    + "&telco=" + URLEncoder.encode(telco.toUpperCase(), StandardCharsets.UTF_8)
                    + "&amount=" + amount
                    + "&sign=" + URLEncoder.encode(sign, StandardCharsets.UTF_8)
                    + "&command=charging";

            URL url = URI.create(queryUrl).toURL();
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(TIMEOUT_MS);
            conn.setReadTimeout(TIMEOUT_MS);
            conn.setRequestProperty("User-Agent", userAgent);

            int code = conn.getResponseCode();
            if (code == 200) {
                try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                    return new AttemptResult(GSON.fromJson(br, JsonObject.class), null);
                }
            }
            String errBody = readErrorBodySafely(conn);
            String reason = "HTTP " + code + (errBody.isEmpty() ? "" : " — " + errBody);
            com.paybot.utils.PayBotDebug.logSwallowed("DirectCardSubmit GET tới " + siteUrl + ": " + reason, null);
            return new AttemptResult(null, reason);
        } catch (Throwable t) {
            com.paybot.utils.PayBotDebug.logSwallowed("DirectCardSubmit GET tới " + siteUrl + " ném exception", t);
            return new AttemptResult(null, t.getClass().getSimpleName() + ": " + t.getMessage());
        }
    }

    /** Đọc error stream an toàn (không ném exception thêm), giới hạn 500 ký tự tránh log quá to. */
    private static String readErrorBodySafely(HttpURLConnection conn) {
        try (java.io.InputStream es = conn.getErrorStream()) {
            if (es == null) return "";
            try (BufferedReader br = new BufferedReader(new InputStreamReader(es, StandardCharsets.UTF_8))) {
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null && sb.length() < 500) sb.append(line);
                return sb.toString();
            }
        } catch (Throwable ignored) {
            return "";
        }
    }

    public static String md5(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] array = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : array) {
                sb.append(Integer.toHexString((b & 0xFF) | 0x100), 1, 3);
            }
            return sb.toString();
        } catch (Throwable t) {
            return "";
        }
    }
}
