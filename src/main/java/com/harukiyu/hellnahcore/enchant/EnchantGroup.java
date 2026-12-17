package com.harukiyu.hellnahcore.enchant;

import org.bukkit.Material;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/*
 * Rarity tiers for Custom Enchantments modeled after AdvancedEnchantments groups.
 * Determines display colors, sorting order in item lore, and Blacksmith crafting difficulty.
 */
public enum EnchantGroup {

    SIMPLE(1, "Simple", "<#A8DADC>", Material.IRON_NUGGET),
    UNIQUE(2, "Unique", "<#55FF55>", Material.EMERALD),
    ELITE(3, "Elite", "<#48CAE4>", Material.DIAMOND),
    ULTIMATE(4, "Ultimate", "<#FFD166>", Material.BLAZE_POWDER),
    LEGENDARY(5, "Legendary", "<#FF9F1C>", Material.NETHER_STAR);

    private final int rarityOrder;
    private final String displayName;
    private final String colorTag;
    private final Material bookIcon;

    /*
     * Constructs an enchantment rarity tier descriptor.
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
     * Returns numeric rarity rank (1 = Simple up to 5 = Legendary).
     */
    public int getRarityOrder() {
        return rarityOrder;
    }

    /*
     * Returns human-readable tier name.
     */
    public @NotNull String getDisplayName() {
        return displayName;
    }

    /*
     * Returns opening MiniMessage color tag for this tier.
     */
    public @NotNull String getColorTag() {
        return colorTag;
    }

    /*
     * Returns matching closing MiniMessage color tag for this tier.
     */
    public @NotNull String getColorCloseTag() {
        return "</" + colorTag.substring(1);
    }

    /*
     * Returns representative Dialog sprite Material for this tier.
     */
    public @NotNull Material getBookIcon() {
        return bookIcon;
    }

    /*
     * Parses an EnchantGroup by case-insensitive name with null fallback.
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
        return null;
    }
}
