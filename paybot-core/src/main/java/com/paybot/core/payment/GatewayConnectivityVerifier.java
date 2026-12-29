package com.paybot.core.payment;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Live connectivity verifiers for SePay API and Card Exchange Gateways.
 * Properly closes all HTTP streams and maintains compile/runtime compatibility
 * across Gson 2.8.0 through 2.11.0 and Java 17 through 25.
 *
 * @version 1.1.0
 */
public final class GatewayConnectivityVerifier {

    private static final Gson GSON = new Gson();

    public static final class VerificationResult {
        private final boolean success;
        private final int httpCode;
        private final String message;

        public VerificationResult(boolean success, int httpCode, String message) {
            this.success = success;
            this.httpCode = httpCode;
            this.message = message;
        }

        public boolean isSuccess() {
            return success;
        }

        public int getHttpCode() {
            return httpCode;
        }

        public String getMessage() {
            return message;
        }
    }

    private GatewayConnectivityVerifier() {
    }

    public static VerificationResult verifySePayToken(String apiToken, boolean sandbox) {
        if (apiToken == null || apiToken.trim().isEmpty()) {
            return new VerificationResult(false, 0, "API Token SePay chưa được cấu hình.");
        }
        String base = sandbox ? "https://my.dev.sepay.vn" : "https://my.sepay.vn";
        HttpURLConnection conn = null;
        try {
            URL url = URI.create(base + "/userapi/transactions/list?limit=1").toURL();
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);
            conn.setRequestProperty("Authorization", "Bearer " + apiToken.trim());
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("User-Agent", "Paybot/8.0.0");

            int code = conn.getResponseCode();
            String body = readBodySafe(code >= 200 && code < 400 ? conn.getInputStream() : conn.getErrorStream());
            if (code == 200) {
                JsonElement el = parseJsonSafe(body);
                if (el != null && el.isJsonObject()) {
                    JsonObject obj = el.getAsJsonObject();
                    if (obj.has("status") && obj.get("status").getAsInt() == 200) {
                        return new VerificationResult(true, 200, "Kết nối SePay API thành công (HTTP 200).");
                    }
                }
                return new VerificationResult(true, 200, "SePay phản hồi HTTP 200 OK.");
            }
            if (code == 401 || code == 403) {
                return new VerificationResult(false, code, "API Token SePay không hợp lệ hoặc đã hết hạn (HTTP " + code + ").");
            }
            return new VerificationResult(false, code, "SePay trả về mã lỗi HTTP " + code + ".");
        } catch (Exception e) {
            return new VerificationResult(false, 0, "Không thể kết nối SePay: " + e.getMessage());
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    public static VerificationResult verifyCardGateway(String endpointUrl, String partnerId, String partnerKey) {
        if (endpointUrl == null || (!endpointUrl.startsWith("https://") && !endpointUrl.startsWith("http://"))) {
            return new VerificationResult(false, 0, "URL cổng gạch thẻ không hợp lệ.");
        }
        if (partnerId == null || partnerId.trim().isEmpty() || partnerKey == null || partnerKey.trim().isEmpty()) {
            return new VerificationResult(false, 0, "Thiếu Partner ID hoặc Partner Key.");
        }
        HttpURLConnection conn = null;
        try {
            URL url = URI.create(endpointUrl.trim()).toURL();
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);
            conn.setRequestProperty("User-Agent", "Paybot/8.0.0");

            int code = conn.getResponseCode();
            readBodySafe(code >= 200 && code < 400 ? conn.getInputStream() : conn.getErrorStream());
            if (code == 200 || code == 400 || code == 403 || code == 405 || code == 422) {
                return new VerificationResult(true, code, "Cổng gạch thẻ phản hồi trực tuyến (HTTP " + code + "), đủ Partner ID & Key.");
            }
            return new VerificationResult(false, code, "Cổng gạch thẻ trả về HTTP " + code + " — kiểm tra lại URL.");
        } catch (Exception e) {
            return new VerificationResult(false, 0, "Không thể kết nối cổng gạch thẻ: " + e.getMessage());
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    public static JsonElement parseJsonSafe(String json) {
        if (json == null || json.trim().isEmpty()) {
            return null;
        }
        try {
            return GSON.fromJson(json, JsonElement.class);
        } catch (Exception malformed) {
            return null;
        }
    }

    private static String readBodySafe(InputStream stream) {
        if (stream == null) {
            return "";
        }
        try (InputStream is = stream;
             BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null && sb.length() < 16384) {
                sb.append(line);
            }
            return sb.toString();
        } catch (Exception ignored) {
            return "";
        }
    }
}
