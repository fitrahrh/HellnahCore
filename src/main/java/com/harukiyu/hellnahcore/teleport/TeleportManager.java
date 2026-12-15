package com.harukiyu.hellnahcore.teleport;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.database.PlayerData;
import com.harukiyu.hellnahcore.permission.RankGroup;
import com.harukiyu.hellnahcore.util.TextUtil;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/*
 * Handles /tpa, /tpahere, /tpaccept, /tpdeny, /tptoggle, death-only /back,
 * movement-checked warmup countdowns, and Moonrise-safe async teleportation.
 */
public final class TeleportManager implements Listener {

    /*
     * Teleport request direction type.
     */
    public enum RequestType {
        NORMAL,
        HERE
    }

    /*
     * Pending teleport request state with expiration timer task.
     */
    private static final class TeleportRequest {
        private final UUID senderUuid;
        private final RequestType type;
        private BukkitTask expireTask;

        private TeleportRequest(@NotNull UUID senderUuid, @NotNull RequestType type) {
            this.senderUuid = senderUuid;
            this.type = type;
        }
    }

    private final HellnahCore plugin;
    private final Map<UUID, TeleportRequest> pendingRequests = new ConcurrentHashMap<>();
    private final Map<UUID, BukkitTask> activeWarmups = new ConcurrentHashMap<>();
    private final Map<UUID, Location> lastDeathLocations = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastBackTimes = new ConcurrentHashMap<>();

    /*
     * Creates the teleport manager bound to HellnahCore.
     */
    public TeleportManager(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    /*
     * Sends a TPA or TPAHere request with platform-aware Java clickable vs Bedrock text prompts.
     */
    public void sendRequest(@NotNull Player sender, @NotNull Player target, @NotNull RequestType type) {
        if (sender.getUniqueId().equals(target.getUniqueId())) {
            plugin.getMessageService().sendKey(sender, "general.cannot_target_self");
            return;
        }
        if (!plugin.getVanishManager().canSee(sender, target)) {
            plugin.getMessageService().sendKey(sender, "general.player_not_found",
                    Placeholder.unparsed("player", target.getName()));
            return;
        }
        PlayerData targetData = plugin.getPlayerDataManager().getData(target);
        if (!targetData.isTpaEnabled()) {
            plugin.getMessageService().sendKey(sender, "teleport.tpa_disabled_target",
                    Placeholder.unparsed("target", target.getName()));
            return;
        }
        if (targetData.isAutoAcceptTpa()) {
            plugin.getMessageService().sendKey(sender, "teleport.tpa_accepted");
            plugin.getMessageService().sendKey(target, "teleport.tpa_accepted");
            if (type == RequestType.NORMAL) {
                teleportWithWarmup(sender, target.getLocation());
            } else {
                teleportWithWarmup(target, sender.getLocation());
            }
            return;
        }

        int timeoutSec = Math.max(10, plugin.getConfig().getInt("teleport.tpa-timeout-seconds", 60));
        TeleportRequest req = new TeleportRequest(sender.getUniqueId(), type);
        TeleportRequest prev = pendingRequests.put(target.getUniqueId(), req);
        if (prev != null && prev.expireTask != null) {
            prev.expireTask.cancel();
        }
        req.expireTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (pendingRequests.get(target.getUniqueId()) == req) {
                pendingRequests.remove(target.getUniqueId());
            }
        }, timeoutSec * 20L);

        plugin.getMessageService().sendKey(sender, "teleport.tpa_sent",
                Placeholder.unparsed("target", target.getName()));

        if (type == RequestType.NORMAL) {
            plugin.getMessageService().sendPlatformKey(target,
                    "teleport.tpa_received_java",
                    "teleport.tpa_received_bedrock",
                    Placeholder.unparsed("sender", sender.getName()));
        } else {
            plugin.getMessageService().sendPlatformKey(target,
                    "teleport.tpahere_received_java",
                    "teleport.tpahere_received_bedrock",
                    Placeholder.unparsed("sender", sender.getName()));
        }
    }

    /*
     * Accepts the pending TPA/TPAHere request for the executing player.
     */
    public void acceptRequest(@NotNull Player target) {
        TeleportRequest req = pendingRequests.remove(target.getUniqueId());
        if (req == null) {
            plugin.getMessageService().sendKey(target, "teleport.tpa_no_pending");
            return;
        }
        if (req.expireTask != null) {
            req.expireTask.cancel();
        }
        Player sender = Bukkit.getPlayer(req.senderUuid);
        if (sender == null || !sender.isOnline()) {
            plugin.getMessageService().sendKey(target, "general.player_not_found",
                    Placeholder.unparsed("player", "Player"));
            return;
        }
        plugin.getMessageService().sendKey(target, "teleport.tpa_accepted");
        plugin.getMessageService().sendKey(sender, "teleport.tpa_accepted");
        if (req.type == RequestType.NORMAL) {
            teleportWithWarmup(sender, target.getLocation());
        } else {
            teleportWithWarmup(target, sender.getLocation());
        }
    }

    /*
     * Denies the pending TPA/TPAHere request for the executing player.
     */
    public void denyRequest(@NotNull Player target) {
        TeleportRequest req = pendingRequests.remove(target.getUniqueId());
        if (req == null) {
            plugin.getMessageService().sendKey(target, "teleport.tpa_no_pending");
            return;
        }
        if (req.expireTask != null) {
            req.expireTask.cancel();
        }
        plugin.getMessageService().sendKey(target, "teleport.tpa_denied");
        Player sender = Bukkit.getPlayer(req.senderUuid);
        if (sender != null && sender.isOnline()) {
            plugin.getMessageService().sendKey(sender, "teleport.tpa_denied");
        }
    }

    /*
     * Toggles incoming TPA acceptance and persists asynchronously.
     */
    public void toggleTpa(@NotNull Player player) {
        PlayerData data = plugin.getPlayerDataManager().getData(player);
        boolean next = !data.isTpaEnabled();
        data.setTpaEnabled(next);
        plugin.getPlayerDataManager().saveAsync(data);
        plugin.getMessageService().sendKey(player, "teleport.tptoggle_state",
                Placeholder.unparsed("state", next ? "ON" : "OFF"));
    }

    /*
     * Teleports a player back to their last recorded death location respecting cooldowns.
     */
    public void teleportBack(@NotNull Player player) {
        Location deathLoc = lastDeathLocations.get(player.getUniqueId());
        if (deathLoc == null || deathLoc.getWorld() == null) {
            plugin.getMessageService().sendKey(player, "teleport.back_none");
            return;
        }
        long cdSeconds = Math.max(0L, plugin.getConfig().getLong("teleport.back-cooldown-seconds", 60L));
        boolean bypass = plugin.getPermissionService().isHelperOrAbove(player);
        if (cdSeconds > 0L && !bypass) {
            long last = lastBackTimes.getOrDefault(player.getUniqueId(), 0L);
            long elapsed = (System.currentTimeMillis() - last) / 1000L;
            if (elapsed < cdSeconds) {
                plugin.getMessageService().sendKey(player, "general.cooldown_active",
                        Placeholder.unparsed("time", TextUtil.formatDuration(cdSeconds - elapsed)));
                return;
            }
        }
        lastBackTimes.put(player.getUniqueId(), System.currentTimeMillis());
        teleportWithWarmup(player, deathLoc);
    }

    /*
     * Returns the configured default TPA/Home warmup delay in seconds.
     */
    public int getTpaWarmupSeconds() {
        return Math.max(0, plugin.getConfig().getInt("teleport.warmup-seconds", 3));
    }

    /*
     * Returns the configured /warp warmup delay in seconds (default 5s).
     */
    public int getWarpWarmupSeconds() {
        return Math.max(0, plugin.getConfig().getInt("teleport.warp-warmup-seconds", 5));
    }

    /*
     * Returns the configured /spawn warmup delay in seconds (default 5s).
     */
    public int getSpawnWarmupSeconds() {
        return Math.max(0, plugin.getConfig().getInt("teleport.spawn-warmup-seconds", 5));
    }

    /*
     * Updates a warmup duration live in config.yml for warp, spawn, or tpa.
     */
    public boolean setWarmupSeconds(@NotNull String type, int seconds) {
        int clamped = Math.max(0, Math.min(60, seconds));
        String key = switch (type.toLowerCase(java.util.Locale.ROOT)) {
            case "warp" -> "teleport.warp-warmup-seconds";
            case "spawn" -> "teleport.spawn-warmup-seconds";
            case "tpa", "default", "home" -> "teleport.warmup-seconds";
            default -> null;
        };
        if (key == null) {
            return false;
        }
        plugin.getConfig().set(key, clamped);
        plugin.saveConfig();
        return true;
    }

    /*
     * Executes an async teleport with default warmup delay, combat-tag guard, and movement cancellation.
     */
    public void teleportWithWarmup(@NotNull Player player, @NotNull Location destination) {
        teleportWithWarmup(player, destination, getTpaWarmupSeconds());
    }

    /*
     * Executes an async teleport with an explicit warmup delay, combat-tag guard, and movement cancellation.
     */
    public void teleportWithWarmup(@NotNull Player player, @NotNull Location destination, int warmupSeconds) {
        if (destination.getWorld() == null) {
            return;
        }
        if (plugin.getCombatTagManager().blockIfTagged(player)) {
            return;
        }

        int warmup = Math.max(0, warmupSeconds);
        RankGroup bypassGroup = RankGroup.fromName(plugin.getConfig().getString("teleport.warmup-bypass-group", "helper"));
        boolean bypass = bypassGroup != null && plugin.getPermissionService().hasAtLeast(player, bypassGroup);

        if (warmup <= 0 || bypass) {
            executeTeleportAsync(player, destination);
            return;
        }

        cancelWarmup(player);
        Location start = player.getLocation().clone();
        boolean cancelOnMove = plugin.getConfig().getBoolean("teleport.cancel-on-move", true);
        plugin.getMessageService().sendKey(player, "teleport.warmup_start",
                Placeholder.unparsed("seconds", String.valueOf(warmup)));

        BukkitTask task = new BukkitRunnable() {
            int remaining = warmup;

            @Override
            public void run() {
                if (!player.isOnline()) {
                    activeWarmups.remove(player.getUniqueId());
                    cancel();
                    return;
                }
                if (plugin.getCombatTagManager().isTagged(player.getUniqueId())) {
                    activeWarmups.remove(player.getUniqueId());
                    plugin.getCombatTagManager().blockIfTagged(player);
                    cancel();
                    return;
                }
                if (cancelOnMove && hasMovedBlock(start, player.getLocation())) {
                    activeWarmups.remove(player.getUniqueId());
                    plugin.getMessageService().sendKey(player, "teleport.cancelled_move");
                    cancel();
                    return;
                }
                remaining--;
                if (remaining <= 0) {
                    activeWarmups.remove(player.getUniqueId());
                    executeTeleportAsync(player, destination);
                    cancel();
                }
            }
        }.runTaskTimer(plugin, 20L, 20L);
        activeWarmups.put(player.getUniqueId(), task);
    }

    /*
     * Performs the actual Moonrise-safe asynchronous teleport with audio and chat feedback.
     */
    private void executeTeleportAsync(@NotNull Player player, @NotNull Location destination) {
        player.teleportAsync(destination).thenAccept(ok -> {
            if (Boolean.TRUE.equals(ok) && player.isOnline()) {
                plugin.getMessageService().sendKey(player, "teleport.success");
                PlayerData pd = plugin.getPlayerDataManager().get(player.getUniqueId());
                if (pd == null || pd.isServerSoundsEnabled()) {
                    player.playSound(destination, Sound.ENTITY_ENDERMAN_TELEPORT, 0.7f, 1.0f);
                }
            }
        });
    }

    /*
     * Cancels any active warmup task for a player.
     */
    public void cancelWarmup(@NotNull Player player) {
        BukkitTask prev = activeWarmups.remove(player.getUniqueId());
        if (prev != null) {
            prev.cancel();
        }
    }

    /*
     * Records death locations for death-only /back support.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        Location loc = player.getLocation();
        if (loc.getWorld() != null) {
            lastDeathLocations.put(player.getUniqueId(), loc.clone());
        }
    }

    /*
     * Cleans up pending requests and warmup tasks when a player disconnects.
     */
    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        cancelWarmup(event.getPlayer());
        TeleportRequest req = pendingRequests.remove(uuid);
        if (req != null && req.expireTask != null) {
            req.expireTask.cancel();
        }
    }

    /*
     * Checks whether a player moved to a different block coordinate or world during warmup.
     */
    private static boolean hasMovedBlock(@NotNull Location start, @NotNull Location now) {
        if (start.getWorld() == null || now.getWorld() == null || !start.getWorld().equals(now.getWorld())) {
            return true;
        }
        return start.getBlockX() != now.getBlockX()
                || start.getBlockY() != now.getBlockY()
                || start.getBlockZ() != now.getBlockZ();
    }
}
