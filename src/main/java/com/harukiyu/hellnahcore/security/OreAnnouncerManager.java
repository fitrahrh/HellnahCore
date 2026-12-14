package com.harukiyu.hellnahcore.security;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.message.MessageStatus;
import com.harukiyu.hellnahcore.permission.RankGroup;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/*
 * Anti-Xray ore vein monitor for Overworld and Nether worlds.
 * Ignores player-placed blocks, computes connected vein clusters,
 * tracks session mining counts, and alerts online staff (Helper+).
 */
public final class OreAnnouncerManager implements Listener {

    private final HellnahCore plugin;
    private final Set<Material> trackedOres = EnumSet.noneOf(Material.class);
    private final Set<String> playerPlacedKeys = ConcurrentHashMap.newKeySet();
    private final Set<String> announcedBlocks = ConcurrentHashMap.newKeySet();
    private final Set<UUID> mutedStaff = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Map<Material, Integer>> sessionCounts = new ConcurrentHashMap<>();

    /*
     * Initializes tracked ore types from config.yml.
     */
    public OreAnnouncerManager(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
        reload();
    }

    /*
     * Reloads tracked ore materials from config.yml.
     */
    public void reload() {
        trackedOres.clear();
        for (String name : plugin.getConfig().getStringList("anti-xray.tracked-ores")) {
            Material mat = Material.matchMaterial(name.trim().toUpperCase(Locale.ROOT));
            if (mat != null) {
                trackedOres.add(mat);
            }
        }
    }

    /*
     * Records player-placed tracked ore blocks so breaking them does not trigger false alerts.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockPlace(@NotNull BlockPlaceEvent event) {
        if (!plugin.getConfig().getBoolean("anti-xray.enabled", true)) {
            return;
        }
        Block block = event.getBlock();
        if (trackedOres.contains(block.getType())) {
            playerPlacedKeys.add(blockKey(block));
        }
    }

    /*
     * Scans natural ore veins broken in Survival mode and alerts online staff when thresholds are met.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(@NotNull BlockBreakEvent event) {
        if (!plugin.getConfig().getBoolean("anti-xray.enabled", true)) {
            return;
        }
        Player player = event.getPlayer();
        if (player.getGameMode() != GameMode.SURVIVAL) {
            return;
        }
        Block origin = event.getBlock();
        Material type = origin.getType();
        if (!trackedOres.contains(type)) {
            return;
        }
        String key = blockKey(origin);
        if (playerPlacedKeys.remove(key)) {
            return;
        }
        sessionCounts.computeIfAbsent(player.getUniqueId(), k -> new ConcurrentHashMap<>())
                .merge(type, 1, Integer::sum);

        if (announcedBlocks.contains(key)) {
            return;
        }
        Set<Block> vein = scanVein(origin, type, 24);
        int minSize = origin.getWorld().getEnvironment() == World.Environment.NETHER
                ? plugin.getConfig().getInt("anti-xray.min-vein-size-nether", 1)
                : plugin.getConfig().getInt("anti-xray.min-vein-size-overworld", 4);

        for (Block b : vein) {
            announcedBlocks.add(blockKey(b));
        }
        if (vein.size() < minSize) {
            return;
        }
        String oreName = type.name().toLowerCase(Locale.ROOT).replace('_', ' ');
        String body = "[OreAlert] " + MessageService.hl(MessageStatus.WARNING, player.getName())
                + " found " + MessageService.hl(MessageStatus.WARNING, vein.size() + "x " + oreName)
                + " at " + MessageService.hl(MessageStatus.WARNING,
                origin.getWorld().getName() + " " + origin.getX() + "," + origin.getY() + "," + origin.getZ()) + ".";
        for (Player staff : Bukkit.getOnlinePlayers()) {
            if (!mutedStaff.contains(staff.getUniqueId())
                    && plugin.getPermissionService().hasAtLeast(staff, RankGroup.HELPER)) {
                plugin.getMessageService().sendStatus(staff, MessageStatus.WARNING, body);
            }
        }
    }

    /*
     * Performs a bounded BFS scan to count connected matching natural ore blocks.
     */
    private @NotNull Set<Block> scanVein(@NotNull Block start, @NotNull Material type, int limit) {
        Set<Block> visited = new HashSet<>();
        Queue<Block> queue = new ArrayDeque<>();
        visited.add(start);
        queue.add(start);

        while (!queue.isEmpty() && visited.size() < limit) {
            Block cur = queue.poll();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0) {
                            continue;
                        }
                        Block neighbor = cur.getRelative(dx, dy, dz);
                        if (neighbor.getType() == type
                                && !visited.contains(neighbor)
                                && !playerPlacedKeys.contains(blockKey(neighbor))) {
                            visited.add(neighbor);
                            queue.add(neighbor);
                            if (visited.size() >= limit) {
                                return visited;
                            }
                        }
                    }
                }
            }
        }
        return visited;
    }

    /*
     * Creates the /oretoggle staff command handler.
     */
    public @NotNull BasicCommand oreToggleCommand() {
        return (source, args) -> {
            if (!(source.getSender() instanceof Player player)) {
                plugin.getMessageService().sendKey(source.getSender(), "general.only_players");
                return;
            }
            if (!plugin.getPermissionService().hasAtLeast(player, RankGroup.HELPER)) {
                plugin.getMessageService().sendKey(player, "general.no_permission");
                return;
            }
            boolean enabled;
            if (mutedStaff.contains(player.getUniqueId())) {
                mutedStaff.remove(player.getUniqueId());
                enabled = true;
            } else {
                mutedStaff.add(player.getUniqueId());
                enabled = false;
            }
            plugin.getMessageService().sendStatus(player, MessageStatus.CONFIRM,
                    "Anti-Xray Ore Alerts: " + MessageService.hl(MessageStatus.CONFIRM, enabled ? "ON" : "OFF") + ".");
        };
    }

    /*
     * Creates the /orecheck <player> staff command handler.
     */
    public @NotNull BasicCommand oreCheckCommand() {
        return new BasicCommand() {
            @Override
            public void execute(@NotNull CommandSourceStack source, @NotNull String[] args) {
                if (!plugin.getPermissionService().hasAtLeast(source.getSender(), RankGroup.HELPER)) {
                    plugin.getMessageService().sendKey(source.getSender(), "general.no_permission");
                    return;
                }
                if (args.length < 1) {
                    plugin.getMessageService().sendStatus(source.getSender(), MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/orecheck <player>"));
                    return;
                }
                Player target = Bukkit.getPlayerExact(args[0]);
                if (target == null) {
                    plugin.getMessageService().sendStatus(source.getSender(), MessageStatus.ERROR,
                            "Player " + MessageService.hl(MessageStatus.ERROR, args[0]) + " is offline.");
                    return;
                }
                Map<Material, Integer> counts = sessionCounts.get(target.getUniqueId());
                if (counts == null || counts.isEmpty()) {
                    plugin.getMessageService().sendStatus(source.getSender(), MessageStatus.INFO,
                            "Player " + MessageService.hl(MessageStatus.INFO, target.getName()) + " has mined 0 tracked ores this session.");
                    return;
                }
                StringBuilder sb = new StringBuilder("Session Ore Stats for " + MessageService.hl(MessageStatus.INFO, target.getName()) + ":");
                for (Map.Entry<Material, Integer> entry : counts.entrySet()) {
                    sb.append("<newline>- ")
                            .append(MessageService.hl(MessageStatus.INFO, entry.getKey().name()))
                            .append(": ")
                            .append(MessageService.hl(MessageStatus.INFO, String.valueOf(entry.getValue())));
                }
                plugin.getMessageService().sendStatus(source.getSender(), MessageStatus.INFO, sb.toString());
            }

            @Override
            public @NotNull Collection<String> suggest(@NotNull CommandSourceStack source, @NotNull String[] args) {
                if (args.length <= 1) {
                    String prefix = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
                    return Bukkit.getOnlinePlayers().stream().map(Player::getName)
                            .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(prefix)).toList();
                }
                return List.of();
            }
        };
    }

    /*
     * Produces a compact unique coordinate key for block tracking.
     */
    private @NotNull String blockKey(@NotNull Block block) {
        return block.getWorld().getName() + ":" + block.getX() + ":" + block.getY() + ":" + block.getZ();
    }
}
