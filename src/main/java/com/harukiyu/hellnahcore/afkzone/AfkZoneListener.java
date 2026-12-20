package com.harukiyu.hellnahcore.afkzone;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.message.MessageStatus;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.jetbrains.annotations.NotNull;

/*
 * Handles AFK Zone Selection Wand Pos1/Pos2 block clicks and player disconnect cleanup.
 */
public final class AfkZoneListener implements Listener {

    private final HellnahCore plugin;
    private final AfkZoneManager manager;

    /*
     * Constructs the AfkZoneListener bound to HellnahCore and AfkZoneManager.
     */
    public AfkZoneListener(@NotNull HellnahCore plugin, @NotNull AfkZoneManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    /*
     * Sets Pos1 (left-click) or Pos2 (right-click) when an admin uses the AFK Zone Selection Wand.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onWandInteract(@NotNull PlayerInteractEvent event) {
        Block clicked = event.getClickedBlock();
        if (event.getHand() != EquipmentSlot.HAND || clicked == null) {
            return;
        }
        if (!manager.isSelectionWand(event.getItem())) {
            return;
        }
        Player player = event.getPlayer();
        if (!plugin.getPermissionService().isAdminOrAbove(player)) {
            return;
        }
        Action action = event.getAction();
        if (action != Action.LEFT_CLICK_BLOCK && action != Action.RIGHT_CLICK_BLOCK) {
            return;
        }

        Location loc = clicked.getLocation();
        String coords = loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ()
                + " (" + loc.getWorld().getName() + ")";
        if (action == Action.LEFT_CLICK_BLOCK) {
            manager.setPos1(player.getUniqueId(), loc);
            plugin.getMessageService().sendStatus(player, MessageStatus.SUCCESS,
                    "AFK Zone Pos1 set: " + MessageService.hl(MessageStatus.SUCCESS, coords));
        } else {
            manager.setPos2(player.getUniqueId(), loc);
            plugin.getMessageService().sendStatus(player, MessageStatus.SUCCESS,
                    "AFK Zone Pos2 set: " + MessageService.hl(MessageStatus.SUCCESS, coords));
        }

        Location p1 = manager.getPos1(player.getUniqueId());
        Location p2 = manager.getPos2(player.getUniqueId());
        if (p1 != null && p2 != null && p1.getWorld() != null && p1.getWorld().equals(p2.getWorld())) {
            plugin.getMessageService().sendStatus(player, MessageStatus.INFO,
                    "Selection ready! Run " + MessageService.hl(MessageStatus.INFO, "/hellnah afkzone create <name>"));
        }

        event.setCancelled(true);
        event.setUseInteractedBlock(Event.Result.DENY);
        event.setUseItemInHand(Event.Result.DENY);
    }

    /*
     * Cleans up active zone tracking state when a player disconnects.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(@NotNull PlayerQuitEvent event) {
        manager.cleanupPlayer(event.getPlayer().getUniqueId());
    }
}
