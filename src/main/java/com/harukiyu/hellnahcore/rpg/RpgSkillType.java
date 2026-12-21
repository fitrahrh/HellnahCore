package com.harukiyu.hellnahcore.rpg;

import org.bukkit.Material;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/*
 * The 8 core Survival RPG Skills modeled after AuraSkills, tuned for HellnahCore Full RPG balance.
 */
public enum RpgSkillType {

    MINING("mining", "Mining", "Tambang", "<#48CAE4>", Material.DIAMOND_PICKAXE,
            1.2, 0.0, 1.5, 0.0, 0.6, 0.0,
            "Lucky Miner & Vein Stamina", "Speed Mine (Sneak + Right-Click Pickaxe)"),
    FARMING("farming", "Farming", "Bertani", "<#55FF55>", Material.GOLDEN_HOE,
            2.5, 0.0, 0.0, 0.8, 0.5, 0.0,
            "Bountiful Harvest & Green Thumb", "Replenish (Sneak + Right-Click Hoe)"),
    FORAGING("foraging", "Foraging", "Menebang", "<#8AC926>", Material.IRON_AXE,
            1.0, 1.2, 1.2, 0.0, 0.4, 0.0,
            "Lumberjack & Forest Valor", "Treecapitator (Sneak + Right-Click Axe)"),
    EXCAVATION("excavation", "Excavation", "Menggali", "<#DDA15E>", Material.IRON_SHOVEL,
            1.0, 0.0, 0.5, 0.0, 0.8, 1.0,
            "Bigger Scoop & Metal Detector", "Passive Treasure Finder"),
    FISHING("fishing", "Fishing", "Memancing", "<#00B4D8>", Material.FISHING_ROD,
            1.2, 0.0, 0.0, 0.8, 0.9, 0.4,
            "Lucky Catch & Treasure Hunter", "Synergizes with Custom Fishing"),
    FIGHTING("fighting", "Fighting", "Bertarung", "<#FF4D6D>", Material.DIAMOND_SWORD,
            1.5, 1.8, 0.0, 0.5, 0.0, 0.0,
            "First Strike & Battle Focus", "Absorption (Sneak + Right-Click Sword)"),
    ARCHERY("archery", "Archery", "Memanah", "<#FFB703>", Material.BOW,
            0.5, 1.5, 0.0, 0.0, 0.8, 0.8,
            "Piercing Shot & Arrow Mastery", "Long-Range Precision Scaling"),
    DEFENSE("defense", "Defense", "Pertahanan", "<#C77DFF>", Material.SHIELD,
            3.0, 0.0, 2.0, 0.8, 0.0, 0.0,
            "Shielding & Light Fall", "Absorption (Sneak + Right-Click Sword)");

    private final String id;
    private final String nameEn;
    private final String nameId;
    private final String colorTag;
    private final Material icon;
    private final double healthPerLevel;
    private final double strengthPerLevel;
    private final double toughnessPerLevel;
    private final double regenPerLevel;
    private final double luckPerLevel;
    private final double wisdomPerLevel;
    private final String passiveSummary;
    private final String activeSummary;

    /*
     * Defines an RPG Skill and its per-level stat contributions.
     */
    RpgSkillType(@NotNull String id,
                 @NotNull String nameEn,
                 @NotNull String nameId,
                 @NotNull String colorTag,
                 @NotNull Material icon,
                 double healthPerLevel,
                 double strengthPerLevel,
                 double toughnessPerLevel,
                 double regenPerLevel,
                 double luckPerLevel,
                 double wisdomPerLevel,
                 @NotNull String passiveSummary,
                 @NotNull String activeSummary) {
        this.id = id;
        this.nameEn = nameEn;
        this.nameId = nameId;
        this.colorTag = colorTag;
        this.icon = icon;
        this.healthPerLevel = healthPerLevel;
        this.strengthPerLevel = strengthPerLevel;
        this.toughnessPerLevel = toughnessPerLevel;
        this.regenPerLevel = regenPerLevel;
        this.luckPerLevel = luckPerLevel;
        this.wisdomPerLevel = wisdomPerLevel;
        this.passiveSummary = passiveSummary;
        this.activeSummary = activeSummary;
    }

    public @NotNull String getId() {
        return id;
    }

    public @NotNull String getDisplayName(boolean indonesian) {
        return indonesian ? nameId : nameEn;
    }

    public @NotNull String getColorTag() {
        return colorTag;
    }

    public @NotNull String getColorCloseTag() {
        return "</" + colorTag.substring(1);
    }

    public @NotNull Material getIcon() {
        return icon;
    }

    public double getHealthPerLevel() {
        return healthPerLevel;
    }

    public double getStrengthPerLevel() {
        return strengthPerLevel;
    }

    public double getToughnessPerLevel() {
        return toughnessPerLevel;
    }

    public double getRegenPerLevel() {
        return regenPerLevel;
    }

    public double getLuckPerLevel() {
        return luckPerLevel;
    }

    public double getWisdomPerLevel() {
        return wisdomPerLevel;
    }

    public @NotNull String getPassiveSummary() {
        return passiveSummary;
    }

    public @NotNull String getActiveSummary() {
        return activeSummary;
    }

    /*
     * Parses a skill type by id or enum name.
     */
    public static @Nullable RpgSkillType fromName(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        for (RpgSkillType t : values()) {
            if (t.id.equals(norm) || t.name().equalsIgnoreCase(norm)) {
                return t;
            }
        }
        return null;
    }
}
