package com.harukiyu.hellnahcore.warp;

import com.harukiyu.hellnahcore.HellnahCore;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/*
 * Manages server warps persisted in warps.yml and created via /hellnah createwarp.
 */
public final class WarpManager {

    private final HellnahCore plugin;
    private final File file;
    private final Map<String, ServerWarp> warps = new LinkedHashMap<>();

    /*
     * Creates the WarpManager and loads warps.yml from disk.
     */
    public WarpManager(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "warps.yml");
        reload();
    }

    /*
     * Reloads all server warps from warps.yml.
     */
    public synchronized void reload() {
        plugin.getConfigManager().ensureResource("warps.yml");
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        warps.clear();
        ConfigurationSection sec = yaml.getConfigurationSection("warps");
        if (sec == null) {
            return;
        }
        for (String key : sec.getKeys(false)) {
            ConfigurationSection sub = sec.getConfigurationSection(key);
            if (sub == null) {
                continue;
            }
            String id = key.trim().toLowerCase(Locale.ROOT);
            String iconName = sub.getString("icon", "COMPASS");
            Material icon = iconName != null ? Material.matchMaterial(iconName) : null;
            if (icon == null || icon.isAir()) {
                icon = Material.COMPASS;
            }
            String buttonText = sub.getString("button-text", id);
            String tooltip = sub.getString("tooltip", "");
            String world = sub.getString("world", "world");
            ServerWarp warp = new ServerWarp(
                    id, icon, buttonText, tooltip, world,
                    sub.getDouble("x"), sub.getDouble("y"), sub.getDouble("z"),
                    (float) sub.getDouble("yaw", 0.0), (float) sub.getDouble("pitch", 0.0)
            );
            warps.put(id, warp);
        }
    }

    /*
     * Persists all registered server warps into warps.yml.
     */
    public synchronized void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        for (ServerWarp warp : warps.values()) {
            String path = "warps." + warp.id();
            yaml.set(path + ".icon", warp.icon().name());
            yaml.set(path + ".button-text", warp.buttonText());
            yaml.set(path + ".tooltip", warp.tooltip());
            yaml.set(path + ".world", warp.worldName());
            yaml.set(path + ".x", warp.x());
            yaml.set(path + ".y", warp.y());
            yaml.set(path + ".z", warp.z());
            yaml.set(path + ".yaw", (double) warp.yaw());
            yaml.set(path + ".pitch", (double) warp.pitch());
        }
        plugin.getConfigManager().saveYaml(yaml, file);
    }

    /*
     * Creates or overwrites a server warp at the given location and saves warps.yml.
     */
    public synchronized @NotNull ServerWarp createWarp(@NotNull String rawId,
                                                       @NotNull Material icon,
                                                       @NotNull String buttonText,
                                                       @NotNull String tooltip,
                                                       @NotNull Location loc) {
        String id = rawId.trim().toLowerCase(Locale.ROOT);
        String world = loc.getWorld() != null ? loc.getWorld().getName() : "world";
        ServerWarp warp = new ServerWarp(
                id, icon, buttonText, tooltip, world,
                loc.getX(), loc.getY(), loc.getZ(), loc.getYaw(), loc.getPitch()
        );
        warps.put(id, warp);
        save();
        return warp;
    }

    /*
     * Deletes a server warp by ID and updates warps.yml.
     */
    public synchronized boolean deleteWarp(@NotNull String rawId) {
        ServerWarp removed = warps.remove(rawId.trim().toLowerCase(Locale.ROOT));
        if (removed == null) {
            return false;
        }
        save();
        return true;
    }

    /*
     * Retrieves a server warp by ID if registered.
     */
    public @Nullable ServerWarp getWarp(@NotNull String rawId) {
        return warps.get(rawId.trim().toLowerCase(Locale.ROOT));
    }

    /*
     * Returns all configured server warps.
     */
    public @NotNull Collection<ServerWarp> getWarps() {
        return warps.values();
    }

    /*
     * Teleports a player to a named server warp with warmup safety.
     */
    public boolean teleportToWarp(@NotNull Player player, @NotNull String rawId) {
        ServerWarp warp = getWarp(rawId);
        Location dest = warp != null ? warp.toLocation() : null;
        if (dest == null) {
            plugin.getMessageService().sendKey(player, "warp.not_found",
                    Placeholder.unparsed("warp", rawId));
            return false;
        }
        plugin.getTeleportManager().teleportWithWarmup(player, dest,
                plugin.getTeleportManager().getWarpWarmupSeconds());
        return true;
    }
}
