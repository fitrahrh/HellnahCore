package com.harukiyu.hellnahcore.jobs;

import org.jetbrains.annotations.NotNull;

/*
 * Per-job progression record for a player.
 * When a player leaves a job, active becomes false while level, xp, and prestige remain frozen and preserved.
 */
public final class PlayerJobProgress {

    private final String jobId;
    private int level;
    private double xp;
    private int prestige;
    private boolean active;
    private double totalEarned;

    /*
     * Creates a new job progress record starting at Level 1.
     */
    public PlayerJobProgress(@NotNull String jobId,
                             int level,
                             double xp,
                             int prestige,
                             boolean active,
                             double totalEarned) {
        this.jobId = jobId;
        this.level = Math.max(1, level);
        this.xp = Math.max(0.0, xp);
        this.prestige = Math.max(0, prestige);
        this.active = active;
        this.totalEarned = Math.max(0.0, totalEarned);
    }

    public @NotNull String getJobId() {
        return jobId;
    }

    public int getLevel() {
        return level;
    }

    public void setLevel(int level) {
        this.level = Math.max(1, level);
    }

    public double getXp() {
        return xp;
    }

    public void setXp(double xp) {
        this.xp = Math.max(0.0, xp);
    }

    public int getPrestige() {
        return prestige;
    }

    public void setPrestige(int prestige) {
        this.prestige = Math.max(0, prestige);
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public double getTotalEarned() {
        return totalEarned;
    }

    public void addEarned(double amount) {
        if (amount > 0.0) {
            this.totalEarned += amount;
        }
    }
}
