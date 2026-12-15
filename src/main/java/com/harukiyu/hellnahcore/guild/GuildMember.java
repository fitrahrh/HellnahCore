package com.harukiyu.hellnahcore.guild;

import org.jetbrains.annotations.NotNull;

import java.util.UUID;

/*
 * Represents a persisted member belonging to a Survival Guild.
 */
public final class GuildMember {

    private final UUID playerUuid;
    private String playerName;
    private final UUID guildId;
    private GuildRole role;
    private final long joinedAt;
    private double donatedMoney;
    private long donatedExp;
    private long kills;
    private long deaths;

    /*
     * Constructs a guild member record.
     */
    public GuildMember(@NotNull UUID playerUuid,
                       @NotNull String playerName,
                       @NotNull UUID guildId,
                       @NotNull GuildRole role,
                       long joinedAt,
                       double donatedMoney,
                       long donatedExp,
                       long kills,
                       long deaths) {
        this.playerUuid = playerUuid;
        this.playerName = playerName;
        this.guildId = guildId;
        this.role = role;
        this.joinedAt = joinedAt > 0L ? joinedAt : System.currentTimeMillis();
        this.donatedMoney = Math.max(0.0, donatedMoney);
        this.donatedExp = Math.max(0L, donatedExp);
        this.kills = Math.max(0L, kills);
        this.deaths = Math.max(0L, deaths);
    }

    /*
     * Returns the member's UUID.
     */
    public @NotNull UUID getPlayerUuid() {
        return playerUuid;
    }

    /*
     * Returns the member's last recorded username.
     */
    public @NotNull String getPlayerName() {
        return playerName;
    }

    /*
     * Updates the member's cached username.
     */
    public void setPlayerName(@NotNull String playerName) {
        this.playerName = playerName;
    }

    /*
     * Returns the owning guild UUID.
     */
    public @NotNull UUID getGuildId() {
        return guildId;
    }

    /*
     * Returns the member's current guild role.
     */
    public @NotNull GuildRole getRole() {
        return role;
    }

    /*
     * Updates the member's guild role.
     */
    public void setRole(@NotNull GuildRole role) {
        this.role = role;
    }

    /*
     * Returns the join epoch timestamp in milliseconds.
     */
    public long getJoinedAt() {
        return joinedAt;
    }

    /*
     * Returns total currency donated by this member to the guild bank.
     */
    public double getDonatedMoney() {
        return donatedMoney;
    }

    /*
     * Adds currency donated by this member.
     */
    public void addDonatedMoney(double amount) {
        if (amount > 0.0) {
            this.donatedMoney += amount;
        }
    }

    /*
     * Returns total experience points donated by this member.
     */
    public long getDonatedExp() {
        return donatedExp;
    }

    /*
     * Adds experience points donated by this member.
     */
    public void addDonatedExp(long amount) {
        if (amount > 0L) {
            this.donatedExp += amount;
        }
    }

    /*
     * Returns total PvP kills recorded while in this guild.
     */
    public long getKills() {
        return kills;
    }

    /*
     * Increments PvP kills by one.
     */
    public void incrementKills() {
        this.kills++;
    }

    /*
     * Returns total PvP deaths recorded while in this guild.
     */
    public long getDeaths() {
        return deaths;
    }

    /*
     * Increments PvP deaths by one.
     */
    public void incrementDeaths() {
        this.deaths++;
    }
}
