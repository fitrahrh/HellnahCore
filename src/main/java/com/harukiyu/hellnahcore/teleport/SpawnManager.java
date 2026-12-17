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
import java.io.IOException;
import java.util.logging.Level;

/*
 * Persistent server spawn manager (/spawn, /setspawn) backed by spawn.yml.
 * Stores raw world name and coordinates so spawn persists reliably across restarts
 * even if the target world loads after HellnahCore during server startup.
 */
public final class SpawnManager implements Listener {

    private final HellnahCore plugin;
    private final File file;
    private @Nullable String worldName;
    private double x;
    private double y;
    private double z;
    private float yaw;
    private float pitch;
    private boolean configured;

    /*
     * Initializes the spawn manager and loads saved coordinates from spawn.yml.
     */
    public SpawnManager(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "spawn.yml");
        reload();
    }

    /*
     * Reloads raw spawn coordinates from spawn.yml without requiring the world to be loaded yet.
     */
    public synchronized void reload() {
        plugin.getConfigManager().ensureResource("spawn.yml");
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        String savedWorld = yaml.getString("default.world", "");
        if (savedWorld != null && !savedWorld.isBlank()) {
            this.worldName = savedWorld.trim();
            this.x = yaml.getDouble("default.x", 0.0);
            this.y = yaml.getDouble("default.y", 64.0);
            this.z = yaml.getDouble("default.z", 0.0);
            this.yaw = (float) yaml.getDouble("default.yaw", 0.0);
            this.pitch = (float) yaml.getDouble("default.pitch", 0.0);
            this.configured = true;
            return;
        }
        this.worldName = null;
        this.configured = false;
    }

    /*
     * Saves a new server spawn location immediately and synchronously to spawn.yml.
     */
    public synchronized void setSpawn(@NotNull Location location) {
        String targetWorld = location.getWorld() != null ? location.getWorld().getName() : "world";
        this.worldName = targetWorld;
        this.x = location.getX();
        this.y = location.getY();
        this.z = location.getZ();
        this.yaw = location.getYaw();
        this.pitch = location.getPitch();
        this.configured = true;

        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("default.world", targetWorld);
        yaml.set("default.x", x);
        yaml.set("default.y", y);
        yaml.set("default.z", z);
        yaml.set("default.yaw", (double) yaw);
        yaml.set("default.pitch", (double) pitch);
        try {
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            yaml.save(file);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.SEVERE, "Failed to persist spawn.yml", ex);
        }
    }

    /*
     * Lazily resolves the configured spawn world and returns the spawn location,
     * falling back to the primary world spawn only if unset or world is unavailable.
     */
    public synchronized @NotNull Location getSpawn() {
        if (configured && worldName != null) {
            World resolved = Bukkit.getWorld(worldName);
            if (resolved != null) {
                return new Location(resolved, x, y, z, yaw, pitch);
            }
        }
        if (!Bukkit.getWorlds().isEmpty()) {
            return Bukkit.getWorlds().getFirst().getSpawnLocation();
        }
        return new Location(null, 0, 64, 0);
    }

    /*
     * Teleports brand-new players to server spawn on first join when configured.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onJoin(@NotNull PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (!player.hasPlayedBefore() && plugin.getConfig().getBoolean("spawn.teleport-on-first-join", true)) {
            Location dest = getSpawn();
            if (dest.getWorld() != null) {
                player.teleportAsync(dest);
            }
        }
    }

    /*
     * Routes death respawns to server spawn when enabled and player has no bed or anchor spawn.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onRespawn(@NotNull PlayerRespawnEvent event) {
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
