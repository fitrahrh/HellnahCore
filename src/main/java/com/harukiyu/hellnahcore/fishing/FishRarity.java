package com.harukiyu.hellnahcore.fishing;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/*
 * Six custom fish rarity tiers modeled after EvenMoreFish (Junk up to Legendary).
 */
public enum FishRarity {

    JUNK(1, "Junk", "<#9E9E9E>", 22.0, 0.1, 1.5, 5.0, false),
    COMMON(2, "Common", "<#FFFFFF>", 42.0, 0.5, 5.0, 12.0, false),
    UNCOMMON(3, "Uncommon", "<#55FF55>", 20.0, 2.0, 12.0, 25.0, false),
    RARE(4, "Rare", "<#48CAE4>", 10.0, 8.0, 25.0, 55.0, false),
    EPIC(5, "Epic", "<#C77DFF>", 4.5, 20.0, 60.0, 110.0, true),
    LEGENDARY(6, "Legendary", "<#FFD166>", 1.5, 50.0, 150.0, 250.0, true);

    private final int order;
    private final String displayName;
    private final String colorTag;
    private final double defaultWeight;
    private final double defaultMinKg;
    private final double defaultMaxKg;
    private final double defaultPricePerKg;
    private final boolean defaultBroadcast;

    /*
     * Constructs a custom fish rarity descriptor.
     */
    FishRarity(int order,
               @NotNull String displayName,
               @NotNull String colorTag,
               double defaultWeight,
               double defaultMinKg,
               double defaultMaxKg,
               double defaultPricePerKg,
               boolean defaultBroadcast) {
        this.order = order;
        this.displayName = displayName;
        this.colorTag = colorTag;
        this.defaultWeight = defaultWeight;
        this.defaultMinKg = defaultMinKg;
        this.defaultMaxKg = defaultMaxKg;
        this.defaultPricePerKg = defaultPricePerKg;
        this.defaultBroadcast = defaultBroadcast;
    }

    public int getOrder() {
        return order;
    }

    public @NotNull String getDisplayName() {
        return displayName;
    }

    public @NotNull String getColorTag() {
        return colorTag;
    }

    public @NotNull String getColorCloseTag() {
        return "</" + colorTag.substring(1);
    }

    public double getDefaultWeight() {
        return defaultWeight;
    }

    public double getDefaultMinKg() {
        return defaultMinKg;
    }

    public double getDefaultMaxKg() {
        return defaultMaxKg;
    }

    public double getDefaultPricePerKg() {
        return defaultPricePerKg;
    }

    public boolean isDefaultBroadcast() {
        return defaultBroadcast;
    }

    /*
     * Returns whether this rarity benefits from tournament Rarity Luck Boost (Rare, Epic, Legendary).
     */
    public boolean isHighRarity() {
        return order >= RARE.order;
    }

    /*
     * Parses a FishRarity enum constant safely by name.
     */
    public static @Nullable FishRarity fromName(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String norm = raw.trim().toUpperCase(Locale.ROOT);
        for (FishRarity r : values()) {
            if (r.name().equals(norm)) {
                return r;
            }
        }
        return null;
    }
}
