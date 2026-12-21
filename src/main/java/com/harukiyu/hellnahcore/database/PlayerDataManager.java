package com.harukiyu.hellnahcore.database;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.hook.BedrockFormHook;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/*
 * Thread-safe per-player data cache backed asynchronously by DatabaseManager.
 */
public final class PlayerDataManager implements Listener {

    private final HellnahCore plugin;
    private final DatabaseManager db;
    private final Map<UUID, PlayerData> cache = new ConcurrentHashMap<>();
    private final Map<String, UUID> nameToUuid = new ConcurrentHashMap<>();
    private final Map<UUID, Boolean> firstTimeJoiner = new ConcurrentHashMap<>();

    /*
     * Initializes the player data manager and loads existing rows asynchronously.
     */
    public PlayerDataManager(@NotNull HellnahCore plugin, @NotNull DatabaseManager db) {
        this.plugin = plugin;
        this.db = db;
        loadAllAsync();
    }

    /*
     * Loads all stored player records into memory cache on startup.
     */
    public void loadAllAsync() {
        db.executeAsync(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("SELECT * FROM " + db.getPrefix() + "players");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    PlayerData data = readRow(rs);
                    cache.put(data.getPlayerUuid(), data);
                    nameToUuid.put(data.getUsername().toLowerCase(), data.getPlayerUuid());
                }
            }
        });
    }

    /*
     * Preloads a player record off the main thread during login handshake.
     */
    @EventHandler(priority = EventPriority.NORMAL)
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        if (event.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) {
            return;
        }
        UUID uuid = event.getUniqueId();
        String name = event.getName();
        boolean existed = cache.containsKey(uuid);
        if (!existed) {
            db.executeSync(conn -> {
                try (PreparedStatement ps = conn.prepareStatement("SELECT * FROM " + db.getPrefix() + "players WHERE player_uuid = ?")) {
                    ps.setString(1, uuid.toString());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            PlayerData loaded = readRow(rs);
                            loaded.setUsername(name);
                            cache.put(uuid, loaded);
                            nameToUuid.put(name.toLowerCase(), uuid);
                        }
                    }
                }
            });
        }
        if (!cache.containsKey(uuid)) {
            PlayerData created = createDefaultData(uuid, name);
            cache.put(uuid, created);
            nameToUuid.put(name.toLowerCase(), uuid);
            firstTimeJoiner.put(uuid, true);
            saveAsync(created);
        } else {
            PlayerData existing = cache.get(uuid);
            existing.setUsername(name);
            nameToUuid.put(name.toLowerCase(), uuid);
            firstTimeJoiner.put(uuid, false);
        }
    }

    /*
     * Updates join timestamp and optionally prompts first-join language selection.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        PlayerData data = getData(player);
        data.setUsername(player.getName());
        data.setLastSeen(System.currentTimeMillis());
        Location loc = player.getLocation();
        if (loc.getWorld() != null) {
            data.setLastLocation(loc.getWorld().getName(), loc.getX(), loc.getY(), loc.getZ());
        }
        saveAsync(data);

        boolean firstJoin = Boolean.TRUE.equals(firstTimeJoiner.remove(player.getUniqueId()));
        if (firstJoin && plugin.getConfig().getBoolean("language.prompt-on-first-join", true)) {
            long delay = Math.max(10L, plugin.getConfig().getLong("language.first-join-delay-ticks", 20L));
            player.getScheduler().runDelayed(plugin, task -> {
                if (player.isOnline()) {
                    plugin.getLanguageDialogMenu().open(player);
                }
            }, null, delay);
        }
    }

    /*
     * Persists player state and last location on disconnect.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        PlayerData data = getData(player);
        data.setLastSeen(System.currentTimeMillis());
        Location loc = player.getLocation();
        if (loc.getWorld() != null) {
            data.setLastLocation(loc.getWorld().getName(), loc.getX(), loc.getY(), loc.getZ());
        }
        saveAsync(data);
        BedrockFormHook.clearCache(player.getUniqueId());
    }

    /*
     * Returns the cached PlayerData for an online player, creating defaults if missing.
     */
    public @NotNull PlayerData getData(@NotNull Player player) {
        PlayerData data = cache.computeIfAbsent(player.getUniqueId(), id -> createDefaultData(id, player.getName()));
        data.setUsername(player.getName());
        nameToUuid.put(player.getName().toLowerCase(), player.getUniqueId());
        return data;
    }

    /*
     * Alias returning or creating the cached PlayerData for an online player.
     */
    public @NotNull PlayerData getOrCreate(@NotNull Player player) {
        return getData(player);
    }

    /*
     * Non-creating lookup returning cached PlayerData for a UUID, or null if not cached.
     */
    public @Nullable PlayerData get(@NotNull UUID uuid) {
        return cache.get(uuid);
    }

    /*
     * Returns the cached PlayerData for any UUID, creating defaults if missing.
     */
    public @NotNull PlayerData getData(@NotNull UUID uuid) {
        return cache.computeIfAbsent(uuid, id -> {
            String name = Bukkit.getOfflinePlayer(id).getName();
            return createDefaultData(id, name != null ? name : id.toString().substring(0, 8));
        });
    }

    /*
     * Returns an unmodifiable snapshot of all currently cached player data records.
     */
    public @NotNull java.util.Collection<PlayerData> getAllCached() {
        return java.util.Collections.unmodifiableCollection(cache.values());
    }

    /*
     * Looks up a player UUID by last known username (case-insensitive).
     */
    public @Nullable UUID findUuidByName(@NotNull String name) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) {
            return online.getUniqueId();
        }
        return nameToUuid.get(name.toLowerCase());
    }

    /*
     * Asynchronously upserts a player's data record into the database.
     */
    public void saveAsync(@NotNull PlayerData data) {
        db.executeAsync(conn -> upsert(conn, data));
    }

    /*
     * Flushes all cached records synchronously during plugin shutdown.
     */
    public void saveAllSync() {
        db.executeSync(conn -> {
            for (PlayerData data : cache.values()) {
                upsert(conn, data);
            }
        });
    }

    /*
     * Builds a fresh PlayerData initialized with configured defaults.
     */
    private @NotNull PlayerData createDefaultData(@NotNull UUID uuid, @NotNull String name) {
        PlayerData data = new PlayerData(uuid, name);
        data.setScoreboardEnabled(true);
        data.setPvpEnabled(plugin.getConfig().getBoolean("combat.default-pvp-enabled", true));
        return data;
    }

    /*
     * Reads a ResultSet row into a PlayerData instance.
     */
    private @NotNull PlayerData readRow(@NotNull ResultSet rs) throws java.sql.SQLException {
        UUID uuid = UUID.fromString(rs.getString("player_uuid"));
        PlayerData data = new PlayerData(uuid, rs.getString("username"));
        data.setLanguageCode(rs.getString("language_code"));
        data.setScoreboardEnabled(rs.getBoolean("scoreboard_enabled"));
        data.setTpaEnabled(rs.getBoolean("tpa_enabled"));
        data.setMsgEnabled(rs.getBoolean("msg_enabled"));
        data.setWorthEnabled(rs.getBoolean("worth_enabled"));
        data.setBoostBossBarEnabled(rs.getBoolean("boost_bossbar_enabled"));
        data.setPvpEnabled(rs.getBoolean("pvp_enabled"));
        data.setSocialSpy(rs.getBoolean("social_spy"));
        data.setExtraHomes(rs.getInt("extra_homes"));
        data.setFlyTimeSeconds(rs.getLong("fly_time_seconds"));
        data.setFlyUnlimited(rs.getBoolean("fly_unlimited"));
        data.loadFlyAllowedWorlds(rs.getString("fly_allowed_worlds"));
        data.setDismissedUpdateId(rs.getString("dismissed_update_id"));
        data.setLastSeen(rs.getLong("last_seen"));
        data.setLastLocation(
                rs.getString("last_world"),
                rs.getDouble("last_x"),
                rs.getDouble("last_y"),
                rs.getDouble("last_z")
        );
        data.loadScoreboardHiddenColumns(rs.getString("sb_hidden_columns"));
        data.setPublicChatEnabled(rs.getBoolean("public_chat_enabled"));
        data.setJoinLeaveEnabled(rs.getBoolean("join_leave_enabled"));
        data.setServerSoundsEnabled(rs.getBoolean("server_sounds_enabled"));
        data.setPayAlertsEnabled(rs.getBoolean("pay_alerts_enabled"));
        data.setAutoAcceptTpa(rs.getBoolean("auto_accept_tpa"));
        data.setAllowPayments(rs.getBoolean("allow_payments"));
        data.setAntiDrop(rs.getBoolean("anti_drop"));
        data.setAntiPickup(rs.getBoolean("anti_pickup"));
        data.setPvpProtectGuild(rs.getBoolean("pvp_protect_guild"));
        data.setPlayerLevel(rs.getInt("player_level"));
        data.setPlayerLevelExp(rs.getLong("player_level_exp"));
        data.loadVisitedBiomes(rs.getString("visited_biomes"));
        data.setGuildParticlesEnabled(rs.getBoolean("guild_particles_enabled"));
        data.setSelectedDisplayPrefix(rs.getString("selected_display_prefix"));
        data.setMentionsEnabled(rs.getBoolean("mentions_enabled"));
        return data;
    }

    /*
     * Performs a cross-dialect SQLite/MySQL upsert for hn_players.
     */
    private void upsert(@NotNull java.sql.Connection conn, @NotNull PlayerData d) throws java.sql.SQLException {
        String sql = db.isMysql()
                ? """
                INSERT INTO %splayers (
                    player_uuid, username, language_code, scoreboard_enabled, tpa_enabled, msg_enabled,
                    worth_enabled, boost_bossbar_enabled, pvp_enabled, social_spy, extra_homes,
                    fly_time_seconds, fly_unlimited, fly_allowed_worlds, dismissed_update_id,
                    last_seen, last_world, last_x, last_y, last_z,
                    sb_hidden_columns, public_chat_enabled, join_leave_enabled, server_sounds_enabled,
                    pay_alerts_enabled, auto_accept_tpa, allow_payments, anti_drop, anti_pickup, pvp_protect_guild,
                    player_level, player_level_exp, visited_biomes, guild_particles_enabled, selected_display_prefix, mentions_enabled
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE
                    username=VALUES(username), language_code=VALUES(language_code),
                    scoreboard_enabled=VALUES(scoreboard_enabled), tpa_enabled=VALUES(tpa_enabled),
                    msg_enabled=VALUES(msg_enabled), worth_enabled=VALUES(worth_enabled),
                    boost_bossbar_enabled=VALUES(boost_bossbar_enabled), pvp_enabled=VALUES(pvp_enabled),
                    social_spy=VALUES(social_spy), extra_homes=VALUES(extra_homes),
                    fly_time_seconds=VALUES(fly_time_seconds), fly_unlimited=VALUES(fly_unlimited),
                    fly_allowed_worlds=VALUES(fly_allowed_worlds), dismissed_update_id=VALUES(dismissed_update_id),
                    last_seen=VALUES(last_seen), last_world=VALUES(last_world),
                    last_x=VALUES(last_x), last_y=VALUES(last_y), last_z=VALUES(last_z),
                    sb_hidden_columns=VALUES(sb_hidden_columns), public_chat_enabled=VALUES(public_chat_enabled),
                    join_leave_enabled=VALUES(join_leave_enabled), server_sounds_enabled=VALUES(server_sounds_enabled),
                    pay_alerts_enabled=VALUES(pay_alerts_enabled), auto_accept_tpa=VALUES(auto_accept_tpa),
                    allow_payments=VALUES(allow_payments), anti_drop=VALUES(anti_drop),
                    anti_pickup=VALUES(anti_pickup), pvp_protect_guild=VALUES(pvp_protect_guild),
                    player_level=VALUES(player_level), player_level_exp=VALUES(player_level_exp),
                    visited_biomes=VALUES(visited_biomes), guild_particles_enabled=VALUES(guild_particles_enabled),
                    selected_display_prefix=VALUES(selected_display_prefix), mentions_enabled=VALUES(mentions_enabled)
                """.formatted(db.getPrefix())
                : """
                INSERT OR REPLACE INTO %splayers (
                    player_uuid, username, language_code, scoreboard_enabled, tpa_enabled, msg_enabled,
                    worth_enabled, boost_bossbar_enabled, pvp_enabled, social_spy, extra_homes,
                    fly_time_seconds, fly_unlimited, fly_allowed_worlds, dismissed_update_id,
                    last_seen, last_world, last_x, last_y, last_z,
                    sb_hidden_columns, public_chat_enabled, join_leave_enabled, server_sounds_enabled,
                    pay_alerts_enabled, auto_accept_tpa, allow_payments, anti_drop, anti_pickup, pvp_protect_guild,
                    player_level, player_level_exp, visited_biomes, guild_particles_enabled, selected_display_prefix, mentions_enabled
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """.formatted(db.getPrefix());

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, d.getPlayerUuid().toString());
            ps.setString(2, d.getUsername());
            ps.setString(3, d.getLanguageCode());
            ps.setBoolean(4, d.isScoreboardEnabled());
            ps.setBoolean(5, d.isTpaEnabled());
            ps.setBoolean(6, d.isMsgEnabled());
            ps.setBoolean(7, d.isWorthEnabled());
            ps.setBoolean(8, d.isBoostBossBarEnabled());
            ps.setBoolean(9, d.isPvpEnabled());
            ps.setBoolean(10, d.isSocialSpy());
            ps.setInt(11, d.getExtraHomes());
            ps.setLong(12, d.getFlyTimeSeconds());
            ps.setBoolean(13, d.isFlyUnlimited());
            ps.setString(14, d.serializeFlyAllowedWorlds());
            ps.setString(15, d.getDismissedUpdateId());
            ps.setLong(16, d.getLastSeen());
            ps.setString(17, d.getLastWorld());
            ps.setDouble(18, d.getLastX());
            ps.setDouble(19, d.getLastY());
            ps.setDouble(20, d.getLastZ());
            ps.setString(21, d.serializeScoreboardHiddenColumns());
            ps.setBoolean(22, d.isPublicChatEnabled());
            ps.setBoolean(23, d.isJoinLeaveEnabled());
            ps.setBoolean(24, d.isServerSoundsEnabled());
            ps.setBoolean(25, d.isPayAlertsEnabled());
            ps.setBoolean(26, d.isAutoAcceptTpa());
            ps.setBoolean(27, d.isAllowPayments());
            ps.setBoolean(28, d.isAntiDrop());
            ps.setBoolean(29, d.isAntiPickup());
            ps.setBoolean(30, d.isPvpProtectGuild());
            ps.setInt(31, d.getPlayerLevel());
            ps.setLong(32, d.getPlayerLevelExp());
            ps.setString(33, d.serializeVisitedBiomes());
            ps.setBoolean(34, d.isGuildParticlesEnabled());
            ps.setString(35, d.getSelectedDisplayPrefix());
            ps.setBoolean(36, d.isMentionsEnabled());
            ps.executeUpdate();
        }
    }
}
