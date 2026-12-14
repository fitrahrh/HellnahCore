package com.harukiyu.hellnahcore.session;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.database.PlayerData;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.message.MessageStatus;
import com.harukiyu.hellnahcore.util.TextUtil;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jetbrains.annotations.NotNull;

/*
 * Records last-seen timestamps and coordinates on disconnect and serves /seen lookups.
 */
public final class SeenManager implements Listener {

    private final HellnahCore plugin;

    /*
     * Constructs the seen manager bound to HellnahCore.
     */
    public SeenManager(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    /*
     * Snapshots a disconnecting player's last timestamp and world coordinates.
     */
    @EventHandler
    public void onQuit(@NotNull PlayerQuitEvent event) {
        Player player = event.getPlayer();
        PlayerData data = plugin.getPlayerDataManager().get(player.getUniqueId());
        if (data == null) {
            return;
        }
        Location loc = player.getLocation();
        data.setLastSeen(System.currentTimeMillis());
        data.setLastLocation(loc.getWorld() != null ? loc.getWorld().getName() : null, loc.getX(), loc.getY(), loc.getZ());
        plugin.getPlayerDataManager().saveAsync(data);
    }

    /*
     * Displays online or offline last-seen status for the requested player name.
     */
    public void sendSeen(@NotNull CommandSender sender, @NotNull String targetName) {
        Player online = Bukkit.getPlayerExact(targetName);
        if (online != null && online.isOnline() && plugin.getVanishManager().canSee(sender, online)) {
            Location loc = online.getLocation();
            String coords = (loc.getWorld() != null ? loc.getWorld().getName() : "world")
                    + " (" + loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ() + ")";
            plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                    "Player " + MessageService.hl(MessageStatus.INFO, online.getName())
                            + " is currently " + MessageService.hl(MessageStatus.INFO, "ONLINE")
                            + " at " + MessageService.hl(MessageStatus.INFO, coords) + ".");
            return;
        }

        OfflinePlayer offline = Bukkit.getOfflinePlayerIfCached(targetName);
        if (offline == null || offline.getLastSeen() <= 0L) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR,
                    "No session record found for " + MessageService.hl(MessageStatus.ERROR, targetName) + ".");
            return;
        }
        long elapsedSec = Math.max(0L, (System.currentTimeMillis() - offline.getLastSeen()) / 1000L);
        String name = offline.getName() != null ? offline.getName() : targetName;
        plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                "Player " + MessageService.hl(MessageStatus.INFO, name)
                        + " was last seen " + MessageService.hl(MessageStatus.INFO, TextUtil.formatDuration(elapsedSec) + " ago") + ".");
    }
}
