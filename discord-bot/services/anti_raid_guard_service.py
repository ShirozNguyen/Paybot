"""
AntiRaidGuardService — Detects mass-join raids and manages automated guild lockdown.
"""

from collections import defaultdict, deque
from datetime import timedelta
import logging
import time
from typing import Deque, Dict, Set

import discord

log = logging.getLogger(__name__)


class AntiRaidGuardService:
    """Sliding-window join burst detector with automatic chat lockdown and young-account filtering."""

    def __init__(self, config_manager, quarantine_service):
        self.config_manager = config_manager
        self.quarantine_service = quarantine_service
        self._recent_joins: Dict[int, Deque[tuple]] = defaultdict(deque)
        self._locked_guilds: Set[int] = set()

    def is_enabled(self) -> bool:
        return bool(self.config_manager.get("security", "anti_raid_enabled", True))

    def is_locked(self, guild_id: int) -> bool:
        return guild_id in self._locked_guilds

    async def handle_member_join(self, member: discord.Member) -> None:
        if not self.is_enabled() or member.bot:
            return
        guild = member.guild
        now = time.monotonic()
        window_sec = int(self.config_manager.get("security", "raid_join_window_seconds", 12))
        threshold = int(self.config_manager.get("security", "raid_join_threshold", 5))
        min_account_days = int(self.config_manager.get("security", "raid_min_account_age_days", 3))

        queue = self._recent_joins[guild.id]
        queue.append((now, member.id))
        while queue and (now - queue[0][0]) > window_sec:
            queue.popleft()

        account_age = discord.utils.utcnow() - member.created_at
        if guild.id in self._locked_guilds and account_age < timedelta(days=min_account_days):
            await self.quarantine_service.quarantine_member(
                guild=guild,
                member=member,
                reason=f"Joined during active raid lockdown with new account ({account_age.days}d old)",
                timeout_minutes=60,
                strip_dangerous_roles=False,
            )
            return

        if len(queue) >= threshold and guild.id not in self._locked_guilds:
            await self.engage_lockdown(
                guild=guild,
                reason=f"Raid burst detected: {len(queue)} joins in {window_sec}s",
            )

    async def engage_lockdown(self, guild: discord.Guild, reason: str) -> str:
        self._locked_guilds.add(guild.id)
        actions = []
        me = guild.me
        if me and me.guild_permissions.manage_guild:
            try:
                if guild.verification_level.value < discord.VerificationLevel.high.value:
                    await guild.edit(
                        verification_level=discord.VerificationLevel.high,
                        reason=f"Paybot Anti-Raid Lockdown: {reason}",
                    )
                    actions.append("raised Verification Level to HIGH")
            except discord.HTTPException as exc:
                log.warning("[AntiRaidGuardService] Failed raising verification level: %s", exc)

        if me and me.guild_permissions.manage_channels:
            for ch in guild.text_channels:
                if "global-chat" in ch.name.lower() or "chat" in ch.name.lower():
                    try:
                        await ch.edit(
                            slowmode_delay=30,
                            reason=f"Paybot Anti-Raid Lockdown: {reason}",
                        )
                        actions.append(f"set 30s slowmode in #{ch.name}")
                    except discord.HTTPException:
                        continue

        summary = ", ".join(actions) if actions else "lockdown state recorded"
        await self.quarantine_service.log_security_alert(
            guild=guild,
            title="ANTI-RAID LOCKDOWN ENGAGED",
            description=f"**Trigger:** {reason}\n**Mitigation:** {summary}\nUse `/security unlock` once the raid subsides.",
            color=discord.Color.dark_red(),
        )
        return summary

    async def lift_lockdown(self, guild: discord.Guild, actor: discord.abc.User) -> str:
        self._locked_guilds.discard(guild.id)
        actions = []
        me = guild.me
        if me and me.guild_permissions.manage_guild:
            try:
                await guild.edit(
                    verification_level=discord.VerificationLevel.medium,
                    reason=f"Paybot Anti-Raid Unlock by {actor}",
                )
                actions.append("restored Verification Level to MEDIUM")
            except discord.HTTPException:
                pass
        if me and me.guild_permissions.manage_channels:
            for ch in guild.text_channels:
                if "global-chat" in ch.name.lower() or "chat" in ch.name.lower():
                    try:
                        await ch.edit(
                            slowmode_delay=3,
                            reason=f"Paybot Anti-Raid Unlock by {actor}",
                        )
                        actions.append(f"restored 3s slowmode in #{ch.name}")
                    except discord.HTTPException:
                        continue

        summary = ", ".join(actions) if actions else "lockdown lifted"
        await self.quarantine_service.log_security_alert(
            guild=guild,
            title="Anti-Raid Lockdown Lifted",
            description=f"**By:** {actor.mention}\n**Changes:** {summary}",
            color=discord.Color.green(),
        )
        return summary
