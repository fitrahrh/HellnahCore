package com.harukiyu.hellnahcore.afkzone;

import org.bukkit.Location;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/*
 * Represents a configured AFK Zone cuboid region with its own reward interval,
 * per-region IP account limit, optional permission, and 5-rarity reward tables.
 */
public final class AfkZoneRegion {

    private final String name;
    private final String worldName;
    private final int minX;
    private final int minY;
    private final int minZ;
    private final int maxX;
    private final int maxY;
    private final int maxZ;

    private boolean enabled;
    private int rewardIntervalSeconds;
    private int maxAccountsPerIp;
    private String requiredPermission;

    private final Map<AfkZoneRarity, Double> rarityWeights = new EnumMap<>(AfkZoneRarity.class);
    private final Map<AfkZoneRarity, List<AfkZoneReward>> rewardsByRarity = new EnumMap<>(AfkZoneRarity.class);

    /*
     * Constructs an AFK Zone region with initial interval and per-IP account limit.
     */
    public AfkZoneRegion(@NotNull String name,
                         @NotNull String worldName,
                         int minX,
                         int minY,
                         int minZ,
                         int maxX,
                         int maxY,
                         int maxZ,
                         int rewardIntervalSeconds,
                         int maxAccountsPerIp) {
        this.name = name;
        this.worldName = worldName;
        this.minX = Math.min(minX, maxX);
        this.minY = Math.min(minY, maxY);
        this.minZ = Math.min(minZ, maxZ);
        this.maxX = Math.max(minX, maxX);
        this.maxY = Math.max(minY, maxY);
        this.maxZ = Math.max(minZ, maxZ);
        this.enabled = true;
        this.rewardIntervalSeconds = Math.max(10, rewardIntervalSeconds);
        this.maxAccountsPerIp = maxAccountsPerIp;
        this.requiredPermission = "";
        for (AfkZoneRarity r : AfkZoneRarity.values()) {
            rarityWeights.put(r, r.getDefaultWeight());
            rewardsByRarity.put(r, new ArrayList<>());
        }
    }

    public @NotNull String getName() {
        return name;
    }

    public @NotNull String getWorldName() {
        return worldName;
    }

    public int getMinX() {
        return minX;
    }

    public int getMinY() {
        return minY;
    }

    public int getMinZ() {
        return minZ;
    }

    public int getMaxX() {
        return maxX;
    }

    public int getMaxY() {
        return maxY;
    }

    public int getMaxZ() {
        return maxZ;
    }

    public long volume() {
        return (long) (maxX - minX + 1) * (long) (maxY - minY + 1) * (long) (maxZ - minZ + 1);
    }

    /*
     * Returns whether a Location falls within this AFK Zone's cuboid boundaries.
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

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public int getRewardIntervalSeconds() {
        return rewardIntervalSeconds;
    }

    public void setRewardIntervalSeconds(int rewardIntervalSeconds) {
        this.rewardIntervalSeconds = Math.max(10, rewardIntervalSeconds);
    }

    public int getMaxAccountsPerIp() {
        return maxAccountsPerIp;
    }

    public void setMaxAccountsPerIp(int maxAccountsPerIp) {
        this.maxAccountsPerIp = maxAccountsPerIp;
    }

    public @NotNull String getRequiredPermission() {
        return requiredPermission;
    }

    public void setRequiredPermission(@Nullable String requiredPermission) {
        this.requiredPermission = requiredPermission == null ? "" : requiredPermission.trim();
    }

    public double getRarityWeight(@NotNull AfkZoneRarity rarity) {
        return rarityWeights.getOrDefault(rarity, rarity.getDefaultWeight());
    }

    public void setRarityWeight(@NotNull AfkZoneRarity rarity, double weight) {
        rarityWeights.put(rarity, Math.max(0.0, weight));
    }

    public @NotNull List<AfkZoneReward> getRewards(@NotNull AfkZoneRarity rarity) {
        return rewardsByRarity.computeIfAbsent(rarity, k -> new ArrayList<>());
    }
}
