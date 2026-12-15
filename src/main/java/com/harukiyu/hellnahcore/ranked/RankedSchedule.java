package com.harukiyu.hellnahcore.ranked;

import org.jetbrains.annotations.NotNull;

/*
 * Scheduled automated daily Ranked match entry loaded from ranked.yml.
 */
public record RankedSchedule(
        @NotNull String id,
        @NotNull RankedMode mode,
        @NotNull String timeHHmm,
        @NotNull String arenaId,
        @NotNull RankedKitMode kitMode,
        int maxPerGuild
) {
}
