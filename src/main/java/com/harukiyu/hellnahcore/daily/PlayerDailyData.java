package com.harukiyu.hellnahcore.daily;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/*
 * Persisted monthly attendance record tracking claimed calendar days,
 * claimed streak milestones (5/10/15/20/25), consecutive streak count, and last claim date.
 */
public final class PlayerDailyData {

    private final UUID playerUuid;
    private String yearMonth;
    private final Set<Integer> claimedDays = new TreeSet<>();
    private final Set<Integer> claimedMilestones = new TreeSet<>();
    private int currentStreak;
    private @Nullable String lastClaimDate;

    /*
     * Constructs a monthly daily reward tracking record for a player.
     */
    public PlayerDailyData(@NotNull UUID playerUuid, @NotNull String yearMonth) {
        this.playerUuid = playerUuid;
        this.yearMonth = yearMonth;
    }

    /*
     * Returns the player's UUID.
     */
    public @NotNull UUID getPlayerUuid() {
        return playerUuid;
    }

    /*
     * Returns the active calendar year-month string (YYYY-MM).
     */
    public @NotNull String getYearMonth() {
        return yearMonth;
    }

    /*
     * Resets monthly claimed days and milestones when transitioning to a new calendar month.
     */
    public void ensureMonth(@NotNull String currentYearMonth) {
        if (!this.yearMonth.equals(currentYearMonth)) {
            this.yearMonth = currentYearMonth;
            this.claimedDays.clear();
            this.claimedMilestones.clear();
            this.currentStreak = 0;
            this.lastClaimDate = null;
        }
    }

    /*
     * Resets all monthly claims and consecutive streak back to zero.
     */
    public void resetAll(@NotNull String currentYearMonth) {
        this.yearMonth = currentYearMonth;
        this.claimedDays.clear();
        this.claimedMilestones.clear();
        this.currentStreak = 0;
        this.lastClaimDate = null;
    }

    /*
     * Returns an unmodifiable set of claimed day-of-month integers (1-31).
     */
    public @NotNull Set<Integer> getClaimedDays() {
        return Collections.unmodifiableSet(claimedDays);
    }

    /*
     * Checks whether a specific day of the month has already been claimed.
     */
    public boolean hasClaimedDay(int day) {
        return claimedDays.contains(day);
    }

    /*
     * Records a claimed day-of-month integer.
     */
    public void addClaimedDay(int day) {
        if (day >= 1 && day <= 31) {
            claimedDays.add(day);
        }
    }

    /*
     * Populates claimed days from a comma-separated SQL string.
     */
    public void loadClaimedDays(@Nullable String csv) {
        claimedDays.clear();
        parseIntCsv(csv, claimedDays);
    }

    /*
     * Serializes claimed days into a comma-separated SQL string.
     */
    public @NotNull String serializeClaimedDays() {
        return joinIntCsv(claimedDays);
    }

    /*
     * Returns an unmodifiable set of claimed milestone thresholds (5, 10, 15, 20, 25).
     */
    public @NotNull Set<Integer> getClaimedMilestones() {
        return Collections.unmodifiableSet(claimedMilestones);
    }

    /*
     * Checks whether a specific milestone threshold has been claimed this month.
     */
    public boolean hasClaimedMilestone(int milestone) {
        return claimedMilestones.contains(milestone);
    }

    /*
     * Records a claimed milestone threshold.
     */
    public void addClaimedMilestone(int milestone) {
        if (milestone > 0) {
            claimedMilestones.add(milestone);
        }
    }

    /*
     * Populates claimed milestones from a comma-separated SQL string.
     */
    public void loadClaimedMilestones(@Nullable String csv) {
        claimedMilestones.clear();
        parseIntCsv(csv, claimedMilestones);
    }

    /*
     * Serializes claimed milestones into a comma-separated SQL string.
     */
    public @NotNull String serializeClaimedMilestones() {
        return joinIntCsv(claimedMilestones);
    }

    /*
     * Returns the raw stored consecutive streak counter.
     */
    public int getCurrentStreak() {
        return currentStreak;
    }

    /*
     * Updates the consecutive streak counter clamped to zero or positive.
     */
    public void setCurrentStreak(int currentStreak) {
        this.currentStreak = Math.max(0, currentStreak);
    }

    /*
     * Returns the ISO local date string (YYYY-MM-DD) of the most recent claim, or null.
     */
    public @Nullable String getLastClaimDate() {
        return lastClaimDate;
    }

    /*
     * Updates the ISO local date string (YYYY-MM-DD) of the most recent claim.
     */
    public void setLastClaimDate(@Nullable String lastClaimDate) {
        this.lastClaimDate = (lastClaimDate != null && !lastClaimDate.isBlank()) ? lastClaimDate.trim() : null;
    }

    /*
     * Parses positive integers from a comma-separated string into the destination set.
     */
    private static void parseIntCsv(@Nullable String csv, @NotNull Set<Integer> target) {
        if (csv == null || csv.isBlank()) {
            return;
        }
        for (String part : csv.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                try {
                    target.add(Integer.parseInt(trimmed));
                } catch (NumberFormatException ignored) {
                }
            }
        }
    }

    /*
     * Joins a set of integers into a comma-separated SQL string.
     */
    private static @NotNull String joinIntCsv(@NotNull Set<Integer> values) {
        StringBuilder sb = new StringBuilder();
        for (Integer val : values) {
            if (!sb.isEmpty()) {
                sb.append(',');
            }
            sb.append(val);
        }
        return sb.toString();
    }
}
