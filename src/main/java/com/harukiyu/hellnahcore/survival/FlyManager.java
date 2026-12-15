package com.harukiyu.hellnahcore.survival;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.database.PlayerData;
import com.harukiyu.hellnahcore.permission.RankGroup;
import com.harukiyu.hellnahcore.util.TextUtil;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/*
 * Manages Timed and Unlimited /fly flight sessions with strict world restrictions.
 * Fly Time drains ONLY while flight is actively toggled ON, pausing automatically
 * when toggled OFF, offline, or entering restricted worlds. Overworld requires no
 * bypass permission; Nether and The End require hellnah.fly.world.<target> or DB unlock.
 */
public final class FlyManager implements Listener {

    private final HellnahCore plugin;
    private final Set<UUID> activeFlySessions = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Long> fallProtectionExpiry = new ConcurrentHashMap<>();
    private ScheduledTask tickerTask;
    private int tickCounter = 0;

    /*
     * Initializes the fly manager and starts its 1-second active fly-time drain ticker.
     */
    public FlyManager(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
        this.tickerTask = Bukkit.getGlobalRegionScheduler().runAtFixedRate(plugin, task -> tick(), 20L, 20L);
    }

    /*
     * Returns whether a player currently has Hellnah flight toggled ON.
     */
    public boolean isFlyActive(@NotNull Player player) {
        return activeFlySessions.contains(player.getUniqueId()) || player.getAllowFlight();
    }

    /*
     * Returns whether a player has permanent unlimited flight via group, permission, or database flag.
     */
    public boolean hasUnlimitedFly(@NotNull Player player) {
        if (player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR) {
            return true;
        }
        String minGroupName = plugin.getConfig().getString("fly.unlimited-min-group", "admin");
        RankGroup parsedGroup = RankGroup.fromName(minGroupName);
        RankGroup minGroup = parsedGroup != null ? parsedGroup : RankGroup.ADMIN;
        if (plugin.getPermissionService().hasAtLeast(player, minGroup)
                || player.hasPermission("hellnah.fly.unlimited")) {
            return true;
        }
        PlayerData data = plugin.getPlayerDataManager().get(player.getUniqueId());
        return data != null && data.isFlyUnlimited();
    }

    /*
     * Checks whether a player is allowed to fly inside the specified world.
     * Overworld (NORMAL) is always free unless explicitly added to restricted-worlds.
     */
    public boolean canFlyInWorld(@NotNull Player player, @NotNull World world) {
        if (plugin.getPermissionService().isAdmin(player) || player.hasPermission("hellnah.fly.world.*")) {
            return true;
        }
        String worldName = world.getName().toLowerCase(Locale.ROOT);
        World.Environment env = world.getEnvironment();
        List<String> restrictedEnvs = plugin.getConfig().getStringList("fly.restricted-environments");
        List<String> restrictedWorlds = plugin.getConfig().getStringList("fly.restricted-worlds");

        boolean isRestricted = restrictedEnvs.stream().anyMatch(e -> e.equalsIgnoreCase(env.name()))
                || restrictedWorlds.stream().anyMatch(w -> w.equalsIgnoreCase(worldName));
        if (!isRestricted) {
            return true;
        }

        String envKey = env.name().toLowerCase(Locale.ROOT);
        if (player.hasPermission("hellnah.fly.world." + envKey)
                || player.hasPermission("hellnah.fly.world." + worldName)) {
            return true;
        }
        PlayerData data = plugin.getPlayerDataManager().get(player.getUniqueId());
        if (data != null) {
            Set<String> allowed = data.getFlyAllowedWorlds();
            return allowed.contains("*") || allowed.contains(envKey) || allowed.contains(worldName);
        }
        return false;
    }

    /*
     * Toggles flight ON or OFF for the executing player, enforcing combat, world, and fly-time checks.
     */
    public void toggleFly(@NotNull Player player) {
        if (!plugin.getConfig().getBoolean("fly.enabled", true)) {
            return;
        }
        if (player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR) {
            boolean next = !player.getAllowFlight();
            player.setAllowFlight(next);
            if (!next) {
                player.setFlying(false);
            }
            plugin.getMessageService().sendKey(player, next ? "fly.enabled" : "fly.disabled",
                    Placeholder.unparsed("time", "Unlimited"));
            return;
        }

        UUID uuid = player.getUniqueId();
        PlayerData data = plugin.getPlayerDataManager().getOrCreate(player);

        if (activeFlySessions.contains(uuid)) {
            forceDisableFly(player, true);
            String rem = hasUnlimitedFly(player) ? "Unlimited" : TextUtil.formatDuration(data.getFlyTimeSeconds());
            plugin.getMessageService().sendKey(player, "fly.disabled", Placeholder.unparsed("time", rem));
            return;
        }

        if (plugin.getConfig().getBoolean("fly.disable-in-combat", true)
                && plugin.getCombatTagManager().blockIfTagged(player)) {
            return;
        }
        if (!canFlyInWorld(player, player.getWorld())) {
            plugin.getMessageService().sendKey(player, "fly.world_restricted",
                    Placeholder.unparsed("world", player.getWorld().getName()));
            return;
        }
        boolean unlimited = hasUnlimitedFly(player);
        if (!unlimited && data.getFlyTimeSeconds() <= 0L) {
            plugin.getMessageService().sendKey(player, "fly.no_time");
            return;
        }

        activeFlySessions.add(uuid);
        player.setAllowFlight(true);
        String rem = unlimited ? "Unlimited" : TextUtil.formatDuration(data.getFlyTimeSeconds());
        plugin.getMessageService().sendKey(player, "fly.enabled", Placeholder.unparsed("time", rem));
        if (!unlimited && !plugin.getCombatTagManager().isTagged(uuid)) {
            String barRaw = plugin.getLanguageManager().getRaw("dialog.fly_actionbar", player);
            player.sendActionBar(TextUtil.parse(barRaw, Placeholder.unparsed("time", rem)));
        }
    }

    /*
     * Disables active flight safely, pauses fly-time drain, and grants fall-damage protection.
     */
    public void forceDisableFly(@NotNull Player player, boolean grantFallShield) {
        UUID uuid = player.getUniqueId();
        boolean wasActive = activeFlySessions.remove(uuid);
        if (player.getGameMode() != GameMode.CREATIVE && player.getGameMode() != GameMode.SPECTATOR) {
            player.setFlying(false);
            player.setAllowFlight(false);
        }
        if (wasActive) {
            PlayerData data = plugin.getPlayerDataManager().get(uuid);
            if (data != null) {
                plugin.getPlayerDataManager().saveAsync(data);
            }
            if (grantFallShield) {
                long shieldSec = Math.max(3L, plugin.getConfig().getLong("fly.fall-protection-seconds", 15L));
                fallProtectionExpiry.put(uuid, System.currentTimeMillis() + (shieldSec * 1000L));
            }
        }
    }

    /*
     * Drains 1 second of Fly Time per tick ONLY for players whose flight session is actively ON.
     */
    private void tick() {
        tickCounter++;
        boolean drainOnlyAirborne = plugin.getConfig().getBoolean("fly.drain-only-when-airborne", false);

        for (UUID uuid : activeFlySessions) {
            Player player = Bukkit.getPlayer(uuid);
            if (player == null || !player.isOnline()) {
                activeFlySessions.remove(uuid);
                continue;
            }
            if (player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR) {
                continue;
            }
            if (!canFlyInWorld(player, player.getWorld())) {
                forceDisableFly(player, true);
                plugin.getMessageService().sendKey(player, "fly.world_restricted",
                        Placeholder.unparsed("world", player.getWorld().getName()));
                continue;
            }
            if (hasUnlimitedFly(player)) {
                continue;
            }
            if (drainOnlyAirborne && !player.isFlying()) {
                continue;
            }
            PlayerData data = plugin.getPlayerDataManager().get(uuid);
            if (data == null) {
                continue;
            }
            long nextSec = Math.max(0L, data.getFlyTimeSeconds() - 1L);
            data.setFlyTimeSeconds(nextSec);

            if (nextSec > 0L && !plugin.getCombatTagManager().isTagged(uuid)) {
                String barRaw = plugin.getLanguageManager().getRaw("dialog.fly_actionbar", player);
                player.sendActionBar(TextUtil.parse(barRaw,
                        Placeholder.unparsed("time", TextUtil.formatDuration(nextSec))));
            }
            if (nextSec <= 0L) {
                long shieldSec = Math.max(3L, plugin.getConfig().getLong("fly.fall-protection-seconds", 15L));
                forceDisableFly(player, true);
                plugin.getMessageService().sendKey(player, "fly.expired",
                        Placeholder.unparsed("seconds", String.valueOf(shieldSec)));
            } else if (tickCounter % 30 == 0) {
                plugin.getPlayerDataManager().saveAsync(data);
            }
        }
    }

    /*
     * Automatically pauses flight when teleporting into a restricted world without bypass permission.
     */
    @EventHandler
    public void onWorldChange(@NotNull PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();
        if (activeFlySessions.contains(player.getUniqueId()) && !canFlyInWorld(player, player.getWorld())) {
            forceDisableFly(player, true);
            plugin.getMessageService().sendKey(player, "fly.world_restricted",
                    Placeholder.unparsed("world", player.getWorld().getName()));
        }
    }

    /*
     * Protects players from fall damage during the grace shield after fly ends or expires.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFallDamage(@NotNull EntityDamageEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.FALL || !(event.getEntity() instanceof Player player)) {
            return;
        }
        Long exp = fallProtectionExpiry.get(player.getUniqueId());
        if (exp == null) {
            return;
        }
        if (exp > System.currentTimeMillis()) {
            event.setCancelled(true);
            fallProtectionExpiry.remove(player.getUniqueId());
        } else {
            fallProtectionExpiry.remove(player.getUniqueId());
        }
    }

    /*
     * Pauses active flight session cleanly on disconnect so zero fly time drains while offline.
     */
    @EventHandler
    public void onQuit(@NotNull PlayerQuitEvent event) {
        Player player = event.getPlayer();
        activeFlySessions.remove(player.getUniqueId());
        fallProtectionExpiry.remove(player.getUniqueId());
        PlayerData data = plugin.getPlayerDataManager().get(player.getUniqueId());
        if (data != null) {
            plugin.getPlayerDataManager().saveAsync(data);
        }
    }

    /*
     * Stops the fly-time ticker and saves active balances cleanly on shutdown.
     */
    public void shutdown() {
        if (tickerTask != null) {
            tickerTask.cancel();
            tickerTask = null;
        }
        activeFlySessions.clear();
        fallProtectionExpiry.clear();
    }
}
