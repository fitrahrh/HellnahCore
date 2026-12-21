package com.harukiyu.hellnahcore.combat;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.database.PlayerData;
import com.harukiyu.hellnahcore.util.TextUtil;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/*
 * Manages PvP combat tagging, anti-combat-log enforcement, escape command blocking,
 * personal /pvp toggle cooldowns, and clean ActionBar countdown timers.
 */
public final class CombatTagManager implements Listener {

    private static final Set<String> BLOCKED_COMMANDS = Set.of(
            "spawn", "home", "homes", "sethome", "warp", "warps", "tpa", "tpahere",
            "tpaccept", "back", "rtp", "wild", "fly", "ec", "enderchest", "shop", "market", "kit", "kits"
    );

    private final HellnahCore plugin;
    private final Map<UUID, Long> combatExpiry = new ConcurrentHashMap<>();
    private final Map<UUID, Long> pvpToggleCooldown = new ConcurrentHashMap<>();
    private ScheduledTask tickerTask;

    /*
     * Constructs the combat tag manager and starts its 1-second ActionBar update loop.
     */
    public CombatTagManager(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
        this.tickerTask = Bukkit.getGlobalRegionScheduler().runAtFixedRate(plugin, task -> tick(), 20L, 20L);
    }

    /*
     * Returns whether a player is currently combat-tagged.
     */
    public boolean isTagged(@NotNull UUID uuid) {
        Long exp = combatExpiry.get(uuid);
        if (exp == null) {
            return false;
        }
        if (exp <= System.currentTimeMillis()) {
            combatExpiry.remove(uuid);
            return false;
        }
        return true;
    }

    /*
     * Returns remaining combat tag seconds for a player.
     */
    public long getRemainingSeconds(@NotNull UUID uuid) {
        Long exp = combatExpiry.get(uuid);
        if (exp == null) {
            return 0L;
        }
        long diff = (exp - System.currentTimeMillis() + 999L) / 1000L;
        if (diff <= 0L) {
            combatExpiry.remove(uuid);
            return 0L;
        }
        return diff;
    }

    /*
     * Checks if a player is combat-tagged and sends a localized warning if blocked.
     */
    public boolean blockIfTagged(@NotNull Player player) {
        if (!isTagged(player.getUniqueId()) || plugin.getPermissionService().isAdmin(player)) {
            return false;
        }
        long rem = getRemainingSeconds(player.getUniqueId());
        plugin.getMessageService().sendKey(player, "combat.blocked_cmd",
                Placeholder.unparsed("time", String.valueOf(rem)));
        return true;
    }

    /*
     * Toggles a player's personal PvP participation status subject to cooldown and combat checks.
     */
    public void togglePvp(@NotNull Player player) {
        if (blockIfTagged(player)) {
            return;
        }
        long now = System.currentTimeMillis();
        long cdSec = plugin.getConfig().getLong("combat.pvp-toggle-cooldown-seconds", 30L);
        Long readyAt = pvpToggleCooldown.get(player.getUniqueId());
        if (readyAt != null && readyAt > now && !plugin.getPermissionService().isAdmin(player)) {
            long rem = (readyAt - now + 999L) / 1000L;
            plugin.getMessageService().sendKey(player, "general.cooldown_active",
                    Placeholder.unparsed("time", TextUtil.formatDuration(rem)));
            return;
        }
        PlayerData data = plugin.getPlayerDataManager().getOrCreate(player);
        boolean next = !data.isPvpEnabled();
        data.setPvpEnabled(next);
        plugin.getPlayerDataManager().saveAsync(data);
        pvpToggleCooldown.put(player.getUniqueId(), now + (cdSec * 1000L));
        plugin.getMessageService().sendKey(player, "combat.pvp_state",
                Placeholder.unparsed("state", next ? "ON" : "OFF"));
    }

    /*
     * Tags a player into active PvP combat and disables flight if configured.
     */
    private void tagPlayer(@NotNull Player player) {
        long durationSec = Math.max(3L, plugin.getConfig().getLong("combat.tag-duration-seconds", 15L));
        combatExpiry.put(player.getUniqueId(), System.currentTimeMillis() + (durationSec * 1000L));
        if (plugin.getConfig().getBoolean("fly.disable-in-combat", true)) {
            plugin.getFlyManager().forceDisableFly(player, false);
        }
    }

    /*
     * Enforces /pvp opt-out protection and applies combat tags on player-vs-player damage.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPvpDamage(@NotNull EntityDamageByEntityEvent event) {
        if (!plugin.getConfig().getBoolean("combat.enabled", true)) {
            return;
        }
        if (!(event.getEntity() instanceof Player victim)) {
            return;
        }
        Player attacker = resolveAttacker(event.getDamager());
        if (attacker == null || attacker.getUniqueId().equals(victim.getUniqueId())) {
            return;
        }
        PlayerData victimData = plugin.getPlayerDataManager().getOrCreate(victim);
        PlayerData attackerData = plugin.getPlayerDataManager().getOrCreate(attacker);
        if (!victimData.isPvpEnabled() || !attackerData.isPvpEnabled()) {
            event.setCancelled(true);
            plugin.getMessageService().sendKey(attacker, "combat.pvp_disabled");
            return;
        }
        tagPlayer(victim);
        tagPlayer(attacker);
        plugin.getSitManager().cancelAllForCombat(victim);
        plugin.getSitManager().cancelAllForCombat(attacker);
    }

    /*
     * Blocks escape commands while a player is actively combat-tagged.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCommandPreprocess(@NotNull PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (!isTagged(player.getUniqueId()) || plugin.getPermissionService().isAdmin(player)) {
            return;
        }
        String raw = event.getMessage().trim();
        if (!raw.startsWith("/")) {
            return;
        }
        String label = raw.substring(1).split("\\s+")[0].toLowerCase(Locale.ROOT);
        int colon = label.indexOf(':');
        if (colon >= 0) {
            label = label.substring(colon + 1);
        }
        if (BLOCKED_COMMANDS.contains(label)) {
            event.setCancelled(true);
            blockIfTagged(player);
        }
    }

    /*
     * Kills a player immediately if they disconnect while actively combat-tagged.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onQuit(@NotNull PlayerQuitEvent event) {
        Player player = event.getPlayer();
        if (!isTagged(player.getUniqueId())) {
            return;
        }
        combatExpiry.remove(player.getUniqueId());
        if (plugin.getConfig().getBoolean("combat.kill-on-combat-log", true) && !plugin.getPermissionService().isAdmin(player)) {
            player.setHealth(0.0);
            for (Player online : Bukkit.getOnlinePlayers()) {
                plugin.getMessageService().sendKey(online, "combat.combat_log_broadcast",
                        Placeholder.unparsed("player", player.getName()));
            }
        }
    }

    /*
     * Clears combat tag cleanly upon player death.
     */
    @EventHandler
    public void onDeath(@NotNull PlayerDeathEvent event) {
        combatExpiry.remove(event.getEntity().getUniqueId());
    }

    /*
     * Sends clean prefix-free ActionBar combat countdown timers every second.
     */
    private void tick() {
        long now = System.currentTimeMillis();
        for (Map.Entry<UUID, Long> entry : combatExpiry.entrySet()) {
            UUID uuid = entry.getKey();
            long remMs = entry.getValue() - now;
            Player player = Bukkit.getPlayer(uuid);
            if (remMs <= 0L) {
                combatExpiry.remove(uuid);
                if (player != null && player.isOnline()) {
                    String safeRaw = plugin.getLanguageManager().getRaw("dialog.combat_ended", player);
                    player.sendActionBar(TextUtil.parse(safeRaw));
                }
                continue;
            }
            if (player != null && player.isOnline()) {
                long sec = (remMs + 999L) / 1000L;
                String barRaw = plugin.getLanguageManager().getRaw("dialog.combat_actionbar", player);
                player.sendActionBar(TextUtil.parse(barRaw, Placeholder.unparsed("time", String.valueOf(sec))));
            }
        }
    }

    /*
     * Resolves the attacking Player from melee or projectile damage sources.
     */
    private @Nullable Player resolveAttacker(@NotNull Entity damager) {
        if (damager instanceof Player p) {
            return p;
        }
        if (damager instanceof Projectile proj && proj.getShooter() instanceof Player p) {
            return p;
        }
        return null;
    }

    /*
     * Stops the combat countdown ticker on plugin shutdown.
     */
    public void shutdown() {
        if (tickerTask != null) {
            tickerTask.cancel();
            tickerTask = null;
        }
        combatExpiry.clear();
    }
}
