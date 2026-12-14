package com.harukiyu.hellnahcore.shop;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.database.DatabaseManager;
import com.harukiyu.hellnahcore.database.PlayerData;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.message.MessageStatus;
import com.harukiyu.hellnahcore.util.TextUtil;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/*
 * Manages server-wide and per-player shop sell boosts with additive bonus stacking:
 * Effective = 1.0 + (ServerMult - 1.0) + (PlayerMult - 1.0), clamped by max-total-multiplier.
 * Also renders a clean BossBar countdown and start/end broadcasts.
 */
public final class ShopBoostManager {

    private final HellnahCore plugin;
    private final DatabaseManager db;
    private final File file;

    private ZoneId zoneId = ZoneId.of("Asia/Jakarta");
    private double maxTotalMultiplier = 5.0;
    private boolean broadcastStart = true;
    private boolean broadcastEnd = true;
    private boolean bossBarEnabled = true;
    private int bossBarRotateSeconds = 8;

    private final Map<String, ShopBoostEvent> events = new ConcurrentHashMap<>();
    private final Set<String> previouslyActiveEvents = ConcurrentHashMap.newKeySet();
    private final Map<UUID, List<PlayerShopBoost>> playerBoosts = new ConcurrentHashMap<>();
    private final Map<UUID, BossBar> playerBossBars = new ConcurrentHashMap<>();
    private ScheduledTask tickerTask;
    private long tickCounter = 0L;

    /*
     * Initializes server boost events from shop_boosts.yml, loads player boosts, and starts the 1s ticker.
     */
    public ShopBoostManager(@NotNull HellnahCore plugin, @NotNull DatabaseManager db) {
        this.plugin = plugin;
        this.db = db;
        this.file = new File(plugin.getDataFolder(), "shop_boosts.yml");
        reload();
        loadPlayerBoostsAsync();
        startTicker();
    }

    /*
     * Pure additive boost stacking formula: Server 2.0x + Player 1.5x => 2.5x.
     */
    public static double computeEffectiveMultiplier(double serverMult, double playerMult, double cap) {
        double safeServer = Math.max(1.0, serverMult);
        double safePlayer = Math.max(1.0, playerMult);
        double combined = 1.0 + (safeServer - 1.0) + (safePlayer - 1.0);
        if (cap > 0.0) {
            combined = Math.min(combined, cap);
        }
        return Math.round(combined * 100.0) / 100.0;
    }

    /*
     * Reloads server shop boost settings and scheduled/instant events from shop_boosts.yml.
     */
    public synchronized void reload() {
        plugin.getConfigManager().ensureResource("shop_boosts.yml");
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        try {
            this.zoneId = ZoneId.of(yaml.getString("settings.timezone", "Asia/Jakarta"));
        } catch (Exception ignored) {
            this.zoneId = ZoneId.of("Asia/Jakarta");
        }
        this.maxTotalMultiplier = Math.max(0.0, yaml.getDouble("settings.max-total-multiplier", 5.0));
        this.broadcastStart = yaml.getBoolean("settings.broadcast-start", true);
        this.broadcastEnd = yaml.getBoolean("settings.broadcast-end", true);
        this.bossBarEnabled = yaml.getBoolean("settings.bossbar-enabled", true);
        this.bossBarRotateSeconds = Math.max(2, yaml.getInt("settings.bossbar-rotate-seconds", 8));

        events.clear();
        ConfigurationSection sec = yaml.getConfigurationSection("events");
        if (sec != null) {
            for (String key : sec.getKeys(false)) {
                ConfigurationSection sub = sec.getConfigurationSection(key);
                if (sub == null) {
                    continue;
                }
                String type = sub.getString("type", "SCHEDULED");
                boolean enabled = sub.getBoolean("enabled", false);
                double mult = Math.max(1.0, sub.getDouble("multiplier", 1.5));
                LocalTime start = parseTime(sub.getString("start-time"));
                LocalTime end = parseTime(sub.getString("end-time"));
                Set<DayOfWeek> days = new LinkedHashSet<>();
                for (String d : sub.getStringList("days")) {
                    try {
                        days.add(DayOfWeek.valueOf(d.trim().toUpperCase(Locale.ROOT)));
                    } catch (IllegalArgumentException ignored) {
                    }
                }
                Set<String> cats = new LinkedHashSet<>(sub.getStringList("categories"));
                BossBar.Color color = parseColor(sub.getString("bossbar-color", "YELLOW"));
                long expiresAt = sub.getLong("instant-expires-at", 0L);

                ShopBoostEvent event = new ShopBoostEvent(key, type, enabled, mult, start, end, days, cats, color, expiresAt);
                events.put(event.getId(), event);
            }
        }
    }

    /*
     * Persists all shop boost settings and events back to shop_boosts.yml.
     */
    public synchronized void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("settings.timezone", zoneId.getId());
        yaml.set("settings.max-total-multiplier", maxTotalMultiplier);
        yaml.set("settings.broadcast-start", broadcastStart);
        yaml.set("settings.broadcast-end", broadcastEnd);
        yaml.set("settings.bossbar-enabled", bossBarEnabled);
        yaml.set("settings.bossbar-rotate-seconds", bossBarRotateSeconds);

        for (ShopBoostEvent event : events.values()) {
            String path = "events." + event.getId();
            yaml.set(path + ".type", event.getType());
            yaml.set(path + ".enabled", event.isEnabled());
            yaml.set(path + ".multiplier", event.getMultiplier());
            if (event.getStartTime() != null) {
                yaml.set(path + ".start-time", event.getStartTime().toString());
            }
            if (event.getEndTime() != null) {
                yaml.set(path + ".end-time", event.getEndTime().toString());
            }
            if (!event.getDays().isEmpty()) {
                yaml.set(path + ".days", event.getDays().stream().map(DayOfWeek::name).toList());
            }
            yaml.set(path + ".categories", new ArrayList<>(event.getCategories()));
            yaml.set(path + ".bossbar-color", event.getBossBarColor().name());
            if ("INSTANT".equalsIgnoreCase(event.getType())) {
                yaml.set(path + ".instant-expires-at", event.getInstantExpiresAtMs());
            }
        }
        plugin.getConfigManager().saveYaml(yaml, file);
    }

    /*
     * Loads active per-player boosts from hn_player_boosts asynchronously on startup.
     */
    private void loadPlayerBoostsAsync() {
        long now = System.currentTimeMillis();
        db.executeAsync(conn -> {
            try (PreparedStatement clean = conn.prepareStatement("DELETE FROM " + db.getPrefix() + "player_boosts WHERE expires_at <= ?")) {
                clean.setLong(1, now);
                clean.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement("SELECT * FROM " + db.getPrefix() + "player_boosts WHERE expires_at > ?")) {
                ps.setLong(1, now);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        PlayerShopBoost boost = new PlayerShopBoost(
                                rs.getString("id"),
                                UUID.fromString(rs.getString("player_uuid")),
                                rs.getDouble("multiplier"),
                                PlayerShopBoost.parseCategories(rs.getString("categories")),
                                rs.getLong("started_at"),
                                rs.getLong("expires_at")
                        );
                        playerBoosts.computeIfAbsent(boost.playerUuid(), k -> new CopyOnWriteArrayList<>()).add(boost);
                    }
                }
            }
        });
    }

    /*
     * Starts the 1-second GlobalRegionScheduler tick checking boost lifecycle and BossBars.
     */
    private void startTicker() {
        tickerTask = Bukkit.getGlobalRegionScheduler().runAtFixedRate(plugin, task -> tick(), 20L, 20L);
    }

    /*
     * Evaluates active server events, expires finished player boosts, and updates online BossBars.
     */
    private void tick() {
        tickCounter++;
        ZonedDateTime nowZoned = ZonedDateTime.now(zoneId);
        long nowMs = System.currentTimeMillis();

        List<ShopBoostEvent> activeServer = new ArrayList<>();
        Set<String> currentlyActiveIds = new LinkedHashSet<>();

        for (ShopBoostEvent event : events.values()) {
            if (event.isActiveAt(nowZoned)) {
                activeServer.add(event);
                currentlyActiveIds.add(event.getId());
                if (!previouslyActiveEvents.contains(event.getId()) && broadcastStart) {
                    broadcastEventState(event, true);
                }
            } else if (previouslyActiveEvents.contains(event.getId())) {
                if (broadcastEnd) {
                    broadcastEventState(event, false);
                }
                if ("INSTANT".equalsIgnoreCase(event.getType())) {
                    event.setEnabled(false);
                    save();
                }
            }
        }
        previouslyActiveEvents.clear();
        previouslyActiveEvents.addAll(currentlyActiveIds);

        List<String> expiredPlayerBoostIds = new ArrayList<>();
        for (Map.Entry<UUID, List<PlayerShopBoost>> entry : playerBoosts.entrySet()) {
            List<PlayerShopBoost> list = entry.getValue();
            list.removeIf(b -> {
                if (!b.isActive(nowMs)) {
                    expiredPlayerBoostIds.add(b.id());
                    return true;
                }
                return false;
            });
            if (list.isEmpty()) {
                playerBoosts.remove(entry.getKey());
            }
        }
        if (!expiredPlayerBoostIds.isEmpty()) {
            db.executeAsync(conn -> {
                try (PreparedStatement ps = conn.prepareStatement("DELETE FROM " + db.getPrefix() + "player_boosts WHERE id = ?")) {
                    for (String id : expiredPlayerBoostIds) {
                        ps.setString(1, id);
                        ps.addBatch();
                    }
                    ps.executeBatch();
                }
            });
        }

        for (Player player : Bukkit.getOnlinePlayers()) {
            updatePlayerBossBar(player, activeServer, nowZoned, nowMs);
        }
    }

    /*
     * Broadcasts server boost activation or completion using the Hellnah chat format.
     */
    private void broadcastEventState(@NotNull ShopBoostEvent event, boolean started) {
        String body = started
                ? "Shop Boost " + MessageService.hl(MessageStatus.SUCCESS, event.getId())
                + " (" + MessageService.hl(MessageStatus.SUCCESS, formatMult(event.getMultiplier()) + "x") + ") is now ACTIVE!"
                : "Shop Boost " + MessageService.hl(MessageStatus.WARNING, event.getId()) + " has ended.";
        MessageStatus status = started ? MessageStatus.SUCCESS : MessageStatus.WARNING;
        for (Player online : Bukkit.getOnlinePlayers()) {
            plugin.getMessageService().sendStatus(online, status, body);
        }
    }

    /*
     * Updates or hides the clean countdown BossBar for a player without chat prefixes or vertical bars.
     */
    private void updatePlayerBossBar(@NotNull Player player,
                                     @NotNull List<ShopBoostEvent> activeServer,
                                     @NotNull ZonedDateTime nowZoned,
                                     long nowMs) {
        PlayerData data = plugin.getPlayerDataManager().get(player.getUniqueId());
        boolean allowed = bossBarEnabled && (data == null || data.isBoostBossBarEnabled());

        double serverMult = getHighestServerMultiplier("all");
        double playerMult = getPlayerMultiplier(player.getUniqueId(), "all");
        double effective = computeEffectiveMultiplier(serverMult, playerMult, maxTotalMultiplier);

        if (!allowed || effective <= 1.001) {
            hideBossBar(player);
            return;
        }

        String label;
        BossBar.Color color = BossBar.Color.YELLOW;
        if (!activeServer.isEmpty()) {
            int index = (int) ((tickCounter / bossBarRotateSeconds) % activeServer.size());
            ShopBoostEvent current = activeServer.get(index);
            color = current.getBossBarColor();
            String rem = TextUtil.formatDuration(current.getRemainingSeconds(nowZoned));
            label = "<#FFB703>Shop Boost <#FFFFF0>" + formatMult(effective) + "x</#FFFFF0> <gray>-</gray> <white>"
                    + TextUtil.escape(current.getId()) + "</white> <gray>(" + rem + ")</gray>";
        } else {
            String rem = getPlayerBoostRemainingFormatted(player.getUniqueId());
            label = "<#00E676>Personal Shop Boost <#FFFFF0>" + formatMult(effective) + "x</#FFFFF0> <gray>(" + rem + ")</gray>";
            color = BossBar.Color.GREEN;
        }

        BossBar.Color barColor = color;
        BossBar bar = playerBossBars.computeIfAbsent(player.getUniqueId(),
                k -> BossBar.bossBar(TextUtil.parse(label), 1.0f, barColor, BossBar.Overlay.PROGRESS));
        bar.name(TextUtil.parse(label));
        bar.color(barColor);
        player.showBossBar(bar);
    }

    /*
     * Hides and removes any active Shop Boost BossBar from the player.
     */
    public void hideBossBar(@NotNull Player player) {
        BossBar bar = playerBossBars.remove(player.getUniqueId());
        if (bar != null) {
            player.hideBossBar(bar);
        }
    }

    /*
     * Returns the highest active server-wide boost multiplier for a category.
     */
    public double getHighestServerMultiplier(@Nullable String categoryId) {
        ZonedDateTime now = ZonedDateTime.now(zoneId);
        double highest = 1.0;
        for (ShopBoostEvent event : events.values()) {
            if (event.isActiveAt(now) && event.appliesToCategory(categoryId)) {
                highest = Math.max(highest, event.getMultiplier());
            }
        }
        return highest;
    }

    /*
     * Returns the highest active per-player boost multiplier for a category.
     */
    public double getPlayerMultiplier(@NotNull UUID uuid, @Nullable String categoryId) {
        List<PlayerShopBoost> list = playerBoosts.get(uuid);
        if (list == null || list.isEmpty()) {
            return 1.0;
        }
        long now = System.currentTimeMillis();
        double highest = 1.0;
        for (PlayerShopBoost boost : list) {
            if (boost.isActive(now) && boost.appliesToCategory(categoryId)) {
                highest = Math.max(highest, boost.multiplier());
            }
        }
        return highest;
    }

    /*
     * Returns the effective combined sell multiplier using additive bonus stacking.
     */
    public double getEffectiveMultiplier(@NotNull UUID uuid, @Nullable String categoryId) {
        double server = getHighestServerMultiplier(categoryId);
        double personal = getPlayerMultiplier(uuid, categoryId);
        return computeEffectiveMultiplier(server, personal, maxTotalMultiplier);
    }

    /*
     * Returns the formatted remaining duration of the player's longest active personal boost.
     */
    public @NotNull String getPlayerBoostRemainingFormatted(@NotNull UUID uuid) {
        List<PlayerShopBoost> list = playerBoosts.get(uuid);
        if (list == null || list.isEmpty()) {
            return "0s";
        }
        long now = System.currentTimeMillis();
        long maxRemaining = 0L;
        for (PlayerShopBoost boost : list) {
            if (boost.isActive(now)) {
                maxRemaining = Math.max(maxRemaining, boost.getRemainingSeconds(now));
            }
        }
        return TextUtil.formatDuration(maxRemaining);
    }

    /*
     * Grants a timed per-player shop boost and persists it asynchronously to hn_player_boosts.
     */
    public @NotNull PlayerShopBoost givePlayerBoost(@NotNull UUID uuid,
                                                    double multiplier,
                                                    long durationSeconds,
                                                    @Nullable String categoryCsv) {
        long now = System.currentTimeMillis();
        PlayerShopBoost boost = new PlayerShopBoost(
                UUID.randomUUID().toString(),
                uuid,
                Math.max(1.01, multiplier),
                PlayerShopBoost.parseCategories(categoryCsv),
                now,
                now + (Math.max(1L, durationSeconds) * 1000L)
        );
        playerBoosts.computeIfAbsent(uuid, k -> new CopyOnWriteArrayList<>()).add(boost);
        db.executeAsync(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO " + db.getPrefix() + "player_boosts (id, player_uuid, multiplier, categories, started_at, expires_at) VALUES (?, ?, ?, ?, ?, ?)")) {
                ps.setString(1, boost.id());
                ps.setString(2, uuid.toString());
                ps.setDouble(3, boost.multiplier());
                ps.setString(4, boost.serializeCategories());
                ps.setLong(5, boost.startedAt());
                ps.setLong(6, boost.expiresAt());
                ps.executeUpdate();
            }
        });
        return boost;
    }

    /*
     * Clears all active per-player shop boosts for a player and removes them from SQL.
     */
    public int clearPlayerBoosts(@NotNull UUID uuid) {
        List<PlayerShopBoost> removed = playerBoosts.remove(uuid);
        db.executeAsync(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM " + db.getPrefix() + "player_boosts WHERE player_uuid = ?")) {
                ps.setString(1, uuid.toString());
                ps.executeUpdate();
            }
        });
        return removed != null ? removed.size() : 0;
    }

    /*
     * Returns all active per-player boosts for the specified player UUID.
     */
    public @NotNull List<PlayerShopBoost> getActivePlayerBoosts(@NotNull UUID uuid) {
        List<PlayerShopBoost> list = playerBoosts.get(uuid);
        if (list == null || list.isEmpty()) {
            return List.of();
        }
        long now = System.currentTimeMillis();
        return list.stream().filter(b -> b.isActive(now)).toList();
    }

    /*
     * Starts an instant server-wide shop boost event and saves it to shop_boosts.yml.
     */
    public synchronized @NotNull ShopBoostEvent startInstantEvent(@NotNull String id,
                                                                  double multiplier,
                                                                  long durationSeconds,
                                                                  @Nullable String categoryCsv) {
        long expiresAt = System.currentTimeMillis() + (Math.max(1L, durationSeconds) * 1000L);
        ShopBoostEvent event = new ShopBoostEvent(
                id,
                "INSTANT",
                true,
                Math.max(1.01, multiplier),
                null,
                null,
                Set.of(),
                PlayerShopBoost.parseCategories(categoryCsv),
                BossBar.Color.YELLOW,
                expiresAt
        );
        events.put(event.getId(), event);
        save();
        return event;
    }

    /*
     * Creates a recurring scheduled server shop boost event and saves it to shop_boosts.yml.
     */
    public synchronized @Nullable ShopBoostEvent createScheduledEvent(@NotNull String id,
                                                                      double multiplier,
                                                                      @NotNull String startStr,
                                                                      @NotNull String endStr,
                                                                      @NotNull String daysCsv,
                                                                      @Nullable String categoryCsv) {
        LocalTime start = parseTime(startStr);
        LocalTime end = parseTime(endStr);
        if (start == null || end == null) {
            return null;
        }
        Set<DayOfWeek> days = new LinkedHashSet<>();
        if (!daysCsv.equalsIgnoreCase("ALL")) {
            for (String token : daysCsv.split(",")) {
                try {
                    days.add(DayOfWeek.valueOf(token.trim().toUpperCase(Locale.ROOT)));
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
        ShopBoostEvent event = new ShopBoostEvent(
                id,
                "SCHEDULED",
                true,
                Math.max(1.01, multiplier),
                start,
                end,
                days,
                PlayerShopBoost.parseCategories(categoryCsv),
                BossBar.Color.YELLOW,
                0L
        );
        events.put(event.getId(), event);
        save();
        return event;
    }

    /*
     * Stops an event by disabling it and saving shop_boosts.yml.
     */
    public synchronized boolean stopEvent(@NotNull String id) {
        ShopBoostEvent event = events.get(id.toLowerCase(Locale.ROOT));
        if (event == null) {
            return false;
        }
        event.setEnabled(false);
        save();
        return true;
    }

    /*
     * Toggles a configured event enabled/disabled state.
     */
    public synchronized @Nullable Boolean toggleEvent(@NotNull String id) {
        ShopBoostEvent event = events.get(id.toLowerCase(Locale.ROOT));
        if (event == null) {
            return null;
        }
        event.setEnabled(!event.isEnabled());
        save();
        return event.isEnabled();
    }

    /*
     * Permanently deletes a configured event from shop_boosts.yml.
     */
    public synchronized boolean deleteEvent(@NotNull String id) {
        ShopBoostEvent removed = events.remove(id.toLowerCase(Locale.ROOT));
        if (removed == null) {
            return false;
        }
        previouslyActiveEvents.remove(removed.getId());
        save();
        return true;
    }

    /*
     * Updates the maximum combined multiplier cap and saves shop_boosts.yml.
     */
    public synchronized void setMaxTotalMultiplier(double cap) {
        this.maxTotalMultiplier = Math.max(0.0, cap);
        save();
    }

    /*
     * Returns the configured combined multiplier cap.
     */
    public double getMaxTotalMultiplier() {
        return maxTotalMultiplier;
    }

    /*
     * Returns all configured server boost events.
     */
    public @NotNull Collection<ShopBoostEvent> getEvents() {
        return Collections.unmodifiableCollection(events.values());
    }

    /*
     * Returns all currently active server boost events.
     */
    public @NotNull List<ShopBoostEvent> getActiveServerEvents() {
        ZonedDateTime now = ZonedDateTime.now(zoneId);
        return events.values().stream().filter(e -> e.isActiveAt(now)).toList();
    }

    /*
     * Formats a multiplier cleanly up to 2 decimals without trailing zeros.
     */
    public static @NotNull String formatMult(double mult) {
        if (Math.abs(mult - Math.rint(mult)) < 0.005) {
            return String.format(Locale.US, "%.1f", mult);
        }
        return String.format(Locale.US, "%.2f", mult).replaceAll("0$", "");
    }

    /*
     * Parses HH:mm time strings safely.
     */
    private @Nullable LocalTime parseTime(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return LocalTime.parse(raw.trim());
        } catch (Exception ignored) {
            return null;
        }
    }

    /*
     * Parses Adventure BossBar.Color safely with YELLOW fallback.
     */
    private @NotNull BossBar.Color parseColor(@Nullable String raw) {
        if (raw == null) {
            return BossBar.Color.YELLOW;
        }
        try {
            return BossBar.Color.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return BossBar.Color.YELLOW;
        }
    }

    /*
     * Stops the ticker task and clears all active BossBars on shutdown.
     */
    public void shutdown() {
        if (tickerTask != null) {
            tickerTask.cancel();
            tickerTask = null;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            hideBossBar(player);
        }
        playerBossBars.clear();
    }
}
