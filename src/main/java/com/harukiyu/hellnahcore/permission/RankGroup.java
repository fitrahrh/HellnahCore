package com.harukiyu.hellnahcore.permission;

import com.harukiyu.hellnahcore.util.TextUtil;
import net.kyori.adventure.text.format.NamedTextColor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/*
 * Complete 29-rank LuckPerms group hierarchy ordered from Level 1 (default) up to Level 29 (owner),
 * with hardcoded pure MiniMessage prefixes, player name colors, and TAB sorting weights.
 */
public enum RankGroup {

    DEFAULT("default", "Royal", 1, false,
            "<bold><yellow>ʀᴏʏᴀʟ</yellow></bold>",
            "<white>", NamedTextColor.WHITE),
    VOTER("voter", "Voter", 2, false,
            "<#3da9fc><bold>ᴠᴏᴛᴇʀ</bold></#3da9fc>",
            "<#3da9fc>", NamedTextColor.AQUA),
    SHADE("shade", "Shade", 3, false,
            "<gradient:#7dff9a:#1fbf4a><bold>ꜱʜᴀᴅᴇ</bold></gradient>",
            "<#7dff9a>", NamedTextColor.GREEN),
    REAPER("reaper", "Reaper", 4, false,
            "<gray>『</gray><gradient:#81E25F:#37FF00><bold>ʀᴇᴀᴘᴇʀ</bold></gradient><gray>』</gray>",
            "<#81E25F>", NamedTextColor.GREEN),
    PHANTOM("phantom", "Phantom", 5, false,
            "<gradient:#2ecc71:#0b6e3a><bold>ᴘʜᴀɴᴛᴏᴍ</bold></gradient>",
            "<#2ecc71>", NamedTextColor.DARK_GREEN),
    SPECTRE("spectre", "Spectre", 6, false,
            "<gradient:#4de0e0:#0a7a8c><bold>ꜱᴘᴇᴄᴛʀᴇ</bold></gradient>",
            "<#4de0e0>", NamedTextColor.DARK_AQUA),
    BLOODFANG("bloodfang", "Bloodfang", 7, false,
            "<gray>『</gray><gradient:#9863E7:#5100CA><bold>ʙʟᴏᴏᴅꜰᴀɴɢ</bold></gradient><gray>』</gray>",
            "<#9863E7>", NamedTextColor.DARK_PURPLE),
    RAVAGER("ravager", "Ravager", 8, false,
            "<gradient:#6fa8ff:#2b3fd9><bold>ʀᴀᴠᴀɢᴇʀ</bold></gradient>",
            "<#6fa8ff>", NamedTextColor.BLUE),
    MARAUDER("marauder", "Marauder", 9, false,
            "<gray>『</gray><gradient:#3D0098:#6F00A7><bold>ᴍᴀʀᴀᴜᴅᴇʀ</bold></gradient><gray>』</gray>",
            "<#6F00A7>", NamedTextColor.DARK_PURPLE),
    VOIDREAPER("voidreaper", "Void Reaper", 10, false,
            "<gradient:#c04dff:#5a0f9e><bold>ᴠᴏɪᴅ ʀᴇᴀᴘᴇʀ</bold></gradient>",
            "<#c04dff>", NamedTextColor.LIGHT_PURPLE),
    TYRANT("tyrant", "Tyrant", 11, false,
            "<gray>『</gray><gradient:#FF7200:#FCFF00><bold>ᴛʏʀᴀɴᴛ</bold></gradient><gray>』</gray>",
            "<#FCFF00>", NamedTextColor.YELLOW),
    HELLSCOURGE("hellscourge", "Hellscourge", 12, false,
            "<gray>『</gray><gradient:#FF0000:#5F0000><bold>ʜᴇʟʟꜱᴄᴏᴜʀɢᴇ</bold></gradient><gray>』</gray>",
            "<#FF0000>", NamedTextColor.RED),
    ARCHITECT("architect", "Architect", 13, false,
            "<gradient:#4d6bff:#1a1f8c><bold>ᴀʀᴄʜɪᴛᴇᴄᴛ</bold></gradient>",
            "<#4d6bff>", NamedTextColor.BLUE),
    SUPREME("supreme", "Supreme", 14, false,
            "<gradient:#4ddfff:#e0fdff><bold>ꜱᴜᴘʀᴇᴍᴇ</bold></gradient>",
            "<#4ddfff>", NamedTextColor.AQUA),
    ABYSSMONARCH("abyssmonarch", "Abyss Monarch", 15, false,
            "<gradient:#5f27cd:#f9b6ff><bold>ᴀʙʏꜱꜱ ᴍᴏɴᴀʀᴄʜ</bold></gradient>",
            "<#5f27cd>", NamedTextColor.LIGHT_PURPLE),
    IMMORTAL("immortal", "Immortal", 16, false,
            "<gradient:#ff4fd8:#ffbbf5:#ffffff><bold>ɪᴍᴍᴏʀᴛᴀʟ</bold></gradient>",
            "<#ff4fd8>", NamedTextColor.LIGHT_PURPLE),
    DIREEMPEROR("direemperor", "Dire Emperor", 17, false,
            "<gradient:#ff7a00:#ffe9b3:#ffffff><bold>ᴅɪʀᴇ ᴇᴍᴘᴇʀᴏʀ</bold></gradient>",
            "<#ff7a00>", NamedTextColor.GOLD),
    HN_GOAT("hn-goat", "HN-GOAT", 18, false,
            "<gradient:#ff0000:#ff7b00:#fff700:#ffffff:#cfcfcf><bold>ʜɴ-ɢᴏᴀᴛ</bold></gradient>",
            "<#ff0000>", NamedTextColor.RED),
    LAVALORD("lavalord", "Lavalord", 19, false,
            "<bold><gradient:#FF4141:#FF4E96>ʟᴀᴠᴀʟ</gradient><#FF4E96>ᴏʀᴅ</#FF4E96></bold>",
            "<#FF4141>", NamedTextColor.RED),
    ICONIC("iconic", "Media", 20, false,
            "<bold><gradient:#F45454:#B65478>ᴍᴇᴅɪᴀ</gradient></bold>",
            "<#F45454>", NamedTextColor.LIGHT_PURPLE),
    HELPER("helper", "Helper", 21, true,
            "<bold><gradient:#00B129:#7DDB44>ʜᴇʟᴘᴇʀ</gradient></bold>",
            "<#00B129>", NamedTextColor.GREEN),
    MODERATOR("moderator", "Moderator", 22, true,
            "<bold><gradient:#0045B1:#4498DB>ᴍᴏᴅᴇʀᴀᴛᴏʀ</gradient></bold>",
            "<#0045B1>", NamedTextColor.BLUE),
    MANAGER("manager", "Manager", 23, true,
            "<bold><gradient:#DB9444:#F1FF00>ᴍᴀɴᴀɢᴇʀ</gradient></bold>",
            "<#DB9444>", NamedTextColor.GOLD),
    BUILDER("builder", "Builder", 24, true,
            "<bold><gradient:#FF5841:#FF0808>ʙᴜɪʟᴅ</gradient><#FF0808>ᴇʀ</#FF0808></bold>",
            "<#FF5841>", NamedTextColor.RED),
    DEV("dev", "Developer", 25, true,
            "<bold><gradient:#6600FF:#B300FF>ᴅᴇᴠᴇʟᴏᴘᴇʀ</gradient></bold>",
            "<#6600FF>", NamedTextColor.DARK_PURPLE),
    ADMIN("admin", "Admin", 26, true,
            "<bold><gradient:#A20000:#FF0000>ᴀᴅᴍɪɴ</gradient></bold>",
            "<#A20000>", NamedTextColor.DARK_RED),
    EO("eo", "EO", 27, true,
            "<bold><gradient:#FF61B7:#FF008A>ᴇᴏ</gradient></bold>",
            "<#FF008A>", NamedTextColor.LIGHT_PURPLE),
    SUPERVISOR("supervisor", "Supervisor", 28, true,
            "<bold><gradient:#FFFFFF:#2B2B2B>ꜱᴜᴘᴇʀᴠɪꜱᴏʀ</gradient></bold>",
            "<#FFFFFF>", NamedTextColor.WHITE),
    OWNER("owner", "Owner", 29, true,
            "<bold><gradient:#C30067:#FF008A>ᴏᴡɴᴇʀ</gradient></bold>",
            "<#FF008A>", NamedTextColor.DARK_RED);

    private final String groupName;
    private final String displayName;
    private final int tier;
    private final boolean staff;
    private final String prefix;
    private final String nameColorTag;
    private final NamedTextColor teamColor;

    /*
     * Constructs a rank group entry with its LuckPerms name, display name, hierarchy level, staff flag, and hardcoded MiniMessage visuals.
     */
    RankGroup(@NotNull String groupName,
              @NotNull String displayName,
              int tier,
              boolean staff,
              @NotNull String prefix,
              @NotNull String nameColorTag,
              @NotNull NamedTextColor teamColor) {
        this.groupName = groupName;
        this.displayName = displayName;
        this.tier = tier;
        this.staff = staff;
        this.prefix = prefix;
        this.nameColorTag = nameColorTag;
        this.teamColor = teamColor;
    }

    /*
     * Returns the human-readable display name for UI dialogs and Bedrock forms.
     */
    public @NotNull String getDisplayName() {
        return displayName;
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
     * Returns the numeric hierarchy level (1 = default up to 29 = owner).
     */
    public int getTier() {
        return tier;
    }

    /*
     * Returns the TAB and overhead team sort weight (lower number sorts higher in TAB).
     */
    public int getSortWeight() {
        return 30 - tier;
    }

    /*
     * Returns true if this group belongs to the staff hierarchy.
     */
    public boolean isStaff() {
        return staff;
    }

    /*
     * Returns the hardcoded pure MiniMessage prefix without trailing space.
     */
    public @NotNull String getPrefix() {
        return prefix;
    }

    /*
     * Returns the Bedrock-friendly MiniMessage prefix with standard ASCII letters instead of Small Caps.
     */
    public @NotNull String getBedrockPrefix() {
        return TextUtil.fromSmallCaps(prefix);
    }

    /*
     * Returns the MiniMessage color opening tag applied to the player name after the prefix.
     */
    public @NotNull String getNameColorTag() {
        return nameColorTag;
    }

    /*
     * Returns the closing MiniMessage color tag matching getNameColorTag().
     */
    public @NotNull String getNameColorCloseTag() {
        return "</" + nameColorTag.substring(1);
    }

    /*
     * Returns the closest Bukkit NamedTextColor for overhead team tinting.
     */
    public @NotNull NamedTextColor getTeamColor() {
        return teamColor;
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
