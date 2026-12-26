package com.paybot.managers;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.paybot.PayBotPlugin;
import com.paybot.managers.RewardDispatcher;
import com.paybot.utils.SchedulerUtils;
import com.paybot.utils.PayBotDebug;
import com.paybot.utils.Md5Signer;
import fi.iki.elonen.NanoHTTPD;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.io.IOException;
import java.util.logging.Level;

public class PluginHttpServer extends NanoHTTPD {

    private static final java.util.Set<Long> IN_FLIGHT_SEPAY_TX = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private final PayBotPlugin plugin;
    private final Gson gson = new Gson();

    public PluginHttpServer(PayBotPlugin plugin) {
        super(plugin.getConfig().getInt("plugin-port", 25580));
        this.plugin = plugin;
    }

    public void start() throws IOException {
        start(NanoHTTPD.SOCKET_READ_TIMEOUT, false);
        plugin.getLogger().info("[PayBot] HTTP server running on port: " + getListeningPort());
    }

    public void stop() {
        super.stop();
        plugin.getLogger().info("[PayBot] HTTP server stopped.");
    }

    @Override
    public Response serve(IHTTPSession session) {
        String uri    = session.getUri();
        Method method = session.getMethod();

        try {
            // v5.0.3: TRƯỚC ĐÂY chiều bot → plugin CHỈ xác thực bằng server_id khớp
            // (isValidRequest) — ai biết được server_id (có thể đoán/rò rỉ) đều giả
            // mạo được request từ "bot" (fake reward-config, fake bot-url trỏ sang
            // server độc hại, v.v.). Thêm check X-API-Key — CÙNG hằng số 2 chiều đã
            // dùng sẵn (chiều plugin→bot vốn đã check key này từ v5.0.0). Trừ
            // /api/sepay-ipn (SePay gọi vào, không biết key nội bộ này).
            // [DEAD CODE — Bot-connected mode đã tắt] 4 endpoint dưới đây (execute-reward,
            // bot-disconnect, receive-config, check-online) chỉ tồn tại để phục vụ Discord bot
            // — KHÔNG còn cơ chế cấp thưởng/điều khiển từ bên ngoài nữa (xem javadoc
            // PayBotPlugin.isStandaloneMode()). Chặn NGAY TỪ ĐÂY, TRƯỚC CẢ bước kiểm tra
            // X-API-Key — vì 1 endpoint không còn làm gì thì không cần tốn công xác thực nó.
            // "/api/sepay-ipn" KHÔNG bị đụng tới — SePay webhook không liên quan Discord bot,
            // vẫn là đường xác nhận thanh toán CHÍNH của standalone mode, phải luôn hoạt động.
            // Toàn bộ code xử lý của 4 endpoint này (handleExecuteReward/handleBotDisconnect/
            // handleReceiveConfig/handleCheckOnline) được GIỮ NGUYÊN bên dưới, chỉ không còn
            // route nào gọi tới — để khôi phục dễ dàng sau này nếu cần dùng lại.
            if (!uri.equals("/api/sepay-ipn") && !uri.equals("/api/card-ipn") && plugin.isStandaloneMode()) {
                return jsonResponse(Response.Status.NOT_FOUND, "{\"ok\":false,\"msg\":\"disabled\"}");
            }
            if (!uri.equals("/api/sepay-ipn") && !uri.equals("/api/card-ipn")) {
                String expected = plugin.getConfig().getString("bot-api-key", BotHttpClient.DEFAULT_API_KEY).trim();
                String received = session.getHeaders().getOrDefault("x-api-key", "").trim();
                if (received.isEmpty() || !received.equals(expected)) {
                    plugin.getLogger().warning("[PayBot] Request tới " + uri + " thiếu/sai X-API-Key, từ chối.");
                    return jsonResponse(Response.Status.FORBIDDEN, "{\"ok\":false,\"msg\":\"Invalid API key\"}");
                }
            }
            switch (uri) {
                case "/execute-reward":  return handleExecuteReward(session, method);
                case "/bot-disconnect":  return handleBotDisconnect(session, method);
                case "/receive-config":  return handleReceiveConfig(session, method);
                case "/check-online":    return handleCheckOnline(session, method); // v5.0.0
                case "/api/sepay-ipn":   return handleSepayIpn(session, method);
                case "/api/card-ipn":    return handleCardIpn(session, method);
                default:                 return jsonResponse(Response.Status.NOT_FOUND, "{\"ok\":false}");
            }
        } catch (Exception e) {
            NotificationManager.warn(plugin, "http-error", "[PayBot] HTTP handler error: " + e.getMessage(), e);
            return jsonResponse(Response.Status.INTERNAL_ERROR, "{\"ok\":false}");
        }
    }

    // ─── /execute-reward ──────────────────────────────────────────────────────

    private Response handleExecuteReward(IHTTPSession session, Method method) throws Exception {
        if (method != Method.POST) return jsonResponse(Response.Status.METHOD_NOT_ALLOWED, "{\"ok\":false}");
        JsonObject data = readBody(session);
        if (!isValidRequest(data)) {
            NotificationManager.warn(plugin, "http-error", "[PayBot] execute-reward: server_id mismatch, ignored.");
            return jsonResponse(Response.Status.FORBIDDEN, "{\"ok\":false,\"msg\":\"invalid server_id\"}");
        }
        String playerName = data.get("player_name").getAsString();
        String rewardAmt  = data.get("reward_amount").getAsString();
        String denomVnd   = data.has("denom")      ? data.get("denom").getAsString()      : null;
        String invoiceId  = data.has("invoice_id") ? data.get("invoice_id").getAsString() : null;
        String type       = data.has("type")       ? data.get("type").getAsString()        : "card";
        String rewardId    = data.has("reward_id") ? data.get("reward_id").getAsString()
                : (invoiceId != null ? invoiceId : java.util.UUID.randomUUID().toString());
        String discordUid  = data.has("discord_user_id") && !data.get("discord_user_id").isJsonNull()
                ? data.get("discord_user_id").getAsString() : "";
        boolean isBank    = "bank".equalsIgnoreCase(type);

        String rawCmd = "";
        if (data.has("reward_cmd") && !data.get("reward_cmd").isJsonNull())
            rawCmd = data.get("reward_cmd").getAsString().trim();

        // ── [SECURITY FIX — audit toàn diện] ─────────────────────────────────
        // TRƯỚC ĐÂY: "reward_cmd" nhận THẲNG từ body request và đưa nguyên văn vào
        // Bukkit.dispatchCommand(CONSOLE, ...) (xem RewardDispatcher.deliverNowSync) — tức
        // là BẤT KỲ ai gửi được request hợp lệ tới /execute-reward (chỉ cần đúng X-API-Key
        // — hằng số DEFAULT_API_KEY HARDCODE GIỐNG HỆT NHAU trong MỌI bản phân phối plugin/
        // mod, trích xuất được chỉ bằng cách giải nén/decompile file .jar công khai — cùng
        // đúng server_id, vốn là UUID ngẫu nhiên nhưng vẫn là 1 chuỗi có thể rò rỉ) đều có
        // thể ép server THỰC THI BẤT KỲ LỆNH CONSOLE NÀO (vd "op <tên>", ban, whitelist,...)
        // — tức lỗ hổng RCE (Remote Code Execution) toàn quyền console, không có bất kỳ
        // whitelist/giới hạn nào. Đây là lỗi NGHIÊM TRỌNG NHẤT tìm thấy trong toàn bộ audit.
        //
        // FIX: KHÔNG BAO GIỜ tin trực tiếp lệnh do request cung cấp. Chỉ chấp nhận reward_cmd
        // nếu nó KHỚP Y HỆT một trong các template lệnh mà CHÍNH ADMIN của server này đã tự
        // cấu hình sẵn trong config.yml (reward-command / reward-command-card / -bank hoặc
        // từng mục denom-rewards-*.cmd) — tức allowlist dựa trên dữ liệu ĐÃ ĐƯỢC TIN TƯỞNG
        // cục bộ, không phải blacklist (blacklist theo pattern không bao giờ đáng tin cho
        // RCE). Nếu không khớp bất kỳ template nào → coi như không gửi kèm, rơi xuống nhánh
        // resolve từ denom/config cục bộ như bình thường (không còn đường nào để kẻ tấn công
        // ép chạy 1 lệnh mà admin server đó chưa từng tự cấu hình).
        if (!rawCmd.isEmpty() && !isKnownConfiguredRewardCommand(rawCmd)) {
            NotificationManager.warn(plugin, "reward-invalid",
                    "[PayBot] /execute-reward: reward_cmd nhận được KHÔNG khớp bất kỳ template lệnh "
                    + "nào đã cấu hình sẵn trên server này — TỪ CHỐI thực thi (chống RCE). raw=\"" + rawCmd + "\"");
            rawCmd = "";
        }

        java.util.List<String> rawCmds;
        if (!rawCmd.isEmpty()) {
            rawCmds = java.util.List.of(rawCmd);
        } else if (denomVnd != null && !denomVnd.isEmpty()) {
            // v5.0.0: hỗ trợ multi-cmd (tối đa 10) đọc từ config local nếu bot không gửi sẵn
            try {
                rawCmds = RewardDispatcher.resolveRewardCmds(plugin, Integer.parseInt(denomVnd.trim()), type);
            } catch (NumberFormatException e) {
                rawCmds = java.util.List.of();
            }
        } else {
            String fb = plugin.getConfig().getString(isBank ? "reward-command-bank" : "reward-command-card", "").trim();
            if (fb.isEmpty()) fb = plugin.getConfig().getString("reward-command", "").trim();
            rawCmds = fb.isEmpty() ? java.util.List.of() : java.util.List.of(fb);
        }

        if (rawCmds.isEmpty()) {
            NotificationManager.warn(plugin, "reward-invalid",
                    "[PayBot] No reward-command configured for type=" + type);
            return jsonResponse(Response.Status.BAD_REQUEST, "{\"ok\":false,\"msg\":\"reward-command not configured\"}");
        }

        final java.util.List<String> fCmds = rawCmds;
        SchedulerUtils.runSync(plugin, () ->
                RewardDispatcher.dispatchOrQueue(plugin, rewardId, playerName, fCmds, rewardAmt,
                        denomVnd, type, invoiceId, discordUid));
        return jsonResponse(Response.Status.OK, "{\"ok\":true}");
    }

    // ─── /receive-config ──────────────────────────────────────────────────────

    private Response handleReceiveConfig(IHTTPSession session, Method method) throws Exception {
        if (method != Method.POST) return jsonResponse(Response.Status.METHOD_NOT_ALLOWED, "{\"ok\":false}");
        JsonObject data = readBody(session);
        if (!isValidRequest(data)) {
            NotificationManager.warn(plugin, "http-error", "[PayBot] receive-config: server_id mismatch, ignored.");
            return jsonResponse(Response.Status.FORBIDDEN, "{\"ok\":false,\"msg\":\"invalid server_id\"}");
        }
        SchedulerUtils.runSync(plugin, () -> {
            int count = 0;
            // v5.0.4: bot_url — bot tự gửi địa chỉ HTTPS mới sau mỗi lần restart
            // (thay ngrok), plugin lưu và áp dụng NGAY, không cần admin sửa tay.
            if (data.has("bot_url") && !data.get("bot_url").getAsString().isBlank()) {
                String newUrl = data.get("bot_url").getAsString().trim();
                plugin.getConfig().set("bot-url", newUrl);
                count++;
                plugin.getLogger().info("[PayBot] bot-url cập nhật: " + newUrl);
            }
            if (data.has("card_rewards") && data.get("card_rewards").isJsonObject())
                count += applyRewards(data.getAsJsonObject("card_rewards"), "denom-rewards-card");
            if (data.has("bank_rewards") && data.get("bank_rewards").isJsonObject())
                count += applyRewards(data.getAsJsonObject("bank_rewards"), "denom-rewards-bank");
            plugin.forceConfigRefresh("nhận config mới từ bot");
            plugin.getLogger().info("[PayBot] Config received and applied (" + count + " entries).");
        });
        return jsonResponse(Response.Status.OK, "{\"ok\":true}");
    }

    /**
     * Kiểm tra 1 chuỗi lệnh có KHỚP Y HỆT (sau khi trim) một template lệnh mà admin server
     * này đã tự cấu hình sẵn trong config.yml hay không — dùng làm allowlist chống RCE cho
     * /execute-reward (xem SECURITY FIX ở handleExecuteReward). So khớp trên TEMPLATE gốc
     * (trước khi thay placeholder [Tên]/[Số lượng]), đúng như cách reward_cmd được bot gửi.
     */
    private boolean isKnownConfiguredRewardCommand(String rawCmd) {
        for (String key : new String[] {"reward-command", "reward-command-card", "reward-command-bank"}) {
            String configured = plugin.getConfig().getString(key, "").trim();
            if (!configured.isEmpty() && configured.equals(rawCmd)) return true;
        }
        for (String section : new String[] {"denom-rewards-card", "denom-rewards-bank"}) {
            org.bukkit.configuration.ConfigurationSection sec = plugin.getConfig().getConfigurationSection(section);
            if (sec == null) continue;
            for (String key : sec.getKeys(false)) {
                String configured = sec.getString(key + ".cmd", "").trim();
                if (!configured.isEmpty() && configured.equals(rawCmd)) return true;
            }
        }
        return false;
    }

    private int applyRewards(JsonObject rewards, String section) {
        int count = 0;
        for (String key : rewards.keySet()) {
            try {
                Integer.parseInt(key);
                JsonObject entry = rewards.getAsJsonObject(key);
                String amt = entry.has("amt") ? entry.get("amt").getAsString() : "";
                String cmd = entry.has("cmd") ? entry.get("cmd").getAsString() : "";
                if (!amt.isEmpty()) plugin.getConfig().set(section + "." + key + ".amt", amt);
                if (!cmd.isEmpty()) plugin.getConfig().set(section + "." + key + ".cmd", cmd);
                count++;
            } catch (Exception ignored) {}
        }
        return count;
    }

    // ─── /bot-disconnect ──────────────────────────────────────────────────────

    private Response handleBotDisconnect(IHTTPSession session, Method method) throws Exception {
        if (method != Method.POST) return jsonResponse(Response.Status.METHOD_NOT_ALLOWED, "{\"ok\":false}");
        JsonObject data = readBody(session);
        if (!isValidRequest(data)) {
            NotificationManager.warn(plugin, "http-error", "[PayBot] bot-disconnect: server_id mismatch, ignored.");
            return jsonResponse(Response.Status.FORBIDDEN, "{\"ok\":false,\"msg\":\"invalid server_id\"}");
        }
        NotificationManager.log(plugin, "bot-disconnect", "[PayBot] Bot requested disconnect.");
        SchedulerUtils.runSync(plugin, () -> {
            plugin.getConfig().set("guild-id",            "");
            plugin.getConfig().set("server-id",           "");
            plugin.getConfig().set("reward-command",      "");
            plugin.getConfig().set("reward-command-card", "");
            plugin.getConfig().set("reward-command-bank", "");
            plugin.saveConfig();
            NotificationManager.broadcast(plugin, "bot-disconnect", "§c[PayBot] §fHệ thống tự động đã ngắt kết nối.");
        });
        return jsonResponse(Response.Status.OK, "{\"ok\":true}");
    }

    // ─── /api/sepay-ipn ───────────────────────────────────────────────────────

    private Response handleSepayIpn(IHTTPSession session, Method method) throws Exception {
        if (method != Method.POST) return jsonResponse(Response.Status.METHOD_NOT_ALLOWED, "{\"success\":false}");
        JsonObject data = readBody(session);
        plugin.getLogger().info("[PayBot] SePay webhook received: " + data);

        if (!"in".equals(data.has("transferType") ? data.get("transferType").getAsString() : ""))
            return jsonResponse(Response.Status.OK, "{\"success\":true}");

        // v5.5.5 Part 52 [BUG NGHIÊM TRỌNG — tìm thấy khi audit fallback/hidden-except]:
        // TRƯỚC ĐÂY 3 nhánh dưới đây (transferType khác "in", parse transferAmount lỗi,
        // transferAmount<=0) đều trả "success":true HOÀN TOÀN IM LẶNG — không log gì. Với
        // 2 nhánh đầu (transferType/amount hợp lệ nhưng <=0) trả success là ĐÚNG (SePay có
        // gửi cả giao dịch "out"/0đ, không cần xử lý, không phải lỗi). NHƯNG nhánh parse lỗi
        // (dòng dưới) là BUG THẬT: nếu payload SePay gửi có transferAmount không parse được
        // (dữ liệu bất thường/đổi định dạng phía SePay), code trả "success":true giống hệt
        // như đã xử lý xong — SePay thấy 200+success sẽ KHÔNG BAO GIỜ gửi lại giao dịch đó
        // nữa, giao dịch bị mất vĩnh viễn mà không có bất kỳ dấu vết nào để admin biết mà xử
        // lý tay. Đối chiếu: bản PluginHttpServer bên mod-loader (fabric-26.1 v.v.) xử lý case
        // này ĐÚNG hơn — log WARNING + trả lỗi thay vì giả vờ thành công. Áp dụng lại đúng
        // pattern đó ở đây.
        long transferAmountLong;
        try {
            double parsed = Double.parseDouble(data.get("transferAmount").getAsString());
            if (Double.isNaN(parsed) || Double.isInfinite(parsed) || parsed > Integer.MAX_VALUE) {
                throw new IllegalArgumentException("transferAmount out of supported range");
            }
            transferAmountLong = (long) parsed;
        } catch (Exception e) {
            NotificationManager.warn(plugin, "sepay-error",
                    "[Paybot] SePay IPN: invalid transferAmount: " + e.getMessage());
            PayBotDebug.logSwallowed(plugin, "SePay IPN: transferAmount parse failed", e);
            return jsonResponse(Response.Status.INTERNAL_ERROR, "{\"success\":false,\"error\":\"invalid transferAmount\"}");
        }
        int transferAmount = (int) transferAmountLong;
        if (transferAmount <= 0) return jsonResponse(Response.Status.OK, "{\"success\":true}");

        String content = (data.has("content") ? data.get("content").getAsString() : "").toUpperCase();
        String code    = (data.has("code")    ? data.get("code").getAsString()    : "").toUpperCase();

        // ── [SECURITY FIX v5.5.5] ────────────────────────────────────────────
        // TRƯỚC ĐÂY: header "x-forwarded-by-paybot: true" (do client tự set, KHÔNG
        // được ký/xác thực bằng bất kỳ cơ chế mật mã học nào) cho phép bypass HOÀN
        // TOÀN việc kiểm tra sepay.secret-key. Bất kỳ ai gửi request kèm header này
        // tới plugin-port đều bypass được xác thực → có thể giả webhook SePay để
        // nhận thưởng mà không cần thanh toán thật. Đã xoá bỏ hoàn toàn cơ chế bypass
        // này — KHÔNG có header nào được phép qua mặt xác thực secret-key.
        //
        // Đồng thời: nếu admin CHƯA cấu hình sepay.secret-key (rỗng), endpoint sẽ
        // TỪ CHỐI thay vì cho qua im lặng như trước — theo đúng khuyến nghị chính
        // thức của SePay (never accept unauthenticated webhooks in production).
        String configuredKey = plugin.getConfig().getString("sepay.secret-key", "").trim();

        if (configuredKey.isEmpty()) {
            NotificationManager.warn(plugin, "sepay-error",
                    "[PayBot] SePay IPN bị từ chối: 'sepay.secret-key' chưa được cấu hình trong config.yml. " +
                    "Vui lòng đặt 1 khoá bí mật mạnh (trùng khớp với API Key đã cấu hình trên dashboard SePay) " +
                    "để bảo vệ endpoint này, nếu không endpoint /api/sepay-ipn sẽ luôn từ chối request.");
            PayBotDebug.logSwallowed(plugin, "SePay IPN: secret-key rỗng, từ chối request từ " + session.getRemoteIpAddress(), null);
            return jsonResponse(Response.Status.UNAUTHORIZED, "{\"success\":false,\"error\":\"sepay.secret-key chưa được cấu hình\"}");
        }

        String authHeader  = session.getHeaders().getOrDefault("authorization", "");
        String receivedKey = "";
        if (authHeader.toLowerCase().startsWith("apikey "))      receivedKey = authHeader.substring(7).trim();
        else if (authHeader.toLowerCase().startsWith("bearer ")) receivedKey = authHeader.substring(7).trim();
        if (receivedKey.isEmpty()) receivedKey = session.getHeaders().getOrDefault("x-api-key", "").trim();
        if (!receivedKey.equals(configuredKey)) {
            NotificationManager.warn(plugin, "sepay-error",
                    "[PayBot] SePay IPN: auth failed từ IP " + session.getRemoteIpAddress() + ".");
            PayBotDebug.logSwallowed(plugin, "SePay IPN auth failed từ " + session.getRemoteIpAddress()
                    + " (key nhận được: " + (receivedKey.isEmpty() ? "<rỗng>" : "***" + safeSuffix(receivedKey)) + ")", null);
            return jsonResponse(Response.Status.UNAUTHORIZED, "{\"success\":false,\"error\":\"Unauthorized\"}");
        }

        // Idempotency check (Mục 17 Master Spec): Transaction ID từ SePay
        long transactionId = 0L;
        if (data.has("id") && !data.get("id").isJsonNull()) {
            try {
                transactionId = data.get("id").getAsLong();
            } catch (Exception ignored) {}
        }

        if (transactionId > 0) {
            if (!IN_FLIGHT_SEPAY_TX.add(transactionId) || plugin.getDatabaseManager().hasSePayTransaction(transactionId)) {
                NotificationManager.warn(plugin, "sepay-warning",
                        "[Paybot] SePay IPN duplicate transaction id=" + transactionId + ", skipping.");
                return jsonResponse(Response.Status.OK, "{\"success\":true,\"message\":\"already_processed\"}");
            }
        }

        final String fContent = content, fCode = code;
        final int    fAmount  = transferAmount;
        final long   fTxId    = transactionId;
        SchedulerUtils.runSync(plugin, () -> {
            try {
                processSePayWebhook(fContent, fCode, fAmount, fTxId);
            } finally {
                if (fTxId > 0) {
                    IN_FLIGHT_SEPAY_TX.remove(fTxId);
                }
            }
        });
        return jsonResponse(Response.Status.OK, "{\"success\":true}");
    }

    /** Chỉ lộ 4 ký tự cuối của key khi log — tránh ghi thẳng khoá bí mật ra log file. */
    private static String safeSuffix(String key) {
        if (key.length() <= 4) return key;
        return key.substring(key.length() - 4);
    }

    private boolean processSePayWebhook(String content, String code, int transferAmount, long transactionId) {
        LocalOrderManager lom = plugin.getLocalOrderManager();
        LocalOrderManager.BankOrder matched = lom.matchPendingByContent(content, code);
        if (matched == null) {
            NotificationManager.warn(plugin, "sepay-error", "[PayBot] SePay IPN: no matching order for content='" + content + "'");
            return false;
        }
        // Underpaid policy (Mục 22 Master Spec): Chuyển đơn sang UNDERPAID, không dispatch thưởng
        if (transferAmount < matched.amount) {
            NotificationManager.warn(plugin, "sepay-error", "[PayBot] SePay IPN: underpaid! expected=" + matched.amount + " got=" + transferAmount);
            lom.updateBankStatus(matched.invoiceId, LocalOrderManager.BANK_UNDERPAID);
            NotificationManager.notifyAdmins(plugin, "bank-payment-underpaid",
                    "§c[PayBot] §fĐơn §b#" + matched.invoiceId + " §fcủa §e" + matched.playerName
                    + " §fchuyển THIẾU tiền: cần §f" + formatVnd(matched.amount)
                    + " VND§f, thực nhận §c" + formatVnd(transferAmount) + " VND§f.");
            Player p = Bukkit.getPlayerExact(matched.playerName);
            if (p != null && p.isOnline()) {
                SchedulerUtils.runForPlayer(plugin, p, () -> {
                    p.sendMessage(PayBotPlugin.f("§c§l[PayBot] §r§cCẢNH BÁO: Đơn #" + matched.invoiceId + " chuyển thiếu tiền! Yêu cầu: "
                            + formatVnd(matched.amount) + " VND, thực nhận: " + formatVnd(transferAmount) + " VND. Vui lòng liên hệ Admin."));
                });
            }
            return false;
        }

        // Ghi nhận Idempotency vào Database ngay khi hợp lệ (Mục 17 Master Spec)
        if (transactionId > 0) {
            plugin.getDatabaseManager().recordSePayTransaction(transactionId, matched.invoiceId, transferAmount, content);
        }

        plugin.getLogger().info("[PayBot] SePay IPN PAID: invoice=" + matched.invoiceId + " player=" + matched.playerName);

        if (!lom.claimBankOrderForReward(matched.invoiceId)) {
            plugin.getLogger().info("[Paybot] SePay IPN: order #" + matched.invoiceId + " already claimed/processed.");
            return false;
        }
        java.util.List<String> rewardCmds = RewardDispatcher.resolveRewardCmds(plugin, matched.amount, "bank");
        if (!rewardCmds.isEmpty()) {
            String rewardAmt = RewardDispatcher.computeRewardAmt(plugin, matched.amount, "bank");
            lom.updateBankStatus(matched.invoiceId, LocalOrderManager.BANK_APPROVED);
            boolean wasOnline = RewardDispatcher.dispatchOrQueue(plugin, matched.invoiceId, matched.playerName,
                    rewardCmds, rewardAmt, String.valueOf(matched.amount), "bank", matched.invoiceId, "");
            NotificationManager.notifyAdmins(plugin, "bank-payment-received",
                    "§a[PayBot] §fĐơn §b#" + matched.invoiceId + " §fcủa §e" + matched.playerName
                    + " §fthanh toán §f" + formatVnd(matched.amount) + " VND — §athưởng đã tự giao"
                    + (wasOnline ? "" : " §7(offline → nhận khi join lại)") + "§f. §7(SePay IPN)");
        } else {
            // Chưa cấu hình lệnh thưởng → vẫn set PAID để admin tự /approve sau
            lom.updateBankStatus(matched.invoiceId, LocalOrderManager.BANK_PAID);
            NotificationManager.notifyAdmins(plugin, "bank-payment-received",
                    "§a[PayBot] §fĐơn §b#" + matched.invoiceId + " §fcủa §e" + matched.playerName
                    + " §fđã §athanh toán §f" + formatVnd(matched.amount)
                    + " VND§f. §7Chưa cấu hình lệnh thưởng — dùng §e/approve " + matched.invoiceId
                    + " §7sau khi cấu hình /chinhsuamenhgianap.");
            Player p = Bukkit.getPlayerExact(matched.playerName);
            if (p != null && p.isOnline()) {
                // [Part 45] sendMessage đụng entity p → runForPlayer.
                SchedulerUtils.runForPlayer(plugin, p, () -> {
                    p.sendMessage(PayBotPlugin.f("§a§l[PayBot] §r§aĐã nhận thanh toán " + formatVnd(matched.amount) + " VND! Đang chờ admin cấu hình thưởng..."));
                    RewardEffectManager.notifyPaymentReceived(plugin, p, matched.amount);
                });
            }
        }
        return true;
    }

    // ─── Helpers ──────────────────────────────────────────────────────────────

    private boolean isValidRequest(JsonObject data) {
        String storedServerId = plugin.getConfig().getString("server-id", "").trim();
        String storedGuildId  = plugin.getConfig().getString("guild-id",  "").trim();
        if (!storedServerId.isEmpty()) {
            String incoming = data.has("server_id") ? data.get("server_id").getAsString().trim() : "";
            return storedServerId.equals(incoming);
        }
        if (!storedGuildId.isEmpty()) {
            String incoming = data.has("guild_id") ? data.get("guild_id").getAsString().trim() : "";
            return storedGuildId.equals(incoming);
        }
        return false;
    }

    // ─── /check-online (v5.0.0) ─────────────────────────────────────────────
    // Thay cho việc plugin liên tục PUSH danh sách online lên bot "để dự phòng lúc cần"
    // (tốn request dù phần lớn thời gian bot chẳng dùng tới) — giờ bot chỉ hỏi đúng lúc
    // THỰC SỰ cần biết: ngay khi player chạy /napbank hoặc /napthe TỪ DISCORD (bot cần
    // biết player có đang online không + đang ở server nào để route reward đúng chỗ).
    // Đây mới là model "gọi khi cần" đúng nghĩa — không hỏi thì plugin không cần trả lời.
    private Response handleCheckOnline(IHTTPSession session, Method method) throws Exception {
        if (method != Method.POST) return jsonResponse(Response.Status.METHOD_NOT_ALLOWED, "{\"ok\":false}");
        JsonObject data = readBody(session);
        if (!isValidRequest(data)) {
            return jsonResponse(Response.Status.FORBIDDEN, "{\"ok\":false,\"msg\":\"invalid server_id\"}");
        }
        if (!data.has("player_name")) {
            return jsonResponse(Response.Status.BAD_REQUEST, "{\"ok\":false,\"msg\":\"missing player_name\"}");
        }
        String playerName = data.get("player_name").getAsString();

        // Bukkit API (getPlayerExact, isOnline) KHÔNG an toàn gọi trực tiếp từ thread của
        // NanoHTTPD — phải hỏi qua main thread rồi đợi kết quả (timeout 2s để không treo
        // request mãi nếu main thread đang kẹt vì lý do khác).
        java.util.concurrent.CompletableFuture<Boolean> future = new java.util.concurrent.CompletableFuture<>();
        SchedulerUtils.runSync(plugin, () -> {
            Player p = Bukkit.getPlayerExact(playerName);
            future.complete(p != null && p.isOnline());
        });
        boolean online;
        try {
            online = future.get(2, java.util.concurrent.TimeUnit.SECONDS);
        } catch (Exception e) {
            return jsonResponse(Response.Status.INTERNAL_ERROR, "{\"ok\":false,\"msg\":\"timeout\"}");
        }
        return jsonResponse(Response.Status.OK, "{\"ok\":true,\"online\":" + online + "}");
    }

    private JsonObject readBody(IHTTPSession session) throws Exception {
        int contentLength;
        try {
            contentLength = Integer.parseInt(session.getHeaders().getOrDefault("content-length", "0"));
        } catch (NumberFormatException e) {
            NotificationManager.warn(plugin, "http-error", "[PayBot] readBody: Content-Length header không hợp lệ: "
                    + session.getHeaders().get("content-length"));
            NotificationManager.notifyAdmins(plugin, "http-error", "§c[PayBot] Lỗi HTTP: Content-Length không hợp lệ từ "
                    + session.getRemoteIpAddress());
            return new JsonObject();
        }
        if (contentLength <= 0) return new JsonObject();
        // DoS Protection (Mục 26, 27 Master Spec): Giới hạn kích thước payload tối đa 64KB
        if (contentLength > 65536) {
            NotificationManager.warn(plugin, "http-error", "[PayBot] Payload too large: " + contentLength + " bytes từ "
                    + session.getRemoteIpAddress());
            throw new IllegalArgumentException("Payload too large: " + contentLength + " bytes (max 64KB)");
        }
        byte[] buf = new byte[contentLength];
        int total = 0;
        try {
            while (total < contentLength) {
                int read = session.getInputStream().read(buf, total, contentLength - total);
                if (read == -1) break;
                total += read;
            }
        } catch (IOException e) {
            NotificationManager.warn(plugin, "http-error", "[PayBot] readBody: Lỗi đọc dữ liệu sau " + total
                    + "/" + contentLength + " bytes: " + e.getMessage());
            NotificationManager.notifyAdmins(plugin, "http-error", "§c[PayBot] Lỗi đọc HTTP body (" + total + "/" + contentLength
                    + " bytes). Xem console để biết thêm.");
            throw e;
        }
        if (total < contentLength) {
            NotificationManager.warn(plugin, "http-error", "[PayBot] readBody: Đọc thiếu dữ liệu! Nhận được "
                    + total + "/" + contentLength + " bytes. Có thể mất dữ liệu webhook.");
            NotificationManager.notifyAdmins(plugin, "http-error", "§c[PayBot] §fCảnh báo: Nhận được webhook nhưng thiếu dữ liệu ("
                    + total + "/" + contentLength + " bytes). Kiểm tra console!");
        }
        try {
            return gson.fromJson(new String(buf, 0, total, java.nio.charset.StandardCharsets.UTF_8),
                    JsonObject.class);
        } catch (Exception e) {
            NotificationManager.warn(plugin, "http-error", "[PayBot] readBody: Không parse được JSON: " + e.getMessage()
                    + " | Raw: " + new String(buf, 0, Math.min(total, 200),
                            java.nio.charset.StandardCharsets.UTF_8));
            NotificationManager.notifyAdmins(plugin, "http-error", "§c[PayBot] §fLỗi parse JSON từ webhook. Xem console để biết thêm.");
            throw e;
        }
    }

    private Response jsonResponse(Response.Status status, String body) {
        return newFixedLengthResponse(status, "application/json", body);
    }

    // Card callback endpoint removed: Paybot polls card status directly via outbound API calls.
    private Response handleCardIpn(IHTTPSession session, Method method) {
        return jsonResponse(Response.Status.GONE,
                "{\"status\":0,\"message\":\"Card callback endpoint is deprecated; Paybot polls card gateways directly.\"}");
    }

    @SuppressWarnings("unused")
    private Response handleCardIpnLegacyUnused(IHTTPSession session, Method method) {
        try {
            java.util.Map<String, String> parms = session.getParms();
            JsonObject jsonBody = null;
            if (method == Method.POST) {
                try {
                    jsonBody = readBody(session);
                } catch (Exception ignored) {}
            }

            String status = getParam(jsonBody, parms, "status");
            String message = getParam(jsonBody, parms, "message");
            String requestId = getParam(jsonBody, parms, "request_id");
            if (requestId.isEmpty()) requestId = getParam(jsonBody, parms, "requestId");

            String realValStr = getParam(jsonBody, parms, "value");
            if (realValStr.isEmpty()) realValStr = getParam(jsonBody, parms, "real_amount");
            if (realValStr.isEmpty()) realValStr = getParam(jsonBody, parms, "amount");

            String code = getParam(jsonBody, parms, "code");
            if (code.isEmpty()) code = getParam(jsonBody, parms, "pin");

            String serial = getParam(jsonBody, parms, "serial");
            String callbackSign = getParam(jsonBody, parms, "callback_sign");
            if (callbackSign.isEmpty()) callbackSign = getParam(jsonBody, parms, "sign");

            if (requestId.isEmpty()) {
                NotificationManager.warn(plugin, "card-ipn", "[PayBot] Card IPN thiếu request_id, từ chối.");
                return jsonResponse(Response.Status.BAD_REQUEST, "{\"status\":0,\"message\":\"missing request_id\"}");
            }

            String partnerKey = plugin.getConfig().getString("card.partner-key",
                    plugin.getConfig().getString("card-api.partner-key", "")).trim();
            if (partnerKey.isEmpty()) {
                String site = plugin.getConfig().getString("card.partner-url",
                        plugin.getConfig().getString("card-api.site", "")).trim();
                String[] creds = DirectCardSubmitHandler.resolveCredentials(plugin, site);
                if (creds != null && creds.length > 1) {
                    partnerKey = creds[1];
                }
            }

            // Fail-closed: require configured partnerKey and valid callback signature on every IPN
            LocalOrderManager.CardOrder order = plugin.getLocalOrderManager().getCardOrder(requestId);
            String verifyCode = !code.isEmpty() ? code : (order != null ? order.cardCode : "");
            String verifySerial = !serial.isEmpty() ? serial : (order != null ? order.cardSerial : "");
            if (!com.paybot.core.payment.CardSignatureValidator.verifyFailClosed(partnerKey, verifyCode, verifySerial, callbackSign)) {
                NotificationManager.warn(plugin, "card-ipn", "[Paybot] Card IPN rejected: missing or invalid callback signature for order #" + requestId);
                return jsonResponse(Response.Status.UNAUTHORIZED, "{\"status\":0,\"message\":\"unauthorized callback signature\"}");
            }

            int realAmount = 0;
            if (!realValStr.isEmpty()) {
                try {
                    realAmount = Integer.parseInt(realValStr);
                } catch (Exception ignored) {}
            }

            final String fReqId = requestId;
            final String fStatus = status;
            final String fMsg = message;
            final int fRealAmt = realAmount;

            plugin.getStandaloneCardProcessor().processCallbackResult(fReqId, fStatus, fMsg, fRealAmt);

            return jsonResponse(Response.Status.OK, "{\"status\":1,\"message\":\"OK\"}");
        } catch (Exception e) {
            NotificationManager.warn(plugin, "card-ipn", "[PayBot] Lỗi xử lý Card IPN: " + e.getMessage(), e);
            return jsonResponse(Response.Status.INTERNAL_ERROR, "{\"status\":0,\"message\":\"internal error\"}");
        }
    }

    private String getParam(JsonObject json, java.util.Map<String, String> parms, String key) {
        if (json != null && json.has(key) && !json.get(key).isJsonNull()) {
            return json.get(key).getAsString().trim();
        }
        if (parms != null && parms.containsKey(key)) {
            String v = parms.get(key);
            return v != null ? v.trim() : "";
        }
        return "";
    }

    private String formatVnd(int amount) {
        StringBuilder sb = new StringBuilder(String.valueOf(amount));
        int len = sb.length();
        for (int i = len - 3; i > 0; i -= 3) sb.insert(i, '.');
        return sb.toString();
    }
}