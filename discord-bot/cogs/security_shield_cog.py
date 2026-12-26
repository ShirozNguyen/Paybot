"""
SecurityShieldCog — Discord event listener and slash command interface for Anti-Raid / Anti-Nuke / Anti-Spam.
"""

import logging
import discord
from discord import app_commands
from discord.ext import commands

log = logging.getLogger(__name__)


class SecurityShieldCog(commands.Cog):
    """Connects Discord gateway events to Anti-Raid, Anti-Nuke, and Anti-Spam services."""

    security_group = app_commands.Group(
        name="security",
        description="Manage Paybot Anti-Raid, Anti-Nuke, and Anti-Spam protections",
        default_permissions=discord.Permissions(administrator=True),
    )

    def __init__(self, bot: commands.Bot, config_manager, quarantine_service, raid_guard, nuke_guard, spam_guard):
        self.bot = bot
        self.config_manager = config_manager
        self.quarantine = quarantine_service
        self.raid_guard = raid_guard
        self.nuke_guard = nuke_guard
        self.spam_guard = spam_guard

    @commands.Cog.listener()
    async def on_member_join(self, member: discord.Member) -> None:
        if member.bot:
            await self.nuke_guard.handle_unauthorized_bot_add(member)
        else:
            await self.raid_guard.handle_member_join(member)

    @commands.Cog.listener()
    async def on_message(self, message: discord.Message) -> None:
        await self.spam_guard.inspect_message(message)

    @commands.Cog.listener()
    async def on_guild_channel_delete(self, channel: discord.abc.GuildChannel) -> None:
        await self.nuke_guard.record_destructive_action(
            guild=channel.guild,
            action_key="channel_delete",
            audit_action=discord.AuditLogAction.channel_delete,
            threshold=int(self.config_manager.get("security", "nuke_channel_delete_limit", 2)),
            target_id=channel.id,
            description=f"(deleted #{channel.name})",
        )

    @commands.Cog.listener()
    async def on_guild_channel_create(self, channel: discord.abc.GuildChannel) -> None:
        await self.nuke_guard.record_destructive_action(
            guild=channel.guild,
            action_key="channel_create",
            audit_action=discord.AuditLogAction.channel_create,
            threshold=int(self.config_manager.get("security", "nuke_channel_create_limit", 3)),
            target_id=channel.id,
            description=f"(created #{channel.name})",
        )

    @commands.Cog.listener()
    async def on_guild_role_delete(self, role: discord.Role) -> None:
        await self.nuke_guard.record_destructive_action(
            guild=role.guild,
            action_key="role_delete",
            audit_action=discord.AuditLogAction.role_delete,
            threshold=int(self.config_manager.get("security", "nuke_role_delete_limit", 2)),
            target_id=role.id,
            description=f"(deleted @{role.name})",
        )

    @commands.Cog.listener()
    async def on_member_ban(self, guild: discord.Guild, user: discord.User) -> None:
        await self.nuke_guard.record_destructive_action(
            guild=guild,
            action_key="member_ban",
            audit_action=discord.AuditLogAction.ban,
            threshold=int(self.config_manager.get("security", "nuke_ban_limit", 3)),
            target_id=user.id,
            description=f"(banned {user})",
        )

    @commands.Cog.listener()
    async def on_webhooks_update(self, channel: discord.abc.GuildChannel) -> None:
        await self.nuke_guard.record_destructive_action(
            guild=channel.guild,
            action_key="webhook_create",
            audit_action=discord.AuditLogAction.webhook_create,
            threshold=int(self.config_manager.get("security", "nuke_webhook_limit", 2)),
            description=f"(webhook update in #{channel.name})",
        )

    @security_group.command(name="status", description="Show current Anti-Raid, Anti-Nuke, and Anti-Spam status")
    async def security_status(self, interaction: discord.Interaction) -> None:
        guild = interaction.guild
        if not guild:
            return
        embed = discord.Embed(
            title="🛡️ Paybot Security Shield Status",
            color=discord.Color.green() if not self.raid_guard.is_locked(guild.id) else discord.Color.red(),
        )
        embed.add_field(name="Anti-Raid", value="ON" if self.raid_guard.is_enabled() else "OFF", inline=True)
        embed.add_field(name="Anti-Nuke", value="ON" if self.nuke_guard.is_enabled() else "OFF", inline=True)
        embed.add_field(name="Anti-Spam", value="ON" if self.spam_guard.is_enabled() else "OFF", inline=True)
        embed.add_field(
            name="Lockdown State",
            value="LOCKED" if self.raid_guard.is_locked(guild.id) else "NORMAL",
            inline=True,
        )
        embed.add_field(
            name="Whitelisted IDs",
            value=str(len(self.quarantine.get_whitelisted_ids(guild))),
            inline=True,
        )
        await interaction.response.send_message(embed=embed, ephemeral=True)

    @security_group.command(name="lockdown", description="Immediately engage Anti-Raid server lockdown")
    async def security_lockdown(self, interaction: discord.Interaction, reason: str = "Manual admin lockdown") -> None:
        if not interaction.guild:
            return
        summary = await self.raid_guard.engage_lockdown(interaction.guild, f"{reason} (by {interaction.user})")
        await interaction.response.send_message(f"🛡️ Lockdown engaged: {summary}", ephemeral=True)

    @security_group.command(name="unlock", description="Lift Anti-Raid lockdown and restore normal slowmode")
    async def security_unlock(self, interaction: discord.Interaction) -> None:
        if not interaction.guild:
            return
        summary = await self.raid_guard.lift_lockdown(interaction.guild, interaction.user)
        await interaction.response.send_message(f"✅ Lockdown lifted: {summary}", ephemeral=True)

    @security_group.command(name="whitelist", description="Add or remove a trusted user/bot ID from Anti-Nuke checks")
    @app_commands.choices(
        action=[
            app_commands.Choice(name="Add", value="add"),
            app_commands.Choice(name="Remove", value="remove"),
        ]
    )
    async def security_whitelist(
        self,
        interaction: discord.Interaction,
        action: app_commands.Choice[str],
        target: discord.Member,
    ) -> None:
        if not interaction.guild or interaction.user.id != interaction.guild.owner_id:
            await interaction.response.send_message("Only the Server Owner can edit the Anti-Nuke whitelist.", ephemeral=True)
            return
        wl = list(self.config_manager.get("security", "whitelist_ids", []) or [])
        uid = int(target.id)
        if action.value == "add":
            if uid not in wl:
                wl.append(uid)
            msg = f"✅ Added {target.mention} (`{uid}`) to Anti-Nuke whitelist."
        else:
            wl = [x for x in wl if int(x) != uid]
            msg = f"🗑️ Removed {target.mention} (`{uid}`) from Anti-Nuke whitelist."
        self.config_manager.set("security", "whitelist_ids", wl)
        self.config_manager.save()
        await interaction.response.send_message(msg, ephemeral=True)
