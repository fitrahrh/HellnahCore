package com.harukiyu.hellnahcore.jobs;

import org.bukkit.Material;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/*
 * Immutable definition of a profession loaded from jobs-catalog.yml.
 */
public final class JobDefinition {

    /*
     * Base XP and money payout for a single job action target (e.g. block-break: DIAMOND_ORE).
     */
    public record ActionPayout(double xp, double money) {
    }

    private final String id;
    private final String displayName;
    private final String plainName;
    private final List<String> description;
    private final Material icon;
    private final String colorTag;
    private final JobCategory category;
    private final int maxLevel;
    private final int maxPrestige;
    private final int prestigeLevelRequirement;
    private final double baseXp;
    private final double xpMultiplier;
    private final Map<String, Map<String, ActionPayout>> actions;
    private final Map<Integer, Double> milestoneMoney;

    /*
     * Constructs an immutable JobDefinition.
     */
    public JobDefinition(@NotNull String id,
                         @NotNull String displayName,
                         @NotNull String plainName,
                         @NotNull List<String> description,
                         @NotNull Material icon,
                         @NotNull String colorTag,
                         @NotNull JobCategory category,
                         int maxLevel,
                         int maxPrestige,
                         int prestigeLevelRequirement,
                         double baseXp,
                         double xpMultiplier,
                         @NotNull Map<String, Map<String, ActionPayout>> actions,
                         @NotNull Map<Integer, Double> milestoneMoney) {
        this.id = id;
        this.displayName = displayName;
        this.plainName = plainName;
        this.description = Collections.unmodifiableList(description);
        this.icon = icon;
        this.colorTag = colorTag;
        this.category = category;
        this.maxLevel = Math.max(1, maxLevel);
        this.maxPrestige = Math.max(0, maxPrestige);
        this.prestigeLevelRequirement = Math.max(1, prestigeLevelRequirement);
        this.baseXp = Math.max(10.0, baseXp);
        this.xpMultiplier = Math.max(1.01, xpMultiplier);
        this.actions = actions;
        this.milestoneMoney = milestoneMoney;
    }

    public @NotNull String getId() {
        return id;
    }

    public @NotNull String getDisplayName() {
        return displayName;
    }

    public @NotNull String getPlainName() {
        return plainName;
    }

    public @NotNull List<String> getDescription() {
        return description;
    }

    public @NotNull Material getIcon() {
        return icon;
    }

    public @NotNull String getColorTag() {
        return colorTag;
    }

    public @NotNull String getColorCloseTag() {
        if (colorTag.startsWith("<") && colorTag.endsWith(">") && colorTag.length() > 2) {
            return "</" + colorTag.substring(1);
        }
        return "</white>";
    }

    public @NotNull JobCategory getCategory() {
        return category;
    }

    public int getMaxLevel() {
        return maxLevel;
    }

    public int getMaxPrestige() {
        return maxPrestige;
    }

    public int getPrestigeLevelRequirement() {
        return prestigeLevelRequirement;
    }

    /*
     * Computes XP required to advance from currentLevel to currentLevel + 1.
     */
    public double getXpRequired(int currentLevel) {
        int lvl = Math.max(1, currentLevel);
        return Math.round(baseXp * Math.pow(xpMultiplier, lvl - 1));
    }

    /*
     * Looks up payout for a given action category (block-break, farming, mob-kill, etc.) and uppercase target key.
     */
    public @Nullable ActionPayout findAction(@NotNull String actionCategory, @NotNull String targetKey) {
        Map<String, ActionPayout> map = actions.get(actionCategory);
        if (map == null) {
            return null;
        }
        return map.get(targetKey);
    }

    public @NotNull Map<String, Map<String, ActionPayout>> getActions() {
        return actions;
    }

    public double getMilestoneMoney(int level) {
        return milestoneMoney.getOrDefault(level, 0.0);
    }
}
