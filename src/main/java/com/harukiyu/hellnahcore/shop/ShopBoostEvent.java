package com.harukiyu.hellnahcore.shop;

import net.kyori.adventure.bossbar.BossBar;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/*
 * Represents a server-wide scheduled or instant shop sell boost event.
 */
public final class ShopBoostEvent {

    private final String id;
    private final String type;
    private boolean enabled;
    private double multiplier;
    private final @Nullable LocalTime startTime;
    private final @Nullable LocalTime endTime;
    private final Set<DayOfWeek> days;
    private final Set<String> categories;
    private final BossBar.Color bossBarColor;
    private final long instantExpiresAtMs;

    /*
     * Constructs a shop boost event definition.
     */
    public ShopBoostEvent(@NotNull String id,
                          @NotNull String type,
                          boolean enabled,
                          double multiplier,
                          @Nullable LocalTime startTime,
                          @Nullable LocalTime endTime,
                          @NotNull Set<DayOfWeek> days,
                          @NotNull Set<String> categories,
                          @NotNull BossBar.Color bossBarColor,
                          long instantExpiresAtMs) {
        this.id = id.toLowerCase(Locale.ROOT);
        this.type = type.toUpperCase(Locale.ROOT);
        this.enabled = enabled;
        this.multiplier = Math.max(1.0, multiplier);
        this.startTime = startTime;
        this.endTime = endTime;
        this.days = new LinkedHashSet<>(days);
        this.categories = new LinkedHashSet<>();
        for (String cat : categories) {
            this.categories.add(cat.trim().toLowerCase(Locale.ROOT));
        }
        if (this.categories.isEmpty()) {
            this.categories.add("all");
        }
        this.bossBarColor = bossBarColor;
        this.instantExpiresAtMs = instantExpiresAtMs;
    }

    /*
     * Returns the unique lowercase event identifier.
     */
    public @NotNull String getId() {
        return id;
    }

    /*
     * Returns the event type (INSTANT or SCHEDULED).
     */
    public @NotNull String getType() {
        return type;
    }

    /*
     * Returns whether this event is currently enabled.
     */
    public boolean isEnabled() {
        return enabled;
    }

    /*
     * Sets whether this event is enabled.
     */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /*
     * Returns the configured sell multiplier.
     */
    public double getMultiplier() {
        return multiplier;
    }

    /*
     * Updates the configured sell multiplier.
     */
    public void setMultiplier(double multiplier) {
        this.multiplier = Math.max(1.0, multiplier);
    }

    /*
     * Returns the scheduled daily start time, if any.
     */
    public @Nullable LocalTime getStartTime() {
        return startTime;
    }

    /*
     * Returns the scheduled daily end time, if any.
     */
    public @Nullable LocalTime getEndTime() {
        return endTime;
    }

    /*
     * Returns the active days of week for scheduled events.
     */
    public @NotNull Set<DayOfWeek> getDays() {
        return days;
    }

    /*
     * Returns the lowercase category IDs affected by this boost.
     */
    public @NotNull Set<String> getCategories() {
        return categories;
    }

    /*
     * Returns the BossBar color used while this boost is active.
     */
    public @NotNull BossBar.Color getBossBarColor() {
        return bossBarColor;
    }

    /*
     * Returns the expiration epoch timestamp in milliseconds for instant events.
     */
    public long getInstantExpiresAtMs() {
        return instantExpiresAtMs;
    }

    /*
     * Evaluates whether this boost applies to the specified shop category ID.
     */
    public boolean appliesToCategory(@Nullable String categoryId) {
        if (categories.contains("all") || categoryId == null || categoryId.isBlank() || categoryId.equalsIgnoreCase("all")) {
            return true;
        }
        return categories.contains(categoryId.trim().toLowerCase(Locale.ROOT));
    }

    /*
     * Evaluates whether this event is active at the given zoned timestamp.
     */
    public boolean isActiveAt(@NotNull ZonedDateTime now) {
        if (!enabled) {
            return false;
        }
        if ("INSTANT".equalsIgnoreCase(type)) {
            return instantExpiresAtMs > now.toInstant().toEpochMilli();
        }
        if (startTime == null || endTime == null) {
            return false;
        }
        if (!days.isEmpty() && !days.contains(now.getDayOfWeek())) {
            return false;
        }
        LocalTime current = now.toLocalTime();
        if (endTime.isAfter(startTime)) {
            return !current.isBefore(startTime) && current.isBefore(endTime);
        }
        return !current.isBefore(startTime) || current.isBefore(endTime);
    }

    /*
     * Computes remaining active duration in seconds at the given zoned timestamp.
     */
    public long getRemainingSeconds(@NotNull ZonedDateTime now) {
        if (!isActiveAt(now)) {
            return 0L;
        }
        if ("INSTANT".equalsIgnoreCase(type)) {
            return Math.max(0L, (instantExpiresAtMs - now.toInstant().toEpochMilli()) / 1000L);
        }
        if (endTime == null) {
            return 0L;
        }
        ZonedDateTime endDateTime = now.with(endTime);
        if (!endDateTime.isAfter(now)) {
            endDateTime = endDateTime.plusDays(1);
        }
        return Math.max(0L, Duration.between(now, endDateTime).getSeconds());
    }
}
