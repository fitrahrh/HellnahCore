package com.harukiyu.hellnahcore.portal;

import org.bukkit.Location;
import org.bukkit.World;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/*
 * Immutable 3D block-aligned cuboid region used by Custom Portals.
 */
public record PortalCuboid(
        @NotNull String worldName,
        int minX,
        int minY,
        int minZ,
        int maxX,
        int maxY,
        int maxZ
) {

    /*
     * Constructs a normalized cuboid from two corner locations in the same world.
     */
    public static @NotNull PortalCuboid fromLocations(@NotNull Location pos1, @NotNull Location pos2) {
        World w = pos1.getWorld();
        String wName = w != null ? w.getName() : "world";
        return new PortalCuboid(
                wName,
                Math.min(pos1.getBlockX(), pos2.getBlockX()),
                Math.min(pos1.getBlockY(), pos2.getBlockY()),
                Math.min(pos1.getBlockZ(), pos2.getBlockZ()),
                Math.max(pos1.getBlockX(), pos2.getBlockX()),
                Math.max(pos1.getBlockY(), pos2.getBlockY()),
                Math.max(pos1.getBlockZ(), pos2.getBlockZ())
        );
    }

    /*
     * Returns total block volume of this cuboid.
     */
    public long volume() {
        return (long) (maxX - minX + 1) * (long) (maxY - minY + 1) * (long) (maxZ - minZ + 1);
    }

    /*
     * Checks whether a Location falls inside this cuboid's block bounds.
     */
    public boolean contains(@Nullable Location loc) {
        if (loc == null || loc.getWorld() == null) {
            return false;
        }
        if (!loc.getWorld().getName().equalsIgnoreCase(worldName)) {
            return false;
        }
        int x = loc.getBlockX();
        int y = loc.getBlockY();
        int z = loc.getBlockZ();
        return x >= minX && x <= maxX
                && y >= minY && y <= maxY
                && z >= minZ && z <= maxZ;
    }

    /*
     * Returns all packed chunk keys intersecting this cuboid for fast O(1) lookup.
     */
    public @NotNull List<Long> getChunkKeys() {
        List<Long> keys = new ArrayList<>();
        int minCx = minX >> 4;
        int maxCx = maxX >> 4;
        int minCz = minZ >> 4;
        int maxCz = maxZ >> 4;
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                keys.add(packChunkKey(cx, cz));
            }
        }
        return keys;
    }

    /*
     * Packs chunk X and Z coordinates into a single long key.
     */
    public static long packChunkKey(int cx, int cz) {
        return (((long) cx) << 32) ^ (cz & 0xFFFFFFFFL);
    }
}
