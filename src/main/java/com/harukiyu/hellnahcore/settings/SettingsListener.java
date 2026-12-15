package com.harukiyu.hellnahcore.settings;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.database.PlayerData;
import com.harukiyu.hellnahcore.util.TextUtil;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.jetbrains.annotations.NotNull;

/*
 * Enforces personal Gameplay preferences configured via /settings,
 * specifically Anti-Drop (Q key protection) and Anti-Pickup filtering.
 */
public final class SettingsListener implements Listener {

    private final HellnahCore plugin;

    /*
     * Creates the gameplay settings listener bound to HellnahCore.
     */
    public SettingsListener(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    /*
     * Cancels accidental item drops when the player has Anti-Drop enabled.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerDrop(@NotNull PlayerDropItemEvent event) {
        Player player = event.getPlayer();
        PlayerData data = plugin.getPlayerDataManager().get(player.getUniqueId());
        if (data != null && data.isAntiDrop()) {
            event.setCancelled(true);
            String msg = plugin.getLanguageManager().getRaw("dialog.settings_antidrop_blocked", player);
            player.sendActionBar(TextUtil.parse(msg));
        }
    }

    /*
     * Cancels ground item pickups when the player has Anti-Pickup enabled.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityPickup(@NotNull EntityPickupItemEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        PlayerData data = plugin.getPlayerDataManager().get(player.getUniqueId());
        if (data != null && data.isAntiPickup()) {
            event.setCancelled(true);
        }
    }
}
