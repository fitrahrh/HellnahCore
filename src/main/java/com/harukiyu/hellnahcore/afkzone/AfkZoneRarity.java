package com.harukiyu.hellnahcore.afkzone;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/*
 * Five AFK Zone reward rarities with display colors, default roll weights, and broadcast flags.
 */
public enum AfkZoneRarity {

    COMMON(1, "Common", "<#FFFFFF>", 55.0, false),
    UNCOMMON(2, "Uncommon", "<#55FF55>", 25.0, false),
    RARE(3, "Rare", "<#48CAE4>", 13.0, false),
    EPIC(4, "Epic", "<#C77DFF>", 5.5, false),
    LEGENDARY(5, "Legendary", "<#FFD166>", 1.5, true);

    private final int order;
    private final String displayName;
    private final String colorTag;
    private final double defaultWeight;
    private final boolean broadcast;

    /*
     * Constructs an AFK Zone rarity tier descriptor.
     */
    AfkZoneRarity(int order,
                  @NotNull String displayName,
                  @NotNull String colorTag,
                  double defaultWeight,
                  boolean broadcast) {
        this.order = order;
        this.displayName = displayName;
        this.colorTag = colorTag;
        this.defaultWeight = defaultWeight;
        this.broadcast = broadcast;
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

    public boolean isBroadcast() {
        return broadcast;
    }

    /*
     * Parses an AfkZoneRarity by name case-insensitively.
     */
    public static @Nullable AfkZoneRarity fromName(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String norm = raw.trim().toUpperCase(Locale.ROOT);
        for (AfkZoneRarity r : values()) {
            if (r.name().equals(norm)) {
                return r;
            }
        }
        return null;
    }
}
