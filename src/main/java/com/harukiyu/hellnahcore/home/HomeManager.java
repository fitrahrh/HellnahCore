package com.harukiyu.hellnahcore.home;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.database.DatabaseManager;
import com.harukiyu.hellnahcore.database.PlayerData;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/*
 * Pure Survival personal Home manager backed asynchronously by hn_homes
 * with rank quotas from config.yml and dynamic extra slots via /homelimit.
 */
public final class HomeManager {

    private static final Pattern VALID_NAME = Pattern.compile("^[a-zA-Z0-9_]{1,16}$");

    /*
     * Result status codes for /sethome operations.
     */
    public enum SetResult {
        SUCCESS,
        LIMIT_REACHED,
        INVALID_NAME
    }

    /*
     * Result status codes for home rename operations.
     */
    public enum RenameResult {
        SUCCESS,
        INVALID_NAME,
        ALREADY_EXISTS,
        SAME_NAME
    }

    private final HellnahCore plugin;
    private final DatabaseManager db;
    private final Map<UUID, Map<String, Home>> homes = new ConcurrentHashMap<>();

    /*
     * Creates the HomeManager and loads all stored homes asynchronously.
     */
    public HomeManager(@NotNull HellnahCore plugin, @NotNull DatabaseManager db) {
        this.plugin = plugin;
        this.db = db;
        loadAllAsync();
    }

    /*
     * Loads all rows from hn_homes into the thread-safe cache.
     */
    public void loadAllAsync() {
        db.executeAsync(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("SELECT * FROM " + db.getPrefix() + "homes");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    UUID uuid = UUID.fromString(rs.getString("player_uuid"));
                    String name = rs.getString("home_name");
                    Home home = new Home(
                            name,
                            rs.getString("world_name"),
                            rs.getDouble("x"),
                            rs.getDouble("y"),
                            rs.getDouble("z"),
                            rs.getFloat("yaw"),
                            rs.getFloat("pitch"),
                            rs.getLong("created_at"),
                            rs.getString("icon")
                    );
                    homes.computeIfAbsent(uuid, k -> new ConcurrentHashMap<>())
                            .put(name.toLowerCase(Locale.ROOT), home);
                }
            }
        });
    }

    /*
     * Resolves a player's base home quota from config.yml using their highest LuckPerms group.
     */
    public int getBaseQuota(@NotNull UUID uuid) {
        String groupName = plugin.getPermissionService().resolveGroupName(uuid);
        int defaultQuota = plugin.getConfig().getInt("homes.rank-quotas.default", 2);
        return Math.max(1, plugin.getConfig().getInt("homes.rank-quotas." + groupName, defaultQuota));
    }

    /*
     * Returns the total allowed home slots (Base Quota + Dynamic Extra Homes).
     */
    public int getMaxHomes(@NotNull UUID uuid) {
        PlayerData data = plugin.getPlayerDataManager().getData(uuid);
        return Math.max(1, getBaseQuota(uuid) + data.getExtraHomes());
    }

    /*
     * Returns all homes owned by a player ordered by creation time.
     */
    public @NotNull Collection<Home> getHomes(@NotNull UUID uuid) {
        Map<String, Home> map = homes.get(uuid);
        if (map == null || map.isEmpty()) {
            return List.of();
        }
        return map.values().stream()
                .sorted(Comparator.comparingLong(Home::getCreatedAt))
                .toList();
    }

    /*
     * Looks up a player's home by case-insensitive name.
     */
    public @Nullable Home getHome(@NotNull UUID uuid, @NotNull String name) {
        Map<String, Home> map = homes.get(uuid);
        return map == null ? null : map.get(name.toLowerCase(Locale.ROOT));
    }

    /*
     * Creates or updates a personal survival home at the player's current location.
     */
    public @NotNull SetResult setHome(@NotNull Player player, @NotNull String rawName) {
        String name = rawName.trim();
        if (!VALID_NAME.matcher(name).matches()) {
            return SetResult.INVALID_NAME;
        }
        UUID uuid = player.getUniqueId();
        Map<String, Home> map = homes.computeIfAbsent(uuid, k -> new ConcurrentHashMap<>());
        String key = name.toLowerCase(Locale.ROOT);
        boolean updating = map.containsKey(key);
        if (!updating && map.size() >= getMaxHomes(uuid)) {
            return SetResult.LIMIT_REACHED;
        }
        String existingIcon = updating ? map.get(key).getIcon() : "RED_BED";
        Home home = Home.fromLocation(name, player.getLocation(), existingIcon);
        map.put(key, home);
        saveHomeAsync(uuid, home);
        return SetResult.SUCCESS;
    }

    /*
     * Deletes a player's home from cache and database asynchronously.
     */
    public boolean deleteHome(@NotNull Player player, @NotNull String name) {
        Map<String, Home> map = homes.get(player.getUniqueId());
        if (map == null) {
            return false;
        }
        String key = name.toLowerCase(Locale.ROOT);
        Home removed = map.remove(key);
        if (removed == null) {
            return false;
        }
        db.executeAsync(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "DELETE FROM " + db.getPrefix() + "homes WHERE player_uuid = ? AND LOWER(home_name) = ?")) {
                ps.setString(1, player.getUniqueId().toString());
                ps.setString(2, key);
                ps.executeUpdate();
            }
        });
        return true;
    }

    /*
     * Changes the display icon material of an existing home.
     */
    public void setIcon(@NotNull Player player, @NotNull Home home, @NotNull String iconName) {
        home.setIcon(iconName);
        saveHomeAsync(player.getUniqueId(), home);
    }

    /*
     * Renames an existing home cleanly in cache and database.
     */
    public @NotNull RenameResult renameHome(@NotNull Player player, @NotNull Home home, @NotNull String newName) {
        String clean = newName.trim();
        if (!VALID_NAME.matcher(clean).matches()) {
            return RenameResult.INVALID_NAME;
        }
        if (home.getName().equalsIgnoreCase(clean)) {
            return RenameResult.SAME_NAME;
        }
        if (getHome(player.getUniqueId(), clean) != null) {
            return RenameResult.ALREADY_EXISTS;
        }
        deleteHome(player, home.getName());
        Home renamed = new Home(clean, home.getWorldName(), home.getX(), home.getY(), home.getZ(),
                home.getYaw(), home.getPitch(), home.getCreatedAt(), home.getIcon());
        homes.computeIfAbsent(player.getUniqueId(), k -> new ConcurrentHashMap<>())
                .put(clean.toLowerCase(Locale.ROOT), renamed);
        saveHomeAsync(player.getUniqueId(), renamed);
        return RenameResult.SUCCESS;
    }

    /*
     * Teleports a player to a named home using TeleportManager warmup safety.
     */
    public boolean teleportToHome(@NotNull Player player, @NotNull String name) {
        Home home = getHome(player.getUniqueId(), name);
        Location dest = home != null ? home.toLocation() : null;
        if (dest == null) {
            plugin.getMessageService().sendKey(player, "home.not_found",
                    Placeholder.unparsed("home", name));
            return false;
        }
        plugin.getTeleportManager().teleportWithWarmup(player, dest);
        return true;
    }

    /*
     * Persists a single home row asynchronously into hn_homes.
     */
    private void saveHomeAsync(@NotNull UUID uuid, @NotNull Home home) {
        db.executeAsync(conn -> {
            String sql = db.isMysql()
                    ? "INSERT INTO " + db.getPrefix() + "homes (player_uuid, home_name, world_name, x, y, z, yaw, pitch, icon, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE world_name=VALUES(world_name), x=VALUES(x), y=VALUES(y), z=VALUES(z), yaw=VALUES(yaw), pitch=VALUES(pitch), icon=VALUES(icon)"
                    : "INSERT OR REPLACE INTO " + db.getPrefix() + "homes (player_uuid, home_name, world_name, x, y, z, yaw, pitch, icon, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                ps.setString(2, home.getName());
                ps.setString(3, home.getWorldName());
                ps.setDouble(4, home.getX());
                ps.setDouble(5, home.getY());
                ps.setDouble(6, home.getZ());
                ps.setFloat(7, home.getYaw());
                ps.setFloat(8, home.getPitch());
                ps.setString(9, home.getIcon());
                ps.setLong(10, home.getCreatedAt());
                ps.executeUpdate();
            }
        });
    }
}
