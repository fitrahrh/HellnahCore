package com.harukiyu.hellnahcore.enchant;

import org.bukkit.Material;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/*
 * MMORPG Rarity tiers for HellnahCore Custom Enchantments (Common up to Divine).
 * Controls display colors, lore sorting priority, and Blacksmith Crucible difficulty.
 */
public enum EnchantGroup {

    COMMON(1, "Common", "<#B8C0CC>", Material.IRON_NUGGET),
    UNCOMMON(2, "Uncommon", "<#55FF55>", Material.EMERALD),
    RARE(3, "Rare", "<#48CAE4>", Material.LAPIS_LAZULI),
    EPIC(4, "Epic", "<#C77DFF>", Material.AMETHYST_SHARD),
    LEGENDARY(5, "Legendary", "<#FF9F1C>", Material.DIAMOND),
    MYTHIC(6, "Mythic", "<#FF2A6D>", Material.BLAZE_POWDER),
    DIVINE(7, "Divine", "<#FFD166>", Material.NETHER_STAR);

    private final int rarityOrder;
    private final String displayName;
    private final String colorTag;
    private final Material bookIcon;

    /*
     * Constructs an MMORPG rarity tier descriptor.
     */
    EnchantGroup(int rarityOrder,
                 @NotNull String displayName,
                 @NotNull String colorTag,
                 @NotNull Material bookIcon) {
        this.rarityOrder = rarityOrder;
        this.displayName = displayName;
        this.colorTag = colorTag;
        this.bookIcon = bookIcon;
    }

    /*
     * Returns numeric rarity rank (1 = Common up to 7 = Divine).
     */
    public int getRarityOrder() {
        return rarityOrder;
    }

    /*
     * Returns human-readable MMORPG rarity tier name.
     */
    public @NotNull String getDisplayName() {
        return displayName;
    }

    /*
     * Returns opening MiniMessage color tag for this rarity.
     */
    public @NotNull String getColorTag() {
        return colorTag;
    }

    /*
     * Returns matching closing MiniMessage color tag for this rarity.
     */
    public @NotNull String getColorCloseTag() {
        return "</" + colorTag.substring(1);
    }

    /*
     * Returns representative Dialog sprite Material for this rarity.
     */
    public @NotNull Material getBookIcon() {
        return bookIcon;
    }

    /*
     * Parses an EnchantGroup by name or legacy AdvancedEnchantments tier alias.
     */
    public static @Nullable EnchantGroup fromName(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String norm = raw.trim().toUpperCase(Locale.ROOT);
        for (EnchantGroup g : values()) {
            if (g.name().equals(norm)) {
                return g;
            }
        }
        return switch (norm) {
            case "SIMPLE" -> COMMON;
            case "UNIQUE" -> UNCOMMON;
            case "ELITE" -> RARE;
            case "ULTIMATE" -> EPIC;
            case "SOUL" -> LEGENDARY;
            case "HEROIC", "MASTERY", "FABLED" -> MYTHIC;
            default -> null;
        };
    }
}
