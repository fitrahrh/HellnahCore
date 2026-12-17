package com.harukiyu.hellnahcore.guild;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/*
 * Core Survival Guild model supporting tiers, EXP progression, guild bank,
 * persistent guild home, customizable MOTD, friendly-fire toggle, and allies/rivals.
 */
public final class Guild {

    public static final int MAX_LEVEL = 25;
    public static final int DEFAULT_MAX_MEMBERS = 16;

    private final UUID id;
    private String name;
    private String tag;
    private UUID leaderUuid;
    private String leaderName;
    private int tier;
    private long exp;
    private long totalExpEarned;
    private double balance;
    private long kills;
    private long deaths;
    private @Nullable String homeWorld;
    private double homeX;
    private double homeY;
    private double homeZ;
    private float homeYaw;
    private float homePitch;
    private String motd;
    private boolean friendlyFire;
    private boolean openJoin;
    private int extraMemberSlots;
    private String tagColor = "GOLD";
    private String emblem = "";
    private String particleEffect = "NONE";
    private String tagGradient = "NONE";
    private String killEffect = "NONE";
    private final long createdAt;

    private final Map<UUID, GuildMember> members = new ConcurrentHashMap<>();
    private final Map<GuildRole, Set<GuildPermission>> rolePermissions = new ConcurrentHashMap<>();
    private final Map<UUID, Long> pendingInvites = new ConcurrentHashMap<>();
    private final Set<UUID> allies = ConcurrentHashMap.newKeySet();
    private final Set<UUID> rivals = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Long> pendingAllyRequests = new ConcurrentHashMap<>();

    /*
     * Constructs a Guild instance with full persisted state.
     */
    public Guild(@NotNull UUID id,
                 @NotNull String name,
                 @NotNull String tag,
                 @NotNull UUID leaderUuid,
                 @NotNull String leaderName,
                 int tier,
                 long exp,
                 long totalExpEarned,
                 double balance,
                 long kills,
                 long deaths,
                 @Nullable String homeWorld,
                 double homeX,
                 double homeY,
                 double homeZ,
                 float homeYaw,
                 float homePitch,
                 @Nullable String motd,
                 boolean friendlyFire,
                 boolean openJoin,
                 int extraMemberSlots,
                 long createdAt) {
        this.id = id;
        this.name = name;
        this.tag = tag;
        this.leaderUuid = leaderUuid;
        this.leaderName = leaderName;
        this.tier = Math.max(1, tier);
        this.exp = Math.max(0L, exp);
        this.totalExpEarned = Math.max(0L, totalExpEarned);
        this.balance = Math.max(0.0, balance);
        this.kills = Math.max(0L, kills);
        this.deaths = Math.max(0L, deaths);
        this.homeWorld = (homeWorld != null && !homeWorld.isBlank()) ? homeWorld : null;
        this.homeX = homeX;
        this.homeY = homeY;
        this.homeZ = homeZ;
        this.homeYaw = homeYaw;
        this.homePitch = homePitch;
        this.motd = motd != null ? motd : "";
        this.friendlyFire = friendlyFire;
        this.openJoin = openJoin;
        this.extraMemberSlots = Math.max(0, extraMemberSlots);
        this.createdAt = createdAt > 0L ? createdAt : System.currentTimeMillis();
        for (GuildRole role : GuildRole.values()) {
            this.rolePermissions.put(role, EnumSet.copyOf(GuildPermission.getDefaultPermissions(role)));
        }
    }

    /*
     * Returns the unique guild UUID.
     */
    public @NotNull UUID getId() {
        return id;
    }

    /*
     * Returns the guild display name.
     */
    public @NotNull String getName() {
        return name;
    }

    /*
     * Updates the guild display name.
     */
    public void setName(@NotNull String name) {
        this.name = name;
    }

    /*
     * Returns the guild short tag.
     */
    public @NotNull String getTag() {
        return tag;
    }

    /*
     * Updates the guild short tag.
     */
    public void setTag(@NotNull String tag) {
        this.tag = tag;
    }

    /*
     * Returns the guild leader's UUID.
     */
    public @NotNull UUID getLeaderUuid() {
        return leaderUuid;
    }

    /*
     * Returns the guild leader's cached username.
     */
    public @NotNull String getLeaderName() {
        return leaderName;
    }

    /*
     * Transfers guild leadership to another existing member.
     */
    public void transferLeadership(@NotNull UUID newLeaderUuid, @NotNull String newLeaderName) {
        GuildMember prev = members.get(this.leaderUuid);
        if (prev != null) {
            prev.setRole(GuildRole.OFFICER);
        }
        GuildMember next = members.get(newLeaderUuid);
        if (next != null) {
            next.setRole(GuildRole.LEADER);
        }
        this.leaderUuid = newLeaderUuid;
        this.leaderName = newLeaderName;
    }

    /*
     * Returns the current guild tier level.
     */
    public int getTier() {
        return tier;
    }

    /*
     * Sets the current guild tier level clamped between 1 and MAX_LEVEL (25).
     */
    public void setTier(int tier) {
        this.tier = Math.max(1, Math.min(MAX_LEVEL, tier));
    }

    /*
     * Returns current progress EXP toward the next tier.
     */
    public long getExp() {
        return exp;
    }

    /*
     * Updates current progress EXP.
     */
    public void setExp(long exp) {
        this.exp = Math.max(0L, exp);
    }

    /*
     * Returns lifetime total EXP earned by the guild.
     */
    public long getTotalExpEarned() {
        return totalExpEarned;
    }

    /*
     * Adds lifetime EXP earned.
     */
    public void addTotalExpEarned(long amount) {
        if (amount > 0L) {
            this.totalExpEarned += amount;
        }
    }

    /*
     * Computes steeper EXP required to advance from current tier to next tier (Max Level 25).
     */
    public long getRequiredExpForNextTier() {
        if (this.tier >= MAX_LEVEL) {
            return 0L;
        }
        int t = Math.max(1, this.tier);
        return Math.round(1200.0 * Math.pow(t, 1.55));
    }

    /*
     * Returns percentage progress toward the next tier (0 to 100).
     */
    public int getProgressPercent() {
        long req = getRequiredExpForNextTier();
        return req <= 0L ? 100 : (int) Math.min(100L, Math.max(0L, (exp * 100L) / req));
    }

    /*
     * Returns base member slot capacity: default 16 members, +1 every 3 levels (up to 24 at Level 25).
     */
    public int getBaseMaxMembers() {
        return DEFAULT_MAX_MEMBERS + Math.max(0, (tier - 1) / 3);
    }

    /*
     * Returns extra purchased member slots.
     */
    public int getExtraMemberSlots() {
        return extraMemberSlots;
    }

    /*
     * Updates extra purchased member slots.
     */
    public void setExtraMemberSlots(int extraMemberSlots) {
        this.extraMemberSlots = Math.max(0, extraMemberSlots);
    }

    /*
     * Returns total member capacity including extra purchased slots.
     */
    public int getMaxMembers() {
        return getBaseMaxMembers() + extraMemberSlots;
    }

    /*
     * Returns passive XP bonus percentage granted at Tier 10 and above.
     */
    public int getExpBonusPercent() {
        if (tier < 10) {
            return 0;
        }
        return Math.min(10, 2 + ((tier - 10) / 5));
    }

    /*
     * Returns current guild bank balance.
     */
    public double getBalance() {
        return balance;
    }

    /*
     * Sets guild bank balance clamped to non-negative.
     */
    public void setBalance(double balance) {
        this.balance = Math.max(0.0, balance);
    }

    /*
     * Returns total guild PvP kills.
     */
    public long getKills() {
        return kills;
    }

    /*
     * Returns total guild PvP deaths.
     */
    public long getDeaths() {
        return deaths;
    }

    /*
     * Recomputes aggregate kills and deaths from current guild members.
     */
    public void recomputeKillsAndDeaths() {
        long k = 0L;
        long d = 0L;
        for (GuildMember member : members.values()) {
            k += member.getKills();
            d += member.getDeaths();
        }
        this.kills = k;
        this.deaths = d;
    }

    /*
     * Returns guild KDR ratio.
     */
    public double getKdr() {
        return deaths == 0L ? (double) kills : (double) kills / deaths;
    }

    /*
     * Returns formatted two-decimal KDR string.
     */
    public @NotNull String getFormattedKdr() {
        return String.format(Locale.US, "%.2f", getKdr());
    }

    /*
     * Returns whether a guild home has been set.
     */
    public boolean hasHome() {
        return homeWorld != null && !homeWorld.isBlank();
    }

    /*
     * Lazily resolves the guild home Location from stored world name and coordinates.
     */
    public @Nullable Location getHomeLocation() {
        if (homeWorld == null) {
            return null;
        }
        World w = Bukkit.getWorld(homeWorld);
        return w != null ? new Location(w, homeX, homeY, homeZ, homeYaw, homePitch) : null;
    }

    /*
     * Updates the guild home location from a Bukkit Location.
     */
    public void setHomeLocation(@NotNull Location loc) {
        if (loc.getWorld() == null) {
            return;
        }
        this.homeWorld = loc.getWorld().getName();
        this.homeX = loc.getX();
        this.homeY = loc.getY();
        this.homeZ = loc.getZ();
        this.homeYaw = loc.getYaw();
        this.homePitch = loc.getPitch();
    }

    /*
     * Returns stored guild home world name.
     */
    public @Nullable String getHomeWorld() {
        return homeWorld;
    }

    /*
     * Returns stored guild home X coordinate.
     */
    public double getHomeX() {
        return homeX;
    }

    /*
     * Returns stored guild home Y coordinate.
     */
    public double getHomeY() {
        return homeY;
    }

    /*
     * Returns stored guild home Z coordinate.
     */
    public double getHomeZ() {
        return homeZ;
    }

    /*
     * Returns stored guild home yaw rotation.
     */
    public float getHomeYaw() {
        return homeYaw;
    }

    /*
     * Returns stored guild home pitch rotation.
     */
    public float getHomePitch() {
        return homePitch;
    }

    /*
     * Returns the guild MOTD string.
     */
    public @NotNull String getMotd() {
        return motd;
    }

    /*
     * Updates the guild MOTD string.
     */
    public void setMotd(@Nullable String motd) {
        this.motd = motd != null ? motd : "";
    }

    /*
     * Returns whether guild friendly-fire PvP is enabled.
     */
    public boolean isFriendlyFire() {
        return friendlyFire;
    }

    /*
     * Updates guild friendly-fire PvP state.
     */
    public void setFriendlyFire(boolean friendlyFire) {
        this.friendlyFire = friendlyFire;
    }

    /*
     * Returns whether players can join this guild openly without an invite.
     */
    public boolean isOpenJoin() {
        return openJoin;
    }

    /*
     * Updates open-join recruitment setting.
     */
    public void setOpenJoin(boolean openJoin) {
        this.openJoin = openJoin;
    }

    /*
     * Returns guild creation epoch timestamp in milliseconds.
     */
    public long getCreatedAt() {
        return createdAt;
    }

    /*
     * Checks whether a player holds a specific guild permission.
     */
    public boolean hasPermission(@NotNull UUID playerUuid, @NotNull GuildPermission permission) {
        if (isLeader(playerUuid)) {
            return true;
        }
        GuildMember member = members.get(playerUuid);
        if (member == null) {
            return false;
        }
        Set<GuildPermission> perms = rolePermissions.get(member.getRole());
        return perms != null && perms.contains(permission);
    }

    /*
     * Serializes non-leader role permissions for SQL storage.
     */
    public @NotNull String serializeRolePermissions() {
        StringBuilder sb = new StringBuilder();
        for (GuildRole role : GuildRole.values()) {
            if (role == GuildRole.LEADER) {
                continue;
            }
            if (!sb.isEmpty()) {
                sb.append(';');
            }
            sb.append(role.name()).append('=');
            Set<GuildPermission> perms = rolePermissions.getOrDefault(role, EnumSet.noneOf(GuildPermission.class));
            StringBuilder pSb = new StringBuilder();
            for (GuildPermission perm : perms) {
                if (!pSb.isEmpty()) {
                    pSb.append(',');
                }
                pSb.append(perm.name());
            }
            sb.append(pSb);
        }
        return sb.toString();
    }

    /*
     * Restores serialized non-leader role permissions from SQL storage.
     */
    public void deserializeRolePermissions(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return;
        }
        for (String roleEntry : raw.split(";")) {
            int eq = roleEntry.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            GuildRole role = GuildRole.fromString(roleEntry.substring(0, eq));
            if (role == GuildRole.LEADER) {
                continue;
            }
            String permList = roleEntry.substring(eq + 1).trim();
            EnumSet<GuildPermission> set = EnumSet.noneOf(GuildPermission.class);
            if (!permList.isEmpty()) {
                for (String pName : permList.split(",")) {
                    GuildPermission perm = GuildPermission.fromStringOrNull(pName);
                    if (perm != null) {
                        set.add(perm);
                    }
                }
            }
            rolePermissions.put(role, set);
        }
    }

    /*
     * Returns an unmodifiable view of guild members.
     */
    public @NotNull Map<UUID, GuildMember> getMembersMap() {
        return Collections.unmodifiableMap(members);
    }

    /*
     * Looks up a member by UUID.
     */
    public @Nullable GuildMember getMember(@NotNull UUID uuid) {
        return members.get(uuid);
    }

    /*
     * Returns whether a UUID is the guild leader.
     */
    public boolean isLeader(@NotNull UUID uuid) {
        return leaderUuid.equals(uuid);
    }

    /*
     * Returns total member count.
     */
    public int getMemberCount() {
        return members.size();
    }

    /*
     * Returns whether the guild has reached its member capacity.
     */
    public boolean isFull() {
        return members.size() >= getMaxMembers();
    }

    /*
     * Adds or updates a member in memory and refreshes aggregate stats.
     */
    public void putMember(@NotNull GuildMember member) {
        members.put(member.getPlayerUuid(), member);
        pendingInvites.remove(member.getPlayerUuid());
        recomputeKillsAndDeaths();
    }

    /*
     * Removes a member from memory and refreshes aggregate stats.
     */
    public @Nullable GuildMember removeMember(@NotNull UUID uuid) {
        GuildMember removed = members.remove(uuid);
        if (removed != null) {
            recomputeKillsAndDeaths();
        }
        return removed;
    }

    /*
     * Returns all currently online guild members.
     */
    public @NotNull List<Player> getOnlineMembers() {
        List<Player> list = new ArrayList<>();
        for (UUID uuid : members.keySet()) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null && p.isOnline()) {
                list.add(p);
            }
        }
        return list;
    }

    /*
     * Returns how many guild members are currently online.
     */
    public int getOnlineCount() {
        return getOnlineMembers().size();
    }

    /*
     * Records a timed invitation for a target player UUID.
     */
    public void addInvite(@NotNull UUID targetUuid, int timeoutSeconds) {
        pendingInvites.put(targetUuid, System.currentTimeMillis() + (timeoutSeconds * 1000L));
    }

    /*
     * Returns whether a valid unexpired invitation exists for the player UUID.
     */
    public boolean hasInvite(@NotNull UUID targetUuid) {
        long now = System.currentTimeMillis();
        pendingInvites.entrySet().removeIf(e -> e.getValue() <= now);
        return pendingInvites.containsKey(targetUuid);
    }

    /*
     * Removes a pending invitation for a player UUID.
     */
    public void removeInvite(@NotNull UUID targetUuid) {
        pendingInvites.remove(targetUuid);
    }

    /*
     * Returns allied guild UUIDs.
     */
    public @NotNull Set<UUID> getAllies() {
        return Collections.unmodifiableSet(allies);
    }

    /*
     * Returns rival guild UUIDs.
     */
    public @NotNull Set<UUID> getRivals() {
        return Collections.unmodifiableSet(rivals);
    }

    /*
     * Marks another guild as an ally.
     */
    public void addAlly(@NotNull UUID otherGuildId) {
        rivals.remove(otherGuildId);
        pendingAllyRequests.remove(otherGuildId);
        allies.add(otherGuildId);
    }

    /*
     * Removes an allied guild relationship.
     */
    public void removeAlly(@NotNull UUID otherGuildId) {
        allies.remove(otherGuildId);
    }

    /*
     * Marks another guild as a rival.
     */
    public void addRival(@NotNull UUID otherGuildId) {
        allies.remove(otherGuildId);
        rivals.add(otherGuildId);
    }

    /*
     * Removes a rival guild relationship.
     */
    public void removeRival(@NotNull UUID otherGuildId) {
        rivals.remove(otherGuildId);
    }

    /*
     * Returns whether another guild is an ally.
     */
    public boolean isAlly(@NotNull UUID otherGuildId) {
        return allies.contains(otherGuildId);
    }

    /*
     * Returns whether another guild is a rival.
     */
    public boolean isRival(@NotNull UUID otherGuildId) {
        return rivals.contains(otherGuildId);
    }

    /*
     * Adds an incoming timed ally request from another guild.
     */
    public void addPendingAllyRequest(@NotNull UUID senderGuildId, int timeoutSeconds) {
        pendingAllyRequests.put(senderGuildId, System.currentTimeMillis() + (timeoutSeconds * 1000L));
    }

    /*
     * Returns whether a valid pending ally request exists from another guild.
     */
    public boolean hasPendingAllyRequest(@NotNull UUID senderGuildId) {
        long now = System.currentTimeMillis();
        pendingAllyRequests.entrySet().removeIf(e -> e.getValue() <= now);
        return pendingAllyRequests.containsKey(senderGuildId);
    }

    /*
     * Returns the chosen cosmetic tag color (unlocked at Tier 2+).
     */
    public @NotNull String getTagColor() {
        return tagColor;
    }

    /*
     * Sets the cosmetic tag color name.
     */
    public void setTagColor(@Nullable String tagColor) {
        this.tagColor = (tagColor != null && !tagColor.isBlank()) ? tagColor.trim().toUpperCase(Locale.ROOT) : "GOLD";
    }

    /*
     * Returns the chosen cosmetic guild emblem symbol (unlocked at Tier 3+).
     */
    public @NotNull String getEmblem() {
        return emblem;
    }

    /*
     * Sets the cosmetic guild emblem symbol.
     */
    public void setEmblem(@Nullable String emblem) {
        this.emblem = emblem != null ? emblem.trim() : "";
    }

    /*
     * Returns the chosen cosmetic particle aura preset (unlocked at Tier 5+).
     */
    public @NotNull String getParticleEffect() {
        return particleEffect;
    }

    /*
     * Sets the cosmetic particle aura preset.
     */
    public void setParticleEffect(@Nullable String particleEffect) {
        this.particleEffect = (particleEffect != null && !particleEffect.isBlank())
                ? particleEffect.trim().toUpperCase(Locale.ROOT) : "NONE";
    }

    /*
     * Returns the chosen cosmetic MiniMessage gradient preset (unlocked at Tier 7+).
     */
    public @NotNull String getTagGradient() {
        return tagGradient;
    }

    /*
     * Sets the cosmetic tag gradient preset.
     */
    public void setTagGradient(@Nullable String tagGradient) {
        this.tagGradient = (tagGradient != null && !tagGradient.isBlank())
                ? tagGradient.trim().toUpperCase(Locale.ROOT) : "NONE";
    }

    /*
     * Returns the chosen cosmetic PvP/Ranked kill effect preset (unlocked at Tier 10+).
     */
    public @NotNull String getKillEffect() {
        return killEffect;
    }

    /*
     * Sets the cosmetic kill effect preset.
     */
    public void setKillEffect(@Nullable String killEffect) {
        this.killEffect = (killEffect != null && !killEffect.isBlank())
                ? killEffect.trim().toUpperCase(Locale.ROOT) : "NONE";
    }

    /*
     * Formats the Guild badge using the flag symbol (or unlocked Tier 3 emblem),
     * cosmetic tag color, and Tier 7 gradient without leading or trailing spaces.
     */
    public @NotNull String formatStyledBadge(boolean bedrock) {
        String sym = bedrock ? "*" : ((tier >= 3 && !emblem.isBlank()) ? emblem : "⚐");
        String inner = sym + " " + tag;
        if (tier >= 7 && !"NONE".equalsIgnoreCase(tagGradient)) {
            String grad = switch (tagGradient.toUpperCase(Locale.ROOT)) {
                case "CRIMSON" -> "<gradient:#ff2a2a:#ff8c42>";
                case "OCEAN" -> "<gradient:#00b4d8:#90e0ef>";
                case "EMERALD" -> "<gradient:#00e676:#a8ff78>";
                case "ROYAL" -> "<gradient:#7b2cbf:#f72585>";
                case "MYTHIC" -> "<gradient:#ff2a2a:#ffd166>";
                default -> "<gradient:#ff9f1c:#ffbf69>";
            };
            return grad + inner + "</gradient>";
        }
        String col = tier >= 2 ? switch (tagColor.toUpperCase(Locale.ROOT)) {
            case "RED" -> "<#ff2a2a>";
            case "AQUA" -> "<#48CAE4>";
            case "GREEN" -> "<#00E676>";
            case "PURPLE" -> "<#C77DFF>";
            case "WHITE" -> "<#FFFFF0>";
            default -> "<#FFD166>";
        } : "<#FFD166>";
        return col + inner + "</" + col.substring(1);
    }

    /*
     * Formats the Guild chat prefix with a trailing space (flag symbol + tag).
     */
    public @NotNull String formatStyledPrefix(boolean bedrock) {
        return formatStyledBadge(bedrock) + " ";
    }

    /*
     * Formats the Guild tablist and overhead nametag suffix with a leading space.
     */
    public @NotNull String formatStyledSuffix(boolean bedrock) {
        return " " + formatStyledBadge(bedrock);
    }

    /*
     * Removes a pending ally request.
     */
    public void removePendingAllyRequest(@NotNull UUID senderGuildId) {
        pendingAllyRequests.remove(senderGuildId);
    }
}
