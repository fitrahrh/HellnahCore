package com.harukiyu.hellnahcore.survival;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.message.MessageStatus;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.type.Slab;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.jetbrains.annotations.NotNull;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/*
 * Lightweight GSit-style /sit, /lay, and /crawl pose manager with optional right-click
 * sitting on stairs and bottom slabs, plus Moonrise-safe seat cleanup on dismount/quit/shutdown.
 */
public final class SitManager implements Listener {

    private final HellnahCore plugin;
    private final Map<UUID, UUID> seatEntities = new ConcurrentHashMap<>();
    private final Set<UUID> customPosePlayers = ConcurrentHashMap.newKeySet();

    /*
     * Constructs the sit and pose manager bound to HellnahCore.
     */
    public SitManager(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    /*
     * Sits a player at their current ground location, or stands them up if already seated.
     */
    public void toggleSit(@NotNull Player player) {
        if (!plugin.getConfig().getBoolean("sit.enabled", true)) {
            return;
        }
        if (seatEntities.containsKey(player.getUniqueId())) {
            unsit(player);
            return;
        }
        if (!isStandingOnSolidGround(player) || player.isInsideVehicle()) {
            plugin.getMessageService().sendStatus(player, MessageStatus.WARNING, "You must be standing on solid ground to sit.");
            return;
        }
        sitAt(player, player.getLocation().clone().subtract(0.0, 0.15, 0.0));
    }

    /*
     * Checks server-side whether the block directly beneath the player is solid ground.
     */
    private boolean isStandingOnSolidGround(@NotNull Player player) {
        return player.getLocation().clone().subtract(0.0, 0.15, 0.0).getBlock().isSolid();
    }

    /*
     * Toggles the player's sleeping pose (/lay) safely on solid ground.
     */
    public void toggleLay(@NotNull Player player) {
        if (!plugin.getConfig().getBoolean("sit.enabled", true)) {
            return;
        }
        if (customPosePlayers.remove(player.getUniqueId())) {
            player.setPose(Pose.STANDING, false);
            plugin.getMessageService().sendStatus(player, MessageStatus.CONFIRM, "You stood back up.");
            return;
        }
        unsit(player);
        if (!isStandingOnSolidGround(player)) {
            plugin.getMessageService().sendStatus(player, MessageStatus.WARNING, "You must be on solid ground to lay down.");
            return;
        }
        customPosePlayers.add(player.getUniqueId());
        player.setPose(Pose.SLEEPING, true);
        plugin.getMessageService().sendStatus(player, MessageStatus.CONFIRM,
                "You are now laying down. Press " + MessageService.hl(MessageStatus.CONFIRM, "Sneak") + " to stand up.");
    }

    /*
     * Toggles the player's swimming/crawl pose (/crawl) safely.
     */
    public void toggleCrawl(@NotNull Player player) {
        if (!plugin.getConfig().getBoolean("sit.enabled", true)) {
            return;
        }
        if (customPosePlayers.remove(player.getUniqueId())) {
            player.setPose(Pose.STANDING, false);
            plugin.getMessageService().sendStatus(player, MessageStatus.CONFIRM, "You stopped crawling.");
            return;
        }
        unsit(player);
        customPosePlayers.add(player.getUniqueId());
        player.setPose(Pose.SWIMMING, true);
        plugin.getMessageService().sendStatus(player, MessageStatus.CONFIRM,
                "You are now crawling. Press " + MessageService.hl(MessageStatus.CONFIRM, "Sneak") + " to stand up.");
    }

    /*
     * Spawns an invisible marker ArmorStand seat and mounts the player onto it.
     */
    private void sitAt(@NotNull Player player, @NotNull Location seatLoc) {
        unsit(player);
        clearPose(player);
        ArmorStand seat = seatLoc.getWorld().spawn(seatLoc, ArmorStand.class, stand -> {
            stand.setVisible(false);
            stand.setGravity(false);
            stand.setMarker(true);
            stand.setInvulnerable(true);
            stand.setSilent(true);
            stand.setSmall(true);
            stand.setPersistent(false);
            stand.addScoreboardTag("hellnah_seat");
        });
        seatEntities.put(player.getUniqueId(), seat.getUniqueId());
        seat.addPassenger(player);
    }

    /*
     * Removes any active seat entity owned by the player and teleports them safely up slightly.
     */
    public void unsit(@NotNull Player player) {
        UUID seatId = seatEntities.remove(player.getUniqueId());
        if (seatId == null) {
            return;
        }
        Entity seat = Bukkit.getEntity(seatId);
        if (seat != null) {
            seat.eject();
            seat.remove();
        }
    }

    /*
     * Clears any active custom lay/crawl pose on the player.
     */
    private void clearPose(@NotNull Player player) {
        if (customPosePlayers.remove(player.getUniqueId())) {
            player.setPose(Pose.STANDING, false);
        }
    }

    /*
     * Enables empty-hand right-click sitting on stairs and bottom slabs when enabled.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onRightClickSeat(@NotNull PlayerInteractEvent event) {
        if (!plugin.getConfig().getBoolean("sit.enabled", true)) {
            return;
        }
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Player player = event.getPlayer();
        if (player.isSneaking() || !player.getInventory().getItemInMainHand().getType().isAir() || player.isInsideVehicle()) {
            return;
        }
        Block block = event.getClickedBlock();
        if (block == null || block.getRelative(0, 1, 0).getType().isSolid()) {
            return;
        }
        boolean allowStairs = plugin.getConfig().getBoolean("sit.right-click-stairs", true);
        boolean allowSlabs = plugin.getConfig().getBoolean("sit.right-click-slabs", true);
        if (allowStairs && block.getBlockData() instanceof Stairs stairs && stairs.getHalf() == Bisected.Half.BOTTOM) {
            Location loc = block.getLocation().add(0.5, 0.35, 0.5);
            loc.setYaw(player.getLocation().getYaw());
            sitAt(player, loc);
        } else if (allowSlabs && block.getBlockData() instanceof Slab slab && slab.getType() == Slab.Type.BOTTOM) {
            Location loc = block.getLocation().add(0.5, 0.35, 0.5);
            loc.setYaw(player.getLocation().getYaw());
            sitAt(player, loc);
        }
    }

    /*
     * Cleans up the seat ArmorStand immediately when a player dismounts.
     */
    @EventHandler
    public void onDismount(@NotNull EntityDismountEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        UUID seatId = seatEntities.get(player.getUniqueId());
        if (seatId != null && seatId.equals(event.getDismounted().getUniqueId())) {
            seatEntities.remove(player.getUniqueId());
            event.getDismounted().remove();
            player.getScheduler().runDelayed(plugin, task -> {
                Location safe = player.getLocation().clone().add(0.0, 0.5, 0.0);
                player.teleportAsync(safe);
            }, null, 1L);
        }
    }

    /*
     * Cancels lay/crawl pose when the player sneaks.
     */
    @EventHandler
    public void onSneak(@NotNull PlayerToggleSneakEvent event) {
        if (event.isSneaking()) {
            clearPose(event.getPlayer());
        }
    }

    /*
     * Cancels sit or lay/crawl poses immediately upon taking damage.
     */
    @EventHandler(ignoreCancelled = true)
    public void onDamage(@NotNull EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player) {
            unsit(player);
            clearPose(player);
        }
    }

    /*
     * Cleans up seat entities and poses cleanly on disconnect.
     */
    @EventHandler
    public void onQuit(@NotNull PlayerQuitEvent event) {
        unsit(event.getPlayer());
        clearPose(event.getPlayer());
    }

    /*
     * Removes all active seat entities on plugin disable so no orphan stands remain.
     */
    public void shutdown() {
        for (UUID seatId : seatEntities.values()) {
            Entity seat = Bukkit.getEntity(seatId);
            if (seat != null) {
                seat.eject();
                seat.remove();
            }
        }
        seatEntities.clear();
        customPosePlayers.clear();
    }
}
