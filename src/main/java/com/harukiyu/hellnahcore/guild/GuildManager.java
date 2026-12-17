package com.harukiyu.hellnahcore.guild;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.database.DatabaseManager;
import com.harukiyu.hellnahcore.database.PlayerData;
import com.harukiyu.hellnahcore.economy.CurrencyDefinition;
import com.harukiyu.hellnahcore.util.TextUtil;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/*
 * Manages Survival Guild lifecycle, async SQL persistence (hn_guilds, hn_guild_members,
 * hn_guild_relations), guild bank, EXP progression, guild home, diplomacy, and guild chat.
 */
public final class GuildManager {

    private final HellnahCore plugin;
    private final DatabaseManager db;

    private final Map<UUID, Guild> guildsById = new ConcurrentHashMap<>();
    private final Map<String, Guild> guildsByTag = new ConcurrentHashMap<>();
    private final Map<String, Guild> guildsByName = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> playerToGuild = new ConcurrentHashMap<>();
    private final Set<UUID> guildChatToggled = ConcurrentHashMap.newKeySet();
    private @Nullable BukkitTask cosmeticAuraTask;

    /*
     * Initializes the GuildManager, loads persisted guilds from SQL, and starts the cosmetic aura task.
     */
    public GuildManager(@NotNull HellnahCore plugin, @NotNull DatabaseManager db) {
        this.plugin = plugin;
        this.db = db;
        loadAllAsync();
        this.cosmeticAuraTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickCosmeticAuras, 40L, 30L);
    }

    /*
     * Stops the cosmetic aura loop cleanly on plugin shutdown.
     */
    public void shutdown() {
        if (cosmeticAuraTask != null) {
            cosmeticAuraTask.cancel();
            cosmeticAuraTask = null;
        }
    }

    /*
     * Loads all guilds, members, and diplomacy relations asynchronously on startup.
     */
    private void loadAllAsync() {
        db.executeAsync(conn -> {
            Map<UUID, Guild> loaded = new ConcurrentHashMap<>();
            try (PreparedStatement ps = conn.prepareStatement("SELECT * FROM " + db.getPrefix() + "guilds");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    UUID id = UUID.fromString(rs.getString("id"));
                    Guild g = new Guild(
                            id,
                            rs.getString("name"),
                            rs.getString("tag"),
                            UUID.fromString(rs.getString("leader_uuid")),
                            rs.getString("leader_name"),
                            rs.getInt("tier"),
                            rs.getLong("exp"),
                            rs.getLong("total_exp"),
                            rs.getDouble("balance"),
                            rs.getLong("kills"),
                            rs.getLong("deaths"),
                            rs.getString("home_world"),
                            rs.getDouble("home_x"),
                            rs.getDouble("home_y"),
                            rs.getDouble("home_z"),
                            rs.getFloat("home_yaw"),
                            rs.getFloat("home_pitch"),
                            rs.getString("motd"),
                            rs.getBoolean("friendly_fire"),
                            rs.getBoolean("open_join"),
                            rs.getInt("extra_slots"),
                            rs.getLong("created_at")
                    );
                    g.deserializeRolePermissions(rs.getString("role_perms"));
                    try {
                        g.setTagColor(rs.getString("tag_color"));
                        g.setEmblem(rs.getString("emblem"));
                        g.setParticleEffect(rs.getString("particle_effect"));
                        g.setTagGradient(rs.getString("tag_gradient"));
                        g.setKillEffect(rs.getString("kill_effect"));
                    } catch (Exception ignored) {
                    }
                    loaded.put(id, g);
                }
            }
            try (PreparedStatement ps = conn.prepareStatement("SELECT * FROM " + db.getPrefix() + "guild_members");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    UUID guildId = UUID.fromString(rs.getString("guild_id"));
                    Guild g = loaded.get(guildId);
                    if (g == null) {
                        continue;
                    }
                    GuildMember mem = new GuildMember(
                            UUID.fromString(rs.getString("player_uuid")),
                            rs.getString("player_name"),
                            guildId,
                            GuildRole.fromString(rs.getString("role")),
                            rs.getLong("joined_at"),
                            rs.getDouble("donated_money"),
                            rs.getLong("donated_exp"),
                            rs.getLong("kills"),
                            rs.getLong("deaths")
                    );
                    g.putMember(mem);
                }
            }
            try (PreparedStatement ps = conn.prepareStatement("SELECT * FROM " + db.getPrefix() + "guild_relations");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    UUID guildId = UUID.fromString(rs.getString("guild_id"));
                    UUID targetId = UUID.fromString(rs.getString("target_guild_id"));
                    String type = rs.getString("relation_type");
                    Guild g = loaded.get(guildId);
                    if (g == null) {
                        continue;
                    }
                    if ("ALLY".equalsIgnoreCase(type)) {
                        g.addAlly(targetId);
                    } else if ("RIVAL".equalsIgnoreCase(type)) {
                        g.addRival(targetId);
                    }
                }
            }
            for (Guild g : loaded.values()) {
                registerInCache(g);
            }
        });
    }

    /*
     * Returns whether the Guild feature is enabled in config.yml.
     */
    public boolean isEnabled() {
        return plugin.getConfig().getBoolean("guild.enabled", true);
    }

    /*
     * Returns the configured currency cost to create a new guild.
     */
    public double getCreateCost() {
        return Math.max(0.0, plugin.getConfig().getDouble("guild.create-cost", 5000.0));
    }

    /*
     * Returns the configured currency cost to purchase one extra member slot.
     */
    public double getExtraSlotCost() {
        return Math.max(0.0, plugin.getConfig().getDouble("guild.extra-slot-cost", 2500.0));
    }

    /*
     * Returns the Guild a player belongs to, or null if guildless.
     */
    public @Nullable Guild getPlayerGuild(@NotNull UUID playerUuid) {
        UUID id = playerToGuild.get(playerUuid);
        return id != null ? guildsById.get(id) : null;
    }

    /*
     * Looks up a guild by UUID.
     */
    public @Nullable Guild getGuildById(@NotNull UUID guildId) {
        return guildsById.get(guildId);
    }

    /*
     * Looks up a guild by tag or full name (case-insensitive).
     */
    public @Nullable Guild findGuild(@NotNull String query) {
        String key = query.trim().toLowerCase(Locale.ROOT);
        Guild byTag = guildsByTag.get(key);
        return byTag != null ? byTag : guildsByName.get(key);
    }

    /*
     * Returns all registered guilds sorted by tier descending then total EXP descending.
     */
    public @NotNull List<Guild> getSortedGuilds(boolean byKdr) {
        List<Guild> list = new ArrayList<>(guildsById.values());
        if (byKdr) {
            list.sort(Comparator.comparingDouble(Guild::getKdr).reversed()
                    .thenComparing(Comparator.comparingLong(Guild::getKills).reversed()));
        } else {
            list.sort(Comparator.comparingInt(Guild::getTier).reversed()
                    .thenComparing(Comparator.comparingLong(Guild::getTotalExpEarned).reversed()));
        }
        return list;
    }

    /*
     * Returns all guilds in an unmodifiable collection.
     */
    public @NotNull Collection<Guild> getAllGuilds() {
        return Collections.unmodifiableCollection(guildsById.values());
    }

    /*
     * Returns all guilds that currently have an active invitation for a player.
     */
    public @NotNull List<Guild> getPendingInvites(@NotNull UUID playerUuid) {
        List<Guild> list = new ArrayList<>();
        for (Guild g : guildsById.values()) {
            if (g.hasInvite(playerUuid)) {
                list.add(g);
            }
        }
        return list;
    }

    /*
     * Returns whether a player has toggled Guild Chat routing ON.
     */
    public boolean isGuildChatToggled(@NotNull UUID uuid) {
        return guildChatToggled.contains(uuid);
    }

    /*
     * Clears guild chat toggle state when leaving a guild or disconnecting.
     */
    public void clearGuildChatToggle(@NotNull UUID uuid) {
        guildChatToggled.remove(uuid);
    }

    /*
     * Creates a new guild after validating tag, name, uniqueness, and creation cost.
     */
    public boolean createGuild(@NotNull Player player, @NotNull String rawTag, @NotNull String rawName) {
        if (!isEnabled()) {
            return false;
        }
        if (getPlayerGuild(player.getUniqueId()) != null) {
            plugin.getMessageService().sendKey(player, "guild.already_in_guild");
            return false;
        }
        String tag = rawTag.trim();
        String name = rawName.trim();
        int minTag = plugin.getConfig().getInt("guild.tag-min-length", 3);
        int maxTag = plugin.getConfig().getInt("guild.tag-max-length", 5);
        int minName = plugin.getConfig().getInt("guild.name-min-length", 3);
        int maxName = plugin.getConfig().getInt("guild.name-max-length", 20);

        if (!Pattern.matches("^[a-zA-Z0-9]{" + minTag + "," + maxTag + "}$", tag)) {
            plugin.getMessageService().sendKey(player, "guild.invalid_tag",
                    Placeholder.unparsed("min", String.valueOf(minTag)),
                    Placeholder.unparsed("max", String.valueOf(maxTag)));
            return false;
        }
        if (name.length() < minName || name.length() > maxName || !Pattern.matches("^[a-zA-Z0-9 _-]+$", name)) {
            plugin.getMessageService().sendKey(player, "guild.invalid_name",
                    Placeholder.unparsed("min", String.valueOf(minName)),
                    Placeholder.unparsed("max", String.valueOf(maxName)));
            return false;
        }
        if (guildsByTag.containsKey(tag.toLowerCase(Locale.ROOT))) {
            plugin.getMessageService().sendKey(player, "guild.tag_taken", Placeholder.unparsed("tag", tag));
            return false;
        }
        if (guildsByName.containsKey(name.toLowerCase(Locale.ROOT))) {
            plugin.getMessageService().sendKey(player, "guild.name_taken", Placeholder.unparsed("name", name));
            return false;
        }

        double cost = getCreateCost();
        CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
        if (cost > 0.0 && !plugin.getEconomyManager().withdraw(player.getUniqueId(), player.getName(), primary.id(), cost)) {
            plugin.getMessageService().sendKey(player, "guild.insufficient_money",
                    Placeholder.unparsed("amount", primary.format(cost)));
            return false;
        }

        UUID guildId = UUID.randomUUID();
        long now = System.currentTimeMillis();
        Guild guild = new Guild(
                guildId, name, tag, player.getUniqueId(), player.getName(),
                1, 0L, 0L, 0.0, 0L, 0L,
                null, 0.0, 64.0, 0.0, 0.0f, 0.0f,
                "", false, false, 0, now
        );
        GuildMember leader = new GuildMember(
                player.getUniqueId(), player.getName(), guildId, GuildRole.LEADER,
                now, 0.0, 0L, 0L, 0L
        );
        guild.putMember(leader);
        registerInCache(guild);
        saveGuildAsync(guild);

        plugin.getMessageService().sendKey(player, "guild.created",
                Placeholder.unparsed("tag", tag),
                Placeholder.unparsed("name", name));
        plugin.getScoreboardManager().updatePlayer(player);
        return true;
    }

    /*
     * Disbands a guild permanently (Leader only) and deletes all SQL records.
     */
    public boolean disbandGuild(@NotNull Player player) {
        Guild guild = getPlayerGuild(player.getUniqueId());
        if (guild == null) {
            plugin.getMessageService().sendKey(player, "guild.not_in_guild");
            return false;
        }
        if (!guild.isLeader(player.getUniqueId())) {
            plugin.getMessageService().sendKey(player, "guild.leader_only");
            return false;
        }
        List<Player> online = guild.getOnlineMembers();
        unregisterFromCache(guild);
        deleteGuildAsync(guild.getId());

        for (Player member : online) {
            plugin.getMessageService().sendKey(member, "guild.disbanded",
                    Placeholder.unparsed("name", guild.getName()));
            plugin.getScoreboardManager().updatePlayer(member);
        }
        return true;
    }

    /*
     * Invites an online player into the inviter's guild with platform-safe accept links.
     */
    public void invitePlayer(@NotNull Player inviter, @NotNull Player target) {
        Guild guild = getPlayerGuild(inviter.getUniqueId());
        if (guild == null) {
            plugin.getMessageService().sendKey(inviter, "guild.not_in_guild");
            return;
        }
        if (!guild.hasPermission(inviter.getUniqueId(), GuildPermission.INVITE)) {
            plugin.getMessageService().sendKey(inviter, "guild.no_role_permission");
            return;
        }
        if (guild.isFull()) {
            plugin.getMessageService().sendKey(inviter, "guild.full");
            return;
        }
        if (getPlayerGuild(target.getUniqueId()) != null) {
            plugin.getMessageService().sendKey(inviter, "guild.target_already_in_guild",
                    Placeholder.unparsed("player", target.getName()));
            return;
        }
        int timeout = plugin.getConfig().getInt("guild.invite-timeout-seconds", 120);
        guild.addInvite(target.getUniqueId(), timeout);
        plugin.getMessageService().sendKey(inviter, "guild.invite_sent",
                Placeholder.unparsed("player", target.getName()));
        plugin.getMessageService().sendPlatformKey(target,
                "guild.invite_received_java",
                "guild.invite_received_bedrock",
                Placeholder.unparsed("tag", guild.getTag()),
                Placeholder.unparsed("name", guild.getName()),
                Placeholder.unparsed("sender", inviter.getName()));
    }

    /*
     * Joins a guild via an active invitation or directly if the guild is marked Open Join.
     */
    public boolean joinGuild(@NotNull Player player, @NotNull Guild guild) {
        if (getPlayerGuild(player.getUniqueId()) != null) {
            plugin.getMessageService().sendKey(player, "guild.already_in_guild");
            return false;
        }
        if (!guild.isOpenJoin() && !guild.hasInvite(player.getUniqueId())) {
            plugin.getMessageService().sendKey(player, "guild.no_invite",
                    Placeholder.unparsed("name", guild.getName()));
            return false;
        }
        if (guild.isFull()) {
            plugin.getMessageService().sendKey(player, "guild.full");
            return false;
        }
        GuildMember member = new GuildMember(
                player.getUniqueId(), player.getName(), guild.getId(), GuildRole.RECRUIT,
                System.currentTimeMillis(), 0.0, 0L, 0L, 0L
        );
        guild.putMember(member);
        playerToGuild.put(player.getUniqueId(), guild.getId());
        saveGuildAsync(guild);

        for (Player online : guild.getOnlineMembers()) {
            plugin.getMessageService().sendKey(online, "guild.member_joined",
                    Placeholder.unparsed("player", player.getName()),
                    Placeholder.unparsed("tag", guild.getTag()));
        }
        plugin.getScoreboardManager().updatePlayer(player);
        return true;
    }

    /*
     * Declines a pending guild invitation.
     */
    public void declineInvite(@NotNull Player player, @NotNull Guild guild) {
        if (!guild.hasInvite(player.getUniqueId())) {
            plugin.getMessageService().sendKey(player, "guild.no_invite",
                    Placeholder.unparsed("name", guild.getName()));
            return;
        }
        guild.removeInvite(player.getUniqueId());
        plugin.getMessageService().sendKey(player, "guild.invite_declined",
                Placeholder.unparsed("name", guild.getName()));
    }

    /*
     * Leaves the player's current guild (leaders must transfer or disband instead).
     */
    public boolean leaveGuild(@NotNull Player player) {
        Guild guild = getPlayerGuild(player.getUniqueId());
        if (guild == null) {
            plugin.getMessageService().sendKey(player, "guild.not_in_guild");
            return false;
        }
        if (guild.isLeader(player.getUniqueId())) {
            plugin.getMessageService().sendKey(player, "guild.leader_cannot_leave");
            return false;
        }
        guild.removeMember(player.getUniqueId());
        playerToGuild.remove(player.getUniqueId());
        guildChatToggled.remove(player.getUniqueId());
        deleteMemberAsync(guild.getId(), player.getUniqueId());
        saveGuildAsync(guild);

        plugin.getMessageService().sendKey(player, "guild.left",
                Placeholder.unparsed("name", guild.getName()));
        for (Player online : guild.getOnlineMembers()) {
            plugin.getMessageService().sendKey(online, "guild.member_left",
                    Placeholder.unparsed("player", player.getName()));
        }
        plugin.getScoreboardManager().updatePlayer(player);
        return true;
    }

    /*
     * Kicks a lower-ranked member from the guild.
     */
    public boolean kickMember(@NotNull Player actor, @NotNull UUID targetUuid) {
        Guild guild = getPlayerGuild(actor.getUniqueId());
        if (guild == null) {
            plugin.getMessageService().sendKey(actor, "guild.not_in_guild");
            return false;
        }
        GuildMember actorMem = guild.getMember(actor.getUniqueId());
        GuildMember targetMem = guild.getMember(targetUuid);
        if (actorMem == null || targetMem == null) {
            plugin.getMessageService().sendKey(actor, "guild.target_not_member");
            return false;
        }
        if (!guild.hasPermission(actor.getUniqueId(), GuildPermission.KICK)
                || actorMem.getRole().getLevel() <= targetMem.getRole().getLevel()) {
            plugin.getMessageService().sendKey(actor, "guild.no_role_permission");
            return false;
        }
        guild.removeMember(targetUuid);
        playerToGuild.remove(targetUuid);
        guildChatToggled.remove(targetUuid);
        deleteMemberAsync(guild.getId(), targetUuid);
        saveGuildAsync(guild);

        plugin.getMessageService().sendKey(actor, "guild.member_kicked",
                Placeholder.unparsed("player", targetMem.getPlayerName()));
        Player targetOnline = Bukkit.getPlayer(targetUuid);
        if (targetOnline != null && targetOnline.isOnline()) {
            plugin.getMessageService().sendKey(targetOnline, "guild.you_were_kicked",
                    Placeholder.unparsed("name", guild.getName()));
            plugin.getScoreboardManager().updatePlayer(targetOnline);
        }
        return true;
    }

    /*
     * Promotes a lower-ranked guild member by one tier (up to Officer).
     */
    public boolean promoteMember(@NotNull Player actor, @NotNull UUID targetUuid) {
        Guild guild = getPlayerGuild(actor.getUniqueId());
        if (guild == null) {
            plugin.getMessageService().sendKey(actor, "guild.not_in_guild");
            return false;
        }
        GuildMember actorMem = guild.getMember(actor.getUniqueId());
        GuildMember targetMem = guild.getMember(targetUuid);
        if (actorMem == null || targetMem == null) {
            plugin.getMessageService().sendKey(actor, "guild.target_not_member");
            return false;
        }
        GuildRole next = targetMem.getRole().nextHigher();
        if (!guild.hasPermission(actor.getUniqueId(), GuildPermission.MANAGE_RANKS)
                || next == GuildRole.LEADER
                || actorMem.getRole().getLevel() <= targetMem.getRole().getLevel()
                || next.getLevel() >= actorMem.getRole().getLevel()) {
            plugin.getMessageService().sendKey(actor, "guild.no_role_permission");
            return false;
        }
        targetMem.setRole(next);
        saveGuildAsync(guild);
        plugin.getMessageService().sendKey(actor, "guild.member_promoted",
                Placeholder.unparsed("player", targetMem.getPlayerName()),
                Placeholder.unparsed("role", plugin.getLanguageManager().getRaw(next.getLangKey(), actor)));
        return true;
    }

    /*
     * Demotes a lower-ranked guild member by one tier.
     */
    public boolean demoteMember(@NotNull Player actor, @NotNull UUID targetUuid) {
        Guild guild = getPlayerGuild(actor.getUniqueId());
        if (guild == null) {
            plugin.getMessageService().sendKey(actor, "guild.not_in_guild");
            return false;
        }
        GuildMember actorMem = guild.getMember(actor.getUniqueId());
        GuildMember targetMem = guild.getMember(targetUuid);
        if (actorMem == null || targetMem == null) {
            plugin.getMessageService().sendKey(actor, "guild.target_not_member");
            return false;
        }
        GuildRole prev = targetMem.getRole().nextLower();
        if (!guild.hasPermission(actor.getUniqueId(), GuildPermission.MANAGE_RANKS)
                || actorMem.getRole().getLevel() <= targetMem.getRole().getLevel()
                || prev == targetMem.getRole()) {
            plugin.getMessageService().sendKey(actor, "guild.no_role_permission");
            return false;
        }
        targetMem.setRole(prev);
        saveGuildAsync(guild);
        plugin.getMessageService().sendKey(actor, "guild.member_demoted",
                Placeholder.unparsed("player", targetMem.getPlayerName()),
                Placeholder.unparsed("role", plugin.getLanguageManager().getRaw(prev.getLangKey(), actor)));
        return true;
    }

    /*
     * Transfers guild leadership from the current Leader to another member.
     */
    public boolean transferLeadership(@NotNull Player leader, @NotNull UUID targetUuid) {
        Guild guild = getPlayerGuild(leader.getUniqueId());
        if (guild == null) {
            plugin.getMessageService().sendKey(leader, "guild.not_in_guild");
            return false;
        }
        if (!guild.isLeader(leader.getUniqueId())) {
            plugin.getMessageService().sendKey(leader, "guild.leader_only");
            return false;
        }
        GuildMember targetMem = guild.getMember(targetUuid);
        if (targetMem == null || targetUuid.equals(leader.getUniqueId())) {
            plugin.getMessageService().sendKey(leader, "guild.target_not_member");
            return false;
        }
        guild.transferLeadership(targetUuid, targetMem.getPlayerName());
        saveGuildAsync(guild);
        for (Player online : guild.getOnlineMembers()) {
            plugin.getMessageService().sendKey(online, "guild.leadership_transferred",
                    Placeholder.unparsed("player", targetMem.getPlayerName()));
        }
        return true;
    }

    /*
     * Deposits primary currency from the player into the guild bank.
     */
    public boolean depositMoney(@NotNull Player player, double amount) {
        Guild guild = getPlayerGuild(player.getUniqueId());
        if (guild == null) {
            plugin.getMessageService().sendKey(player, "guild.not_in_guild");
            return false;
        }
        if (amount <= 0.0 || Double.isNaN(amount) || Double.isInfinite(amount)) {
            plugin.getMessageService().sendKey(player, "general.invalid_input");
            return false;
        }
        CurrencyDefinition cur = plugin.getEconomyManager().getPrimaryCurrency();
        if (!plugin.getEconomyManager().withdraw(player.getUniqueId(), player.getName(), cur.id(), amount)) {
            plugin.getMessageService().sendKey(player, "guild.insufficient_money",
                    Placeholder.unparsed("amount", cur.format(amount)));
            return false;
        }
        guild.setBalance(guild.getBalance() + amount);
        GuildMember mem = guild.getMember(player.getUniqueId());
        if (mem != null) {
            mem.addDonatedMoney(amount);
        }
        saveGuildAsync(guild);
        plugin.getMessageService().sendKey(player, "guild.bank_deposited",
                Placeholder.unparsed("amount", cur.format(amount)),
                Placeholder.unparsed("balance", cur.format(guild.getBalance())));
        return true;
    }

    /*
     * Withdraws primary currency from the guild bank to an authorized member.
     */
    public boolean withdrawMoney(@NotNull Player player, double amount) {
        Guild guild = getPlayerGuild(player.getUniqueId());
        if (guild == null) {
            plugin.getMessageService().sendKey(player, "guild.not_in_guild");
            return false;
        }
        if (!guild.hasPermission(player.getUniqueId(), GuildPermission.WITHDRAW_BANK)) {
            plugin.getMessageService().sendKey(player, "guild.no_role_permission");
            return false;
        }
        if (amount <= 0.0 || Double.isNaN(amount) || Double.isInfinite(amount)) {
            plugin.getMessageService().sendKey(player, "general.invalid_input");
            return false;
        }
        CurrencyDefinition cur = plugin.getEconomyManager().getPrimaryCurrency();
        if (guild.getBalance() + 0.0001 < amount) {
            plugin.getMessageService().sendKey(player, "guild.bank_insufficient",
                    Placeholder.unparsed("balance", cur.format(guild.getBalance())));
            return false;
        }
        guild.setBalance(guild.getBalance() - amount);
        plugin.getEconomyManager().deposit(player.getUniqueId(), player.getName(), cur.id(), amount);
        saveGuildAsync(guild);
        plugin.getMessageService().sendKey(player, "guild.bank_withdrawn",
                Placeholder.unparsed("amount", cur.format(amount)),
                Placeholder.unparsed("balance", cur.format(guild.getBalance())));
        return true;
    }

    /*
     * Awards Guild EXP exclusively from Daily Quest completions (returns false if player has no Guild).
     */
    public boolean awardQuestExp(@NotNull Player player, long amount) {
        if (amount <= 0L) {
            return getPlayerGuild(player.getUniqueId()) != null;
        }
        Guild guild = getPlayerGuild(player.getUniqueId());
        if (guild == null) {
            return false;
        }
        GuildMember mem = guild.getMember(player.getUniqueId());
        if (mem != null) {
            mem.addDonatedExp(amount);
        }
        awardGuildExpDirect(guild, amount);
        return true;
    }

    /*
     * Adds Guild EXP directly to a guild (from Daily Quests or Guild Ranked victories) up to MAX_LEVEL (25).
     */
    public void awardGuildExpDirect(@NotNull Guild guild, long amount) {
        if (amount <= 0L) {
            return;
        }
        guild.addTotalExpEarned(amount);
        if (guild.getTier() >= Guild.MAX_LEVEL) {
            saveGuildAsync(guild);
            return;
        }
        guild.setExp(guild.getExp() + amount);
        int oldTier = guild.getTier();
        while (guild.getTier() < Guild.MAX_LEVEL) {
            long req = guild.getRequiredExpForNextTier();
            if (req <= 0L || guild.getExp() < req) {
                break;
            }
            guild.setExp(guild.getExp() - req);
            guild.setTier(guild.getTier() + 1);
        }
        if (guild.getTier() >= Guild.MAX_LEVEL) {
            guild.setExp(0L);
        }
        saveGuildAsync(guild);
        if (guild.getTier() > oldTier) {
            for (Player online : guild.getOnlineMembers()) {
                plugin.getMessageService().sendKey(online, "guild.tier_up",
                        Placeholder.unparsed("tier", String.valueOf(guild.getTier())));
                plugin.getTabNametagManager().updatePlayer(online);
            }
        }
    }

    /*
     * Result payload returned by Guild Benefit updates for inline dialog feedback.
     */
    public record CosmeticResult(boolean success, @NotNull String feedbackMiniMessage) {
    }

    /*
     * Updates a guild benefit option and sends status feedback to chat.
     */
    public boolean setCosmetic(@NotNull Player player, @NotNull String kind, @NotNull String value) {
        return setCosmetic(player, kind, value, true).success();
    }

    /*
     * Updates a guild benefit option if the guild has unlocked the required Level,
     * optionally returning inline MiniMessage feedback for dialogs without spamming chat.
     */
    public @NotNull CosmeticResult setCosmetic(@NotNull Player player,
                                               @NotNull String kind,
                                               @NotNull String value,
                                               boolean sendToChat) {
        Guild guild = getPlayerGuild(player.getUniqueId());
        if (guild == null) {
            if (sendToChat) {
                plugin.getMessageService().sendKey(player, "guild.not_in_guild");
            }
            return new CosmeticResult(false, plugin.getLanguageManager().getRaw("dialog.guild_benefit_no_guild", player));
        }
        if (!guild.hasPermission(player.getUniqueId(), GuildPermission.MANAGE_SETTINGS)) {
            if (sendToChat) {
                plugin.getMessageService().sendKey(player, "guild.no_role_permission");
            }
            return new CosmeticResult(false, plugin.getLanguageManager().getRaw("dialog.guild_benefit_no_perm", player));
        }
        int requiredTier = switch (kind.toLowerCase(Locale.ROOT)) {
            case "color" -> 2;
            case "emblem" -> 3;
            case "particle" -> 5;
            case "gradient" -> 7;
            case "killeffect" -> 10;
            default -> 999;
        };
        if (guild.getTier() < requiredTier) {
            if (sendToChat) {
                plugin.getMessageService().sendKey(player, "guild.cosmetic_locked",
                        Placeholder.unparsed("tier", String.valueOf(requiredTier)));
            }
            String msg = plugin.getLanguageManager().getRaw("dialog.guild_benefit_locked_fb", player)
                    .replace("<req>", String.valueOf(requiredTier))
                    .replace("<tier>", String.valueOf(guild.getTier()));
            return new CosmeticResult(false, msg);
        }
        switch (kind.toLowerCase(Locale.ROOT)) {
            case "color" -> {
                guild.setTagColor(value);
                guild.setTagGradient("NONE");
            }
            case "emblem" -> guild.setEmblem("NONE".equalsIgnoreCase(value) ? "" : value);
            case "particle" -> guild.setParticleEffect(value);
            case "gradient" -> guild.setTagGradient(value);
            case "killeffect" -> guild.setKillEffect(value);
            default -> {
                return new CosmeticResult(false, "");
            }
        }
        saveGuildAsync(guild);
        for (Player online : guild.getOnlineMembers()) {
            plugin.getTabNametagManager().updatePlayer(online);
        }
        if (sendToChat) {
            plugin.getMessageService().sendKey(player, "guild.cosmetic_updated",
                    Placeholder.unparsed("value", value));
        }
        String okMsg = plugin.getLanguageManager().getRaw("dialog.guild_benefit_equipped_fb", player)
                .replace("<value>", value);
        return new CosmeticResult(true, okMsg);
    }

    /*
     * Renders subtle Guild Tier 5+ cosmetic particle auras for members who keep auras enabled.
     */
    private void tickCosmeticAuras() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!player.isOnline() || plugin.getVanishManager().isVanished(player.getUniqueId())) {
                continue;
            }
            Guild guild = getPlayerGuild(player.getUniqueId());
            if (guild == null || guild.getTier() < 5 || "NONE".equalsIgnoreCase(guild.getParticleEffect())) {
                continue;
            }
            PlayerData pd = plugin.getPlayerDataManager().get(player.getUniqueId());
            if (pd != null && !pd.isGuildParticlesEnabled()) {
                continue;
            }
            Particle particle = switch (guild.getParticleEffect().toUpperCase(Locale.ROOT)) {
                case "FLAME" -> Particle.FLAME;
                case "ENCHANT" -> Particle.ENCHANT;
                case "CHERRY" -> Particle.CHERRY_LEAVES;
                case "SOUL" -> Particle.SOUL_FIRE_FLAME;
                case "END_ROD" -> Particle.END_ROD;
                default -> null;
            };
            if (particle != null) {
                player.getWorld().spawnParticle(particle, player.getLocation().add(0.0, 0.25, 0.0), 3, 0.35, 0.1, 0.35, 0.01);
            }
        }
    }

    /*
     * Redirects legacy /guild exp command to inform players that Guild EXP is earned via /quest.
     */
    public boolean depositExp(@NotNull Player player, int points) {
        plugin.getMessageService().sendKey(player, "guild.exp_quest_only");
        return false;
    }

    /*
     * Purchases one extra member slot using guild bank funds.
     */
    public boolean upgradeMemberSlot(@NotNull Player player) {
        Guild guild = getPlayerGuild(player.getUniqueId());
        if (guild == null) {
            plugin.getMessageService().sendKey(player, "guild.not_in_guild");
            return false;
        }
        if (!guild.hasPermission(player.getUniqueId(), GuildPermission.UPGRADE_SLOTS)) {
            plugin.getMessageService().sendKey(player, "guild.no_role_permission");
            return false;
        }
        double cost = getExtraSlotCost();
        CurrencyDefinition cur = plugin.getEconomyManager().getPrimaryCurrency();
        if (guild.getBalance() + 0.0001 < cost) {
            plugin.getMessageService().sendKey(player, "guild.bank_insufficient",
                    Placeholder.unparsed("balance", cur.format(guild.getBalance())));
            return false;
        }
        guild.setBalance(guild.getBalance() - cost);
        guild.setExtraMemberSlots(guild.getExtraMemberSlots() + 1);
        saveGuildAsync(guild);
        plugin.getMessageService().sendKey(player, "guild.slot_upgraded",
                Placeholder.unparsed("max", String.valueOf(guild.getMaxMembers())));
        return true;
    }

    /*
     * Saves the guild home location persistently.
     */
    public boolean setHome(@NotNull Player player) {
        Guild guild = getPlayerGuild(player.getUniqueId());
        if (guild == null) {
            plugin.getMessageService().sendKey(player, "guild.not_in_guild");
            return false;
        }
        if (!guild.hasPermission(player.getUniqueId(), GuildPermission.SET_HOME)) {
            plugin.getMessageService().sendKey(player, "guild.no_role_permission");
            return false;
        }
        guild.setHomeLocation(player.getLocation());
        saveGuildAsync(guild);
        plugin.getMessageService().sendKey(player, "guild.home_set");
        return true;
    }

    /*
     * Teleports a guild member to their guild home using configurable warmup.
     */
    public void teleportHome(@NotNull Player player) {
        Guild guild = getPlayerGuild(player.getUniqueId());
        if (guild == null) {
            plugin.getMessageService().sendKey(player, "guild.not_in_guild");
            return;
        }
        Location dest = guild.getHomeLocation();
        if (dest == null) {
            plugin.getMessageService().sendKey(player, "guild.home_not_set");
            return;
        }
        int warmup = Math.max(0, plugin.getConfig().getInt("guild.home-warmup-seconds", 5));
        plugin.getTeleportManager().teleportWithWarmup(player, dest, warmup);
    }

    /*
     * Updates guild MOTD and persists asynchronously.
     */
    public void setMotd(@NotNull Player player, @NotNull String motd) {
        Guild guild = getPlayerGuild(player.getUniqueId());
        if (guild == null) {
            plugin.getMessageService().sendKey(player, "guild.not_in_guild");
            return;
        }
        if (!guild.hasPermission(player.getUniqueId(), GuildPermission.MANAGE_SETTINGS)) {
            plugin.getMessageService().sendKey(player, "guild.no_role_permission");
            return;
        }
        guild.setMotd(motd.length() > 160 ? motd.substring(0, 160) : motd);
        saveGuildAsync(guild);
        plugin.getMessageService().sendKey(player, "guild.motd_updated");
    }

    /*
     * Toggles guild friendly fire setting.
     */
    public void toggleFriendlyFire(@NotNull Player player) {
        Guild guild = getPlayerGuild(player.getUniqueId());
        if (guild == null) {
            plugin.getMessageService().sendKey(player, "guild.not_in_guild");
            return;
        }
        if (!guild.hasPermission(player.getUniqueId(), GuildPermission.MANAGE_SETTINGS)) {
            plugin.getMessageService().sendKey(player, "guild.no_role_permission");
            return;
        }
        guild.setFriendlyFire(!guild.isFriendlyFire());
        saveGuildAsync(guild);
        plugin.getMessageService().sendKey(player, "guild.friendly_fire_state",
                Placeholder.unparsed("state", guild.isFriendlyFire() ? "ON" : "OFF"));
    }

    /*
     * Toggles guild open-join recruitment mode.
     */
    public void toggleOpenJoin(@NotNull Player player) {
        Guild guild = getPlayerGuild(player.getUniqueId());
        if (guild == null) {
            plugin.getMessageService().sendKey(player, "guild.not_in_guild");
            return;
        }
        if (!guild.hasPermission(player.getUniqueId(), GuildPermission.MANAGE_SETTINGS)) {
            plugin.getMessageService().sendKey(player, "guild.no_role_permission");
            return;
        }
        guild.setOpenJoin(!guild.isOpenJoin());
        saveGuildAsync(guild);
        plugin.getMessageService().sendKey(player, "guild.open_join_state",
                Placeholder.unparsed("state", guild.isOpenJoin() ? "ON" : "OFF"));
    }

    /*
     * Requests or accepts a mutual alliance with another guild.
     */
    public void requestAlly(@NotNull Player player, @NotNull String targetQuery) {
        Guild guild = getPlayerGuild(player.getUniqueId());
        if (guild == null) {
            plugin.getMessageService().sendKey(player, "guild.not_in_guild");
            return;
        }
        if (!guild.hasPermission(player.getUniqueId(), GuildPermission.MANAGE_DIPLOMACY)) {
            plugin.getMessageService().sendKey(player, "guild.no_role_permission");
            return;
        }
        Guild other = findGuild(targetQuery);
        if (other == null || other.getId().equals(guild.getId())) {
            plugin.getMessageService().sendKey(player, "guild.not_found", Placeholder.unparsed("guild", targetQuery));
            return;
        }
        if (guild.hasPendingAllyRequest(other.getId())) {
            guild.addAlly(other.getId());
            other.addAlly(guild.getId());
            saveRelationAsync(guild.getId(), other.getId(), "ALLY");
            saveRelationAsync(other.getId(), guild.getId(), "ALLY");
            for (Player online : guild.getOnlineMembers()) {
                plugin.getMessageService().sendKey(online, "guild.ally_formed", Placeholder.unparsed("guild", other.getName()));
            }
            for (Player online : other.getOnlineMembers()) {
                plugin.getMessageService().sendKey(online, "guild.ally_formed", Placeholder.unparsed("guild", guild.getName()));
            }
            return;
        }
        other.addPendingAllyRequest(guild.getId(), 180);
        plugin.getMessageService().sendKey(player, "guild.ally_requested", Placeholder.unparsed("guild", other.getName()));
        Player otherLeader = Bukkit.getPlayer(other.getLeaderUuid());
        if (otherLeader != null && otherLeader.isOnline()) {
            plugin.getMessageService().sendKey(otherLeader, "guild.ally_incoming",
                    Placeholder.unparsed("tag", guild.getTag()),
                    Placeholder.unparsed("guild", guild.getName()));
        }
    }

    /*
     * Marks another guild as a rival.
     */
    public void setRival(@NotNull Player player, @NotNull String targetQuery) {
        Guild guild = getPlayerGuild(player.getUniqueId());
        if (guild == null) {
            plugin.getMessageService().sendKey(player, "guild.not_in_guild");
            return;
        }
        if (!guild.hasPermission(player.getUniqueId(), GuildPermission.MANAGE_DIPLOMACY)) {
            plugin.getMessageService().sendKey(player, "guild.no_role_permission");
            return;
        }
        Guild other = findGuild(targetQuery);
        if (other == null || other.getId().equals(guild.getId())) {
            plugin.getMessageService().sendKey(player, "guild.not_found", Placeholder.unparsed("guild", targetQuery));
            return;
        }
        guild.addRival(other.getId());
        other.removeAlly(guild.getId());
        saveRelationAsync(guild.getId(), other.getId(), "RIVAL");
        deleteRelationAsync(other.getId(), guild.getId());
        plugin.getMessageService().sendKey(player, "guild.rival_set", Placeholder.unparsed("guild", other.getName()));
    }

    /*
     * Clears an existing ally or rival relation with another guild.
     */
    public void removeRelation(@NotNull Player player, @NotNull String targetQuery) {
        Guild guild = getPlayerGuild(player.getUniqueId());
        if (guild == null) {
            plugin.getMessageService().sendKey(player, "guild.not_in_guild");
            return;
        }
        if (!guild.hasPermission(player.getUniqueId(), GuildPermission.MANAGE_DIPLOMACY)) {
            plugin.getMessageService().sendKey(player, "guild.no_role_permission");
            return;
        }
        Guild other = findGuild(targetQuery);
        if (other == null) {
            plugin.getMessageService().sendKey(player, "guild.not_found", Placeholder.unparsed("guild", targetQuery));
            return;
        }
        guild.removeAlly(other.getId());
        guild.removeRival(other.getId());
        other.removeAlly(guild.getId());
        deleteRelationAsync(guild.getId(), other.getId());
        deleteRelationAsync(other.getId(), guild.getId());
        plugin.getMessageService().sendKey(player, "guild.relation_cleared", Placeholder.unparsed("guild", other.getName()));
    }

    /*
     * Toggles Guild Chat channel routing for a guild member.
     */
    public boolean toggleGuildChat(@NotNull Player player) {
        if (getPlayerGuild(player.getUniqueId()) == null) {
            plugin.getMessageService().sendKey(player, "guild.not_in_guild");
            return false;
        }
        boolean active;
        if (guildChatToggled.contains(player.getUniqueId())) {
            guildChatToggled.remove(player.getUniqueId());
            active = false;
        } else {
            guildChatToggled.add(player.getUniqueId());
            active = true;
        }
        plugin.getMessageService().sendKey(player, "guild.chat_toggle",
                Placeholder.unparsed("state", active ? "ON" : "OFF"));
        return active;
    }

    /*
     * Broadcasts a message to all online members of the sender's guild.
     */
    public void sendGuildChat(@NotNull Player sender, @NotNull String message) {
        Guild guild = getPlayerGuild(sender.getUniqueId());
        if (guild == null) {
            plugin.getMessageService().sendKey(sender, "guild.not_in_guild");
            return;
        }
        String raw = "<#FFB703>[Guild " + TextUtil.escape(guild.getTag()) + "]</#FFB703> "
                + "<#FFFFF0>" + TextUtil.escape(sender.getName()) + "</#FFFFF0> <gray>▷</gray> "
                + "<white>" + TextUtil.escape(message) + "</white>";
        for (Player online : guild.getOnlineMembers()) {
            plugin.getMessageService().sendRaw(online, raw);
        }
    }

    /*
     * Sends a highlighted Guild Alert announcement to all online guild members.
     */
    public void sendGuildAlert(@NotNull Player sender, @NotNull String message) {
        Guild guild = getPlayerGuild(sender.getUniqueId());
        if (guild == null) {
            plugin.getMessageService().sendKey(sender, "guild.not_in_guild");
            return;
        }
        if (!guild.hasPermission(sender.getUniqueId(), GuildPermission.SEND_ALERT)) {
            plugin.getMessageService().sendKey(sender, "guild.no_role_permission");
            return;
        }
        for (Player online : guild.getOnlineMembers()) {
            plugin.getMessageService().sendKey(online, "guild.alert_format",
                    Placeholder.unparsed("tag", guild.getTag()),
                    Placeholder.unparsed("sender", sender.getName()),
                    Placeholder.unparsed("message", message));
        }
    }

    /*
     * Records a PvP kill and death onto respective member and guild counters.
     */
    public void recordPvpKill(@Nullable Player killer, @NotNull Player victim) {
        Guild victimGuild = getPlayerGuild(victim.getUniqueId());
        if (victimGuild != null) {
            GuildMember vm = victimGuild.getMember(victim.getUniqueId());
            if (vm != null) {
                vm.incrementDeaths();
                victimGuild.recomputeKillsAndDeaths();
                saveGuildAsync(victimGuild);
            }
        }
        if (killer != null && !killer.getUniqueId().equals(victim.getUniqueId())) {
            Guild killerGuild = getPlayerGuild(killer.getUniqueId());
            if (killerGuild != null) {
                GuildMember km = killerGuild.getMember(killer.getUniqueId());
                if (km != null) {
                    km.incrementKills();
                    killerGuild.recomputeKillsAndDeaths();
                    saveGuildAsync(killerGuild);
                }
            }
        }
    }

    /*
     * Updates cached member username and displays the guild MOTD upon joining.
     */
    public void handlePlayerJoin(@NotNull Player player) {
        Guild guild = getPlayerGuild(player.getUniqueId());
        if (guild == null) {
            return;
        }
        GuildMember mem = guild.getMember(player.getUniqueId());
        if (mem != null) {
            mem.setPlayerName(player.getName());
        }
        if (!guild.getMotd().isBlank()) {
            player.getScheduler().runDelayed(plugin, task -> plugin.getMessageService().sendKey(
                    player, "guild.motd_display",
                    Placeholder.unparsed("tag", guild.getTag()),
                    Placeholder.unparsed("motd", guild.getMotd())), null, 30L);
        }
    }

    /*
     * Registers a guild and all its member mappings into memory caches.
     */
    private void registerInCache(@NotNull Guild guild) {
        guildsById.put(guild.getId(), guild);
        guildsByTag.put(guild.getTag().toLowerCase(Locale.ROOT), guild);
        guildsByName.put(guild.getName().toLowerCase(Locale.ROOT), guild);
        for (UUID memberUuid : guild.getMembersMap().keySet()) {
            playerToGuild.put(memberUuid, guild.getId());
        }
    }

    /*
     * Unregisters a disbanded guild and clears all member mappings from caches.
     */
    private void unregisterFromCache(@NotNull Guild guild) {
        guildsById.remove(guild.getId());
        guildsByTag.remove(guild.getTag().toLowerCase(Locale.ROOT));
        guildsByName.remove(guild.getName().toLowerCase(Locale.ROOT));
        for (UUID memberUuid : guild.getMembersMap().keySet()) {
            playerToGuild.remove(memberUuid);
            guildChatToggled.remove(memberUuid);
        }
    }

    /*
     * Persists guild metadata and all member records asynchronously to SQL.
     */
    public void saveGuildAsync(@NotNull Guild g) {
        String perms = g.serializeRolePermissions();
        List<GuildMember> snapshot = new ArrayList<>(g.getMembersMap().values());
        db.executeAsync(conn -> {
            String guildSql = db.isMysql()
                    ? """
                    INSERT INTO %sguilds (
                        id, name, tag, leader_uuid, leader_name, tier, exp, total_exp, balance,
                        kills, deaths, home_world, home_x, home_y, home_z, home_yaw, home_pitch,
                        motd, friendly_fire, open_join, extra_slots, role_perms, created_at,
                        tag_color, emblem, particle_effect, tag_gradient, kill_effect
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    ON DUPLICATE KEY UPDATE
                        name=VALUES(name), tag=VALUES(tag), leader_uuid=VALUES(leader_uuid), leader_name=VALUES(leader_name),
                        tier=VALUES(tier), exp=VALUES(exp), total_exp=VALUES(total_exp), balance=VALUES(balance),
                        kills=VALUES(kills), deaths=VALUES(deaths), home_world=VALUES(home_world),
                        home_x=VALUES(home_x), home_y=VALUES(home_y), home_z=VALUES(home_z),
                        home_yaw=VALUES(home_yaw), home_pitch=VALUES(home_pitch), motd=VALUES(motd),
                        friendly_fire=VALUES(friendly_fire), open_join=VALUES(open_join),
                        extra_slots=VALUES(extra_slots), role_perms=VALUES(role_perms),
                        tag_color=VALUES(tag_color), emblem=VALUES(emblem), particle_effect=VALUES(particle_effect),
                        tag_gradient=VALUES(tag_gradient), kill_effect=VALUES(kill_effect)
                    """.formatted(db.getPrefix())
                    : """
                    INSERT OR REPLACE INTO %sguilds (
                        id, name, tag, leader_uuid, leader_name, tier, exp, total_exp, balance,
                        kills, deaths, home_world, home_x, home_y, home_z, home_yaw, home_pitch,
                        motd, friendly_fire, open_join, extra_slots, role_perms, created_at,
                        tag_color, emblem, particle_effect, tag_gradient, kill_effect
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """.formatted(db.getPrefix());
            try (PreparedStatement ps = conn.prepareStatement(guildSql)) {
                ps.setString(1, g.getId().toString());
                ps.setString(2, g.getName());
                ps.setString(3, g.getTag());
                ps.setString(4, g.getLeaderUuid().toString());
                ps.setString(5, g.getLeaderName());
                ps.setInt(6, g.getTier());
                ps.setLong(7, g.getExp());
                ps.setLong(8, g.getTotalExpEarned());
                ps.setDouble(9, g.getBalance());
                ps.setLong(10, g.getKills());
                ps.setLong(11, g.getDeaths());
                ps.setString(12, g.getHomeWorld());
                ps.setDouble(13, g.getHomeX());
                ps.setDouble(14, g.getHomeY());
                ps.setDouble(15, g.getHomeZ());
                ps.setFloat(16, g.getHomeYaw());
                ps.setFloat(17, g.getHomePitch());
                ps.setString(18, g.getMotd());
                ps.setBoolean(19, g.isFriendlyFire());
                ps.setBoolean(20, g.isOpenJoin());
                ps.setInt(21, g.getExtraMemberSlots());
                ps.setString(22, perms);
                ps.setLong(23, g.getCreatedAt());
                ps.setString(24, g.getTagColor());
                ps.setString(25, g.getEmblem());
                ps.setString(26, g.getParticleEffect());
                ps.setString(27, g.getTagGradient());
                ps.setString(28, g.getKillEffect());
                ps.executeUpdate();
            }

            String memSql = db.isMysql()
                    ? """
                    INSERT INTO %sguild_members (guild_id, player_uuid, player_name, role, joined_at, donated_money, donated_exp, kills, deaths)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    ON DUPLICATE KEY UPDATE player_name=VALUES(player_name), role=VALUES(role),
                        donated_money=VALUES(donated_money), donated_exp=VALUES(donated_exp),
                        kills=VALUES(kills), deaths=VALUES(deaths)
                    """.formatted(db.getPrefix())
                    : "INSERT OR REPLACE INTO " + db.getPrefix()
                    + "guild_members (guild_id, player_uuid, player_name, role, joined_at, donated_money, donated_exp, kills, deaths) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";
            try (PreparedStatement ps = conn.prepareStatement(memSql)) {
                for (GuildMember m : snapshot) {
                    ps.setString(1, g.getId().toString());
                    ps.setString(2, m.getPlayerUuid().toString());
                    ps.setString(3, m.getPlayerName());
                    ps.setString(4, m.getRole().name());
                    ps.setLong(5, m.getJoinedAt());
                    ps.setDouble(6, m.getDonatedMoney());
                    ps.setLong(7, m.getDonatedExp());
                    ps.setLong(8, m.getKills());
                    ps.setLong(9, m.getDeaths());
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        });
    }

    /*
     * Deletes a single guild member row asynchronously.
     */
    private void deleteMemberAsync(@NotNull UUID guildId, @NotNull UUID playerUuid) {
        db.executeAsync(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "DELETE FROM " + db.getPrefix() + "guild_members WHERE guild_id = ? AND player_uuid = ?")) {
                ps.setString(1, guildId.toString());
                ps.setString(2, playerUuid.toString());
                ps.executeUpdate();
            }
        });
    }

    /*
     * Deletes an entire disbanded guild and all dependent member/relation rows asynchronously.
     */
    private void deleteGuildAsync(@NotNull UUID guildId) {
        db.executeAsync(conn -> {
            String id = guildId.toString();
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM " + db.getPrefix() + "guilds WHERE id = ?")) {
                ps.setString(1, id);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM " + db.getPrefix() + "guild_members WHERE guild_id = ?")) {
                ps.setString(1, id);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "DELETE FROM " + db.getPrefix() + "guild_relations WHERE guild_id = ? OR target_guild_id = ?")) {
                ps.setString(1, id);
                ps.setString(2, id);
                ps.executeUpdate();
            }
        });
    }

    /*
     * Persists a guild diplomacy relation asynchronously.
     */
    private void saveRelationAsync(@NotNull UUID guildId, @NotNull UUID targetId, @NotNull String type) {
        db.executeAsync(conn -> {
            String sql = db.isMysql()
                    ? "INSERT INTO " + db.getPrefix() + "guild_relations (guild_id, target_guild_id, relation_type) VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE relation_type=VALUES(relation_type)"
                    : "INSERT OR REPLACE INTO " + db.getPrefix() + "guild_relations (guild_id, target_guild_id, relation_type) VALUES (?, ?, ?)";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, guildId.toString());
                ps.setString(2, targetId.toString());
                ps.setString(3, type);
                ps.executeUpdate();
            }
        });
    }

    /*
     * Deletes a guild diplomacy relation asynchronously.
     */
    private void deleteRelationAsync(@NotNull UUID guildId, @NotNull UUID targetId) {
        db.executeAsync(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "DELETE FROM " + db.getPrefix() + "guild_relations WHERE guild_id = ? AND target_guild_id = ?")) {
                ps.setString(1, guildId.toString());
                ps.setString(2, targetId.toString());
                ps.executeUpdate();
            }
        });
    }

    /*
     * Computes exact total vanilla experience points currently held by a player.
     */
    public static int calculateTotalExp(@NotNull Player player) {
        int level = player.getLevel();
        int base;
        if (level <= 16) {
            base = level * level + 6 * level;
        } else if (level <= 31) {
            base = (int) Math.round(2.5 * level * level - 40.5 * level + 360.0);
        } else {
            base = (int) Math.round(4.5 * level * level - 162.5 * level + 2220.0);
        }
        return Math.max(0, base + Math.round(player.getExp() * player.getExpToLevel()));
    }
}
