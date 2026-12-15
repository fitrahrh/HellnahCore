package com.harukiyu.hellnahcore.level;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.database.PlayerData;
import com.harukiyu.hellnahcore.economy.CurrencyDefinition;
import com.harukiyu.hellnahcore.util.TextUtil;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/*
 * Manages Player Level progression ([Lv. 1✩]), 5 survival EXP sources, anti-exploit caps,
 * milestone rewards, server-wide Level EXP boosts, and Top Level rankings.
 */
public final class LevelManager {

    /*
     * Ranked snapshot row for Top Level leaderboards.
     */
    public record LevelEntry(@NotNull UUID uuid, @NotNull String name, int level, long exp) {
    }

    /*
     * Per-minute mob EXP sliding window tracker for anti-AFK-farm enforcement.
     */
    private static final class MinuteCap {
        private long windowStartMs;
        private long earned;
    }

    private final HellnahCore plugin;
    private final File file;
    private boolean enabled = true;
    private int maxLevel = 200;
    private double baseExp = 250.0;
    private double exponent = 1.45;
    private long mobExpCapPerMinute = 400L;
    private long pvpCooldownSeconds = 600L;
    private boolean ignoreSilkTouch = true;

    private boolean mobSourceEnabled = true;
    private long mobNormalExp = 8L;
    private long mobEliteExp = 75L;
    private long mobBossExp = 500L;
    private final Set<EntityType> eliteTypes = new HashSet<>();
    private final Set<EntityType> bossTypes = new HashSet<>();

    private boolean farmingSourceEnabled = true;
    private long matureCropExp = 4L;
    private long naturalOreExp = 10L;

    private boolean exploreSourceEnabled = true;
    private long newBiomeExp = 60L;
    private long advancementExp = 80L;

    private boolean pvpSourceEnabled = true;
    private long pvpKillExp = 65L;

    private double moneyPerLevel = 250.0;
    private double milestone5Money = 1500.0;
    private int milestone10ExtraHome = 1;
    private long milestone10FlySeconds = 600L;

    private double boostMultiplier = 1.0;
    private long boostExpiresAtMs = 0L;

    private final Map<UUID, MinuteCap> mobMinuteCaps = new ConcurrentHashMap<>();
    private final Map<String, Long> pvpPairCooldowns = new ConcurrentHashMap<>();
    private final Set<String> playerPlacedBlocks = ConcurrentHashMap.newKeySet();

    /*
     * Initializes the LevelManager and loads levels.yml settings.
     */
    public LevelManager(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "levels.yml");
        reload();
    }

    /*
     * Reloads level curve, sources, anti-exploit rules, and rewards from levels.yml.
     */
    public synchronized void reload() {
        plugin.getConfigManager().ensureResource("levels.yml");
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        this.enabled = yaml.getBoolean("enabled", true);
        this.maxLevel = Math.max(10, yaml.getInt("max-level", 200));
        this.baseExp = Math.max(50.0, yaml.getDouble("curve.base-exp", 250.0));
        this.exponent = Math.max(1.0, yaml.getDouble("curve.exponent", 1.45));

        this.mobExpCapPerMinute = Math.max(50L, yaml.getLong("anti-exploit.mob-exp-cap-per-minute", 400L));
        this.pvpCooldownSeconds = Math.max(30L, yaml.getLong("anti-exploit.pvp-same-victim-cooldown-seconds", 600L));
        this.ignoreSilkTouch = yaml.getBoolean("anti-exploit.ignore-silk-touch-mining", true);

        this.mobSourceEnabled = yaml.getBoolean("sources.mob-kill.enabled", true);
        this.mobNormalExp = Math.max(0L, yaml.getLong("sources.mob-kill.normal", 8L));
        this.mobEliteExp = Math.max(0L, yaml.getLong("sources.mob-kill.mini-elite", 75L));
        this.mobBossExp = Math.max(0L, yaml.getLong("sources.mob-kill.boss", 500L));
        eliteTypes.clear();
        for (String name : yaml.getStringList("sources.mob-kill.mini-elite-types")) {
            parseEntityType(name, eliteTypes);
        }
        bossTypes.clear();
        for (String name : yaml.getStringList("sources.mob-kill.boss-types")) {
            parseEntityType(name, bossTypes);
        }

        this.farmingSourceEnabled = yaml.getBoolean("sources.farming.enabled", true);
        this.matureCropExp = Math.max(0L, yaml.getLong("sources.farming.mature-crop-exp", 4L));
        this.naturalOreExp = Math.max(0L, yaml.getLong("sources.farming.natural-ore-exp", 10L));

        this.exploreSourceEnabled = yaml.getBoolean("sources.exploration.enabled", true);
        this.newBiomeExp = Math.max(0L, yaml.getLong("sources.exploration.new-biome-exp", 60L));
        this.advancementExp = Math.max(0L, yaml.getLong("sources.exploration.advancement-exp", 80L));

        this.pvpSourceEnabled = yaml.getBoolean("sources.pvp-kill.enabled", true);
        this.pvpKillExp = Math.max(0L, yaml.getLong("sources.pvp-kill.exp", 65L));

        this.moneyPerLevel = Math.max(0.0, yaml.getDouble("rewards.money-per-level", 250.0));
        this.milestone5Money = Math.max(0.0, yaml.getDouble("rewards.milestone-every-5-money", 1500.0));
        this.milestone10ExtraHome = Math.max(0, yaml.getInt("rewards.milestone-every-10-extra-home", 1));
        this.milestone10FlySeconds = Math.max(0L, yaml.getLong("rewards.milestone-every-10-fly-seconds", 600L));
    }

    /*
     * Returns whether the Player Level module is enabled.
     */
    public boolean isEnabled() {
        return enabled;
    }

    /*
     * Returns the maximum attainable player level.
     */
    public int getMaxLevel() {
        return maxLevel;
    }

    /*
     * Computes the EXP needed to advance from the given level to the next level.
     */
    public long getRequiredExp(int level) {
        int clamped = Math.max(1, level);
        return Math.max(100L, Math.round(baseExp * Math.pow(clamped, exponent)));
    }

    /*
     * Returns the player's current level.
     */
    public int getLevel(@NotNull UUID uuid) {
        return plugin.getPlayerDataManager().getData(uuid).getPlayerLevel();
    }

    /*
     * Returns the player's current EXP progress toward the next level.
     */
    public long getExp(@NotNull UUID uuid) {
        return plugin.getPlayerDataManager().getData(uuid).getPlayerLevelExp();
    }

    /*
     * Formats the evolving MiniMessage level prefix (e.g. [Lv. 1✩]) with trailing space.
     */
    public @NotNull String formatPrefix(int level) {
        String core = "[Lv. " + level + "✩]";
        if (level >= 100) {
            return "<gradient:#ff2a2a:#FFD166>" + core + "</gradient> ";
        }
        if (level >= 75) {
            return "<#ff2a2a>" + core + "</#ff2a2a> ";
        }
        if (level >= 50) {
            return "<#FFD166>" + core + "</#FFD166> ";
        }
        if (level >= 25) {
            return "<#48CAE4>" + core + "</#48CAE4> ";
        }
        if (level >= 10) {
            return "<#00E676>" + core + "</#00E676> ";
        }
        return "<gray>" + core + "</gray> ";
    }

    /*
     * Formats the compact level badge without trailing space for placeholders and nametags.
     */
    public @NotNull String formatBadge(int level) {
        return formatPrefix(level).trim();
    }

    /*
     * Returns the current server-wide Level EXP boost multiplier (1.0 when inactive).
     */
    public double getActiveBoostMultiplier() {
        if (boostExpiresAtMs > 0L && System.currentTimeMillis() < boostExpiresAtMs) {
            return boostMultiplier;
        }
        boostMultiplier = 1.0;
        boostExpiresAtMs = 0L;
        return 1.0;
    }

    /*
     * Returns formatted remaining duration for the server Level EXP boost.
     */
    public @NotNull String getBoostRemainingFormatted() {
        long remMs = boostExpiresAtMs - System.currentTimeMillis();
        if (remMs <= 0L) {
            return "0s";
        }
        return TextUtil.formatDuration((remMs + 999L) / 1000L);
    }

    /*
     * Starts a server-wide Level EXP boost multiplier for the given duration in seconds.
     */
    public void startExpBoost(double multiplier, long durationSeconds) {
        this.boostMultiplier = Math.max(1.0, Math.min(10.0, multiplier));
        this.boostExpiresAtMs = System.currentTimeMillis() + (Math.max(10L, durationSeconds) * 1000L);
        for (Player online : Bukkit.getOnlinePlayers()) {
            plugin.getMessageService().sendKey(online, "level.boost_started",
                    Placeholder.unparsed("mult", String.format(Locale.US, "%.1f", this.boostMultiplier)),
                    Placeholder.unparsed("time", TextUtil.formatDuration(durationSeconds)));
        }
    }

    /*
     * Grants survival level EXP to a player with boost multiplication and multi-level-up handling.
     */
    public void addExp(@NotNull Player player, long rawExp, boolean notifyActionBar) {
        if (!enabled || rawExp <= 0L) {
            return;
        }
        PlayerData data = plugin.getPlayerDataManager().getOrCreate(player);
        if (data.getPlayerLevel() >= maxLevel) {
            return;
        }
        long gained = Math.max(1L, Math.round(rawExp * getActiveBoostMultiplier()));
        long nextExp = data.getPlayerLevelExp() + gained;
        int level = data.getPlayerLevel();
        int levelsGained = 0;

        while (level < maxLevel) {
            long req = getRequiredExp(level);
            if (nextExp < req) {
                break;
            }
            nextExp -= req;
            level++;
            levelsGained++;
            grantLevelRewards(player, data, level);
        }
        if (level >= maxLevel) {
            nextExp = 0L;
        }

        data.setPlayerLevel(level);
        data.setPlayerLevelExp(nextExp);
        plugin.getPlayerDataManager().saveAsync(data);

        if (levelsGained > 0) {
            handleLevelUpFeedback(player, level);
            plugin.getTabNametagManager().updatePlayer(player);
        } else if (notifyActionBar && !plugin.getCombatTagManager().isTagged(player.getUniqueId())
                && !plugin.getFlyManager().isFlyActive(player)) {
            long req = getRequiredExp(level);
            String bar = plugin.getLanguageManager().getRaw("dialog.level_exp_bar", player);
            player.sendActionBar(TextUtil.parse(bar,
                    Placeholder.unparsed("gain", String.valueOf(gained)),
                    Placeholder.unparsed("level", String.valueOf(level)),
                    Placeholder.unparsed("exp", String.valueOf(nextExp)),
                    Placeholder.unparsed("req", String.valueOf(req))));
        }
    }

    /*
     * Awards mob kill EXP subject to the per-minute anti-AFK-farm cap.
     */
    public void handleMobKill(@NotNull Player killer, @NotNull EntityType type) {
        if (!enabled || !mobSourceEnabled) {
            return;
        }
        long base;
        if (bossTypes.contains(type)) {
            base = mobBossExp;
        } else if (eliteTypes.contains(type)) {
            base = mobEliteExp;
        } else {
            base = mobNormalExp;
        }
        if (base <= 0L) {
            return;
        }
        if (!bossTypes.contains(type) && !consumeMobCap(killer.getUniqueId(), base)) {
            return;
        }
        addExp(killer, base, true);
    }

    /*
     * Awards PvP kill EXP subject to the per-victim anti-boost cooldown.
     */
    public void handlePvpKill(@NotNull Player killer, @NotNull Player victim) {
        if (!enabled || !pvpSourceEnabled || pvpKillExp <= 0L) {
            return;
        }
        if (killer.getUniqueId().equals(victim.getUniqueId())) {
            return;
        }
        String pairKey = killer.getUniqueId() + ":" + victim.getUniqueId();
        long now = System.currentTimeMillis();
        Long last = pvpPairCooldowns.get(pairKey);
        if (last != null && (now - last) < (pvpCooldownSeconds * 1000L)) {
            return;
        }
        pvpPairCooldowns.put(pairKey, now);
        addExp(killer, pvpKillExp, true);
    }

    /*
     * Awards farming or natural ore mining EXP if enabled.
     */
    public void handleFarmingOrMining(@NotNull Player player, boolean isOre) {
        if (!enabled || !farmingSourceEnabled) {
            return;
        }
        long amount = isOre ? naturalOreExp : matureCropExp;
        if (amount > 0L) {
            addExp(player, amount, false);
        }
    }

    /*
     * Awards first-time biome discovery EXP if the biome has never been visited by this player.
     */
    public void handleBiomeVisit(@NotNull Player player, @NotNull String biomeKey) {
        if (!enabled || !exploreSourceEnabled || newBiomeExp <= 0L) {
            return;
        }
        String clean = biomeKey.trim().toLowerCase(Locale.ROOT);
        PlayerData data = plugin.getPlayerDataManager().getOrCreate(player);
        if (data.getVisitedBiomes().add(clean)) {
            plugin.getMessageService().sendKey(player, "level.biome_discovered",
                    Placeholder.unparsed("biome", clean.replace('_', ' ')),
                    Placeholder.unparsed("exp", String.valueOf(newBiomeExp)));
            addExp(player, newBiomeExp, false);
        }
    }

    /*
     * Awards advancement completion EXP.
     */
    public void handleAdvancement(@NotNull Player player) {
        if (!enabled || !exploreSourceEnabled || advancementExp <= 0L) {
            return;
        }
        addExp(player, advancementExp, true);
    }

    /*
     * Records a player-placed block coordinate to prevent ore place-and-break exploits.
     */
    public void markPlacedBlock(@NotNull String world, int x, int y, int z) {
        if (playerPlacedBlocks.size() > 50_000) {
            playerPlacedBlocks.clear();
        }
        playerPlacedBlocks.add(world + ":" + x + ":" + y + ":" + z);
    }

    /*
     * Checks and removes a placed block marker; returns true if the block was player-placed.
     */
    public boolean consumePlacedBlock(@NotNull String world, int x, int y, int z) {
        return playerPlacedBlocks.remove(world + ":" + x + ":" + y + ":" + z);
    }

    /*
     * Returns whether Silk Touch ore mining should be excluded from EXP gains.
     */
    public boolean isIgnoreSilkTouch() {
        return ignoreSilkTouch;
    }

    /*
     * Sets a player's level directly via admin command and resets overflow EXP.
     */
    public void setLevelAdmin(@NotNull UUID uuid, int targetLevel) {
        PlayerData data = plugin.getPlayerDataManager().getData(uuid);
        data.setPlayerLevel(Math.max(1, Math.min(maxLevel, targetLevel)));
        data.setPlayerLevelExp(0L);
        plugin.getPlayerDataManager().saveAsync(data);
        Player online = Bukkit.getPlayer(uuid);
        if (online != null && online.isOnline()) {
            plugin.getTabNametagManager().updatePlayer(online);
        }
    }

    /*
     * Adds EXP to an online or offline player via admin command.
     */
    public void addExpAdmin(@NotNull UUID uuid, long amount) {
        if (amount <= 0L) {
            return;
        }
        Player online = Bukkit.getPlayer(uuid);
        if (online != null && online.isOnline()) {
            addExp(online, amount, false);
            return;
        }
        PlayerData data = plugin.getPlayerDataManager().getData(uuid);
        long nextExp = data.getPlayerLevelExp() + amount;
        int lvl = data.getPlayerLevel();
        while (lvl < maxLevel && nextExp >= getRequiredExp(lvl)) {
            nextExp -= getRequiredExp(lvl);
            lvl++;
        }
        data.setPlayerLevel(lvl);
        data.setPlayerLevelExp(lvl >= maxLevel ? 0L : nextExp);
        plugin.getPlayerDataManager().saveAsync(data);
    }

    /*
     * Deducts EXP from a player via admin command without dropping below zero.
     */
    public void takeExpAdmin(@NotNull UUID uuid, long amount) {
        PlayerData data = plugin.getPlayerDataManager().getData(uuid);
        data.setPlayerLevelExp(Math.max(0L, data.getPlayerLevelExp() - Math.max(0L, amount)));
        plugin.getPlayerDataManager().saveAsync(data);
    }

    /*
     * Resets a player's level and EXP back to Level 1.
     */
    public void resetAdmin(@NotNull UUID uuid) {
        setLevelAdmin(uuid, 1);
    }

    /*
     * Builds a sorted Top Level leaderboard snapshot from cached player records.
     */
    public @NotNull List<LevelEntry> getTopLevels(int limit) {
        List<LevelEntry> entries = new ArrayList<>();
        for (PlayerData pd : plugin.getPlayerDataManager().getAllCached()) {
            entries.add(new LevelEntry(pd.getPlayerUuid(), pd.getUsername(), pd.getPlayerLevel(), pd.getPlayerLevelExp()));
        }
        entries.sort(Comparator.comparingInt(LevelEntry::level).reversed()
                .thenComparing(Comparator.comparingLong(LevelEntry::exp).reversed()));
        return entries.size() > limit ? entries.subList(0, limit) : entries;
    }

    /*
     * Grants automatic money and milestone rewards upon reaching a new level.
     */
    private void grantLevelRewards(@NotNull Player player, @NotNull PlayerData data, int newLevel) {
        CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
        double totalMoney = moneyPerLevel;
        if (newLevel % 5 == 0) {
            totalMoney += milestone5Money;
        }
        if (totalMoney > 0.0) {
            plugin.getEconomyManager().deposit(player.getUniqueId(), player.getName(), primary.id(), totalMoney);
        }
        if (newLevel % 10 == 0) {
            if (milestone10ExtraHome > 0) {
                data.setExtraHomes(data.getExtraHomes() + milestone10ExtraHome);
            }
            if (milestone10FlySeconds > 0L) {
                data.setFlyTimeSeconds(data.getFlyTimeSeconds() + milestone10FlySeconds);
            }
            plugin.getMessageService().sendKey(player, "level.milestone_bonus",
                    Placeholder.unparsed("level", String.valueOf(newLevel)),
                    Placeholder.unparsed("homes", String.valueOf(milestone10ExtraHome)),
                    Placeholder.unparsed("fly", TextUtil.formatDuration(milestone10FlySeconds)));
        }
    }

    /*
     * Sends chat notification, level-up title, and audio fanfare.
     */
    private void handleLevelUpFeedback(@NotNull Player player, int newLevel) {
        CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
        double reward = moneyPerLevel + (newLevel % 5 == 0 ? milestone5Money : 0.0);
        plugin.getMessageService().sendKey(player, "level.leveled_up",
                Placeholder.unparsed("level", String.valueOf(newLevel)),
                Placeholder.unparsed("money", primary.format(reward)));

        String titleRaw = plugin.getLanguageManager().getRaw("dialog.level_up_title", player);
        String subRaw = plugin.getLanguageManager().getRaw("dialog.level_up_subtitle", player);
        player.showTitle(Title.title(
                TextUtil.parse(titleRaw, Placeholder.unparsed("level", String.valueOf(newLevel))),
                TextUtil.parse(subRaw, Placeholder.unparsed("level", String.valueOf(newLevel))),
                Title.Times.times(Duration.ofMillis(250), Duration.ofMillis(2000), Duration.ofMillis(500))
        ));
        PlayerData pd = plugin.getPlayerDataManager().get(player.getUniqueId());
        if (pd == null || pd.isServerSoundsEnabled()) {
            player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.15f);
        }
    }

    /*
     * Enforces the per-minute mob kill EXP rate cap.
     */
    private boolean consumeMobCap(@NotNull UUID uuid, long amount) {
        long now = System.currentTimeMillis();
        MinuteCap cap = mobMinuteCaps.computeIfAbsent(uuid, k -> {
            MinuteCap mc = new MinuteCap();
            mc.windowStartMs = now;
            return mc;
        });
        synchronized (cap) {
            if (now - cap.windowStartMs >= 60_000L) {
                cap.windowStartMs = now;
                cap.earned = 0L;
            }
            if (cap.earned + amount > mobExpCapPerMinute) {
                return false;
            }
            cap.earned += amount;
            return true;
        }
    }

    /*
     * Parses a Bukkit EntityType safely into the target set.
     */
    private static void parseEntityType(@NotNull String name, @NotNull Set<EntityType> target) {
        try {
            target.add(EntityType.valueOf(name.trim().toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException ignored) {
        }
    }
}
