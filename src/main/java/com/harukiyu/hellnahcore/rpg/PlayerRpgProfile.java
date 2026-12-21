package com.harukiyu.hellnahcore.rpg;

import org.jetbrains.annotations.NotNull;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

/*
 * Runtime RPG progression profile for an online or cached player, storing skill levels, XP,
 * current mana, and active mana ability timers.
 */
public final class PlayerRpgProfile {

    private final UUID playerUuid;
    private final Map<RpgSkillType, Integer> levels = new EnumMap<>(RpgSkillType.class);
    private final Map<RpgSkillType, Double> xp = new EnumMap<>(RpgSkillType.class);
    private double mana = 100.0;
    private boolean actionBarEnabled = true;
    private long lastCombatMs = 0L;
    private long replenishActiveUntilMs = 0L;
    private long xpFlashUntilMs = 0L;
    private String xpFlashMessage = "";
    private boolean dirty = false;

    /*
     * Creates a default profile starting all skills at Level 1 with 0 XP.
     */
    public PlayerRpgProfile(@NotNull UUID playerUuid) {
        this.playerUuid = playerUuid;
        for (RpgSkillType type : RpgSkillType.values()) {
            levels.put(type, 1);
            xp.put(type, 0.0);
        }
    }

    public @NotNull UUID getPlayerUuid() {
        return playerUuid;
    }

    public int getLevel(@NotNull RpgSkillType type) {
        return levels.getOrDefault(type, 1);
    }

    public void setLevel(@NotNull RpgSkillType type, int level) {
        levels.put(type, Math.max(1, level));
        this.dirty = true;
    }

    public double getXp(@NotNull RpgSkillType type) {
        return xp.getOrDefault(type, 0.0);
    }

    public void setXp(@NotNull RpgSkillType type, double value) {
        xp.put(type, Math.max(0.0, value));
        this.dirty = true;
    }

    /*
     * Initializes a skill from database without marking dirty.
     */
    public void loadSkill(@NotNull RpgSkillType type, int level, double xpAmount) {
        levels.put(type, Math.max(1, level));
        xp.put(type, Math.max(0.0, xpAmount));
    }

    /*
     * Computes total Power Level (sum of all 8 skill levels).
     */
    public int getPowerLevel() {
        int sum = 0;
        for (RpgSkillType type : RpgSkillType.values()) {
            sum += getLevel(type);
        }
        return sum;
    }

    /*
     * Computes average skill level across all 8 skills.
     */
    public double getAverageSkillLevel() {
        return getPowerLevel() / (double) RpgSkillType.values().length;
    }

    /*
     * Computes a specific derived RPG stat from all skill levels (Level 1 contributes 0 bonus).
     */
    public double getStat(@NotNull RpgStatType stat) {
        double total = 0.0;
        for (RpgSkillType skill : RpgSkillType.values()) {
            int gainedLevels = Math.max(0, getLevel(skill) - 1);
            if (gainedLevels == 0) {
                continue;
            }
            total += switch (stat) {
                case HEALTH -> skill.getHealthPerLevel() * gainedLevels;
                case STRENGTH -> skill.getStrengthPerLevel() * gainedLevels;
                case TOUGHNESS -> skill.getToughnessPerLevel() * gainedLevels;
                case REGENERATION -> skill.getRegenPerLevel() * gainedLevels;
                case LUCK -> skill.getLuckPerLevel() * gainedLevels;
                case WISDOM -> skill.getWisdomPerLevel() * gainedLevels;
            };
        }
        return total;
    }

    public double getMana() {
        return mana;
    }

    public void setMana(double mana) {
        this.mana = Math.max(0.0, mana);
    }

    public boolean isActionBarEnabled() {
        return actionBarEnabled;
    }

    public void setActionBarEnabled(boolean actionBarEnabled) {
        this.actionBarEnabled = actionBarEnabled;
    }

    public long getLastCombatMs() {
        return lastCombatMs;
    }

    public void markCombat() {
        this.lastCombatMs = System.currentTimeMillis();
    }

    public boolean isInCombat(long nowMs) {
        return (nowMs - lastCombatMs) < 10_000L;
    }

    public boolean isReplenishActive(long nowMs) {
        return nowMs < replenishActiveUntilMs;
    }

    public void setReplenishActiveUntilMs(long replenishActiveUntilMs) {
        this.replenishActiveUntilMs = replenishActiveUntilMs;
    }

    public void setXpFlash(@NotNull String message, long durationMs) {
        this.xpFlashMessage = message;
        this.xpFlashUntilMs = System.currentTimeMillis() + durationMs;
    }

    public @NotNull String getActiveXpFlash(long nowMs) {
        return nowMs < xpFlashUntilMs ? xpFlashMessage : "";
    }

    public boolean isDirty() {
        return dirty;
    }

    public void clearDirty() {
        this.dirty = false;
    }
}
