package com.harukiyu.hellnahcore.afkzone;

import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Base64;

/*
 * Immutable AFK Zone reward entry supporting Money, Survival Level EXP,
 * Console commands (%player% / {player}), and serialized held ItemStacks.
 */
public record AfkZoneReward(
        @NotNull String displayName,
        double money,
        long levelExp,
        @Nullable String command,
        @Nullable String itemBase64
) {

    /*
     * Serializes a Bukkit ItemStack into a Base64 string for YAML persistence.
     */
    public static @NotNull String serializeItem(@NotNull ItemStack item) {
        return Base64.getEncoder().encodeToString(item.serializeAsBytes());
    }

    /*
     * Deserializes a stored Base64 ItemStack cleanly, or returns null if absent/invalid.
     */
    public @Nullable ItemStack deserializeItem() {
        if (itemBase64 == null || itemBase64.isBlank()) {
            return null;
        }
        try {
            byte[] bytes = Base64.getDecoder().decode(itemBase64);
            return ItemStack.deserializeBytes(bytes);
        } catch (Throwable ignored) {
            return null;
        }
    }
}
