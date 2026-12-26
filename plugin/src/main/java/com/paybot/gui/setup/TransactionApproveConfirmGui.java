package com.paybot.gui.setup;

import com.paybot.PayBotPlugin;
import com.paybot.gui.setup.TransactionQueryService.OrderType;
import com.paybot.gui.setup.TransactionQueryService.UnifiedOrder;
import com.paybot.managers.LocalOrderManager;
import com.paybot.managers.RewardDispatcher;
import com.paybot.milestone.MilestoneManager;
import com.paybot.utils.SchedulerUtils;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 27-slot confirmation dialog for manual order approval with idempotency protection
 * and reward-command configuration guards.
 *
 * @version 2.0.0
 */
public class TransactionApproveConfirmGui implements InventoryHolder {

    public static final String TITLE = "§e§lXác Nhận Duyệt Đơn Nạp";

    private final PayBotPlugin plugin;
    private final Inventory inventory;
    private final UnifiedOrder order;
    private final String returnFilter;
    private final int returnPage;
    private final AtomicBoolean processingGuard = new AtomicBoolean(false);

    public TransactionApproveConfirmGui(PayBotPlugin plugin, UnifiedOrder order, String returnFilter, int returnPage) {
        this.plugin = plugin;
        this.order = order;
        this.returnFilter = returnFilter != null ? returnFilter : "ALL";
        this.returnPage = Math.max(0, returnPage);
        this.inventory = Bukkit.createInventory(this, 27, TITLE);
        buildLayout();
    }

    private void buildLayout() {
        ItemStack border = VanillaItemRegistry.createBorderPane();
        for (int i = 0; i < 27; i++) {
            inventory.setItem(i, border);
        }

        Material emerald = VanillaItemRegistry.resolveMaterial("EMERALD_BLOCK", "EMERALD");
        inventory.setItem(11, VanillaItemRegistry.createItem(emerald,
                "§a§l✔ XÁC NHẬN DUYỆT ĐƠN NÀY",
                "§7Thực hiện trao thưởng ngay cho người chơi:",
                "§f• Người chơi: §a" + order.getPlayerName(),
                "§f• Số tiền: §e" + String.format("%,d", order.getAmount()) + " VNĐ",
                "§f• Hình thức: §b" + order.getType(),
                "",
                "§a▶ [Click] để DUYỆT NGAY & GIAO THƯỞNG"));

        Material book = VanillaItemRegistry.resolveMaterial("BOOK", "PAPER");
        inventory.setItem(13, VanillaItemRegistry.createItem(book,
                "§e§lThông Tin Đơn Nạp: §f" + order.getOrderId(),
                "§7Người nạp: §a" + order.getPlayerName(),
                "§7Mệnh giá: §6" + String.format("%,d", order.getAmount()) + " VNĐ",
                "§7Hình thức: §b" + (order.getType() == OrderType.BANK ? "Ngân Hàng (Bank)" : "Thẻ Cào (Card)"),
                "§7Chi tiết: §7" + order.getDetail(),
                "§7Thời gian: §f" + order.getFormattedDate(),
                "§7Trạng thái hiện tại: §e" + order.getRawStatus()));

        Material redstone = VanillaItemRegistry.resolveMaterial("REDSTONE_BLOCK", "REDSTONE");
        inventory.setItem(15, VanillaItemRegistry.createItem(redstone,
                "§c§l✖ HỦY BỎ / QUAY LẠI",
                "§7Không duyệt đơn này và quay lại danh sách.",
                "",
                "§c▶ [Click] để quay lại"));
    }

    public void executeApproval(Player admin) {
        if (order == null || plugin == null || admin == null) {
            return;
        }
        if (!processingGuard.compareAndSet(false, true)) {
            return;
        }

        try {
            if (!order.isApprovable()) {
                admin.sendMessage("§c[Paybot] ✗ Đơn này chưa ở trạng thái hợp lệ để duyệt (" + order.getRawStatus() + ").");
                reopenList(admin);
                return;
            }

            String typeStr = (order.getType() == OrderType.BANK) ? "bank" : "card";
            List<String> rawCmds = RewardDispatcher.resolveRewardCmds(plugin, order.getAmount(), typeStr);
            if (rawCmds == null || rawCmds.isEmpty()) {
                admin.sendMessage("§c[Paybot] ✗ Chưa cấu hình lệnh thưởng cho mệnh giá "
                        + String.format("%,d", order.getAmount()) + " VNĐ (" + typeStr + "). Vào /paybot → Lệnh Thưởng để cài trước!");
                reopenList(admin);
                return;
            }

            LocalOrderManager lom = plugin.getLocalOrderManager();
            boolean claimed = (order.getType() == OrderType.BANK)
                    ? lom.claimBankOrderForReward(order.getOrderId())
                    : lom.claimCardOrderForReward(order.getOrderId());
            if (!claimed) {
                admin.sendMessage("§e[Paybot] ⚠ Đơn " + order.getOrderId() + " đã được duyệt hoặc đang xử lý trước đó.");
                reopenList(admin);
                return;
            }

            String rewardAmt = RewardDispatcher.computeRewardAmt(plugin, order.getAmount(), typeStr);
            boolean deliveredNow = RewardDispatcher.dispatchOrQueue(
                    plugin,
                    UUID.randomUUID().toString(),
                    order.getPlayerName(),
                    rawCmds,
                    rewardAmt,
                    String.valueOf(order.getAmount()),
                    typeStr,
                    order.getOrderId(),
                    ""
            );

            if (order.getType() == OrderType.BANK) {
                lom.updateBankStatus(order.getOrderId(), LocalOrderManager.BANK_APPROVED);
            } else {
                lom.updateCardStatus(order.getOrderId(), LocalOrderManager.CARD_APPROVED, "Admin approved manually");
            }

            if (MilestoneManager.getInstance() != null) {
                MilestoneManager.getInstance().onPaymentApproved(order.getPlayerName(), order.getAmount());
            }

            admin.sendMessage("§a[Paybot] §f✓ Đã duyệt thành công đơn §e" + order.getOrderId()
                    + " §fcho §a" + order.getPlayerName() + " §7(§e"
                    + String.format("%,d", order.getAmount()) + " VNĐ§7).");

            if (deliveredNow) {
                admin.sendMessage("§a[Paybot] §f✓ Người chơi đang online — phần thưởng đã được trao ngay!");
            } else {
                admin.sendMessage("§e[Paybot] §fNgười chơi đang offline — phần thưởng đã lưu hàng chờ tự nhận khi vào lại.");
            }

            plugin.getLogger().info("[Paybot] Admin " + admin.getName() + " manually approved order "
                    + order.getOrderId() + " (" + order.getPlayerName() + ", " + order.getAmount() + " VND).");

        } catch (Throwable t) {
            admin.sendMessage("§c[Paybot] ✗ Lỗi khi duyệt đơn: " + t.getMessage());
            plugin.getLogger().warning("[Paybot] Error approving order " + order.getOrderId() + ": " + t.getMessage());
        }

        reopenList(admin);
    }

    private void reopenList(Player admin) {
        SchedulerUtils.runForPlayer(plugin, admin,
                () -> new SetupTransactionManagerGui(plugin, returnFilter, returnPage).open(admin));
    }

    public UnifiedOrder getOrder() { return order; }
    public String getReturnFilter() { return returnFilter; }
    public int getReturnPage() { return returnPage; }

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
