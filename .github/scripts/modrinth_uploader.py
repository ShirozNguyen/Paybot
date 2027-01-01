#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Paybot Official Modrinth API v2 Uploader.
Supports Paper/Purpur/Folia Plugin and Fabric/Quilt/Forge/NeoForge Mods with
automatic Fabric API and Architectury API dependency resolution.
Version: 8.0.2
"""

import json
import os
import re
import sys
import time
from pathlib import Path
import requests

try:
    sys.stdout.reconfigure(encoding="utf-8", errors="replace", line_buffering=True)
    sys.stderr.reconfigure(encoding="utf-8", errors="replace", line_buffering=True)
except Exception:
    pass


class ModrinthConfigLoader:
    """Loads Modrinth API configuration from environment variables and optional local config."""

    def __init__(self, config_path="modrinth.json"):
        self.config_path = config_path

    def load_config(self):
        config = {
            "token": os.environ.get("MODRINTH_TOKEN", "").strip(),
            "project_id": "mLgal5cH",
            "slug": "paybot",
            "version_type": os.environ.get("MODRINTH_VERSION_TYPE", "release").strip(),
            "api_url": "https://api.modrinth.com/v2",
        }
        cfg_file = Path(self.config_path)
        if cfg_file.exists():
            try:
                data = json.loads(cfg_file.read_text(encoding="utf-8"))
                for k in ["token", "version_type", "project_id", "slug"]:
                    if k in data and data[k]:
                        config[k] = str(data[k]).strip()
            except Exception as e:
                print(f"[WARN] Could not read {self.config_path}: {e}", flush=True)
        return config


class ModrinthDependencyVersionResolver:
    """Queries Modrinth API for exact dependency version IDs by project, loader, and MC version."""

    def __init__(self, session=None):
        self.cache = {}
        self.session = session or requests.Session()
        self.session.headers.update({"User-Agent": "Paybot-Modrinth-Uploader/8.0.2"})

    def get_exact_version_id(self, project_id: str, loader: str, mc_version: str):
        cache_key = (project_id, loader, mc_version)
        if cache_key in self.cache:
            return self.cache[cache_key]

        url = f"https://api.modrinth.com/v2/project/{project_id}/version"
        params = {
            "game_versions": json.dumps([mc_version]),
            "loaders": json.dumps([loader]),
        }
        try:
            resp = self.session.get(url, params=params, timeout=30)
            if resp.status_code == 200:
                versions = resp.json()
                if versions:
                    stable = [v for v in versions if v.get("version_type") == "release"]
                    chosen = stable[0] if stable else versions[0]
                    v_id = chosen["id"]
                    self.cache[cache_key] = v_id
                    return v_id
        except Exception as e:
            print(f"    [DepResolver] Lookup failed ({project_id}, {loader}, {mc_version}): {e}", flush=True)
        self.cache[cache_key] = None
        return None


class LoaderDependencyResolver:
    """Builds required/optional Modrinth dependencies for Fabric API and Architectury API."""

    FABRIC_API_ID = "P7dR8mSH"
    ARCHITECTURY_API_ID = "lhGA9TYQ"
    NATIVE_FALLBACK_TARGETS = set()

    def __init__(self, version_resolver: ModrinthDependencyVersionResolver):
        self.version_resolver = version_resolver

    def resolve_dependencies(self, loader: str, mc_version: str) -> list:
        if loader == "paper":
            return []

        deps = []
        if loader == "fabric":
            fab_vid = self.version_resolver.get_exact_version_id(self.FABRIC_API_ID, "fabric", mc_version)
            fab_dep = {"project_id": self.FABRIC_API_ID, "dependency_type": "required"}
            if fab_vid:
                fab_dep["version_id"] = fab_vid
            deps.append(fab_dep)

        if (loader, mc_version) not in self.NATIVE_FALLBACK_TARGETS:
            arch_vid = self.version_resolver.get_exact_version_id(self.ARCHITECTURY_API_ID, loader, mc_version)
            if arch_vid:
                deps.append({
                    "project_id": self.ARCHITECTURY_API_ID,
                    "version_id": arch_vid,
                    "dependency_type": "optional",
                })
        return deps


class PaperSupportedVersionsProvider:
    """Provides supported Minecraft versions for the universal Paper/Purpur/Folia plugin."""

    SUPPORTED_GAME_VERSIONS = [
        "1.13", "1.13.1", "1.13.2",
        "1.14", "1.14.1", "1.14.2", "1.14.3", "1.14.4",
        "1.15", "1.15.1", "1.15.2",
        "1.16", "1.16.1", "1.16.2", "1.16.3", "1.16.4", "1.16.5",
        "1.17", "1.17.1",
        "1.18", "1.18.1", "1.18.2",
        "1.19", "1.19.1", "1.19.2", "1.19.3", "1.19.4",
        "1.20", "1.20.1", "1.20.2", "1.20.3", "1.20.4", "1.20.5", "1.20.6",
        "1.21", "1.21.1", "1.21.2", "1.21.3", "1.21.4", "1.21.5",
        "1.21.6", "1.21.7", "1.21.8", "1.21.9", "1.21.10", "1.21.11",
        "26.1", "26.1.1", "26.1.2", "26.2", "26.3", "26.4", "26.4.1",
    ]

    @classmethod
    def get_game_versions(cls) -> list:
        return list(cls.SUPPORTED_GAME_VERSIONS)


class JarMetadataExtractor:
    """Extracts loader, game versions, mod version, and display name from production JAR filenames."""

    @staticmethod
    def extract_info(file_path):
        filename = Path(file_path).name
        if filename.startswith("paybot-core-"):
            return None

        if "Paper" in filename or "Plugin" in filename:
            ver_match = re.search(r"(\d+\.\d+\.\d+)", filename)
            version = ver_match.group(1) if ver_match else "8.0.2"
            return {
                "loader": "paper",
                "loaders": ["paper", "purpur", "folia"],
                "mc_version": "1.20.4",
                "game_versions": PaperSupportedVersionsProvider.get_game_versions(),
                "mod_version": version,
                "display_name": f"Paybot {version} (Paper / Purpur / Folia)",
            }

        m = re.match(r"Pay[Bb]ot-Mod-([A-Za-z]+)-([\d\.]+)-([\d\.]+)\.jar", filename)
        if m:
            raw_loader, mc_ver, mod_ver = m.groups()
            loader = raw_loader.lower()
            loaders = [loader]
            if loader == "fabric":
                loaders.append("quilt")
            return {
                "loader": loader,
                "loaders": loaders,
                "mc_version": mc_ver,
                "game_versions": [mc_ver],
                "mod_version": mod_ver,
                "display_name": f"Paybot {mod_ver} [{raw_loader}] {mc_ver}",
            }
        return None


class PublicChangelogProvider:
    """Provides friendly, jargon-free public release notes formatted for players and server owners."""

    @staticmethod
    def get_changelog(version="8.0.2"):
        local_candidates = [
            Path(f"docs/logs/MODRINTH_CHANGELOG_{version}.md"),
            Path(f"MODRINTH_CHANGELOG_{version}.md"),
        ]
        for p in local_candidates:
            if p.exists():
                return p.read_text(encoding="utf-8")

        return (
            f"# ✨ Paybot {version} — Mã QR Đẹp Hơn, Rõ Nét Hơn & An Toàn Hơn ✨\n\n"
            f"Chào mọi người! Bản cập nhật **Paybot {version}** mang đến hình ảnh mã QR chuyển khoản đẹp mắt như trên ứng dụng ngân hàng, luôn tải mượt mà và bảo vệ menu nạp tiền chắc chắn hơn.\n\n"
            "### 🌟 Có Gì Mới Trong Bản Này?\n"
            "- **🎨 Mã QR có màu sắc đẹp mắt như ảnh thật:** Đã hiển thị logo trái tim đỏ đặc trưng của **VietQR** cùng bố cục gọn gàng đúng theo kiểu mẫu bạn đang chọn trong phần cài đặt.\n"
            "- **✂️ Cắt gọn viền trắng, nhìn cực rõ trên bản đồ:** Tự động bỏ hết phần viền trắng thừa xung quanh để mã QR phóng to vừa vặn khung bản đồ — đưa điện thoại lên quét ăn ngay trong 1 giây!\n"
            "- **🌈 Lên màu rực rỡ trên cả bản Mod:** Hỗ trợ đầy đủ bảng màu bản đồ Minecraft trên Fabric/Quilt, Forge và NeoForge thay vì chỉ đen trắng như trước.\n"
            "- **🔄 Luôn tạo được mã QR nhờ nhiều nguồn dự phòng:** Nếu một bên tạo ảnh bị chậm hoặc lỗi, hệ thống sẽ tự chuyển sang **5 nguồn tạo ảnh dự phòng** khác (và vẫn vẽ được ngay cả khi mất mạng) để người chơi không bao giờ bị chờ hay lỗi.\n"
            "- **🛡️ Bảo vệ menu nạp tiền chặt hơn:** Chặn triệt để mọi thao tác kéo nhầm hoặc bấm nhanh làm rơi/lôi vật phẩm trang trí ra khỏi bảng menu.\n\n"
            "💬 Gặp khó khăn khi cài đặt? Ghé Discord **Paybot** để được hỗ trợ ngay nhé!"
        )


class ModrinthApiClient:
    """Communicates with Modrinth Labrinth API v2 using disk-streamed multipart uploads."""

    def __init__(self, token, api_url="https://api.modrinth.com/v2"):
        self.token = token
        self.api_url = api_url
        self.session = requests.Session()
        self.session.headers.update({
            "Authorization": self.token,
            "User-Agent": "ShirozNguyen/Paybot/8.0.2 (https://github.com/ShirozNguyen/PayBot)",
        })

    def get_project_files(self, project_id):
        url = f"{self.api_url}/project/{project_id}/version"
        files = set()
        try:
            resp = self.session.get(url, timeout=60)
            if resp.status_code == 200:
                for v in resp.json():
                    for f in v.get("files", []):
                        fn = f.get("filename")
                        if fn:
                            files.add(fn)
        except Exception as e:
            print(f"[WARN] Failed fetching existing versions: {e}", flush=True)
        return files

    def create_version(self, metadata, jar_path):
        url = f"{self.api_url}/version"
        filename = Path(jar_path).name
        for attempt in range(1, 4):
            try:
                with open(jar_path, "rb") as f:
                    files = {
                        "data": (None, json.dumps(metadata, ensure_ascii=False), "application/json"),
                        "file": (filename, f, "application/java-archive"),
                    }
                    resp = self.session.post(url, files=files, timeout=300)
                if resp.status_code in (200, 201):
                    return resp.json()
                if resp.status_code == 429:
                    wait_sec = int(resp.headers.get("Retry-After", 10))
                    print(f"    [WARN] Rate limited (429), sleeping {wait_sec}s...", flush=True)
                    time.sleep(wait_sec)
                    continue
                if resp.status_code in (400, 401, 403):
                    raise RuntimeError(f"HTTP {resp.status_code}: {resp.text}")
                resp.raise_for_status()
            except requests.RequestException as e:
                if attempt == 3:
                    raise RuntimeError(f"Network error after 3 retries: {e}")
                time.sleep(3)


    def update_project_body(self, project_id, body_markdown):
        url = f"{self.api_url}/project/{project_id}"
        resp = self.session.patch(url, json={"body": body_markdown}, timeout=60)
        if resp.status_code not in (200, 204):
            raise RuntimeError(f"PATCH /project/{project_id} failed (HTTP {resp.status_code}): {resp.text[:300]}")
        return resp.status_code


class ModrinthDescriptionSyncer:
    """Provides a clean, friendly, jargon-free Modrinth project description without modifying README.md."""

    @staticmethod
    def build_modrinth_body(readme_path="README.md"):
        return (
            "# 💳 Paybot — Nạp Thẻ & Chuyển Khoản Tự Động Cho Máy Chủ Minecraft\n\n"
            "> **Nhanh gọn • Tự động • Dễ cài đặt • Quét mã QR cực nhạy ngay trong game!**\n\n"
            "---\n\n"
            "### ✨ Paybot giúp máy chủ của bạn làm được gì?\n"
            "- **📱 Quét mã QR ngân hàng ngay trong game:** Người chơi chỉ cần gõ lệnh, nhận ngay **bản đồ mã QR có màu sắc sắc nét** (logo VietQR đỏ nổi bật, cắt gọn viền trắng vừa khung bản đồ) để quét trực tiếp trên điện thoại.\n"
            "- **⚡ Cộng quà tự động 24/7:** Hỗ trợ cả **chuyển khoản ngân hàng** lẫn **thẻ cào điện thoại** — giao dịch xong hệ thống tự động trao thưởng ngay lập tức, kể cả khi người chơi đang tạm thoát game.\n"
            "- **🔄 Không bao giờ lo lỗi tạo mã:** Tự động kết nối nguồn ảnh **VietQR** đẹp nhất và sẵn sàng chuyển sang **5 nguồn dự phòng** nếu mạng chậm hoặc bảo trì.\n"
            "- **🎁 Mốc nạp & Quà tặng hấp dẫn:** Dễ dàng cài đặt mốc thưởng cá nhân và mốc thưởng chung cho toàn máy chủ để giữ chân người chơi.\n"
            "- **🛠️ Bảng điều khiển trực quan:** Chỉnh mọi cài đặt ngay trong game bằng bảng menu gọn gàng, bấm là lưu, không cần mở nhiều tệp rắc rối.\n"
            "- **🛡️ Bảo vệ an toàn tuyệt đối:** Khóa chặt toàn bộ bảng menu không cho kéo rơi vật phẩm, bảo vệ lịch sử giao dịch và thông tin tài khoản của máy chủ.\n\n"
            "### 🎮 Hỗ Trợ Đầy Đủ Phiên Bản & Nền Tảng\n"
            "- **Plugin máy chủ:** Paper, Purpur, Folia (từ **1.13** đến **26.4.1**)\n"
            "- **Mod máy chủ:** Fabric, Quilt, Forge, NeoForge (từ **1.16.5** đến **26.4.1**)\n\n"
            "### 🚀 Bắt Đầu Siêu Đơn Giản\n"
            "1. Tải đúng bản tương thích với phiên bản Minecraft và nền tảng máy chủ của bạn ở mục **Versions**.\n"
            "2. Bỏ vào thư mục `plugins` (nếu dùng Plugin) hoặc `mods` (nếu dùng Mod) rồi khởi động lại máy chủ.\n"
            "3. Dùng bảng cài đặt `/paybot` ngay trong game để điền thông tin nhận tiền và phần thưởng.\n\n"
            "---\n\n"
            "💬 **Cần hỗ trợ hoặc góp ý?** Tham gia cộng đồng **Paybot** trên Discord để được đội ngũ giải đáp nhanh nhất!\n"
        )

    def run(self, dry_run=False):
        cfg = ModrinthConfigLoader().load_config()
        body = self.build_modrinth_body("README.md")
        print(f"[*] Prepared Modrinth description from README.md ({len(body)} chars, {len(body.splitlines())} lines)", flush=True)
        if dry_run:
            print("[DRY-RUN] Skipped PATCH /v2/project/" + cfg["project_id"], flush=True)
            return
        if not cfg["token"]:
            print("[ERROR] MODRINTH_TOKEN is not set.", flush=True)
            sys.exit(1)
        status = ModrinthApiClient(cfg["token"]).update_project_body(cfg["project_id"], body)
        print(f"[OK] Updated Modrinth project {cfg['project_id']} description (HTTP {status})", flush=True)


class ModrinthUploadCoordinator:
    """Orchestrates scanning production JARs, resolving dependencies, and uploading safely."""

    def __init__(self, dry_run=False, target_dir="Done"):
        self.dry_run = dry_run
        td = Path(target_dir)
        if not td.exists() and Path(target_dir.lower()).exists():
            td = Path(target_dir.lower())
        self.target_dir = td
        self.config = ModrinthConfigLoader().load_config()
        self.dep_resolver = LoaderDependencyResolver(ModrinthDependencyVersionResolver())

    def run(self):
        print("=" * 65, flush=True)
        print(" PAYBOT MODRINTH OFFICIAL API UPLOADER (v8.0.2)", flush=True)
        print("=" * 65, flush=True)

        if not self.config["token"] and not self.dry_run:
            print("[ERROR] MODRINTH_TOKEN is not set.", flush=True)
            sys.exit(1)

        client = ModrinthApiClient(self.config["token"])
        existing = set()
        if not self.dry_run:
            existing = client.get_project_files(self.config["project_id"])
            print(f"[*] Existing files on Modrinth: {len(existing)}", flush=True)

        jar_files = sorted(self.target_dir.rglob("*.jar"))
        print(f"[*] Found {len(jar_files)} JARs in '{self.target_dir}'", flush=True)

        ok, skipped, failed = 0, 0, 0
        for jar_path in jar_files:
            filename = jar_path.name
            if jar_path.stat().st_size < 100 * 1024:
                skipped += 1
                continue
            info = JarMetadataExtractor.extract_info(jar_path)
            if not info:
                skipped += 1
                continue
            if filename in existing:
                print(f"[-] Already uploaded, skipping: {filename}", flush=True)
                skipped += 1
                continue

            deps = self.dep_resolver.resolve_dependencies(info["loader"], info["mc_version"])
            changelog = PublicChangelogProvider.get_changelog(info["mod_version"])
            version_number = (
                f"{info['mod_version']}+paper"
                if info["loader"] == "paper"
                else f"{info['mod_version']}+{info['loader']}.{info['mc_version']}"
            )
            payload = {
                "name": info["display_name"],
                "version_number": version_number,
                "changelog": changelog,
                "dependencies": deps,
                "game_versions": info["game_versions"],
                "version_type": self.config["version_type"],
                "loaders": info["loaders"],
                "featured": False,
                "project_id": self.config["project_id"],
                "file_parts": ["file"],
                "primary_file": "file",
            }

            print(f"[+] {info['display_name']} | {filename} | deps={len(deps)}", flush=True)
            if self.dry_run:
                ok += 1
            else:
                try:
                    res = client.create_version(payload, str(jar_path))
                    print(f"    [OK] Version ID: {res.get('id', 'OK')}", flush=True)
                    ok += 1
                    time.sleep(1.0)
                except Exception as e:
                    print(f"    [ERROR] {e}", flush=True)
                    failed += 1
                    if "limit_reached" in str(e).lower() or "daily version upload limit" in str(e).lower():
                        print("[!] Modrinth daily upload limit reached. Remaining JARs will resume on next run.", flush=True)
                        break

        print("=" * 65, flush=True)
        print(f"SUMMARY: success={ok} | skipped={skipped} | failed={failed}", flush=True)
        if failed > 0:
            sys.exit(1)


if __name__ == "__main__":
    dry = "--dry-run" in sys.argv
    if "--sync-description" in sys.argv:
        ModrinthDescriptionSyncer().run(dry_run=dry)
    else:
        ModrinthUploadCoordinator(dry_run=dry).run()
