package com.harukiyu.hellnahcore.teleport;

import com.harukiyu.hellnahcore.HellnahCore;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;

/*
 * Persistent server spawn manager (/spawn, /setspawn) backed by spawn.yml
 * with configurable first-join and respawn hooks.
 */
public final class SpawnManager implements Listener {

    private final HellnahCore plugin;
    private final File file;
    private @Nullable Location spawn;

    /*
     * Initializes the spawn manager and loads spawn.yml.
     */
    public SpawnManager(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "spawn.yml");
        reload();
    }

    /*
     * Reloads spawn coordinates from spawn.yml.
     */
    public synchronized void reload() {
        plugin.getConfigManager().ensureResource("spawn.yml");
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        String worldName = yaml.getString("default.world", "");
        if (worldName != null && !worldName.isBlank()) {
            World world = Bukkit.getWorld(worldName);
            if (world != null) {
                this.spawn = new Location(
                        world,
                        yaml.getDouble("default.x"),
                        yaml.getDouble("default.y"),
                        yaml.getDouble("default.z"),
                        (float) yaml.getDouble("default.yaw", 0.0),
                        (float) yaml.getDouble("default.pitch", 0.0)
                );
                return;
            }
        }
        this.spawn = null;
    }

    /*
     * Saves a new server spawn location to spawn.yml.
     */
    public synchronized void setSpawn(@NotNull Location location) {
        this.spawn = location.clone();
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("default.world", location.getWorld() != null ? location.getWorld().getName() : "world");
        yaml.set("default.x", location.getX());
        yaml.set("default.y", location.getY());
        yaml.set("default.z", location.getZ());
        yaml.set("default.yaw", (double) location.getYaw());
        yaml.set("default.pitch", (double) location.getPitch());
        plugin.getConfigManager().saveYaml(yaml, file);
    }

    /*
     * Returns the configured spawn location or falls back to the primary world spawn.
     */
    public @NotNull Location getSpawn() {
        if (spawn != null && spawn.getWorld() != null) {
            return spawn.clone();
        }
        if (!Bukkit.getWorlds().isEmpty()) {
            return Bukkit.getWorlds().getFirst().getSpawnLocation();
        }
        return new Location(null, 0, 64, 0);
    }

    /*
     * Teleports brand-new players to spawn when configured.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (!player.hasPlayedBefore() && plugin.getConfig().getBoolean("spawn.teleport-on-first-join", true)) {
            Location dest = getSpawn();
            if (dest.getWorld() != null) {
                player.teleportAsync(dest);
            }
        }
    }

    /*
     * Routes death respawns to server spawn when enabled and player has no bed spawn.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onRespawn(PlayerRespawnEvent event) {
        if (!plugin.getConfig().getBoolean("spawn.teleport-on-respawn", false)) {
            return;
        }
        if (!event.isBedSpawn() && !event.isAnchorSpawn()) {
            Location dest = getSpawn();
            if (dest.getWorld() != null) {
                event.setRespawnLocation(dest);
            }
        }
    }
}
