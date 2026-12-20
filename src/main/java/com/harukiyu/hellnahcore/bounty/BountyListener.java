package com.harukiyu.hellnahcore.bounty;

import com.harukiyu.hellnahcore.util.TextUtil;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jetbrains.annotations.NotNull;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/*
 * Handles WorldGuard PvP-deny bypass for active bounty targets, safezone retaliation,
 * IP recording, bounty kill claims, online target glowing visuals, and tracker cleanup.
 */
public final class BountyListener implements Listener {

    private static final long HINT_THROTTLE_MS = 5_000L;

    private final BountyManager manager;
    private final Map<UUID, Long> lastHintAt = new ConcurrentHashMap<>();

    /*
     * Constructs the BountyListener bound to BountyManager.
     */
    public BountyListener(@NotNull BountyManager manager) {
        this.manager = manager;
    }

    /*
     * Overrides WorldGuard pvp:deny cancellations when attacking an active bounty target
     * or when a hunted target retaliates against their hunter, while still allowing PvP
     * between guildmates (bounty claim remains blocked on death).
     */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onEntityDamageByEntity(@NotNull EntityDamageByEntityEvent event) {
        if (!manager.isEnabled() || !(event.getEntity() instanceof Player victim)) {
            return;
        }
        Player attacker = null;
        if (event.getDamager() instanceof Player p) {
            attacker = p;
        } else if (event.getDamager() instanceof Projectile proj && proj.getShooter() instanceof Player p) {
            attacker = p;
        }
        if (attacker == null || attacker.getUniqueId().equals(victim.getUniqueId())) {
            return;
        }

        boolean victimIsBounty = manager.hasBounty(victim.getUniqueId());
        boolean attackerIsBounty = manager.hasBounty(attacker.getUniqueId());

        if (victimIsBounty) {
            if (manager.isBypassWorldGuardPvp()) {
                event.setCancelled(false);
            }
            if (!event.isCancelled()) {
                manager.recordCombatEngagement(victim.getUniqueId(), attacker.getUniqueId());
                if (manager.isSameGuildClaimBlocked(victim.getUniqueId(), attacker.getUniqueId())
                        || manager.isSameIpBlocked(attacker.getUniqueId(), victim.getUniqueId())) {
                    sendThrottledHint(attacker);
                }
            }
            return;
        }

        if (attackerIsBounty && manager.isBypassWorldGuardPvp()
                && manager.isCombatEngaged(attacker.getUniqueId(), victim.getUniqueId())) {
            event.setCancelled(false);
        }
    }

    /*
     * Triggers bounty payout when a player kills an active bounty target.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerDeath(@NotNull PlayerDeathEvent event) {
        Player victim = event.getEntity();
        Player killer = victim.getKiller();
        if (killer != null) {
            manager.handleBountyKill(victim, killer);
        }
    }

    /*
     * Records IP for anti-fraud checks and re-applies glowing visual on join.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(@NotNull PlayerJoinEvent event) {
        Player player = event.getPlayer();
        manager.recordPlayerIp(player);
        if (manager.hasBounty(player.getUniqueId())) {
            manager.applyTargetVisual(player, true);
        }
    }

    /*
     * Stops active tracker sessions cleanly when a hunter disconnects.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(@NotNull PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        manager.stopTracker(uuid);
        lastHintAt.remove(uuid);
    }

    private void sendThrottledHint(@NotNull Player attacker) {
        long now = System.currentTimeMillis();
        Long last = lastHintAt.get(attacker.getUniqueId());
        if (last != null && now - last < HINT_THROTTLE_MS) {
            return;
        }
        lastHintAt.put(attacker.getUniqueId(), now);
        attacker.sendActionBar(TextUtil.parse("<#FFB703>PvP allowed, but this bounty cannot be claimed by same-Guild or same-IP.</#FFB703>"));
    }
}
