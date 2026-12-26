"""
BotLifecycleRunner — Orchestrates concurrent startup of the Paybot Discord Companion and Local IPC Server.
"""

import asyncio
import logging

import discord
from discord.ext import commands

from config.bot_config_manager import BotConfigManager
from config.secret_key_generator import SecretKeyGenerator
from database.database_connection_pool import DatabaseConnectionPool
from database.transaction_repository import TransactionRepository
from database.guild_settings_repository import GuildSettingsRepository
from database.ticket_repository import TicketRepository
from services.sepay_api_service import SePayApiService
from services.card_exchange_service import CardExchangeService
from services.config_sync_bridge_service import ConfigSyncBridgeService
from services.reward_notification_service import RewardNotificationService
from services.security_quarantine_service import SecurityQuarantineService
from services.anti_raid_guard_service import AntiRaidGuardService
from services.anti_nuke_audit_service import AntiNukeAuditService
from services.anti_spam_guard_service import AntiSpamGuardService
from ipc.ipc_sync_endpoints import IpcSyncEndpoints
from ipc.local_ipc_server import LocalIpcServer
from cogs.admin_setup_cog import AdminSetupCog
from cogs.topup_slash_cog import TopupSlashCog
from cogs.ticket_system_cog import TicketSystemCog
from cogs.translator_cog import TranslatorCog
from cogs.security_shield_cog import SecurityShieldCog

log = logging.getLogger(__name__)


class BotLifecycleRunner:
    """Coordinates initialization and concurrent execution of the Discord bot and local IPC server."""

    def __init__(self, config_path: str = "config.json"):
        self.config_manager = BotConfigManager(config_path)
        SecretKeyGenerator.ensure_secret_key(self.config_manager)

        db_path = self.config_manager.get("database", "path", "naptien.db")
        self.db_pool = DatabaseConnectionPool(db_path)
        self.tx_repo = TransactionRepository(self.db_pool)
        self.guild_repo = GuildSettingsRepository(self.db_pool)
        self.ticket_repo = TicketRepository(self.db_pool)

        sepay_token = self.config_manager.get("sepay", "api_token", "")
        self.sepay_service = SePayApiService(sepay_token)

        card_provider = self.config_manager.get("card", "provider", "thesieure")
        partner_id = self.config_manager.get("card", "partner_id", "")
        partner_key = self.config_manager.get("card", "partner_key", "")
        self.card_service = CardExchangeService(card_provider, partner_id, partner_key)

        self.sync_bridge = ConfigSyncBridgeService(
            self.config_manager, self.sepay_service, self.card_service
        )

        intents = discord.Intents.default()
        intents.message_content = True
        intents.members = True
        intents.moderation = True
        self.bot = commands.Bot(command_prefix="!", intents=intents)

        self.reward_notifier = RewardNotificationService(self.bot, self.config_manager)
        self.quarantine_service = SecurityQuarantineService(self.bot, self.config_manager)
        self.anti_raid_service = AntiRaidGuardService(self.config_manager, self.quarantine_service)
        self.anti_nuke_service = AntiNukeAuditService(self.config_manager, self.quarantine_service)
        self.anti_spam_service = AntiSpamGuardService(self.config_manager, self.quarantine_service)

        self.sync_endpoints = IpcSyncEndpoints(
            self.config_manager, self.sync_bridge, self.reward_notifier
        )
        self.ipc_server = LocalIpcServer(self.config_manager, self.sync_endpoints)

    async def _setup_discord_events(self) -> None:
        @self.bot.event
        async def on_ready():
            log.info("==============================================================")
            log.info("PAYBOT DISCORD COMPANION v8.0.0 — ONLINE (Security Shield ON)")
            log.info("Logged in as: %s (ID: %s)", self.bot.user, self.bot.user.id)
            log.info("Local IPC Port: %s", self.config_manager.ipc_port)
            log.info("==============================================================")
            try:
                synced = await self.bot.tree.sync()
                log.info("[BotLifecycleRunner] Synced %d slash command(s).", len(synced))
            except Exception as exc:
                log.error("[BotLifecycleRunner] Failed syncing slash commands: %s", exc)

    async def _register_cogs(self) -> None:
        await self.bot.add_cog(AdminSetupCog(self.bot, self.config_manager, self.sepay_service, self.guild_repo))
        await self.bot.add_cog(TopupSlashCog(self.bot, self.config_manager, self.sepay_service, self.card_service, self.tx_repo))
        await self.bot.add_cog(TicketSystemCog(self.bot, self.ticket_repo))
        await self.bot.add_cog(TranslatorCog(self.bot))
        await self.bot.add_cog(
            SecurityShieldCog(
                self.bot,
                self.config_manager,
                self.quarantine_service,
                self.anti_raid_service,
                self.anti_nuke_service,
                self.anti_spam_service,
            )
        )

    async def start(self) -> None:
        """Start both the Discord bot client and the FastAPI local IPC server."""
        await self._setup_discord_events()
        await self._register_cogs()

        server = self.ipc_server.create_server()
        bot_token = self.config_manager.bot_token.strip()

        tasks = [asyncio.create_task(server.serve())]

        if bot_token:
            log.info("[BotLifecycleRunner] Connecting to Discord gateway...")
            tasks.append(asyncio.create_task(self.bot.start(bot_token)))
        else:
            log.warning("[BotLifecycleRunner] Missing 'bot_token' in config.json; Discord client paused.")
            log.info("[BotLifecycleRunner] Local IPC Server remains active for Minecraft server sync.")

        await asyncio.gather(*tasks)
