package com.paybot.managers;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.paybot.PayBotPlugin;
import org.bukkit.Bukkit;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * SePayApiClient — Gọi trực tiếp API của SePay (my.sepay.vn / my.dev.sepay.vn) bằng
 * Bearer Token, theo docs.sepay.vn (API Giao dịch + API Tài khoản ngân hàng).
 * <p>
 * Đây là cách tích hợp MỚI (Phase B v5.0.0) — chỉ cần 1 API Token, KHÔNG cần webhook
 * (không cần bot.py, không cần ngrok, không cần public HTTPS endpoint). Plugin tự
 * POLL định kỳ (outbound only) để lấy giao dịch mới, hoàn toàn khác với flow cũ
 * (/sepaysetup bản cũ dùng merchant-id/secret-key + IPN webhook qua bot.py).
 *
 * Changelog:
 *   v5.0.0 (Phase B) — Thêm mới.
 */
public class SePayApiClient {

    private final PayBotPlugin plugin;

    public SePayApiClient(PayBotPlugin plugin) {
        this.plugin = plugin;
    }

    private String baseUrl() {
        // my.dev.sepay.vn — môi trường sandbox/test riêng của SePay (không đụng dữ liệu
        // ngân hàng thật), dùng để admin thử nghiệm trước khi chuyển sang my.sepay.vn (thật).
        return plugin.getConfig().getBoolean("sepay-api.sandbox", false)
                ? "https://my.dev.sepay.vn" : "https://my.sepay.vn";
    }

    private String token() {
        String primary = plugin.getConfig().getString("sepay.api-token", "").trim();
        if (!primary.isEmpty()) return primary;
        return plugin.getConfig().getString("sepay-api.api-token", "").trim();
    }

    public static class BankAccountInfo {
        public String id, accountHolderName, accountNumber, bankShortName, bankFullName, bankBin, bankCode;
        public boolean active;
    }

    public static class TransactionInfo {
        public long   id;
        public String accountNumber, transactionDate, content, referenceNumber;
        public long   amountIn, amountOut;
    }

    /** Kết quả test token: null = lỗi mạng/token sai, "" = ok. */
    public String testToken() {
        ApiResult res = get("/userapi/transactions/count");
        if (res.error != null) return res.error;
        return (res.body != null && res.body.has("status") && res.body.get("status").getAsInt() == 200) ? "" : "Token không hợp lệ hoặc đã bị xoá.";
    }

    public List<BankAccountInfo> listBankAccounts() {
        List<BankAccountInfo> list = new ArrayList<>();
        ApiResult res = get("/userapi/bankaccounts/list");
        if (res.body == null || !res.body.has("bankaccounts")) return list;
        for (JsonElement el : res.body.getAsJsonArray("bankaccounts")) {
            JsonObject o = el.getAsJsonObject();
            BankAccountInfo b = new BankAccountInfo();
            b.id                = str(o, "id");
            b.accountHolderName = str(o, "account_holder_name");
            b.accountNumber     = str(o, "account_number");
            b.bankShortName     = str(o, "bank_short_name");
            b.bankFullName      = str(o, "bank_full_name");
            b.bankBin           = str(o, "bank_bin");
            b.bankCode          = str(o, "bank_code");
            b.active            = "1".equals(str(o, "active"));
            list.add(b);
        }
        return list;
    }

    /** Lấy giao dịch mới hơn sinceId (chưa từng poll), sắp tăng dần theo id. */
    public List<TransactionInfo> pollNewTransactions(long sinceId) {
        List<TransactionInfo> list = new ArrayList<>();
        ApiResult res = get("/userapi/transactions/list?since_id=" + (sinceId + 1) + "&limit=200");
        if (res.body == null || !res.body.has("transactions")) return list;
        for (JsonElement el : res.body.getAsJsonArray("transactions")) {
            JsonObject o = el.getAsJsonObject();
            TransactionInfo t = new TransactionInfo();
            try { t.id = Long.parseLong(str(o, "id")); }
            catch (NumberFormatException ignored) {
                // v5.5.5 Part 52 [BUG — audit fallback/hidden-except]: TRƯỚC ĐÂY continue hoàn
                // toàn im lặng — bỏ qua CẢ giao dịch (không chỉ id) mà không log gì. Đây là kết
                // quả từ SePay API thật (không phải input người dùng), nếu SePay từng trả 1 giao
                // dịch có id không parse được (dữ liệu bất thường/đổi định dạng phía SePay), giao
                // dịch đó biến mất khỏi luồng xử lý của PayBot vĩnh viễn (sinceId không tăng nên
                // sẽ được thấy lại ở lần poll sau — không mất hẳn, nhưng lặp lại lỗi tương tự thì
                // vẫn cứ bị bỏ qua mãi) mà không ai biết. Log lại để admin ít nhất biết mà tra.
                plugin.getLogger().warning("[PayBot] SePay: bỏ qua 1 giao dịch có id không parse "
                        + "được (raw=\"" + str(o, "id") + "\") — kiểm tra lại nếu lặp lại nhiều lần.");
                continue;
            }
            t.accountNumber    = str(o, "account_number");
            t.transactionDate  = str(o, "transaction_date");
            t.content          = str(o, "transaction_content");
            t.referenceNumber  = str(o, "reference_number");
            t.amountIn         = parseAmount(str(o, "amount_in"));
            t.amountOut        = parseAmount(str(o, "amount_out"));
            list.add(t);
        }
        list.sort(Comparator.comparingLong(t -> t.id));
        return list;
    }

    private static final int MAX_AUTH_FAILURES = 5;
    private int consecutiveAuthFailures = 0;
    private String lastFailedToken = "";

    public boolean isAuthDisabled(String currentToken) {
        if (currentToken == null || currentToken.isEmpty()) return true;
        if (!currentToken.equals(lastFailedToken)) {
            consecutiveAuthFailures = 0;
            lastFailedToken = currentToken;
            return false;
        }
        return consecutiveAuthFailures >= MAX_AUTH_FAILURES;
    }

    public void resetAuthFailures() {
        consecutiveAuthFailures = 0;
        lastFailedToken = "";
    }

    private static class ApiResult {
        JsonObject body;
        String     error; // null nếu ok
    }

    private ApiResult get(String path) {
        ApiResult result = new ApiResult();
        String curToken = token();
        if (isAuthDisabled(curToken)) {
            result.error = "Token SePay không hợp lệ (Đã đạt giới hạn 5 lần thử thất bại).";
            return result;
        }
        HttpURLConnection con = null;
        try {
            URL url = new URL(baseUrl() + path);
            con = (HttpURLConnection) url.openConnection();
            con.setRequestMethod("GET");
            con.setRequestProperty("Authorization", "Bearer " + curToken);
            con.setRequestProperty("Content-Type", "application/json");
            con.setConnectTimeout(15_000);
            con.setReadTimeout(15_000);
            int code = con.getResponseCode();
            String body = "";
            try (InputStream is = (code >= 200 && code < 300) ? con.getInputStream() : con.getErrorStream()) {
                if (is != null) {
                    body = new String(is.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
            if (code == 401 || code == 403) {
                if (!curToken.equals(lastFailedToken)) {
                    consecutiveAuthFailures = 0;
                    lastFailedToken = curToken;
                }
                consecutiveAuthFailures++;
                if (consecutiveAuthFailures <= MAX_AUTH_FAILURES) {
                    NotificationManager.warn(plugin, "sepay-error", "[Paybot] SePay API: invalid or unauthorized token (HTTP " + code + ") [" + consecutiveAuthFailures + "/" + MAX_AUTH_FAILURES + "].");
                }
                result.error = "Token không hợp lệ hoặc không có quyền truy cập (HTTP " + code + ").";
                return result;
            }
            consecutiveAuthFailures = 0;
            JsonElement parsed = parseJsonSafe(body);
            if (parsed != null && parsed.isJsonObject()) {
                result.body = parsed.getAsJsonObject();
            } else {
                result.error = "SePay returned non-JSON response (HTTP " + code + ").";
            }
        } catch (Exception e) {
            NotificationManager.warn(plugin, "sepay-error", "[Paybot] SePay API error (" + path + "): " + e.getMessage());
            result.error = "Lỗi mạng: " + e.getMessage();
        } finally {
            if (con != null) {
                con.disconnect();
            }
        }
        return result;
    }
    @SuppressWarnings("deprecation")
    private static JsonElement parseJsonSafe(String json) {
        try {
            return JsonParser.parseString(json);
        } catch (NoSuchMethodError e) {
            return new JsonParser().parse(json);
        }
    }


    private static String str(JsonObject o, String key) {
        return (o.has(key) && !o.get(key).isJsonNull()) ? o.get(key).getAsString() : "";
    }

    private static long parseAmount(String s) {
        try { return (long) Double.parseDouble(s); }
        catch (Exception e) {
            // v5.5.5 Part 52 [BUG — audit fallback/hidden-except]: TRƯỚC ĐÂY return 0L im lặng.
            // Đây là số tiền TRONG GIAO DỊCH NGÂN HÀNG THẬT (amount_in/amount_out từ SePay) — nếu
            // parse lỗi, giao dịch bị ghi nhận với số tiền 0đ, sẽ KHÔNG khớp được với bất kỳ đơn
            // hàng pending nào (logic match dựa vào so khớp số tiền), khiến 1 khoản chuyển khoản
            // thật không được xử lý mà không có dấu vết nào giải thích tại sao (log trước đây
            // hoàn toàn im lặng ở bước này).
            Bukkit.getLogger().warning("[PayBot] SePay: không parse được số tiền giao "
                    + "dịch (raw=\"" + s + "\") — ghi nhận tạm 0đ, giao dịch này sẽ KHÔNG khớp "
                    + "được đơn hàng nào, cần kiểm tra tay.");
            return 0L;
        }
    }
}
