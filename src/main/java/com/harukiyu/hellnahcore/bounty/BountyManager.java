package com.harukiyu.hellnahcore.bounty;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.database.DatabaseManager;
import com.harukiyu.hellnahcore.economy.CurrencyDefinition;
import com.harukiyu.hellnahcore.guild.Guild;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.message.MessageStatus;
import com.harukiyu.hellnahcore.util.TextUtil;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.net.InetSocketAddress;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/*
 * Core Survival Bounty engine managing pooled player bounties, SQLite/MySQL persistence,
 * anti-same-IP and guildmate anti-collusion checks, online target glowing, and live ActionBar Bounty Tracker.
 */
public final class BountyManager {

    /*
     * Active ActionBar tracking session pointing a hunter toward an online bounty target.
     */
    private record TrackerSession(@NotNull ScheduledTask task, @NotNull UUID targetUuid, long expiresAt) {
    }

    private final HellnahCore plugin;
    private final DatabaseManager db;
    private final Map<UUID, BountyEntry> activeBounties = new ConcurrentHashMap<>();
    private final Map<UUID, TrackerSession> activeTrackers = new ConcurrentHashMap<>();
    private final Map<UUID, String> lastKnownIp = new ConcurrentHashMap<>();
    private final Map<UUID, Map<UUID, Long>> combatEngagements = new ConcurrentHashMap<>();

    private boolean enabled = true;
    private double minAmount = 500.0;
    private double placementTaxPercent = 5.0;
    private boolean preventSameIp = true;
    private boolean preventSameGuild = true;
    private boolean bypassWorldGuardPvp = true;
    private boolean glowOnlineTargets = true;
    private double trackerCost = 500.0;
    private int trackerDurationSeconds = 120;

    /*
     * Initializes BountyManager, loads bounty.yml, and restores active bounties asynchronously.
     */
    public BountyManager(@NotNull HellnahCore plugin, @NotNull DatabaseManager db) {
        this.plugin = plugin;
        this.db = db;
        reload();
        loadAsync();
    }

    /*
     * Reloads bounty.yml settings cleanly.
     */
    public synchronized void reload() {
        plugin.getConfigManager().ensureResource("bounty.yml");
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(new File(plugin.getDataFolder(), "bounty.yml"));
        this.enabled = cfg.getBoolean("enabled", true);
        this.minAmount = Math.max(1.0, cfg.getDouble("min-amount", 500.0));
        this.placementTaxPercent = Math.max(0.0, Math.min(50.0, cfg.getDouble("placement-tax-percent", 5.0)));
        this.preventSameIp = cfg.getBoolean("prevent-same-ip", true);
        this.preventSameGuild = cfg.getBoolean("prevent-same-guild", true);
        this.bypassWorldGuardPvp = cfg.getBoolean("bypass-worldguard-pvp", true);
        this.glowOnlineTargets = cfg.getBoolean("glow-online-targets", true);
        this.trackerCost = Math.max(0.0, cfg.getDouble("tracker.cost", 500.0));
        this.trackerDurationSeconds = Math.max(15, cfg.getInt("tracker.duration-seconds", 120));
    }

    /*
     * Loads all active bounties from hn_bounties asynchronously.
     */
    private void loadAsync() {
        db.executeAsync(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("SELECT * FROM " + db.getPrefix() + "bounties");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    UUID uuid = UUID.fromString(rs.getString("target_uuid"));
                    BountyEntry entry = new BountyEntry(
                            uuid,
                            rs.getString("target_name"),
                            rs.getDouble("total_amount"),
                            rs.getBoolean("block_same_guild"),
                            rs.getLong("created_at"),
                            rs.getLong("updated_at")
                    );
                    entry.loadContributors(rs.getString("contributors_data"));
                    activeBounties.put(uuid, entry);
                }
            }
            Bukkit.getGlobalRegionScheduler().run(plugin, task -> {
                for (BountyEntry entry : activeBounties.values()) {
                    Player online = Bukkit.getPlayer(entry.getTargetUuid());
                    if (online != null && online.isOnline()) {
                        applyTargetVisual(online, true);
                    }
                }
            });
        });
    }

    public boolean isEnabled() {
        return enabled;
    }

    public boolean isBypassWorldGuardPvp() {
        return bypassWorldGuardPvp;
    }

    /*
     * Records a player's IP address for offline-safe anti-same-IP bounty fraud detection.
     */
    public void recordPlayerIp(@NotNull Player player) {
        String ip = extractIp(player);
        if (ip != null) {
            lastKnownIp.put(player.getUniqueId(), ip);
        }
    }

    /*
     * Records a 30-second combat engagement so a hunted target may retaliate inside WorldGuard safezones.
     */
    public void recordCombatEngagement(@NotNull UUID bountyTargetUuid, @NotNull UUID hunterUuid) {
        combatEngagements.computeIfAbsent(bountyTargetUuid, k -> new ConcurrentHashMap<>())
                .put(hunterUuid, System.currentTimeMillis() + 30_000L);
    }

    /*
     * Returns whether a bounty target is currently engaged in retaliation combat against a specific hunter.
     */
    public boolean isCombatEngaged(@NotNull UUID bountyTargetUuid, @NotNull UUID hunterUuid) {
        Map<UUID, Long> map = combatEngagements.get(bountyTargetUuid);
        if (map == null) {
            return false;
        }
        Long until = map.get(hunterUuid);
        if (until == null || System.currentTimeMillis() > until) {
            map.remove(hunterUuid);
            return false;
        }
        return true;
    }

    /*
     * Returns whether two players share the same live or recently recorded IP address.
     */
    public boolean isSameIpBlocked(@NotNull UUID aUuid, @NotNull UUID bUuid) {
        if (!preventSameIp) {
            return false;
        }
        String ipA = resolveIp(aUuid);
        String ipB = resolveIp(bUuid);
        return ipA != null && ipA.equals(ipB);
    }

    /*
     * Returns whether claiming a target's bounty is blocked due to sharing the same Guild.
     */
    public boolean isSameGuildClaimBlocked(@NotNull UUID targetUuid, @NotNull UUID hunterUuid) {
        BountyEntry entry = activeBounties.get(targetUuid);
        if (entry == null || !preventSameGuild || !entry.isBlockSameGuild()) {
            return false;
        }
        Guild targetGuild = plugin.getGuildManager().getPlayerGuild(targetUuid);
        Guild hunterGuild = plugin.getGuildManager().getPlayerGuild(hunterUuid);
        return targetGuild != null && hunterGuild != null && targetGuild.getId().equals(hunterGuild.getId());
    }

    public double getMinAmount() {
        return minAmount;
    }

    public double getPlacementTaxPercent() {
        return placementTaxPercent;
    }

    public double getTrackerCost() {
        return trackerCost;
    }

    public int getTrackerDurationSeconds() {
        return trackerDurationSeconds;
    }

    /*
     * Returns all active bounties sorted by highest pooled reward first.
     */
    public @NotNull List<BountyEntry> getSortedBounties() {
        List<BountyEntry> list = new ArrayList<>(activeBounties.values());
        list.sort(Comparator.comparingDouble(BountyEntry::getTotalAmount).reversed());
        return list;
    }

    public @Nullable BountyEntry getBounty(@NotNull UUID targetUuid) {
        return activeBounties.get(targetUuid);
    }

    public boolean hasBounty(@NotNull UUID targetUuid) {
        return activeBounties.containsKey(targetUuid);
    }

    /*
     * Places or adds to a bounty on a target player with default same-guild protection enabled.
     */
    public boolean placeBounty(@NotNull Player placer, @NotNull OfflinePlayer target, double amount) {
        return placeBounty(placer, target, amount, true);
    }

    /*
     * Places or adds to a bounty on a target player with tax, anti-same-IP, and optional same-guild claim block.
     */
    public boolean placeBounty(@NotNull Player placer,
                               @NotNull OfflinePlayer target,
                               double amount,
                               boolean blockSameGuild) {
        if (!enabled) {
            return false;
        }
        recordPlayerIp(placer);
        UUID targetUuid = target.getUniqueId();
        String targetName = target.getName() != null ? target.getName() : targetUuid.toString().substring(0, 8);
        boolean id = isIndonesian(placer);

        if (placer.getUniqueId().equals(targetUuid)) {
            plugin.getMessageService().sendStatus(placer, MessageStatus.ERROR,
                    id ? "Anda tidak bisa memasang bounty pada diri sendiri!" : "You cannot place a bounty on yourself!");
            return false;
        }
        if (amount < minAmount || Double.isNaN(amount) || Double.isInfinite(amount)) {
            CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
            plugin.getMessageService().sendStatus(placer, MessageStatus.WARNING,
                    id ? "Minimal pemasangan bounty adalah " + MessageService.hl(MessageStatus.WARNING, primary.format(minAmount)) + "."
                            : "Minimum bounty amount is " + MessageService.hl(MessageStatus.WARNING, primary.format(minAmount)) + ".");
            return false;
        }

        Player onlineTarget = Bukkit.getPlayer(targetUuid);
        if (onlineTarget != null) {
            recordPlayerIp(onlineTarget);
        }
        if (isSameIpBlocked(placer.getUniqueId(), targetUuid)) {
            plugin.getMessageService().sendStatus(placer, MessageStatus.ERROR,
                    id ? "Tidak dapat memasang bounty pada pemain dengan alamat IP yang sama."
                            : "You cannot place a bounty on a player sharing the same IP address.");
            return false;
        }

        CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
        double totalCost = primary.normalize(amount * (1.0 + (placementTaxPercent / 100.0)));
        if (!plugin.getEconomyManager().has(placer.getUniqueId(), primary.id(), totalCost)) {
            plugin.getMessageService().sendStatus(placer, MessageStatus.ERROR,
                    id ? "Saldo tidak cukup! Dibutuhkan " + MessageService.hl(MessageStatus.ERROR, primary.format(totalCost)) + " (termasuk pajak)."
                            : "Insufficient funds! Requires " + MessageService.hl(MessageStatus.ERROR, primary.format(totalCost)) + " (including tax).");
            return false;
        }

        plugin.getEconomyManager().withdraw(placer.getUniqueId(), placer.getName(), primary.id(), totalCost);

        long now = System.currentTimeMillis();
        boolean effectiveGuildBlock = plugin.getGuildManager().getPlayerGuild(targetUuid) != null && blockSameGuild;
        BountyEntry entry = activeBounties.computeIfAbsent(targetUuid,
                u -> new BountyEntry(u, targetName, 0.0, effectiveGuildBlock, now, now));
        entry.setTargetName(targetName);
        if (effectiveGuildBlock) {
            entry.setBlockSameGuild(true);
        }
        entry.addContribution(placer.getUniqueId(), primary.normalize(amount));
        saveEntryAsync(entry);

        if (onlineTarget != null && onlineTarget.isOnline()) {
            applyTargetVisual(onlineTarget, true);
        }

        String formattedAdd = primary.format(amount);
        String formattedTotal = primary.format(entry.getTotalAmount());
        for (Player p : Bukkit.getOnlinePlayers()) {
            boolean pId = isIndonesian(p);
            String msg = pId
                    ? MessageService.hl(MessageStatus.WARNING, placer.getName()) + " memasang bounty "
                            + MessageService.hl(MessageStatus.WARNING, formattedAdd) + " pada "
                            + MessageService.hl(MessageStatus.WARNING, targetName) + "! Total hadiah: "
                            + MessageService.hl(MessageStatus.WARNING, formattedTotal)
                    : MessageService.hl(MessageStatus.WARNING, placer.getName()) + " placed a "
                            + MessageService.hl(MessageStatus.WARNING, formattedAdd) + " bounty on "
                            + MessageService.hl(MessageStatus.WARNING, targetName) + "! Total pool: "
                            + MessageService.hl(MessageStatus.WARNING, formattedTotal);
            plugin.getMessageService().sendStatus(p, MessageStatus.WARNING, msg);
        }
        placer.playSound(placer.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.1f);
        notifyPosterUpdate();
        return true;
    }

    /*
     * Claims an active bounty when a killer defeats a bounty target, enforcing anti-collusion checks.
     */
    public void handleBountyKill(@NotNull Player victim, @NotNull Player killer) {
        if (!enabled || victim.getUniqueId().equals(killer.getUniqueId())) {
            return;
        }
        BountyEntry entry = activeBounties.get(victim.getUniqueId());
        if (entry == null) {
            return;
        }
        recordPlayerIp(victim);
        recordPlayerIp(killer);
        if (isSameIpBlocked(killer.getUniqueId(), victim.getUniqueId())) {
            plugin.getMessageService().sendStatus(killer, MessageStatus.WARNING,
                    isIndonesian(killer)
                            ? "Klaim bounty dibatalkan karena alamat IP sama dengan target. Status bounty tetap aktif."
                            : "Bounty claim blocked due to matching IP address with target. Bounty remains active.");
            return;
        }
        if (isSameGuildClaimBlocked(victim.getUniqueId(), killer.getUniqueId())) {
            plugin.getMessageService().sendStatus(killer, MessageStatus.WARNING,
                    isIndonesian(killer)
                            ? "Anggota satu Guild tidak dapat mengklaim bounty ini. Status bounty tetap aktif."
                            : "Same-Guild members cannot claim this bounty. Bounty status remains active.");
            return;
        }

        BountyEntry removed = activeBounties.remove(victim.getUniqueId());
        if (removed == null) {
            return;
        }
        deleteEntryAsync(victim.getUniqueId());
        applyTargetVisual(victim, false);
        stopTrackersTargeting(victim.getUniqueId());
        notifyPosterUpdate();

        CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
        double reward = primary.normalize(removed.getTotalAmount());
        plugin.getEconomyManager().deposit(killer.getUniqueId(), killer.getName(), primary.id(), reward);
        killer.playSound(killer.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.9f, 1.15f);

        String formattedReward = primary.format(reward);
        for (Player p : Bukkit.getOnlinePlayers()) {
            boolean pId = isIndonesian(p);
            String msg = pId
                    ? MessageService.hl(MessageStatus.SUCCESS, killer.getName()) + " berhasil menumbangkan buronan "
                            + MessageService.hl(MessageStatus.SUCCESS, victim.getName()) + " dan mengklaim hadiah "
                            + MessageService.hl(MessageStatus.SUCCESS, formattedReward) + "!"
                    : MessageService.hl(MessageStatus.SUCCESS, killer.getName()) + " hunted down "
                            + MessageService.hl(MessageStatus.SUCCESS, victim.getName()) + " and claimed the "
                            + MessageService.hl(MessageStatus.SUCCESS, formattedReward) + " bounty!";
            plugin.getMessageService().sendStatus(p, MessageStatus.SUCCESS, msg);
        }
    }

    /*
     * Starts an ActionBar Bounty Tracker pointing the hunter toward an online bounty target.
     */
    public boolean startTracker(@NotNull Player hunter, @NotNull UUID targetUuid) {
        if (!enabled) {
            return false;
        }
        boolean id = isIndonesian(hunter);
        if (hunter.getUniqueId().equals(targetUuid)) {
            plugin.getMessageService().sendStatus(hunter, MessageStatus.ERROR,
                    id ? "Anda tidak bisa melacak diri sendiri." : "You cannot track yourself.");
            return false;
        }
        BountyEntry entry = activeBounties.get(targetUuid);
        if (entry == null) {
            plugin.getMessageService().sendStatus(hunter, MessageStatus.WARNING,
                    id ? "Pemain tersebut tidak memiliki bounty aktif." : "That player does not have an active bounty.");
            return false;
        }
        Player target = Bukkit.getPlayer(targetUuid);
        if (target == null || !target.isOnline()) {
            plugin.getMessageService().sendStatus(hunter, MessageStatus.WARNING,
                    id ? "Target sedang offline dan tidak bisa dilacak." : "Target is currently offline and cannot be tracked.");
            return false;
        }

        CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
        if (trackerCost > 0.0 && !plugin.getEconomyManager().has(hunter.getUniqueId(), primary.id(), trackerCost)) {
            plugin.getMessageService().sendStatus(hunter, MessageStatus.ERROR,
                    id ? "Saldo tidak cukup untuk mengaktifkan Bounty Tracker (" + primary.format(trackerCost) + ")."
                            : "Insufficient funds to activate Bounty Tracker (" + primary.format(trackerCost) + ").");
            return false;
        }
        if (trackerCost > 0.0) {
            plugin.getEconomyManager().withdraw(hunter.getUniqueId(), hunter.getName(), primary.id(), trackerCost);
        }

        stopTracker(hunter.getUniqueId());
        long expiresAt = System.currentTimeMillis() + (trackerDurationSeconds * 1000L);
        ScheduledTask task = Bukkit.getAsyncScheduler().runAtFixedRate(plugin, t -> {
            if (!hunter.isOnline() || System.currentTimeMillis() >= expiresAt || !activeBounties.containsKey(targetUuid)) {
                stopTracker(hunter.getUniqueId());
                return;
            }
            Player liveTarget = Bukkit.getPlayer(targetUuid);
            if (liveTarget == null || !liveTarget.isOnline()) {
                stopTracker(hunter.getUniqueId());
                return;
            }
            long remSec = Math.max(0L, (expiresAt - System.currentTimeMillis()) / 1000L);
            String bar = buildTrackerActionBar(hunter, liveTarget, remSec, id);
            hunter.getScheduler().run(plugin, st -> {
                if (hunter.isOnline()) {
                    hunter.sendActionBar(TextUtil.parse(bar));
                }
            }, null);
        }, 100L, 1000L, TimeUnit.MILLISECONDS);

        activeTrackers.put(hunter.getUniqueId(), new TrackerSession(task, targetUuid, expiresAt));
        hunter.playSound(hunter.getLocation(), Sound.ITEM_LODESTONE_COMPASS_LOCK, 0.9f, 1.2f);
        plugin.getMessageService().sendStatus(hunter, MessageStatus.SUCCESS,
                id ? "Bounty Tracker aktif untuk " + MessageService.hl(MessageStatus.SUCCESS, target.getName())
                        + " selama " + trackerDurationSeconds + " detik."
                        : "Bounty Tracker active for " + MessageService.hl(MessageStatus.SUCCESS, target.getName())
                        + " for " + trackerDurationSeconds + " seconds.");
        return true;
    }

    /*
     * Stops an active Bounty Tracker for a hunter.
     */
    public boolean stopTracker(@NotNull UUID hunterUuid) {
        TrackerSession prev = activeTrackers.remove(hunterUuid);
        if (prev != null) {
            prev.task().cancel();
            return true;
        }
        return false;
    }

    /*
     * Admin removal of an active bounty without paying out rewards.
     */
    public boolean removeBountyAdmin(@NotNull UUID targetUuid) {
        BountyEntry removed = activeBounties.remove(targetUuid);
        if (removed == null) {
            return false;
        }
        deleteEntryAsync(targetUuid);
        Player online = Bukkit.getPlayer(targetUuid);
        if (online != null && online.isOnline()) {
            applyTargetVisual(online, false);
        }
        stopTrackersTargeting(targetUuid);
        notifyPosterUpdate();
        return true;
    }

    /*
     * Notifies BountyPosterManager to refresh all placed Wanted Posters if initialized.
     */
    private void notifyPosterUpdate() {
        plugin.getBountyPosterManager().updateAllPosters();
    }

    /*
     * Applies or removes the glowing outline on an online bounty target.
     */
    public void applyTargetVisual(@NotNull Player player, boolean active) {
        if (!glowOnlineTargets && active) {
            return;
        }
        player.getScheduler().run(plugin, task -> {
            if (player.isOnline()) {
                player.setGlowing(active);
            }
        }, null);
    }

    /*
     * Cancels all active trackers cleanly during plugin shutdown.
     */
    public void shutdown() {
        for (TrackerSession s : activeTrackers.values()) {
            s.task().cancel();
        }
        activeTrackers.clear();
    }

    /*
     * Builds the ActionBar compass string showing directional arrow, distance, world, and remaining time.
     */
    private static @NotNull String buildTrackerActionBar(@NotNull Player hunter,
                                                         @NotNull Player target,
                                                         long remSec,
                                                         boolean id) {
        Location hLoc = hunter.getLocation();
        Location tLoc = target.getLocation();
        World hWorld = hLoc.getWorld();
        World tWorld = tLoc.getWorld();
        if (hWorld == null || tWorld == null || !hWorld.equals(tWorld)) {
            String worldName = tWorld != null ? tWorld.getName() : "Unknown";
            return "<#FF5555>✦ " + TextUtil.escape(target.getName()) + "</#FF5555> <gray>|</gray> "
                    + (id ? "<yellow>Dimensi: " : "<yellow>World: ") + TextUtil.escape(worldName)
                    + "</yellow> <gray>(" + remSec + "s)</gray>";
        }
        int dist = (int) Math.round(hLoc.distance(tLoc));
        String arrow = computeDirectionArrow(hLoc, tLoc);
        return "<#FF5555>✦ " + TextUtil.escape(target.getName()) + "</#FF5555> <gray>|</gray> "
                + "<#FFD166><bold>" + arrow + "</bold> " + dist + "m</#FFD166> <gray>(" + remSec + "s)</gray>";
    }

    /*
     * Computes a relative 8-way compass arrow from hunter yaw toward target XZ coordinates.
     */
    private static @NotNull String computeDirectionArrow(@NotNull Location from, @NotNull Location to) {
        double dx = to.getX() - from.getX();
        double dz = to.getZ() - from.getZ();
        double targetAngle = Math.toDegrees(Math.atan2(-dx, dz));
        double rel = ((targetAngle - from.getYaw()) % 360.0 + 360.0) % 360.0;
        if (rel < 22.5 || rel >= 337.5) {
            return "⬆";
        }
        if (rel < 67.5) {
            return "↗";
        }
        if (rel < 112.5) {
            return "➡";
        }
        if (rel < 157.5) {
            return "↘";
        }
        if (rel < 202.5) {
            return "⬇";
        }
        if (rel < 247.5) {
            return "↙";
        }
        if (rel < 292.5) {
            return "⬅";
        }
        return "↖";
    }

    private void stopTrackersTargeting(@NotNull UUID targetUuid) {
        List<UUID> toStop = new ArrayList<>();
        for (Map.Entry<UUID, TrackerSession> e : activeTrackers.entrySet()) {
            if (e.getValue().targetUuid().equals(targetUuid)) {
                toStop.add(e.getKey());
            }
        }
        for (UUID h : toStop) {
            stopTracker(h);
        }
    }

    private void saveEntryAsync(@NotNull BountyEntry entry) {
        db.executeAsync(conn -> {
            String sql = db.isMysql()
                    ? "INSERT INTO " + db.getPrefix() + "bounties (target_uuid, target_name, total_amount, contributors_data, block_same_guild, created_at, updated_at) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE target_name=VALUES(target_name), "
                            + "total_amount=VALUES(total_amount), contributors_data=VALUES(contributors_data), "
                            + "block_same_guild=VALUES(block_same_guild), updated_at=VALUES(updated_at)"
                    : "INSERT OR REPLACE INTO " + db.getPrefix() + "bounties (target_uuid, target_name, total_amount, contributors_data, block_same_guild, created_at, updated_at) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?)";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, entry.getTargetUuid().toString());
                ps.setString(2, entry.getTargetName());
                ps.setDouble(3, entry.getTotalAmount());
                ps.setString(4, entry.serializeContributors());
                ps.setBoolean(5, entry.isBlockSameGuild());
                ps.setLong(6, entry.getCreatedAt());
                ps.setLong(7, entry.getUpdatedAt());
                ps.executeUpdate();
            }
        });
    }

    private void deleteEntryAsync(@NotNull UUID targetUuid) {
        db.executeAsync(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM " + db.getPrefix() + "bounties WHERE target_uuid = ?")) {
                ps.setString(1, targetUuid.toString());
                ps.executeUpdate();
            }
        });
    }

    private @Nullable String resolveIp(@NotNull UUID uuid) {
        Player online = Bukkit.getPlayer(uuid);
        if (online != null) {
            String live = extractIp(online);
            if (live != null) {
                lastKnownIp.put(uuid, live);
                return live;
            }
        }
        return lastKnownIp.get(uuid);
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
