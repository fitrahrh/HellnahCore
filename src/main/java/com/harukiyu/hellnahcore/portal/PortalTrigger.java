package com.harukiyu.hellnahcore.portal;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.Waterlogged;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/*
 * Supported trigger block types for HellnahCore Custom Portals.
 */
public enum PortalTrigger {
    ANY,
    AIR,
    WATER,
    LAVA,
    GLASS_PANE,
    NETHER_PORTAL,
    END_PORTAL,
    END_GATEWAY;

    /*
     * Returns whether the given block satisfies this portal trigger condition.
     */
    public boolean matches(@Nullable Block block) {
        if (this == ANY) {
            return true;
        }
        if (block == null) {
            return false;
        }
        Material type = block.getType();
        return switch (this) {
            case ANY -> true;
            case AIR -> type == Material.AIR || type == Material.CAVE_AIR || type == Material.VOID_AIR;
            case WATER -> type == Material.WATER || (block.getBlockData() instanceof Waterlogged wl && wl.isWaterlogged());
            case LAVA -> type == Material.LAVA;
            case GLASS_PANE -> type == Material.GLASS_PANE || type.name().endsWith("_STAINED_GLASS_PANE");
            case NETHER_PORTAL -> type == Material.NETHER_PORTAL;
            case END_PORTAL -> type == Material.END_PORTAL;
            case END_GATEWAY -> type == Material.END_GATEWAY;
        };
    }

    /*
     * Returns whether this trigger uses a protected fluid block (water or lava).
     */
    public boolean isFluid() {
        return this == WATER || this == LAVA;
    }

    /*
     * Returns the Material placed when filling a portal region with this trigger, or null for ANY.
     */
    public @Nullable Material placementMaterial() {
        return switch (this) {
            case ANY -> null;
            case AIR -> Material.AIR;
            case WATER -> Material.WATER;
            case LAVA -> Material.LAVA;
            case GLASS_PANE -> Material.GLASS_PANE;
            case NETHER_PORTAL -> Material.NETHER_PORTAL;
            case END_PORTAL -> Material.END_PORTAL;
            case END_GATEWAY -> Material.END_GATEWAY;
        };
    }

    /*
     * Parses a PortalTrigger from user input case-insensitively.
     */
    public static @NotNull Optional<PortalTrigger> fromInput(@Nullable String input) {
        if (input == null || input.isBlank()) {
            return Optional.empty();
        }
        String normalized = input.trim().toUpperCase(Locale.ROOT).replace('-', '_');
        return Arrays.stream(values()).filter(v -> v.name().equals(normalized)).findFirst();
    }

    /*
     * Returns all valid PortalTrigger enum names for tab completion.
     */
    public static @NotNull List<String> names() {
        return Arrays.stream(values()).map(Enum::name).toList();
    }
}
