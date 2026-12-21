package com.harukiyu.hellnahcore.fishing;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.economy.CurrencyDefinition;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.message.MessageStatus;
import com.harukiyu.hellnahcore.util.TextUtil;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

/*
 * Central Custom Fishing engine managing world-scoped custom fish catches, EvenMoreFish-inspired
 * rarity/weight pricing, Fish Market selling, scheduled Spawn Fishing Tournaments (LARGEST_FISH
 * and TOTAL_WEIGHT modes), automatic Rarity/Weight tournament boosts, BossBar, and Hologram updates.
 */
public final class FishingManager {

    /*
     * Supported tournament scoring modes.
     */
    public enum TournamentMode {
        LARGEST_FISH("Largest Fish", "Ikan Terberat"),
        TOTAL_WEIGHT("Total Weight", "Total Berat");

        private final String labelEn;
        private final String labelId;

        TournamentMode(@NotNull String labelEn, @NotNull String labelId) {
            this.labelEn = labelEn;
            this.labelId = labelId;
        }

        public @NotNull String getLabel(boolean indonesian) {
            return indonesian ? labelId : labelEn;
        }

        public static @NotNull TournamentMode fromInput(@Nullable String raw) {
            if (raw != null && raw.trim().toLowerCase(Locale.ROOT).startsWith("total")) {
                return TOTAL_WEIGHT;
            }
            return LARGEST_FISH;
        }
    }

    /*
     * Scheduled daily fishing tournament entry.
     */
    public record TournamentSchedule(@NotNull String timeHHmm, int durationMinutes, @NotNull TournamentMode mode) {
    }

    /*
     * Fish species name and display material pair.
     */
    public record FishSpecies(@NotNull String name, @NotNull Material material) {
    }

    /*
     * Loaded rarity parameters from fishing.yml.
     */
    public record RarityConfig(
            @NotNull FishRarity rarity,
            double weight,
            double minKg,
            double maxKg,
            double pricePerKg,
            boolean broadcast,
            @NotNull List<FishSpecies> species
    ) {
    }

    /*
     * Reward configuration for tournament placement (1st, 2nd, 3rd).
     */
    public record TournamentReward(double money, long levelExp) {
    }

    /*
     * Live player score record during an active tournament.
     */
    public static final class TournamentScore {
        private final UUID uuid;
        private final String name;
        private double bestWeight;
        private double totalWeight;
        private String bestFishName;
        private FishRarity bestRarity;
        private int fishCount;

        private TournamentScore(@NotNull UUID uuid, @NotNull String name) {
            this.uuid = uuid;
            this.name = name;
            this.bestFishName = "-";
            this.bestRarity = FishRarity.COMMON;
        }

        public @NotNull UUID getUuid() {
            return uuid;
        }

        public @NotNull String getName() {
            return name;
        }

        public double getBestWeight() {
            return bestWeight;
        }

        public double getTotalWeight() {
            return totalWeight;
        }

        public @NotNull String getBestFishName() {
            return bestFishName;
        }

        public @NotNull FishRarity getBestRarity() {
            return bestRarity;
        }

        public int getFishCount() {
            return fishCount;
        }

        public double getScore(@NotNull TournamentMode mode) {
            return mode == TournamentMode.TOTAL_WEIGHT ? totalWeight : bestWeight;
        }

        private void record(@NotNull FishData.CaughtFish fish) {
            this.fishCount++;
            this.totalWeight += fish.weightKg();
            if (fish.weightKg() > this.bestWeight) {
                this.bestWeight = fish.weightKg();
                this.bestFishName = fish.name();
                this.bestRarity = fish.rarity();
            }
        }
    }

    /*
     * Result of rolling a custom fish catch.
     */
    public record RolledCatch(@NotNull ItemStack item, @NotNull FishData.CaughtFish fish, boolean broadcast) {
    }

    /*
     * Result of selling one or more custom fish.
     */
    public record SellSummary(int count, double totalEarned) {
    }

    /*
     * Next scheduled tournament countdown snapshot.
     */
    public record NextScheduleInfo(@NotNull TournamentSchedule schedule, long secondsUntil) {
    }

    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");
    private static final ZoneId ZONE = ZoneId.systemDefault();

    private final HellnahCore plugin;
    private final File fishingFile;
    private final FishingHologramManager hologramManager;

    private boolean enabled = true;
    private final Set<String> allowedWorlds = new LinkedHashSet<>();
    private String tournamentWorld = "spawn";
    private double rarityLuckBonusPercent = 35.0;
    private double weightBonusPercent = 25.0;

    private final List<TournamentSchedule> schedules = new ArrayList<>();
    private final Map<Integer, TournamentReward> rewards = new LinkedHashMap<>();
    private final Map<FishRarity, RarityConfig> rarityConfigs = new EnumMap<>(FishRarity.class);

    private @Nullable String holoWorld;
    private double holoX;
    private double holoY;
    private double holoZ;

    private volatile boolean tournamentActive = false;
    private volatile TournamentMode activeMode = TournamentMode.LARGEST_FISH;
    private volatile long tournamentStartMillis = 0L;
    private volatile long tournamentEndMillis = 0L;
    private volatile String lastTriggeredKey = "";

    private final Map<UUID, TournamentScore> scores = new ConcurrentHashMap<>();
    private @Nullable BossBar tournamentBossBar;
    private @Nullable ScheduledTask tickTask;

    /*
     * Initializes FishingManager, loads fishing.yml, starts the 1s scheduler, and spawns the hologram.
     */
    public FishingManager(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
        this.fishingFile = new File(plugin.getDataFolder(), "fishing.yml");
        this.hologramManager = new FishingHologramManager(plugin, this);
        reload();
        startTickTask();
    }

    /*
     * Reloads fishing.yml configuration, species pools, schedules, rewards, and hologram location.
     */
    public synchronized void reload() {
        plugin.getConfigManager().ensureResource("fishing.yml");
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(fishingFile);

        this.enabled = cfg.getBoolean("enabled", true);
        this.allowedWorlds.clear();
        for (String w : cfg.getStringList("allowed-worlds")) {
            if (w != null && !w.isBlank()) {
                this.allowedWorlds.add(w.trim().toLowerCase(Locale.ROOT));
            }
        }
        this.tournamentWorld = Objects.requireNonNullElse(cfg.getString("tournament-world"), "spawn").trim();
        this.rarityLuckBonusPercent = Math.max(0.0, cfg.getDouble("tournament-boost.rarity-luck-bonus-percent", 35.0));
        this.weightBonusPercent = Math.max(0.0, cfg.getDouble("tournament-boost.weight-bonus-percent", 25.0));

        this.schedules.clear();
        List<Map<?, ?>> rawScheds = cfg.getMapList("schedules");
        for (Map<?, ?> entry : rawScheds) {
            Object tObj = entry.get("time");
            if (tObj == null) {
                continue;
            }
            String time = String.valueOf(tObj).trim();
            if (!isValidHHmm(time)) {
                continue;
            }
            int mins = entry.get("duration-minutes") instanceof Number n ? Math.max(1, n.intValue()) : 15;
            TournamentMode mode = TournamentMode.fromInput(entry.get("mode") != null ? String.valueOf(entry.get("mode")) : "LARGEST_FISH");
            this.schedules.add(new TournamentSchedule(time, mins, mode));
        }
        this.schedules.sort(Comparator.comparing(TournamentSchedule::timeHHmm));

        this.rewards.clear();
        ConfigurationSection rewSec = cfg.getConfigurationSection("rewards");
        for (int place = 1; place <= 3; place++) {
            ConfigurationSection sub = rewSec != null ? rewSec.getConfigurationSection(String.valueOf(place)) : null;
            double money = sub != null ? Math.max(0.0, sub.getDouble("money", 0.0)) : (place == 1 ? 15000.0 : (place == 2 ? 8000.0 : 4000.0));
            long exp = sub != null ? Math.max(0L, sub.getLong("level-exp", 0L)) : (place == 1 ? 400L : (place == 2 ? 250L : 150L));
            this.rewards.put(place, new TournamentReward(money, exp));
        }

        this.rarityConfigs.clear();
        ConfigurationSection rarSec = cfg.getConfigurationSection("rarities");
        for (FishRarity r : FishRarity.values()) {
            ConfigurationSection sub = rarSec != null ? rarSec.getConfigurationSection(r.name()) : null;
            double weight = sub != null ? Math.max(0.1, sub.getDouble("weight", r.getDefaultWeight())) : r.getDefaultWeight();
            double minKg = sub != null ? Math.max(0.1, sub.getDouble("min-kg", r.getDefaultMinKg())) : r.getDefaultMinKg();
            double maxKg = sub != null ? Math.max(minKg, sub.getDouble("max-kg", r.getDefaultMaxKg())) : r.getDefaultMaxKg();
            double pricePerKg = sub != null ? Math.max(0.1, sub.getDouble("price-per-kg", r.getDefaultPricePerKg())) : r.getDefaultPricePerKg();
            boolean broadcast = sub != null ? sub.getBoolean("broadcast", r.isDefaultBroadcast()) : r.isDefaultBroadcast();

            List<FishSpecies> species = new ArrayList<>();
            if (sub != null) {
                for (String rawFish : sub.getStringList("fish")) {
                    int sep = rawFish.lastIndexOf(':');
                    String fName = sep > 0 ? rawFish.substring(0, sep).trim() : rawFish.trim();
                    Material mat = sep > 0 ? Material.matchMaterial(rawFish.substring(sep + 1).trim().toUpperCase(Locale.ROOT)) : Material.COD;
                    if (mat == null || mat.isAir()) {
                        mat = Material.COD;
                    }
                    if (!fName.isEmpty()) {
                        species.add(new FishSpecies(fName, mat));
                    }
                }
            }
            if (species.isEmpty()) {
                species.add(new FishSpecies(r.getDisplayName() + " Fish", Material.COD));
            }
            this.rarityConfigs.put(r, new RarityConfig(r, weight, minKg, maxKg, pricePerKg, broadcast, List.copyOf(species)));
        }

        if (cfg.isConfigurationSection("hologram")) {
            this.holoWorld = cfg.getString("hologram.world");
            this.holoX = cfg.getDouble("hologram.x");
            this.holoY = cfg.getDouble("hologram.y");
            this.holoZ = cfg.getDouble("hologram.z");
        } else {
            this.holoWorld = null;
        }

        hologramManager.respawnIfConfigured();
    }

    /*
     * Persists dynamic in-game changes (schedules, allowed worlds, hologram location) to fishing.yml.
     */
    public synchronized void saveDynamicConfig() {
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(fishingFile);
        cfg.set("allowed-worlds", new ArrayList<>(allowedWorlds));
        cfg.set("tournament-world", tournamentWorld);

        List<Map<String, Object>> schedList = new ArrayList<>();
        for (TournamentSchedule sc : schedules) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("time", sc.timeHHmm());
            m.put("duration-minutes", sc.durationMinutes());
            m.put("mode", sc.mode().name());
            schedList.add(m);
        }
        cfg.set("schedules", schedList);

        if (holoWorld != null && !holoWorld.isBlank()) {
            cfg.set("hologram.world", holoWorld);
            cfg.set("hologram.x", holoX);
            cfg.set("hologram.y", holoY);
            cfg.set("hologram.z", holoZ);
        } else {
            cfg.set("hologram", null);
        }

        try {
            cfg.save(fishingFile);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.WARNING, "Failed saving fishing.yml: {0}", ex.getMessage());
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    public boolean isWorldAllowed(@Nullable World world) {
        return world != null && allowedWorlds.contains(world.getName().toLowerCase(Locale.ROOT));
    }

    public boolean isInTournamentWorld(@Nullable World world) {
        if (world == null) {
            return false;
        }
        if (world.getName().equalsIgnoreCase(tournamentWorld)) {
            return true;
        }
        Location spawn = plugin.getSpawnManager().getSpawn();
        return spawn.getWorld() != null && spawn.getWorld().equals(world)
                && Bukkit.getWorld(tournamentWorld) == null;
    }

    public boolean isTournamentActive() {
        return tournamentActive;
    }

    public @NotNull TournamentMode getActiveMode() {
        return activeMode;
    }

    public double getRarityLuckBonusPercent() {
        return rarityLuckBonusPercent;
    }

    public double getWeightBonusPercent() {
        return weightBonusPercent;
    }

    public long getRemainingTournamentSeconds() {
        if (!tournamentActive) {
            return 0L;
        }
        return Math.max(0L, (tournamentEndMillis - System.currentTimeMillis()) / 1000L);
    }

    public @NotNull List<TournamentSchedule> getSchedules() {
        return Collections.unmodifiableList(new ArrayList<>(schedules));
    }

    public @NotNull Map<FishRarity, RarityConfig> getRarityConfigs() {
        return Collections.unmodifiableMap(rarityConfigs);
    }

    public @Nullable Location getHologramLocation() {
        if (holoWorld == null || holoWorld.isBlank()) {
            return null;
        }
        World w = Bukkit.getWorld(holoWorld);
        return w != null ? new Location(w, holoX, holoY, holoZ) : null;
    }

    /*
     * Sets the native TextDisplay leaderboard hologram location and persists fishing.yml.
     */
    public synchronized void setHologramLocation(@NotNull Location loc) {
        if (loc.getWorld() == null) {
            return;
        }
        this.holoWorld = loc.getWorld().getName();
        this.holoX = loc.getX();
        this.holoY = loc.getY();
        this.holoZ = loc.getZ();
        saveDynamicConfig();
        hologramManager.respawnIfConfigured();
    }

    /*
     * Removes the active leaderboard hologram and clears its saved location.
     */
    public synchronized void removeHologram() {
        hologramManager.despawn();
        this.holoWorld = null;
        saveDynamicConfig();
    }

    /*
     * Adds or updates a scheduled tournament time (HH:mm) and persists fishing.yml.
     */
    public synchronized boolean addSchedule(@NotNull String timeHHmm, int durationMinutes, @NotNull TournamentMode mode) {
        if (!isValidHHmm(timeHHmm)) {
            return false;
        }
        schedules.removeIf(s -> s.timeHHmm().equals(timeHHmm));
        schedules.add(new TournamentSchedule(timeHHmm, Math.max(1, durationMinutes), mode));
        schedules.sort(Comparator.comparing(TournamentSchedule::timeHHmm));
        saveDynamicConfig();
        return true;
    }

    /*
     * Removes a scheduled tournament time (HH:mm) and persists fishing.yml.
     */
    public synchronized boolean removeSchedule(@NotNull String timeHHmm) {
        boolean removed = schedules.removeIf(s -> s.timeHHmm().equals(timeHHmm));
        if (removed) {
            saveDynamicConfig();
        }
        return removed;
    }

    public synchronized boolean addAllowedWorld(@NotNull String worldName) {
        boolean added = allowedWorlds.add(worldName.trim().toLowerCase(Locale.ROOT));
        if (added) {
            saveDynamicConfig();
        }
        return added;
    }

    public synchronized boolean removeAllowedWorld(@NotNull String worldName) {
        boolean removed = allowedWorlds.remove(worldName.trim().toLowerCase(Locale.ROOT));
        if (removed) {
            saveDynamicConfig();
        }
        return removed;
    }

    /*
     * Rolls a custom fish catch for a player, applying tournament Rarity & Weight boosts if active in Spawn.
     */
    public @NotNull RolledCatch rollCatch(@NotNull Player player) {
        boolean boosted = tournamentActive && isInTournamentWorld(player.getWorld());
        ThreadLocalRandom rng = ThreadLocalRandom.current();

        double totalWeight = 0.0;
        Map<FishRarity, Double> effectiveWeights = new EnumMap<>(FishRarity.class);
        for (FishRarity r : FishRarity.values()) {
            RarityConfig rc = rarityConfigs.get(r);
            double w = rc != null ? rc.weight() : r.getDefaultWeight();
            if (boosted && r.isHighRarity()) {
                w *= (1.0 + (rarityLuckBonusPercent / 100.0));
            }
            effectiveWeights.put(r, w);
            totalWeight += w;
        }

        double roll = rng.nextDouble() * totalWeight;
        FishRarity chosenRarity = FishRarity.COMMON;
        double acc = 0.0;
        for (Map.Entry<FishRarity, Double> e : effectiveWeights.entrySet()) {
            acc += e.getValue();
            if (roll <= acc) {
                chosenRarity = e.getKey();
                break;
            }
        }

        RarityConfig rc = rarityConfigs.get(chosenRarity);
        FishSpecies species = rc.species().get(rng.nextInt(rc.species().size()));
        double kg = rc.minKg() + (rng.nextDouble() * Math.max(0.1, rc.maxKg() - rc.minKg()));
        if (boosted) {
            kg *= (1.0 + (weightBonusPercent / 100.0));
        }
        kg = Math.round(kg * 100.0) / 100.0;

        CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
        double worth = primary.normalize(kg * rc.pricePerKg());
        boolean id = isIndonesian(player);

        ItemStack item = FishData.createFishItem(
                species.name(),
                species.material(),
                chosenRarity,
                kg,
                worth,
                player.getName(),
                primary.format(worth),
                id
        );
        FishData.CaughtFish caught = new FishData.CaughtFish(species.name(), chosenRarity, kg, worth, player.getName());
        return new RolledCatch(item, caught, rc.broadcast());
    }

    /*
     * Records a tournament catch when a player fishes inside the tournament world during an active event.
     */
    public void recordTournamentCatch(@NotNull Player player, @NotNull FishData.CaughtFish fish) {
        if (!tournamentActive || !isInTournamentWorld(player.getWorld())) {
            return;
        }
        TournamentScore score = scores.computeIfAbsent(player.getUniqueId(),
                u -> new TournamentScore(u, player.getName()));
        score.record(fish);
    }

    /*
     * Sells all custom fish in a player's inventory and pays out pooled worth via EconomyManager.
     */
    public @NotNull SellSummary sellAllFish(@NotNull Player player) {
        ItemStack[] contents = player.getInventory().getStorageContents();
        if (contents == null) {
            return new SellSummary(0, 0.0);
        }
        int count = 0;
        double total = 0.0;
        for (int i = 0; i < contents.length; i++) {
            ItemStack item = contents[i];
            FishData.CaughtFish fish = FishData.readFish(item);
            if (fish != null && item != null) {
                int amt = item.getAmount();
                count += amt;
                total += fish.worth() * amt;
                contents[i] = null;
            }
        }
        if (count <= 0) {
            return new SellSummary(0, 0.0);
        }
        player.getInventory().setStorageContents(contents);
        CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
        double earned = primary.normalize(total);
        plugin.getEconomyManager().deposit(player.getUniqueId(), player.getName(), primary.id(), earned);
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.25f);
        return new SellSummary(count, earned);
    }

    /*
     * Sells a single inventory slot containing a custom fish.
     */
    public @NotNull SellSummary sellFishSlot(@NotNull Player player, int slot) {
        ItemStack item = player.getInventory().getItem(slot);
        FishData.CaughtFish fish = FishData.readFish(item);
        if (fish == null || item == null) {
            return new SellSummary(0, 0.0);
        }
        int amt = item.getAmount();
        CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
        double earned = primary.normalize(fish.worth() * amt);
        player.getInventory().setItem(slot, null);
        plugin.getEconomyManager().deposit(player.getUniqueId(), player.getName(), primary.id(), earned);
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.25f);
        return new SellSummary(amt, earned);
    }

    /*
     * Starts a Spawn Fishing Tournament for the specified duration and scoring mode.
     */
    public synchronized boolean startTournament(int durationMinutes, @NotNull TournamentMode mode) {
        if (tournamentActive) {
            return false;
        }
        int mins = Math.max(1, durationMinutes);
        this.scores.clear();
        this.activeMode = mode;
        this.tournamentStartMillis = System.currentTimeMillis();
        this.tournamentEndMillis = tournamentStartMillis + (mins * 60_000L);
        this.tournamentActive = true;

        this.tournamentBossBar = BossBar.bossBar(
                Component.text("Fishing Tournament"),
                1.0f,
                BossBar.Color.BLUE,
                BossBar.Overlay.PROGRESS
        );

        for (Player p : Bukkit.getOnlinePlayers()) {
            p.showBossBar(tournamentBossBar);
            boolean id = isIndonesian(p);
            String msg = id
                    ? "Turnamen Mancing di Spawn DIMULAI! Mode: " + MessageService.hl(MessageStatus.INFO, mode.getLabel(true))
                            + " (" + mins + " menit) | Boost: +" + (int) rarityLuckBonusPercent + "% Rarity & +" + (int) weightBonusPercent + "% Berat!"
                    : "Spawn Fishing Tournament STARTED! Mode: " + MessageService.hl(MessageStatus.INFO, mode.getLabel(false))
                            + " (" + mins + "m) | Boost: +" + (int) rarityLuckBonusPercent + "% Rarity & +" + (int) weightBonusPercent + "% Weight!";
            plugin.getMessageService().sendStatus(p, MessageStatus.INFO, msg);
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.2f);
        }
        updateBossBar();
        hologramManager.updateText();
        return true;
    }

    /*
     * Ends the active Fishing Tournament, pays out Top 3 rewards, and broadcasts results.
     */
    public synchronized boolean stopTournament(boolean payoutRewards) {
        if (!tournamentActive) {
            return false;
        }
        this.tournamentActive = false;
        if (tournamentBossBar != null) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                p.hideBossBar(tournamentBossBar);
            }
            tournamentBossBar = null;
        }

        List<TournamentScore> top = getTopScores(3);
        CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
        if (payoutRewards && !top.isEmpty()) {
            for (int i = 0; i < top.size(); i++) {
                int place = i + 1;
                TournamentScore sc = top.get(i);
                TournamentReward rew = rewards.get(place);
                if (rew != null) {
                    if (rew.money() > 0.0) {
                        plugin.getEconomyManager().deposit(sc.getUuid(), sc.getName(), primary.id(), rew.money());
                    }
                    if (rew.levelExp() > 0L && plugin.getLevelManager().isEnabled()) {
                        Player online = Bukkit.getPlayer(sc.getUuid());
                        if (online != null) {
                            plugin.getLevelManager().addExp(online, rew.levelExp(), true);
                        }
                    }
                }
            }
        }

        StringBuilder summaryEn = new StringBuilder("Fishing Tournament ENDED! (" + activeMode.getLabel(false) + ")");
        StringBuilder summaryId = new StringBuilder("Turnamen Mancing SELESAI! (" + activeMode.getLabel(true) + ")");
        if (top.isEmpty()) {
            summaryEn.append("<newline>No fish were caught during this tournament.");
            summaryId.append("<newline>Tidak ada ikan yang tertangkap pada turnamen ini.");
        } else {
            for (int i = 0; i < top.size(); i++) {
                TournamentScore sc = top.get(i);
                String line = "<newline>#" + (i + 1) + " " + MessageService.hl(MessageStatus.SUCCESS, sc.getName())
                        + " - " + FishData.formatWeight(sc.getScore(activeMode));
                summaryEn.append(line);
                summaryId.append(line);
            }
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            plugin.getMessageService().sendStatus(p, MessageStatus.SUCCESS,
                    isIndonesian(p) ? summaryId.toString() : summaryEn.toString());
        }

        hologramManager.updateText();
        return true;
    }

    /*
     * Shows the active tournament BossBar to a newly joined player.
     */
    public void handlePlayerJoin(@NotNull Player player) {
        if (tournamentActive && tournamentBossBar != null) {
            player.showBossBar(tournamentBossBar);
        }
    }

    /*
     * Returns the top N tournament scores sorted by the active scoring mode.
     */
    public @NotNull List<TournamentScore> getTopScores(int limit) {
        List<TournamentScore> list = new ArrayList<>(scores.values());
        list.sort(Comparator.comparingDouble((TournamentScore s) -> s.getScore(activeMode)).reversed());
        return list.size() > limit ? list.subList(0, limit) : list;
    }

    /*
     * Computes the next upcoming scheduled tournament and seconds remaining until it starts.
     */
    public @Nullable NextScheduleInfo getNextSchedule() {
        if (schedules.isEmpty()) {
            return null;
        }
        LocalDateTime now = LocalDateTime.now(ZONE);
        LocalDate today = now.toLocalDate();
        NextScheduleInfo best = null;
        for (TournamentSchedule sc : schedules) {
            LocalTime t = LocalTime.parse(sc.timeHHmm(), HH_MM);
            LocalDateTime candidate = LocalDateTime.of(today, t);
            if (!candidate.isAfter(now)) {
                candidate = candidate.plusDays(1);
            }
            long secs = Math.max(0L, Duration.between(now, candidate).getSeconds());
            if (best == null || secs < best.secondsUntil()) {
                best = new NextScheduleInfo(sc, secs);
            }
        }
        return best;
    }

    /*
     * Formats seconds into compact human-readable countdown (e.g. 2h 14m 05s).
     */
    public static @NotNull String formatCountdown(long totalSeconds) {
        long s = Math.max(0L, totalSeconds);
        long hours = s / 3600L;
        long mins = (s % 3600L) / 60L;
        long secs = s % 60L;
        if (hours > 0L) {
            return String.format(Locale.US, "%dh %02dm %02ds", hours, mins, secs);
        }
        return String.format(Locale.US, "%02dm %02ds", mins, secs);
    }

    /*
     * Stops the scheduler, hides BossBar, and despawns the hologram cleanly on shutdown.
     */
    public void shutdown() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
        if (tournamentBossBar != null) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                p.hideBossBar(tournamentBossBar);
            }
            tournamentBossBar = null;
        }
        hologramManager.despawn();
    }

    private void startTickTask() {
        final int[] tickCounter = {0};
        this.tickTask = Bukkit.getAsyncScheduler().runAtFixedRate(plugin, task -> {
            if (!enabled) {
                return;
            }
            tickCounter[0]++;
            if (tournamentActive) {
                if (System.currentTimeMillis() >= tournamentEndMillis) {
                    Bukkit.getGlobalRegionScheduler().run(plugin, t -> stopTournament(true));
                } else {
                    updateBossBar();
                    if (tickCounter[0] % 2 == 0) {
                        hologramManager.updateText();
                    }
                }
            } else {
                checkSchedules();
                if (tickCounter[0] % 5 == 0) {
                    hologramManager.updateText();
                }
            }
        }, 1L, 1L, TimeUnit.SECONDS);
    }

    private void checkSchedules() {
        if (schedules.isEmpty()) {
            return;
        }
        LocalDateTime now = LocalDateTime.now(ZONE);
        String curHHmm = now.format(HH_MM);
        String triggerKey = now.toLocalDate() + "_" + curHHmm;
        if (triggerKey.equals(lastTriggeredKey)) {
            return;
        }
        for (TournamentSchedule sc : schedules) {
            if (sc.timeHHmm().equals(curHHmm)) {
                lastTriggeredKey = triggerKey;
                Bukkit.getGlobalRegionScheduler().run(plugin, t -> startTournament(sc.durationMinutes(), sc.mode()));
                break;
            }
        }
    }

    private void updateBossBar() {
        BossBar bar = this.tournamentBossBar;
        if (bar == null || !tournamentActive) {
            return;
        }
        long totalMs = Math.max(1L, tournamentEndMillis - tournamentStartMillis);
        long remMs = Math.max(0L, tournamentEndMillis - System.currentTimeMillis());
        float progress = Math.max(0.0f, Math.min(1.0f, (float) remMs / (float) totalMs));
        List<TournamentScore> top = getTopScores(1);
        String leader = top.isEmpty()
                ? "None"
                : top.get(0).getName() + " (" + FishData.formatWeight(top.get(0).getScore(activeMode)) + ")";
        String text = "<#48CAE4><bold>Fishing Tournament</bold></#48CAE4> <gray>|</gray> "
                + "<white>" + activeMode.getLabel(false) + "</white> <gray>|</gray> "
                + "<#FFD166>#1 " + TextUtil.escape(leader) + "</#FFD166> <gray>|</gray> "
                + "<#00E676>" + formatCountdown(remMs / 1000L) + "</#00E676>";
        bar.name(TextUtil.parse(text));
        bar.progress(progress);
    }

    private static boolean isValidHHmm(@NotNull String raw) {
        if (!raw.matches("^\\d{2}:\\d{2}$")) {
            return false;
        }
        try {
            LocalTime.parse(raw, HH_MM);
            return true;
        } catch (Exception ex) {
            return false;
        }
    }

    private boolean isIndonesian(@NotNull Player player) {
        return plugin.getLanguageManager().getEffectiveLanguage(player).code().toLowerCase(Locale.ROOT).startsWith("id");
    }
}
