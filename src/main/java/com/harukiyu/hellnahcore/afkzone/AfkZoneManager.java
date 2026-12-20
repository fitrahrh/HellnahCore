package com.harukiyu.hellnahcore.afkzone;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.economy.CurrencyDefinition;
import com.harukiyu.hellnahcore.enchant.CustomEnchantManager;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.message.MessageStatus;
import com.harukiyu.hellnahcore.util.TextUtil;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

/*
 * Manages AFK Zones (in-game cuboid wand setup, per-region IP account limits,
 * customizable 5-rarity reward tables with held items or console commands,
 * and live Title/Subtitle countdown display).
 */
public final class AfkZoneManager {

    /*
     * Per-player live AFK Zone tracking state.
     */
    private static final class PlayerZoneState {
        private final String zoneKey;
        private int elapsedSeconds;
        private int totalSecondsInZone;

        private PlayerZoneState(@NotNull String zoneKey) {
            this.zoneKey = zoneKey;
        }
    }

    private static final Title.Times TITLE_TIMES = Title.Times.times(
            Duration.ZERO,
            Duration.ofMillis(1600L),
            Duration.ofMillis(250L)
    );

    private final HellnahCore plugin;
    private final File configFile;
    private final NamespacedKey wandKey;

    private boolean enabled = true;
    private int defaultIntervalSeconds = 600;
    private int defaultMaxAccountsPerIp = 2;

    private final Map<AfkZoneRarity, Double> templateWeights = new EnumMap<>(AfkZoneRarity.class);
    private final Map<AfkZoneRarity, List<AfkZoneReward>> templateRewards = new EnumMap<>(AfkZoneRarity.class);
    private final Map<String, AfkZoneRegion> zonesByKey = new LinkedHashMap<>();

    private final Map<UUID, Location> pos1ByPlayer = new ConcurrentHashMap<>();
    private final Map<UUID, Location> pos2ByPlayer = new ConcurrentHashMap<>();
    private final Map<UUID, PlayerZoneState> activeStates = new ConcurrentHashMap<>();

    private @Nullable ScheduledTask tickTask;

    /*
     * Initializes AfkZoneManager, loads afkzone.yml, and starts the 1-second reward loop.
     */
    public AfkZoneManager(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
        this.configFile = new File(plugin.getDataFolder(), "afkzone.yml");
        this.wandKey = new NamespacedKey(plugin, "afkzone_wand");
        reload();
        startTickTask();
    }

    /*
     * Reloads afkzone.yml defaults, 5-rarity templates, and all saved AFK Zone regions.
     */
    public synchronized void reload() {
        plugin.getConfigManager().ensureResource("afkzone.yml");
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(configFile);

        this.enabled = cfg.getBoolean("enabled", true);
        this.defaultIntervalSeconds = Math.max(10, cfg.getInt("defaults.reward-interval-seconds", 600));
        this.defaultMaxAccountsPerIp = cfg.getInt("defaults.max-accounts-per-ip", 2);

        templateWeights.clear();
        templateRewards.clear();
        ConfigurationSection tplSec = cfg.getConfigurationSection("default-template");
        for (AfkZoneRarity r : AfkZoneRarity.values()) {
            ConfigurationSection sub = tplSec != null ? tplSec.getConfigurationSection(r.name()) : null;
            templateWeights.put(r, sub != null ? Math.max(0.0, sub.getDouble("weight", r.getDefaultWeight())) : r.getDefaultWeight());
            templateRewards.put(r, parseRewardList(sub));
        }

        zonesByKey.clear();
        ConfigurationSection zonesSec = cfg.getConfigurationSection("zones");
        if (zonesSec != null) {
            for (String zName : zonesSec.getKeys(false)) {
                ConfigurationSection zSec = zonesSec.getConfigurationSection(zName);
                if (zSec == null) {
                    continue;
                }
                String world = Objects.requireNonNullElse(zSec.getString("region.world"), "world");
                AfkZoneRegion region = new AfkZoneRegion(
                        zName,
                        world,
                        zSec.getInt("region.minX"),
                        zSec.getInt("region.minY"),
                        zSec.getInt("region.minZ"),
                        zSec.getInt("region.maxX"),
                        zSec.getInt("region.maxY"),
                        zSec.getInt("region.maxZ"),
                        zSec.getInt("reward-interval-seconds", defaultIntervalSeconds),
                        zSec.getInt("max-accounts-per-ip", defaultMaxAccountsPerIp)
                );
                region.setEnabled(zSec.getBoolean("enabled", true));
                region.setRequiredPermission(zSec.getString("permission", ""));

                ConfigurationSection rarSec = zSec.getConfigurationSection("rarities");
                for (AfkZoneRarity r : AfkZoneRarity.values()) {
                    ConfigurationSection sub = rarSec != null ? rarSec.getConfigurationSection(r.name()) : null;
                    if (sub != null) {
                        region.setRarityWeight(r, sub.getDouble("weight", templateWeights.getOrDefault(r, r.getDefaultWeight())));
                        region.getRewards(r).clear();
                        region.getRewards(r).addAll(parseRewardList(sub));
                    } else {
                        region.setRarityWeight(r, templateWeights.getOrDefault(r, r.getDefaultWeight()));
                        region.getRewards(r).clear();
                        region.getRewards(r).addAll(templateRewards.getOrDefault(r, List.of()));
                    }
                }
                zonesByKey.put(zName.toLowerCase(Locale.ROOT), region);
            }
        }
    }

    /*
     * Persists all configured AFK Zones and custom rarity rewards cleanly to afkzone.yml.
     */
    public synchronized void save() {
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(configFile);
        cfg.set("enabled", enabled);
        cfg.set("defaults.reward-interval-seconds", defaultIntervalSeconds);
        cfg.set("defaults.max-accounts-per-ip", defaultMaxAccountsPerIp);
        cfg.set("zones", null);

        for (AfkZoneRegion z : zonesByKey.values()) {
            String base = "zones." + z.getName();
            cfg.set(base + ".enabled", z.isEnabled());
            cfg.set(base + ".reward-interval-seconds", z.getRewardIntervalSeconds());
            cfg.set(base + ".max-accounts-per-ip", z.getMaxAccountsPerIp());
            cfg.set(base + ".permission", z.getRequiredPermission());
            cfg.set(base + ".region.world", z.getWorldName());
            cfg.set(base + ".region.minX", z.getMinX());
            cfg.set(base + ".region.minY", z.getMinY());
            cfg.set(base + ".region.minZ", z.getMinZ());
            cfg.set(base + ".region.maxX", z.getMaxX());
            cfg.set(base + ".region.maxY", z.getMaxY());
            cfg.set(base + ".region.maxZ", z.getMaxZ());

            for (AfkZoneRarity r : AfkZoneRarity.values()) {
                String rBase = base + ".rarities." + r.name();
                cfg.set(rBase + ".weight", z.getRarityWeight(r));
                List<Map<String, Object>> serialized = new ArrayList<>();
                for (AfkZoneReward rew : z.getRewards(r)) {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("display", rew.displayName());
                    if (rew.money() > 0.0) {
                        m.put("money", rew.money());
                    }
                    if (rew.levelExp() > 0L) {
                        m.put("level-exp", rew.levelExp());
                    }
                    if (rew.command() != null && !rew.command().isBlank()) {
                        m.put("command", rew.command());
                    }
                    if (rew.itemBase64() != null && !rew.itemBase64().isBlank()) {
                        m.put("item-b64", rew.itemBase64());
                    }
                    serialized.add(m);
                }
                cfg.set(rBase + ".rewards", serialized);
            }
        }

        try {
            cfg.save(configFile);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.WARNING, "Failed saving afkzone.yml: {0}", ex.getMessage());
        }
    }

    /*
     * Creates an AFK Zone Selection Wand item authenticated via PDC.
     */
    public @NotNull ItemStack createSelectionWand() {
        ItemStack wand = new ItemStack(Material.BLAZE_ROD);
        ItemMeta meta = wand.getItemMeta();
        if (meta != null) {
            meta.displayName(TextUtil.parse("<#FF8855><bold>AFK Zone Selection Wand</bold></#FF8855>"));
            meta.lore(List.of(
                    TextUtil.parse("<gray>Left-Click block:</gray> <yellow>Set Position 1</yellow>"),
                    TextUtil.parse("<gray>Right-Click block:</gray> <yellow>Set Position 2</yellow>"),
                    TextUtil.parse("<gray>Then run:</gray> <white>/hellnah afkzone create <name></white>")
            ));
            meta.getPersistentDataContainer().set(wandKey, PersistentDataType.BYTE, (byte) 1);
            wand.setItemMeta(meta);
        }
        return wand;
    }

    public boolean isSelectionWand(@Nullable ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        return meta != null && meta.getPersistentDataContainer().has(wandKey, PersistentDataType.BYTE);
    }

    public void setPos1(@NotNull UUID uuid, @NotNull Location loc) {
        pos1ByPlayer.put(uuid, loc.getBlock().getLocation());
    }

    public void setPos2(@NotNull UUID uuid, @NotNull Location loc) {
        pos2ByPlayer.put(uuid, loc.getBlock().getLocation());
    }

    public @Nullable Location getPos1(@NotNull UUID uuid) {
        return pos1ByPlayer.get(uuid);
    }

    public @Nullable Location getPos2(@NotNull UUID uuid) {
        return pos2ByPlayer.get(uuid);
    }

    /*
     * Creates a new AFK Zone from the admin's Pos1 & Pos2 selection, pre-filled with the 5-rarity template.
     */
    public synchronized @Nullable AfkZoneRegion createZoneFromSelection(@NotNull UUID adminUuid, @NotNull String name) {
        String key = name.trim().toLowerCase(Locale.ROOT);
        if (zonesByKey.containsKey(key)) {
            return null;
        }
        Location p1 = pos1ByPlayer.get(adminUuid);
        Location p2 = pos2ByPlayer.get(adminUuid);
        if (p1 == null || p2 == null || p1.getWorld() == null || p2.getWorld() == null || !p1.getWorld().equals(p2.getWorld())) {
            return null;
        }
        AfkZoneRegion region = new AfkZoneRegion(
                name.trim(),
                p1.getWorld().getName(),
                p1.getBlockX(), p1.getBlockY(), p1.getBlockZ(),
                p2.getBlockX(), p2.getBlockY(), p2.getBlockZ(),
                defaultIntervalSeconds,
                defaultMaxAccountsPerIp
        );
        for (AfkZoneRarity r : AfkZoneRarity.values()) {
            region.setRarityWeight(r, templateWeights.getOrDefault(r, r.getDefaultWeight()));
            region.getRewards(r).addAll(templateRewards.getOrDefault(r, List.of()));
        }
        zonesByKey.put(key, region);
        pos1ByPlayer.remove(adminUuid);
        pos2ByPlayer.remove(adminUuid);
        save();
        return region;
    }

    public synchronized boolean deleteZone(@NotNull String name) {
        boolean removed = zonesByKey.remove(name.trim().toLowerCase(Locale.ROOT)) != null;
        if (removed) {
            save();
        }
        return removed;
    }

    public synchronized @Nullable AfkZoneRegion getZone(@NotNull String name) {
        return zonesByKey.get(name.trim().toLowerCase(Locale.ROOT));
    }

    public synchronized @NotNull Collection<AfkZoneRegion> getAllZones() {
        return Collections.unmodifiableCollection(new ArrayList<>(zonesByKey.values()));
    }

    /*
     * Adds the exact ItemStack held in an admin's hand as a reward under the specified rarity.
     */
    public synchronized void addHeldItemReward(@NotNull AfkZoneRegion zone,
                                               @NotNull AfkZoneRarity rarity,
                                               @NotNull ItemStack item,
                                               @Nullable String customDisplay) {
        String display = (customDisplay != null && !customDisplay.isBlank())
                ? customDisplay.trim()
                : item.getAmount() + "x " + CustomEnchantManager.formatMaterialDisplay(item.getType());
        AfkZoneReward rew = new AfkZoneReward(display, 0.0, 0L, null, AfkZoneReward.serializeItem(item));
        zone.getRewards(rarity).add(rew);
        save();
    }

    /*
     * Adds a console command reward under the specified rarity.
     */
    public synchronized void addCommandReward(@NotNull AfkZoneRegion zone,
                                              @NotNull AfkZoneRarity rarity,
                                              @NotNull String command,
                                              @Nullable String customDisplay) {
        String cleanCmd = command.trim();
        if (cleanCmd.startsWith("/")) {
            cleanCmd = cleanCmd.substring(1);
        }
        String display = (customDisplay != null && !customDisplay.isBlank()) ? customDisplay.trim() : "/" + cleanCmd;
        AfkZoneReward rew = new AfkZoneReward(display, 0.0, 0L, cleanCmd, null);
        zone.getRewards(rarity).add(rew);
        save();
    }

    /*
     * Removes a 1-based indexed reward from a zone's rarity pool.
     */
    public synchronized boolean removeReward(@NotNull AfkZoneRegion zone,
                                             @NotNull AfkZoneRarity rarity,
                                             int oneBasedIndex) {
        List<AfkZoneReward> list = zone.getRewards(rarity);
        int idx = oneBasedIndex - 1;
        if (idx < 0 || idx >= list.size()) {
            return false;
        }
        list.remove(idx);
        save();
        return true;
    }

    public boolean isInAfkZone(@NotNull UUID uuid) {
        return activeStates.containsKey(uuid);
    }

    /*
     * Returns formatted remaining time until next reward for PlaceholderAPI, or "-" if not in a zone.
     */
    public @NotNull String getRemainingTimeFormatted(@NotNull UUID uuid) {
        PlayerZoneState state = activeStates.get(uuid);
        if (state == null) {
            return "-";
        }
        AfkZoneRegion zone = zonesByKey.get(state.zoneKey);
        if (zone == null) {
            return "-";
        }
        int rem = Math.max(0, zone.getRewardIntervalSeconds() - state.elapsedSeconds);
        return formatTime(rem);
    }

    /*
     * Cleans up transient selection and active zone state when a player disconnects.
     */
    public void cleanupPlayer(@NotNull UUID uuid) {
        pos1ByPlayer.remove(uuid);
        pos2ByPlayer.remove(uuid);
        activeStates.remove(uuid);
    }

    /*
     * Stops the 1-second AFK Zone loop cleanly on shutdown.
     */
    public void shutdown() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
        activeStates.clear();
    }

    private void startTickTask() {
        this.tickTask = Bukkit.getAsyncScheduler().runAtFixedRate(plugin, task -> {
            if (!enabled || zonesByKey.isEmpty()) {
                return;
            }
            tickAllPlayers();
        }, 1L, 1L, TimeUnit.SECONDS);
    }

    private void tickAllPlayers() {
        Map<String, Map<String, Integer>> ipCountsPerZone = new HashMap<>();
        List<Player> onlinePlayers = new ArrayList<>(Bukkit.getOnlinePlayers());

        for (Player player : onlinePlayers) {
            UUID uuid = player.getUniqueId();
            AfkZoneRegion matched = findZoneAt(player.getLocation());
            PlayerZoneState prev = activeStates.get(uuid);

            if (matched == null) {
                if (prev != null) {
                    activeStates.remove(uuid);
                    int stayed = prev.totalSecondsInZone;
                    boolean id = isIndonesian(player);
                    player.getScheduler().run(plugin, t -> {
                        if (!player.isOnline()) {
                            return;
                        }
                        player.clearTitle();
                        plugin.getMessageService().sendStatus(player, MessageStatus.INFO,
                                id ? "Anda keluar dari AFK Zone (Total waktu: " + MessageService.hl(MessageStatus.INFO, formatTime(stayed)) + ")."
                                        : "You left the AFK Zone (Total time: " + MessageService.hl(MessageStatus.INFO, formatTime(stayed)) + ").");
                    }, null);
                }
                continue;
            }

            if (!matched.getRequiredPermission().isEmpty()
                    && !player.hasPermission(matched.getRequiredPermission())
                    && !plugin.getPermissionService().isAdminOrAbove(player)) {
                continue;
            }

            String zoneKey = matched.getName().toLowerCase(Locale.ROOT);
            boolean newlyEntered = prev == null || !prev.zoneKey.equals(zoneKey);
            PlayerZoneState state = newlyEntered ? new PlayerZoneState(zoneKey) : prev;
            if (newlyEntered) {
                activeStates.put(uuid, state);
                boolean id = isIndonesian(player);
                int interval = matched.getRewardIntervalSeconds();
                player.getScheduler().run(plugin, t -> {
                    if (player.isOnline()) {
                        plugin.getMessageService().sendStatus(player, MessageStatus.INFO,
                                id ? "Anda memasuki AFK Zone " + MessageService.hl(MessageStatus.INFO, matched.getName())
                                        + "! Reward berikutnya dalam " + MessageService.hl(MessageStatus.INFO, formatTime(interval)) + "."
                                        : "You entered AFK Zone " + MessageService.hl(MessageStatus.INFO, matched.getName())
                                        + "! Next reward in " + MessageService.hl(MessageStatus.INFO, formatTime(interval)) + ".");
                    }
                }, null);
            }

            int maxPerIp = matched.getMaxAccountsPerIp();
            boolean ipBlocked = false;
            if (maxPerIp > 0 && !plugin.getPermissionService().isAdminOrAbove(player)) {
                String ip = extractIp(player);
                if (ip != null) {
                    Map<String, Integer> ipMap = ipCountsPerZone.computeIfAbsent(zoneKey, k -> new HashMap<>());
                    int curCount = ipMap.getOrDefault(ip, 0) + 1;
                    ipMap.put(ip, curCount);
                    if (curCount > maxPerIp) {
                        ipBlocked = true;
                    }
                }
            }

            boolean id = isIndonesian(player);
            if (ipBlocked) {
                String titleStr = "<#FF5555><bold>AFK ZONE</bold></#FF5555>";
                String subStr = id
                        ? "<gray>Batas akun per IP tercapai (Maks <white>" + maxPerIp + "</white>)</gray>"
                        : "<gray>IP account limit reached (Max <white>" + maxPerIp + "</white>)</gray>";
                showZoneTitle(player, titleStr, subStr);
                continue;
            }

            state.elapsedSeconds++;
            state.totalSecondsInZone++;

            int remaining = Math.max(0, matched.getRewardIntervalSeconds() - state.elapsedSeconds);
            String titleStr = "<#FF8855><bold>AFK ZONE</bold></#FF8855>";
            String subStr = id
                    ? "<gray>Reward berikutnya dalam: <#FFD166>" + formatTime(remaining) + "</#FFD166></gray>"
                    : "<gray>Next reward in: <#FFD166>" + formatTime(remaining) + "</#FFD166></gray>";
            showZoneTitle(player, titleStr, subStr);

            if (state.elapsedSeconds >= matched.getRewardIntervalSeconds()) {
                state.elapsedSeconds = 0;
                grantRandomReward(player, matched);
            }
        }
    }

    private void grantRandomReward(@NotNull Player player, @NotNull AfkZoneRegion zone) {
        List<AfkZoneRarity> validRarities = new ArrayList<>();
        double totalWeight = 0.0;
        for (AfkZoneRarity r : AfkZoneRarity.values()) {
            double w = zone.getRarityWeight(r);
            if (w > 0.0 && !zone.getRewards(r).isEmpty()) {
                validRarities.add(r);
                totalWeight += w;
            }
        }
        if (validRarities.isEmpty() || totalWeight <= 0.0) {
            return;
        }

        ThreadLocalRandom rng = ThreadLocalRandom.current();
        double roll = rng.nextDouble() * totalWeight;
        AfkZoneRarity chosenRarity = validRarities.get(0);
        double acc = 0.0;
        for (AfkZoneRarity r : validRarities) {
            acc += zone.getRarityWeight(r);
            if (roll <= acc) {
                chosenRarity = r;
                break;
            }
        }

        List<AfkZoneReward> pool = zone.getRewards(chosenRarity);
        if (pool.isEmpty()) {
            return;
        }
        AfkZoneReward reward = pool.get(rng.nextInt(pool.size()));
        final AfkZoneRarity finalRarity = chosenRarity;

        player.getScheduler().run(plugin, task -> {
            if (!player.isOnline()) {
                return;
            }
            if (reward.money() > 0.0) {
                CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
                plugin.getEconomyManager().deposit(player.getUniqueId(), player.getName(), primary.id(), reward.money());
            }
            if (reward.levelExp() > 0L && plugin.getLevelManager().isEnabled()) {
                plugin.getLevelManager().addExp(player, reward.levelExp(), true);
            }
            ItemStack item = reward.deserializeItem();
            if (item != null && !item.getType().isAir()) {
                Map<Integer, ItemStack> overflow = player.getInventory().addItem(item);
                for (ItemStack extra : overflow.values()) {
                    if (extra != null && !extra.getType().isAir()) {
                        player.getWorld().dropItemNaturally(player.getLocation(), extra);
                    }
                }
            }
            if (reward.command() != null && !reward.command().isBlank()) {
                String resolved = reward.command()
                        .replace("%player%", player.getName())
                        .replace("{player}", player.getName());
                Bukkit.getGlobalRegionScheduler().run(plugin, gt ->
                        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), resolved));
            }

            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.85f, 1.25f);
            boolean id = isIndonesian(player);
            String rarityLabel = finalRarity.getColorTag() + finalRarity.getDisplayName() + finalRarity.getColorCloseTag();
            String msg = id
                    ? "Reward AFK Zone [" + rarityLabel + "]: " + MessageService.hl(MessageStatus.SUCCESS, reward.displayName())
                    : "AFK Zone Reward [" + rarityLabel + "]: " + MessageService.hl(MessageStatus.SUCCESS, reward.displayName());
            plugin.getMessageService().sendStatus(player, MessageStatus.SUCCESS, msg);

            if (finalRarity.isBroadcast()) {
                for (Player online : Bukkit.getOnlinePlayers()) {
                    boolean oId = isIndonesian(online);
                    String bc = oId
                            ? MessageService.hl(MessageStatus.SUCCESS, player.getName()) + " mendapatkan reward AFK Zone "
                                    + rarityLabel + ": " + MessageService.hl(MessageStatus.SUCCESS, reward.displayName()) + "!"
                            : MessageService.hl(MessageStatus.SUCCESS, player.getName()) + " received a "
                                    + rarityLabel + " AFK Zone reward: " + MessageService.hl(MessageStatus.SUCCESS, reward.displayName()) + "!";
                    plugin.getMessageService().sendStatus(online, MessageStatus.SUCCESS, bc);
                }
            }
        }, null);
    }

    private void showZoneTitle(@NotNull Player player, @NotNull String titleMini, @NotNull String subMini) {
        Title title = Title.title(TextUtil.parse(titleMini), TextUtil.parse(subMini), TITLE_TIMES);
        player.getScheduler().run(plugin, t -> {
            if (player.isOnline()) {
                player.showTitle(title);
            }
        }, null);
    }

    private @Nullable AfkZoneRegion findZoneAt(@NotNull Location loc) {
        for (AfkZoneRegion z : zonesByKey.values()) {
            if (z.isEnabled() && z.contains(loc)) {
                return z;
            }
        }
        return null;
    }

    private static @NotNull List<AfkZoneReward> parseRewardList(@Nullable ConfigurationSection sec) {
        List<AfkZoneReward> out = new ArrayList<>();
        if (sec == null) {
            return out;
        }
        for (Map<?, ?> map : sec.getMapList("rewards")) {
            String display = map.get("display") != null ? String.valueOf(map.get("display")) : "Reward";
            double money = map.get("money") instanceof Number n ? Math.max(0.0, n.doubleValue()) : 0.0;
            long exp = map.get("level-exp") instanceof Number n ? Math.max(0L, n.longValue()) : 0L;
            String cmd = map.get("command") != null ? String.valueOf(map.get("command")) : null;
            String itemB64 = map.get("item-b64") != null ? String.valueOf(map.get("item-b64")) : null;
            out.add(new AfkZoneReward(display, money, exp, cmd, itemB64));
        }
        return out;
    }

    public static @NotNull String formatTime(int totalSeconds) {
        int s = Math.max(0, totalSeconds);
        int mins = s / 60;
        int secs = s % 60;
        return String.format(Locale.US, "%02d:%02d", mins, secs);
    }

    private static @Nullable String extractIp(@NotNull Player player) {
        InetSocketAddress addr = player.getAddress();
        if (addr == null || addr.getAddress() == null) {
            return null;
        }
        return addr.getAddress().getHostAddress();
    }

    private boolean isIndonesian(@NotNull Player player) {
        return plugin.getLanguageManager().getEffectiveLanguage(player).code().toLowerCase(Locale.ROOT).startsWith("id");
    }
}
