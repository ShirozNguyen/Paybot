"""
AntiNukeAuditService — Monitors destructive Discord audit actions and neutralizes rogue actors.
"""

from collections import defaultdict, deque
import logging
import time
from typing import Deque, Dict, Optional, Tuple

import discord

log = logging.getLogger(__name__)


class AntiNukeAuditService:
    """Tracks high-risk server changes via Audit Logs and quarantines rogue actors automatically."""

    def __init__(self, config_manager, quarantine_service):
        self.config_manager = config_manager
        self.quarantine_service = quarantine_service
        self._actor_events: Dict[Tuple[int, int, str], Deque[float]] = defaultdict(deque)

    def is_enabled(self) -> bool:
        return bool(self.config_manager.get("security", "anti_nuke_enabled", True))

    async def _find_recent_actor(
        self,
        guild: discord.Guild,
        action: discord.AuditLogAction,
        target_id: Optional[int] = None,
    ) -> Optional[discord.abc.User]:
        me = guild.me
        if not me or not me.guild_permissions.view_audit_log:
            return None
        try:
            async for entry in guild.audit_logs(limit=5, action=action):
                age = (discord.utils.utcnow() - entry.created_at).total_seconds()
                if age > 15:
                    continue
                if target_id is not None and entry.target and getattr(entry.target, "id", None) != target_id:
                    continue
                return entry.user
        except discord.HTTPException as exc:
            log.warning("[AntiNukeAuditService] Cannot read audit log: %s", exc)
        return None

    async def record_destructive_action(
        self,
        guild: discord.Guild,
        action_key: str,
        audit_action: discord.AuditLogAction,
        threshold: int,
        target_id: Optional[int] = None,
        description: str = "",
    ) -> None:
        if not self.is_enabled():
            return
        actor = await self._find_recent_actor(guild, audit_action, target_id=target_id)
        if not actor or self.quarantine_service.is_whitelisted(guild, actor.id):
            return

        now = time.monotonic()
        window_sec = int(self.config_manager.get("security", "nuke_window_seconds", 30))
        bucket = self._actor_events[(guild.id, actor.id, action_key)]
        bucket.append(now)
        while bucket and (now - bucket[0]) > window_sec:
            bucket.popleft()

        if len(bucket) >= threshold:
            bucket.clear()
            member = guild.get_member(actor.id)
            reason = f"Anti-Nuke triggered ({action_key}: {threshold}+ in {window_sec}s) {description}".strip()
            if member:
                await self.quarantine_service.quarantine_member(
                    guild=guild,
                    member=member,
                    reason=reason,
                    timeout_minutes=120,
                    strip_dangerous_roles=True,
                )
            else:
                await self.quarantine_service.log_security_alert(
                    guild=guild,
                    title="ANTI-NUKE ALERT",
                    description=f"**Actor:** `{actor}` (`{actor.id}`)\n**Reason:** {reason}",
                    color=discord.Color.dark_red(),
                )

    async def handle_unauthorized_bot_add(self, bot_member: discord.Member) -> None:
        if not self.is_enabled() or not bot_member.bot:
            return
        guild = bot_member.guild
        if self.quarantine_service.is_whitelisted(guild, bot_member.id):
            return
        actor = await self._find_recent_actor(guild, discord.AuditLogAction.bot_add, target_id=bot_member.id)
        if actor and self.quarantine_service.is_whitelisted(guild, actor.id):
            return

        await self.quarantine_service.quarantine_member(
            guild=guild,
            member=bot_member,
            reason="Unauthorized bot added by non-whitelisted user",
            timeout_minutes=0,
            strip_dangerous_roles=True,
        )
        if actor:
            actor_member = guild.get_member(actor.id)
            if actor_member:
                await self.quarantine_service.quarantine_member(
                    guild=guild,
                    member=actor_member,
                    reason=f"Added unauthorized bot {bot_member} ({bot_member.id})",
                    timeout_minutes=120,
                    strip_dangerous_roles=True,
                )
