package com.harukiyu.hellnahcore.shop;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/*
 * Immutable per-player personal shop sell boost persisted in hn_player_boosts.
 */
public record PlayerShopBoost(
        @NotNull String id,
        @NotNull UUID playerUuid,
        double multiplier,
        @NotNull Set<String> categories,
        long startedAt,
        long expiresAt
) {

    /*
     * Returns whether this personal boost is still active at the given epoch time.
     */
    public boolean isActive(long nowMs) {
        return expiresAt > nowMs && multiplier > 1.0;
    }

    /*
     * Returns remaining active duration in seconds at the given epoch time.
     */
    public long getRemainingSeconds(long nowMs) {
        return Math.max(0L, (expiresAt - nowMs) / 1000L);
    }

    /*
     * Returns whether this personal boost applies to the specified category ID.
     */
    public boolean appliesToCategory(@Nullable String categoryId) {
        if (categories.contains("all") || categoryId == null || categoryId.isBlank() || categoryId.equalsIgnoreCase("all")) {
            return true;
        }
        return categories.contains(categoryId.trim().toLowerCase(Locale.ROOT));
    }

    /*
     * Serializes category targets as a comma-separated string for SQL storage.
     */
    public @NotNull String serializeCategories() {
        return String.join(",", categories);
    }

    /*
     * Parses a comma-separated category string into a normalized set.
     */
    public static @NotNull Set<String> parseCategories(@Nullable String csv) {
        Set<String> set = new LinkedHashSet<>();
        if (csv != null && !csv.isBlank()) {
            Arrays.stream(csv.split(","))
                    .map(s -> s.trim().toLowerCase(Locale.ROOT))
                    .filter(s -> !s.isBlank())
                    .forEach(set::add);
        }
        if (set.isEmpty()) {
            set.add("all");
        }
        return set;
    }
}
