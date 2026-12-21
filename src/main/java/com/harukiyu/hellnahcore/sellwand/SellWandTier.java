package com.harukiyu.hellnahcore.sellwand;

import org.jetbrains.annotations.NotNull;

/*
 * Configurable tier definition for HellnahCore Sell Wands (Common through Legendary).
 */
public final class SellWandTier {

    private final String id;
    private final String displayName;
    private final String colorTag;
    private double multiplier;
    private int defaultUses;
    private long cooldownMs;

    /*
     * Creates a Sell Wand tier descriptor.
     */
    public SellWandTier(@NotNull String id,
                        @NotNull String displayName,
                        @NotNull String colorTag,
                        double multiplier,
                        int defaultUses,
                        long cooldownMs) {
        this.id = id;
        this.displayName = displayName;
        this.colorTag = colorTag;
        this.multiplier = multiplier;
        this.defaultUses = defaultUses;
        this.cooldownMs = cooldownMs;
    }

    /*
     * Returns lowercase tier identifier.
     */
    public @NotNull String getId() {
        return id;
    }

    /*
     * Returns human-readable rarity display name.
     */
    public @NotNull String getDisplayName() {
        return displayName;
    }

    /*
     * Returns opening MiniMessage color tag matching Custom Enchant rarity palette.
     */
    public @NotNull String getColorTag() {
        return colorTag;
    }

    /*
     * Returns matching closing MiniMessage color tag.
     */
    public @NotNull String getColorCloseTag() {
        if (colorTag.startsWith("<") && colorTag.endsWith(">") && colorTag.length() > 2) {
            return "</" + colorTag.substring(1);
        }
        return "</white>";
    }

    /*
     * Returns the tier's active sell multiplier (e.g. 1.4 for 1.4x).
     */
    public double getMultiplier() {
        return multiplier;
    }

    /*
     * Updates the tier's sell multiplier at runtime.
     */
    public void setMultiplier(double multiplier) {
        this.multiplier = Math.max(0.1, multiplier);
    }

    /*
     * Returns default uses for newly issued wands (-1 for unlimited).
     */
    public int getDefaultUses() {
        return defaultUses;
    }

    /*
     * Updates default uses for newly issued wands.
     */
    public void setDefaultUses(int defaultUses) {
        this.defaultUses = defaultUses < 0 ? -1 : Math.max(1, defaultUses);
    }

    /*
     * Returns cooldown between sell clicks in milliseconds.
     */
    public long getCooldownMs() {
        return cooldownMs;
    }

    /*
     * Updates cooldown in milliseconds.
     */
    public void setCooldownMs(long cooldownMs) {
        this.cooldownMs = Math.max(0L, cooldownMs);
    }
}
