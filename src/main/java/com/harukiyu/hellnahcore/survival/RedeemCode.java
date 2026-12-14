package com.harukiyu.hellnahcore.survival;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/*
 * Represents a persisted redeem gift code with multi-command rewards,
 * expiry timestamp, global usage cap, IP anti-alt limit, and playtime gate.
 */
public final class RedeemCode {

    private final String code;
    private final List<String> commands;
    private int maxUses;
    private int usedCount;
    private int ipLimit;
    private int minPlaytimeMinutes;
    private long expiresAtMs;
    private boolean enabled;
    private final String createdBy;
    private final long createdAtMs;

    /*
     * Constructs a redeem code model.
     */
    public RedeemCode(@NotNull String code,
                      @NotNull List<String> commands,
                      int maxUses,
                      int usedCount,
                      int ipLimit,
                      int minPlaytimeMinutes,
                      long expiresAtMs,
                      boolean enabled,
                      @NotNull String createdBy,
                      long createdAtMs) {
        this.code = code.trim().toUpperCase(Locale.ROOT);
        this.commands = new ArrayList<>(commands);
        this.maxUses = maxUses;
        this.usedCount = usedCount;
        this.ipLimit = ipLimit;
        this.minPlaytimeMinutes = Math.max(0, minPlaytimeMinutes);
        this.expiresAtMs = Math.max(0L, expiresAtMs);
        this.enabled = enabled;
        this.createdBy = createdBy;
        this.createdAtMs = createdAtMs;
    }

    /*
     * Returns the normalized uppercase redeem code key.
     */
    public @NotNull String getCode() {
        return code;
    }

    /*
     * Returns the mutable list of console reward commands executed on claim.
     */
    public @NotNull List<String> getCommands() {
        return commands;
    }

    /*
     * Returns global maximum redemption cap (-1 for unlimited).
     */
    public int getMaxUses() {
        return maxUses;
    }

    /*
     * Updates global maximum redemption cap.
     */
    public void setMaxUses(int maxUses) {
        this.maxUses = maxUses;
    }

    /*
     * Returns current total claim count.
     */
    public int getUsedCount() {
        return usedCount;
    }

    /*
     * Increments the total claim counter.
     */
    public void incrementUsedCount() {
        this.usedCount++;
    }

    /*
     * Returns maximum claims allowed per unique IP address (-1 for unlimited).
     */
    public int getIpLimit() {
        return ipLimit;
    }

    /*
     * Updates the per-IP redemption limit.
     */
    public void setIpLimit(int ipLimit) {
        this.ipLimit = ipLimit;
    }

    /*
     * Returns minimum player playtime in minutes required to claim this code.
     */
    public int getMinPlaytimeMinutes() {
        return minPlaytimeMinutes;
    }

    /*
     * Updates minimum player playtime in minutes.
     */
    public void setMinPlaytimeMinutes(int minPlaytimeMinutes) {
        this.minPlaytimeMinutes = Math.max(0, minPlaytimeMinutes);
    }

    /*
     * Returns expiration timestamp in epoch milliseconds (0 for never expires).
     */
    public long getExpiresAtMs() {
        return expiresAtMs;
    }

    /*
     * Updates expiration timestamp in epoch milliseconds.
     */
    public void setExpiresAtMs(long expiresAtMs) {
        this.expiresAtMs = Math.max(0L, expiresAtMs);
    }

    /*
     * Returns whether this redeem code is currently enabled.
     */
    public boolean isEnabled() {
        return enabled;
    }

    /*
     * Updates whether this redeem code is enabled.
     */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /*
     * Returns the creator name.
     */
    public @NotNull String getCreatedBy() {
        return createdBy;
    }

    /*
     * Returns the creation epoch timestamp in milliseconds.
     */
    public long getCreatedAtMs() {
        return createdAtMs;
    }

    /*
     * Returns whether this code has passed its expiration timestamp.
     */
    public boolean isExpired(long nowMs) {
        return expiresAtMs > 0L && nowMs >= expiresAtMs;
    }

    /*
     * Returns whether this code has reached its global max usage limit.
     */
    public boolean isExhausted() {
        return maxUses > 0 && usedCount >= maxUses;
    }
}
