package com.harukiyu.hellnahcore.database;

import com.harukiyu.hellnahcore.HellnahCore;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.bukkit.configuration.file.FileConfiguration;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

/*
 * Asynchronous HikariCP database persistence layer supporting SQLite (default)
 * and MySQL/MariaDB with zero main-thread blocking.
 */
public final class DatabaseManager {

    /*
     * Functional SQL callback allowing checked SQLException propagation.
     */
    @FunctionalInterface
    public interface SqlConsumer {
        void accept(@NotNull Connection connection) throws SQLException;
    }

    private final HellnahCore plugin;
    private final ExecutorService executor;
    private HikariDataSource dataSource;
    private boolean mysql;
    private String prefix;

    /*
     * Initializes the connection pool and creates all HellnahCore database tables.
     */
    public DatabaseManager(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
        this.executor = Executors.newFixedThreadPool(2, r -> {
            Thread t = new Thread(r, "HellnahCore-DB");
            t.setDaemon(true);
            return t;
        });
        initPool();
        createTables();
    }

    /*
     * Configures the HikariCP datasource for either MySQL or local SQLite.
     */
    private void initPool() {
        FileConfiguration cfg = plugin.getConfig();
        this.prefix = cfg.getString("database.table-prefix", "hn_");
        this.mysql = "MYSQL".equalsIgnoreCase(cfg.getString("database.type", "SQLITE"));

        HikariConfig hc = new HikariConfig();
        hc.setPoolName("HellnahCore-Pool");

        if (mysql) {
            String host = cfg.getString("database.host", "localhost");
            int port = cfg.getInt("database.port", 3306);
            String db = cfg.getString("database.database", "hellnah_survival");
            boolean useSsl = cfg.getBoolean("database.use-ssl", false);
            hc.setJdbcUrl("jdbc:mysql://" + host + ":" + port + "/" + db
                    + "?useSSL=" + useSsl + "&allowPublicKeyRetrieval=true&useUnicode=true&characterEncoding=utf8");
            hc.setUsername(cfg.getString("database.username", "root"));
            hc.setPassword(cfg.getString("database.password", ""));
            hc.setDriverClassName("com.mysql.cj.jdbc.Driver");
            hc.setMaximumPoolSize(cfg.getInt("database.pool.maximum-pool-size", 10));
            hc.setMinimumIdle(cfg.getInt("database.pool.minimum-idle", 2));
            hc.setMaxLifetime(cfg.getLong("database.pool.max-lifetime-ms", 1_800_000L));
            hc.setConnectionTimeout(cfg.getLong("database.pool.connection-timeout-ms", 5_000L));
            hc.setIdleTimeout(cfg.getLong("database.pool.idle-timeout-ms", 600_000L));
        } else {
            if (!plugin.getDataFolder().exists()) {
                plugin.getDataFolder().mkdirs();
            }
            File dbFile = new File(plugin.getDataFolder(), "hellnahcore.db");
            hc.setJdbcUrl("jdbc:sqlite:" + dbFile.getAbsolutePath());
            hc.setDriverClassName("org.sqlite.JDBC");
            hc.setMaximumPoolSize(1);
        }
        this.dataSource = new HikariDataSource(hc);
        plugin.getLogger().log(Level.INFO, "Database initialized using {0}.", mysql ? "MySQL" : "SQLite");
    }

    /*
     * Creates all required HellnahCore tables on startup if they do not exist.
     */
    private void createTables() {
        executeSync(conn -> {
            try (Statement st = conn.createStatement()) {
                st.execute("""
                    CREATE TABLE IF NOT EXISTS %splayers (
                        player_uuid VARCHAR(36) PRIMARY KEY,
                        username VARCHAR(32) NOT NULL,
                        language_code VARCHAR(16),
                        scoreboard_enabled BOOLEAN NOT NULL DEFAULT TRUE,
                        tpa_enabled BOOLEAN NOT NULL DEFAULT TRUE,
                        msg_enabled BOOLEAN NOT NULL DEFAULT TRUE,
                        worth_enabled BOOLEAN NOT NULL DEFAULT TRUE,
                        boost_bossbar_enabled BOOLEAN NOT NULL DEFAULT TRUE,
                        pvp_enabled BOOLEAN NOT NULL DEFAULT TRUE,
                        social_spy BOOLEAN NOT NULL DEFAULT FALSE,
                        extra_homes INT NOT NULL DEFAULT 0,
                        fly_time_seconds BIGINT NOT NULL DEFAULT 0,
                        fly_unlimited BOOLEAN NOT NULL DEFAULT FALSE,
                        fly_allowed_worlds VARCHAR(255) NOT NULL DEFAULT '',
                        dismissed_update_id VARCHAR(32),
                        last_seen BIGINT NOT NULL,
                        last_world VARCHAR(64),
                        last_x DOUBLE NOT NULL DEFAULT 0,
                        last_y DOUBLE NOT NULL DEFAULT 64,
                        last_z DOUBLE NOT NULL DEFAULT 0
                    )
                """.formatted(prefix));

                st.execute("""
                    CREATE TABLE IF NOT EXISTS %shomes (
                        player_uuid VARCHAR(36) NOT NULL,
                        home_name VARCHAR(32) NOT NULL,
                        world_name VARCHAR(64) NOT NULL,
                        x DOUBLE NOT NULL,
                        y DOUBLE NOT NULL,
                        z DOUBLE NOT NULL,
                        yaw FLOAT NOT NULL,
                        pitch FLOAT NOT NULL,
                        icon VARCHAR(64) NOT NULL DEFAULT 'RED_BED',
                        created_at BIGINT NOT NULL,
                        PRIMARY KEY (player_uuid, home_name)
                    )
                """.formatted(prefix));

                st.execute("""
                    CREATE TABLE IF NOT EXISTS %sbalances (
                        player_uuid VARCHAR(36) NOT NULL,
                        currency_id VARCHAR(32) NOT NULL,
                        username VARCHAR(32) NOT NULL,
                        balance DOUBLE NOT NULL DEFAULT 0,
                        updated_at BIGINT NOT NULL,
                        PRIMARY KEY (player_uuid, currency_id)
                    )
                """.formatted(prefix));

                st.execute("""
                    CREATE TABLE IF NOT EXISTS %splayer_boosts (
                        id VARCHAR(36) PRIMARY KEY,
                        player_uuid VARCHAR(36) NOT NULL,
                        multiplier DOUBLE NOT NULL,
                        categories VARCHAR(255) NOT NULL DEFAULT 'all',
                        started_at BIGINT NOT NULL,
                        expires_at BIGINT NOT NULL
                    )
                """.formatted(prefix));

                st.execute("""
                    CREATE TABLE IF NOT EXISTS %splayer_rtp_unlocks (
                        player_uuid VARCHAR(36) NOT NULL,
                        dimension VARCHAR(16) NOT NULL,
                        unlocked_at BIGINT NOT NULL,
                        PRIMARY KEY (player_uuid, dimension)
                    )
                """.formatted(prefix));

                st.execute("""
                    CREATE TABLE IF NOT EXISTS %smail (
                        id VARCHAR(36) PRIMARY KEY,
                        recipient_uuid VARCHAR(36) NOT NULL,
                        sender_name VARCHAR(32) NOT NULL,
                        message TEXT NOT NULL,
                        sent_at BIGINT NOT NULL,
                        is_read BOOLEAN NOT NULL DEFAULT FALSE
                    )
                """.formatted(prefix));

                st.execute("""
                    CREATE TABLE IF NOT EXISTS %skit_claims (
                        player_uuid VARCHAR(36) NOT NULL,
                        kit_id VARCHAR(32) NOT NULL,
                        claimed_at BIGINT NOT NULL,
                        PRIMARY KEY (player_uuid, kit_id)
                    )
                """.formatted(prefix));

                st.execute("""
                    CREATE TABLE IF NOT EXISTS %sredeem_codes (
                        code VARCHAR(48) PRIMARY KEY,
                        commands_json TEXT NOT NULL,
                        max_uses INT NOT NULL DEFAULT -1,
                        used_count INT NOT NULL DEFAULT 0,
                        ip_limit INT NOT NULL DEFAULT 1,
                        min_playtime_minutes INT NOT NULL DEFAULT 0,
                        expires_at BIGINT NOT NULL DEFAULT 0,
                        enabled BOOLEAN NOT NULL DEFAULT TRUE,
                        created_by VARCHAR(32) NOT NULL,
                        created_at BIGINT NOT NULL
                    )
                """.formatted(prefix));

                st.execute("""
                    CREATE TABLE IF NOT EXISTS %sredeem_claims (
                        code VARCHAR(48) NOT NULL,
                        player_uuid VARCHAR(36) NOT NULL,
                        ip_address VARCHAR(64) NOT NULL,
                        claimed_at BIGINT NOT NULL,
                        PRIMARY KEY (code, player_uuid)
                    )
                """.formatted(prefix));
            }
        });
    }

    /*
     * Returns whether MySQL backend is active (false means SQLite).
     */
    public boolean isMysql() {
        return mysql;
    }

    /*
     * Returns the configured SQL table name prefix.
     */
    public @NotNull String getPrefix() {
        return prefix;
    }

    /*
     * Executes a SQL task synchronously on the caller thread (startup/shutdown use only).
     */
    public void executeSync(@NotNull SqlConsumer task) {
        if (dataSource == null || dataSource.isClosed()) {
            return;
        }
        try (Connection conn = dataSource.getConnection()) {
            task.accept(conn);
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Database error: " + e.getMessage(), e);
        }
    }

    /*
     * Executes a SQL task asynchronously on the dedicated DB daemon executor.
     */
    public @NotNull CompletableFuture<Void> executeAsync(@NotNull SqlConsumer task) {
        return CompletableFuture.runAsync(() -> executeSync(task), executor);
    }

    /*
     * Gracefully drains pending async writes and closes the HikariCP datasource.
     */
    public void shutdown() {
        executor.shutdown();
        try {
            executor.awaitTermination(5L, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        if (dataSource != null && !dataSource.isClosed()) {
            dataSource.close();
        }
    }
}
