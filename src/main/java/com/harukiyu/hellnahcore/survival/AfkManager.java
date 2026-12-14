package com.harukiyu.hellnahcore.survival;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.message.MessageStatus;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/*
 * Manages player /afk status with optional custom reason and automatic
 * un-AFK detection upon movement, chat, or command execution.
 */
public final class AfkManager implements Listener {

    private final HellnahCore plugin;
    private final Map<UUID, String> afkReasons = new ConcurrentHashMap<>();

    /*
     * Constructs the AFK manager bound to HellnahCore.
     */
    public AfkManager(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    /*
     * Returns whether a player UUID is currently marked AFK.
     */
    public boolean isAfk(@NotNull UUID uuid) {
        return afkReasons.containsKey(uuid);
    }

    /*
     * Toggles a player's AFK state and broadcasts the status change.
     */
    public void toggleAfk(@NotNull Player player, @Nullable String reason) {
        if (!plugin.getConfig().getBoolean("afk.enabled", true)) {
            return;
        }
        if (afkReasons.containsKey(player.getUniqueId())) {
            setAfk(player, false, null);
        } else {
            setAfk(player, true, reason);
        }
    }

    /*
     * Explicitly updates a player's AFK status and updates their tablist/nametag badge.
     */
    public void setAfk(@NotNull Player player, boolean afk, @Nullable String reason) {
        if (afk) {
            String cleanReason = reason != null ? reason.trim() : "";
            afkReasons.put(player.getUniqueId(), cleanReason);
            if (!plugin.getVanishManager().isVanished(player.getUniqueId())) {
                String suffix = cleanReason.isEmpty()
                        ? "."
                        : " (" + MessageService.hl(MessageStatus.INFO, cleanReason) + ").";
                String msg = "Player " + MessageService.hl(MessageStatus.INFO, player.getName()) + " is now AFK" + suffix;
                for (Player online : Bukkit.getOnlinePlayers()) {
                    plugin.getMessageService().sendStatus(online, MessageStatus.INFO, msg);
                }
            }
        } else {
            if (afkReasons.remove(player.getUniqueId()) != null
                    && !plugin.getVanishManager().isVanished(player.getUniqueId())) {
                String msg = "Player " + MessageService.hl(MessageStatus.INFO, player.getName()) + " is no longer AFK.";
                for (Player online : Bukkit.getOnlinePlayers()) {
                    plugin.getMessageService().sendStatus(online, MessageStatus.INFO, msg);
                }
            }
        }
        plugin.getTabNametagManager().updatePlayer(player);
    }

    /*
     * Clears AFK state when the player interacts via chat or other monitored activities.
     */
    public void recordActivity(@NotNull Player player) {
        if (afkReasons.containsKey(player.getUniqueId())
                && plugin.getConfig().getBoolean("afk.auto-unafk-on-chat", true)) {
            setAfk(player, false, null);
        }
    }

    /*
     * Automatically clears AFK when the player walks to another block.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(@NotNull PlayerMoveEvent event) {
        if (!plugin.getConfig().getBoolean("afk.auto-unafk-on-move", true)) {
            return;
        }
        Player player = event.getPlayer();
        if (!afkReasons.containsKey(player.getUniqueId())) {
            return;
        }
        if (event.getFrom().getBlockX() != event.getTo().getBlockX()
                || event.getFrom().getBlockY() != event.getTo().getBlockY()
                || event.getFrom().getBlockZ() != event.getTo().getBlockZ()) {
            setAfk(player, false, null);
        }
    }

    /*
     * Automatically clears AFK when the player runs a non-/afk command.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCommand(@NotNull PlayerCommandPreprocessEvent event) {
        if (!plugin.getConfig().getBoolean("afk.auto-unafk-on-command", true)) {
            return;
        }
        Player player = event.getPlayer();
        if (!afkReasons.containsKey(player.getUniqueId())) {
            return;
        }
        String lower = event.getMessage().trim().toLowerCase();
        if (!lower.startsWith("/afk")) {
            setAfk(player, false, null);
        }
    }

    /*
     * Removes AFK tracking cleanly on disconnect.
     */
    @EventHandler
    public void onQuit(@NotNull PlayerQuitEvent event) {
        afkReasons.remove(event.getPlayer().getUniqueId());
    }
}
