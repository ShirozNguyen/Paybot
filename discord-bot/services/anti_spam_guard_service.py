"""
AntiSpamGuardService — Protects chat channels from message floods, mass pings, and scam links.
"""

from collections import defaultdict, deque
import re
import time
from typing import Deque, Dict, Tuple

import discord

INVITE_OR_SCAM_RE = re.compile(
    r"(discord\.gg/|discord\.com/invite/|discordapp\.com/invite/|free\s+nitro|steamcommunnity|dlscord)",
    re.IGNORECASE,
)


class AntiSpamGuardService:
    """Rate-limits message floods and blocks unauthorized Discord invites or scam links."""

    def __init__(self, config_manager, quarantine_service):
        self.config_manager = config_manager
        self.quarantine_service = quarantine_service
        self._msg_timestamps: Dict[Tuple[int, int], Deque[float]] = defaultdict(deque)

    def is_enabled(self) -> bool:
        return bool(self.config_manager.get("security", "anti_spam_enabled", True))

    async def inspect_message(self, message: discord.Message) -> bool:
        """Returns True if the message violated anti-spam rules and was moderated."""
        if not self.is_enabled() or not message.guild or message.author.bot:
            return False
        member = message.author
        if not isinstance(member, discord.Member):
            return False
        if self.quarantine_service.is_whitelisted(message.guild, member.id):
            return False
        if member.guild_permissions.manage_messages or member.guild_permissions.administrator:
            return False

        # 1. Mass mention check
        max_mentions = int(self.config_manager.get("security", "max_mentions_per_message", 5))
        mention_count = len(message.mentions) + len(message.role_mentions)
        if message.mention_everyone or mention_count > max_mentions:
            await self._delete_safely(message)
            await self.quarantine_service.quarantine_member(
                guild=message.guild,
                member=member,
                reason=f"Mass mention spam ({mention_count} mentions) in #{message.channel}",
                timeout_minutes=15,
                strip_dangerous_roles=False,
            )
            return True

        # 2. Unauthorized invite / phishing link check
        if INVITE_OR_SCAM_RE.search(message.content or ""):
            await self._delete_safely(message)
            await self.quarantine_service.quarantine_member(
                guild=message.guild,
                member=member,
                reason=f"Unauthorized invite or phishing link in #{message.channel}",
                timeout_minutes=15,
                strip_dangerous_roles=False,
            )
            return True

        # 3. Sliding-window flood check
        now = time.monotonic()
        window_sec = int(self.config_manager.get("security", "spam_window_seconds", 5))
        max_msgs = int(self.config_manager.get("security", "spam_max_messages", 6))
        bucket = self._msg_timestamps[(message.guild.id, member.id)]
        bucket.append(now)
        while bucket and (now - bucket[0]) > window_sec:
            bucket.popleft()

        if len(bucket) >= max_msgs:
            bucket.clear()
            await self._delete_safely(message)
            await self.quarantine_service.quarantine_member(
                guild=message.guild,
                member=member,
                reason=f"Message flood ({max_msgs}+ msgs in {window_sec}s) in #{message.channel}",
                timeout_minutes=10,
                strip_dangerous_roles=False,
            )
            return True

        return False

    @staticmethod
    async def _delete_safely(message: discord.Message) -> None:
        try:
            await message.delete()
        except discord.HTTPException:
            pass
