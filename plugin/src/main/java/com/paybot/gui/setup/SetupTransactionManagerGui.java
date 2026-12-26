package com.paybot.gui.setup;

import com.paybot.PayBotPlugin;
import com.paybot.gui.setup.TransactionQueryService.NormalizedStatus;
import com.paybot.gui.setup.TransactionQueryService.OrderType;
import com.paybot.gui.setup.TransactionQueryService.TransactionQueryResult;
import com.paybot.gui.setup.TransactionQueryService.UnifiedOrder;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.*;

/**
 * 54-slot transaction manager GUI with ALL/PENDING/SUCCESS/FAILED filters and safe pagination.
 *
 * @version 2.0.0
 */
public class SetupTransactionManagerGui implements InventoryHolder {

    public static final String TITLE = "§e§lQuản Lý Đơn Nạp §8(v8.0.0)";
    public static final int[] ORDER_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34
    };

    private final PayBotPlugin plugin;
    private final Inventory inventory;
    private final String statusFilter;
    private int currentPage;
    private int totalPages;
    private final Map<Integer, UnifiedOrder> slotToOrderMap = new HashMap<>();

    public SetupTransactionManagerGui(PayBotPlugin plugin, String statusFilter, int page) {
        this.plugin = plugin;
        this.statusFilter = statusFilter != null ? statusFilter.toUpperCase() : "ALL";
        this.currentPage = Math.max(0, page);
        this.inventory = Bukkit.createInventory(this, 54, TITLE + " [" + this.statusFilter + "]");
        buildLayout();
    }

    private void buildLayout() {
        ItemStack border = VanillaItemRegistry.createBorderPane();
        for (int i = 0; i < 54; i++) {
            inventory.setItem(i, border);
        }

        // Row 1 Filter Tabs: ALL (1), PENDING (3), SUCCESS (5), FAILED (7)
        Material compass = VanillaItemRegistry.resolveMaterial("COMPASS", "BOOK");
        inventory.setItem(1, VanillaItemRegistry.createItem(compass,
                ("ALL".equals(statusFilter) ? "§a§l▶ " : "§7") + "§b§lTất Cả Đơn (ALL)",
                "§7Hiển thị toàn bộ đơn nạp Bank và Thẻ cào.",
                "",
                "ALL".equals(statusFilter) ? "§a✔ Đang chọn bộ lọc này" : "§e▶ [Click] để xem tất cả"));

        Material clock = VanillaItemRegistry.resolveMaterial("CLOCK", "WATCH");
        inventory.setItem(3, VanillaItemRegistry.createItem(clock,
                ("PENDING".equals(statusFilter) ? "§a§l▶ " : "§7") + "§e§lĐơn Chờ Xử Lý (PENDING)",
                "§7Lọc các đơn đang chờ thanh toán hoặc chờ duyệt thưởng.",
                "",
                "PENDING".equals(statusFilter) ? "§a✔ Đang chọn bộ lọc này" : "§e▶ [Click] để lọc đơn Chờ"));

        Material emerald = VanillaItemRegistry.resolveMaterial("EMERALD", "EMERALD_BLOCK");
        inventory.setItem(5, VanillaItemRegistry.createItem(emerald,
                ("SUCCESS".equals(statusFilter) ? "§a§l▶ " : "§7") + "§a§lĐơn Thành Công (SUCCESS)",
                "§7Lọc các đơn nạp tiền đã hoàn tất và giao thưởng.",
                "",
                "SUCCESS".equals(statusFilter) ? "§a✔ Đang chọn bộ lọc này" : "§e▶ [Click] để lọc đơn Thành công"));

        Material redstone = VanillaItemRegistry.resolveMaterial("REDSTONE", "REDSTONE_BLOCK");
        inventory.setItem(7, VanillaItemRegistry.createItem(redstone,
                ("FAILED".equals(statusFilter) ? "§a§l▶ " : "§7") + "§c§lĐơn Thất Bại (FAILED)",
                "§7Lọc các đơn bị hủy, thẻ sai hoặc hết hạn giao dịch.",
                "",
                "FAILED".equals(statusFilter) ? "§a✔ Đang chọn bộ lọc này" : "§e▶ [Click] để lọc đơn Thất bại"));

        TransactionQueryResult result = TransactionQueryService.queryOrders(plugin, statusFilter, currentPage, ORDER_SLOTS.length);
        this.currentPage = result.getCurrentPage();
        this.totalPages = result.getTotalPages();
        List<UnifiedOrder> orders = result.getOrders();

        if (orders.isEmpty()) {
            Material barrier = VanillaItemRegistry.resolveMaterial("BARRIER", "GLASS");
            inventory.setItem(22, VanillaItemRegistry.createItem(barrier,
                    "§c§lKhông Có Đơn Nạp Nào",
                    "§7Không tìm thấy giao dịch phù hợp bộ lọc: §e" + statusFilter,
                    "",
                    "§7Hãy thử chọn bộ lọc khác ở hàng trên."));
        } else {
            for (int i = 0; i < orders.size() && i < ORDER_SLOTS.length; i++) {
                int slot = ORDER_SLOTS[i];
                UnifiedOrder order = orders.get(i);
                slotToOrderMap.put(slot, order);

                Material itemMat;
                String statusTag;
                if (order.getNormalizedStatus() == NormalizedStatus.SUCCESS) {
                    itemMat = VanillaItemRegistry.resolveMaterial("EMERALD", "LIME_WOOL", "PAPER");
                    statusTag = "§aTHÀNH CÔNG";
                } else if (order.getNormalizedStatus() == NormalizedStatus.FAILED) {
                    itemMat = VanillaItemRegistry.resolveMaterial("REDSTONE", "RED_WOOL", "PAPER");
                    statusTag = "§cTHẤT BẠI";
                } else if (order.isApprovable()) {
                    itemMat = VanillaItemRegistry.resolveMaterial("GOLD_INGOT", "YELLOW_WOOL", "PAPER");
                    statusTag = "§eCHỜ DUYỆT THƯỞNG";
                } else {
                    itemMat = VanillaItemRegistry.resolveMaterial("CLOCK", "ORANGE_WOOL", "PAPER");
                    statusTag = "§7ĐANG CHỜ THANH TOÁN / XỬ LÝ";
                }

                List<String> lore = new ArrayList<>();
                lore.add("§7Người nạp: §a" + order.getPlayerName());
                lore.add("§7Số tiền: §6" + String.format("%,d", order.getAmount()) + " VNĐ");
                lore.add("§7Hình thức: §b" + (order.getType() == OrderType.BANK ? "Ngân Hàng" : "Thẻ Cào"));
                lore.add("§7Chi tiết: §7" + order.getDetail());
                lore.add("§7Thời gian: §f" + order.getFormattedDate());
                lore.add("§7Trạng thái: " + statusTag + " §8(" + order.getRawStatus() + ")");
                lore.add("");
                if (order.isApprovable()) {
                    lore.add("§a▶ [Shift + Click] để DUYỆT ĐƠN & PHÁT THƯỞNG");
                } else if (order.getNormalizedStatus() == NormalizedStatus.PENDING) {
                    lore.add("§7Đơn chưa nhận tiền / đang chờ cổng thẻ xác nhận.");
                } else {
                    lore.add("§7Đơn này đã ở trạng thái cuối.");
                }

                inventory.setItem(slot, VanillaItemRegistry.createItem(itemMat,
                        "§e§lĐơn: §f" + order.getOrderId(),
                        lore.toArray(new String[0])));
            }
        }

        Material door = VanillaItemRegistry.resolveMaterial("OAK_DOOR", "WOODEN_DOOR", "ARROW");
        inventory.setItem(45, VanillaItemRegistry.createItem(door, "§c§l◀ Quay Lại Menu Chính",
                "§7Trở về Master Setup Hub."));

        if (currentPage > 0) {
            Material prev = VanillaItemRegistry.resolveMaterial("ARROW", "FEATHER");
            inventory.setItem(47, VanillaItemRegistry.createItem(prev,
                    "§e§l◀ Trang Trước (" + currentPage + ")",
                    "§7Quay về trang danh sách trước."));
        }

        Material paper = VanillaItemRegistry.resolveMaterial("PAPER", "MAP", "BOOK");
        inventory.setItem(49, VanillaItemRegistry.createItem(paper,
                "§e§lThông Tin Danh Sách",
                "§7Tổng số đơn: §f" + result.getTotalOrders(),
                "§7Trang hiện tại: §a" + (currentPage + 1) + " / " + Math.max(1, totalPages),
                "§7Bộ lọc: §b" + statusFilter));

        if (hasNextPage()) {
            Material next = VanillaItemRegistry.resolveMaterial("ARROW", "FEATHER");
            inventory.setItem(51, VanillaItemRegistry.createItem(next,
                    "§e§lTrang Sau (" + (currentPage + 2) + ") ▶",
                    "§7Xem các đơn ở trang kế tiếp."));
        }
    }

    public UnifiedOrder getOrderBySlot(int slot) {
        return slotToOrderMap.get(slot);
    }

    public String getStatusFilter() {
        return statusFilter;
    }

    public int getPage() {
        return currentPage;
    }

    public boolean hasNextPage() {
        return currentPage + 1 < totalPages;
    }

    public void open(Player player) {
        if (player != null) {
            player.openInventory(this.inventory);
        }
    }

    @Override
    public Inventory getInventory() {
        return this.inventory;
    }
}
