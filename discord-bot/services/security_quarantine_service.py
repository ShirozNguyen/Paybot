"""
SecurityQuarantineService — Isolates rogue actors and dispatches security alerts.
"""

from datetime import timedelta
import logging
from typing import Iterable, Optional, Set

import discord

log = logging.getLogger(__name__)

DANGEROUS_PERMISSIONS = (
    "administrator",
    "manage_guild",
    "manage_channels",
    "manage_roles",
    "manage_webhooks",
    "ban_members",
    "kick_members",
    "mention_everyone",
)


class SecurityQuarantineService:
    """Handles role stripping, quarantine assignment, timeouts, and security log alerts."""

    QUARANTINE_ROLE_NAME = "Quarantined"

    def __init__(self, bot: discord.Client, config_manager):
        self.bot = bot
        self.config_manager = config_manager

    def get_whitelisted_ids(self, guild: discord.Guild) -> Set[int]:
        ids: Set[int] = set()
        if guild.owner_id:
            ids.add(int(guild.owner_id))
        if self.bot.user:
            ids.add(int(self.bot.user.id))
        configured_owner = self.config_manager.get("discord", "owner_id", 0)
        if configured_owner:
            try:
                ids.add(int(configured_owner))
            except (TypeError, ValueError):
                pass
        raw_list = self.config_manager.get("security", "whitelist_ids", []) or []
        for item in raw_list:
            try:
                ids.add(int(item))
            except (TypeError, ValueError):
                continue
        return ids

    def is_whitelisted(self, guild: discord.Guild, user_id: int) -> bool:
        return int(user_id) in self.get_whitelisted_ids(guild)

    async def ensure_quarantine_role(self, guild: discord.Guild) -> Optional[discord.Role]:
        existing = discord.utils.get(guild.roles, name=self.QUARANTINE_ROLE_NAME)
        if existing:
            return existing
        try:
            role = await guild.create_role(
                name=self.QUARANTINE_ROLE_NAME,
                permissions=discord.Permissions.none(),
                colour=discord.Colour.dark_red(),
                reason="Paybot Security: Create quarantine role",
            )
            return role
        except discord.HTTPException as exc:
            log.warning("[SecurityQuarantineService] Cannot create quarantine role: %s", exc)
            return None

    async def quarantine_member(
        self,
        guild: discord.Guild,
        member: discord.Member,
        reason: str,
        timeout_minutes: int = 30,
        strip_dangerous_roles: bool = True,
    ) -> str:
        """Neutralizes a non-whitelisted member safely within role hierarchy limits."""
        if self.is_whitelisted(guild, member.id):
            return "SKIPPED_WHITELIST"

        actions = []
        me = guild.me
        if not me:
            return "NO_BOT_MEMBER"

        if strip_dangerous_roles and me.guild_permissions.manage_roles:
            removable = [
                r
                for r in member.roles
                if not r.is_default()
                and not r.managed
                and r.position < me.top_role.position
                and any(getattr(r.permissions, perm, False) for perm in DANGEROUS_PERMISSIONS)
            ]
            if removable:
                try:
                    await member.remove_roles(*removable, reason=f"Paybot Anti-Nuke: {reason}")
                    actions.append(f"stripped {len(removable)} privileged role(s)")
                except discord.HTTPException as exc:
                    log.warning("[SecurityQuarantineService] Failed stripping roles: %s", exc)

            q_role = await self.ensure_quarantine_role(guild)
            if q_role and q_role.position < me.top_role.position and q_role not in member.roles:
                try:
                    await member.add_roles(q_role, reason=f"Paybot Security: {reason}")
                    actions.append("assigned Quarantined role")
                except discord.HTTPException as exc:
                    log.warning("[SecurityQuarantineService] Failed assigning quarantine role: %s", exc)

        if timeout_minutes > 0 and me.guild_permissions.moderate_members and not member.bot:
            if member.top_role.position < me.top_role.position:
                try:
                    until = discord.utils.utcnow() + timedelta(minutes=timeout_minutes)
                    await member.timeout(until, reason=f"Paybot Security: {reason}")
                    actions.append(f"timed out {timeout_minutes}m")
                except discord.HTTPException as exc:
                    log.warning("[SecurityQuarantineService] Failed timing out member: %s", exc)

        if member.bot and me.guild_permissions.kick_members and member.top_role.position < me.top_role.position:
            try:
                await member.kick(reason=f"Paybot Anti-Nuke Rogue Bot: {reason}")
                actions.append("kicked rogue bot")
            except discord.HTTPException as exc:
                log.warning("[SecurityQuarantineService] Failed kicking rogue bot: %s", exc)

        summary = ", ".join(actions) if actions else "alerted staff (role hierarchy restricted)"
        await self.log_security_alert(
            guild=guild,
            title="Security Action Triggered",
            description=f"**Target:** {member.mention} (`{member.id}`)\n**Reason:** {reason}\n**Action:** {summary}",
            color=discord.Color.red(),
        )
        return summary

    async def log_security_alert(
        self,
        guild: discord.Guild,
        title: str,
        description: str,
        color: discord.Color = discord.Color.orange(),
        extra_fields: Optional[Iterable[tuple]] = None,
    ) -> None:
        channel_id = self.config_manager.get("security", "log_channel_id", "")
        channel = None
        if channel_id:
            try:
                channel = guild.get_channel(int(channel_id))
            except (TypeError, ValueError):
                channel = None
        if channel is None:
            for ch in guild.text_channels:
                if "security-log" in ch.name.lower() or "mod-log" in ch.name.lower():
                    channel = ch
                    break
        if channel is None:
            log.warning("[SecurityAlert][%s] %s — %s", guild.name, title, description)
            return

        embed = discord.Embed(
            title=f"🛡️ {title}",
            description=description,
            color=color,
            timestamp=discord.utils.utcnow(),
        )
        if extra_fields:
            for name, val in extra_fields:
                embed.add_field(name=name, value=val, inline=False)
        embed.set_footer(text="Paybot Security Shield v8.0.0")
        try:
            await channel.send(embed=embed)
        except discord.HTTPException as exc:
            log.warning("[SecurityQuarantineService] Failed posting alert: %s", exc)
