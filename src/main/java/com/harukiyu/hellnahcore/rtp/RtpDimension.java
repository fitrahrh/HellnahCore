package com.harukiyu.hellnahcore.rtp;

import org.bukkit.Material;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/*
 * Supported 3-world Random Teleport dimensions.
 * Overworld is open by default; Nether and The End are locked until unlocked by an admin.
 */
public enum RtpDimension {

    OVERWORLD("overworld", "Overworld", Material.GRASS_BLOCK, true),
    NETHER("nether", "The Nether", Material.NETHERRACK, false),
    THE_END("the_end", "The End", Material.END_STONE, false);

    private final String key;
    private final String displayName;
    private final Material icon;
    private final boolean defaultUnlocked;

    /*
     * Constructs an RTP dimension descriptor.
     */
    RtpDimension(@NotNull String key, @NotNull String displayName, @NotNull Material icon, boolean defaultUnlocked) {
        this.key = key;
        this.displayName = displayName;
        this.icon = icon;
        this.defaultUnlocked = defaultUnlocked;
    }

    /*
     * Returns the configuration key for this dimension inside rtp.yml.
     */
    public @NotNull String getKey() {
        return key;
    }

    /*
     * Returns the human-readable dimension title.
     */
    public @NotNull String getDisplayName() {
        return displayName;
    }

    /*
     * Returns the vanilla Material icon representing this dimension.
     */
    public @NotNull Material getIcon() {
        return icon;
    }

    /*
     * Returns whether this dimension is unlocked by default without admin unlock.
     */
    public boolean isDefaultUnlocked() {
        return defaultUnlocked;
    }

    /*
     * Parses an RtpDimension from user input (e.g. overworld, nether, end, the_end).
     */
    public static @Nullable RtpDimension parse(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String k = raw.trim().toLowerCase(Locale.ROOT);
        return switch (k) {
            case "overworld", "world", "normal" -> OVERWORLD;
            case "nether", "world_nether" -> NETHER;
            case "end", "the_end", "world_the_end" -> THE_END;
            default -> null;
        };
    }
}
