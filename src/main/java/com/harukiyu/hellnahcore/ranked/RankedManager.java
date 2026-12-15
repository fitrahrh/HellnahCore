package com.harukiyu.hellnahcore.ranked;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.database.DatabaseManager;
import com.harukiyu.hellnahcore.economy.CurrencyDefinition;
import com.harukiyu.hellnahcore.guild.Guild;
import com.harukiyu.hellnahcore.util.TextUtil;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.BlockState;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/*
 * Central automated PvP Ranked & Guild Ranked arena engine modeled after Gladiator:
 * manages multi-arenas, automated WIB schedules, first-come-first-served dynamic per-guild
 * member slot locking, Vanilla/Own kit modes, shrinking playzones, RP scoring, and SQL leaderboards.
 */
public final class RankedManager {

    /*
     * Persisted solo PvP Ranked statistics row.
     */
    public record PlayerRankedStats(@NotNull UUID uuid, @NotNull String name, int rp, int wins, int kills, int deaths, int matches) {
    }

    /*
     * Persisted Guild Ranked statistics row.
     */
    public record GuildRankedStats(@NotNull UUID guildId, @NotNull String name, @NotNull String tag,
                                   int rp, int wins, int kills, int deaths, int matches) {
    }

    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    private final HellnahCore plugin;
    private final DatabaseManager db;
    private final File configFile;
    private final File arenasFile;

    private final Map<String, RankedArena> arenas = new LinkedHashMap<>();
    private final Map<String, RankedSchedule> schedules = new LinkedHashMap<>();
    private final Map<UUID, String> selectedEditArena = new ConcurrentHashMap<>();
    private final Map<UUID, PlayerRankedStats> playerStats = new ConcurrentHashMap<>();
    private final Map<UUID, GuildRankedStats> guildStats = new ConcurrentHashMap<>();

    private boolean enabled = true;
    private ZoneId zoneId = ZoneId.of("Asia/Jakarta");
    private int lobbySeconds = 60;
    private int countdownSeconds = 10;
    private int minPlayersPvp = 2;
    private int minGuildsRanked = 2;
    private int defaultMaxPerGuild = 4;
    private boolean dynamicGuildCap = true;
    private int dynamicGuildMinCap = 2;
    private int borderShrinkStartSeconds = 30;
    private int borderShrinkDurationSeconds = 240;
    private double borderDamagePerSecond = 2.0;
    private String defaultArenaId = "default";

    private int startingRp = 1000;
    private int rpPerKill = 8;
    private int rpWinBonus = 40;
    private int rpTop3Bonus = 18;
    private int rpDeathPenalty = 10;
    private double rewardMoneyWinner = 2500.0;
    private double rewardMoneyTop3 = 1000.0;
    private long rewardLevelExpWinner = 250L;
    private long rewardGuildExpWinner = 500L;

    private Material kitHelmet = Material.DIAMOND_HELMET;
    private Material kitChest = Material.DIAMOND_CHESTPLATE;
    private Material kitLegs = Material.DIAMOND_LEGGINGS;
    private Material kitBoots = Material.DIAMOND_BOOTS;
    private final List<ItemStack> kitItems = new ArrayList<>();

    private @Nullable RankedSession activeSession;
    private @Nullable BukkitTask tickerTask;
    private String lastTriggeredMinuteKey = "";

    /*
     * Initializes RankedManager, loads YAML configs/arenas/SQL stats, and starts the 1-second scheduler loop.
     */
    public RankedManager(@NotNull HellnahCore plugin, @NotNull DatabaseManager db) {
        this.plugin = plugin;
        this.db = db;
        this.configFile = new File(plugin.getDataFolder(), "ranked.yml");
        this.arenasFile = new File(plugin.getDataFolder(), "ranked-arenas.yml");
        reload();
        loadStatsAsync();
        this.tickerTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 20L);
    }

    /*
     * Reloads ranked.yml settings, schedules, vanilla kit, and ranked-arenas.yml definitions.
     */
    public synchronized void reload() {
        plugin.getConfigManager().ensureResource("ranked.yml");
        plugin.getConfigManager().ensureResource("ranked-arenas.yml");
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(configFile);

        this.enabled = cfg.getBoolean("enabled", true);
        try {
            this.zoneId = ZoneId.of(cfg.getString("timezone", "Asia/Jakarta"));
        } catch (Exception ignored) {
            this.zoneId = ZoneId.of("Asia/Jakarta");
        }
        this.lobbySeconds = Math.max(15, cfg.getInt("match.lobby-seconds", 60));
        this.countdownSeconds = Math.max(3, cfg.getInt("match.countdown-seconds", 10));
        this.minPlayersPvp = Math.max(2, cfg.getInt("match.min-players-pvp", 2));
        this.minGuildsRanked = Math.max(2, cfg.getInt("match.min-guilds-ranked", 2));
        this.defaultMaxPerGuild = Math.max(1, cfg.getInt("match.max-members-per-guild", 4));
        this.dynamicGuildCap = cfg.getBoolean("match.dynamic-guild-cap", true);
        this.dynamicGuildMinCap = Math.max(1, cfg.getInt("match.dynamic-guild-min-cap", 2));
        this.borderShrinkStartSeconds = Math.max(5, cfg.getInt("match.border-shrink-start-seconds", 30));
        this.borderShrinkDurationSeconds = Math.max(30, cfg.getInt("match.border-shrink-duration-seconds", 240));
        this.borderDamagePerSecond = Math.max(0.5, cfg.getDouble("match.border-damage-per-second", 2.0));
        this.defaultArenaId = cfg.getString("match.default-arena", "default").trim().toLowerCase(Locale.ROOT);

        this.startingRp = cfg.getInt("scoring.starting-rp", 1000);
        this.rpPerKill = cfg.getInt("scoring.rp-per-kill", 8);
        this.rpWinBonus = cfg.getInt("scoring.rp-win-bonus", 40);
        this.rpTop3Bonus = cfg.getInt("scoring.rp-top3-bonus", 18);
        this.rpDeathPenalty = cfg.getInt("scoring.rp-death-penalty", 10);
        this.rewardMoneyWinner = cfg.getDouble("scoring.reward-money-winner", 2500.0);
        this.rewardMoneyTop3 = cfg.getDouble("scoring.reward-money-top3", 1000.0);
        this.rewardLevelExpWinner = cfg.getLong("scoring.reward-level-exp-winner", 250L);
        this.rewardGuildExpWinner = cfg.getLong("scoring.reward-guild-exp-winner", 500L);

        schedules.clear();
        ConfigurationSection schSec = cfg.getConfigurationSection("schedules");
        if (schSec != null) {
            for (String id : schSec.getKeys(false)) {
                ConfigurationSection sub = schSec.getConfigurationSection(id);
                if (sub == null) {
                    continue;
                }
                RankedMode mode = "GUILD".equalsIgnoreCase(sub.getString("mode", "PVP")) ? RankedMode.GUILD : RankedMode.PVP;
                RankedKitMode kit = "OWN".equalsIgnoreCase(sub.getString("kit", "VANILLA")) ? RankedKitMode.OWN : RankedKitMode.VANILLA;
                String time = sub.getString("time", "20:00").trim();
                String arenaId = sub.getString("arena", defaultArenaId).trim().toLowerCase(Locale.ROOT);
                int maxPer = Math.max(1, sub.getInt("max-per-guild", defaultMaxPerGuild));
                schedules.put(id.toLowerCase(Locale.ROOT), new RankedSchedule(id.toLowerCase(Locale.ROOT), mode, time, arenaId, kit, maxPer));
            }
        }

        kitHelmet = matchMat(cfg.getString("vanilla-kit.helmet", "DIAMOND_HELMET"), Material.DIAMOND_HELMET);
        kitChest = matchMat(cfg.getString("vanilla-kit.chestplate", "DIAMOND_CHESTPLATE"), Material.DIAMOND_CHESTPLATE);
        kitLegs = matchMat(cfg.getString("vanilla-kit.leggings", "DIAMOND_LEGGINGS"), Material.DIAMOND_LEGGINGS);
        kitBoots = matchMat(cfg.getString("vanilla-kit.boots", "DIAMOND_BOOTS"), Material.DIAMOND_BOOTS);
        kitItems.clear();
        for (String spec : cfg.getStringList("vanilla-kit.items")) {
            String[] parts = spec.split(":");
            Material mat = Material.matchMaterial(parts[0].trim().toUpperCase(Locale.ROOT));
            if (mat == null || mat.isAir()) {
                continue;
            }
            int qty = 1;
            if (parts.length >= 2) {
                try {
                    qty = Math.max(1, Math.min(64, Integer.parseInt(parts[1].trim())));
                } catch (NumberFormatException ignored) {
                }
            }
            kitItems.add(new ItemStack(mat, qty));
        }

        loadArenas();
    }

    /*
     * Loads all saved arena definitions from ranked-arenas.yml.
     */
    private synchronized void loadArenas() {
        arenas.clear();
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(arenasFile);
        ConfigurationSection sec = yaml.getConfigurationSection("arenas");
        if (sec != null) {
            for (String id : sec.getKeys(false)) {
                ConfigurationSection sub = sec.getConfigurationSection(id);
                if (sub == null) {
                    continue;
                }
                RankedArena a = new RankedArena(id);
                String w = sub.getString("world", "");
                if (!w.isBlank()) {
                    a.setCenterCoords(w, sub.getDouble("center.x"), sub.getDouble("center.y"), sub.getDouble("center.z"));
                }
                a.setDiameters(sub.getDouble("initial-diameter", 120.0), sub.getDouble("min-diameter", 18.0));
                a.setHeightBounds(sub.getDouble("min-y", -64.0), sub.getDouble("max-y", 320.0));
                a.setAllowGrief(sub.getBoolean("flags.allow-grief", false));
                a.setAllowCrystalPvp(sub.getBoolean("flags.allow-crystal-pvp", false));
                a.setAutoSpreadSpawn(sub.getBoolean("flags.auto-spread-spawn", false));
                a.setDropKitOnDeath(sub.getBoolean("flags.drop-kit-on-death", false));
                a.setMainSpawnPoint(readPoint(sub.getConfigurationSection("main-spawn")));
                a.setSpectatorSpawnPoint(readPoint(sub.getConfigurationSection("spectator-spawn")));
                ConfigurationSection extras = sub.getConfigurationSection("extra-spawns");
                if (extras != null) {
                    for (String ek : extras.getKeys(false)) {
                        RankedArena.ArenaPoint pt = readPoint(extras.getConfigurationSection(ek));
                        if (pt != null) {
                            a.addExtraSpawnPoint(pt);
                        }
                    }
                }
                arenas.put(a.getId(), a);
            }
        }
        arenas.computeIfAbsent("default", RankedArena::new);
    }

    /*
     * Persists all arena definitions synchronously to ranked-arenas.yml.
     */
    public synchronized void saveArenas() {
        YamlConfiguration yaml = new YamlConfiguration();
        for (RankedArena a : arenas.values()) {
            String base = "arenas." + a.getId();
            yaml.set(base + ".world", a.getWorldName() != null ? a.getWorldName() : "");
            yaml.set(base + ".center.x", a.getCenterX());
            yaml.set(base + ".center.y", a.getCenterY());
            yaml.set(base + ".center.z", a.getCenterZ());
            yaml.set(base + ".initial-diameter", a.getInitialDiameter());
            yaml.set(base + ".min-diameter", a.getMinDiameter());
            yaml.set(base + ".min-y", a.getMinY());
            yaml.set(base + ".max-y", a.getMaxY());
            yaml.set(base + ".flags.allow-grief", a.isAllowGrief());
            yaml.set(base + ".flags.allow-crystal-pvp", a.isAllowCrystalPvp());
            yaml.set(base + ".flags.auto-spread-spawn", a.isAutoSpreadSpawn());
            yaml.set(base + ".flags.drop-kit-on-death", a.isDropKitOnDeath());
            writePoint(yaml, base + ".main-spawn", a.getMainSpawnPoint());
            writePoint(yaml, base + ".spectator-spawn", a.getSpectatorSpawnPoint());
            int idx = 0;
            for (RankedArena.ArenaPoint pt : a.getExtraSpawnPoints()) {
                writePoint(yaml, base + ".extra-spawns.s" + (idx++), pt);
            }
        }
        try {
            yaml.save(arenasFile);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.SEVERE, "Failed to save ranked-arenas.yml", ex);
        }
    }

    /*
     * Persists schedule definitions back into ranked.yml.
     */
    public synchronized void saveSchedules() {
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(configFile);
        cfg.set("schedules", null);
        for (RankedSchedule s : schedules.values()) {
            String p = "schedules." + s.id();
            cfg.set(p + ".mode", s.mode().name());
            cfg.set(p + ".time", s.timeHHmm());
            cfg.set(p + ".arena", s.arenaId());
            cfg.set(p + ".kit", s.kitMode().name());
            cfg.set(p + ".max-per-guild", s.maxPerGuild());
        }
        try {
            cfg.save(configFile);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.SEVERE, "Failed to save ranked.yml", ex);
        }
    }

    /*
     * Returns whether the Ranked system is enabled.
     */
    public boolean isEnabled() {
        return enabled;
    }

    /*
     * Returns the currently active RankedSession, or null if idle.
     */
    public @Nullable RankedSession getActiveSession() {
        return activeSession;
    }

    /*
     * Checks whether a player is participating or spectating in the active Ranked match.
     */
    public boolean isInRanked(@NotNull UUID uuid) {
        RankedSession s = activeSession;
        return s != null && (s.getAlivePlayers().contains(uuid) || s.getSpectators().contains(uuid));
    }

    /*
     * Checks whether two players are actively fighting inside a live Ranked match (for WorldGuard bypass).
     */
    public boolean areActiveFighters(@NotNull UUID a, @NotNull UUID b) {
        RankedSession s = activeSession;
        return s != null
                && s.getPhase() == RankedSession.Phase.FIGHTING
                && s.getAlivePlayers().contains(a)
                && s.getAlivePlayers().contains(b);
    }

    /*
     * Returns all configured arenas.
     */
    public @NotNull Collection<RankedArena> getArenas() {
        return Collections.unmodifiableCollection(arenas.values());
    }

    /*
     * Looks up an arena by ID.
     */
    public @Nullable RankedArena getArena(@NotNull String id) {
        return arenas.get(id.trim().toLowerCase(Locale.ROOT));
    }

    /*
     * Creates a new arena by ID and persists ranked-arenas.yml.
     */
    public synchronized boolean createArena(@NotNull String rawId) {
        String id = rawId.trim().toLowerCase(Locale.ROOT);
        if (!id.matches("^[a-z0-9_]{1,24}$") || arenas.containsKey(id)) {
            return false;
        }
        arenas.put(id, new RankedArena(id));
        saveArenas();
        return true;
    }

    /*
     * Deletes an arena by ID (default cannot be deleted).
     */
    public synchronized boolean deleteArena(@NotNull String rawId) {
        String id = rawId.trim().toLowerCase(Locale.ROOT);
        if ("default".equals(id) || arenas.remove(id) == null) {
            return false;
        }
        saveArenas();
        return true;
    }

    /*
     * Returns or selects the currently targeted edit arena for an admin player.
     */
    public @NotNull RankedArena getEditArena(@NotNull UUID adminUuid) {
        String id = selectedEditArena.getOrDefault(adminUuid, "default");
        RankedArena a = arenas.get(id);
        return a != null ? a : arenas.computeIfAbsent("default", RankedArena::new);
    }

    /*
     * Selects an existing arena as the admin's active editing target.
     */
    public boolean selectEditArena(@NotNull UUID adminUuid, @NotNull String arenaId) {
        String id = arenaId.trim().toLowerCase(Locale.ROOT);
        if (!arenas.containsKey(id)) {
            return false;
        }
        selectedEditArena.put(adminUuid, id);
        return true;
    }

    /*
     * Returns all configured automated schedules.
     */
    public @NotNull Collection<RankedSchedule> getSchedules() {
        return Collections.unmodifiableCollection(schedules.values());
    }

    /*
     * Adds or updates a daily automated schedule and saves ranked.yml.
     */
    public synchronized void addSchedule(@NotNull RankedSchedule schedule) {
        schedules.put(schedule.id().toLowerCase(Locale.ROOT), schedule);
        saveSchedules();
    }

    /*
     * Removes a daily schedule by ID and saves ranked.yml.
     */
    public synchronized boolean removeSchedule(@NotNull String id) {
        if (schedules.remove(id.trim().toLowerCase(Locale.ROOT)) == null) {
            return false;
        }
        saveSchedules();
        return true;
    }

    /*
     * Computes a fair dynamic per-guild member cap based on currently online guild sizes.
     */
    public int resolveGuildCap(int configuredMax) {
        int upper = Math.max(1, configuredMax);
        if (!dynamicGuildCap) {
            return upper;
        }
        List<Integer> onlineCounts = new ArrayList<>();
        for (Guild g : plugin.getGuildManager().getAllGuilds()) {
            int online = g.getOnlineCount();
            if (online > 0) {
                onlineCounts.add(online);
            }
        }
        if (onlineCounts.size() < 2) {
            return upper;
        }
        Collections.sort(onlineCounts);
        int median = onlineCounts.get(onlineCounts.size() / 2);
        return Math.max(dynamicGuildMinCap, Math.min(upper, median));
    }

    /*
     * Starts a new PvP Ranked or Guild Ranked session in LOBBY phase.
     */
    public synchronized boolean startSession(@NotNull RankedMode mode,
                                             @NotNull String arenaId,
                                             @NotNull RankedKitMode kitMode,
                                             int requestedMaxPerGuild,
                                             boolean forcedByAdmin) {
        if (!enabled || activeSession != null) {
            return false;
        }
        RankedArena arena = arenas.get(arenaId.trim().toLowerCase(Locale.ROOT));
        if (arena == null) {
            arena = arenas.get(defaultArenaId);
        }
        if (arena == null || !arena.isConfigured()) {
            return false;
        }
        int cap = mode == RankedMode.GUILD ? resolveGuildCap(requestedMaxPerGuild) : 1;
        RankedSession session = new RankedSession(mode, kitMode, arena, cap, lobbySeconds, forcedByAdmin);
        BossBar bar = BossBar.bossBar(Component.text("Ranked Lobby"), 1.0f, BossBar.Color.RED, BossBar.Overlay.PROGRESS);
        session.setBossBar(bar);
        this.activeSession = session;

        String modeLabel = mode == RankedMode.GUILD ? "GUILD RANKED" : "PVP RANKED";
        for (Player online : Bukkit.getOnlinePlayers()) {
            plugin.getMessageService().sendKey(online, "ranked.lobby_opened",
                    Placeholder.unparsed("mode", modeLabel),
                    Placeholder.unparsed("kit", kitMode.name()),
                    Placeholder.unparsed("seconds", String.valueOf(lobbySeconds)),
                    Placeholder.unparsed("cap", String.valueOf(cap)));
        }
        return true;
    }

    /*
     * Enrolls a player into the active Ranked LOBBY, enforcing Guild membership and first-come-first-served per-guild cap.
     */
    public synchronized void joinSession(@NotNull Player player) {
        RankedSession s = activeSession;
        if (s == null) {
            plugin.getMessageService().sendKey(player, "ranked.no_active_match");
            return;
        }
        if (s.getPhase() != RankedSession.Phase.LOBBY) {
            plugin.getMessageService().sendKey(player, "ranked.already_started");
            return;
        }
        UUID uuid = player.getUniqueId();
        if (s.getAlivePlayers().contains(uuid)) {
            plugin.getMessageService().sendKey(player, "ranked.already_joined");
            return;
        }
        if (plugin.getCombatTagManager().blockIfTagged(player)) {
            return;
        }

        if (s.getMode() == RankedMode.GUILD) {
            Guild guild = plugin.getGuildManager().getPlayerGuild(uuid);
            if (guild == null) {
                plugin.getMessageService().sendKey(player, "ranked.guild_required");
                return;
            }
            if (!s.tryClaimGuildSlot(guild.getId(), uuid)) {
                plugin.getMessageService().sendKey(player, "ranked.guild_full",
                        Placeholder.unparsed("guild", guild.getTag()),
                        Placeholder.unparsed("max", String.valueOf(s.getMaxMembersPerGuild())));
                return;
            }
        }

        Location spawn = s.getArena().getMainSpawn();
        if (spawn == null) {
            spawn = s.getArena().pickCombatSpawn(0);
        }
        if (spawn == null) {
            s.releaseGuildSlot(uuid);
            plugin.getMessageService().sendKey(player, "ranked.arena_not_ready");
            return;
        }

        plugin.getFlyManager().forceDisableFly(player, false);
        boolean restoreInv = s.getKitMode() == RankedKitMode.VANILLA;
        s.getSnapshots().put(uuid, new RankedPlayerSnapshot(player, restoreInv));
        s.getAlivePlayers().add(uuid);
        s.getParticipantNames().put(uuid, player.getName());
        s.getKillCounts().put(uuid, 0);

        player.setGameMode(GameMode.SURVIVAL);
        resetVitals(player);
        if (s.getKitMode() == RankedKitMode.VANILLA) {
            applyVanillaKit(player);
        }
        player.teleportAsync(spawn);
        if (s.getBossBar() != null) {
            player.showBossBar(s.getBossBar());
        }
        plugin.getMessageService().sendKey(player, "ranked.joined",
                Placeholder.unparsed("mode", s.getMode().name()),
                Placeholder.unparsed("kit", s.getKitMode().name()));
    }

    /*
     * Allows a player to spectate the active Ranked match from spectator spawn.
     */
    public synchronized void spectateSession(@NotNull Player player) {
        RankedSession s = activeSession;
        if (s == null) {
            plugin.getMessageService().sendKey(player, "ranked.no_active_match");
            return;
        }
        UUID uuid = player.getUniqueId();
        if (s.getAlivePlayers().contains(uuid) || s.getSpectators().contains(uuid)) {
            return;
        }
        Location spec = s.getArena().getSpectatorSpawn();
        if (spec == null) {
            plugin.getMessageService().sendKey(player, "ranked.arena_not_ready");
            return;
        }
        s.getSnapshots().put(uuid, new RankedPlayerSnapshot(player, false));
        s.getSpectators().add(uuid);
        player.setGameMode(GameMode.SPECTATOR);
        player.teleportAsync(spec);
        if (s.getBossBar() != null) {
            player.showBossBar(s.getBossBar());
        }
        plugin.getMessageService().sendKey(player, "ranked.spectating");
    }

    /*
     * Removes a player or spectator from the active Ranked match and restores their snapshot cleanly.
     */
    public synchronized void leaveSession(@NotNull Player player, boolean disconnect) {
        RankedSession s = activeSession;
        if (s == null) {
            return;
        }
        UUID uuid = player.getUniqueId();
        if (s.getSpectators().remove(uuid)) {
            restoreAndClean(s, player);
            if (!disconnect) {
                plugin.getMessageService().sendKey(player, "ranked.left");
            }
            return;
        }
        if (!s.getAlivePlayers().contains(uuid)) {
            return;
        }
        if (s.getPhase() == RankedSession.Phase.LOBBY) {
            s.getAlivePlayers().remove(uuid);
            s.releaseGuildSlot(uuid);
            restoreAndClean(s, player);
            if (!disconnect) {
                plugin.getMessageService().sendKey(player, "ranked.left");
            }
            return;
        }
        handleElimination(s, player, null);
    }

    /*
     * Processes a player's elimination inside a live FIGHTING session, recording placement, RP, and kill effects.
     */
    public synchronized void handleElimination(@NotNull RankedSession s,
                                               @NotNull Player victim,
                                               @Nullable Player killer) {
        UUID victimId = victim.getUniqueId();
        if (!s.getAlivePlayers().remove(victimId)) {
            return;
        }
        int placement = s.getAlivePlayers().size() + 1;
        int vKills = s.getKillCounts().getOrDefault(victimId, 0);
        UUID victimGuild = s.getPlayerGuilds().get(victimId);
        s.getEliminationOrder().add(new RankedSession.EliminatedEntry(victimId, victim.getName(), victimGuild, placement, vKills));

        if (s.getArena().isDropKitOnDeath() && s.getKitMode() == RankedKitMode.OWN) {
            Location dropLoc = victim.getLocation();
            for (ItemStack item : victim.getInventory().getContents()) {
                if (item != null && !item.getType().isAir()) {
                    victim.getWorld().dropItemNaturally(dropLoc, item.clone());
                }
            }
            victim.getInventory().clear();
        }

        if (killer != null && !killer.getUniqueId().equals(victimId)) {
            s.getKillCounts().merge(killer.getUniqueId(), 1, Integer::sum);
            updatePlayerStats(killer.getUniqueId(), killer.getName(), rpPerKill, 0, 1, 0, 0);
            UUID kGuild = s.getPlayerGuilds().get(killer.getUniqueId());
            if (kGuild != null) {
                Guild g = plugin.getGuildManager().getGuildById(kGuild);
                if (g != null) {
                    updateGuildStats(g, rpPerKill, 0, 1, 0, 0);
                    playGuildKillCosmetic(g, victim.getLocation());
                }
            }
        }
        int deltaDeath = placement <= 3 ? rpTop3Bonus : -rpDeathPenalty;
        updatePlayerStats(victimId, victim.getName(), deltaDeath, 0, 0, 1, 1);
        if (placement <= 3 && rewardMoneyTop3 > 0.0) {
            CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
            plugin.getEconomyManager().deposit(victimId, victim.getName(), primary.id(), rewardMoneyTop3);
        }

        restoreAndClean(s, victim);
        for (UUID aliveId : s.getAlivePlayers()) {
            Player p = Bukkit.getPlayer(aliveId);
            if (p != null) {
                plugin.getMessageService().sendKey(p, "ranked.eliminated",
                        Placeholder.unparsed("victim", victim.getName()),
                        Placeholder.unparsed("killer", killer != null ? killer.getName() : "Playzone"),
                        Placeholder.unparsed("remaining", String.valueOf(s.getAlivePlayers().size())));
            }
        }
        checkVictoryCondition(s);
    }

    /*
     * Force-stops any active Ranked match and restores all players and arena blocks cleanly.
     */
    public synchronized void stopActiveSession(boolean announceCancel) {
        RankedSession s = activeSession;
        if (s == null) {
            return;
        }
        s.setPhase(RankedSession.Phase.ENDED);
        List<UUID> all = new ArrayList<>();
        all.addAll(s.getAlivePlayers());
        all.addAll(s.getSpectators());
        for (UUID id : all) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline()) {
                restoreAndClean(s, p);
            }
        }
        rollbackArenaBlocks(s);
        this.activeSession = null;
        if (announceCancel) {
            for (Player online : Bukkit.getOnlinePlayers()) {
                plugin.getMessageService().sendKey(online, "ranked.cancelled");
            }
        }
    }

    /*
     * Stops the scheduler loop and restores any live match cleanly on plugin shutdown.
     */
    public void shutdown() {
        if (tickerTask != null) {
            tickerTask.cancel();
            tickerTask = null;
        }
        stopActiveSession(false);
    }

    /*
     * Returns a player's persisted PvP Ranked stats (default 1000 RP).
     */
    public @NotNull PlayerRankedStats getPlayerStats(@NotNull UUID uuid, @NotNull String name) {
        return playerStats.getOrDefault(uuid, new PlayerRankedStats(uuid, name, startingRp, 0, 0, 0, 0));
    }

    /*
     * Returns a guild's persisted Guild Ranked stats (default 1000 RP).
     */
    public @NotNull GuildRankedStats getGuildStats(@NotNull Guild guild) {
        return guildStats.getOrDefault(guild.getId(),
                new GuildRankedStats(guild.getId(), guild.getName(), guild.getTag(), startingRp, 0, 0, 0, 0));
    }

    /*
     * Returns sorted Top PvP Ranked players.
     */
    public @NotNull List<PlayerRankedStats> getTopPlayers(int limit) {
        List<PlayerRankedStats> list = new ArrayList<>(playerStats.values());
        list.sort(Comparator.comparingInt(PlayerRankedStats::rp).reversed()
                .thenComparing(Comparator.comparingInt(PlayerRankedStats::wins).reversed()));
        return list.size() > limit ? list.subList(0, limit) : list;
    }

    /*
     * Returns sorted Top Guild Ranked standings.
     */
    public @NotNull List<GuildRankedStats> getTopGuilds(int limit) {
        List<GuildRankedStats> list = new ArrayList<>(guildStats.values());
        list.sort(Comparator.comparingInt(GuildRankedStats::rp).reversed()
                .thenComparing(Comparator.comparingInt(GuildRankedStats::wins).reversed()));
        return list.size() > limit ? list.subList(0, limit) : list;
    }

    /*
     * Main 1-second heartbeat driving automated schedules, lobby countdowns, playzone shrinking, and BossBars.
     */
    private synchronized void tick() {
        if (!enabled) {
            return;
        }
        if (activeSession == null) {
            checkAutomatedSchedules();
            return;
        }
        RankedSession s = activeSession;
        switch (s.getPhase()) {
            case LOBBY -> tickLobby(s);
            case COUNTDOWN -> tickCountdown(s);
            case FIGHTING -> tickFighting(s);
            case ENDED -> activeSession = null;
        }
    }

    /*
     * Checks configured WIB daily schedule times and automatically starts matching Ranked sessions.
     */
    private void checkAutomatedSchedules() {
        LocalDateTime now = LocalDateTime.now(zoneId);
        String hhmm = now.format(HH_MM);
        String minuteKey = now.toLocalDate() + "_" + hhmm;
        if (minuteKey.equals(lastTriggeredMinuteKey)) {
            return;
        }
        for (RankedSchedule sch : schedules.values()) {
            if (sch.timeHHmm().equals(hhmm)) {
                lastTriggeredMinuteKey = minuteKey;
                startSession(sch.mode(), sch.arenaId(), sch.kitMode(), sch.maxPerGuild(), false);
                return;
            }
        }
    }

    /*
     * Ticks LOBBY countdown and validates minimum players/guilds before entering COUNTDOWN.
     */
    private void tickLobby(@NotNull RankedSession s) {
        int rem = s.getPhaseCountdownSeconds() - 1;
        s.setPhaseCountdownSeconds(rem);
        updateBossBar(s, "RANKED LOBBY | " + s.getMode().name() + " (" + s.getKitMode().name() + ") | "
                + s.getAlivePlayers().size() + " Players | " + rem + "s",
                Math.min(1.0f, (float) rem / Math.max(1, lobbySeconds)));

        if (rem <= 0) {
            boolean enough = s.getMode() == RankedMode.GUILD
                    ? s.getAliveGuildCount() >= minGuildsRanked
                    : s.getAlivePlayers().size() >= minPlayersPvp;
            if (!enough) {
                stopActiveSession(true);
                return;
            }
            s.setPhase(RankedSession.Phase.COUNTDOWN);
            s.setPhaseCountdownSeconds(countdownSeconds);
            teleportFightersToSpawns(s);
        }
    }

    /*
     * Ticks pre-fight COUNTDOWN phase after fighters are placed at their combat spawns.
     */
    private void tickCountdown(@NotNull RankedSession s) {
        int rem = s.getPhaseCountdownSeconds() - 1;
        s.setPhaseCountdownSeconds(rem);
        updateBossBar(s, "STARTING IN " + rem + "s | " + s.getMode().name(),
                Math.min(1.0f, (float) rem / Math.max(1, countdownSeconds)));
        for (UUID id : s.getAlivePlayers()) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) {
                p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, rem <= 3 ? 1.5f : 1.0f);
            }
        }
        if (rem <= 0) {
            s.setPhase(RankedSession.Phase.FIGHTING);
            setupVirtualBorder(s);
            for (UUID id : s.getAlivePlayers()) {
                Player p = Bukkit.getPlayer(id);
                if (p != null) {
                    plugin.getMessageService().sendKey(p, "ranked.fight_start");
                }
            }
        }
    }

    /*
     * Ticks active FIGHTING phase: shrinking playzone border, out-of-bounds damage, and BossBar updates.
     */
    private void tickFighting(@NotNull RankedSession s) {
        s.incrementElapsedFightSeconds();
        int elapsed = s.getElapsedFightSeconds();
        if (elapsed >= borderShrinkStartSeconds) {
            double progress = Math.min(1.0, (double) (elapsed - borderShrinkStartSeconds) / Math.max(1, borderShrinkDurationSeconds));
            double initD = s.getArena().getInitialDiameter();
            double minD = s.getArena().getMinDiameter();
            double nextD = initD - ((initD - minD) * progress);
            s.setCurrentDiameter(nextD);
            WorldBorder wb = s.getVirtualBorder();
            if (wb != null) {
                wb.setSize(nextD, java.util.concurrent.TimeUnit.SECONDS, 1L);
            }
        }
        List<UUID> snapshot = new ArrayList<>(s.getAlivePlayers());
        for (UUID id : snapshot) {
            Player p = Bukkit.getPlayer(id);
            if (p == null || !p.isOnline()) {
                s.getAlivePlayers().remove(id);
                continue;
            }
            if (s.getArena().isOutsidePlayzone(p.getLocation(), s.getCurrentDiameter())) {
                if (p.getHealth() - borderDamagePerSecond <= 0.0) {
                    handleElimination(s, p, null);
                } else {
                    p.damage(borderDamagePerSecond);
                }
            }
        }
        String label = s.getMode() == RankedMode.GUILD
                ? "GUILD RANKED | Guilds: " + s.getAliveGuildCount() + " | Alive: " + s.getAlivePlayers().size()
                + " | Border: " + (int) s.getCurrentDiameter() + "m"
                : "PVP RANKED | Alive: " + s.getAlivePlayers().size() + " | Border: " + (int) s.getCurrentDiameter() + "m";
        updateBossBar(s, label, (float) Math.max(0.05, s.getCurrentDiameter() / Math.max(1.0, s.getArena().getInitialDiameter())));
        checkVictoryCondition(s);
    }

    /*
     * Checks whether the match has reached a solo winner or sole surviving Guild.
     */
    private void checkVictoryCondition(@NotNull RankedSession s) {
        if (s.getPhase() != RankedSession.Phase.FIGHTING) {
            return;
        }
        CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
        if (s.getMode() == RankedMode.GUILD) {
            if (s.getAliveGuildCount() > 1) {
                return;
            }
            UUID winGuildId = s.getLastStandingGuildId();
            Guild winnerGuild = winGuildId != null ? plugin.getGuildManager().getGuildById(winGuildId) : null;
            if (winnerGuild != null) {
                updateGuildStats(winnerGuild, rpWinBonus, 1, 0, 0, 1);
                plugin.getGuildManager().awardGuildExpDirect(winnerGuild, rewardGuildExpWinner);
                for (UUID survivor : new ArrayList<>(s.getAlivePlayers())) {
                    Player p = Bukkit.getPlayer(survivor);
                    if (p != null) {
                        updatePlayerStats(survivor, p.getName(), rpWinBonus, 1, 0, 0, 1);
                        plugin.getEconomyManager().deposit(survivor, p.getName(), primary.id(), rewardMoneyWinner);
                        plugin.getLevelManager().addExp(p, rewardLevelExpWinner, false);
                    }
                }
                for (Player online : Bukkit.getOnlinePlayers()) {
                    plugin.getMessageService().sendKey(online, "ranked.guild_winner",
                            Placeholder.unparsed("guild", "[" + winnerGuild.getTag() + "] " + winnerGuild.getName()),
                            Placeholder.unparsed("rp", String.valueOf(rpWinBonus)));
                }
            }
            stopActiveSession(false);
            return;
        }

        if (s.getAlivePlayers().size() <= 1) {
            UUID winnerId = s.getAlivePlayers().isEmpty() ? null : s.getAlivePlayers().iterator().next();
            if (winnerId != null) {
                String wName = s.getParticipantNames().getOrDefault(winnerId, "Winner");
                updatePlayerStats(winnerId, wName, rpWinBonus, 1, 0, 0, 1);
                plugin.getEconomyManager().deposit(winnerId, wName, primary.id(), rewardMoneyWinner);
                Player wp = Bukkit.getPlayer(winnerId);
                if (wp != null) {
                    plugin.getLevelManager().addExp(wp, rewardLevelExpWinner, false);
                }
                for (Player online : Bukkit.getOnlinePlayers()) {
                    plugin.getMessageService().sendKey(online, "ranked.pvp_winner",
                            Placeholder.unparsed("winner", wName),
                            Placeholder.unparsed("rp", String.valueOf(rpWinBonus)));
                }
            }
            stopActiveSession(false);
        }
    }

    /*
     * Teleports all alive lobby participants to combat spawns with full vitals.
     */
    private void teleportFightersToSpawns(@NotNull RankedSession s) {
        int idx = 0;
        for (UUID id : s.getAlivePlayers()) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) {
                continue;
            }
            Location spawn = s.getArena().pickCombatSpawn(idx++);
            if (spawn != null) {
                p.teleportAsync(spawn);
            }
            resetVitals(p);
        }
    }

    /*
     * Initializes a per-player virtual WorldBorder centered on the arena playzone.
     */
    private void setupVirtualBorder(@NotNull RankedSession s) {
        World world = s.getArena().getWorldName() != null ? Bukkit.getWorld(s.getArena().getWorldName()) : null;
        if (world == null) {
            return;
        }
        WorldBorder wb = Bukkit.createWorldBorder();
        wb.setCenter(s.getArena().getCenterX(), s.getArena().getCenterZ());
        wb.setSize(s.getArena().getInitialDiameter());
        wb.setWarningDistance(6);
        s.setVirtualBorder(wb);
        for (UUID id : s.getAlivePlayers()) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) {
                p.setWorldBorder(wb);
            }
        }
    }

    /*
     * Equips the balanced Vanilla Standard Kit defined in ranked.yml.
     */
    private void applyVanillaKit(@NotNull Player player) {
        player.getInventory().clear();
        player.getInventory().setHelmet(new ItemStack(kitHelmet));
        player.getInventory().setChestplate(new ItemStack(kitChest));
        player.getInventory().setLeggings(new ItemStack(kitLegs));
        player.getInventory().setBoots(new ItemStack(kitBoots));
        for (ItemStack item : kitItems) {
            player.getInventory().addItem(item.clone());
        }
    }

    /*
     * Restores a participant's survival snapshot and hides the session BossBar.
     */
    private void restoreAndClean(@NotNull RankedSession s, @NotNull Player player) {
        if (s.getBossBar() != null) {
            player.hideBossBar(s.getBossBar());
        }
        RankedPlayerSnapshot snap = s.getSnapshots().remove(player.getUniqueId());
        if (snap != null) {
            snap.restore(player);
        }
    }

    /*
     * Rolls back all blocks placed or broken during a grief-enabled arena match.
     */
    private void rollbackArenaBlocks(@NotNull RankedSession s) {
        for (BlockState state : s.getModifiedBlocks().values()) {
            state.update(true, false);
        }
        s.getModifiedBlocks().clear();
    }

    /*
     * Plays a Guild Tier 10+ cosmetic kill effect at the defeated opponent's location.
     */
    private void playGuildKillCosmetic(@NotNull Guild guild, @NotNull Location loc) {
        if (guild.getTier() < 10 || "NONE".equalsIgnoreCase(guild.getKillEffect()) || loc.getWorld() == null) {
            return;
        }
        if ("LIGHTNING".equalsIgnoreCase(guild.getKillEffect())) {
            loc.getWorld().strikeLightningEffect(loc);
        } else if ("TOTEM".equalsIgnoreCase(guild.getKillEffect())) {
            loc.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, loc.clone().add(0, 1.0, 0), 35, 0.5, 0.8, 0.5, 0.15);
        }
    }

    /*
     * Updates the session BossBar label and progress bar safely.
     */
    private void updateBossBar(@NotNull RankedSession s, @NotNull String text, float progress) {
        BossBar bar = s.getBossBar();
        if (bar != null) {
            bar.name(TextUtil.parse("<#FFD166>" + TextUtil.escape(text) + "</#FFD166>"));
            bar.progress(Math.max(0.0f, Math.min(1.0f, progress)));
        }
    }

    /*
     * Resets a player's health, hunger, fire ticks, and potion effects before combat.
     */
    private static void resetVitals(@NotNull Player player) {
        AttributeInstance attr = player.getAttribute(Attribute.MAX_HEALTH);
        player.setHealth(attr != null ? attr.getValue() : 20.0);
        player.setFoodLevel(20);
        player.setSaturation(20.0f);
        player.setFireTicks(0);
    }

    /*
     * Updates solo PvP Ranked statistics in cache and persists asynchronously to SQL.
     */
    private void updatePlayerStats(@NotNull UUID uuid, @NotNull String name,
                                   int rpDelta, int winDelta, int killDelta, int deathDelta, int matchDelta) {
        PlayerRankedStats cur = getPlayerStats(uuid, name);
        PlayerRankedStats next = new PlayerRankedStats(
                uuid, name, Math.max(0, cur.rp() + rpDelta),
                cur.wins() + winDelta, cur.kills() + killDelta, cur.deaths() + deathDelta, cur.matches() + matchDelta);
        playerStats.put(uuid, next);
        String sql = db.isMysql()
                ? "INSERT INTO " + db.getPrefix() + "ranked_players (player_uuid, username, rp, wins, kills, deaths, matches) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE username=VALUES(username), rp=VALUES(rp), "
                + "wins=VALUES(wins), kills=VALUES(kills), deaths=VALUES(deaths), matches=VALUES(matches)"
                : "INSERT OR REPLACE INTO " + db.getPrefix() + "ranked_players (player_uuid, username, rp, wins, kills, deaths, matches) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?)";
        db.executeAsync(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, next.uuid().toString());
                ps.setString(2, next.name());
                ps.setInt(3, next.rp());
                ps.setInt(4, next.wins());
                ps.setInt(5, next.kills());
                ps.setInt(6, next.deaths());
                ps.setInt(7, next.matches());
                ps.executeUpdate();
            }
        });
    }

    /*
     * Updates Guild Ranked statistics in cache and persists asynchronously to SQL.
     */
    private void updateGuildStats(@NotNull Guild guild,
                                  int rpDelta, int winDelta, int killDelta, int deathDelta, int matchDelta) {
        GuildRankedStats cur = getGuildStats(guild);
        GuildRankedStats next = new GuildRankedStats(
                guild.getId(), guild.getName(), guild.getTag(), Math.max(0, cur.rp() + rpDelta),
                cur.wins() + winDelta, cur.kills() + killDelta, cur.deaths() + deathDelta, cur.matches() + matchDelta);
        guildStats.put(guild.getId(), next);
        String sql = db.isMysql()
                ? "INSERT INTO " + db.getPrefix() + "ranked_guilds (guild_id, guild_name, guild_tag, rp, wins, kills, deaths, matches) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE guild_name=VALUES(guild_name), guild_tag=VALUES(guild_tag), "
                + "rp=VALUES(rp), wins=VALUES(wins), kills=VALUES(kills), deaths=VALUES(deaths), matches=VALUES(matches)"
                : "INSERT OR REPLACE INTO " + db.getPrefix() + "ranked_guilds (guild_id, guild_name, guild_tag, rp, wins, kills, deaths, matches) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)";
        db.executeAsync(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, next.guildId().toString());
                ps.setString(2, next.name());
                ps.setString(3, next.tag());
                ps.setInt(4, next.rp());
                ps.setInt(5, next.wins());
                ps.setInt(6, next.kills());
                ps.setInt(7, next.deaths());
                ps.setInt(8, next.matches());
                ps.executeUpdate();
            }
        });
    }

    /*
     * Loads persisted PvP Ranked and Guild Ranked leaderboards asynchronously from SQL.
     */
    private void loadStatsAsync() {
        db.executeAsync(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("SELECT * FROM " + db.getPrefix() + "ranked_players");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    UUID id = UUID.fromString(rs.getString("player_uuid"));
                    playerStats.put(id, new PlayerRankedStats(id, rs.getString("username"),
                            rs.getInt("rp"), rs.getInt("wins"), rs.getInt("kills"), rs.getInt("deaths"), rs.getInt("matches")));
                }
            }
            try (PreparedStatement ps = conn.prepareStatement("SELECT * FROM " + db.getPrefix() + "ranked_guilds");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    UUID gid = UUID.fromString(rs.getString("guild_id"));
                    guildStats.put(gid, new GuildRankedStats(gid, rs.getString("guild_name"), rs.getString("guild_tag"),
                            rs.getInt("rp"), rs.getInt("wins"), rs.getInt("kills"), rs.getInt("deaths"), rs.getInt("matches")));
                }
            }
        });
    }

    /*
     * Reads an ArenaPoint from a YAML subsection.
     */
    private static @Nullable RankedArena.ArenaPoint readPoint(@Nullable ConfigurationSection sec) {
        if (sec == null) {
            return null;
        }
        String w = sec.getString("world", "");
        if (w.isBlank()) {
            return null;
        }
        return new RankedArena.ArenaPoint(w, sec.getDouble("x"), sec.getDouble("y"), sec.getDouble("z"),
                (float) sec.getDouble("yaw", 0.0), (float) sec.getDouble("pitch", 0.0));
    }

    /*
     * Writes an ArenaPoint to a YAML configuration path.
     */
    private static void writePoint(@NotNull YamlConfiguration yaml, @NotNull String path, @Nullable RankedArena.ArenaPoint pt) {
        if (pt == null) {
            yaml.set(path, null);
            return;
        }
        yaml.set(path + ".world", pt.worldName());
        yaml.set(path + ".x", pt.x());
        yaml.set(path + ".y", pt.y());
        yaml.set(path + ".z", pt.z());
        yaml.set(path + ".yaw", (double) pt.yaw());
        yaml.set(path + ".pitch", (double) pt.pitch());
    }

    /*
     * Resolves a Bukkit Material with safe fallback.
     */
    private static @NotNull Material matchMat(@Nullable String raw, @NotNull Material fallback) {
        Material m = raw != null ? Material.matchMaterial(raw.trim().toUpperCase(Locale.ROOT)) : null;
        return (m != null && !m.isAir()) ? m : fallback;
    }
}
