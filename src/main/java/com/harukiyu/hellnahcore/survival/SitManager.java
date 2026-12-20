package com.harukiyu.hellnahcore.survival;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.message.MessageStatus;
import com.harukiyu.hellnahcore.util.TextUtil;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.type.Slab;
import org.bukkit.block.data.type.Stairs;
import org.bukkit.entity.AreaEffectCloud;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/*
 * GSit-inspired, Bedrock-friendly Sit, Crawl, Lay, LegsUp, Bellyflop, Spin, and Player-Sit engine.
 * Automatically cancels all seats, poses, crawls, spins, and player stacks on CombatTag or damage.
 */
public final class SitManager implements Listener {

    private static final double BASE_SEAT_OFFSET = -0.025d;
    private static final double STAIR_XZ_OFFSET = 0.123d;
    private static final double STAIR_Y_OFFSET = 0.5d;
    private static final double PLAYER_SIT_MAX_DIST_SQ = 16.0d;
    private static final String SEAT_TAG = "hellnah_seat";
    private static final String PLAYER_SIT_TAG = "hellnah_playersit";

    /*
     * Supported GSit-style seat and pose modes.
     */
    public enum SitPoseMode {
        SIT,
        LAY,
        LEGSUP,
        BELLYFLOP,
        SPIN
    }

    /*
     * Active seat record holding the ArmorStand entity, supporting block, pose mode, and safe return location.
     */
    private record ActiveSeat(
            @NotNull UUID seatEntityUuid,
            @NotNull Block supportBlock,
            @NotNull Location returnLocation,
            @NotNull SitPoseMode mode,
            @Nullable ScheduledTask spinTask
    ) {
    }

    /*
     * Active crawl state tracking the client-side fake barrier block above the player's head.
     */
    private static final class ActiveCrawl {
        private @Nullable Location fakeBarrierLoc;

        private ActiveCrawl(@Nullable Location fakeBarrierLoc) {
            this.fakeBarrierLoc = fakeBarrierLoc;
        }
    }

    /*
     * Active Player-Sit link between a bottom carrier, top rider, and the spacer AreaEffectCloud.
     */
    private record PlayerSitLink(
            @NotNull UUID carrierUuid,
            @NotNull UUID riderUuid,
            @NotNull UUID spacerEntityUuid
    ) {
    }

    private final HellnahCore plugin;
    private final Map<UUID, ActiveSeat> activeSeats = new ConcurrentHashMap<>();
    private final Map<UUID, ActiveCrawl> activeCrawls = new ConcurrentHashMap<>();
    private final Map<UUID, PlayerSitLink> riderLinks = new ConcurrentHashMap<>();
    private final Map<UUID, PlayerSitLink> carrierLinks = new ConcurrentHashMap<>();

    /*
     * Constructs the GSit-style SitManager bound to HellnahCore.
     */
    public SitManager(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    /*
     * Toggles sitting on the block directly beneath the player (/sit).
     */
    public void toggleSit(@NotNull Player player) {
        togglePoseMode(player, SitPoseMode.SIT);
    }

    /*
     * Toggles laying down on the block directly beneath the player (/lay).
     */
    public void toggleLay(@NotNull Player player) {
        togglePoseMode(player, SitPoseMode.LAY);
    }

    /*
     * Toggles legs-up lounging on the block directly beneath the player (/legsup).
     */
    public void toggleLegsUp(@NotNull Player player) {
        togglePoseMode(player, SitPoseMode.LEGSUP);
    }

    /*
     * Toggles bellyflop pose on the block directly beneath the player (/bellyflop).
     */
    public void toggleBellyflop(@NotNull Player player) {
        togglePoseMode(player, SitPoseMode.BELLYFLOP);
    }

    /*
     * Toggles spinning pose on the block directly beneath the player (/spin).
     */
    public void toggleSpin(@NotNull Player player) {
        togglePoseMode(player, SitPoseMode.SPIN);
    }

    /*
     * Toggles Bedrock-friendly ground crawling using a client-side barrier block above the head (/crawl).
     */
    public void toggleCrawl(@NotNull Player player) {
        if (!plugin.getConfig().getBoolean("sit.enabled", true)) {
            return;
        }
        if (activeCrawls.containsKey(player.getUniqueId())) {
            stopCrawl(player);
            return;
        }
        if (isBlockedByCombat(player)) {
            return;
        }
        if (player.isInsideVehicle() || player.isFlying() || !isStandingOnSolidGround(player)) {
            sendLocalizedWarning(player, "You must be standing on solid ground to crawl.",
                    "Anda harus berdiri di atas blok padat untuk merangkak.");
            return;
        }
        unsit(player, false);
        stopPlayerSit(player);

        ActiveCrawl crawl = new ActiveCrawl(null);
        activeCrawls.put(player.getUniqueId(), crawl);
        updateCrawlBarrier(player, player.getLocation(), crawl);
        player.setPose(Pose.SWIMMING, true);
        sendActionHint(player, "<gray>Crawling active. Press <#FFD166>Sneak</#FFD166> or <#FFD166>/crawl</#FFD166> to stand up.</gray>",
                "<gray>Mode merangkak aktif. Tekan <#FFD166>Sneak</#FFD166> atau <#FFD166>/crawl</#FFD166> untuk berdiri.</gray>");
    }

    /*
     * Immediately cancels all active seats, poses, crawls, spins, and player-sit stacks on combat tag.
     */
    public void cancelAllForCombat(@NotNull Player player) {
        unsit(player, false);
        stopCrawl(player);
        stopPlayerSit(player);
    }

    /*
     * Toggles a block-anchored sit or pose mode cleanly.
     */
    private void togglePoseMode(@NotNull Player player, @NotNull SitPoseMode mode) {
        if (!plugin.getConfig().getBoolean("sit.enabled", true)) {
            return;
        }
        ActiveSeat existing = activeSeats.get(player.getUniqueId());
        if (existing != null) {
            unsit(player, true);
            if (existing.mode() == mode) {
                return;
            }
        }
        if (isBlockedByCombat(player)) {
            return;
        }
        if (player.isInsideVehicle() || player.isFlying() || !isStandingOnSolidGround(player)) {
            sendLocalizedWarning(player, "You must be standing on solid ground to do that.",
                    "Anda harus berdiri di atas blok padat untuk melakukannya.");
            return;
        }
        Block below = findSupportBlock(player);
        if (below == null) {
            return;
        }
        Location seatLoc = computeBlockSeatLocation(below, player.getLocation(), mode, false);
        sitAt(player, below, seatLoc, mode);
    }

    /*
     * Spawns a GSit-style invisible marker ArmorStand seat and applies the selected pose mode.
     */
    private void sitAt(@NotNull Player player,
                       @NotNull Block supportBlock,
                       @NotNull Location seatLoc,
                       @NotNull SitPoseMode mode) {
        unsit(player, false);
        stopCrawl(player);
        stopPlayerSit(player);

        Location returnLoc = player.getLocation().clone();
        ArmorStand seat = seatLoc.getWorld().spawn(seatLoc, ArmorStand.class, stand -> {
            stand.setInvisible(true);
            stand.setGravity(false);
            stand.setMarker(true);
            stand.setInvulnerable(true);
            stand.setSilent(true);
            stand.setSmall(true);
            stand.setBasePlate(false);
            stand.setPersistent(false);
            stand.addScoreboardTag(SEAT_TAG);
        });

        if (!seat.addPassenger(player)) {
            seat.remove();
            return;
        }

        ScheduledTask spinTask = null;
        switch (mode) {
            case SIT -> {
            }
            case LAY, LEGSUP -> player.setPose(Pose.SLEEPING, true);
            case BELLYFLOP -> player.setPose(Pose.SWIMMING, true);
            case SPIN -> {
                player.setPose(Pose.SPIN_ATTACK, true);
                spinTask = player.getScheduler().runAtFixedRate(plugin, task -> {
                    ActiveSeat cur = activeSeats.get(player.getUniqueId());
                    if (cur == null || !player.isOnline() || !seat.isValid()) {
                        task.cancel();
                        return;
                    }
                    float nextYaw = (seat.getLocation().getYaw() + 25.0f) % 360.0f;
                    seat.setRotation(nextYaw, 0.0f);
                    player.setRotation(nextYaw, player.getLocation().getPitch());
                }, null, 1L, 1L);
            }
        }

        activeSeats.put(player.getUniqueId(), new ActiveSeat(seat.getUniqueId(), supportBlock, returnLoc, mode, spinTask));
        sendActionHint(player, "<gray>Press <#FFD166>Sneak</#FFD166> to stand up.</gray>",
                "<gray>Tekan <#FFD166>Sneak</#FFD166> untuk berdiri kembali.</gray>");
    }

    /*
     * Dismounts the player from their active seat, removes the ArmorStand, and restores pose & safe position.
     */
    public void unsit(@NotNull Player player, boolean teleportBack) {
        ActiveSeat seat = activeSeats.remove(player.getUniqueId());
        if (seat == null) {
            return;
        }
        ScheduledTask spinTask = seat.spinTask();
        if (spinTask != null) {
            spinTask.cancel();
        }
        player.setPose(Pose.STANDING, false);
        Entity stand = Bukkit.getEntity(seat.seatEntityUuid());
        if (stand != null) {
            stand.eject();
            stand.remove();
        }
        if (teleportBack && player.isOnline()) {
            Location safe = seat.returnLocation().clone();
            if (safe.getWorld() != null) {
                player.teleportAsync(safe);
            }
        }
    }

    /*
     * Stops crawling and restores the real block data where the fake client-side barrier was sent.
     */
    public void stopCrawl(@NotNull Player player) {
        ActiveCrawl crawl = activeCrawls.remove(player.getUniqueId());
        if (crawl == null) {
            return;
        }
        Location prevBarrier = crawl.fakeBarrierLoc;
        if (prevBarrier != null && prevBarrier.getWorld() != null) {
            player.sendBlockChange(prevBarrier, prevBarrier.getBlock().getBlockData());
            crawl.fakeBarrierLoc = null;
        }
        player.setPose(Pose.STANDING, false);
    }

    /*
     * Mounts a player on top of another player's head using a GSit-style zero-radius AreaEffectCloud spacer.
     */
    public boolean sitOnPlayer(@NotNull Player rider, @NotNull Player target) {
        if (!plugin.getConfig().getBoolean("sit.enabled", true)) {
            return false;
        }
        if (rider.getUniqueId().equals(target.getUniqueId())) {
            return false;
        }
        if (isBlockedByCombat(rider) || plugin.getCombatTagManager().isTagged(target.getUniqueId())) {
            return false;
        }
        if (rider.isInsideVehicle() || rider.isFlying() || target.isSneaking()) {
            return false;
        }
        if (riderLinks.containsKey(rider.getUniqueId())) {
            return false;
        }

        Player topCarrier = target;
        int guard = 0;
        while (carrierLinks.containsKey(topCarrier.getUniqueId()) && guard++ < 8) {
            UUID nextUuid = carrierLinks.get(topCarrier.getUniqueId()).riderUuid();
            if (nextUuid.equals(rider.getUniqueId())) {
                return false;
            }
            Player next = Bukkit.getPlayer(nextUuid);
            if (next == null || !next.isOnline()) {
                break;
            }
            topCarrier = next;
        }

        unsit(rider, false);
        stopCrawl(rider);

        Location spawnLoc = topCarrier.getLocation();
        AreaEffectCloud spacer = spawnLoc.getWorld().spawn(spawnLoc, AreaEffectCloud.class, cloud -> {
            cloud.setRadius(0.0f);
            cloud.setDuration(Integer.MAX_VALUE);
            cloud.setWaitTime(0);
            cloud.setInvulnerable(true);
            cloud.setSilent(true);
            cloud.setPersistent(false);
            cloud.addScoreboardTag(PLAYER_SIT_TAG);
        });

        if (!topCarrier.addPassenger(spacer) || !spacer.addPassenger(rider)) {
            spacer.remove();
            return false;
        }

        PlayerSitLink link = new PlayerSitLink(topCarrier.getUniqueId(), rider.getUniqueId(), spacer.getUniqueId());
        riderLinks.put(rider.getUniqueId(), link);
        carrierLinks.put(topCarrier.getUniqueId(), link);
        sendActionHint(rider, "<gray>Sitting on <#FFD166>" + TextUtil.escape(topCarrier.getName()) + "</#FFD166>. Press Sneak to dismount.</gray>",
                "<gray>Duduk di atas <#FFD166>" + TextUtil.escape(topCarrier.getName()) + "</#FFD166>. Tekan Sneak untuk turun.</gray>");
        return true;
    }

    /*
     * Dismounts a player from any Player-Sit stack (both as rider and as carrier) and removes spacer entities.
     */
    public void stopPlayerSit(@NotNull Player player) {
        PlayerSitLink asRider = riderLinks.remove(player.getUniqueId());
        if (asRider != null) {
            carrierLinks.remove(asRider.carrierUuid());
            player.leaveVehicle();
            Entity spacer = Bukkit.getEntity(asRider.spacerEntityUuid());
            if (spacer != null) {
                spacer.eject();
                spacer.remove();
            }
        }
        PlayerSitLink asCarrier = carrierLinks.remove(player.getUniqueId());
        if (asCarrier != null) {
            riderLinks.remove(asCarrier.riderUuid());
            player.eject();
            Entity spacer = Bukkit.getEntity(asCarrier.spacerEntityUuid());
            if (spacer != null) {
                spacer.eject();
                spacer.remove();
            }
        }
    }

    /*
     * Allows right-clicking a nearby player with an empty hand to sit on their head.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerInteractEntity(@NotNull PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        if (!(event.getRightClicked() instanceof Player target)) {
            return;
        }
        Player rider = event.getPlayer();
        if (rider.isSneaking() || !rider.getInventory().getItemInMainHand().getType().isAir()) {
            return;
        }
        if (rider.getWorld() != target.getWorld()
                || rider.getLocation().distanceSquared(target.getLocation()) > PLAYER_SIT_MAX_DIST_SQ) {
            return;
        }
        if (sitOnPlayer(rider, target)) {
            event.setCancelled(true);
        }
    }

    /*
     * Allows right-clicking stairs or bottom slabs with an empty hand to sit directly.
     */
    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onRightClickSeatBlock(@NotNull PlayerInteractEvent event) {
        if (!plugin.getConfig().getBoolean("sit.enabled", true)
                || !plugin.getConfig().getBoolean("sit.click-stairs-slabs", true)) {
            return;
        }
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Player player = event.getPlayer();
        if (player.isSneaking() || player.isInsideVehicle() || !player.getInventory().getItemInMainHand().getType().isAir()) {
            return;
        }
        Block block = event.getClickedBlock();
        if (block == null || event.getBlockFace() != BlockFace.UP) {
            return;
        }
        if (!block.getRelative(BlockFace.UP).isPassable()) {
            return;
        }
        boolean valid = false;
        if (block.getBlockData() instanceof Stairs stairs && stairs.getHalf() == Bisected.Half.BOTTOM) {
            valid = true;
        } else if (block.getBlockData() instanceof Slab slab && slab.getType() == Slab.Type.BOTTOM) {
            valid = true;
        }
        if (!valid || isBlockedByCombat(player)) {
            return;
        }
        Location seatLoc = computeBlockSeatLocation(block, player.getLocation(), SitPoseMode.SIT, true);
        sitAt(player, block, seatLoc, SitPoseMode.SIT);
        event.setCancelled(true);
    }

    /*
     * Cleans up ArmorStand seats and Player-Sit spacers when a player dismounts.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onDismount(@NotNull EntityDismountEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        Entity vehicle = event.getDismounted();
        if (vehicle.getScoreboardTags().contains(SEAT_TAG)) {
            unsit(player, true);
        } else if (vehicle.getScoreboardTags().contains(PLAYER_SIT_TAG)) {
            stopPlayerSit(player);
        }
    }

    /*
     * Stops crawling on sneak, or ejects a rider when the carrier sneaks.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onSneak(@NotNull PlayerToggleSneakEvent event) {
        if (!event.isSneaking()) {
            return;
        }
        Player player = event.getPlayer();
        if (activeCrawls.containsKey(player.getUniqueId())) {
            stopCrawl(player);
        }
        if (carrierLinks.containsKey(player.getUniqueId())) {
            stopPlayerSit(player);
        }
    }

    /*
     * Updates the client-side fake crawl barrier dynamically as a crawling player moves across blocks.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerMove(@NotNull PlayerMoveEvent event) {
        Player player = event.getPlayer();
        ActiveCrawl crawl = activeCrawls.get(player.getUniqueId());
        if (crawl != null) {
            if (player.isFlying() || player.isInWater()) {
                stopCrawl(player);
                return;
            }
            if (event.getFrom().getBlockX() != event.getTo().getBlockX()
                    || event.getFrom().getBlockY() != event.getTo().getBlockY()
                    || event.getFrom().getBlockZ() != event.getTo().getBlockZ()) {
                updateCrawlBarrier(player, event.getTo(), crawl);
            }
            player.setPose(Pose.SWIMMING, true);
        }
    }

    /*
     * Cancels active seats, poses, crawls, or player-sit stacks if the player takes damage.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(@NotNull EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player) {
            cancelAllForCombat(player);
        }
    }

    /*
     * Ejects seated players if their supporting block is broken.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(@NotNull BlockBreakEvent event) {
        Block broken = event.getBlock();
        List<UUID> toUnsit = new ArrayList<>();
        for (Map.Entry<UUID, ActiveSeat> e : activeSeats.entrySet()) {
            if (e.getValue().supportBlock().equals(broken)) {
                toUnsit.add(e.getKey());
            }
        }
        for (UUID uuid : toUnsit) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) {
                unsit(p, false);
            }
        }
    }

    /*
     * Cleans up all active seats, crawls, and player-sit stacks on teleport, death, or quit.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(@NotNull PlayerTeleportEvent event) {
        Player player = event.getPlayer();
        if (activeCrawls.containsKey(player.getUniqueId())) {
            stopCrawl(player);
        }
        if (riderLinks.containsKey(player.getUniqueId()) || carrierLinks.containsKey(player.getUniqueId())) {
            stopPlayerSit(player);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(@NotNull PlayerDeathEvent event) {
        cancelAllForCombat(event.getEntity());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(@NotNull PlayerQuitEvent event) {
        cancelAllForCombat(event.getPlayer());
    }

    /*
     * Cleans up every active seat entity, crawl barrier, spin task, and spacer cloud on plugin shutdown.
     */
    public void shutdown() {
        for (UUID uuid : new ArrayList<>(activeSeats.keySet())) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) {
                unsit(p, false);
            } else {
                ActiveSeat s = activeSeats.remove(uuid);
                if (s != null) {
                    ScheduledTask spinTask = s.spinTask();
                    if (spinTask != null) {
                        spinTask.cancel();
                    }
                    Entity e = Bukkit.getEntity(s.seatEntityUuid());
                    if (e != null) {
                        e.remove();
                    }
                }
            }
        }
        for (UUID uuid : new ArrayList<>(activeCrawls.keySet())) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) {
                stopCrawl(p);
            }
        }
        activeCrawls.clear();
        for (UUID uuid : new ArrayList<>(riderLinks.keySet())) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) {
                stopPlayerSit(p);
            }
        }
        riderLinks.clear();
        carrierLinks.clear();
    }

    private boolean isBlockedByCombat(@NotNull Player player) {
        if (plugin.getCombatTagManager().isTagged(player.getUniqueId())) {
            sendLocalizedWarning(player, "You cannot sit or pose while in combat!",
                    "Anda tidak dapat duduk atau berpose saat sedang dalam combat!");
            return true;
        }
        return false;
    }

    private boolean isStandingOnSolidGround(@NotNull Player player) {
        return findSupportBlock(player) != null;
    }

    private @Nullable Block findSupportBlock(@NotNull Player player) {
        Block direct = player.getLocation().clone().subtract(0.0, 0.15, 0.0).getBlock();
        if (direct.isSolid()) {
            return direct;
        }
        Block below = player.getLocation().clone().subtract(0.0, 0.6, 0.0).getBlock();
        return below.isSolid() ? below : null;
    }

    private @NotNull Location computeBlockSeatLocation(@NotNull Block block,
                                                       @NotNull Location playerLoc,
                                                       @NotNull SitPoseMode mode,
                                                       boolean centerBlock) {
        double x = centerBlock ? (block.getX() + 0.5d) : playerLoc.getX();
        double z = centerBlock ? (block.getZ() + 0.5d) : playerLoc.getZ();
        double y = block.getBoundingBox().getMaxY() + BASE_SEAT_OFFSET;
        float yaw = playerLoc.getYaw();

        if (block.getBlockData() instanceof Stairs stairs && stairs.getHalf() == Bisected.Half.BOTTOM) {
            y = block.getY() + STAIR_Y_OFFSET + BASE_SEAT_OFFSET;
            BlockFace facing = stairs.getFacing().getOppositeFace();
            x = block.getX() + 0.5d + (facing.getModX() * STAIR_XZ_OFFSET);
            z = block.getZ() + 0.5d + (facing.getModZ() * STAIR_XZ_OFFSET);
            yaw = faceToYaw(facing);
        }
        if (mode == SitPoseMode.LEGSUP) {
            y += 0.22d;
        }
        return new Location(block.getWorld(), x, y, z, yaw, 0.0f);
    }

    private void updateCrawlBarrier(@NotNull Player player, @NotNull Location loc, @NotNull ActiveCrawl crawl) {
        Location newAbove = loc.getBlock().getRelative(BlockFace.UP).getLocation();
        Location prevBarrier = crawl.fakeBarrierLoc;
        if (prevBarrier != null && prevBarrier.equals(newAbove)) {
            return;
        }
        if (prevBarrier != null && prevBarrier.getWorld() != null) {
            player.sendBlockChange(prevBarrier, prevBarrier.getBlock().getBlockData());
        }
        if (newAbove.getBlock().isPassable()) {
            player.sendBlockChange(newAbove, Material.BARRIER.createBlockData());
            crawl.fakeBarrierLoc = newAbove;
        } else {
            crawl.fakeBarrierLoc = null;
        }
    }

    private static float faceToYaw(@NotNull BlockFace face) {
        return switch (face) {
            case SOUTH -> 0.0f;
            case WEST -> 90.0f;
            case NORTH -> 180.0f;
            case EAST -> -90.0f;
            default -> 0.0f;
        };
    }

    private void sendLocalizedWarning(@NotNull Player player, @NotNull String en, @NotNull String id) {
        boolean isId = plugin.getLanguageManager().getEffectiveLanguage(player).code().toLowerCase(Locale.ROOT).startsWith("id");
        plugin.getMessageService().sendStatus(player, MessageStatus.WARNING, isId ? id : en);
    }

    private void sendActionHint(@NotNull Player player, @NotNull String en, @NotNull String id) {
        boolean isId = plugin.getLanguageManager().getEffectiveLanguage(player).code().toLowerCase(Locale.ROOT).startsWith("id");
        player.sendActionBar(TextUtil.parse(isId ? id : en));
    }
}
