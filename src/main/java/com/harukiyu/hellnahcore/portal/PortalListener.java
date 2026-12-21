package com.harukiyu.hellnahcore.portal;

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
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.jetbrains.annotations.NotNull;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/*
 * Handles Portal Wand selection, player entry detection, vanilla portal interception,
 * and water/lava fluid flow and damage protection inside Custom Portals.
 */
public final class PortalListener implements Listener {

    private final HellnahCore plugin;
    private final PortalManager portalManager;
    private final Map<UUID, Long> lavaGraceUntil = new ConcurrentHashMap<>();

    /*
     * Constructs the PortalListener bound to HellnahCore and PortalManager.
     */
    public PortalListener(@NotNull HellnahCore plugin, @NotNull PortalManager portalManager) {
        this.plugin = plugin;
        this.portalManager = portalManager;
    }

    /*
     * Sets Pos1 (left-click) or Pos2 (right-click) when an admin uses the Portal Selection Wand.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onWandInteract(@NotNull PlayerInteractEvent event) {
        Block clicked = event.getClickedBlock();
        if (event.getHand() != EquipmentSlot.HAND || clicked == null) {
            return;
        }
        if (!portalManager.isSelectionWand(event.getItem())) {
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
            portalManager.setPos1(player.getUniqueId(), loc);
            plugin.getMessageService().sendStatus(player, MessageStatus.SUCCESS,
                    "Portal Pos1 set: " + MessageService.hl(MessageStatus.SUCCESS, coords));
        } else {
            portalManager.setPos2(player.getUniqueId(), loc);
            plugin.getMessageService().sendStatus(player, MessageStatus.SUCCESS,
                    "Portal Pos2 set: " + MessageService.hl(MessageStatus.SUCCESS, coords));
        }

        PortalCuboid cuboid = portalManager.getSelectionCuboid(player.getUniqueId());
        if (cuboid != null) {
            plugin.getMessageService().sendStatus(player, MessageStatus.INFO,
                    "Selection ready (" + cuboid.volume() + " blocks). Run "
                            + MessageService.hl(MessageStatus.INFO, "/portal create <name> [trigger]"));
        }

        event.setCancelled(true);
        event.setUseInteractedBlock(Event.Result.DENY);
        event.setUseItemInHand(Event.Result.DENY);
    }

    /*
     * Detects block-step entry into Custom Portals and suppresses lava ignition inside lava portals.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerMove(@NotNull PlayerMoveEvent event) {
        Location to = event.getTo();
        if (event.getFrom().getWorld() != to.getWorld()) {
            return;
        }
        Player player = event.getPlayer();
        if (player.getFireTicks() > 0 && portalManager.isInsideFluidPortal(to, PortalTrigger.LAVA)) {
            grantLavaGrace(player);
            player.setFireTicks(0);
        }
        if (event.getFrom().getBlockX() == to.getBlockX()
                && event.getFrom().getBlockY() == to.getBlockY()
                && event.getFrom().getBlockZ() == to.getBlockZ()) {
            return;
        }
        if (portalManager.isInsideFluidPortal(to, PortalTrigger.LAVA)) {
            grantLavaGrace(player);
            player.setFireTicks(0);
        }
        portalManager.handleMove(player, to);
    }

    /*
     * Cancels vanilla Nether/End portal teleportation when inside a Custom Portal region.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onVanillaPortal(@NotNull PlayerPortalEvent event) {
        if (portalManager.isInsideAnyCustomPortal(event.getFrom())) {
            event.setCancelled(true);
        }
    }

    /*
     * Prevents protected water or lava blocks inside Custom Portals from flowing out.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFluidFlow(@NotNull BlockFromToEvent event) {
        if (portalManager.isProtectedFluidBlock(event.getBlock())) {
            event.setCancelled(true);
        }
    }

    /*
     * Prevents drowning, fire, or lava damage inside fluid-triggered Custom Portals.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFluidDamage(@NotNull EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        PortalTrigger fluid = switch (event.getCause()) {
            case LAVA, FIRE, FIRE_TICK -> PortalTrigger.LAVA;
            case DROWNING -> PortalTrigger.WATER;
            default -> null;
        };
        if (fluid == null) {
            return;
        }
        boolean inside = portalManager.isInsideFluidPortal(player.getLocation(), fluid)
                || portalManager.isInsideFluidPortal(player.getEyeLocation(), fluid);
        if (inside || (fluid == PortalTrigger.LAVA && hasLavaGrace(player))) {
            event.setCancelled(true);
            if (fluid == PortalTrigger.LAVA) {
                grantLavaGrace(player);
                player.setFireTicks(0);
            }
        }
    }

    /*
     * Prevents combustion inside lava-triggered Custom Portals.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFluidCombust(@NotNull EntityCombustEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        if (portalManager.isInsideFluidPortal(player.getLocation(), PortalTrigger.LAVA)
                || portalManager.isInsideFluidPortal(player.getEyeLocation(), PortalTrigger.LAVA)
                || hasLavaGrace(player)) {
            event.setCancelled(true);
            grantLavaGrace(player);
            player.setFireTicks(0);
        }
    }

    /*
     * Cleans up player tracking state on disconnect.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(@NotNull PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        portalManager.cleanupPlayer(uuid);
        lavaGraceUntil.remove(uuid);
    }

    private void grantLavaGrace(@NotNull Player player) {
        lavaGraceUntil.put(player.getUniqueId(), System.currentTimeMillis() + 3000L);
    }

    private boolean hasLavaGrace(@NotNull Player player) {
        Long until = lavaGraceUntil.get(player.getUniqueId());
        return until != null && System.currentTimeMillis() < until;
    }
}
