package com.harukiyu.hellnahcore.bounty;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jetbrains.annotations.NotNull;

/*
 * Handles bounty kill claims, online target glowing visuals, and tracker cleanup on quit.
 */
public final class BountyListener implements Listener {

    private final BountyManager manager;

    /*
     * Constructs the BountyListener bound to BountyManager.
     */
    public BountyListener(@NotNull BountyManager manager) {
        this.manager = manager;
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
     * Re-applies glowing visual if a joining player has an active bounty.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(@NotNull PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (manager.hasBounty(player.getUniqueId())) {
            manager.applyTargetVisual(player, true);
        }
    }

    /*
     * Stops active tracker sessions cleanly when a hunter disconnects.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(@NotNull PlayerQuitEvent event) {
        manager.stopTracker(event.getPlayer().getUniqueId());
    }
}
