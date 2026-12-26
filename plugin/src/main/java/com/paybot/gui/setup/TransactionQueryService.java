package com.paybot.gui.setup;

import com.paybot.PayBotPlugin;
import com.paybot.core.payment.OrderStatusNormalizer;
import com.paybot.managers.LocalOrderManager;
import com.paybot.managers.LocalOrderManager.BankOrder;
import com.paybot.managers.LocalOrderManager.CardOrder;

import java.text.SimpleDateFormat;
import java.util.*;

/**
 * Queries, filters, normalizes, and paginates unified Bank and Card top-up orders.
 *
 * @version 2.0.0
 */
public final class TransactionQueryService {

    private static final SimpleDateFormat DATE_FORMAT = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");

    private TransactionQueryService() {
    }

    public enum NormalizedStatus {
        PENDING,
        SUCCESS,
        FAILED
    }

    public enum OrderType {
        BANK,
        CARD
    }

    public static class UnifiedOrder {
        private final String orderId;
        private final String playerName;
        private final OrderType type;
        private final int amount;
        private final NormalizedStatus normalizedStatus;
        private final boolean approvable;
        private final String rawStatus;
        private final long createdAt;
        private final String detail;

        public UnifiedOrder(String orderId, String playerName, OrderType type, int amount,
                            NormalizedStatus normalizedStatus, boolean approvable,
                            String rawStatus, long createdAt, String detail) {
            this.orderId = orderId != null ? orderId : "";
            this.playerName = playerName != null ? playerName : "Unknown";
            this.type = type;
            this.amount = amount;
            this.normalizedStatus = normalizedStatus;
            this.approvable = approvable;
            this.rawStatus = rawStatus != null ? rawStatus : "";
            this.createdAt = createdAt;
            this.detail = detail != null ? detail : "";
        }

        public String getOrderId() { return orderId; }
        public String getPlayerName() { return playerName; }
        public OrderType getType() { return type; }
        public int getAmount() { return amount; }
        public NormalizedStatus getNormalizedStatus() { return normalizedStatus; }
        public boolean isApprovable() { return approvable; }
        public String getRawStatus() { return rawStatus; }
        public long getCreatedAt() { return createdAt; }
        public String getDetail() { return detail; }

        public String getFormattedDate() {
            synchronized (DATE_FORMAT) {
                return DATE_FORMAT.format(new Date(createdAt));
            }
        }
    }

    public static class TransactionQueryResult {
        private final List<UnifiedOrder> orders;
        private final int totalOrders;
        private final int totalPages;
        private final int currentPage;

        public TransactionQueryResult(List<UnifiedOrder> orders, int totalOrders, int totalPages, int currentPage) {
            this.orders = orders != null ? orders : Collections.emptyList();
            this.totalOrders = totalOrders;
            this.totalPages = totalPages;
            this.currentPage = currentPage;
        }

        public List<UnifiedOrder> getOrders() { return orders; }
        public int getTotalOrders() { return totalOrders; }
        public int getTotalPages() { return totalPages; }
        public int getCurrentPage() { return currentPage; }
    }

    public static TransactionQueryResult queryOrders(PayBotPlugin plugin, String statusFilter, int page, int pageSize) {
        if (plugin == null || plugin.getLocalOrderManager() == null) {
            return new TransactionQueryResult(Collections.emptyList(), 0, 0, 0);
        }

        LocalOrderManager lom = plugin.getLocalOrderManager();
        List<UnifiedOrder> all = new ArrayList<>();

        for (BankOrder bo : lom.getAllBankOrders()) {
            if (OrderStatusNormalizer.matchesFilter(statusFilter, true, bo.status)) {
                NormalizedStatus norm = toUiStatus(OrderStatusNormalizer.normalizeBankStatus(bo.status));
                boolean approvable = OrderStatusNormalizer.isApprovable(true, bo.status);
                all.add(new UnifiedOrder(
                        bo.invoiceId,
                        bo.playerName,
                        OrderType.BANK,
                        bo.amount,
                        norm,
                        approvable,
                        bo.status,
                        bo.createdAt,
                        "Nạp Ngân Hàng (VietQR)"
                ));
            }
        }

        for (CardOrder co : lom.getAllCardOrders()) {
            if (OrderStatusNormalizer.matchesFilter(statusFilter, false, co.status)) {
                NormalizedStatus norm = toUiStatus(OrderStatusNormalizer.normalizeCardStatus(co.status));
                boolean approvable = OrderStatusNormalizer.isApprovable(false, co.status);
                String detail = (co.telco != null ? co.telco : "Thẻ")
                        + " | Mã: " + maskSensitive(co.cardCode)
                        + " | Seri: " + maskSensitive(co.cardSerial);
                all.add(new UnifiedOrder(
                        co.requestId,
                        co.playerName,
                        OrderType.CARD,
                        co.denom,
                        norm,
                        approvable,
                        co.status,
                        co.createdAt,
                        detail
                ));
            }
        }

        all.sort((a, b) -> Long.compare(b.getCreatedAt(), a.getCreatedAt()));

        int totalOrders = all.size();
        int safePageSize = Math.max(1, pageSize);
        int totalPages = (int) Math.ceil((double) totalOrders / safePageSize);
        int safePage = Math.max(0, Math.min(page, Math.max(0, totalPages - 1)));

        int startIndex = safePage * safePageSize;
        int endIndex = Math.min(startIndex + safePageSize, totalOrders);

        List<UnifiedOrder> pageOrders = (startIndex < totalOrders)
                ? all.subList(startIndex, endIndex)
                : Collections.emptyList();

        return new TransactionQueryResult(new ArrayList<>(pageOrders), totalOrders, totalPages, safePage);
    }

    private static NormalizedStatus toUiStatus(OrderStatusNormalizer.NormalizedStatus coreStatus) {
        switch (coreStatus) {
            case SUCCESS:
                return NormalizedStatus.SUCCESS;
            case FAILED:
                return NormalizedStatus.FAILED;
            default:
                return NormalizedStatus.PENDING;
        }
    }

    private static String maskSensitive(String input) {
        if (input == null || input.isEmpty()) return "***";
        if (input.length() <= 4) return "****";
        return input.substring(0, 2) + "****" + input.substring(input.length() - 2);
    }
}
