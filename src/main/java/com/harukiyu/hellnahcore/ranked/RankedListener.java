package com.harukiyu.hellnahcore.ranked;

import com.harukiyu.hellnahcore.HellnahCore;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.EventExecutor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/*
 * Gladiator-grade security and combat listener for PvP Ranked & Guild Ranked:
 * enforces lobby PvP-off, fight PvP-on (with WorldGuard bypass), Guild friendly-fire protection,
 * Totem-safe lethal damage interception, arena grief rollback, command whitelist, and disconnect cleanup.
 */
public final class RankedListener implements Listener {

    private static final Set<String> ALLOWED_MATCH_COMMANDS = Set.of(
            "ranked", "msg", "r", "reply", "gc", "guildchat", "settings", "setting"
    );

    private final HellnahCore plugin;
    private final RankedManager manager;

    /*
     * Creates the Ranked combat & arena guard listener.
     */
    public RankedListener(@NotNull HellnahCore plugin, @NotNull RankedManager manager) {
        this.plugin = plugin;
        this.manager = manager;
        registerWorldGuardBypass();
    }

    /*
     * Registers reflective WorldGuard DisallowedPVPEvent bypass so arena PvP works inside protected regions.
     */
    private void registerWorldGuardBypass() {
        try {
            Class<?> raw = Class.forName("com.sk89q.worldguard.bukkit.protection.events.DisallowedPVPEvent");
            if (!Event.class.isAssignableFrom(raw)) {
                return;
            }
            Class<? extends Event> eventClass = raw.asSubclass(Event.class);
            Method getAttacker = eventClass.getMethod("getAttacker");
            Method getDefender = eventClass.getMethod("getDefender");
            Listener dummy = new Listener() {
            };
            EventExecutor exec = (ignored, event) -> {
                if (!eventClass.isInstance(event)) {
                    return;
                }
                try {
                    Object att = getAttacker.invoke(event);
                    Object def = getDefender.invoke(event);
                    if (att instanceof Player p1 && def instanceof Player p2
                            && manager.areActiveFighters(p1.getUniqueId(), p2.getUniqueId())
                            && event instanceof Cancellable c) {
                        c.setCancelled(true);
                    }
                } catch (ReflectiveOperationException ignoredEx) {
                }
            };
            Bukkit.getPluginManager().registerEvent(eventClass, dummy, EventPriority.HIGHEST, exec, plugin, false);
        } catch (Throwable ignored) {
        }
    }

    /*
     * Handles PvP damage, End Crystal ownership, Guild teammate protection, and lethal interception.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onEntityDamageByEntity(@NotNull EntityDamageByEntityEvent event) {
        RankedSession s = manager.getActiveSession();
        if (s == null) {
            return;
        }
        if (event.getEntity() instanceof EnderCrystal crystal && s.getArena().isWithinOuterBounds(crystal.getLocation())) {
            if (s.getPhase() != RankedSession.Phase.FIGHTING || !s.getArena().isAllowCrystalPvp()) {
                event.setCancelled(true);
                return;
            }
            Player hitter = resolveAttacker(event.getDamager(), s);
            if (hitter != null && s.getAlivePlayers().contains(hitter.getUniqueId())) {
                s.getExplosionOwners().put(crystal.getUniqueId(), hitter.getUniqueId());
                event.setCancelled(false);
            } else {
                event.setCancelled(true);
            }
            return;
        }

        if (!(event.getEntity() instanceof Player victim)) {
            return;
        }
        Player attacker = resolveAttacker(event.getDamager(), s);
        boolean victimIn = manager.isInRanked(victim.getUniqueId());
        boolean attackerIn = attacker != null && manager.isInRanked(attacker.getUniqueId());
        if (!victimIn) {
            if (attackerIn) {
                event.setCancelled(true);
            }
            return;
        }
        if (s.getPhase() != RankedSession.Phase.FIGHTING || !s.getAlivePlayers().contains(victim.getUniqueId())) {
            event.setCancelled(true);
            return;
        }
        if (attacker == null) {
            boolean isExplosion = event.getDamager() instanceof EnderCrystal || event.getDamager() instanceof TNTPrimed;
            if (!isExplosion || !s.getArena().isAllowCrystalPvp()) {
                event.setCancelled(true);
                return;
            }
        } else {
            if (!s.getAlivePlayers().contains(attacker.getUniqueId())) {
                event.setCancelled(true);
                return;
            }
            if (!attacker.getUniqueId().equals(victim.getUniqueId())
                    && s.areTeammates(attacker.getUniqueId(), victim.getUniqueId())) {
                event.setCancelled(true);
                return;
            }
        }

        event.setCancelled(false);
        if (victim.getHealth() - event.getFinalDamage() <= 0.0) {
            if (hasTotem(victim, event.getCause())) {
                return;
            }
            event.setCancelled(true);
            manager.handleElimination(s, victim, (attacker != null && !attacker.getUniqueId().equals(victim.getUniqueId())) ? attacker : null);
        }
    }

    /*
     * Intercepts non-entity lethal damage (fall, fire, lava) inside an active Ranked fight.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onGenericDamage(@NotNull EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player victim) || event instanceof EntityDamageByEntityEvent) {
            return;
        }
        RankedSession s = manager.getActiveSession();
        if (s == null || !manager.isInRanked(victim.getUniqueId())) {
            return;
        }
        if (s.getPhase() != RankedSession.Phase.FIGHTING || !s.getAlivePlayers().contains(victim.getUniqueId())) {
            event.setCancelled(true);
            return;
        }
        if (victim.getHealth() - event.getFinalDamage() <= 0.0) {
            if (hasTotem(victim, event.getCause())) {
                return;
            }
            event.setCancelled(true);
            manager.handleElimination(s, victim, null);
        }
    }

    /*
     * Enforces arena grief flag on block break and records original block state for rollback.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(@NotNull BlockBreakEvent event) {
        RankedSession s = manager.getActiveSession();
        if (s == null || !manager.isInRanked(event.getPlayer().getUniqueId())) {
            return;
        }
        if (s.getPhase() != RankedSession.Phase.FIGHTING || !s.getArena().isAllowGrief()) {
            event.setCancelled(true);
            return;
        }
        Block block = event.getBlock();
        s.getModifiedBlocks().putIfAbsent(block.getLocation(), block.getState());
    }

    /*
     * Enforces arena grief flag on block place and records original air state for rollback.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockPlace(@NotNull BlockPlaceEvent event) {
        RankedSession s = manager.getActiveSession();
        if (s == null || !manager.isInRanked(event.getPlayer().getUniqueId())) {
            return;
        }
        if (s.getPhase() != RankedSession.Phase.FIGHTING || !s.getArena().isAllowGrief()) {
            event.setCancelled(true);
            return;
        }
        s.getModifiedBlocks().putIfAbsent(event.getBlockPlaced().getLocation(), event.getBlockReplacedState());
    }

    /*
     * Blocks dropping temporary Vanilla Kit items inside a Ranked arena.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onItemDrop(@NotNull PlayerDropItemEvent event) {
        RankedSession s = manager.getActiveSession();
        if (s != null && manager.isInRanked(event.getPlayer().getUniqueId()) && s.getKitMode() == RankedKitMode.VANILLA) {
            event.setCancelled(true);
        }
    }

    /*
     * Restricts escape commands while participating in a Ranked arena match.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCommand(@NotNull PlayerCommandPreprocessEvent event) {
        Player p = event.getPlayer();
        if (!manager.isInRanked(p.getUniqueId()) || plugin.getPermissionService().isAdmin(p)) {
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
        if (!ALLOWED_MATCH_COMMANDS.contains(label)) {
            event.setCancelled(true);
            plugin.getMessageService().sendKey(p, "ranked.command_blocked");
        }
    }

    /*
     * Prevents teleporting outside arena bounds via Ender Pearls during FIGHTING.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeleport(@NotNull PlayerTeleportEvent event) {
        RankedSession s = manager.getActiveSession();
        if (s == null || !s.getAlivePlayers().contains(event.getPlayer().getUniqueId())) {
            return;
        }
        if (event.getCause() == PlayerTeleportEvent.TeleportCause.ENDER_PEARL
                && !s.getArena().isWithinOuterBounds(event.getTo())) {
            event.setCancelled(true);
        }
    }

    /*
     * Cleanly forfeits and restores a Ranked participant if they disconnect mid-match.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onQuit(@NotNull PlayerQuitEvent event) {
        if (manager.isInRanked(event.getPlayer().getUniqueId())) {
            manager.leaveSession(event.getPlayer(), true);
        }
    }

    /*
     * Resolves the attacking Player from direct hits, projectiles, or owned explosives.
     */
    private @Nullable Player resolveAttacker(@NotNull Entity damager, @NotNull RankedSession s) {
        if (damager instanceof Player p) {
            return p;
        }
        if (damager instanceof Projectile proj && proj.getShooter() instanceof Player p) {
            return p;
        }
        UUID owner = s.getExplosionOwners().get(damager.getUniqueId());
        if (owner != null) {
            return Bukkit.getPlayer(owner);
        }
        return null;
    }

    /*
     * Checks whether the victim holds a Totem of Undying that vanilla Minecraft should pop.
     */
    private static boolean hasTotem(@NotNull Player victim, @NotNull EntityDamageEvent.DamageCause cause) {
        if (cause == EntityDamageEvent.DamageCause.VOID) {
            return false;
        }
        ItemStack main = victim.getInventory().getItemInMainHand();
        ItemStack off = victim.getInventory().getItemInOffHand();
        return main.getType() == Material.TOTEM_OF_UNDYING || off.getType() == Material.TOTEM_OF_UNDYING;
    }
}
