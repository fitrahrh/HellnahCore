package com.harukiyu.hellnahcore.economy;

import com.google.common.collect.Iterables;
import com.google.common.io.ByteArrayDataInput;
import com.google.common.io.ByteArrayDataOutput;
import com.google.common.io.ByteStreams;
import com.harukiyu.hellnahcore.HellnahCore;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.messaging.PluginMessageListener;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Types;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

/*
 * External MySQL bridge connecting HellnahCore directly to an existing PlayerPoints database
 * without altering table schemas, synchronized across BungeeCord/Velocity proxies and periodic polls.
 */
public final class PlayerPointsBridge implements Listener, PluginMessageListener {

    private static final String CHANNEL_BUNGEECORD = "BungeeCord";
    private static final String SUBCHANNEL_REFRESH = "playerpoints:refresh";

    private final HellnahCore plugin;
    private final ExecutorService executor;
    private final Map<UUID, Integer> cachedPoints = new ConcurrentHashMap<>();

    private @Nullable HikariDataSource dataSource;
    private @Nullable ScheduledTask refreshTask;
    private boolean enabled = false;
    private boolean connected = false;
    private boolean messagingRegistered = false;
    private boolean bungeeSync = true;
    private boolean logTransactions = false;
    private int refreshIntervalSeconds = 10;
    private String linkedCurrencyId = "hn-saldo";
    private String tablePrefix = "playerpoints_";
    private String pointsTable = "playerpoints_points";
    private String uuidColumn = "uuid";

    /*
     * Initializes the dedicated PlayerPoints bridge executor and opens the external MySQL pool if enabled.
     */
    public PlayerPointsBridge(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
        this.executor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "HellnahCore-PPBridge");
            t.setDaemon(true);
            return t;
        });
        reload();
    }

    /*
     * Reloads playerpoints.yml, reconnects the dedicated MySQL pool safely, and restarts sync tasks.
     */
    public synchronized void reload() {
        stopPoolAndTasks();
        plugin.getConfigManager().ensureResource("playerpoints.yml");
        File file = new File(plugin.getDataFolder(), "playerpoints.yml");
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);

        this.enabled = yaml.getBoolean("enabled", false);
        this.linkedCurrencyId = Objects.requireNonNullElse(yaml.getString("currency-id"), "hn-saldo")
                .trim().toLowerCase(Locale.ROOT);
        this.bungeeSync = yaml.getBoolean("sync.bungeecord-refresh", true);
        this.logTransactions = yaml.getBoolean("sync.log-transactions", false);
        this.refreshIntervalSeconds = Math.max(5, yaml.getInt("sync.refresh-interval-seconds", 10));

        String rawPrefix = Objects.requireNonNullElse(yaml.getString("mysql.table-prefix"), "playerpoints_").trim();
        this.tablePrefix = rawPrefix.matches("^[a-zA-Z0-9_]+$") ? rawPrefix : "playerpoints_";

        boolean legacy = yaml.getBoolean("legacy-database-mode", false);
        String legacyTable = Objects.requireNonNullElse(yaml.getString("legacy-table-name"), "playerpoints").trim();
        if (!legacyTable.matches("^[a-zA-Z0-9_]+$")) {
            legacyTable = "playerpoints";
        }
        this.pointsTable = legacy ? legacyTable : (this.tablePrefix + "points");
        this.uuidColumn = legacy ? "playername" : "uuid";

        if (!enabled) {
            this.connected = false;
            return;
        }

        try {
            HikariConfig hc = new HikariConfig();
            hc.setPoolName("HellnahCore-PlayerPoints-Pool");
            String host = Objects.requireNonNullElse(yaml.getString("mysql.host"), "localhost");
            int port = yaml.getInt("mysql.port", 3306);
            String db = Objects.requireNonNullElse(yaml.getString("mysql.database"), "playerpoints");
            boolean useSsl = yaml.getBoolean("mysql.use-ssl", false);
            hc.setJdbcUrl("jdbc:mysql://" + host + ":" + port + "/" + db
                    + "?useSSL=" + useSsl + "&allowPublicKeyRetrieval=true&useUnicode=true&characterEncoding=utf8");
            hc.setUsername(Objects.requireNonNullElse(yaml.getString("mysql.username"), "root"));
            hc.setPassword(Objects.requireNonNullElse(yaml.getString("mysql.password"), ""));
            hc.setDriverClassName("com.mysql.cj.jdbc.Driver");
            hc.setMaximumPoolSize(Math.max(1, yaml.getInt("mysql.pool.maximum-pool-size", 6)));
            hc.setMinimumIdle(Math.max(0, yaml.getInt("mysql.pool.minimum-idle", 1)));
            hc.setMaxLifetime(yaml.getLong("mysql.pool.max-lifetime-ms", 1_800_000L));
            hc.setConnectionTimeout(yaml.getLong("mysql.pool.connection-timeout-ms", 5_000L));
            hc.setIdleTimeout(yaml.getLong("mysql.pool.idle-timeout-ms", 600_000L));

            HikariDataSource ds = new HikariDataSource(hc);
            try (Connection conn = ds.getConnection();
                 PreparedStatement ps = conn.prepareStatement("SELECT " + uuidColumn + " FROM " + pointsTable + " LIMIT 1")) {
                ps.executeQuery().close();
            }
            this.dataSource = ds;
            this.connected = true;
            plugin.getLogger().log(Level.INFO,
                    "Connected PlayerPoints MySQL bridge to table {0} for cross-server HN-Saldo sync.", pointsTable);
        } catch (Throwable ex) {
            this.connected = false;
            plugin.getLogger().log(Level.WARNING,
                    "Failed to connect PlayerPoints MySQL bridge ({0}). Using local fallback until fixed.", ex.getMessage());
            stopPoolAndTasks();
            return;
        }

        if (bungeeSync && !messagingRegistered) {
            try {
                Bukkit.getMessenger().registerOutgoingPluginChannel(plugin, CHANNEL_BUNGEECORD);
                Bukkit.getMessenger().registerIncomingPluginChannel(plugin, CHANNEL_BUNGEECORD, this);
                messagingRegistered = true;
            } catch (Throwable ignored) {
            }
        }

        refreshAllOnlineAsync();
        long periodTicks = refreshIntervalSeconds * 20L;
        this.refreshTask = Bukkit.getGlobalRegionScheduler().runAtFixedRate(plugin, task -> refreshAllOnlineAsync(), periodTicks, periodTicks);
    }

    /*
     * Returns true when the external PlayerPoints bridge is enabled and actively connected to MySQL.
     */
    public boolean isActive() {
        return enabled && connected && dataSource != null && !dataSource.isClosed();
    }

    /*
     * Returns the configured HellnahCore currency ID bound to PlayerPoints (default: hn-saldo).
     */
    public @NotNull String getLinkedCurrencyId() {
        return linkedCurrencyId;
    }

    /*
     * Checks whether a given currency identifier maps to this PlayerPoints bridge.
     */
    public boolean matchesCurrency(@Nullable String currencyId) {
        if (currencyId == null || currencyId.isBlank()) {
            return false;
        }
        String norm = currencyId.trim().toLowerCase(Locale.ROOT);
        return norm.equals(linkedCurrencyId) || norm.equals("hn-saldo") || norm.equals("hnsaldo") || norm.equals("hn_saldo");
    }

    /*
     * Returns the cached integer point balance for a player UUID.
     */
    public int getCachedPoints(@NotNull UUID uuid) {
        return cachedPoints.getOrDefault(uuid, 0);
    }

    /*
     * Returns comma-formatted point balance matching PlayerPoints' %playerpoints_points_formatted%.
     */
    public @NotNull String getFormattedPoints(@NotNull UUID uuid) {
        return formatPoints(getCachedPoints(uuid));
    }

    /*
     * Returns shorthand balance (e.g. 1.5k, 2.3M) matching PlayerPoints' %playerpoints_points_shorthand%.
     */
    public @NotNull String getShorthandPoints(@NotNull UUID uuid) {
        return formatShorthand(getCachedPoints(uuid));
    }

    /*
     * Immediately fetches fresh MySQL balance upon player join.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(@NotNull PlayerJoinEvent event) {
        if (isActive()) {
            refreshPlayerAsync(event.getPlayer().getUniqueId());
        }
    }

    /*
     * Cleans cached points for disconnected players if bridge is active.
     */
    @EventHandler
    public void onQuit(@NotNull PlayerQuitEvent event) {
        cachedPoints.remove(event.getPlayer().getUniqueId());
    }

    /*
     * Listens for cross-server playerpoints:refresh BungeeCord/Velocity forwarding messages.
     */
    @Override
    public void onPluginMessageReceived(@NotNull String channel, @NotNull Player attachedPlayer, byte @NotNull [] message) {
        if (!channel.equals(CHANNEL_BUNGEECORD) || !isActive()) {
            return;
        }
        try {
            ByteArrayDataInput input = ByteStreams.newDataInput(message);
            String subchannel = input.readUTF();
            if (SUBCHANNEL_REFRESH.equals(subchannel)) {
                short length = input.readShort();
                byte[] data = new byte[length];
                input.readFully(data);
                UUID uuid = UUID.fromString(new String(data, StandardCharsets.UTF_8));
                refreshPlayerAsync(uuid);
            }
        } catch (Throwable ignored) {
        }
    }

    /*
     * Refreshes one player's balance from the shared PlayerPoints MySQL table asynchronously.
     */
    public void refreshPlayerAsync(@NotNull UUID uuid) {
        HikariDataSource ds = this.dataSource;
        if (ds == null || ds.isClosed()) {
            return;
        }
        executor.execute(() -> {
            String query = "SELECT points FROM " + pointsTable + " WHERE " + uuidColumn + " = ?";
            try (Connection conn = ds.getConnection();
                 PreparedStatement ps = conn.prepareStatement(query)) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        cachedPoints.put(uuid, Math.max(0, rs.getInt(1)));
                    } else {
                        cachedPoints.put(uuid, 0);
                    }
                }
            } catch (Throwable ex) {
                plugin.getLogger().log(Level.FINE, "PlayerPoints MySQL read failed for {0}: {1}",
                        new Object[]{uuid, ex.getMessage()});
            }
        });
    }

    /*
     * Refreshes all online players' balances in a single batched SELECT query asynchronously.
     */
    public void refreshAllOnlineAsync() {
        HikariDataSource ds = this.dataSource;
        if (ds == null || ds.isClosed()) {
            return;
        }
        List<UUID> onlineIds = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            onlineIds.add(p.getUniqueId());
        }
        if (onlineIds.isEmpty()) {
            return;
        }
        executor.execute(() -> {
            StringBuilder placeholders = new StringBuilder();
            for (int i = 0; i < onlineIds.size(); i++) {
                if (i > 0) {
                    placeholders.append(',');
                }
                placeholders.append('?');
            }
            String sql = "SELECT " + uuidColumn + ", points FROM " + pointsTable + " WHERE " + uuidColumn + " IN (" + placeholders + ")";
            try (Connection conn = ds.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                for (int i = 0; i < onlineIds.size(); i++) {
                    ps.setString(i + 1, onlineIds.get(i).toString());
                }
                Map<UUID, Integer> found = new LinkedHashMap<>();
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        try {
                            found.put(UUID.fromString(rs.getString(1)), Math.max(0, rs.getInt(2)));
                        } catch (IllegalArgumentException ignored) {
                        }
                    }
                }
                for (UUID id : onlineIds) {
                    cachedPoints.put(id, found.getOrDefault(id, 0));
                }
            } catch (Throwable ex) {
                plugin.getLogger().log(Level.FINE, "PlayerPoints batch refresh failed: {0}", ex.getMessage());
            }
        });
    }

    /*
     * Atomically offsets a player's PlayerPoints balance in MySQL and notifies other servers via proxy.
     */
    public boolean offsetPoints(@NotNull UUID uuid, int delta, @NotNull String description) {
        HikariDataSource ds = this.dataSource;
        if (ds == null || ds.isClosed()) {
            return false;
        }
        int cur = getCachedPoints(uuid);
        if (delta < 0 && cur + delta < 0) {
            return false;
        }
        cachedPoints.put(uuid, Math.max(0, cur + delta));
        executor.execute(() -> {
            String sql = "INSERT INTO " + pointsTable + " (" + uuidColumn + ", points) VALUES (?, ?) "
                    + "ON DUPLICATE KEY UPDATE points = GREATEST(0, points + ?)";
            try (Connection conn = ds.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                ps.setInt(2, Math.max(0, delta));
                ps.setInt(3, delta);
                ps.executeUpdate();
                recordTransactionLog(conn, delta >= 0 ? "GIVE" : "TAKE", description, uuid, Math.abs(delta));
                readFreshSync(conn, uuid);
                sendBungeeRefresh(uuid);
            } catch (Throwable ex) {
                plugin.getLogger().log(Level.WARNING, "Failed updating PlayerPoints balance for {0}: {1}",
                        new Object[]{uuid, ex.getMessage()});
            }
        });
        return true;
    }

    /*
     * Sets a player's PlayerPoints balance directly in MySQL and broadcasts refresh across servers.
     */
    public void setPoints(@NotNull UUID uuid, int amount, @NotNull String description) {
        HikariDataSource ds = this.dataSource;
        if (ds == null || ds.isClosed()) {
            return;
        }
        int clamped = Math.max(0, amount);
        cachedPoints.put(uuid, clamped);
        executor.execute(() -> {
            String sql = "INSERT INTO " + pointsTable + " (" + uuidColumn + ", points) VALUES (?, ?) "
                    + "ON DUPLICATE KEY UPDATE points = ?";
            try (Connection conn = ds.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                ps.setInt(2, clamped);
                ps.setInt(3, clamped);
                ps.executeUpdate();
                recordTransactionLog(conn, "SET", description, uuid, clamped);
                readFreshSync(conn, uuid);
                sendBungeeRefresh(uuid);
            } catch (Throwable ex) {
                plugin.getLogger().log(Level.WARNING, "Failed setting PlayerPoints balance for {0}: {1}",
                        new Object[]{uuid, ex.getMessage()});
            }
        });
    }

    /*
     * Fetches the top PlayerPoints balances safely for HellnahCore leaderboards.
     */
    public @NotNull Map<String, Double> getLeaderboardSnapshot() {
        Map<String, Double> top = new LinkedHashMap<>();
        HikariDataSource ds = this.dataSource;
        if (ds == null || ds.isClosed()) {
            return top;
        }
        String sql = "SELECT " + uuidColumn + ", points FROM " + pointsTable + " ORDER BY points DESC LIMIT 50";
        try (Connection conn = ds.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                String rawUuid = rs.getString(1);
                int pts = Math.max(0, rs.getInt(2));
                String name = resolveUsername(conn, rawUuid);
                top.put(name, (double) pts);
            }
        } catch (Throwable ex) {
            plugin.getLogger().log(Level.FINE, "PlayerPoints leaderboard query failed: {0}", ex.getMessage());
        }
        return top;
    }

    /*
     * Formats integer points with standard locale grouping matching PlayerPoints.
     */
    public static @NotNull String formatPoints(int points) {
        return NumberFormat.getIntegerInstance(Locale.US).format(Math.max(0, points));
    }

    /*
     * Formats integer points into shorthand suffixes (e.g. 1.5k, 2.3M, 1B).
     */
    public static @NotNull String formatShorthand(int points) {
        long val = Math.max(0L, points);
        if (val >= 1_000_000_000L) {
            return String.format(Locale.US, "%.1fB", val / 1_000_000_000.0).replace(".0B", "B");
        }
        if (val >= 1_000_000L) {
            return String.format(Locale.US, "%.1fM", val / 1_000_000.0).replace(".0M", "M");
        }
        if (val >= 1_000L) {
            return String.format(Locale.US, "%.1fk", val / 1_000.0).replace(".0k", "k");
        }
        return String.valueOf(val);
    }

    /*
     * Closes the MySQL pool and stops scheduled sync tasks cleanly on shutdown.
     */
    public void shutdown() {
        stopPoolAndTasks();
        executor.shutdown();
        try {
            executor.awaitTermination(3, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    /*
     * Stops active sync loops, unregisters BungeeCord channels, and closes HikariDataSource.
     */
    private void stopPoolAndTasks() {
        if (refreshTask != null) {
            refreshTask.cancel();
            refreshTask = null;
        }
        if (messagingRegistered) {
            try {
                Bukkit.getMessenger().unregisterIncomingPluginChannel(plugin, CHANNEL_BUNGEECORD, this);
                Bukkit.getMessenger().unregisterOutgoingPluginChannel(plugin, CHANNEL_BUNGEECORD);
            } catch (Throwable ignored) {
            }
            messagingRegistered = false;
        }
        if (dataSource != null && !dataSource.isClosed()) {
            dataSource.close();
        }
        dataSource = null;
        connected = false;
    }

    /*
     * Reads back the authoritative MySQL balance after a write so local cache reflects concurrent edits.
     */
    private void readFreshSync(@NotNull Connection conn, @NotNull UUID uuid) {
        String sql = "SELECT points FROM " + pointsTable + " WHERE " + uuidColumn + " = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    cachedPoints.put(uuid, Math.max(0, rs.getInt(1)));
                }
            }
        } catch (Throwable ignored) {
        }
    }

    /*
     * Optionally writes a record into playerpoints_transaction_log when sync.log-transactions is true.
     */
    private void recordTransactionLog(@NotNull Connection conn,
                                      @NotNull String type,
                                      @NotNull String description,
                                      @NotNull UUID receiver,
                                      int amount) {
        if (!logTransactions) {
            return;
        }
        String sql = "INSERT INTO " + tablePrefix + "transaction_log (transaction_type, description, source, receiver, amount) VALUES (?, ?, ?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, type);
            ps.setString(2, description);
            ps.setNull(3, Types.VARCHAR);
            ps.setString(4, receiver.toString());
            ps.setInt(5, amount);
            ps.executeUpdate();
        } catch (Throwable ignored) {
        }
    }

    /*
     * Sends a BungeeCord/Velocity plugin message instructing sibling servers running PlayerPoints to refresh UUID cache.
     */
    private void sendBungeeRefresh(@NotNull UUID uuid) {
        if (!bungeeSync || !plugin.isEnabled()) {
            return;
        }
        Player attached = Iterables.getFirst(Bukkit.getOnlinePlayers(), null);
        if (attached == null) {
            return;
        }
        try {
            ByteArrayDataOutput out = ByteStreams.newDataOutput();
            out.writeUTF("Forward");
            out.writeUTF("ONLINE");
            out.writeUTF(SUBCHANNEL_REFRESH);
            byte[] bytes = uuid.toString().getBytes(StandardCharsets.UTF_8);
            out.writeShort(bytes.length);
            out.write(bytes);
            attached.sendPluginMessage(plugin, CHANNEL_BUNGEECORD, out.toByteArray());
        } catch (Throwable ignored) {
        }
    }

    /*
     * Resolves username from playerpoints_username_cache or Bukkit OfflinePlayer cache safely.
     */
    private @NotNull String resolveUsername(@NotNull Connection conn, @NotNull String rawUuid) {
        try (PreparedStatement ps = conn.prepareStatement("SELECT username FROM " + tablePrefix + "username_cache WHERE uuid = ?")) {
            ps.setString(1, rawUuid);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    String cached = rs.getString(1);
                    if (cached != null && !cached.isBlank()) {
                        return cached;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            OfflinePlayer op = Bukkit.getOfflinePlayer(UUID.fromString(rawUuid));
            if (op.getName() != null && !op.getName().isBlank()) {
                return op.getName();
            }
        } catch (IllegalArgumentException ignored) {
        }
        return rawUuid.length() >= 8 ? rawUuid.substring(0, 8) : rawUuid;
    }
}
