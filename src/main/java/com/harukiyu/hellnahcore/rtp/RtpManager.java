package com.harukiyu.hellnahcore.rtp;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.database.DatabaseManager;
import com.harukiyu.hellnahcore.util.TextUtil;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/*
 * 3-Dimension Random Teleport manager backed by rtp.yml and hn_player_rtp_unlocks.
 * Overworld is unlocked by default; Nether and The End remain locked until unlocked globally or per-player.
 */
public final class RtpManager {

    /*
     * Loaded per-dimension bounds and global unlock configuration.
     */
    private static final class DimensionSettings {
        private String worldName;
        private boolean globalUnlocked;
        private int minRadius;
        private int maxRadius;
    }

    private final HellnahCore plugin;
    private final DatabaseManager db;
    private final File file;
    private final Map<RtpDimension, DimensionSettings> settings = new EnumMap<>(RtpDimension.class);
    private final Map<UUID, Set<RtpDimension>> playerUnlocks = new ConcurrentHashMap<>();
    private final Map<UUID, Long> cooldowns = new ConcurrentHashMap<>();
    private boolean enabled = true;
    private int maxAttempts = 25;
    private long cooldownSeconds = 60L;

    /*
     * Initializes the RTP manager, loads rtp.yml, and loads per-player unlock rows asynchronously.
     */
    public RtpManager(@NotNull HellnahCore plugin, @NotNull DatabaseManager db) {
        this.plugin = plugin;
        this.db = db;
        this.file = new File(plugin.getDataFolder(), "rtp.yml");
        reload();
        loadUnlocksAsync();
    }

    /*
     * Reloads rtp.yml settings and global dimension unlock flags.
     */
    public synchronized void reload() {
        plugin.getConfigManager().ensureResource("rtp.yml");
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        this.enabled = yaml.getBoolean("enabled", true);
        this.maxAttempts = Math.max(5, yaml.getInt("max-attempts", 25));
        this.cooldownSeconds = Math.max(0L, yaml.getLong("cooldown-seconds", 60L));

        for (RtpDimension dim : RtpDimension.values()) {
            DimensionSettings ds = new DimensionSettings();
            String path = "dimensions." + dim.getKey();
            ds.worldName = yaml.getString(path + ".world", defaultWorldName(dim));
            ds.globalUnlocked = yaml.getBoolean(path + ".global-unlocked", dim.isDefaultUnlocked());
            ds.minRadius = Math.max(50, yaml.getInt(path + ".min-radius", 250));
            ds.maxRadius = Math.max(ds.minRadius + 100, yaml.getInt(path + ".max-radius", 3500));
            settings.put(dim, ds);
        }
    }

    /*
     * Loads per-player RTP dimension unlocks from hn_player_rtp_unlocks asynchronously.
     */
    private void loadUnlocksAsync() {
        db.executeAsync(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("SELECT * FROM " + db.getPrefix() + "player_rtp_unlocks");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    UUID uuid = UUID.fromString(rs.getString("player_uuid"));
                    RtpDimension dim = RtpDimension.parse(rs.getString("dimension"));
                    if (dim != null) {
                        playerUnlocks.computeIfAbsent(uuid, k -> ConcurrentHashMap.newKeySet()).add(dim);
                    }
                }
            }
        });
    }

    /*
     * Checks whether a player currently has RTP access to a dimension.
     */
    public boolean isUnlocked(@NotNull UUID uuid, @NotNull RtpDimension dimension) {
        if (dimension == RtpDimension.OVERWORLD) {
            return true;
        }
        Player online = Bukkit.getPlayer(uuid);
        if (online != null && plugin.getPermissionService().isAdminOrAbove(online)) {
            return true;
        }
        DimensionSettings ds = settings.get(dimension);
        if (ds != null && ds.globalUnlocked) {
            return true;
        }
        Set<RtpDimension> unlocked = playerUnlocks.get(uuid);
        return unlocked != null && unlocked.contains(dimension);
    }

    /*
     * Checks whether a dimension is globally unlocked in rtp.yml.
     */
    public boolean isGlobalUnlocked(@NotNull RtpDimension dimension) {
        if (dimension == RtpDimension.OVERWORLD) {
            return true;
        }
        DimensionSettings ds = settings.get(dimension);
        return ds != null && ds.globalUnlocked;
    }

    /*
     * Unlocks or locks a dimension globally in rtp.yml.
     */
    public synchronized void setGlobalUnlock(@NotNull RtpDimension dimension, boolean unlocked) {
        if (dimension == RtpDimension.OVERWORLD) {
            return;
        }
        DimensionSettings ds = settings.get(dimension);
        if (ds != null) {
            ds.globalUnlocked = unlocked;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        yaml.set("dimensions." + dimension.getKey() + ".global-unlocked", unlocked);
        plugin.getConfigManager().saveYaml(yaml, file);
    }

    /*
     * Grants or revokes per-player RTP unlock for a specific dimension asynchronously.
     */
    public void setPlayerUnlock(@NotNull UUID uuid, @NotNull RtpDimension dimension, boolean unlocked) {
        if (dimension == RtpDimension.OVERWORLD) {
            return;
        }
        if (unlocked) {
            playerUnlocks.computeIfAbsent(uuid, k -> ConcurrentHashMap.newKeySet()).add(dimension);
            long now = System.currentTimeMillis();
            db.executeAsync(conn -> {
                String sql = db.isMysql()
                        ? "INSERT INTO " + db.getPrefix() + "player_rtp_unlocks (player_uuid, dimension, unlocked_at) VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE unlocked_at=VALUES(unlocked_at)"
                        : "INSERT OR REPLACE INTO " + db.getPrefix() + "player_rtp_unlocks (player_uuid, dimension, unlocked_at) VALUES (?, ?, ?)";
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, uuid.toString());
                    ps.setString(2, dimension.getKey());
                    ps.setLong(3, now);
                    ps.executeUpdate();
                }
            });
        } else {
            Set<RtpDimension> set = playerUnlocks.get(uuid);
            if (set != null) {
                set.remove(dimension);
            }
            db.executeAsync(conn -> {
                try (PreparedStatement ps = conn.prepareStatement(
                        "DELETE FROM " + db.getPrefix() + "player_rtp_unlocks WHERE player_uuid = ? AND dimension = ?")) {
                    ps.setString(1, uuid.toString());
                    ps.setString(2, dimension.getKey());
                    ps.executeUpdate();
                }
            });
        }
    }

    /*
     * Starts an asynchronous safe-spot RTP search in the requested dimension.
     */
    public void startRtp(@NotNull Player player, @NotNull RtpDimension dimension) {
        if (!enabled) {
            return;
        }
        if (plugin.getCombatTagManager().blockIfTagged(player)) {
            return;
        }
        if (!isUnlocked(player.getUniqueId(), dimension)) {
            plugin.getMessageService().sendKey(player, "teleport.rtp_locked",
                    Placeholder.unparsed("dimension", dimension.getDisplayName()));
            return;
        }
        if (!plugin.getPermissionService().isHelperOrAbove(player) && cooldownSeconds > 0L) {
            long last = cooldowns.getOrDefault(player.getUniqueId(), 0L);
            long elapsed = (System.currentTimeMillis() - last) / 1000L;
            if (elapsed < cooldownSeconds) {
                plugin.getMessageService().sendKey(player, "general.cooldown_active",
                        Placeholder.unparsed("time", TextUtil.formatDuration(cooldownSeconds - elapsed)));
                return;
            }
        }

        DimensionSettings ds = settings.get(dimension);
        World world = ds != null ? Bukkit.getWorld(ds.worldName) : null;
        if (ds == null || world == null) {
            plugin.getMessageService().sendKey(player, "teleport.rtp_failed",
                    Placeholder.unparsed("dimension", dimension.getDisplayName()));
            return;
        }

        plugin.getMessageService().sendKey(player, "teleport.rtp_searching",
                Placeholder.unparsed("dimension", dimension.getDisplayName()));
        tryFindSafeSpot(player, world, dimension, ds, 0);
    }

    /*
     * Recursively probes candidate chunks asynchronously via world.getChunkAtAsync.
     */
    private void tryFindSafeSpot(@NotNull Player player,
                                 @NotNull World world,
                                 @NotNull RtpDimension dimension,
                                 @NotNull DimensionSettings ds,
                                 int attempt) {
        if (!player.isOnline()) {
            return;
        }
        if (attempt >= maxAttempts) {
            plugin.getMessageService().sendKey(player, "teleport.rtp_failed",
                    Placeholder.unparsed("dimension", dimension.getDisplayName()));
            return;
        }

        ThreadLocalRandom rng = ThreadLocalRandom.current();
        double angle = rng.nextDouble(0.0, Math.PI * 2.0);
        int dist = rng.nextInt(ds.minRadius, ds.maxRadius + 1);
        int x = (int) Math.round(Math.cos(angle) * dist);
        int z = (int) Math.round(Math.sin(angle) * dist);

        world.getChunkAtAsync(x >> 4, z >> 4).thenAccept(chunk -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            Location safe = locateSafeY(world, dimension, x, z);
            if (safe != null) {
                cooldowns.put(player.getUniqueId(), System.currentTimeMillis());
                player.teleportAsync(safe).thenAccept(ok -> {
                    if (Boolean.TRUE.equals(ok) && player.isOnline()) {
                        String coords = safe.getBlockX() + ", " + safe.getBlockY() + ", " + safe.getBlockZ();
                        plugin.getMessageService().sendKey(player, "teleport.rtp_success",
                                Placeholder.unparsed("dimension", dimension.getDisplayName()),
                                Placeholder.unparsed("coords", coords));
                    }
                });
            } else {
                tryFindSafeSpot(player, world, dimension, ds, attempt + 1);
            }
        }));
    }

    /*
     * Scans a safe Y coordinate according to dimension-specific terrain rules.
     */
    private @Nullable Location locateSafeY(@NotNull World world, @NotNull RtpDimension dim, int x, int z) {
        if (dim == RtpDimension.NETHER) {
            for (int y = 115; y >= 32; y--) {
                Block floor = world.getBlockAt(x, y, z);
                Block feet = world.getBlockAt(x, y + 1, z);
                Block head = world.getBlockAt(x, y + 2, z);
                if (isSafeFloor(floor.getType()) && feet.isPassable() && head.isPassable()
                        && !feet.isLiquid() && !head.isLiquid()) {
                    return new Location(world, x + 0.5, y + 1.0, z + 0.5);
                }
            }
            return null;
        }

        int topY = world.getHighestBlockYAt(x, z);
        if (topY <= world.getMinHeight() + 5) {
            return null;
        }
        Block floor = world.getBlockAt(x, topY, z);
        Block feet = world.getBlockAt(x, topY + 1, z);
        Block head = world.getBlockAt(x, topY + 2, z);
        if (isSafeFloor(floor.getType()) && feet.isPassable() && head.isPassable()
                && !feet.isLiquid() && !head.isLiquid()) {
            return new Location(world, x + 0.5, topY + 1.0, z + 0.5);
        }
        return null;
    }

    /*
     * Validates that a candidate floor block is solid and non-hazardous.
     */
    private static boolean isSafeFloor(@NotNull Material mat) {
        if (!mat.isSolid()) {
            return false;
        }
        return !EnumSet.of(
                Material.LAVA, Material.WATER, Material.MAGMA_BLOCK,
                Material.CACTUS, Material.FIRE, Material.SOUL_FIRE,
                Material.CAMPFIRE, Material.SOUL_CAMPFIRE, Material.POWDER_SNOW,
                Material.SWEET_BERRY_BUSH
        ).contains(mat);
    }

    /*
     * Returns the default Bukkit world name for a dimension.
     */
    private static @NotNull String defaultWorldName(@NotNull RtpDimension dim) {
        return switch (dim) {
            case OVERWORLD -> "world";
            case NETHER -> "world_nether";
            case THE_END -> "world_the_end";
        };
    }
}
