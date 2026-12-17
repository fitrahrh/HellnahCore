package com.harukiyu.hellnahcore.quest;

import org.jetbrains.annotations.NotNull;

/*
 * Mutable per-player progress state for one of today's 6 assigned daily quests.
 */
public final class PlayerQuestEntry {

    private final String questId;
    private QuestStatus status;
    private int progress;

    /*
     * Creates a daily quest state record.
     */
    public PlayerQuestEntry(@NotNull String questId, @NotNull QuestStatus status, int progress) {
        this.questId = questId;
        this.status = status;
        this.progress = Math.max(0, progress);
    }

    /*
     * Returns the quest template identifier.
     */
    public @NotNull String getQuestId() {
        return questId;
    }

    /*
     * Returns the current status (AVAILABLE, ACTIVE, or COMPLETED).
     */
    public @NotNull QuestStatus getStatus() {
        return status;
    }

    /*
     * Updates the quest status.
     */
    public void setStatus(@NotNull QuestStatus status) {
        this.status = status;
    }

    /*
     * Returns the current objective progress count.
     */
    public int getProgress() {
        return progress;
    }

    /*
     * Updates the objective progress count clamped to non-negative values.
     */
    public void setProgress(int progress) {
        this.progress = Math.max(0, progress);
    }
}
