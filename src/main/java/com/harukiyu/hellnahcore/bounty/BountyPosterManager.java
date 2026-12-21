package com.harukiyu.hellnahcore.bounty;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.economy.CurrencyDefinition;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.MapMeta;
import org.bukkit.map.MapView;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/*
 * Manages admin-placed Bounty Wanted Posters (Top-Rank auto-updating boards & fixed-target posters),
 * re-attaches custom MapViews after restart/chunk loads, and blocks non-admins from taking,
 * rotating, or breaking poster ItemFrames.
 */
public final class BountyPosterManager implements Listener {

    private final HellnahCore plugin;
    private final BountyManager bountyManager;
    private final NamespacedKey targetKey;
    private final NamespacedKey topRankKey;

    private final Map<UUID, MapView> cachedMapViews = new ConcurrentHashMap<>();
    private final Map<Integer, MapView> topMapViews = new ConcurrentHashMap<>();
    private final Set<BountyPosterRenderer> registeredRenderers = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private ScheduledTask updateTask;

    /*
     * Initializes poster PDC keys and binds to BountyManager.
     */
    public BountyPosterManager(@NotNull HellnahCore plugin, @NotNull BountyManager bountyManager) {
        this.plugin = plugin;
        this.bountyManager = bountyManager;
        this.targetKey = new NamespacedKey(plugin, "bounty_poster_target");
        this.topRankKey = new NamespacedKey(plugin, "bounty_poster_top_rank");
        startTicker();
    }

    /*
     * Starts the 20-second periodic check keeping all placed posters synchronized.
     */
    private void startTicker() {
        this.updateTask = Bukkit.getGlobalRegionScheduler().runAtFixedRate(
                plugin, task -> updateAllPosters(), 20L * 20L, 20L * 20L);
    }

    /*
     * Cancels scheduled updates and clears cached renderers on plugin shutdown.
     */
    public void shutdown() {
        if (updateTask != null) {
            updateTask.cancel();
            updateTask = null;
        }
        registeredRenderers.clear();
        cachedMapViews.clear();
        topMapViews.clear();
        BountyPosterRenderer.clearSkinCache();
    }

    /*
     * Triggers synchronization and re-rendering across all active poster boards.
     */
    public void updateAllPosters() {
        for (BountyPosterRenderer renderer : registeredRenderers) {
            renderer.checkAndUpdate();
        }
    }

    /*
     * Creates a dynamic auto-updating Wanted Poster map item for a Top-Rank slot (e.g. Top #1, #2, #3).
     */
    public @NotNull ItemStack createTopPosterItem(@NotNull World world, int rank) {
        ItemStack item = new ItemStack(Material.FILLED_MAP);
        MapMeta meta = (MapMeta) item.getItemMeta();
        if (meta == null) {
            return item;
        }
        int safeRank = Math.max(1, rank);
        MapView mapView = getOrCreateTopMapView(world, safeRank);
        meta.setMapView(mapView);

        meta.displayName(Component.text("Wanted Poster: Top #" + safeRank, NamedTextColor.GOLD)
                .decoration(TextDecoration.ITALIC, false));
        List<Component> lore = new ArrayList<>();
        lore.add(Component.text("Rank: ", NamedTextColor.GRAY)
                .append(Component.text("Top #" + safeRank, NamedTextColor.YELLOW))
                .decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text("Auto-updates with active Top #" + safeRank + " bounty.", NamedTextColor.AQUA)
                .decoration(TextDecoration.ITALIC, false));
        lore.add(Component.empty());
        lore.add(Component.text("Place in an Item Frame at Spawn (Admin Protected).", NamedTextColor.DARK_GRAY)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(lore);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        meta.getPersistentDataContainer().set(topRankKey, PersistentDataType.INTEGER, safeRank);
        item.setItemMeta(meta);
        return item;
    }

    /*
     * Creates a Wanted Poster map item pinned to a specific target player.
     */
    public @NotNull ItemStack createPlayerPosterItem(@NotNull World world,
                                                     @NotNull UUID targetUuid,
                                                     @NotNull String targetName,
                                                     double amount) {
        ItemStack item = new ItemStack(Material.FILLED_MAP);
        MapMeta meta = (MapMeta) item.getItemMeta();
        if (meta == null) {
            return item;
        }
        MapView mapView = getOrCreatePlayerMapView(world, targetUuid, targetName);
        meta.setMapView(mapView);

        CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
        meta.displayName(Component.text("Wanted Poster: ", NamedTextColor.GOLD)
                .append(Component.text(targetName, NamedTextColor.YELLOW))
                .decoration(TextDecoration.ITALIC, false));
        List<Component> lore = new ArrayList<>();
        lore.add(Component.text("Target: ", NamedTextColor.GRAY)
                .append(Component.text(targetName, NamedTextColor.WHITE))
                .decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text("Reward: ", NamedTextColor.GRAY)
                .append(Component.text(primary.format(amount), NamedTextColor.GREEN))
                .decoration(TextDecoration.ITALIC, false));
        lore.add(Component.empty());
        lore.add(Component.text("Place in an Item Frame at Spawn (Admin Protected).", NamedTextColor.DARK_GRAY)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(lore);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        meta.getPersistentDataContainer().set(targetKey, PersistentDataType.STRING, targetUuid.toString());
        item.setItemMeta(meta);
        return item;
    }

    /*
     * Returns or creates the cached MapView for a fixed target player.
     */
    public @NotNull MapView getOrCreatePlayerMapView(@NotNull World world,
                                                     @NotNull UUID targetUuid,
                                                     @NotNull String targetName) {
        return cachedMapViews.computeIfAbsent(targetUuid, k -> {
            MapView view = Bukkit.createMap(world);
            view.setTrackingPosition(false);
            view.setUnlimitedTracking(false);
            view.setLocked(true);
            view.getRenderers().forEach(view::removeRenderer);
            BountyPosterRenderer renderer = new BountyPosterRenderer(plugin, bountyManager, targetUuid, targetName);
            view.addRenderer(renderer);
            registeredRenderers.add(renderer);
            return view;
        });
    }

    /*
     * Returns or creates the cached MapView for an auto-updating Top-Rank slot.
     */
    public @NotNull MapView getOrCreateTopMapView(@NotNull World world, int rank) {
        int safeRank = Math.max(1, rank);
        return topMapViews.computeIfAbsent(safeRank, k -> {
            MapView view = Bukkit.createMap(world);
            view.setTrackingPosition(false);
            view.setUnlimitedTracking(false);
            view.setLocked(true);
            view.getRenderers().forEach(view::removeRenderer);
            BountyPosterRenderer renderer = new BountyPosterRenderer(plugin, bountyManager, safeRank);
            view.addRenderer(renderer);
            registeredRenderers.add(renderer);
            return view;
        });
    }

    /*
     * Checks whether an ItemStack is a HellnahCore Bounty Wanted Poster map.
     */
    public boolean isPosterItem(@Nullable ItemStack item) {
        if (item == null || item.getType() != Material.FILLED_MAP || !item.hasItemMeta()) {
            return false;
        }
        if (!(item.getItemMeta() instanceof MapMeta meta)) {
            return false;
        }
        return meta.getPersistentDataContainer().has(targetKey, PersistentDataType.STRING)
                || meta.getPersistentDataContainer().has(topRankKey, PersistentDataType.INTEGER);
    }

    /*
     * Prevents non-admins from rotating or taking a Wanted Poster from an Item Frame.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFrameInteract(@NotNull PlayerInteractEntityEvent event) {
        if (!(event.getRightClicked() instanceof ItemFrame frame)) {
            return;
        }
        if (!isPosterItem(frame.getItem())) {
            return;
        }
        Player player = event.getPlayer();
        if (!plugin.getPermissionService().isAdminOrAbove(player)) {
            event.setCancelled(true);
        }
    }

    /*
     * Prevents non-admins, projectiles, and mobs from popping a Wanted Poster out of an Item Frame.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFrameDamageByEntity(@NotNull EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof ItemFrame frame)) {
            return;
        }
        if (!isPosterItem(frame.getItem())) {
            return;
        }
        if (event.getDamager() instanceof Player player && plugin.getPermissionService().isAdminOrAbove(player)) {
            return;
        }
        event.setCancelled(true);
    }

    /*
     * Protects poster Item Frames from environmental damage (explosions, fire, lightning).
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFrameDamage(@NotNull EntityDamageEvent event) {
        if (!(event.getEntity() instanceof ItemFrame frame)) {
            return;
        }
        if (!isPosterItem(frame.getItem())) {
            return;
        }
        if (event instanceof EntityDamageByEntityEvent) {
            return;
        }
        event.setCancelled(true);
    }

    /*
     * Prevents non-admins and explosions/physics from breaking an Item Frame holding a Wanted Poster.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHangingBreak(@NotNull HangingBreakEvent event) {
        if (!(event.getEntity() instanceof ItemFrame frame)) {
            return;
        }
        if (!isPosterItem(frame.getItem())) {
            return;
        }
        if (event instanceof HangingBreakByEntityEvent byEntity
                && byEntity.getRemover() instanceof Player player
                && plugin.getPermissionService().isAdminOrAbove(player)) {
            return;
        }
        event.setCancelled(true);
    }

    /*
     * Re-attaches custom BountyPosterRenderer MapViews when chunks containing poster Item Frames load.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onEntitiesLoad(@NotNull EntitiesLoadEvent event) {
        List<ItemFrame> posterFrames = new ArrayList<>();
        for (Entity entity : event.getEntities()) {
            if (entity.getType() == EntityType.ITEM_FRAME || entity.getType() == EntityType.GLOW_ITEM_FRAME) {
                ItemFrame frame = (ItemFrame) entity;
                if (isPosterItem(frame.getItem())) {
                    posterFrames.add(frame);
                }
            }
        }
        if (posterFrames.isEmpty()) {
            return;
        }
        World world = event.getWorld();
        int chunkX = event.getChunk().getX();
        int chunkZ = event.getChunk().getZ();
        Bukkit.getRegionScheduler().run(plugin, world, chunkX, chunkZ, task -> {
            if (!world.isChunkLoaded(chunkX, chunkZ)) {
                return;
            }
            for (ItemFrame frame : posterFrames) {
                if (!frame.isValid() || frame.isDead()) {
                    continue;
                }
                ItemStack item = frame.getItem();
                if (!isPosterItem(item) || !(item.getItemMeta() instanceof MapMeta meta)) {
                    continue;
                }
                if (meta.getPersistentDataContainer().has(topRankKey, PersistentDataType.INTEGER)) {
                    Integer rank = meta.getPersistentDataContainer().get(topRankKey, PersistentDataType.INTEGER);
                    if (rank != null) {
                        MapView view = getOrCreateTopMapView(world, rank);
                        MapView current = meta.getMapView();
                        if (current == null || !current.equals(view)) {
                            meta.setMapView(view);
                            item.setItemMeta(meta);
                            frame.setItem(item);
                        }
                    }
                } else if (meta.getPersistentDataContainer().has(targetKey, PersistentDataType.STRING)) {
                    String uuidStr = meta.getPersistentDataContainer().get(targetKey, PersistentDataType.STRING);
                    if (uuidStr != null) {
                        try {
                            UUID targetUuid = UUID.fromString(uuidStr);
                            BountyEntry b = bountyManager.getBounty(targetUuid);
                            String name = b != null ? b.getTargetName() : "Unknown";
                            MapView view = getOrCreatePlayerMapView(world, targetUuid, name);
                            MapView current = meta.getMapView();
                            if (current == null || !current.equals(view)) {
                                meta.setMapView(view);
                                item.setItemMeta(meta);
                                frame.setItem(item);
                            }
                        } catch (IllegalArgumentException ignored) {
                        }
                    }
                }
            }
        });
    }
}
