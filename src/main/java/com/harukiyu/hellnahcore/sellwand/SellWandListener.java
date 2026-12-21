package com.harukiyu.hellnahcore.sellwand;

import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

/*
 * Handles Sell Wand container interactions (Left-Click Inspect, Right-Click Sell)
 * and keeps wand lore dynamically synced on join and hotbar switch.
 */
public final class SellWandListener implements Listener {

    private final SellWandManager manager;

    /*
     * Constructs the Sell Wand listener.
     */
    public SellWandListener(@NotNull SellWandManager manager) {
        this.manager = manager;
    }

    /*
     * Handles container inspect and sell clicks while respecting WorldGuard/GriefPrevention cancellations.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteract(@NotNull PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Action action = event.getAction();
        if (action != Action.LEFT_CLICK_BLOCK && action != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Block block = event.getClickedBlock();
        if (block == null || !manager.isAllowedContainer(block)) {
            return;
        }
        Player player = event.getPlayer();
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (!manager.isSellWand(hand)) {
            return;
        }

        event.setCancelled(true);
        if (action == Action.LEFT_CLICK_BLOCK) {
            manager.handleInspect(player, block, hand);
        } else {
            manager.handleSell(player, block, hand);
        }
    }

    /*
     * Syncs held Sell Wand lore whenever the player switches hotbar slots.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onItemHeld(@NotNull PlayerItemHeldEvent event) {
        Player player = event.getPlayer();
        ItemStack next = player.getInventory().getItem(event.getNewSlot());
        if (manager.isSellWand(next)) {
            manager.refreshWandItem(next, player, false);
        }
    }

    /*
     * Syncs all Sell Wands in a player's inventory upon joining (adapts to live multipliers and Java/Bedrock locale).
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(@NotNull PlayerJoinEvent event) {
        manager.refreshPlayerInventory(event.getPlayer());
    }
}
