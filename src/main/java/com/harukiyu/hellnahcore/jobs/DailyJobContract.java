package com.harukiyu.hellnahcore.jobs;

import org.jetbrains.annotations.NotNull;

/*
 * Daily rotating profession contract assigned to a player for bonus money and Job XP.
 */
public final class DailyJobContract {

    private final String jobId;
    private final String actionCategory;
    private final String targetKey;
    private final int requiredAmount;
    private final double moneyReward;
    private final double xpReward;
    private int progress;
    private boolean completed;

    /*
     * Creates a daily contract instance.
     */
    public DailyJobContract(@NotNull String jobId,
                            @NotNull String actionCategory,
                            @NotNull String targetKey,
                            int requiredAmount,
                            double moneyReward,
                            double xpReward) {
        this.jobId = jobId;
        this.actionCategory = actionCategory;
        this.targetKey = targetKey;
        this.requiredAmount = Math.max(1, requiredAmount);
        this.moneyReward = Math.max(0.0, moneyReward);
        this.xpReward = Math.max(0.0, xpReward);
        this.progress = 0;
        this.completed = false;
    }

    public @NotNull String getJobId() {
        return jobId;
    }

    public @NotNull String getActionCategory() {
        return actionCategory;
    }

    public @NotNull String getTargetKey() {
        return targetKey;
    }

    public int getRequiredAmount() {
        return requiredAmount;
    }

    public double getMoneyReward() {
        return moneyReward;
    }

    public double getXpReward() {
        return xpReward;
    }

    public int getProgress() {
        return progress;
    }

    public boolean isCompleted() {
        return completed;
    }

    /*
     * Advances progress if the action matches and returns true on the exact completion trigger.
     */
    public boolean increment(@NotNull String jobId, @NotNull String actionCategory, @NotNull String targetKey, int delta) {
        if (completed || delta <= 0) {
            return false;
        }
        if (!this.jobId.equals(jobId) || !this.actionCategory.equals(actionCategory) || !this.targetKey.equals(targetKey)) {
            return false;
        }
        this.progress = Math.min(requiredAmount, this.progress + delta);
        if (this.progress >= requiredAmount) {
            this.completed = true;
            return true;
        }
        return false;
    }
}
