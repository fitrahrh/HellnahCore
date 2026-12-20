package com.harukiyu.hellnahcore.portal;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.message.MessageStatus;
import com.harukiyu.hellnahcore.rtp.RtpDimension;
import com.harukiyu.hellnahcore.util.TextUtil;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/*
 * Manages Custom Portals (selection wand, chunk-indexed lookup, portals.yml persistence,
 * fixed destination teleport, Solo RTP integration, and player/console command execution).
 */
public final class PortalManager {

    private static final long MAX_FILL_VOLUME = 5000L;

    private final HellnahCore plugin;
    private final File portalsFile;
    private final NamespacedKey wandKey;

    private final Map<String, CustomPortal> portalsByLowerName = new LinkedHashMap<>();
    private final Map<String, Map<Long, List<CustomPortal>>> chunkIndex = new ConcurrentHashMap<>();

    private final Map<UUID, Location> pos1ByPlayer = new ConcurrentHashMap<>();
    private final Map<UUID, Location> pos2ByPlayer = new ConcurrentHashMap<>();

    private final Map<UUID, String> currentlyInsidePortal = new ConcurrentHashMap<>();
    private final Map<UUID, Map<String, Long>> cooldownsByPlayer = new ConcurrentHashMap<>();

    /*
     * Initializes PortalManager and loads portals.yml from the plugin data folder.
     */
    public PortalManager(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
        this.portalsFile = new File(plugin.getDataFolder(), "portals.yml");
        this.wandKey = new NamespacedKey(plugin, "portal_wand");
        load();
    }

    /*
     * Creates a Portal Selection Wand item authenticated via PDC.
     */
    public @NotNull ItemStack createSelectionWand() {
        ItemStack wand = new ItemStack(Material.BLAZE_ROD);
        ItemMeta meta = wand.getItemMeta();
        if (meta != null) {
            meta.displayName(TextUtil.parse("<gold><bold>Portal Selection Wand</bold></gold>"));
            meta.lore(List.of(
                    TextUtil.parse("<gray>Left-Click block:</gray> <yellow>Set Position 1</yellow>"),
                    TextUtil.parse("<gray>Right-Click block:</gray> <yellow>Set Position 2</yellow>"),
                    TextUtil.parse("<gray>Then run:</gray> <white>/portal create <name> [trigger]</white>")
            ));
            meta.getPersistentDataContainer().set(wandKey, PersistentDataType.BYTE, (byte) 1);
            wand.setItemMeta(meta);
        }
        return wand;
    }

    /*
     * Returns whether an ItemStack is a Portal Selection Wand.
     */
    public boolean isSelectionWand(@Nullable ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        return meta != null && meta.getPersistentDataContainer().has(wandKey, PersistentDataType.BYTE);
    }

    public void setPos1(@NotNull UUID uuid, @NotNull Location loc) {
        pos1ByPlayer.put(uuid, loc.getBlock().getLocation());
    }

    public void setPos2(@NotNull UUID uuid, @NotNull Location loc) {
        pos2ByPlayer.put(uuid, loc.getBlock().getLocation());
    }

    /*
     * Builds a PortalCuboid from the player's Pos1 and Pos2 selection, or null if incomplete.
     */
    public @Nullable PortalCuboid getSelectionCuboid(@NotNull UUID uuid) {
        Location p1 = pos1ByPlayer.get(uuid);
        Location p2 = pos2ByPlayer.get(uuid);
        if (p1 == null || p2 == null || p1.getWorld() == null || p2.getWorld() == null) {
            return null;
        }
        if (!p1.getWorld().equals(p2.getWorld())) {
            return null;
        }
        return PortalCuboid.fromLocations(p1, p2);
    }

    public void clearSelection(@NotNull UUID uuid) {
        pos1ByPlayer.remove(uuid);
        pos2ByPlayer.remove(uuid);
    }

    public synchronized @NotNull Collection<CustomPortal> getAllPortals() {
        return Collections.unmodifiableCollection(new ArrayList<>(portalsByLowerName.values()));
    }

    public synchronized @Nullable CustomPortal getPortal(@NotNull String name) {
        return portalsByLowerName.get(name.trim().toLowerCase(Locale.ROOT));
    }

    /*
     * Registers a new CustomPortal and persists portals.yml.
     */
    public synchronized boolean registerPortal(@NotNull CustomPortal portal) {
        String key = portal.getName().trim().toLowerCase(Locale.ROOT);
        if (portalsByLowerName.containsKey(key)) {
            return false;
        }
        portalsByLowerName.put(key, portal);
        rebuildChunkIndex();
        save();
        return true;
    }

    /*
     * Removes a CustomPortal by name and persists portals.yml.
     */
    public synchronized boolean removePortal(@NotNull String name) {
        String key = name.trim().toLowerCase(Locale.ROOT);
        if (portalsByLowerName.remove(key) == null) {
            return false;
        }
        rebuildChunkIndex();
        save();
        return true;
    }

    /*
     * Fills the portal cuboid with its trigger block material (up to MAX_FILL_VOLUME blocks).
     */
    public int fillPortal(@NotNull CustomPortal portal) {
        Material mat = portal.getTrigger().placementMaterial();
        if (mat == null) {
            return -1;
        }
        PortalCuboid r = portal.getRegion();
        if (r.volume() > MAX_FILL_VOLUME) {
            return -2;
        }
        World world = Bukkit.getWorld(r.worldName());
        if (world == null) {
            return -3;
        }
        int changed = 0;
        for (int x = r.minX(); x <= r.maxX(); x++) {
            for (int y = r.minY(); y <= r.maxY(); y++) {
                for (int z = r.minZ(); z <= r.maxZ(); z++) {
                    Block b = world.getBlockAt(x, y, z);
                    if (b.getType() != mat) {
                        b.setType(mat, false);
                        changed++;
                    }
                }
            }
        }
        return changed;
    }

    /*
     * Evaluates a player's block movement against chunk-indexed portals and executes actions on entry.
     */
    public void handleMove(@NotNull Player player, @NotNull Location to) {
        CustomPortal matched = findMatchingPortal(to);
        UUID uuid = player.getUniqueId();
        if (matched == null) {
            currentlyInsidePortal.remove(uuid);
            return;
        }
        String key = matched.getName().toLowerCase(Locale.ROOT);
        if (key.equals(currentlyInsidePortal.get(uuid))) {
            return;
        }
        currentlyInsidePortal.put(uuid, key);

        if (!matched.getRequiredPermission().isEmpty()
                && !player.hasPermission(matched.getRequiredPermission())
                && !plugin.getPermissionService().isAdminOrAbove(player)) {
            plugin.getMessageService().sendKey(player, "general.no_permission");
            return;
        }

        long now = System.currentTimeMillis();
        Map<String, Long> cdMap = cooldownsByPlayer.computeIfAbsent(uuid, k -> new ConcurrentHashMap<>());
        long until = cdMap.getOrDefault(key, 0L);
        if (now < until && !plugin.getPermissionService().isAdminOrAbove(player)) {
            return;
        }
        if (matched.getCooldownSeconds() > 0) {
            cdMap.put(key, now + matched.getCooldownSeconds() * 1000L);
        }

        executePortalActions(player, matched);
    }

    /*
     * Executes teleport, RTP, and player/console commands configured on a CustomPortal.
     */
    private void executePortalActions(@NotNull Player player, @NotNull CustomPortal portal) {
        switch (portal.getActionType()) {
            case TELEPORT -> {
                Location dest = portal.getDestination();
                if (dest != null) {
                    player.teleportAsync(dest).thenAccept(ok -> {
                        if (Boolean.TRUE.equals(ok)) {
                            player.getScheduler().run(plugin, t ->
                                    player.playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 1.15f), null);
                        }
                    });
                }
            }
            case RTP_SOLO -> {
                RtpDimension dim = resolveRtpDimension(portal.getRtpDimension());
                plugin.getRtpManager().startRtp(player, dim);
            }
            case COMMAND_ONLY, NONE -> {
            }
        }

        for (String pCmd : portal.getPlayerCommands()) {
            String resolved = pCmd.replace("{player}", player.getName());
            player.performCommand(resolved);
        }
        for (String cCmd : portal.getConsoleCommands()) {
            String resolved = cCmd.replace("{player}", player.getName());
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), resolved);
        }
    }

    /*
     * Checks whether a location lies inside any enabled CustomPortal cuboid.
     */
    public boolean isInsideAnyCustomPortal(@NotNull Location loc) {
        return !getPortalsAt(loc).isEmpty();
    }

    /*
     * Checks whether a location lies inside a fluid-triggered CustomPortal of the given fluid type.
     */
    public boolean isInsideFluidPortal(@NotNull Location loc, @NotNull PortalTrigger fluid) {
        for (CustomPortal p : getPortalsAt(loc)) {
            if (p.isEnabled() && p.getTrigger() == fluid) {
                return true;
            }
        }
        return false;
    }

    /*
     * Checks whether a fluid block belongs to any CustomPortal and must not flow outside.
     */
    public boolean isProtectedFluidBlock(@NotNull Block block) {
        for (CustomPortal p : getPortalsAt(block.getLocation())) {
            if (p.getTrigger().isFluid()) {
                return true;
            }
        }
        return false;
    }

    /*
     * Cleans up per-player transient selection and re-entry state on quit.
     */
    public void cleanupPlayer(@NotNull UUID uuid) {
        currentlyInsidePortal.remove(uuid);
        pos1ByPlayer.remove(uuid);
        pos2ByPlayer.remove(uuid);
    }

    /*
     * Reloads all Custom Portals from portals.yml and rebuilds the spatial chunk index.
     */
    public synchronized void load() {
        portalsByLowerName.clear();
        if (!portalsFile.exists()) {
            rebuildChunkIndex();
            return;
        }
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(portalsFile);
        ConfigurationSection sec = cfg.getConfigurationSection("portals");
        if (sec == null) {
            rebuildChunkIndex();
            return;
        }
        for (String name : sec.getKeys(false)) {
            ConfigurationSection pSec = sec.getConfigurationSection(name);
            if (pSec == null) {
                continue;
            }
            String world = pSec.getString("region.world", "world");
            PortalCuboid cuboid = new PortalCuboid(
                    world,
                    pSec.getInt("region.minX"),
                    pSec.getInt("region.minY"),
                    pSec.getInt("region.minZ"),
                    pSec.getInt("region.maxX"),
                    pSec.getInt("region.maxY"),
                    pSec.getInt("region.maxZ")
            );
            PortalTrigger trigger = PortalTrigger.fromInput(pSec.getString("trigger", "ANY")).orElse(PortalTrigger.ANY);
            CustomPortal portal = new CustomPortal(name, cuboid, trigger);
            portal.setEnabled(pSec.getBoolean("enabled", true));
            portal.setCooldownSeconds(pSec.getInt("cooldown-seconds", 3));
            portal.setRequiredPermission(pSec.getString("permission", ""));

            try {
                portal.setActionType(CustomPortal.ActionType.valueOf(
                        Objects.requireNonNullElse(pSec.getString("action-type"), "NONE").trim().toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException ignored) {
                portal.setActionType(CustomPortal.ActionType.NONE);
            }
            if (pSec.isConfigurationSection("destination")) {
                portal.setRawDestination(
                        pSec.getString("destination.world"),
                        pSec.getDouble("destination.x"),
                        pSec.getDouble("destination.y"),
                        pSec.getDouble("destination.z"),
                        (float) pSec.getDouble("destination.yaw"),
                        (float) pSec.getDouble("destination.pitch")
                );
            }
            portal.setRtpDimension(pSec.getString("rtp-dimension"));
            for (String cmd : pSec.getStringList("player-commands")) {
                portal.addPlayerCommand(cmd);
            }
            for (String cmd : pSec.getStringList("console-commands")) {
                portal.addConsoleCommand(cmd);
            }
            portalsByLowerName.put(name.toLowerCase(Locale.ROOT), portal);
        }
        rebuildChunkIndex();
    }

    /*
     * Persists all registered Custom Portals cleanly to portals.yml.
     */
    public synchronized void save() {
        YamlConfiguration cfg = new YamlConfiguration();
        for (CustomPortal p : portalsByLowerName.values()) {
            String base = "portals." + p.getName();
            PortalCuboid r = p.getRegion();
            cfg.set(base + ".enabled", p.isEnabled());
            cfg.set(base + ".trigger", p.getTrigger().name());
            cfg.set(base + ".cooldown-seconds", p.getCooldownSeconds());
            cfg.set(base + ".permission", p.getRequiredPermission());
            cfg.set(base + ".action-type", p.getActionType().name());
            cfg.set(base + ".region.world", r.worldName());
            cfg.set(base + ".region.minX", r.minX());
            cfg.set(base + ".region.minY", r.minY());
            cfg.set(base + ".region.minZ", r.minZ());
            cfg.set(base + ".region.maxX", r.maxX());
            cfg.set(base + ".region.maxY", r.maxY());
            cfg.set(base + ".region.maxZ", r.maxZ());
            if (p.getDestWorld() != null) {
                cfg.set(base + ".destination.world", p.getDestWorld());
                cfg.set(base + ".destination.x", p.getDestX());
                cfg.set(base + ".destination.y", p.getDestY());
                cfg.set(base + ".destination.z", p.getDestZ());
                cfg.set(base + ".destination.yaw", p.getDestYaw());
                cfg.set(base + ".destination.pitch", p.getDestPitch());
            }
            if (p.getRtpDimension() != null) {
                cfg.set(base + ".rtp-dimension", p.getRtpDimension());
            }
            cfg.set(base + ".player-commands", new ArrayList<>(p.getPlayerCommands()));
            cfg.set(base + ".console-commands", new ArrayList<>(p.getConsoleCommands()));
        }
        try {
            cfg.save(portalsFile);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.WARNING, "Failed saving portals.yml: {0}", ex.getMessage());
        }
    }

    /*
     * Rebuilds the per-world chunk lookup index for fast O(1) portal queries on PlayerMoveEvent.
     */
    private void rebuildChunkIndex() {
        chunkIndex.clear();
        for (CustomPortal p : portalsByLowerName.values()) {
            String wKey = p.getRegion().worldName().toLowerCase(Locale.ROOT);
            Map<Long, List<CustomPortal>> byChunk = chunkIndex.computeIfAbsent(wKey, k -> new ConcurrentHashMap<>());
            for (Long ck : p.getRegion().getChunkKeys()) {
                byChunk.computeIfAbsent(ck, k -> new ArrayList<>()).add(p);
            }
        }
    }

    /*
     * Returns all CustomPortals whose cuboid contains the given Location.
     */
    private @NotNull List<CustomPortal> getPortalsAt(@NotNull Location loc) {
        if (loc.getWorld() == null) {
            return List.of();
        }
        Map<Long, List<CustomPortal>> byChunk = chunkIndex.get(loc.getWorld().getName().toLowerCase(Locale.ROOT));
        if (byChunk == null) {
            return List.of();
        }
        long ck = PortalCuboid.packChunkKey(loc.getBlockX() >> 4, loc.getBlockZ() >> 4);
        List<CustomPortal> candidates = byChunk.get(ck);
        if (candidates == null || candidates.isEmpty()) {
            return List.of();
        }
        List<CustomPortal> matched = new ArrayList<>();
        for (CustomPortal p : candidates) {
            if (p.getRegion().contains(loc)) {
                matched.add(p);
            }
        }
        return matched;
    }

    /*
     * Finds the first enabled CustomPortal matching both cuboid and block trigger at the player's location.
     */
    private @Nullable CustomPortal findMatchingPortal(@NotNull Location loc) {
        List<CustomPortal> candidates = getPortalsAt(loc);
        if (candidates.isEmpty()) {
            return null;
        }
        Block feet = loc.getBlock();
        for (CustomPortal p : candidates) {
            if (p.isEnabled() && p.getTrigger().matches(feet)) {
                return p;
            }
        }
        return null;
    }

    /*
     * Maps a portal RTP dimension string to RtpDimension, defaulting to OVERWORLD.
     */
    private static @NotNull RtpDimension resolveRtpDimension(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return RtpDimension.OVERWORLD;
        }
        String low = raw.trim().toLowerCase(Locale.ROOT);
        if (low.contains("nether")) {
            return RtpDimension.NETHER;
        }
        if (low.contains("end")) {
            return RtpDimension.THE_END;
        }
        return RtpDimension.OVERWORLD;
    }

    /*
     * Sends a formatted admin status message via MessageService.
     */
    public void sendAdminStatus(@NotNull org.bukkit.command.CommandSender sender,
                                @NotNull MessageStatus status,
                                @NotNull String msg) {
        plugin.getMessageService().sendStatus(sender, status, msg);
    }
}
