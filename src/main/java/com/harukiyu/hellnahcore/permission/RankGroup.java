package com.harukiyu.hellnahcore.permission;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/*
 * Default 4-rank LuckPerms group hierarchy (default, helper, admin, owner)
 * used for built-in access control.
 */
public enum RankGroup {

    DEFAULT("default", 0, false),
    HELPER("helper", 10, true),
    ADMIN("admin", 20, true),
    OWNER("owner", 30, true);

    private final String groupName;
    private final int tier;
    private final boolean staff;

    /*
     * Constructs a rank group entry with its LuckPerms name, priority tier, and staff flag.
     */
    RankGroup(@NotNull String groupName, int tier, boolean staff) {
        this.groupName = groupName;
        this.tier = tier;
        this.staff = staff;
    }

    /*
     * Returns the lowercase LuckPerms group identifier.
     */
    public @NotNull String getGroupName() {
        return groupName;
    }

    /*
     * Alias returning the lowercase LuckPerms group identifier.
     */
    public @NotNull String getName() {
        return groupName;
    }

    /*
     * Returns the standard LuckPerms group permission node (group.<name>).
     */
    public @NotNull String getPermissionNode() {
        return "group." + groupName;
    }

    /*
     * Returns the numeric hierarchy tier of this group.
     */
    public int getTier() {
        return tier;
    }

    /*
     * Returns true if this group belongs to the staff hierarchy.
     */
    public boolean isStaff() {
        return staff;
    }

    /*
     * Resolves a RankGroup enum constant from a raw group name string.
     */
    public static @Nullable RankGroup fromName(@Nullable String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        String normalized = name.trim().toLowerCase(Locale.ROOT);
        if (normalized.startsWith("group.")) {
            normalized = normalized.substring("group.".length());
        }
        for (RankGroup group : values()) {
            if (group.groupName.equals(normalized)) {
                return group;
            }
        }
        return null;
    }
}
