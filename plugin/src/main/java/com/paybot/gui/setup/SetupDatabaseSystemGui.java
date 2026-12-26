package com.paybot.gui.setup;

import com.paybot.PayBotPlugin;
import com.paybot.compat.SafeItemFallbackResolver;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.io.File;
import java.util.Arrays;
import java.util.List;

/**
 * 54-slot database configuration menu supporting unified reads across mysql.yml and config.yml.
 *
 * @version 2.0.0
 */
public class SetupDatabaseSystemGui implements InventoryHolder {

    public static final String TITLE = "§b§lCơ Sở Dữ Liệu & Hệ Thống";

    private final PayBotPlugin plugin;
    private final Inventory inventory;

    public SetupDatabaseSystemGui(PayBotPlugin plugin) {
        this.plugin = plugin;
        this.inventory = Bukkit.createInventory(this, 54, TITLE);
        buildLayout();
    }

    private void buildLayout() {
        ItemStack border = createBorder();
        for (int i = 0; i < 54; i++) {
            inventory.setItem(i, border);
        }

        File mysqlFile = new File(plugin.getDataFolder(), "mysql.yml");
        YamlConfiguration mysqlCfg = mysqlFile.exists() ? YamlConfiguration.loadConfiguration(mysqlFile) : null;

        String dbType = plugin.getConfig().getString("database-type", "SQLite");
        String host = readMysqlStr(mysqlCfg, "host", "mysql.host", "localhost");
        int port = readMysqlInt(mysqlCfg, "port", "mysql.port", 3306);
        String db = readMysqlStr(mysqlCfg, "database", "mysql.database", "paybot");
        String user = readMysqlStr(mysqlCfg, "username", "mysql.username",
                readMysqlStr(mysqlCfg, "user", "mysql.user", "root"));

        inventory.setItem(11, createGuiItem("redstone_block", "emerald_block", "iron_block",
                "§6§lCơ Sở Dữ Liệu: §e" + dbType,
                Arrays.asList(
                        "§7Chuyển đổi giữa SQLite (tự tạo cục bộ) và MySQL (đồng bộ nhiều server).",
                        "§7Hiện tại: §a" + dbType,
                        "",
                        "§e▶ [Click] để chuyển đổi SQLite / MySQL"
                )));

        inventory.setItem(13, createGuiItem("paper", "paper", "book",
                "§b§lMySQL Host / Địa Chỉ IP",
                Arrays.asList(
                        "§7Địa chỉ máy chủ cơ sở dữ liệu MySQL.",
                        "§7Hiện tại: §f" + host,
                        "",
                        "§e▶ [Click] để sửa MySQL Host"
                )));

        inventory.setItem(15, createGuiItem("iron_ingot", "gold_ingot", "iron_ingot",
                "§e§lMySQL Port",
                Arrays.asList(
                        "§7Cổng kết nối MySQL (Mặc định: 3306).",
                        "§7Hiện tại: §f" + port,
                        "",
                        "§e▶ [Click] để sửa MySQL Port"
                )));

        inventory.setItem(29, createGuiItem("chest", "chest", "hopper",
                "§a§lMySQL Database Name",
                Arrays.asList(
                        "§7Tên cơ sở dữ liệu (schema) trong MySQL.",
                        "§7Hiện tại: §f" + db,
                        "",
                        "§e▶ [Click] để sửa Tên Database"
                )));

        inventory.setItem(31, createGuiItem("player_head", "skull_item", "book",
                "§d§lMySQL Username",
                Arrays.asList(
                        "§7Tài khoản đăng nhập MySQL.",
                        "§7Hiện tại: §f" + user,
                        "",
                        "§e▶ [Click] để sửa Username"
                )));

        inventory.setItem(33, createGuiItem("tripwire_hook", "lever", "iron_ingot",
                "§c§lMySQL Password",
                Arrays.asList(
                        "§7Mật khẩu đăng nhập MySQL.",
                        "§7Hiện tại: §f••••••••",
                        "",
                        "§e▶ [Click] để nhập Password mới"
                )));

        inventory.setItem(35, createGuiItem("nether_star", "diamond", "gold_ingot",
                "§a§lKiểm Tra Kết Nối CSDL",
                Arrays.asList(
                        "§7Kiểm tra trực tiếp kết nối tới CSDL hiện tại.",
                        "§7Kết quả test chỉ gửi riêng tới bạn trong chat.",
                        "",
                        "§e▶ [Click] để kiểm tra kết nối ngay"
                )));

        inventory.setItem(47, createGuiItem("emerald_block", "emerald", "gold_block",
                "§a§l[Lưu & Áp Dụng Cấu Hình CSDL]",
                Arrays.asList(
                        "§7Đồng bộ toàn bộ thông số CSDL giữa config.yml và mysql.yml",
                        "§7và nạp lại cấu hình ngay lập tức.",
                        "",
                        "§e▶ [Click] để Lưu & Áp Dụng"
                )));

        inventory.setItem(49, createGuiItem("arrow", "arrow", "bedrock",
                "§c§l◀ Quay Lại Menu Chính",
                Arrays.asList("§7Trở về Master Setup Hub.")
        ));

        inventory.setItem(51, createGuiItem("barrier", "redstone_block", "bedrock",
                "§e§l[Tải Lại Cấu Hình Từ Đĩa]",
                Arrays.asList(
                        "§7Đọc lại cấu hình CSDL gốc từ ổ đĩa.",
                        "",
                        "§e▶ [Click] để tải lại"
                )));
    }

    private String readMysqlStr(YamlConfiguration mysqlCfg, String topKey, String nestedKey, String def) {
        if (mysqlCfg != null) {
            if (mysqlCfg.contains(topKey)) {
                String v = mysqlCfg.getString(topKey, "");
                if (!v.isEmpty()) return v;
            }
            if (mysqlCfg.contains(nestedKey)) {
                String v = mysqlCfg.getString(nestedKey, "");
                if (!v.isEmpty()) return v;
            }
        }
        String fromCfg = plugin.getConfig().getString(nestedKey, "");
        return !fromCfg.isEmpty() ? fromCfg : def;
    }

    private int readMysqlInt(YamlConfiguration mysqlCfg, String topKey, String nestedKey, int def) {
        if (mysqlCfg != null) {
            if (mysqlCfg.contains(topKey)) return mysqlCfg.getInt(topKey, def);
            if (mysqlCfg.contains(nestedKey)) return mysqlCfg.getInt(nestedKey, def);
        }
        return plugin.getConfig().getInt(nestedKey, def);
    }

    private ItemStack createBorder() {
        return createGuiItem("gray_stained_glass_pane", "stained_glass_pane", "glass", "§8", null);
    }

    private ItemStack createGuiItem(String p, String s, String u, String name, List<String> lore) {
        ItemStack item = SafeItemFallbackResolver.resolveItemStack(p, s, u, 1);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            if (lore != null) {
                meta.setLore(lore);
            }
            item.setItemMeta(meta);
        }
        return item;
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
