package com.harukiyu.hellnahcore.ranked;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

/*
 * Gladiator-style Ranked Arena model supporting center, shrinking playzone diameters,
 * Y height bounds, primary + multiple extra spawns, spectator spawn, and arena flags.
 */
public final class RankedArena {

    /*
     * World-name-backed coordinate point that survives restarts even if custom worlds load late.
     */
    public record ArenaPoint(
            @NotNull String worldName,
            double x,
            double y,
            double z,
            float yaw,
            float pitch
    ) {
        /*
         * Lazily resolves this saved point to a live Bukkit Location.
         */
        public @Nullable Location toLocation() {
            World world = Bukkit.getWorld(worldName);
            return world != null ? new Location(world, x, y, z, yaw, pitch) : null;
        }

        /*
         * Converts a live Bukkit Location into a persistent ArenaPoint.
         */
        public static @Nullable ArenaPoint fromLocation(@Nullable Location loc) {
            if (loc == null || loc.getWorld() == null) {
                return null;
            }
            return new ArenaPoint(loc.getWorld().getName(), loc.getX(), loc.getY(), loc.getZ(), loc.getYaw(), loc.getPitch());
        }
    }

    private final String id;
    private @Nullable String worldName;
    private double centerX;
    private double centerY;
    private double centerZ;
    private double initialDiameter = 120.0;
    private double minDiameter = 18.0;
    private double minY = -64.0;
    private double maxY = 320.0;

    private boolean allowGrief = false;
    private boolean allowCrystalPvp = false;
    private boolean autoSpreadSpawn = false;
    private boolean dropKitOnDeath = false;

    private @Nullable ArenaPoint mainSpawn;
    private final List<ArenaPoint> extraSpawns = new ArrayList<>();
    private @Nullable ArenaPoint spectatorSpawn;

    /*
     * Constructs a RankedArena with the given unique lowercase ID.
     */
    public RankedArena(@NotNull String id) {
        this.id = id.trim().toLowerCase(Locale.ROOT);
    }

    /*
     * Returns the arena identifier.
     */
    public @NotNull String getId() {
        return id;
    }

    /*
     * Returns the target world name for this arena.
     */
    public @Nullable String getWorldName() {
        return worldName;
    }

    /*
     * Sets the target world name.
     */
    public void setWorldName(@Nullable String worldName) {
        this.worldName = worldName;
    }

    /*
     * Sets the playzone center coordinate from a Bukkit Location.
     */
    public void setCenter(@NotNull Location loc) {
        if (loc.getWorld() != null) {
            this.worldName = loc.getWorld().getName();
        }
        this.centerX = loc.getX();
        this.centerY = loc.getY();
        this.centerZ = loc.getZ();
    }

    /*
     * Sets raw playzone center coordinates.
     */
    public void setCenterCoords(@NotNull String worldName, double x, double y, double z) {
        this.worldName = worldName;
        this.centerX = x;
        this.centerY = y;
        this.centerZ = z;
    }

    /*
     * Returns center X coordinate.
     */
    public double getCenterX() {
        return centerX;
    }

    /*
     * Returns center Y coordinate.
     */
    public double getCenterY() {
        return centerY;
    }

    /*
     * Returns center Z coordinate.
     */
    public double getCenterZ() {
        return centerZ;
    }

    /*
     * Returns initial playzone diameter in blocks.
     */
    public double getInitialDiameter() {
        return initialDiameter;
    }

    /*
     * Returns minimum shrinking playzone diameter in blocks.
     */
    public double getMinDiameter() {
        return minDiameter;
    }

    /*
     * Configures initial and minimum diameters with safe bounds.
     */
    public void setDiameters(double init, double min) {
        this.initialDiameter = Math.max(20.0, init);
        this.minDiameter = Math.max(8.0, Math.min(this.initialDiameter, min));
    }

    /*
     * Returns minimum allowed Y level inside the arena.
     */
    public double getMinY() {
        return minY;
    }

    /*
     * Returns maximum allowed Y level inside the arena.
     */
    public double getMaxY() {
        return maxY;
    }

    /*
     * Sets allowed vertical bounds inside the arena.
     */
    public void setHeightBounds(double minY, double maxY) {
        this.minY = Math.min(minY, maxY);
        this.maxY = Math.max(minY, maxY);
    }

    /*
     * Returns whether block breaking/placing is permitted during fighting.
     */
    public boolean isAllowGrief() {
        return allowGrief;
    }

    /*
     * Sets whether block breaking/placing is permitted during fighting.
     */
    public void setAllowGrief(boolean allowGrief) {
        this.allowGrief = allowGrief;
    }

    /*
     * Returns whether End Crystal / TNT / Respawn Anchor PvP is enabled.
     */
    public boolean isAllowCrystalPvp() {
        return allowCrystalPvp;
    }

    /*
     * Sets whether Crystal PvP is enabled.
     */
    public void setAllowCrystalPvp(boolean allowCrystalPvp) {
        this.allowCrystalPvp = allowCrystalPvp;
    }

    /*
     * Returns whether players automatically spread around the arena center on fight start.
     */
    public boolean isAutoSpreadSpawn() {
        return autoSpreadSpawn;
    }

    /*
     * Sets whether players automatically spread around the arena center.
     */
    public void setAutoSpreadSpawn(boolean autoSpreadSpawn) {
        this.autoSpreadSpawn = autoSpreadSpawn;
    }

    /*
     * Returns whether defeated players drop their kit items in the arena.
     */
    public boolean isDropKitOnDeath() {
        return dropKitOnDeath;
    }

    /*
     * Sets whether defeated players drop their kit items in the arena.
     */
    public void setDropKitOnDeath(boolean dropKitOnDeath) {
        this.dropKitOnDeath = dropKitOnDeath;
    }

    /*
     * Returns the saved main spawn point.
     */
    public @Nullable ArenaPoint getMainSpawnPoint() {
        return mainSpawn;
    }

    /*
     * Sets the main spawn point from an ArenaPoint.
     */
    public void setMainSpawnPoint(@Nullable ArenaPoint point) {
        this.mainSpawn = point;
        if (point != null && (worldName == null || worldName.isBlank())) {
            this.worldName = point.worldName();
        }
    }

    /*
     * Sets the main spawn point from a live Location.
     */
    public void setMainSpawn(@Nullable Location loc) {
        setMainSpawnPoint(ArenaPoint.fromLocation(loc));
    }

    /*
     * Resolves the main spawn point to a live Location.
     */
    public @Nullable Location getMainSpawn() {
        return mainSpawn != null ? mainSpawn.toLocation() : null;
    }

    /*
     * Returns all configured extra spawn points.
     */
    public @NotNull List<ArenaPoint> getExtraSpawnPoints() {
        return Collections.unmodifiableList(extraSpawns);
    }

    /*
     * Adds an extra spawn point from an ArenaPoint.
     */
    public void addExtraSpawnPoint(@NotNull ArenaPoint point) {
        extraSpawns.add(point);
    }

    /*
     * Adds an extra spawn point from a live Location.
     */
    public void addExtraSpawn(@NotNull Location loc) {
        ArenaPoint pt = ArenaPoint.fromLocation(loc);
        if (pt != null) {
            extraSpawns.add(pt);
        }
    }

    /*
     * Clears all extra spawn points.
     */
    public void clearExtraSpawns() {
        extraSpawns.clear();
    }

    /*
     * Returns the spectator spawn point.
     */
    public @Nullable ArenaPoint getSpectatorSpawnPoint() {
        return spectatorSpawn;
    }

    /*
     * Sets the spectator spawn point from an ArenaPoint.
     */
    public void setSpectatorSpawnPoint(@Nullable ArenaPoint point) {
        this.spectatorSpawn = point;
    }

    /*
     * Sets the spectator spawn point from a live Location.
     */
    public void setSpectatorSpawn(@Nullable Location loc) {
        this.spectatorSpawn = ArenaPoint.fromLocation(loc);
    }

    /*
     * Resolves the spectator spawn to a live Location, falling back to main spawn.
     */
    public @Nullable Location getSpectatorSpawn() {
        Location spec = spectatorSpawn != null ? spectatorSpawn.toLocation() : null;
        return spec != null ? spec : getMainSpawn();
    }

    /*
     * Returns true when minimum arena configuration (world, spawn or auto-spread, bounds) is ready.
     */
    public boolean isConfigured() {
        return worldName != null && !worldName.isBlank()
                && (mainSpawn != null || autoSpreadSpawn)
                && initialDiameter >= 20.0
                && maxY > minY;
    }

    /*
     * Checks whether a location lies within the arena's outer world and initial diameter bounds.
     */
    public boolean isWithinOuterBounds(@Nullable Location loc) {
        if (loc == null || loc.getWorld() == null || worldName == null) {
            return false;
        }
        if (!loc.getWorld().getName().equalsIgnoreCase(worldName)) {
            return false;
        }
        double half = initialDiameter / 2.0 + 4.0;
        return Math.abs(loc.getX() - centerX) <= half
                && Math.abs(loc.getZ() - centerZ) <= half
                && loc.getY() >= minY - 4.0
                && loc.getY() <= maxY + 4.0;
    }

    /*
     * Checks whether a location lies outside the current shrinking playzone diameter.
     */
    public boolean isOutsidePlayzone(@Nullable Location loc, double currentDiameter) {
        if (loc == null || loc.getWorld() == null || worldName == null) {
            return true;
        }
        if (!loc.getWorld().getName().equalsIgnoreCase(worldName)) {
            return true;
        }
        double half = currentDiameter / 2.0;
        return Math.abs(loc.getX() - centerX) > half || Math.abs(loc.getZ() - centerZ) > half;
    }

    /*
     * Picks a combat spawn location for a participant (extra spawns, auto-spread ring, or main spawn).
     */
    public @Nullable Location pickCombatSpawn(int index) {
        if (!extraSpawns.isEmpty()) {
            Location loc = extraSpawns.get(Math.floorMod(index, extraSpawns.size())).toLocation();
            if (loc != null) {
                return loc;
            }
        }
        if (autoSpreadSpawn && worldName != null) {
            World world = Bukkit.getWorld(worldName);
            if (world != null) {
                double radius = Math.max(8.0, (initialDiameter / 2.0) * 0.72);
                double angle = ThreadLocalRandom.current().nextDouble(0.0, Math.PI * 2.0);
                int sx = (int) Math.round(centerX + Math.cos(angle) * radius);
                int sz = (int) Math.round(centerZ + Math.sin(angle) * radius);
                Block top = world.getHighestBlockAt(sx, sz);
                double sy = Math.max(minY + 1.0, Math.min(maxY - 2.0, top.getY() + 1.0));
                return new Location(world, sx + 0.5, sy, sz + 0.5);
            }
        }
        return getMainSpawn();
    }
}
