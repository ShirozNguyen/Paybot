# 💎 Paybot - Hệ Thống Nạp Tiền Dành Cho Server 💎
## ⚠️ Lưu ý: Paybot đang ở Alpha, vui lòng cân nhắc trước khi sử dụng! ⚠️

<!-- ===== BUILD WITH ===== -->
[![Java 21](https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/compact/built-with/java21_46h.png)](https://www.oracle.com/java/)
[![Gradle](https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/compact/built-with/gradle_46h.png)](https://gradle.org)
[![Maven](https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/compact/built-with/maven_46h.png)](https://maven.apache.org)
[![FastStats](https://img.shields.io/badge/FastStats-Telemetry-brightgreen?logo=chart-line)](https://faststats.dev/project/paybot)

<!-- ===== SUPPORTED PLATFORMS ===== -->
[![Paper](https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/cozy/supported/paper_vector.svg)](https://modrinth.com/plugin/paybot)
[![Purpur](https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/cozy/supported/purpur_vector.svg)](https://modrinth.com/plugin/paybot)
[![Quilt](https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/cozy/supported/quilt_vector.svg)](https://modrinth.com/project/paybotmod)
<!-- ===== SUPPORTED PLATFORMS ===== -->
[![Fabric](https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/cozy/supported/fabric_vector.svg)](https://modrinth.com/project/paybotmod)
[![Forge](https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/cozy/supported/forge_vector.svg)](https://modrinth.com/project/paybotmod)
[![NeoForge](https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/cozy/supported/neoforge_vector.svg)](https://modrinth.com/project/paybotmod)

**[💬 Discord Hỗ Trợ & Hướng Dẫn Cài Đặt](https://discord.gg/QdE5uNYqrV)** · **[🧩 Architectury API (Cho Mod)](https://modrinth.com/mod/architectury-api)** · **[🧵 Fabric API](https://modrinth.com/mod/fabric-api)** · **[☕ SpigotMC](https://www.spigotmc.org/resources/paybot.134369)** · **[🌐 Hangar](https://hangar.papermc.io/TheRealShiroz/PayBot)** · **[📊 FastStats](https://faststats.dev/project/paybot)**
---

## 📖 Giới Thiệu (Overview)

**Paybot** là hệ thống nạp tiền & donate tự động **100% phía máy chủ (Server-Side)** cho Minecraft qua **Ngân Hàng VietQR ([SePay](https://my.sepay.vn/register?gcid=vrewlwez))** và **Thẻ Cào 9 nhà mạng** (hỗ trợ cả danh sách gợi ý lẫn **website gạch thẻ tùy chỉnh**).

Phiên bản **v8.0.0** hỗ trợ rộng từ **MC 1.13 → 26.2** (Paper / Purpur / Folia) và **MC 1.16.2 → 26.2** (Fabric / Quilt / Forge / NeoForge) với **Architectury API** (kèm chế độ tự chạy độc lập cho các phiên bản chưa có Architectury).

---

## 📦 Yêu Cầu Cài Đặt & Link Tải Phụ Thuộc

| Nền Tảng Server | Phiên Bản MC | File Tải | Phụ Thuộc Cần Cài Thêm | Java |
| :--- | :--- | :--- | :--- | :--- |
| **Paper / Purpur / Folia** | `1.13 → 26.2` | `Paybot-Plugin-8.0.0.jar` (`plugins/`) | **Không cần** *(tùy chọn [PlaceholderAPI](https://modrinth.com/plugin/placeholderapi))* | Java 21 *(26.x: Java 25)* |
| **Fabric / Quilt** | `1.16.5 → 26.2` | `Paybot-Mod-Fabric-<MC>-8.0.0.jar` (`mods/`) | **[Architectury API](https://modrinth.com/mod/architectury-api)** + **[Fabric API](https://modrinth.com/mod/fabric-api)** | Java 21 *(26.x: Java 25)* |
| **Forge / NeoForge** | `1.16.2 → 26.2` | `Paybot-Mod-<Loader>-<MC>-8.0.0.jar` (`mods/`) | **[Architectury API](https://modrinth.com/mod/architectury-api)** | Java 21 *(26.x: Java 25)* |

> ℹ️ **Chế độ độc lập (Native Fallback):** 7 phiên bản lẻ chưa có Architectury API (`Fabric 1.20.3`, `NeoForge 1.20.3`, `Forge 1.16.2`, `1.16.3`, `1.16.4`, `26.1`, `26.2`) sẽ **tự động chạy bình thường mà không cần Architectury API**.

---

## 🌟 Tính Năng Nổi Bật

* 🛡️ **100% Server-Side:** Người chơi dùng Minecraft gốc hoặc bất kỳ launcher nào vào nạp ngay, **không cần cài mod hay resource pack**.
* 🔒 **Chống Dupe & Bảo Vệ Menu:** Khóa chặt kéo rê chuột, Shift+Click, chuột giữa, phím số Hotbar (`1–9`, `F`) và phím vứt (`Q`).
* 🗺️ **Bản Đồ VietQR 128×128 Khóa Địa Hình:** Quét nhanh ngay trên tay kèm link ảnh dự phòng trong chat, không bị địa hình ghi đè.
* ⚡ **Không Cần Mở Port / Ngrok / Callback URL:** Tự động kiểm tra giao dịch SePay và trạng thái thẻ cào trực tiếp; hỗ trợ cả **website gạch thẻ tùy chỉnh (Custom URL)**.
* 🎛️ **Cài Đặt Trực Quan 100% Trong Game (`/paybot`):** Quản lý SePay, Thẻ cào, Lệnh thưởng (tách riêng Bank & Thẻ), Mốc nạp Cá Nhân/Server + hẹn giờ Reset, SQLite/MySQL, Tùy biến màu Hex/Gradient Player GUI, Lịch sử đơn nạp & Giả lập nạp thử 9 mệnh giá.
* 🤖 **Bot Discord Đồng Bộ (Tùy Chọn):** Thông báo giao dịch, lấy Guild ID nhanh bằng `/id`, tích hợp khiên chống Raid / Anti-Nuke / Anti-Spam (`/security`).
* 🚀 **Tương Thích Folia & Đa Luồng:** Vận hành nhẹ nhàng, không tụt TPS.

---

## ⚙️ Cài Đặt Nhanh (3 Bước)

1. Bỏ file JAR vào `plugins/` (hoặc `mods/` + cài **[Architectury API](https://modrinth.com/mod/architectury-api)**) → khởi động server.
2. Vào game bằng tài khoản OP / quyền `naptien.admin` → gõ **`/paybot`** để mở bảng cài đặt tổng hợp.
3. Nhập **API Token SePay** ([tạo tại đây](https://my.sepay.vn/companyapi)) hoặc **Partner ID / Key** cổng thẻ → bấm **Kiểm Tra Kết Nối** → cài lệnh thưởng & thử bằng **Giả Lập Nạp Thử**!

> ⚠️ **Lưu ý Callback URL cho web gạch thẻ:** Paybot tự dò trạng thái thẻ nên **KHÔNG cần điền Callback URL**. Nếu website bắt buộc điền mới cho lưu, bạn có thể nhập mẫu: `https://modrinth.com/plugin/paybot/callback`.

---

## 🎮 Lệnh & Quyền Hạn (Commands & Permissions)

### 👤 Dành Cho Người Chơi (`naptien.use` — Mặc định bật)
| Lệnh | Mô tả |
| :--- | :--- |
| `/napbank` | Mở menu nạp tiền ngân hàng VietQR (9 mệnh giá `10k → 1 triệu`) |
| `/napthe` | Mở menu nạp thẻ cào 9 nhà mạng (`Viettel`, `Vinaphone`, `Mobifone`, `Vietnamobile`, `Zing`, `Gate`, `Garena`, `Vcoin`, `Appota`) |
| `/ok` | Xác nhận gửi thẻ cào sau khi nhập Mã thẻ & Serial |
| `/rewardclaim [confirm]` | Nhận phần thưởng đang chờ nếu nạp lúc đang offline |

### 🛡️ Dành Cho Quản Trị Viên (`naptien.admin` — Mặc định OP)
| Lệnh | Mô tả |
| :--- | :--- |
| `/paybot` *(hoặc `/paybot setup`)* | Mở **Master Setup Hub (54 ô)** quản lý toàn bộ tính năng bằng chuột |
| `/paybot reload` | Nạp lại ngay `config.yml`, `mysql.yml`, `milestones.yml` |
| `/paybotleaderboard` | **[ADMIN ONLY]** Xem thống kê nạp & Top 10 trong game *(không cần PlaceholderAPI)* |

---

## 🎁 Biến Thay Thế Trong Lệnh Thưởng (Supported Placeholders)

Khi cấu hình lệnh thưởng (Reward Commands) cho từng mệnh giá nạp (Bank / Thẻ Cào) hoặc Mốc Nạp (Milestones), Paybot hỗ trợ đầy đủ các biến thay thế trên **TẤT CẢ** các nền tảng (Paper, Purpur, Folia, Fabric, Quilt, Forge, NeoForge):

| Biến Thay Thế | Ý Nghĩa / Ví Dụ Thay Thế | Phạm Vi |
| :--- | :--- | :--- |
| `%player_name%`, `%player%`, `[playername]` | Tên người chơi nạp tiền — VD: `TheRealShiroz` | ✅ Lệnh thưởng & Mốc nạp |
| `{player}`, `{playername}`, `[player]` | Tên người chơi nạp tiền (Chuẩn Bot / Alias) | ✅ Lệnh thưởng nạp |
| `%amount%`, `[amount]` | Số lượng / Mệnh giá nạp — VD: `100000` | ✅ Lệnh thưởng & Mốc nạp |
| `{amount}` | Số lượng / Mệnh giá nạp (Chuẩn Bot Discord) | ✅ Lệnh thưởng nạp |
| `[milestone]`, `%milestone%` | Giá trị mốc nạp vừa đạt | ✅ Mốc nạp (`milestones.yml`) |
| `[player_total]`, `%player_total%` | Tổng tiền nạp tích lũy của người chơi | ✅ Mốc nạp (`milestones.yml`) |
| `[server_total]`, `%server_total%` | Tổng tiền nạp tích lũy toàn server | ✅ Mốc nạp (`milestones.yml`) |

> **Ví dụ cấu hình lệnh:**
> `points give %player_name% 100`
> `eco give {player} [amount]`
> `say Cảm ơn %player% đã nạp %amount% VNĐ!`
> *(Hỗ trợ nối nhiều lệnh trên 1 dòng cách nhau bằng dấu `;` hoặc `;;`)*

---

## 🧩 PlaceholderAPI Hỗ Trợ

> *Hỗ trợ hiển thị trên Scoreboard, TAB, Chat, Hologram (Yêu cầu cài [PlaceholderAPI](https://modrinth.com/plugin/placeholderapi) trên server Paper / Purpur / Folia).*

| Placeholder | Mô Tả / Kết Quả Hiển Thị |
| :--- | :--- |
| `%paybot_player_topup%` | Tổng tiền đã nạp của người chơi (định dạng dấu chấm · thêm `_raw` lấy số nguyên) |
| `%paybot_player_bank%` | Tổng tiền nạp Ngân hàng của người chơi (thêm `_raw` lấy số nguyên) |
| `%paybot_player_card%` | Tổng tiền nạp Thẻ cào của người chơi (thêm `_raw` lấy số nguyên) |
| `%paybot_total_topup%` | Tổng doanh thu toàn server — Bank + Card (thêm `_raw` lấy số nguyên) |
| `%paybot_total_bank%` | Tổng nạp Ngân hàng toàn server (thêm `_raw` lấy số nguyên) |
| `%paybot_total_card%` | Tổng nạp Thẻ cào toàn server (thêm `_raw` lấy số nguyên) |
| `%paybot_total_players%` | Tổng số người chơi đã từng nạp tiền trên server |
| `%paybot_top1_name%` .. `%paybot_top10_name%` | Tên người chơi Top 1 đến Top 10 nạp nhiều nhất *(trả `-` nếu chưa có)* |
| `%paybot_top1_amount%` .. `%paybot_top10_amount%` | Số tiền nạp tương ứng của Top 1 đến Top 10 *(trả `0` nếu chưa có)* |
| `%paybot_db_status%` | Trạng thái kết nối Cơ sở dữ liệu (`SQLite` hoặc `MySQL`) |

---

## ⚖️ Miễn Trừ Pháp Lý & Thỏa Thuận Người Dùng

### 🇻🇳 Tiếng Việt
* **Miễn trừ trách nhiệm bên thứ ba:** Paybot chỉ là công cụ trung gian kỹ thuật kết nối API theo cấu hình của quản trị viên. Paybot và tác giả **KHÔNG sở hữu, KHÔNG vận hành, KHÔNG liên kết và KHÔNG chịu trách nhiệm pháp lý** về uy tín, chiết khấu, giữ tiền hay mọi tranh chấp phát sinh từ bất kỳ website gạch thẻ / ngân hàng bên thứ ba nào (bao gồm cả web gợi ý sẵn lẫn website tùy chỉnh do bạn tự nhập).
* **Quyền & Cấm:** Được phép quay video/chia sẻ kèm nguồn chính thức; **nghiêm cấm** bán lại, phân phối lại hoặc re-upload trái phép.
* **Cam kết:** Không backdoor, không phá hoại server, tuyệt đối không tráo đổi mã QR hay thông tin nhận tiền của chủ server.

*Cập nhật lần cuối: 26/12/2026.*

### 🇬🇧 English Summary
* **Third-Party Disclaimer:** Paybot is strictly a technical bridge configured by the server administrator. Paybot and its author have **zero affiliation, ownership, or legal liability** for any third-party card gateway or payment provider (built-in or custom URL).
* **Usage & Commitment:** Sharing with official attribution is permitted; reselling or unauthorized re-uploading is strictly prohibited. Zero backdoors and zero payment hijacking.

*Last updated: December 26, 2026.*

---

## 📡 Công Khai Dữ Liệu & FastStats Telemetry

* **Cổng thanh toán bên thứ ba:** Paybot chỉ gửi dữ liệu tới [SePay](https://sepay.vn/), website gạch thẻ bạn tự chọn, hoặc Bot Discord riêng **sau khi admin chủ động cấu hình**.
* **Thống kê ẩn danh FastStats:** Chỉ ghi nhận thông số môi trường kỹ thuật (phiên bản MC, loại loader, Java, OS) — **tuyệt đối không thu thập** IP, tài khoản hay dữ liệu giao dịch.
  * *Tắt FastStats:* Paper/Folia đặt `telemetry.enabled: false` trong `plugins/PayBot/config.yml` (hoặc `plugins/faststats/config.properties`); Fabric/Forge/NeoForge đặt `enabled=false` trong `config/faststats/config.properties`.

---

## 🇺🇸 Paybot — English Quick Overview

* **100% Server-Side Multi-Loader:** Supports **Paper, Purpur, Folia (`1.13–26.2`)** and **Fabric, Quilt, Forge, NeoForge (`1.16.2–26.2`)**. Vanilla clients need zero mods.
* **Required Dependencies for Mod Loaders:** Install **[Architectury API](https://modrinth.com/mod/architectury-api)** (+ **[Fabric API](https://modrinth.com/mod/fabric-api)** on Fabric/Quilt). *(Native fallback runs automatically on `Fabric 1.20.3`, `NeoForge 1.20.3`, `Forge 1.16.2–1.16.4`, and `Forge 26.1–26.2`.)*
* **In-Game Setup Hub (`/paybot`):** Configure SePay VietQR, Scratch Card gateways (including custom URLs — no callback URL needed), Reward Commands, Personal/Global Milestones with Scheduled Reset, SQLite/MySQL, Hex/Gradient GUI customizer, Transaction Manager & 9-tier Simulation Test.
* **Commands:** Players (`naptien.use`): `/napbank`, `/napthe`, `/ok`, `/rewardclaim` · Admins (`naptien.admin`): `/paybot [setup|reload]`, `/paybotleaderboard`.

---

## 🔗 Liên Kết Chính Chủ / Official Links

* **Tác giả / Author:** `TheRealShiroz`
* **Discord Hỗ Trợ & Hướng Dẫn:** [https://discord.gg/QdE5uNYqrV](https://discord.gg/QdE5uNYqrV)
* **Modrinth (Plugin & Mod):** [https://modrinth.com/plugin/paybot](https://modrinth.com/plugin/paybot)
* **Architectury API (Mod Dependency):** [https://modrinth.com/mod/architectury-api](https://modrinth.com/mod/architectury-api)
* **Fabric API (Fabric/Quilt Dependency):** [https://modrinth.com/mod/fabric-api](https://modrinth.com/mod/fabric-api)
* **SpigotMC:** [https://www.spigotmc.org/resources/paybot.134369](https://www.spigotmc.org/resources/paybot.134369)
* **Hangar:** [https://hangar.papermc.io/TheRealShiroz/PayBot](https://hangar.papermc.io/TheRealShiroz/PayBot)
* **Direct Contact:** [https://guns.lol/TheRealShiroz](https://guns.lol/TheRealShiroz)
