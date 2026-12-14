package com.harukiyu.hellnahcore.survival;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.message.MessageStatus;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/*
 * Smart Survival ClearLag manager sweeping unprotected ground items on a schedule
 * with 60s/10s warnings while protecting high-value, named, enchanted, and shulker items.
 */
public final class ClearLagManager {

    private final HellnahCore plugin;
    private final Set<Material> protectedMaterials = EnumSet.noneOf(Material.class);
    private ScheduledTask tickerTask;
    private long secondsRemaining;

    /*
     * Initializes ClearLag configuration and starts its 1-second GlobalRegionScheduler timer.
     */
    public ClearLagManager(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
        reload();
        startTicker();
    }

    /*
     * Reloads ClearLag intervals and protected material whitelist from config.yml.
     */
    public void reload() {
        protectedMaterials.clear();
        for (String name : plugin.getConfig().getStringList("clearlag.protected-materials")) {
            Material mat = Material.matchMaterial(name.trim().toUpperCase(Locale.ROOT));
            if (mat != null) {
                protectedMaterials.add(mat);
            }
        }
        this.secondsRemaining = Math.max(30L, plugin.getConfig().getLong("clearlag.interval-seconds", 300L));
    }

    /*
     * Returns seconds remaining until the next scheduled ground-item sweep.
     */
    public long getSecondsRemaining() {
        return secondsRemaining;
    }

    /*
     * Starts the 1-second global scheduler countdown for ClearLag sweeps.
     */
    private void startTicker() {
        tickerTask = Bukkit.getGlobalRegionScheduler().runAtFixedRate(plugin, task -> {
            if (!plugin.getConfig().getBoolean("clearlag.enabled", true)) {
                return;
            }
            secondsRemaining--;
            if (secondsRemaining == 60L || secondsRemaining == 10L) {
                broadcastWarning(secondsRemaining);
            } else if (secondsRemaining <= 0L) {
                int removed = sweepNow();
                broadcastCleared(removed);
                secondsRemaining = Math.max(30L, plugin.getConfig().getLong("clearlag.interval-seconds", 300L));
            }
        }, 20L, 20L);
    }

    /*
     * Immediately sweeps all non-protected ground item entities across loaded worlds.
     */
    public int sweepNow() {
        boolean protectNamed = plugin.getConfig().getBoolean("clearlag.protect-named-items", true);
        boolean protectEnchanted = plugin.getConfig().getBoolean("clearlag.protect-enchanted-items", true);
        int removed = 0;

        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : world.getEntitiesByClass(Item.class)) {
                if (!(entity instanceof Item drop)) {
                    continue;
                }
                ItemStack stack = drop.getItemStack();
                if (isProtected(stack, protectNamed, protectEnchanted)) {
                    continue;
                }
                drop.remove();
                removed++;
            }
        }
        return removed;
    }

    /*
     * Evaluates whether a dropped ItemStack must be spared from ClearLag removal.
     */
    private boolean isProtected(@NotNull ItemStack stack, boolean protectNamed, boolean protectEnchanted) {
        Material mat = stack.getType();
        if (protectedMaterials.contains(mat) || mat.name().endsWith("SHULKER_BOX")) {
            return true;
        }
        if (!stack.hasItemMeta()) {
            return false;
        }
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return false;
        }
        if (protectNamed && meta.hasDisplayName()) {
            return true;
        }
        return protectEnchanted && meta.hasEnchants();
    }

    /*
     * Broadcasts a ClearLag countdown warning to all online players.
     */
    private void broadcastWarning(long seconds) {
        String body = "Dropped ground items will be cleared in "
                + MessageService.hl(MessageStatus.WARNING, seconds + " seconds") + "!";
        for (Player player : Bukkit.getOnlinePlayers()) {
            plugin.getMessageService().sendStatus(player, MessageStatus.WARNING, body);
        }
    }

    /*
     * Broadcasts the total count of removed ground items after a sweep.
     */
    public void broadcastCleared(int count) {
        String body = "Cleared " + MessageService.hl(MessageStatus.SUCCESS, count + " ground items")
                + " to maintain server performance.";
        for (Player player : Bukkit.getOnlinePlayers()) {
            plugin.getMessageService().sendStatus(player, MessageStatus.SUCCESS, body);
        }
    }

    /*
     * Stops the ClearLag ticker cleanly on shutdown.
     */
    public void shutdown() {
        if (tickerTask != null) {
            tickerTask.cancel();
            tickerTask = null;
        }
    }
}
