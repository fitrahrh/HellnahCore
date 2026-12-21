package com.harukiyu.hellnahcore.jobs;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.database.DatabaseManager;
import com.harukiyu.hellnahcore.economy.CurrencyDefinition;
import com.harukiyu.hellnahcore.enchant.CustomEnchantData;
import com.harukiyu.hellnahcore.enchant.EnchantGroup;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.message.MessageStatus;
import com.harukiyu.hellnahcore.util.TextUtil;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.text.DecimalFormat;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Level;

/*
 * Central engine for the HellnahCore Jobs system (60 professions across 6 categories).
 * Supports freeze-on-leave progress preservation, in-game per-group & per-player job slot limits,
 * Prestige Income/XP boosts, Daily Job Contracts, temporary Job Boost events, BossBar HUD,
 * anti-exploit safeguards, and batched SQL persistence.
 */
public final class JobsManager {

    private static final ZoneId ZONE = ZoneId.of("Asia/Jakarta");
    private static final DecimalFormat NUM_FMT = new DecimalFormat("#,##0");
    private static final int MAX_PLACED_TRACKED = 60_000;

    /*
     * Structured feedback record returned by job join/leave/prestige actions for Dialog UI banners.
     */
    public record ActionResult(boolean success, @NotNull String messageMiniMessage) {
    }

    /*
     * Leaderboard row for top job rankings.
     */
    public record LeaderboardEntry(@NotNull UUID playerUuid,
                                   @NotNull String playerName,
                                   @NotNull String jobId,
                                   int prestige,
                                   int level,
                                   double xp) {
    }

    private record ActiveBossBar(@NotNull BossBar bar, long expiresAtMs) {
    }

    private final HellnahCore plugin;
    private final DatabaseManager db;
    private final Map<String, JobDefinition> catalog = new LinkedHashMap<>();
    private final Map<UUID, PlayerJobsProfile> profiles = new ConcurrentHashMap<>();
    private final Map<UUID, ActiveBossBar> activeBossBars = new ConcurrentHashMap<>();
    private final Set<String> placedBlocks = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final Map<String, Integer> groupSlots = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> playerSlots = new ConcurrentHashMap<>();
    private final Set<String> disabledWorlds = new HashSet<>();
    private final Set<Integer> broadcastMilestones = new HashSet<>();

    private volatile List<LeaderboardEntry> globalLeaderboard = List.of();
    private volatile Map<String, List<LeaderboardEntry>> leaderboardsByJob = Map.of();
    private ScheduledTask tickerTask;
    private int tickCounter = 0;

    private boolean enabled = true;
    private int defaultMaxJobs = 1;
    private long leaveCooldownSeconds = 600L;

    private double prestigeIncomeBonusPct = 15.0;
    private double prestigeXpBonusPct = 15.0;
    private double prestigeCostBase = 25000.0;
    private boolean prestigeGrantRandomBook = true;

    private double guildIncomeBonusPct = 5.0;
    private double leveledMobBonusPerLevelPct = 1.0;
    private boolean customFishRarityBonus = true;

    private boolean trackPlacedBlocks = true;
    private boolean ignoreSilkTouchOres = true;
    private double spawnerMobMultiplier = 0.25;
    private double globalIncomeScale = 0.50;
    private double maxMoneyPerMinute = 1200.0;
    private double maxMoneyPerDay = 15000.0;
    private boolean ignoreCreative = true;

    private boolean contractsEnabled = true;
    private int dailyContractCount = 2;
    private double contractMoneyMin = 400.0;
    private double contractMoneyMax = 1200.0;
    private double contractXpMin = 250.0;
    private double contractXpMax = 750.0;
    private long contractLevelExpReward = 60L;

    private boolean bossBarEnabled = true;
    private long bossBarDurationMs = 4000L;
    private boolean broadcastEnabled = true;

    private volatile double activeBoostMultiplier = 1.0;
    private volatile long activeBoostExpiresMs = 0L;

    /*
     * Initializes the Jobs manager, loads config & 60-job catalog, and starts background ticks.
     */
    public JobsManager(@NotNull HellnahCore plugin, @NotNull DatabaseManager db) {
        this.plugin = plugin;
        this.db = db;
        reload();
        startTicker();
    }

    /*
     * Reloads jobs.yml and jobs-catalog.yml from disk.
     */
    public synchronized void reload() {
        disabledWorlds.clear();
        broadcastMilestones.clear();
        groupSlots.clear();
        playerSlots.clear();
        catalog.clear();

        File cfgFile = new File(plugin.getDataFolder(), "jobs.yml");
        if (!cfgFile.exists()) {
            plugin.saveResource("jobs.yml", false);
        }
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(cfgFile);
        this.enabled = cfg.getBoolean("enabled", true);
        this.defaultMaxJobs = Math.max(1, cfg.getInt("default-max-jobs", 1));
        this.leaveCooldownSeconds = Math.max(0L, cfg.getLong("leave-cooldown-seconds", 600L));

        ConfigurationSection gs = cfg.getConfigurationSection("group-slots");
        if (gs != null) {
            for (String g : gs.getKeys(false)) {
                int slots = gs.getInt(g, 0);
                if (slots > 0) {
                    groupSlots.put(g.toLowerCase(Locale.ROOT), slots);
                }
            }
        }
        ConfigurationSection ps = cfg.getConfigurationSection("player-slots");
        if (ps != null) {
            for (String uuidKey : ps.getKeys(false)) {
                int slots = ps.getInt(uuidKey, 0);
                if (slots > 0) {
                    try {
                        playerSlots.put(UUID.fromString(uuidKey), slots);
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }
        }

        this.prestigeIncomeBonusPct = Math.max(0.0, cfg.getDouble("prestige.income-bonus-percent-per-prestige", 15.0));
        this.prestigeXpBonusPct = Math.max(0.0, cfg.getDouble("prestige.xp-bonus-percent-per-prestige", 15.0));
        this.prestigeCostBase = Math.max(0.0, cfg.getDouble("prestige.cost-base", 25000.0));
        this.prestigeGrantRandomBook = cfg.getBoolean("prestige.grant-random-enchant-book", true);

        this.guildIncomeBonusPct = Math.max(0.0, cfg.getDouble("synergy.guild-income-bonus-percent", 5.0));
        this.leveledMobBonusPerLevelPct = Math.max(0.0, cfg.getDouble("synergy.leveled-mob-bonus-per-level-percent", 1.0));
        this.customFishRarityBonus = cfg.getBoolean("synergy.custom-fish-rarity-bonus", true);

        this.trackPlacedBlocks = cfg.getBoolean("anti-exploit.track-placed-blocks", true);
        this.ignoreSilkTouchOres = cfg.getBoolean("anti-exploit.ignore-silk-touch-ores", true);
        this.spawnerMobMultiplier = Math.max(0.0, cfg.getDouble("anti-exploit.spawner-mob-multiplier", 0.25));
        this.globalIncomeScale = Math.max(0.05, Math.min(3.0, cfg.getDouble("anti-exploit.global-income-scale", 0.50)));
        this.maxMoneyPerMinute = Math.max(0.0, cfg.getDouble("anti-exploit.max-money-per-minute", 1200.0));
        this.maxMoneyPerDay = Math.max(0.0, cfg.getDouble("anti-exploit.max-money-per-day", 15000.0));
        this.ignoreCreative = cfg.getBoolean("anti-exploit.ignore-creative", true);

        this.contractsEnabled = cfg.getBoolean("contracts.enabled", true);
        this.dailyContractCount = Math.max(1, Math.min(5, cfg.getInt("contracts.daily-count", 2)));
        this.contractMoneyMin = Math.max(50.0, cfg.getDouble("contracts.money-reward-min", 400.0));
        this.contractMoneyMax = Math.max(contractMoneyMin, cfg.getDouble("contracts.money-reward-max", 1200.0));
        this.contractXpMin = Math.max(25.0, cfg.getDouble("contracts.xp-reward-min", 250.0));
        this.contractXpMax = Math.max(contractXpMin, cfg.getDouble("contracts.xp-reward-max", 750.0));
        this.contractLevelExpReward = Math.max(0L, cfg.getLong("contracts.level-exp-reward", 60L));

        this.bossBarEnabled = cfg.getBoolean("bossbar.enabled", true);
        this.bossBarDurationMs = Math.max(1000L, cfg.getLong("bossbar.duration-seconds", 4L) * 1000L);
        this.broadcastEnabled = cfg.getBoolean("broadcast.enabled", true);

        List<Integer> milestones = cfg.getIntegerList("broadcast.milestone-levels");
        if (milestones.isEmpty()) {
            broadcastMilestones.addAll(List.of(10, 25, 50, 75, 100));
        } else {
            broadcastMilestones.addAll(milestones);
        }
        for (String w : cfg.getStringList("disabled-worlds")) {
            disabledWorlds.add(w.toLowerCase(Locale.ROOT));
        }

        loadCatalog();
        refreshLeaderboardAsync();
    }

    /*
     * Loads all 60 profession definitions from jobs-catalog.yml.
     */
    private void loadCatalog() {
        File catFile = new File(plugin.getDataFolder(), "jobs-catalog.yml");
        if (!catFile.exists()) {
            plugin.saveResource("jobs-catalog.yml", false);
        }
        YamlConfiguration catCfg = YamlConfiguration.loadConfiguration(catFile);
        ConfigurationSection jobsSec = catCfg.getConfigurationSection("jobs");
        if (jobsSec == null) {
            return;
        }
        for (String jobId : jobsSec.getKeys(false)) {
            ConfigurationSection js = jobsSec.getConfigurationSection(jobId);
            if (js == null) {
                continue;
            }
            String normId = jobId.toLowerCase(Locale.ROOT);
            String color = js.getString("color", "<#FFD166>");
            String displayName = js.getString("display-name", color + capitalizeId(normId));
            String plainName = TextUtil.plain(TextUtil.parse(displayName)).trim();
            if (plainName.isEmpty()) {
                plainName = capitalizeId(normId);
            }
            List<String> desc = js.getStringList("description");
            Material icon = Material.matchMaterial(js.getString("icon", "IRON_PICKAXE"));
            if (icon == null || icon.isAir()) {
                icon = Material.IRON_PICKAXE;
            }
            JobCategory category = JobCategory.fromRaw(js.getString("category", "CRAFTING"));
            int maxLvl = js.getInt("max-level", 100);
            int maxPrestige = js.getInt("max-prestige", 5);
            int prestigeReq = js.getInt("prestige-level-requirement", maxLvl);
            double baseXp = js.getDouble("xp-formula.base", 100.0);
            double multXp = js.getDouble("xp-formula.multiplier", 1.12);

            Map<String, Map<String, JobDefinition.ActionPayout>> actionsMap = new LinkedHashMap<>();
            ConfigurationSection actionsSec = js.getConfigurationSection("actions");
            if (actionsSec != null) {
                for (String actCat : actionsSec.getKeys(false)) {
                    ConfigurationSection targetSec = actionsSec.getConfigurationSection(actCat);
                    if (targetSec == null) {
                        continue;
                    }
                    Map<String, JobDefinition.ActionPayout> entries = new LinkedHashMap<>();
                    for (String targetKey : targetSec.getKeys(false)) {
                        ConfigurationSection valSec = targetSec.getConfigurationSection(targetKey);
                        if (valSec != null) {
                            double xp = Math.max(0.0, valSec.getDouble("xp", 0.0));
                            double money = Math.max(0.0, valSec.getDouble("money", 0.0));
                            if (xp > 0.0 || money > 0.0) {
                                entries.put(targetKey.toUpperCase(Locale.ROOT), new JobDefinition.ActionPayout(xp, money));
                            }
                        }
                    }
                    if (!entries.isEmpty()) {
                        actionsMap.put(actCat.toLowerCase(Locale.ROOT), entries);
                    }
                }
            }

            Map<Integer, Double> rewardsMap = new HashMap<>();
            ConfigurationSection rewSec = js.getConfigurationSection("rewards");
            if (rewSec != null) {
                for (String lvlKey : rewSec.getKeys(false)) {
                    try {
                        int lvl = Integer.parseInt(lvlKey.trim());
                        double money = rewSec.getDouble(lvlKey + ".money", 0.0);
                        if (money > 0.0) {
                            rewardsMap.put(lvl, money);
                        }
                    } catch (NumberFormatException ignored) {
                    }
                }
            }

            catalog.put(normId, new JobDefinition(
                    normId, displayName, plainName, desc, icon, color, category,
                    maxLvl, maxPrestige, prestigeReq, baseXp, multXp, actionsMap, rewardsMap
            ));
        }
    }

    /*
     * Persists dynamic slot settings (group-slots & player-slots) back to jobs.yml.
     */
    public synchronized void saveSlotSettings() {
        File cfgFile = new File(plugin.getDataFolder(), "jobs.yml");
        YamlConfiguration cfg = cfgFile.exists() ? YamlConfiguration.loadConfiguration(cfgFile) : new YamlConfiguration();
        cfg.set("default-max-jobs", defaultMaxJobs);
        cfg.set("group-slots", null);
        for (Map.Entry<String, Integer> e : groupSlots.entrySet()) {
            cfg.set("group-slots." + e.getKey(), e.getValue());
        }
        cfg.set("player-slots", null);
        for (Map.Entry<UUID, Integer> e : playerSlots.entrySet()) {
            cfg.set("player-slots." + e.getKey().toString(), e.getValue());
        }
        try {
            cfg.save(cfgFile);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.WARNING, "Failed to save jobs.yml", ex);
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    public boolean isIgnoreCreative() {
        return ignoreCreative;
    }

    public boolean isIgnoreSilkTouchOres() {
        return ignoreSilkTouchOres;
    }

    public double getSpawnerMobMultiplier() {
        return spawnerMobMultiplier;
    }

    public double getLeveledMobBonusPerLevelPct() {
        return leveledMobBonusPerLevelPct;
    }

    public boolean isCustomFishRarityBonus() {
        return customFishRarityBonus;
    }

    public double getPrestigeIncomeBonusPct() {
        return prestigeIncomeBonusPct;
    }

    public double getPrestigeXpBonusPct() {
        return prestigeXpBonusPct;
    }

    public double getPrestigeCost(int nextPrestigeLevel) {
        return Math.max(0.0, prestigeCostBase * Math.max(1, nextPrestigeLevel));
    }

    public double getMaxMoneyPerDay() {
        return maxMoneyPerDay;
    }

    public double getPlayerEarnedToday(@NotNull UUID uuid) {
        return getProfile(uuid).getEarnedToday(LocalDate.now(ZONE));
    }

    public boolean isWorldDisabled(@NotNull String worldName) {
        return disabledWorlds.contains(worldName.toLowerCase(Locale.ROOT));
    }

    public @NotNull Collection<JobDefinition> getAllJobs() {
        return Collections.unmodifiableCollection(catalog.values());
    }

    public @Nullable JobDefinition getJob(@Nullable String jobId) {
        if (jobId == null || jobId.isBlank()) {
            return null;
        }
        return catalog.get(jobId.trim().toLowerCase(Locale.ROOT));
    }

    /*
     * Returns all professions belonging to a given UI category sorted alphabetically.
     */
    public @NotNull List<JobDefinition> getJobsByCategory(@NotNull JobCategory category) {
        List<JobDefinition> list = new ArrayList<>();
        for (JobDefinition def : catalog.values()) {
            if (def.getCategory() == category) {
                list.add(def);
            }
        }
        list.sort(Comparator.comparing(JobDefinition::getPlainName));
        return list;
    }

    public @NotNull PlayerJobsProfile getProfile(@NotNull UUID uuid) {
        return profiles.computeIfAbsent(uuid, PlayerJobsProfile::new);
    }

    /*
     * Resolves the effective maximum concurrent jobs for a player:
     * Per-player override > max(defaultMaxJobs, LuckPerms group override, hellnah.jobs.slots.<n> permission).
     */
    public int getMaxJobsForPlayer(@NotNull Player player) {
        Integer explicit = playerSlots.get(player.getUniqueId());
        if (explicit != null && explicit > 0) {
            return explicit;
        }
        int best = defaultMaxJobs;
        String group = plugin.getPermissionService().resolveGroupName(player);
        if (group != null && !group.isBlank()) {
            Integer groupVal = groupSlots.get(group.toLowerCase(Locale.ROOT));
            if (groupVal != null && groupVal > best) {
                best = groupVal;
            }
        }
        for (int n = 10; n >= 2; n--) {
            if (player.hasPermission("hellnah.jobs.slots." + n)) {
                best = Math.max(best, n);
                break;
            }
        }
        return best;
    }

    /*
     * Resolves max jobs for an offline player UUID (for PlaceholderAPI).
     */
    public int getMaxJobsForUuid(@NotNull UUID uuid) {
        Player online = Bukkit.getPlayer(uuid);
        if (online != null) {
            return getMaxJobsForPlayer(online);
        }
        Integer explicit = playerSlots.get(uuid);
        if (explicit != null && explicit > 0) {
            return explicit;
        }
        String group = plugin.getPermissionService().resolveGroupName(uuid);
        if (group != null && !group.isBlank()) {
            Integer gVal = groupSlots.get(group.toLowerCase(Locale.ROOT));
            if (gVal != null && gVal > defaultMaxJobs) {
                return gVal;
            }
        }
        return defaultMaxJobs;
    }

    /*
     * Configures max job slots for a LuckPerms group in-game (<= 0 removes override).
     */
    public void setGroupSlots(@NotNull String groupName, int slots) {
        String key = groupName.trim().toLowerCase(Locale.ROOT);
        if (slots <= 0) {
            groupSlots.remove(key);
        } else {
            groupSlots.put(key, Math.min(60, slots));
        }
        saveSlotSettings();
    }

    /*
     * Configures max job slots for a specific player UUID in-game (<= 0 removes override).
     */
    public void setPlayerSlots(@NotNull UUID uuid, int slots) {
        if (slots <= 0) {
            playerSlots.remove(uuid);
        } else {
            playerSlots.put(uuid, Math.min(60, slots));
        }
        saveSlotSettings();
    }

    public @NotNull Map<String, Integer> getGroupSlotsMap() {
        return Collections.unmodifiableMap(groupSlots);
    }

    public @NotNull Map<UUID, Integer> getPlayerSlotsMap() {
        return Collections.unmodifiableMap(playerSlots);
    }

    /*
     * Starts a server-wide temporary Job Income & XP Boost event.
     */
    public void startGlobalBoost(double multiplier, int durationMinutes) {
        this.activeBoostMultiplier = Math.max(1.0, Math.min(5.0, multiplier));
        this.activeBoostExpiresMs = System.currentTimeMillis() + (Math.max(1, durationMinutes) * 60_000L);
        for (Player p : Bukkit.getOnlinePlayers()) {
            boolean indo = isIndonesian(p);
            String msg = indo
                    ? "Event <#FFD166>Job Boost " + String.format(Locale.US, "%.2gx", activeBoostMultiplier)
                    + "</#FFD166> aktif selama <#55FF55>" + durationMinutes + " menit</#55FF55>!"
                    : "Server <#FFD166>Job Boost " + String.format(Locale.US, "%.2gx", activeBoostMultiplier)
                    + "</#FFD166> is now active for <#55FF55>" + durationMinutes + " minutes</#55FF55>!";
            plugin.getMessageService().sendStatus(p, MessageStatus.SUCCESS, msg);
        }
    }

    public double getActiveGlobalBoostMultiplier() {
        if (activeBoostMultiplier > 1.0 && System.currentTimeMillis() < activeBoostExpiresMs) {
            return activeBoostMultiplier;
        }
        return 1.0;
    }

    public long getActiveGlobalBoostRemainingSeconds() {
        long rem = activeBoostExpiresMs - System.currentTimeMillis();
        return rem > 0L ? (rem / 1000L) : 0L;
    }

    /*
     * Loads a player's active and frozen job records asynchronously from SQL on join.
     */
    public void loadPlayer(@NotNull Player player) {
        UUID uuid = player.getUniqueId();
        PlayerJobsProfile profile = getProfile(uuid);
        db.executeAsync(conn -> {
            String sql = "SELECT job_id, job_level, job_xp, prestige, active, total_earned FROM "
                    + db.getPrefix() + "player_jobs WHERE player_uuid = ?";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        String jobId = rs.getString("job_id");
                        if (catalog.containsKey(jobId)) {
                            profile.putLoadedProgress(new PlayerJobProgress(
                                    jobId,
                                    rs.getInt("job_level"),
                                    rs.getDouble("job_xp"),
                                    rs.getInt("prestige"),
                                    rs.getBoolean("active"),
                                    rs.getDouble("total_earned")
                            ));
                        }
                    }
                }
            }
            ensureDailyContracts(profile);
        });
    }

    /*
     * Flushes dirty player job progress and cleans up BossBar on quit.
     */
    public void saveAndCleanupPlayer(@NotNull Player player) {
        UUID uuid = player.getUniqueId();
        hideBossBar(player);
        PlayerJobsProfile profile = profiles.get(uuid);
        if (profile != null && profile.isDirty()) {
            saveProfileAsync(profile);
        }
    }

    /*
     * Saves all job records for a profile asynchronously.
     */
    public void saveProfileAsync(@NotNull PlayerJobsProfile profile) {
        profile.clearDirty();
        db.executeAsync(conn -> saveProfileInternal(conn, profile));
    }

    /*
     * Upserts all active and frozen job rows for a player into hn_player_jobs.
     */
    private void saveProfileInternal(@NotNull Connection conn, @NotNull PlayerJobsProfile profile) throws SQLException {
        String table = db.getPrefix() + "player_jobs";
        String sql = db.isMysql()
                ? "INSERT INTO " + table + " (player_uuid, job_id, job_level, job_xp, prestige, active, total_earned, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE "
                + "job_level = VALUES(job_level), job_xp = VALUES(job_xp), prestige = VALUES(prestige), "
                + "active = VALUES(active), total_earned = VALUES(total_earned), updated_at = VALUES(updated_at)"
                : "INSERT OR REPLACE INTO " + table + " (player_uuid, job_id, job_level, job_xp, prestige, active, total_earned, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)";
        long now = System.currentTimeMillis();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (PlayerJobProgress jp : profile.getAllProgress()) {
                ps.setString(1, profile.getPlayerUuid().toString());
                ps.setString(2, jp.getJobId());
                ps.setInt(3, jp.getLevel());
                ps.setDouble(4, jp.getXp());
                ps.setInt(5, jp.getPrestige());
                ps.setBoolean(6, jp.isActive());
                ps.setDouble(7, jp.getTotalEarned());
                ps.setLong(8, now);
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    /*
     * Joins a profession. Resumes frozen progress if previously joined, or starts fresh at Level 1.
     */
    public @NotNull ActionResult joinJob(@NotNull Player player, @NotNull String jobId) {
        boolean indo = isIndonesian(player);
        JobDefinition def = getJob(jobId);
        if (def == null) {
            return new ActionResult(false, "<#FF5555>" + (indo ? "Job tidak ditemukan." : "Job not found.") + "</#FF5555>");
        }
        PlayerJobsProfile profile = getProfile(player.getUniqueId());
        if (profile.isActiveIn(def.getId())) {
            return new ActionResult(false, "<#FFD166>" + (indo ? "Kamu sudah aktif di job ini." : "You are already active in this job.") + "</#FFD166>");
        }
        int maxSlots = getMaxJobsForPlayer(player);
        if (profile.getActiveJobCount() >= maxSlots) {
            return new ActionResult(false, "<#FF5555>" + (indo
                    ? "Slot job penuh (" + profile.getActiveJobCount() + "/" + maxSlots + "). Keluar dari job aktif terlebih dahulu."
                    : "Job slots full (" + profile.getActiveJobCount() + "/" + maxSlots + "). Leave an active job first.") + "</#FF5555>");
        }

        PlayerJobProgress existing = profile.getProgress(def.getId());
        boolean resumed;
        if (existing != null) {
            existing.setActive(true);
            profile.markDirty();
            resumed = true;
        } else {
            profile.putProgress(new PlayerJobProgress(def.getId(), 1, 0.0, 0, true, 0.0));
            resumed = false;
        }
        saveProfileAsync(profile);
        ensureDailyContracts(profile);
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.25f);

        String msg;
        if (resumed) {
            msg = indo
                    ? "<#55FF55>Kembali bekerja sebagai " + def.getDisplayName() + " <#55FF55>(melanjutkan Lv." + existing.getLevel()
                    + (existing.getPrestige() > 0 ? " P" + existing.getPrestige() : "") + ")!</#55FF55>"
                    : "<#55FF55>Resumed " + def.getDisplayName() + " <#55FF55>at saved Lv." + existing.getLevel()
                    + (existing.getPrestige() > 0 ? " P" + existing.getPrestige() : "") + "!</#55FF55>";
        } else {
            msg = indo
                    ? "<#55FF55>Berhasil bergabung ke job " + def.getDisplayName() + " <#55FF55>(Lv.1)!</#55FF55>"
                    : "<#55FF55>Joined " + def.getDisplayName() + " <#55FF55>at Lv.1!</#55FF55>";
        }
        return new ActionResult(true, msg);
    }

    /*
     * Leaves an active profession, freezing and preserving its Level, XP, and Prestige for future return.
     */
    public @NotNull ActionResult leaveJob(@NotNull Player player, @NotNull String jobId) {
        boolean indo = isIndonesian(player);
        JobDefinition def = getJob(jobId);
        if (def == null) {
            return new ActionResult(false, "<#FF5555>" + (indo ? "Job tidak ditemukan." : "Job not found.") + "</#FF5555>");
        }
        PlayerJobsProfile profile = getProfile(player.getUniqueId());
        PlayerJobProgress progress = profile.getProgress(def.getId());
        if (progress == null || !progress.isActive()) {
            return new ActionResult(false, "<#FF5555>" + (indo ? "Kamu tidak sedang aktif di job ini." : "You are not active in this job.") + "</#FF5555>");
        }

        if (leaveCooldownSeconds > 0L && !plugin.getPermissionService().isAdminOrAbove(player)) {
            long elapsedSec = (System.currentTimeMillis() - profile.getLastLeaveMs()) / 1000L;
            if (elapsedSec < leaveCooldownSeconds) {
                long rem = leaveCooldownSeconds - elapsedSec;
                return new ActionResult(false, "<#FFD166>" + (indo
                        ? "Tunggu " + TextUtil.formatDuration(rem) + " sebelum ganti job lagi."
                        : "Wait " + TextUtil.formatDuration(rem) + " before switching jobs again.") + "</#FFD166>");
            }
        }

        progress.setActive(false);
        profile.setLastLeaveMs(System.currentTimeMillis());
        profile.markDirty();
        saveProfileAsync(profile);
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.85f);

        String msg = indo
                ? "<#FFD166>Berhenti dari " + def.getDisplayName() + "<#FFD166>. Progress Lv." + progress.getLevel()
                + " dibekukan & tersimpan aman!</#FFD166>"
                : "<#FFD166>Left " + def.getDisplayName() + "<#FFD166>. Your Lv." + progress.getLevel()
                + " progress is frozen & safely preserved!</#FFD166>";
        return new ActionResult(true, msg);
    }

    /*
     * Prestiges a maxed active job (+15% permanent Income & XP boost per prestige + money & Random Enchant Book).
     */
    public @NotNull ActionResult prestigeJob(@NotNull Player player, @NotNull String jobId) {
        boolean indo = isIndonesian(player);
        JobDefinition def = getJob(jobId);
        if (def == null) {
            return new ActionResult(false, "<#FF5555>" + (indo ? "Job tidak ditemukan." : "Job not found.") + "</#FF5555>");
        }
        PlayerJobsProfile profile = getProfile(player.getUniqueId());
        PlayerJobProgress jp = profile.getProgress(def.getId());
        if (jp == null || !jp.isActive()) {
            return new ActionResult(false, "<#FF5555>" + (indo ? "Job harus aktif untuk Prestige." : "Job must be active to Prestige.") + "</#FF5555>");
        }
        if (jp.getPrestige() >= def.getMaxPrestige()) {
            return new ActionResult(false, "<#FFD166>" + (indo ? "Job ini sudah mencapai Prestige maksimal!" : "This job is already at max Prestige!") + "</#FFD166>");
        }
        if (jp.getLevel() < def.getPrestigeLevelRequirement()) {
            return new ActionResult(false, "<#FF5555>" + (indo
                    ? "Butuh Level " + def.getPrestigeLevelRequirement() + " untuk Prestige."
                    : "Requires Level " + def.getPrestigeLevelRequirement() + " to Prestige.") + "</#FF5555>");
        }

        int newPrestige = jp.getPrestige() + 1;
        CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
        double prestigeCost = getPrestigeCost(newPrestige);
        if (prestigeCost > 0.0) {
            if (!plugin.getEconomyManager().withdraw(player.getUniqueId(), player.getName(), primary.id(), prestigeCost)) {
                return new ActionResult(false, "<#FF5555>" + (indo
                        ? "Saldo tidak cukup untuk Prestige " + newPrestige + "! Butuh " + primary.format(prestigeCost) + "."
                        : "Insufficient balance for Prestige " + newPrestige + "! Required " + primary.format(prestigeCost) + ".") + "</#FF5555>");
            }
        }

        jp.setPrestige(newPrestige);
        jp.setLevel(1);
        jp.setXp(0.0);
        profile.markDirty();
        saveProfileAsync(profile);

        if (prestigeGrantRandomBook) {
            EnchantGroup bookGroup = switch (newPrestige) {
                case 1 -> EnchantGroup.RARE;
                case 2 -> EnchantGroup.EPIC;
                case 3 -> EnchantGroup.LEGENDARY;
                case 4 -> EnchantGroup.MYTHIC;
                default -> EnchantGroup.DIVINE;
            };
            ItemStack book = CustomEnchantData.createRandomBook(bookGroup, 1);
            Map<Integer, ItemStack> overflow = player.getInventory().addItem(book);
            for (ItemStack drop : overflow.values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), drop);
            }
        }

        player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 0.9f);
        player.showTitle(Title.title(
                TextUtil.parse("<#FFD166><bold>PRESTIGE " + newPrestige + "!</bold></#FFD166>"),
                TextUtil.parse(def.getDisplayName() + " <gray>(+" + (int) (newPrestige * prestigeIncomeBonusPct) + "% Income & XP)</gray>"),
                Title.Times.times(Duration.ofMillis(300), Duration.ofMillis(2500), Duration.ofMillis(600))
        ));

        if (broadcastEnabled) {
            for (Player online : Bukkit.getOnlinePlayers()) {
                plugin.getMessageService().sendStatus(online, MessageStatus.SUCCESS,
                        MessageService.hl(MessageStatus.SUCCESS, player.getName()) + " reached <#FFD166>Prestige "
                                + newPrestige + "</#FFD166> in " + def.getDisplayName() + "!");
            }
        }

        String msg = indo
                ? "<#FFD166>Selamat! " + def.getDisplayName() + " naik ke Prestige " + newPrestige
                + " (+" + (int) (newPrestige * prestigeIncomeBonusPct) + "% Gaji & XP + Random Book)!</#FFD166>"
                : "<#FFD166>Congratulations! " + def.getDisplayName() + " reached Prestige " + newPrestige
                + " (+" + (int) (newPrestige * prestigeIncomeBonusPct) + "% Income & XP + Random Book)!</#FFD166>";
        return new ActionResult(true, msg);
    }

    /*
     * Processes a player gameplay action across all matching active professions,
     * applying Prestige/Boost/Guild/Synergy multipliers, income caps, BossBar, and Daily Contracts.
     */
    public void processAction(@NotNull Player player,
                              @NotNull String actionCategory,
                              @NotNull String targetKey,
                              int count,
                              double extraMultiplier) {
        if (!enabled || count <= 0 || extraMultiplier <= 0.0) {
            return;
        }
        if (isWorldDisabled(player.getWorld().getName())) {
            return;
        }
        PlayerJobsProfile profile = getProfile(player.getUniqueId());
        List<PlayerJobProgress> activeJobs = profile.getActiveJobs();
        if (activeJobs.isEmpty()) {
            return;
        }

        ensureDailyContracts(profile);
        double globalBoost = getActiveGlobalBoostMultiplier();
        double guildBonus = plugin.getGuildManager().getPlayerGuild(player.getUniqueId()) != null
                ? (1.0 + (guildIncomeBonusPct / 100.0))
                : 1.0;
        CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
        String normCat = actionCategory.toLowerCase(Locale.ROOT);
        String normKey = targetKey.toUpperCase(Locale.ROOT);

        for (PlayerJobProgress jp : activeJobs) {
            JobDefinition def = catalog.get(jp.getJobId());
            if (def == null) {
                continue;
            }
            JobDefinition.ActionPayout payout = def.findAction(normCat, normKey);
            if (payout == null) {
                continue;
            }
            double prestigeXpMult = 1.0 + (jp.getPrestige() * (prestigeXpBonusPct / 100.0));
            double prestigeMoneyMult = 1.0 + (jp.getPrestige() * (prestigeIncomeBonusPct / 100.0));

            double gainedXp = payout.xp() * count * extraMultiplier * prestigeXpMult * globalBoost;
            double rawMoney = payout.money() * globalIncomeScale * count * extraMultiplier * prestigeMoneyMult * globalBoost * guildBonus;
            double minuteAllowed = profile.consumeAllowedMoney(rawMoney, maxMoneyPerMinute);
            LocalDate today = LocalDate.now(ZONE);
            double gainedMoney = profile.consumeAllowedDailyMoney(minuteAllowed, maxMoneyPerDay, today);
            if (maxMoneyPerDay > 0.0 && minuteAllowed > 0.0 && gainedMoney <= 0.0 && profile.markDailyCapNotifiedIfFirst(today)) {
                boolean indo = isIndonesian(player);
                plugin.getMessageService().sendStatus(player, MessageStatus.INFO, indo
                        ? "Batas gaji grinding harian (" + primary.format(maxMoneyPerDay) + ") tercapai! Job XP, Kontrak Harian & Milestone tetap berjalan normal."
                        : "Daily job grinding cap (" + primary.format(maxMoneyPerDay) + ") reached! Job XP, Daily Contracts & Milestones continue normally.");
            }

            if (gainedMoney > 0.0) {
                plugin.getEconomyManager().deposit(player.getUniqueId(), player.getName(), primary.id(), gainedMoney);
                jp.addEarned(gainedMoney);
            }
            if (gainedXp > 0.0) {
                addJobXp(player, profile, def, jp, gainedXp);
            }
            advanceContracts(player, profile, def, jp, normCat, normKey, count);
        }
    }

    /*
     * Adds XP to a player's job, processes level-ups, milestone rewards, and refreshes BossBar.
     */
    public void addJobXp(@NotNull Player player,
                         @NotNull PlayerJobsProfile profile,
                         @NotNull JobDefinition def,
                         @NotNull PlayerJobProgress jp,
                         double amount) {
        if (amount <= 0.0) {
            return;
        }
        profile.markDirty();
        boolean leveledUp = false;
        if (jp.getLevel() < def.getMaxLevel()) {
            double xp = jp.getXp() + amount;
            int guard = 0;
            while (jp.getLevel() < def.getMaxLevel() && guard++ < 200) {
                double needed = def.getXpRequired(jp.getLevel());
                if (xp < needed) {
                    break;
                }
                xp -= needed;
                jp.setLevel(jp.getLevel() + 1);
                leveledUp = true;
                onLevelUp(player, def, jp);
            }
            if (jp.getLevel() >= def.getMaxLevel()) {
                xp = 0.0;
            }
            jp.setXp(xp);
        }
        if (leveledUp) {
            saveProfileAsync(profile);
        }
        if (bossBarEnabled && profile.isBossBarEnabled()) {
            showProgressBossBar(player, def, jp);
        }
    }

    /*
     * Handles level-up sound, Title/Subtitle, milestone money payout, and optional broadcast.
     */
    private void onLevelUp(@NotNull Player player, @NotNull JobDefinition def, @NotNull PlayerJobProgress jp) {
        int lvl = jp.getLevel();
        boolean maxed = lvl >= def.getMaxLevel();
        CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
        double milestoneMoney = def.getMilestoneMoney(lvl);
        if (milestoneMoney > 0.0) {
            plugin.getEconomyManager().deposit(player.getUniqueId(), player.getName(), primary.id(), milestoneMoney);
            jp.addEarned(milestoneMoney);
        }

        player.playSound(player.getLocation(),
                maxed ? Sound.UI_TOAST_CHALLENGE_COMPLETE : Sound.ENTITY_PLAYER_LEVELUP,
                0.9f, maxed ? 1.0f : 1.2f);
        player.showTitle(Title.title(
                TextUtil.parse(maxed ? "<#FFD166><bold>MAX LEVEL!</bold></#FFD166>" : def.getDisplayName()),
                TextUtil.parse("<#55FF55>Level " + lvl + "/" + def.getMaxLevel() + "</#55FF55>"
                        + (milestoneMoney > 0.0 ? " <gray>(+" + primary.format(milestoneMoney) + ")</gray>" : "")),
                Title.Times.times(Duration.ofMillis(250), Duration.ofMillis(1800), Duration.ofMillis(500))
        ));

        if (broadcastEnabled && (maxed || broadcastMilestones.contains(lvl))) {
            for (Player online : Bukkit.getOnlinePlayers()) {
                plugin.getMessageService().sendStatus(online, MessageStatus.INFO,
                        MessageService.hl(MessageStatus.INFO, player.getName()) + " reached <#FFD166>Level "
                                + lvl + "</#FFD166> in " + def.getDisplayName() + "!");
            }
        }
    }

    /*
     * Advances matching Daily Job Contracts and pays bonus Money + Job XP upon completion.
     */
    private void advanceContracts(@NotNull Player player,
                                  @NotNull PlayerJobsProfile profile,
                                  @NotNull JobDefinition def,
                                  @NotNull PlayerJobProgress jp,
                                  @NotNull String actionCategory,
                                  @NotNull String targetKey,
                                  int delta) {
        if (!contractsEnabled) {
            return;
        }
        CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
        for (DailyJobContract c : profile.getDailyContracts()) {
            if (c.increment(def.getId(), actionCategory, targetKey, delta)) {
                plugin.getEconomyManager().deposit(player.getUniqueId(), player.getName(), primary.id(), c.getMoneyReward());
                jp.addEarned(c.getMoneyReward());
                addJobXp(player, profile, def, jp, c.getXpReward());
                if (contractLevelExpReward > 0L) {
                    plugin.getLevelManager().addExp(player, contractLevelExpReward, true);
                }
                player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.85f, 1.25f);
                boolean indo = isIndonesian(player);
                String msg = indo
                        ? "Kontrak Harian selesai (" + def.getDisplayName() + "): +"
                        + MessageService.hl(MessageStatus.SUCCESS, primary.format(c.getMoneyReward()))
                        + " & +" + NUM_FMT.format(c.getXpReward()) + " XP!"
                        : "Daily Contract completed (" + def.getDisplayName() + "): +"
                        + MessageService.hl(MessageStatus.SUCCESS, primary.format(c.getMoneyReward()))
                        + " & +" + NUM_FMT.format(c.getXpReward()) + " XP!";
                plugin.getMessageService().sendStatus(player, MessageStatus.SUCCESS, msg);
            }
        }
    }

    /*
     * Ensures the player has fresh Daily Job Contracts generated for today from their active professions.
     */
    public void ensureDailyContracts(@NotNull PlayerJobsProfile profile) {
        if (!contractsEnabled) {
            return;
        }
        LocalDate today = LocalDate.now(ZONE);
        if (today.equals(profile.getContractsDate()) && !profile.getDailyContracts().isEmpty()) {
            return;
        }
        List<PlayerJobProgress> active = profile.getActiveJobs();
        if (active.isEmpty()) {
            return;
        }
        List<DailyJobContract> generated = new ArrayList<>();
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        for (int i = 0; i < dailyContractCount; i++) {
            PlayerJobProgress pick = active.get(i % active.size());
            JobDefinition def = catalog.get(pick.getJobId());
            if (def == null || def.getActions().isEmpty()) {
                continue;
            }
            List<Map.Entry<String, Map<String, JobDefinition.ActionPayout>>> cats = new ArrayList<>(def.getActions().entrySet());
            Map.Entry<String, Map<String, JobDefinition.ActionPayout>> chosenCat = cats.get(rng.nextInt(cats.size()));
            List<String> keys = new ArrayList<>(chosenCat.getValue().keySet());
            if (keys.isEmpty()) {
                continue;
            }
            String target = keys.get(rng.nextInt(keys.size()));
            int reqAmt = switch (chosenCat.getKey()) {
                case "mob-kill" -> rng.nextInt(10, 26);
                case "fishing" -> rng.nextInt(6, 16);
                case "crafting", "smelting" -> rng.nextInt(12, 33);
                default -> rng.nextInt(24, 65);
            };
            double money = Math.round(rng.nextDouble(contractMoneyMin, contractMoneyMax + 1.0));
            double xp = Math.round(rng.nextDouble(contractXpMin, contractXpMax + 1.0));
            generated.add(new DailyJobContract(def.getId(), chosenCat.getKey(), target, reqAmt, money, xp));
        }
        if (!generated.isEmpty()) {
            profile.setDailyContracts(today, generated);
        }
    }

    /*
     * Displays or refreshes a temporary colored Adventure BossBar showing live Job XP progress.
     */
    private void showProgressBossBar(@NotNull Player player, @NotNull JobDefinition def, @NotNull PlayerJobProgress jp) {
        double needed = def.getXpRequired(jp.getLevel());
        float progress = jp.getLevel() >= def.getMaxLevel()
                ? 1.0f
                : (float) Math.max(0.0, Math.min(1.0, jp.getXp() / Math.max(1.0, needed)));
        int pct = Math.round(progress * 100.0f);
        String titleStr = def.getDisplayName() + " <gray>Lv." + jp.getLevel()
                + (jp.getPrestige() > 0 ? " <#FFD166>★" + jp.getPrestige() + "</#FFD166>" : "")
                + " <dark_gray>|</dark_gray> <white>" + NUM_FMT.format(Math.floor(jp.getXp()))
                + "/" + NUM_FMT.format(needed) + " XP</white> <dark_gray>(" + pct + "%)</dark_gray>";
        Component title = TextUtil.parse(titleStr);
        BossBar.Color barColor = switch (def.getCategory()) {
            case MINING -> BossBar.Color.BLUE;
            case FARMING -> BossBar.Color.GREEN;
            case COMBAT -> BossBar.Color.RED;
            case CRAFTING -> BossBar.Color.YELLOW;
            case EXPLORATION -> BossBar.Color.WHITE;
            case TRADING -> BossBar.Color.PURPLE;
        };

        ActiveBossBar existing = activeBossBars.get(player.getUniqueId());
        long expires = System.currentTimeMillis() + bossBarDurationMs;
        if (existing != null) {
            existing.bar().name(title);
            existing.bar().progress(progress);
            existing.bar().color(barColor);
            activeBossBars.put(player.getUniqueId(), new ActiveBossBar(existing.bar(), expires));
        } else {
            BossBar bar = BossBar.bossBar(title, progress, barColor, BossBar.Overlay.PROGRESS);
            player.showBossBar(bar);
            activeBossBars.put(player.getUniqueId(), new ActiveBossBar(bar, expires));
        }
    }

    private void hideBossBar(@NotNull Player player) {
        ActiveBossBar active = activeBossBars.remove(player.getUniqueId());
        if (active != null) {
            player.hideBossBar(active.bar());
        }
    }

    /*
     * Admin helper to directly set a player's level for a job.
     */
    public boolean setJobLevelAdmin(@NotNull Player target, @NotNull String jobId, int level) {
        JobDefinition def = getJob(jobId);
        if (def == null) {
            return false;
        }
        PlayerJobsProfile profile = getProfile(target.getUniqueId());
        PlayerJobProgress jp = profile.getProgress(def.getId());
        if (jp == null) {
            jp = new PlayerJobProgress(def.getId(), Math.max(1, Math.min(def.getMaxLevel(), level)), 0.0, 0, true, 0.0);
            profile.putProgress(jp);
        } else {
            jp.setLevel(Math.max(1, Math.min(def.getMaxLevel(), level)));
            jp.setXp(0.0);
            profile.markDirty();
        }
        saveProfileAsync(profile);
        return true;
    }

    /*
     * Admin helper to directly grant XP to a player's job.
     */
    public boolean addJobXpAdmin(@NotNull Player target, @NotNull String jobId, double amount) {
        JobDefinition def = getJob(jobId);
        if (def == null || amount <= 0.0) {
            return false;
        }
        PlayerJobsProfile profile = getProfile(target.getUniqueId());
        PlayerJobProgress jp = profile.getProgress(def.getId());
        if (jp == null) {
            return false;
        }
        addJobXp(target, profile, def, jp, amount);
        return true;
    }

    public @NotNull List<LeaderboardEntry> getGlobalLeaderboard() {
        return globalLeaderboard;
    }

    /*
     * Returns the top 10 leaderboard entries for a specific job ID, merged with live online progress.
     */
    public @NotNull List<LeaderboardEntry> getJobLeaderboard(@NotNull String jobId) {
        String normId = jobId.trim().toLowerCase(Locale.ROOT);
        Map<UUID, LeaderboardEntry> merged = new LinkedHashMap<>();
        List<LeaderboardEntry> cached = leaderboardsByJob.get(normId);
        if (cached != null) {
            for (LeaderboardEntry row : cached) {
                merged.put(row.playerUuid(), row);
            }
        }
        for (Player online : Bukkit.getOnlinePlayers()) {
            PlayerJobsProfile prof = profiles.get(online.getUniqueId());
            if (prof == null) {
                continue;
            }
            PlayerJobProgress jp = prof.getProgress(normId);
            if (jp != null) {
                merged.put(online.getUniqueId(), new LeaderboardEntry(
                        online.getUniqueId(), online.getName(), normId,
                        jp.getPrestige(), jp.getLevel(), jp.getXp()
                ));
            }
        }
        List<LeaderboardEntry> sorted = new ArrayList<>(merged.values());
        sorted.sort((a, b) -> {
            int cmp = Integer.compare(b.prestige(), a.prestige());
            if (cmp != 0) {
                return cmp;
            }
            cmp = Integer.compare(b.level(), a.level());
            if (cmp != 0) {
                return cmp;
            }
            return Double.compare(b.xp(), a.xp());
        });
        return sorted.size() > 10 ? sorted.subList(0, 10) : sorted;
    }

    /*
     * Asynchronously refreshes global and per-job top 10 leaderboards from SQL.
     */
    public void refreshLeaderboardAsync() {
        db.executeAsync(conn -> {
            List<LeaderboardEntry> globalRows = new ArrayList<>();
            Map<String, List<LeaderboardEntry>> byJob = new HashMap<>();
            String sql = "SELECT player_uuid, job_id, prestige, job_level, job_xp FROM " + db.getPrefix() + "player_jobs "
                    + "ORDER BY prestige DESC, job_level DESC, job_xp DESC";
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    try {
                        UUID u = UUID.fromString(rs.getString("player_uuid"));
                        String jId = rs.getString("job_id").toLowerCase(Locale.ROOT);
                        OfflinePlayer off = Bukkit.getOfflinePlayer(u);
                        String name = off.getName() != null ? off.getName() : u.toString().substring(0, 8);
                        LeaderboardEntry entry = new LeaderboardEntry(
                                u, name, jId,
                                rs.getInt("prestige"), rs.getInt("job_level"), rs.getDouble("job_xp")
                        );
                        if (globalRows.size() < 15) {
                            globalRows.add(entry);
                        }
                        List<LeaderboardEntry> jobList = byJob.computeIfAbsent(jId, k -> new ArrayList<>());
                        if (jobList.size() < 10) {
                            jobList.add(entry);
                        }
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }
            this.globalLeaderboard = Collections.unmodifiableList(globalRows);
            this.leaderboardsByJob = byJob;
        });
    }

    public void markPlacedBlock(@NotNull Block block) {
        if (!trackPlacedBlocks) {
            return;
        }
        if (placedBlocks.size() >= MAX_PLACED_TRACKED) {
            placedBlocks.clear();
        }
        placedBlocks.add(blockKey(block));
    }

    public boolean consumePlacedBlock(@NotNull Block block) {
        if (!trackPlacedBlocks) {
            return false;
        }
        return placedBlocks.remove(blockKey(block));
    }

    private static @NotNull String blockKey(@NotNull Block b) {
        return b.getWorld().getName() + ":" + b.getX() + ":" + b.getY() + ":" + b.getZ();
    }

    /*
     * Starts the 1-second background ticker for BossBar expiration, 60-second batched SQL flushes,
     * and 2-minute leaderboard refreshes.
     */
    private void startTicker() {
        tickerTask = Bukkit.getGlobalRegionScheduler().runAtFixedRate(plugin, task -> {
            tickCounter++;
            long now = System.currentTimeMillis();

            for (Map.Entry<UUID, ActiveBossBar> e : activeBossBars.entrySet()) {
                if (now >= e.getValue().expiresAtMs()) {
                    ActiveBossBar removed = activeBossBars.remove(e.getKey());
                    Player p = Bukkit.getPlayer(e.getKey());
                    if (p != null && p.isOnline() && removed != null) {
                        p.hideBossBar(removed.bar());
                    }
                }
            }

            if (tickCounter % 60 == 0) {
                for (PlayerJobsProfile profile : profiles.values()) {
                    if (profile.isDirty()) {
                        saveProfileAsync(profile);
                    }
                }
            }

            if (tickCounter % 120 == 0) {
                refreshLeaderboardAsync();
            }
        }, 20L, 20L);
    }

    /*
     * Stops ticker, hides all BossBars, and synchronously saves all dirty job profiles on disable.
     */
    public void shutdown() {
        if (tickerTask != null) {
            tickerTask.cancel();
            tickerTask = null;
        }
        for (Map.Entry<UUID, ActiveBossBar> e : activeBossBars.entrySet()) {
            Player p = Bukkit.getPlayer(e.getKey());
            if (p != null && p.isOnline()) {
                p.hideBossBar(e.getValue().bar());
            }
        }
        activeBossBars.clear();
        for (PlayerJobsProfile profile : profiles.values()) {
            if (profile.isDirty()) {
                profile.clearDirty();
                db.executeSync(conn -> saveProfileInternal(conn, profile));
            }
        }
        placedBlocks.clear();
    }

    public boolean isIndonesian(@NotNull Player player) {
        return plugin.getLanguageManager().getEffectiveLanguage(player).code().toLowerCase(Locale.ROOT).startsWith("id");
    }

    private static @NotNull String capitalizeId(@NotNull String id) {
        String[] parts = id.split("_");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) {
                continue;
            }
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
        }
        return sb.toString();
    }
}
