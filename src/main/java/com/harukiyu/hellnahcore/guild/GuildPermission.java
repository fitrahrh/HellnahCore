package com.harukiyu.hellnahcore.guild;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.Set;

/*
 * Granular permissions configurable per guild role (Leader always holds every permission).
 */
public enum GuildPermission {

    INVITE,
    KICK,
    MANAGE_RANKS,
    WITHDRAW_BANK,
    UPGRADE_SLOTS,
    SET_HOME,
    MANAGE_SETTINGS,
    MANAGE_DIPLOMACY,
    SEND_ALERT;

    /*
     * Returns the default permission set assigned to each GuildRole.
     */
    public static @NotNull Set<GuildPermission> getDefaultPermissions(@NotNull GuildRole role) {
        return switch (role) {
            case LEADER -> EnumSet.allOf(GuildPermission.class);
            case OFFICER -> EnumSet.of(
                    INVITE, KICK, MANAGE_RANKS, WITHDRAW_BANK,
                    UPGRADE_SLOTS, SET_HOME, MANAGE_SETTINGS, SEND_ALERT
            );
            case ELITE -> EnumSet.of(INVITE);
            case MEMBER, RECRUIT -> EnumSet.noneOf(GuildPermission.class);
        };
    }

    /*
     * Parses a permission enum safely from a stored string, returning null if unrecognized.
     */
    public static @Nullable GuildPermission fromStringOrNull(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        for (GuildPermission perm : values()) {
            if (perm.name().equalsIgnoreCase(raw.trim())) {
                return perm;
            }
        }
        return null;
    }
}
