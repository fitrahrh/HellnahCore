package com.harukiyu.hellnahcore.home;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/*
 * Survival personal home record storing coordinates, icon material, and creation time.
 */
public final class Home {

    private final String name;
    private final String worldName;
    private final double x;
    private final double y;
    private final double z;
    private final float yaw;
    private final float pitch;
    private final long createdAt;
    private String icon;

    /*
     * Constructs a Home instance from stored fields.
     */
    public Home(@NotNull String name,
                @NotNull String worldName,
                double x,
                double y,
                double z,
                float yaw,
                float pitch,
                long createdAt,
                @Nullable String icon) {
        this.name = name;
        this.worldName = worldName;
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.pitch = pitch;
        this.createdAt = createdAt;
        this.icon = (icon == null || icon.isBlank()) ? "RED_BED" : icon;
    }

    /*
     * Creates a Home from a live Bukkit Location and icon name.
     */
    public static @NotNull Home fromLocation(@NotNull String name, @NotNull Location loc, @Nullable String icon) {
        String world = loc.getWorld() != null ? loc.getWorld().getName() : "world";
        return new Home(name, world, loc.getX(), loc.getY(), loc.getZ(),
                loc.getYaw(), loc.getPitch(), System.currentTimeMillis(), icon);
    }

    /*
     * Returns the display name of this home.
     */
    public @NotNull String getName() {
        return name;
    }

    /*
     * Returns the world name of this home.
     */
    public @NotNull String getWorldName() {
        return worldName;
    }

    /*
     * Returns the X coordinate.
     */
    public double getX() {
        return x;
    }

    /*
     * Returns the Y coordinate.
     */
    public double getY() {
        return y;
    }

    /*
     * Returns the Z coordinate.
     */
    public double getZ() {
        return z;
    }

    /*
     * Returns the yaw rotation.
     */
    public float getYaw() {
        return yaw;
    }

    /*
     * Returns the pitch rotation.
     */
    public float getPitch() {
        return pitch;
    }

    /*
     * Returns the creation timestamp in epoch milliseconds.
     */
    public long getCreatedAt() {
        return createdAt;
    }

    /*
     * Returns the configured Material icon name.
     */
    public @NotNull String getIcon() {
        return icon;
    }

    /*
     * Updates the icon material name.
     */
    public void setIcon(@NotNull String icon) {
        this.icon = icon;
    }

    /*
     * Resolves the Bukkit Material for this home icon, defaulting to RED_BED.
     */
    public @NotNull Material getIconMaterial() {
        Material mat = Material.matchMaterial(icon);
        return (mat == null || mat.isAir()) ? Material.RED_BED : mat;
    }

    /*
     * Converts this home into a Bukkit Location if the world is currently loaded.
     */
    public @Nullable Location toLocation() {
        World w = Bukkit.getWorld(worldName);
        return w == null ? null : new Location(w, x, y, z, yaw, pitch);
    }

    /*
     * Formats integer block coordinates cleanly for tooltips and Bedrock body lines.
     */
    public @NotNull String getFormattedCoordinates() {
        return (int) Math.floor(x) + ", " + (int) Math.floor(y) + ", " + (int) Math.floor(z);
    }
}
