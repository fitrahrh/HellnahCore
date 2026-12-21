package com.harukiyu.hellnahcore.jobs;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/*
 * Runtime Jobs profile for a player holding active + frozen jobs, daily contracts,
 * leave cooldowns, BossBar preference, and per-minute anti-macro income tracking.
 */
public final class PlayerJobsProfile {

    private final UUID playerUuid;
    private final Map<String, PlayerJobProgress> jobs = new ConcurrentHashMap<>();
    private final List<DailyJobContract> dailyContracts = new ArrayList<>();
    private @Nullable LocalDate contractsDate;
    private boolean bossBarEnabled = true;
    private long lastLeaveMs = 0L;
    private long minuteWindowStartMs = 0L;
    private double earnedThisMinute = 0.0;
    private @Nullable LocalDate earningDate;
    private double earnedToday = 0.0;
    private boolean dailyCapNotified = false;
    private boolean dirty = false;

    /*
     * Constructs an empty jobs profile for a player UUID.
     */
    public PlayerJobsProfile(@NotNull UUID playerUuid) {
        this.playerUuid = playerUuid;
    }

    public @NotNull UUID getPlayerUuid() {
        return playerUuid;
    }

    public @NotNull Collection<PlayerJobProgress> getAllProgress() {
        return jobs.values();
    }

    public @Nullable PlayerJobProgress getProgress(@NotNull String jobId) {
        return jobs.get(jobId);
    }

    public void putLoadedProgress(@NotNull PlayerJobProgress progress) {
        jobs.put(progress.getJobId(), progress);
    }

    public void putProgress(@NotNull PlayerJobProgress progress) {
        jobs.put(progress.getJobId(), progress);
        this.dirty = true;
    }

    /*
     * Returns all currently active jobs for this player.
     */
    public @NotNull List<PlayerJobProgress> getActiveJobs() {
        List<PlayerJobProgress> active = new ArrayList<>();
        for (PlayerJobProgress p : jobs.values()) {
            if (p.isActive()) {
                active.add(p);
            }
        }
        return active;
    }

    /*
     * Returns all frozen (previously joined, now left) jobs with preserved progress.
     */
    public @NotNull List<PlayerJobProgress> getFrozenJobs() {
        List<PlayerJobProgress> frozen = new ArrayList<>();
        for (PlayerJobProgress p : jobs.values()) {
            if (!p.isActive()) {
                frozen.add(p);
            }
        }
        return frozen;
    }

    public int getActiveJobCount() {
        int count = 0;
        for (PlayerJobProgress p : jobs.values()) {
            if (p.isActive()) {
                count++;
            }
        }
        return count;
    }

    public boolean isActiveIn(@NotNull String jobId) {
        PlayerJobProgress p = jobs.get(jobId);
        return p != null && p.isActive();
    }

    public boolean isBossBarEnabled() {
        return bossBarEnabled;
    }

    public void setBossBarEnabled(boolean bossBarEnabled) {
        this.bossBarEnabled = bossBarEnabled;
    }

    public long getLastLeaveMs() {
        return lastLeaveMs;
    }

    public void setLastLeaveMs(long lastLeaveMs) {
        this.lastLeaveMs = lastLeaveMs;
    }

    /*
     * Tracks per-minute income cap (soft anti-macro guard) and returns allowed payout portion.
     */
    public double consumeAllowedMoney(double requested, double maxPerMinute) {
        if (requested <= 0.0 || maxPerMinute <= 0.0) {
            return Math.max(0.0, requested);
        }
        long now = System.currentTimeMillis();
        if (now - minuteWindowStartMs >= 60_000L) {
            minuteWindowStartMs = now;
            earnedThisMinute = 0.0;
        }
        double remaining = Math.max(0.0, maxPerMinute - earnedThisMinute);
        double granted = Math.min(requested, remaining);
        earnedThisMinute += granted;
        return granted;
    }

    /*
     * Enforces the daily grinding income cap while allowing Job XP & Daily Contracts to continue.
     */
    public double consumeAllowedDailyMoney(double requested, double maxPerDay, @NotNull LocalDate today) {
        if (requested <= 0.0 || maxPerDay <= 0.0) {
            return Math.max(0.0, requested);
        }
        if (!today.equals(earningDate)) {
            earningDate = today;
            earnedToday = 0.0;
            dailyCapNotified = false;
        }
        double remaining = Math.max(0.0, maxPerDay - earnedToday);
        double granted = Math.min(requested, remaining);
        earnedToday += granted;
        return granted;
    }

    public double getEarnedToday(@NotNull LocalDate today) {
        return today.equals(earningDate) ? earnedToday : 0.0;
    }

    public boolean markDailyCapNotifiedIfFirst(@NotNull LocalDate today) {
        if (!today.equals(earningDate)) {
            earningDate = today;
            earnedToday = 0.0;
            dailyCapNotified = false;
        }
        if (dailyCapNotified) {
            return false;
        }
        dailyCapNotified = true;
        return true;
    }

    public @NotNull List<DailyJobContract> getDailyContracts() {
        return dailyContracts;
    }

    public @Nullable LocalDate getContractsDate() {
        return contractsDate;
    }

    public void setDailyContracts(@NotNull LocalDate date, @NotNull List<DailyJobContract> contracts) {
        this.contractsDate = date;
        this.dailyContracts.clear();
        this.dailyContracts.addAll(contracts);
    }

    public boolean isDirty() {
        return dirty;
    }

    public void markDirty() {
        this.dirty = true;
    }

    public void clearDirty() {
        this.dirty = false;
    }
}
