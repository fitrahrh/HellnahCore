package com.harukiyu.hellnahcore.ranked;

import org.jetbrains.annotations.NotNull;

/*
 * Competitive division tiers resolved from Ranked Points (RP).
 */
public enum RankedDivision {

    BRONZE("Bronze", 0, "<#CD7F32>"),
    SILVER("Silver", 1100, "<#D9E2EC>"),
    GOLD("Gold", 1300, "<#FFD166>"),
    PLATINUM("Platinum", 1550, "<#48CAE4>"),
    DIAMOND("Diamond", 1850, "<#00E676>"),
    MASTER("Master", 2200, "<#C77DFF>"),
    LEGEND("Legend", 2600, "<#ff2a2a>");

    private final String displayName;
    private final int minRp;
    private final String colorTag;

    /*
     * Creates a ranked division tier with display name, minimum RP, and MiniMessage color.
     */
    RankedDivision(@NotNull String displayName, int minRp, @NotNull String colorTag) {
        this.displayName = displayName;
        this.minRp = minRp;
        this.colorTag = colorTag;
    }

    /*
     * Returns the division display name.
     */
    public @NotNull String getDisplayName() {
        return displayName;
    }

    /*
     * Returns the formatted MiniMessage division badge.
     */
    public @NotNull String formatBadge() {
        return colorTag + displayName + "</" + colorTag.substring(1);
    }

    /*
     * Resolves the highest division unlocked for a given RP score.
     */
    public static @NotNull RankedDivision fromRp(int rp) {
        RankedDivision best = BRONZE;
        for (RankedDivision div : values()) {
            if (rp >= div.minRp) {
                best = div;
            }
        }
        return best;
    }
}
