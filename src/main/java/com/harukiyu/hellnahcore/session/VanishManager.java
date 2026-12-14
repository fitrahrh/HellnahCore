package com.harukiyu.hellnahcore.session;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.message.MessageStatus;
import com.harukiyu.hellnahcore.permission.RankGroup;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jetbrains.annotations.NotNull;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/*
 * Manages staff vanish visibility across online players, join hooks, and messaging/tab checks.
 */
public final class VanishManager implements Listener {

    private final HellnahCore plugin;
    private final Set<UUID> vanished = ConcurrentHashMap.newKeySet();

    /*
     * Constructs the vanish manager bound to HellnahCore.
     */
    public VanishManager(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    /*
     * Returns whether a player UUID is currently vanished.
     */
    public boolean isVanished(@NotNull UUID uuid) {
        return vanished.contains(uuid);
    }

    /*
     * Returns whether a sender can see a target player (staff helper+ can see vanished staff).
     */
    public boolean canSee(@NotNull CommandSender viewer, @NotNull Player target) {
        if (!vanished.contains(target.getUniqueId())) {
            return true;
        }
        if (viewer instanceof Player vp && vp.getUniqueId().equals(target.getUniqueId())) {
            return true;
        }
        return plugin.getPermissionService().hasAtLeast(viewer, RankGroup.HELPER);
    }

    /*
     * Toggles vanish visibility for a staff player and notifies them.
     */
    public void toggleVanish(@NotNull Player player) {
        boolean nowVanished;
        if (vanished.contains(player.getUniqueId())) {
            vanished.remove(player.getUniqueId());
            nowVanished = false;
            for (Player other : Bukkit.getOnlinePlayers()) {
                other.showPlayer(plugin, player);
            }
        } else {
            vanished.add(player.getUniqueId());
            nowVanished = true;
            for (Player other : Bukkit.getOnlinePlayers()) {
                if (!other.getUniqueId().equals(player.getUniqueId())
                        && !plugin.getPermissionService().hasAtLeast(other, RankGroup.HELPER)) {
                    other.hidePlayer(plugin, player);
                }
            }
        }
        plugin.getMessageService().sendStatus(player, MessageStatus.CONFIRM,
                "Vanish mode: " + MessageService.hl(MessageStatus.CONFIRM, nowVanished ? "ENABLED" : "DISABLED") + ".");
    }

    /*
     * Hides currently vanished staff members from newly joining non-staff players.
     */
    @EventHandler
    public void onJoin(@NotNull PlayerJoinEvent event) {
        Player joiner = event.getPlayer();
        if (plugin.getPermissionService().hasAtLeast(joiner, RankGroup.HELPER)) {
            return;
        }
        for (UUID vanishedId : vanished) {
            Player staff = Bukkit.getPlayer(vanishedId);
            if (staff != null && staff.isOnline()) {
                joiner.hidePlayer(plugin, staff);
            }
        }
    }

    /*
     * Cleans up vanish tracking when a player disconnects.
     */
    @EventHandler
    public void onQuit(@NotNull PlayerQuitEvent event) {
        vanished.remove(event.getPlayer().getUniqueId());
    }
}
