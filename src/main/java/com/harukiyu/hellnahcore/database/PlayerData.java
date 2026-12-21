package com.harukiyu.hellnahcore.database;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/*
 * Persisted per-player settings, preferences, fly time balance, and metadata record.
 */
public final class PlayerData {

    private final UUID playerUuid;
    private String username;
    private @Nullable String languageCode;
    private boolean scoreboardEnabled = true;
    private boolean tpaEnabled = true;
    private boolean msgEnabled = true;
    private boolean worthEnabled = true;
    private boolean boostBossBarEnabled = true;
    private boolean pvpEnabled = true;
    private boolean socialSpy = false;
    private int extraHomes = 0;
    private long flyTimeSeconds = 0L;
    private boolean flyUnlimited = false;
    private final Set<String> flyAllowedWorlds = new LinkedHashSet<>();
    private @Nullable String dismissedUpdateId;
    private long lastSeen = System.currentTimeMillis();
    private @Nullable String lastWorld;
    private double lastX;
    private double lastY = 64.0;
    private double lastZ;
    private final Set<String> sbHiddenColumns = new LinkedHashSet<>();
    private boolean publicChatEnabled = true;
    private boolean joinLeaveEnabled = true;
    private boolean serverSoundsEnabled = true;
    private boolean payAlertsEnabled = true;
    private boolean autoAcceptTpa = false;
    private boolean allowPayments = true;
    private boolean antiDrop = false;
    private boolean antiPickup = false;
    private boolean pvpProtectGuild = true;
    private int playerLevel = 1;
    private long playerLevelExp = 0L;
    private final Set<String> visitedBiomes = new LinkedHashSet<>();
    private boolean guildParticlesEnabled = true;
    private String selectedDisplayPrefix = "auto";
    private boolean mentionsEnabled = true;

    /*
     * Creates a default player data record for the given UUID and username.
     */
    public PlayerData(@NotNull UUID playerUuid, @NotNull String username) {
        this.playerUuid = playerUuid;
        this.username = username;
    }

    /*
     * Returns the player UUID.
     */
    public @NotNull UUID getPlayerUuid() {
        return playerUuid;
    }

    /*
     * Returns the last recorded username.
     */
    public @NotNull String getUsername() {
        return username;
    }

    /*
     * Updates the cached username.
     */
    public void setUsername(@NotNull String username) {
        this.username = username;
    }

    /*
     * Returns the manually selected language code, or null for auto-detection.
     */
    public @Nullable String getLanguageCode() {
        return languageCode;
    }

    /*
     * Updates the manually selected language code.
     */
    public void setLanguageCode(@Nullable String languageCode) {
        this.languageCode = languageCode;
    }

    /*
     * Returns whether the personal sidebar scoreboard is enabled.
     */
    public boolean isScoreboardEnabled() {
        return scoreboardEnabled;
    }

    /*
     * Sets whether the personal sidebar scoreboard is enabled.
     */
    public void setScoreboardEnabled(boolean scoreboardEnabled) {
        this.scoreboardEnabled = scoreboardEnabled;
    }

    /*
     * Returns whether incoming TPA requests are accepted.
     */
    public boolean isTpaEnabled() {
        return tpaEnabled;
    }

    /*
     * Sets whether incoming TPA requests are accepted.
     */
    public void setTpaEnabled(boolean tpaEnabled) {
        this.tpaEnabled = tpaEnabled;
    }

    /*
     * Returns whether incoming private messages are accepted.
     */
    public boolean isMsgEnabled() {
        return msgEnabled;
    }

    /*
     * Sets whether incoming private messages are accepted.
     */
    public void setMsgEnabled(boolean msgEnabled) {
        this.msgEnabled = msgEnabled;
    }

    /*
     * Returns whether PacketEvents live worth lore display is enabled.
     */
    public boolean isWorthEnabled() {
        return worthEnabled;
    }

    /*
     * Sets whether PacketEvents live worth lore display is enabled.
     */
    public void setWorthEnabled(boolean worthEnabled) {
        this.worthEnabled = worthEnabled;
    }

    /*
     * Returns whether the Shop Boost BossBar is visible for this player.
     */
    public boolean isBoostBossBarEnabled() {
        return boostBossBarEnabled;
    }

    /*
     * Sets whether the Shop Boost BossBar is visible for this player.
     */
    public void setBoostBossBarEnabled(boolean boostBossBarEnabled) {
        this.boostBossBarEnabled = boostBossBarEnabled;
    }

    /*
     * Returns whether personal PvP participation is enabled.
     */
    public boolean isPvpEnabled() {
        return pvpEnabled;
    }

    /*
     * Sets whether personal PvP participation is enabled.
     */
    public void setPvpEnabled(boolean pvpEnabled) {
        this.pvpEnabled = pvpEnabled;
    }

    /*
     * Returns whether staff SocialSpy is enabled.
     */
    public boolean isSocialSpy() {
        return socialSpy;
    }

    /*
     * Sets whether staff SocialSpy is enabled.
     */
    public void setSocialSpy(boolean socialSpy) {
        this.socialSpy = socialSpy;
    }

    /*
     * Returns extra bonus home slots granted via /homelimit.
     */
    public int getExtraHomes() {
        return extraHomes;
    }

    /*
     * Sets extra bonus home slots clamped to zero or positive.
     */
    public void setExtraHomes(int extraHomes) {
        this.extraHomes = Math.max(0, extraHomes);
    }

    /*
     * Returns remaining timed fly seconds.
     */
    public long getFlyTimeSeconds() {
        return flyTimeSeconds;
    }

    /*
     * Sets remaining timed fly seconds clamped to zero or positive.
     */
    public void setFlyTimeSeconds(long flyTimeSeconds) {
        this.flyTimeSeconds = Math.max(0L, flyTimeSeconds);
    }

    /*
     * Returns whether permanent unlimited fly was granted to this player.
     */
    public boolean isFlyUnlimited() {
        return flyUnlimited;
    }

    /*
     * Sets whether permanent unlimited fly is granted to this player.
     */
    public void setFlyUnlimited(boolean flyUnlimited) {
        this.flyUnlimited = flyUnlimited;
    }

    /*
     * Returns the mutable set of restricted world/dimension keys unlocked for flight.
     */
    public @NotNull Set<String> getFlyAllowedWorlds() {
        return flyAllowedWorlds;
    }

    /*
     * Populates allowed fly worlds from a comma-separated database string.
     */
    public void loadFlyAllowedWorlds(@Nullable String csv) {
        flyAllowedWorlds.clear();
        if (csv == null || csv.isBlank()) {
            return;
        }
        Arrays.stream(csv.split(","))
                .map(s -> s.trim().toLowerCase(Locale.ROOT))
                .filter(s -> !s.isBlank())
                .forEach(flyAllowedWorlds::add);
    }

    /*
     * Serializes allowed fly worlds into a comma-separated string for database storage.
     */
    public @NotNull String serializeFlyAllowedWorlds() {
        return String.join(",", flyAllowedWorlds);
    }

    /*
     * Returns the last dismissed changelog update version ID.
     */
    public @Nullable String getDismissedUpdateId() {
        return dismissedUpdateId;
    }

    /*
     * Sets the dismissed changelog update version ID.
     */
    public void setDismissedUpdateId(@Nullable String dismissedUpdateId) {
        this.dismissedUpdateId = dismissedUpdateId;
    }

    /*
     * Returns the last seen timestamp in epoch milliseconds.
     */
    public long getLastSeen() {
        return lastSeen;
    }

    /*
     * Updates the last seen timestamp.
     */
    public void setLastSeen(long lastSeen) {
        this.lastSeen = lastSeen;
    }

    /*
     * Returns the last recorded world name.
     */
    public @Nullable String getLastWorld() {
        return lastWorld;
    }

    /*
     * Returns the last recorded X coordinate.
     */
    public double getLastX() {
        return lastX;
    }

    /*
     * Returns the last recorded Y coordinate.
     */
    public double getLastY() {
        return lastY;
    }

    /*
     * Returns the last recorded Z coordinate.
     */
    public double getLastZ() {
        return lastZ;
    }

    /*
     * Updates the last recorded world and coordinate snapshot.
     */
    public void setLastLocation(@Nullable String world, double x, double y, double z) {
        this.lastWorld = world;
        this.lastX = x;
        this.lastY = y;
        this.lastZ = z;
    }

    /*
     * Returns whether a specific scoreboard column key is visible for this player.
     */
    public boolean isScoreboardColumnVisible(@NotNull String columnKey) {
        return !sbHiddenColumns.contains(columnKey.trim().toLowerCase(Locale.ROOT));
    }

    /*
     * Toggles visibility of a scoreboard column key and returns the new visible state.
     */
    public boolean toggleScoreboardColumn(@NotNull String columnKey) {
        String key = columnKey.trim().toLowerCase(Locale.ROOT);
        if (sbHiddenColumns.contains(key)) {
            sbHiddenColumns.remove(key);
            return true;
        }
        sbHiddenColumns.add(key);
        return false;
    }

    /*
     * Populates hidden scoreboard columns from a comma-separated database string.
     */
    public void loadScoreboardHiddenColumns(@Nullable String csv) {
        sbHiddenColumns.clear();
        if (csv == null || csv.isBlank()) {
            return;
        }
        Arrays.stream(csv.split(","))
                .map(s -> s.trim().toLowerCase(Locale.ROOT))
                .filter(s -> !s.isBlank())
                .forEach(sbHiddenColumns::add);
    }

    /*
     * Serializes hidden scoreboard columns into a comma-separated string for SQL storage.
     */
    public @NotNull String serializeScoreboardHiddenColumns() {
        return String.join(",", sbHiddenColumns);
    }

    /*
     * Returns whether public chat messages are visible for this player.
     */
    public boolean isPublicChatEnabled() {
        return publicChatEnabled;
    }

    /*
     * Sets whether public chat messages are visible for this player.
     */
    public void setPublicChatEnabled(boolean publicChatEnabled) {
        this.publicChatEnabled = publicChatEnabled;
    }

    /*
     * Returns whether join/leave announcements are visible for this player.
     */
    public boolean isJoinLeaveEnabled() {
        return joinLeaveEnabled;
    }

    /*
     * Sets whether join/leave announcements are visible for this player.
     */
    public void setJoinLeaveEnabled(boolean joinLeaveEnabled) {
        this.joinLeaveEnabled = joinLeaveEnabled;
    }

    /*
     * Returns whether server UI and notification sounds are enabled for this player.
     */
    public boolean isServerSoundsEnabled() {
        return serverSoundsEnabled;
    }

    /*
     * Sets whether server UI and notification sounds are enabled for this player.
     */
    public void setServerSoundsEnabled(boolean serverSoundsEnabled) {
        this.serverSoundsEnabled = serverSoundsEnabled;
    }

    /*
     * Returns whether incoming payment alerts are enabled for this player.
     */
    public boolean isPayAlertsEnabled() {
        return payAlertsEnabled;
    }

    /*
     * Sets whether incoming payment alerts are enabled for this player.
     */
    public void setPayAlertsEnabled(boolean payAlertsEnabled) {
        this.payAlertsEnabled = payAlertsEnabled;
    }

    /*
     * Returns whether incoming TPA requests are automatically accepted.
     */
    public boolean isAutoAcceptTpa() {
        return autoAcceptTpa;
    }

    /*
     * Sets whether incoming TPA requests are automatically accepted.
     */
    public void setAutoAcceptTpa(boolean autoAcceptTpa) {
        this.autoAcceptTpa = autoAcceptTpa;
    }

    /*
     * Returns whether other players may send /pay transfers to this player.
     */
    public boolean isAllowPayments() {
        return allowPayments;
    }

    /*
     * Sets whether other players may send /pay transfers to this player.
     */
    public void setAllowPayments(boolean allowPayments) {
        this.allowPayments = allowPayments;
    }

    /*
     * Returns whether Anti-Drop (Q) protection is enabled for this player.
     */
    public boolean isAntiDrop() {
        return antiDrop;
    }

    /*
     * Sets whether Anti-Drop (Q) protection is enabled for this player.
     */
    public void setAntiDrop(boolean antiDrop) {
        this.antiDrop = antiDrop;
    }

    /*
     * Returns whether Anti-Pickup protection is enabled for this player.
     */
    public boolean isAntiPickup() {
        return antiPickup;
    }

    /*
     * Sets whether Anti-Pickup protection is enabled for this player.
     */
    public void setAntiPickup(boolean antiPickup) {
        this.antiPickup = antiPickup;
    }

    /*
     * Returns whether PvP damage against guildmates and allies is protected.
     */
    public boolean isPvpProtectGuild() {
        return pvpProtectGuild;
    }

    /*
     * Sets whether PvP damage against guildmates and allies is protected.
     */
    public void setPvpProtectGuild(boolean pvpProtectGuild) {
        this.pvpProtectGuild = pvpProtectGuild;
    }

    /*
     * Returns the player's current survival progression level.
     */
    public int getPlayerLevel() {
        return playerLevel;
    }

    /*
     * Sets the player's survival progression level clamped to at least 1.
     */
    public void setPlayerLevel(int playerLevel) {
        this.playerLevel = Math.max(1, playerLevel);
    }

    /*
     * Returns the player's current level experience progress toward the next level.
     */
    public long getPlayerLevelExp() {
        return playerLevelExp;
    }

    /*
     * Sets the player's current level experience progress clamped to zero or positive.
     */
    public void setPlayerLevelExp(long playerLevelExp) {
        this.playerLevelExp = Math.max(0L, playerLevelExp);
    }

    /*
     * Returns the mutable set of biome keys already discovered by this player.
     */
    public @NotNull Set<String> getVisitedBiomes() {
        return visitedBiomes;
    }

    /*
     * Populates discovered biome keys from a comma-separated database string.
     */
    public void loadVisitedBiomes(@Nullable String csv) {
        visitedBiomes.clear();
        if (csv == null || csv.isBlank()) {
            return;
        }
        Arrays.stream(csv.split(","))
                .map(s -> s.trim().toLowerCase(Locale.ROOT))
                .filter(s -> !s.isBlank())
                .forEach(visitedBiomes::add);
    }

    /*
     * Serializes discovered biome keys into a comma-separated string for SQL storage.
     */
    public @NotNull String serializeVisitedBiomes() {
        return String.join(",", visitedBiomes);
    }

    /*
     * Returns whether cosmetic Guild particle auras are visible for this player.
     */
    public boolean isGuildParticlesEnabled() {
        return guildParticlesEnabled;
    }

    /*
     * Sets whether cosmetic Guild particle auras are visible for this player.
     */
    public void setGuildParticlesEnabled(boolean guildParticlesEnabled) {
        this.guildParticlesEnabled = guildParticlesEnabled;
    }

    /*
     * Returns the selected cosmetic rank prefix group ID ("auto" uses the player's highest actual rank).
     */
    public @NotNull String getSelectedDisplayPrefix() {
        return selectedDisplayPrefix;
    }

    /*
     * Updates the selected cosmetic rank prefix group ID, defaulting to "auto" when blank.
     */
    public void setSelectedDisplayPrefix(@Nullable String selectedDisplayPrefix) {
        this.selectedDisplayPrefix = (selectedDisplayPrefix == null || selectedDisplayPrefix.isBlank())
                ? "auto"
                : selectedDisplayPrefix.trim().toLowerCase(Locale.ROOT);
    }

    /*
     * Returns whether chat mention highlights and sound alerts are enabled for this player.
     */
    public boolean isMentionsEnabled() {
        return mentionsEnabled;
    }

    /*
     * Sets whether chat mention highlights and sound alerts are enabled for this player.
     */
    public void setMentionsEnabled(boolean mentionsEnabled) {
        this.mentionsEnabled = mentionsEnabled;
    }
}
