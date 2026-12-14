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
}
