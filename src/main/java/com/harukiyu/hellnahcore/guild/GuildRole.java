package com.harukiyu.hellnahcore.guild;

import org.jetbrains.annotations.NotNull;

/*
 * Guild member hierarchy roles from Recruit up to Leader.
 */
public enum GuildRole {

    LEADER(4, "guild.role_leader"),
    OFFICER(3, "guild.role_officer"),
    ELITE(2, "guild.role_elite"),
    MEMBER(1, "guild.role_member"),
    RECRUIT(0, "guild.role_recruit");

    private final int level;
    private final String langKey;

    /*
     * Constructs a guild role with hierarchy priority and localization key.
     */
    GuildRole(int level, @NotNull String langKey) {
        this.level = level;
        this.langKey = langKey;
    }

    /*
     * Returns the numeric hierarchy level of this role.
     */
    public int getLevel() {
        return level;
    }

    /*
     * Returns the localization key for this role's display title.
     */
    public @NotNull String getLangKey() {
        return langKey;
    }

    /*
     * Checks whether this role is at least as senior as the required role.
     */
    public boolean isAtLeast(@NotNull GuildRole required) {
        return this.level >= required.level;
    }

    /*
     * Returns the next higher role when promoting a member.
     */
    public @NotNull GuildRole nextHigher() {
        return switch (this) {
            case RECRUIT -> MEMBER;
            case MEMBER -> ELITE;
            case ELITE -> OFFICER;
            case OFFICER, LEADER -> LEADER;
        };
    }

    /*
     * Returns the next lower role when demoting a member.
     */
    public @NotNull GuildRole nextLower() {
        return switch (this) {
            case LEADER -> OFFICER;
            case OFFICER -> ELITE;
            case ELITE -> MEMBER;
            case MEMBER, RECRUIT -> RECRUIT;
        };
    }

    /*
     * Resolves a GuildRole enum safely from a database string.
     */
    public static @NotNull GuildRole fromString(@NotNull String raw) {
        for (GuildRole role : values()) {
            if (role.name().equalsIgnoreCase(raw.trim())) {
                return role;
            }
        }
        return RECRUIT;
    }
}
