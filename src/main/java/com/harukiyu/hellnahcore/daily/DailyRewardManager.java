package com.harukiyu.hellnahcore.daily;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.database.DatabaseManager;
import com.harukiyu.hellnahcore.database.PlayerData;
import com.harukiyu.hellnahcore.economy.CurrencyDefinition;
import com.harukiyu.hellnahcore.hook.BedrockFormHook;
import com.harukiyu.hellnahcore.util.TextUtil;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/*
 * Monthly attendance and strict consecutive login streak engine backed by dailyrewards.yml
 * and hn_daily_rewards. Resets automatically on the 1st of each month in the configured timezone.
 */
public final class DailyRewardManager implements Listener {

    public static final List<Integer> MILESTONE_DAYS = List.of(5, 10, 15, 20, 25);
    private static final DateTimeFormatter YM_FMT = DateTimeFormatter.ofPattern("yyyy-MM");

    /*
     * Classification of a monthly calendar day cell relative to the current date.
     */
    public enum DayState {
        CLAIMED,
        TODAY,
        MISSED,
        UPCOMING
    }

    /*
     * Classification of a consecutive login streak milestone button.
     */
    public enum MilestoneState {
        CLAIMED,
        READY,
        LOCKED
    }

    private final HellnahCore plugin;
    private final DatabaseManager db;
    private final Map<UUID, PlayerDailyData> cache = new ConcurrentHashMap<>();
    private final Map<Integer, DailyRewardDefinition> dayRewards = new LinkedHashMap<>();
    private final Map<Integer, DailyRewardDefinition> milestoneRewards = new LinkedHashMap<>();

    private boolean enabled = true;
    private ZoneId zoneId = ZoneId.of("Asia/Jakarta");
    private boolean joinReminderEnabled = true;
    private long joinReminderDelaySeconds = 3L;

    /*
     * Initializes the Monthly Daily Reward manager, loads configuration, and restores SQL state.
     */
    public DailyRewardManager(@NotNull HellnahCore plugin, @NotNull DatabaseManager db) {
        this.plugin = plugin;
        this.db = db;
        reload();
        loadAllAsync();
    }

    /*
     * Reloads dailyrewards.yml definitions and timezone settings from disk.
     */
    public synchronized void reload() {
        plugin.getConfigManager().ensureResource("dailyrewards.yml");
        File file = new File(plugin.getDataFolder(), "dailyrewards.yml");
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);

        this.enabled = yaml.getBoolean("enabled", true);
        String tzRaw = Objects.requireNonNullElse(yaml.getString("timezone"), "Asia/Jakarta");
        try {
            this.zoneId = ZoneId.of(tzRaw.trim());
        } catch (Throwable ignored) {
            this.zoneId = ZoneId.of("Asia/Jakarta");
        }
        this.joinReminderEnabled = yaml.getBoolean("join-reminder.enabled", true);
        this.joinReminderDelaySeconds = Math.max(1L, yaml.getLong("join-reminder.delay-seconds", 3L));

        dayRewards.clear();
        ConfigurationSection daysSec = yaml.getConfigurationSection("days");
        if (daysSec != null) {
            for (int day = 1; day <= 31; day++) {
                ConfigurationSection entry = daysSec.getConfigurationSection(String.valueOf(day));
                if (entry != null) {
                    dayRewards.put(day, parseDefinition(entry));
                }
            }
        }

        milestoneRewards.clear();
        ConfigurationSection msSec = yaml.getConfigurationSection("milestones");
        if (msSec != null) {
            for (int threshold : MILESTONE_DAYS) {
                ConfigurationSection entry = msSec.getConfigurationSection(String.valueOf(threshold));
                if (entry != null) {
                    milestoneRewards.put(threshold, parseDefinition(entry));
                }
            }
        }
    }

    /*
     * Returns whether the monthly daily reward system is enabled.
     */
    public boolean isEnabled() {
        return enabled;
    }

    /*
     * Returns today's calendar date in the configured server timezone (default WIB).
     */
    public @NotNull LocalDate getToday() {
        return LocalDate.now(zoneId);
    }

    /*
     * Returns the current calendar year-month string (YYYY-MM).
     */
    public @NotNull String getCurrentYearMonth() {
        return getToday().format(YM_FMT);
    }

    /*
     * Returns total number of days in the current calendar month (28, 29, 30, or 31).
     */
    public int getDaysInCurrentMonth() {
        return YearMonth.from(getToday()).lengthOfMonth();
    }

    /*
     * Returns the configured reward definition for a specific day of the month (1-31).
     */
    public @NotNull DailyRewardDefinition getDayReward(int day) {
        DailyRewardDefinition def = dayRewards.get(day);
        if (def != null) {
            return def;
        }
        return new DailyRewardDefinition(Material.GOLD_NUGGET, 200.0, 50L, 30L, 0L, 0.0, 0, List.of(), List.of());
    }

    /*
     * Returns the configured reward definition for a streak milestone (5, 10, 15, 20, 25).
     */
    public @NotNull DailyRewardDefinition getMilestoneReward(int milestone) {
        DailyRewardDefinition def = milestoneRewards.get(milestone);
        if (def != null) {
            return def;
        }
        return new DailyRewardDefinition(Material.NETHER_STAR, 1000.0, 200L, 150L, 0L, 0.0, 0, List.of(), List.of());
    }

    /*
     * Returns or creates the player's current-month attendance record, resetting automatically on month rollover.
     */
    public @NotNull PlayerDailyData getPlayerData(@NotNull UUID uuid) {
        String ym = getCurrentYearMonth();
        PlayerDailyData data = cache.computeIfAbsent(uuid, id -> new PlayerDailyData(id, ym));
        if (!data.getYearMonth().equals(ym)) {
            data.ensureMonth(ym);
            saveAsync(data);
        }
        return data;
    }

    /*
     * Computes the effective consecutive login streak for a player.
     * Resets immediately to 0 if the player missed at least one full calendar day.
     */
    public int getEffectiveStreak(@NotNull UUID uuid) {
        return computeEffectiveStreak(getPlayerData(uuid), getToday());
    }

    /*
     * Pure helper calculating strict consecutive login streak given stored data and reference date.
     */
    public static int computeEffectiveStreak(@NotNull PlayerDailyData data, @NotNull LocalDate today) {
        String rawLast = data.getLastClaimDate();
        if (rawLast == null || rawLast.isBlank() || data.getCurrentStreak() <= 0) {
            return 0;
        }
        try {
            LocalDate last = LocalDate.parse(rawLast);
            if (!last.getMonth().equals(today.getMonth()) || last.getYear() != today.getYear()) {
                return 0;
            }
            if (last.equals(today) || last.equals(today.minusDays(1))) {
                return data.getCurrentStreak();
            }
            return 0;
        } catch (DateTimeParseException ex) {
            return 0;
        }
    }

    /*
     * Determines the visual and interactive state of a specific day of the current month.
     */
    public @NotNull DayState getDayState(@NotNull UUID uuid, int day) {
        PlayerDailyData data = getPlayerData(uuid);
        if (data.hasClaimedDay(day)) {
            return DayState.CLAIMED;
        }
        int todayDom = getToday().getDayOfMonth();
        if (day == todayDom) {
            return DayState.TODAY;
        }
        return day < todayDom ? DayState.MISSED : DayState.UPCOMING;
    }

    /*
     * Determines the claim state of a consecutive login streak milestone (5, 10, 15, 20, 25).
     */
    public @NotNull MilestoneState getMilestoneState(@NotNull UUID uuid, int milestone) {
        PlayerDailyData data = getPlayerData(uuid);
        if (data.hasClaimedMilestone(milestone)) {
            return MilestoneState.CLAIMED;
        }
        return getEffectiveStreak(uuid) >= milestone ? MilestoneState.READY : MilestoneState.LOCKED;
    }

    /*
     * Returns whether the player has already claimed today's attendance reward.
     */
    public boolean hasClaimedToday(@NotNull UUID uuid) {
        return getPlayerData(uuid).hasClaimedDay(getToday().getDayOfMonth());
    }

    /*
     * Attempts to claim a specific day of the current month.
     * Strictly allows claiming today only; missed past days and future days cannot be claimed.
     */
    public boolean claimDay(@NotNull Player player, int day) {
        if (!enabled) {
            return false;
        }
        LocalDate today = getToday();
        int todayDom = today.getDayOfMonth();
        PlayerDailyData data = getPlayerData(player.getUniqueId());

        if (data.hasClaimedDay(day)) {
            plugin.getMessageService().sendKey(player, "daily.already_claimed_day",
                    Placeholder.unparsed("day", String.valueOf(day)));
            return false;
        }
        if (day < todayDom) {
            plugin.getMessageService().sendKey(player, "daily.day_missed",
                    Placeholder.unparsed("day", String.valueOf(day)));
            return false;
        }
        if (day > todayDom) {
            plugin.getMessageService().sendKey(player, "daily.day_upcoming",
                    Placeholder.unparsed("day", String.valueOf(day)));
            return false;
        }

        int prevStreak = computeEffectiveStreak(data, today);
        int nextStreak = prevStreak + 1;
        data.addClaimedDay(todayDom);
        data.setCurrentStreak(nextStreak);
        data.setLastClaimDate(today.toString());
        saveAsync(data);

        DailyRewardDefinition reward = getDayReward(todayDom);
        deliverReward(player, reward);
        playClaimSound(player);
        plugin.getMessageService().sendKey(player, "daily.claimed_day",
                Placeholder.unparsed("day", String.valueOf(todayDom)),
                Placeholder.unparsed("streak", String.valueOf(nextStreak)));
        return true;
    }

    /*
     * Attempts to claim a special consecutive streak milestone reward (5, 10, 15, 20, or 25 days).
     */
    public boolean claimMilestone(@NotNull Player player, int milestone) {
        if (!enabled || !MILESTONE_DAYS.contains(milestone)) {
            return false;
        }
        PlayerDailyData data = getPlayerData(player.getUniqueId());
        if (data.hasClaimedMilestone(milestone)) {
            plugin.getMessageService().sendKey(player, "daily.milestone_already_claimed",
                    Placeholder.unparsed("days", String.valueOf(milestone)));
            return false;
        }
        int streak = getEffectiveStreak(player.getUniqueId());
        if (streak < milestone) {
            plugin.getMessageService().sendKey(player, "daily.milestone_locked",
                    Placeholder.unparsed("days", String.valueOf(milestone)),
                    Placeholder.unparsed("current", String.valueOf(streak)));
            return false;
        }

        data.addClaimedMilestone(milestone);
        saveAsync(data);

        DailyRewardDefinition reward = getMilestoneReward(milestone);
        deliverReward(player, reward);
        playClaimSound(player);
        plugin.getMessageService().sendKey(player, "daily.claimed_milestone",
                Placeholder.unparsed("days", String.valueOf(milestone)));
        return true;
    }

    /*
     * Admin helper resetting a player's current-month claims and consecutive login streak.
     */
    public void adminReset(@NotNull UUID targetUuid) {
        PlayerDailyData data = getPlayerData(targetUuid);
        data.resetAll(getCurrentYearMonth());
        saveAsync(data);
    }

    /*
     * Admin helper setting a player's active consecutive streak count for testing or compensation.
     */
    public void adminSetStreak(@NotNull UUID targetUuid, int streak) {
        PlayerDailyData data = getPlayerData(targetUuid);
        int clamped = Math.max(0, Math.min(31, streak));
        data.setCurrentStreak(clamped);
        data.setLastClaimDate(clamped > 0 ? getToday().toString() : null);
        saveAsync(data);
    }

    /*
     * Sends a polite login chat reminder when a player joins and has not claimed today's attendance yet.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(@NotNull PlayerJoinEvent event) {
        if (!enabled || !joinReminderEnabled) {
            return;
        }
        Player player = event.getPlayer();
        long delayTicks = joinReminderDelaySeconds * 20L;
        player.getScheduler().runDelayed(plugin, task -> {
            if (!player.isOnline() || hasClaimedToday(player.getUniqueId())) {
                return;
            }
            int day = getToday().getDayOfMonth();
            String key = BedrockFormHook.isBedrockPlayer(player)
                    ? "daily.join_reminder_bedrock"
                    : "daily.join_reminder";
            plugin.getMessageService().sendKey(player, key,
                    Placeholder.unparsed("day", String.valueOf(day)));
        }, null, delayTicks);
    }

    /*
     * Flushes all cached monthly daily reward records synchronously on plugin shutdown.
     */
    public void shutdown() {
        db.executeSync(conn -> {
            for (PlayerDailyData data : cache.values()) {
                upsert(conn, data);
            }
        });
    }

    /*
     * Grants every reward component configured inside a DailyRewardDefinition safely on the player thread.
     */
    private void deliverReward(@NotNull Player player, @NotNull DailyRewardDefinition reward) {
        if (reward.money() > 0.0) {
            CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
            plugin.getEconomyManager().deposit(player.getUniqueId(), player.getName(), primary.id(), reward.money());
        }
        if (reward.levelExp() > 0L) {
            plugin.getLevelManager().addExp(player, reward.levelExp(), true);
        }
        if (reward.guildExp() > 0L && plugin.getGuildManager().getPlayerGuild(player.getUniqueId()) != null) {
            plugin.getGuildManager().awardQuestExp(player, reward.guildExp());
        }
        if (reward.flySeconds() > 0L) {
            PlayerData pd = plugin.getPlayerDataManager().getOrCreate(player);
            pd.setFlyTimeSeconds(pd.getFlyTimeSeconds() + reward.flySeconds());
            plugin.getPlayerDataManager().saveAsync(pd);
        }
        if (reward.shopBoostMultiplier() > 1.0 && reward.shopBoostMinutes() > 0) {
            plugin.getShopBoostManager().givePlayerBoost(
                    player.getUniqueId(),
                    reward.shopBoostMultiplier(),
                    reward.shopBoostMinutes() * 60L,
                    "all"
            );
        }
        for (String itemSpec : reward.items()) {
            if (itemSpec == null || itemSpec.isBlank()) {
                continue;
            }
            String[] parts = itemSpec.split(":");
            Material mat = Material.matchMaterial(parts[0].trim());
            if (mat == null || mat.isAir()) {
                continue;
            }
            int amount = 1;
            if (parts.length >= 2) {
                try {
                    amount = Math.max(1, Math.min(2304, Integer.parseInt(parts[1].trim())));
                } catch (NumberFormatException ignored) {
                    amount = 1;
                }
            }
            Map<Integer, ItemStack> overflow = player.getInventory().addItem(new ItemStack(mat, amount));
            for (ItemStack extra : overflow.values()) {
                if (extra != null && !extra.getType().isAir()) {
                    player.getWorld().dropItemNaturally(player.getLocation(), extra);
                }
            }
        }
        for (String cmd : reward.commands()) {
            if (cmd == null || cmd.isBlank()) {
                continue;
            }
            String resolved = cmd.replace("%player%", player.getName());
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), resolved);
        }
    }

    /*
     * Plays a pleasant claim chime when server UI sounds are enabled for the player.
     */
    private void playClaimSound(@NotNull Player player) {
        PlayerData pd = plugin.getPlayerDataManager().get(player.getUniqueId());
        if (pd == null || pd.isServerSoundsEnabled()) {
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.3f);
        }
    }

    /*
     * Parses a YAML reward entry section into an immutable DailyRewardDefinition.
     */
    private static @NotNull DailyRewardDefinition parseDefinition(@NotNull ConfigurationSection sec) {
        String iconRaw = Objects.requireNonNullElse(sec.getString("icon"), "GOLD_NUGGET");
        Material icon = Material.matchMaterial(iconRaw.trim().toUpperCase(Locale.ROOT));
        if (icon == null || icon.isAir()) {
            icon = Material.GOLD_NUGGET;
        }
        return new DailyRewardDefinition(
                icon,
                Math.max(0.0, sec.getDouble("money", 0.0)),
                Math.max(0L, sec.getLong("level-exp", 0L)),
                Math.max(0L, sec.getLong("guild-exp", 0L)),
                Math.max(0L, sec.getLong("fly-seconds", 0L)),
                Math.max(0.0, sec.getDouble("shop-boost-multiplier", 0.0)),
                Math.max(0, sec.getInt("shop-boost-minutes", 0)),
                new ArrayList<>(sec.getStringList("items")),
                new ArrayList<>(sec.getStringList("commands"))
        );
    }

    /*
     * Formats a concise single-line summary of a reward bundle for headers and tooltips.
     */
    public @NotNull String formatSummaryLines(@NotNull Player player, @NotNull DailyRewardDefinition reward) {
        CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
        List<String> parts = new ArrayList<>();
        if (reward.money() > 0.0) {
            parts.add("Money <green>" + primary.format(reward.money()) + "</green>");
        }
        if (reward.levelExp() > 0L) {
            parts.add("Level EXP <aqua>+" + reward.levelExp() + "</aqua>");
        }
        if (reward.guildExp() > 0L && plugin.getGuildManager().getPlayerGuild(player.getUniqueId()) != null) {
            parts.add("Guild EXP <gold>+" + reward.guildExp() + "</gold>");
        }
        if (reward.flySeconds() > 0L) {
            parts.add("Fly <yellow>+" + TextUtil.formatDuration(reward.flySeconds()) + "</yellow>");
        }
        if (reward.shopBoostMultiplier() > 1.0 && reward.shopBoostMinutes() > 0) {
            parts.add("Boost <light_purple>" + reward.shopBoostMultiplier() + "x (" + reward.shopBoostMinutes() + "m)</light_purple>");
        }
        StringBuilder sb = new StringBuilder();
        if (!parts.isEmpty()) {
            sb.append("<gray>").append(String.join(", ", parts)).append("</gray>");
        }
        String itemsReadable = reward.formatItemsReadable();
        if (!itemsReadable.isEmpty()) {
            if (!sb.isEmpty()) {
                sb.append("\n");
            }
            sb.append("<white>").append(TextUtil.escape(itemsReadable)).append("</white>");
        }
        return sb.toString();
    }

    /*
     * Loads all stored monthly attendance records asynchronously from hn_daily_rewards.
     */
    private void loadAllAsync() {
        db.executeAsync(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("SELECT * FROM " + db.getPrefix() + "daily_rewards");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    UUID uuid = UUID.fromString(rs.getString("player_uuid"));
                    String ym = Objects.requireNonNullElse(rs.getString("year_month"), getCurrentYearMonth());
                    PlayerDailyData data = new PlayerDailyData(uuid, ym);
                    data.loadClaimedDays(rs.getString("claimed_days"));
                    data.loadClaimedMilestones(rs.getString("claimed_milestones"));
                    data.setCurrentStreak(rs.getInt("current_streak"));
                    data.setLastClaimDate(rs.getString("last_claim_date"));
                    cache.put(uuid, data);
                }
            }
        });
    }

    /*
     * Persists a player's monthly attendance record asynchronously to hn_daily_rewards.
     */
    private void saveAsync(@NotNull PlayerDailyData data) {
        db.executeAsync(conn -> upsert(conn, data));
    }

    /*
     * Performs a cross-dialect SQLite/MySQL upsert for hn_daily_rewards.
     */
    private void upsert(@NotNull Connection conn, @NotNull PlayerDailyData data) throws SQLException {
        String sql = db.isMysql()
                ? """
                INSERT INTO %sdaily_rewards (
                    player_uuid, year_month, claimed_days, claimed_milestones, current_streak, last_claim_date
                ) VALUES (?, ?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE
                    year_month=VALUES(year_month),
                    claimed_days=VALUES(claimed_days),
                    claimed_milestones=VALUES(claimed_milestones),
                    current_streak=VALUES(current_streak),
                    last_claim_date=VALUES(last_claim_date)
                """.formatted(db.getPrefix())
                : """
                INSERT OR REPLACE INTO %sdaily_rewards (
                    player_uuid, year_month, claimed_days, claimed_milestones, current_streak, last_claim_date
                ) VALUES (?, ?, ?, ?, ?, ?)
                """.formatted(db.getPrefix());
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, data.getPlayerUuid().toString());
            ps.setString(2, data.getYearMonth());
            ps.setString(3, data.serializeClaimedDays());
            ps.setString(4, data.serializeClaimedMilestones());
            ps.setInt(5, data.getCurrentStreak());
            ps.setString(6, data.getLastClaimDate());
            ps.executeUpdate();
        }
    }
}
