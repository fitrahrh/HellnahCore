package com.harukiyu.hellnahcore.warp;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/*
 * Immutable Server Warp model persisted in warps.yml.
 */
public record ServerWarp(
        @NotNull String id,
        @NotNull Material icon,
        @NotNull String buttonText,
        @NotNull String tooltip,
        @NotNull String worldName,
        double x,
        double y,
        double z,
        float yaw,
        float pitch
) {

    /*
     * Converts this warp into a live Bukkit Location if the target world is loaded.
     */
    public @Nullable Location toLocation() {
        World world = Bukkit.getWorld(worldName);
        return world == null ? null : new Location(world, x, y, z, yaw, pitch);
    }
}
