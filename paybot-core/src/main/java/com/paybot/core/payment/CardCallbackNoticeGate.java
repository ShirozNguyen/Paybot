package com.paybot.core.payment;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Provides the mandatory pre-configuration notice for prepaid card gateways:
 * 1) Legal disclaimer clarifying Paybot has zero affiliation or liability for third-party sites.
 * 2) Callback URL guidance (Paybot polls directly; optional bypass sample URL if a site mandates one).
 * Requires explicit "Ok" acknowledgment before proceeding.
 *
 * @version 1.1.0
 */
public final class CardCallbackNoticeGate {

    public static final String SAMPLE_BYPASS_CALLBACK_URL = "https://modrinth.com/plugin/paybot/callback";

    private static final List<String> NOTICE_LINES = Collections.unmodifiableList(Arrays.asList(
            "§6§l━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━",
            "§c§l⚖ MIỄN TRỪ TRÁCH NHIỆM PHÁP LÝ BÊN THỨ 3:",
            "§7Paybot chỉ là công cụ trung gian kỹ thuật kết nối API theo cấu hình của bạn.",
            "§7Paybot và tác giả §cKHÔNG liên kết, KHÔNG bảo đảm và KHÔNG chịu trách nhiệm pháp lý",
            "§7về uy tín, chiết khấu, giữ tiền, khóa tài khoản hay mọi rủi ro phát sinh từ",
            "§7bất kỳ website gạch thẻ / dịch vụ bên thứ 3 nào (kể cả web gợi ý lẫn web tự nhập).",
            "§6§l──────────────────────────────────────",
            "§e§l⚠ LƯU Ý CALLBACK URL:",
            "§fPaybot tự động gọi tới web gạch thẻ để kiểm tra kết quả — §aKHÔNG cần Callback URL§f.",
            "§f• Nếu website cho phép để trống mục §bCallback URL§f: §evui lòng KHÔNG điền§f.",
            "§f• Nếu website §cbắt buộc điền§f mới cho lưu, bạn điền ngẫu nhiên hoặc điền đúng mẫu sau:",
            "  §b§n" + SAMPLE_BYPASS_CALLBACK_URL,
            "§a▶ Nhắn §e§lOk §avào khung chat để xác nhận đã hiểu & đồng ý tiếp tục §7(gõ §chuy §7để quay lại).",
            "§6§l━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
    ));

    private CardCallbackNoticeGate() {
    }

    public static List<String> getNoticeLines() {
        return NOTICE_LINES;
    }

    public static boolean isAcknowledged(String input) {
        return input != null && "ok".equalsIgnoreCase(input.trim());
    }

    public static boolean isCancelled(String input) {
        if (input == null) return false;
        String s = input.trim();
        return "huy".equalsIgnoreCase(s) || "cancel".equalsIgnoreCase(s);
    }
}
