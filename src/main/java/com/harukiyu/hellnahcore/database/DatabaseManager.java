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

                st.execute("""
                    CREATE TABLE IF NOT EXISTS %sguilds (
                        id VARCHAR(36) PRIMARY KEY,
                        name VARCHAR(32) NOT NULL,
                        tag VARCHAR(12) NOT NULL,
                        leader_uuid VARCHAR(36) NOT NULL,
                        leader_name VARCHAR(32) NOT NULL,
                        tier INT NOT NULL DEFAULT 1,
                        exp BIGINT NOT NULL DEFAULT 0,
                        total_exp BIGINT NOT NULL DEFAULT 0,
                        balance DOUBLE NOT NULL DEFAULT 0,
                        kills BIGINT NOT NULL DEFAULT 0,
                        deaths BIGINT NOT NULL DEFAULT 0,
                        home_world VARCHAR(64),
                        home_x DOUBLE NOT NULL DEFAULT 0,
                        home_y DOUBLE NOT NULL DEFAULT 64,
                        home_z DOUBLE NOT NULL DEFAULT 0,
                        home_yaw FLOAT NOT NULL DEFAULT 0,
                        home_pitch FLOAT NOT NULL DEFAULT 0,
                        motd VARCHAR(255) NOT NULL DEFAULT '',
                        friendly_fire BOOLEAN NOT NULL DEFAULT FALSE,
                        open_join BOOLEAN NOT NULL DEFAULT FALSE,
                        extra_slots INT NOT NULL DEFAULT 0,
                        role_perms TEXT,
                        created_at BIGINT NOT NULL
                    )
                """.formatted(prefix));

                st.execute("""
                    CREATE TABLE IF NOT EXISTS %sguild_members (
                        guild_id VARCHAR(36) NOT NULL,
                        player_uuid VARCHAR(36) NOT NULL,
                        player_name VARCHAR(32) NOT NULL,
                        role VARCHAR(16) NOT NULL,
                        joined_at BIGINT NOT NULL,
                        donated_money DOUBLE NOT NULL DEFAULT 0,
                        donated_exp BIGINT NOT NULL DEFAULT 0,
                        kills BIGINT NOT NULL DEFAULT 0,
                        deaths BIGINT NOT NULL DEFAULT 0,
                        PRIMARY KEY (guild_id, player_uuid)
                    )
                """.formatted(prefix));

                st.execute("""
                    CREATE TABLE IF NOT EXISTS %sguild_relations (
                        guild_id VARCHAR(36) NOT NULL,
                        target_guild_id VARCHAR(36) NOT NULL,
                        relation_type VARCHAR(16) NOT NULL,
                        PRIMARY KEY (guild_id, target_guild_id)
                    )
                """.formatted(prefix));

                st.execute("""
                    CREATE TABLE IF NOT EXISTS %splayer_quests (
                        player_uuid VARCHAR(36) NOT NULL,
                        reset_date VARCHAR(16) NOT NULL,
                        quest_id VARCHAR(48) NOT NULL,
                        status VARCHAR(16) NOT NULL DEFAULT 'AVAILABLE',
                        progress INT NOT NULL DEFAULT 0,
                        PRIMARY KEY (player_uuid, reset_date, quest_id)
                    )
                """.formatted(prefix));

                st.execute("""
                    CREATE TABLE IF NOT EXISTS %sranked_players (
                        player_uuid VARCHAR(36) PRIMARY KEY,
                        username VARCHAR(32) NOT NULL,
                        rp INT NOT NULL DEFAULT 1000,
                        wins INT NOT NULL DEFAULT 0,
                        kills INT NOT NULL DEFAULT 0,
                        deaths INT NOT NULL DEFAULT 0,
                        matches INT NOT NULL DEFAULT 0
                    )
                """.formatted(prefix));

                st.execute("""
                    CREATE TABLE IF NOT EXISTS %sranked_guilds (
                        guild_id VARCHAR(36) PRIMARY KEY,
                        guild_name VARCHAR(32) NOT NULL,
                        guild_tag VARCHAR(12) NOT NULL,
                        rp INT NOT NULL DEFAULT 1000,
                        wins INT NOT NULL DEFAULT 0,
                        kills INT NOT NULL DEFAULT 0,
                        deaths INT NOT NULL DEFAULT 0,
                        matches INT NOT NULL DEFAULT 0
                    )
                """.formatted(prefix));

                st.execute("""
                    CREATE TABLE IF NOT EXISTS %sdaily_rewards (
                        player_uuid VARCHAR(36) PRIMARY KEY,
                        year_month VARCHAR(7) NOT NULL,
                        claimed_days TEXT NOT NULL DEFAULT '',
                        claimed_milestones TEXT NOT NULL DEFAULT '',
                        current_streak INT NOT NULL DEFAULT 0,
                        last_claim_date VARCHAR(16)
                    )
                """.formatted(prefix));

                st.execute("""
                    CREATE TABLE IF NOT EXISTS %sblacksmith_queue (
                        id VARCHAR(36) PRIMARY KEY,
                        player_uuid VARCHAR(36) NOT NULL,
                        enchant_id VARCHAR(32) NOT NULL,
                        enchant_level INT NOT NULL DEFAULT 1,
                        is_charm BOOLEAN NOT NULL DEFAULT FALSE,
                        start_at BIGINT NOT NULL,
                        complete_at BIGINT NOT NULL,
                        roll_success BOOLEAN NOT NULL
                    )
                """.formatted(prefix));

                st.execute("""
                    CREATE TABLE IF NOT EXISTS %sbounties (
                        target_uuid VARCHAR(36) PRIMARY KEY,
                        target_name VARCHAR(32) NOT NULL,
                        total_amount DOUBLE NOT NULL DEFAULT 0.0,
                        contributors_data TEXT NOT NULL,
                        block_same_guild BOOLEAN NOT NULL DEFAULT TRUE,
                        created_at BIGINT NOT NULL,
                        updated_at BIGINT NOT NULL
                    )
                """.formatted(prefix));

                st.execute("""
                    CREATE TABLE IF NOT EXISTS %splayer_skills (
                        player_uuid VARCHAR(36) NOT NULL,
                        skill_id VARCHAR(32) NOT NULL,
                        skill_level INT NOT NULL DEFAULT 1,
                        skill_xp DOUBLE NOT NULL DEFAULT 0.0,
                        PRIMARY KEY (player_uuid, skill_id)
                    )
                """.formatted(prefix));

                st.execute("""
                    CREATE TABLE IF NOT EXISTS %splayer_jobs (
                        player_uuid VARCHAR(36) NOT NULL,
                        job_id VARCHAR(48) NOT NULL,
                        job_level INT NOT NULL DEFAULT 1,
                        job_xp DOUBLE NOT NULL DEFAULT 0.0,
                        prestige INT NOT NULL DEFAULT 0,
                        active BOOLEAN NOT NULL DEFAULT TRUE,
                        total_earned DOUBLE NOT NULL DEFAULT 0.0,
                        updated_at BIGINT NOT NULL DEFAULT 0,
                        PRIMARY KEY (player_uuid, job_id)
                    )
                """.formatted(prefix));

                migratePlayerColumns(st);
            }
        });
    }

    /*
     * Safely migrates existing hn_players and hn_guilds tables by adding new columns.
     */
    private void migratePlayerColumns(@NotNull Statement st) {
        String[] alters = {
                "ALTER TABLE " + prefix + "players ADD COLUMN sb_hidden_columns VARCHAR(255) NOT NULL DEFAULT ''",
                "ALTER TABLE " + prefix + "players ADD COLUMN public_chat_enabled BOOLEAN NOT NULL DEFAULT TRUE",
                "ALTER TABLE " + prefix + "players ADD COLUMN join_leave_enabled BOOLEAN NOT NULL DEFAULT TRUE",
                "ALTER TABLE " + prefix + "players ADD COLUMN server_sounds_enabled BOOLEAN NOT NULL DEFAULT TRUE",
                "ALTER TABLE " + prefix + "players ADD COLUMN pay_alerts_enabled BOOLEAN NOT NULL DEFAULT TRUE",
                "ALTER TABLE " + prefix + "players ADD COLUMN auto_accept_tpa BOOLEAN NOT NULL DEFAULT FALSE",
                "ALTER TABLE " + prefix + "players ADD COLUMN allow_payments BOOLEAN NOT NULL DEFAULT TRUE",
                "ALTER TABLE " + prefix + "players ADD COLUMN anti_drop BOOLEAN NOT NULL DEFAULT FALSE",
                "ALTER TABLE " + prefix + "players ADD COLUMN anti_pickup BOOLEAN NOT NULL DEFAULT FALSE",
                "ALTER TABLE " + prefix + "players ADD COLUMN pvp_protect_guild BOOLEAN NOT NULL DEFAULT TRUE",
                "ALTER TABLE " + prefix + "players ADD COLUMN player_level INT NOT NULL DEFAULT 1",
                "ALTER TABLE " + prefix + "players ADD COLUMN player_level_exp BIGINT NOT NULL DEFAULT 0",
                "ALTER TABLE " + prefix + "players ADD COLUMN visited_biomes TEXT NOT NULL DEFAULT ''",
                "ALTER TABLE " + prefix + "players ADD COLUMN guild_particles_enabled BOOLEAN NOT NULL DEFAULT TRUE",
                "ALTER TABLE " + prefix + "players ADD COLUMN selected_display_prefix VARCHAR(32) NOT NULL DEFAULT 'auto'",
                "ALTER TABLE " + prefix + "players ADD COLUMN mentions_enabled BOOLEAN NOT NULL DEFAULT TRUE",
                "ALTER TABLE " + prefix + "bounties ADD COLUMN block_same_guild BOOLEAN NOT NULL DEFAULT TRUE",
                "ALTER TABLE " + prefix + "guilds ADD COLUMN tag_color VARCHAR(32) NOT NULL DEFAULT 'GOLD'",
                "ALTER TABLE " + prefix + "guilds ADD COLUMN emblem VARCHAR(16) NOT NULL DEFAULT ''",
                "ALTER TABLE " + prefix + "guilds ADD COLUMN particle_effect VARCHAR(32) NOT NULL DEFAULT 'NONE'",
                "ALTER TABLE " + prefix + "guilds ADD COLUMN tag_gradient VARCHAR(32) NOT NULL DEFAULT 'NONE'",
                "ALTER TABLE " + prefix + "guilds ADD COLUMN kill_effect VARCHAR(32) NOT NULL DEFAULT 'NONE'"
        };
        for (String sql : alters) {
            try {
                st.execute(sql);
            } catch (SQLException ignored) {
            }
        }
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
