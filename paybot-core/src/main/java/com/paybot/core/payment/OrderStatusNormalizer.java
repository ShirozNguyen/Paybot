package com.paybot.core.payment;

/**
 * Unified order status normalization for Bank and Card transactions.
 * Prevents approving unpaid bank orders or still-processing cards.
 *
 * @version 1.0.0
 */
public final class OrderStatusNormalizer {

    public enum NormalizedStatus {
        PENDING_APPROVAL,
        PROCESSING,
        UNPAID,
        SUCCESS,
        FAILED
    }

    private OrderStatusNormalizer() {
    }

    /**
     * Normalizes raw card status values from database and gateway APIs.
     * - "1" / CARD_SUCCESS: gateway confirmed card valid, awaiting reward approval -> PENDING_APPROVAL
     * - "99" / CARD_PROCESSING / PENDING: still waiting on gateway -> PROCESSING (not approvable yet)
     * - CARD_APPROVED / CARD_CONFIRMED / CARD_REWARD_DONE: completed -> SUCCESS
     */
    public static NormalizedStatus normalizeCardStatus(String rawStatus) {
        if (rawStatus == null || rawStatus.trim().isEmpty()) {
            return NormalizedStatus.PROCESSING;
        }
        String s = rawStatus.trim().toUpperCase();
        switch (s) {
            case "CARD_APPROVED":
            case "CARD_CONFIRMED":
            case "CARD_REWARD_DONE":
            case "APPROVED":
            case "DONE":
                return NormalizedStatus.SUCCESS;
            case "1":
            case "CARD_SUCCESS":
                return NormalizedStatus.PENDING_APPROVAL;
            case "99":
            case "CARD_PROCESSING":
            case "CARD_PENDING":
            case "PENDING":
            case "CARD_REWARD_PROCESSING":
                return NormalizedStatus.PROCESSING;
            default:
                return NormalizedStatus.FAILED;
        }
    }

    /**
     * Normalizes raw bank order status values.
     * - BANK_PAID: money received, awaiting reward approval -> PENDING_APPROVAL
     * - BANK_PENDING: QR generated, money NOT received -> UNPAID (not approvable)
     * - BANK_APPROVED / BANK_CONFIRMED / BANK_REWARD_DONE: completed -> SUCCESS
     */
    public static NormalizedStatus normalizeBankStatus(String rawStatus) {
        if (rawStatus == null || rawStatus.trim().isEmpty()) {
            return NormalizedStatus.UNPAID;
        }
        String s = rawStatus.trim().toUpperCase();
        switch (s) {
            case "BANK_APPROVED":
            case "BANK_CONFIRMED":
            case "BANK_REWARD_DONE":
            case "APPROVED":
            case "DONE":
                return NormalizedStatus.SUCCESS;
            case "BANK_PAID":
                return NormalizedStatus.PENDING_APPROVAL;
            case "BANK_REWARD_PROCESSING":
                return NormalizedStatus.PROCESSING;
            case "BANK_PENDING":
            case "PENDING":
                return NormalizedStatus.UNPAID;
            default:
                return NormalizedStatus.FAILED;
        }
    }

    public static boolean isApprovable(boolean isBank, String rawStatus) {
        NormalizedStatus st = isBank ? normalizeBankStatus(rawStatus) : normalizeCardStatus(rawStatus);
        return st == NormalizedStatus.PENDING_APPROVAL;
    }

    public static boolean matchesFilter(String filter, boolean isBank, String rawStatus) {
        if (filter == null || filter.trim().isEmpty() || "ALL".equalsIgnoreCase(filter.trim())) {
            return true;
        }
        NormalizedStatus st = isBank ? normalizeBankStatus(rawStatus) : normalizeCardStatus(rawStatus);
        String f = filter.trim().toUpperCase();
        switch (f) {
            case "PENDING":
                return st == NormalizedStatus.PENDING_APPROVAL
                        || st == NormalizedStatus.PROCESSING
                        || st == NormalizedStatus.UNPAID;
            case "SUCCESS":
                return st == NormalizedStatus.SUCCESS;
            case "FAILED":
                return st == NormalizedStatus.FAILED;
            default:
                return true;
        }
    }
}
