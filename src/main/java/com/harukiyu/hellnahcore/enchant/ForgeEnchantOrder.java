package com.harukiyu.hellnahcore.enchant;

import org.jetbrains.annotations.NotNull;

import java.util.Locale;
import java.util.UUID;

/*
 * Immutable Blacksmith forge queue order stored in hn_blacksmith_queue.
 * The success/failure roll is locked at submission time to prevent relog or restart rerolls.
 */
public record ForgeEnchantOrder(
        @NotNull String id,
        @NotNull UUID playerUuid,
        @NotNull String enchantId,
        int enchantLevel,
        boolean charm,
        long startAtMs,
        long completeAtMs,
        boolean rollSuccess
) {

    /*
     * Returns true once real-world wall-clock time has reached completion.
     */
    public boolean isCompleted() {
        return System.currentTimeMillis() >= completeAtMs;
    }

    /*
     * Returns remaining forge wait duration in seconds (0 when ready).
     */
    public long getRemainingSeconds() {
        long diff = completeAtMs - System.currentTimeMillis();
        return diff <= 0L ? 0L : (diff + 999L) / 1000L;
    }

    /*
     * Formats the remaining countdown concisely (e.g. 3m 45s or 42s).
     */
    public @NotNull String getFormattedRemaining() {
        long secs = getRemainingSeconds();
        if (secs <= 0L) {
            return "Ready";
        }
        long mins = secs / 60L;
        long rem = secs % 60L;
        if (mins > 0L) {
            return String.format(Locale.ROOT, "%dm %02ds", mins, rem);
        }
        return rem + "s";
    }
}
