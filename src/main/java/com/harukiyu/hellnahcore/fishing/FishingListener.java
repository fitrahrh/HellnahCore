package com.harukiyu.hellnahcore.fishing;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.message.MessageStatus;
import com.harukiyu.hellnahcore.util.TextUtil;
import org.bukkit.Bukkit;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;

/*
 * Intercepts vanilla fishing catches in allowed worlds to replace them with Custom Fish,
 * trigger rarity cosmetics/broadcasts, and record Spawn Tournament scores.
 */
public final class FishingListener implements Listener {

    private final HellnahCore plugin;
    private final FishingManager manager;

    /*
     * Constructs the FishingListener bound to HellnahCore and FishingManager.
     */
    public FishingListener(@NotNull HellnahCore plugin, @NotNull FishingManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    /*
     * Replaces caught fish entities with Custom Fish items inside configured worlds.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerFish(@NotNull PlayerFishEvent event) {
        if (!manager.isEnabled() || event.getState() != PlayerFishEvent.State.CAUGHT_FISH) {
            return;
        }
        Player player = event.getPlayer();
        if (!manager.isWorldAllowed(player.getWorld())) {
            return;
        }
        if (!(event.getCaught() instanceof Item caughtItem)) {
            return;
        }

        FishingManager.RolledCatch rolled = manager.rollCatch(player);
        caughtItem.setItemStack(rolled.item());
        FishData.CaughtFish fish = rolled.fish();
        FishRarity rarity = fish.rarity();

        manager.recordTournamentCatch(player, fish);

        boolean id = plugin.getLanguageManager().getEffectiveLanguage(player).code().toLowerCase(Locale.ROOT).startsWith("id");
        String fishLabel = rarity.getColorTag() + TextUtil.escape(fish.name()) + rarity.getColorCloseTag();
        String bar = id
                ? "<gray>Menangkap</gray> " + fishLabel + " <gray>(<#FFFFF0>" + FishData.formatWeight(fish.weightKg()) + "</#FFFFF0>)</gray>"
                : "<gray>Caught</gray> " + fishLabel + " <gray>(<#FFFFF0>" + FishData.formatWeight(fish.weightKg()) + "</#FFFFF0>)</gray>";
        player.sendActionBar(TextUtil.parse(bar));

        if (rarity.getOrder() >= FishRarity.RARE.getOrder()) {
            player.getWorld().spawnParticle(Particle.SPLASH, player.getLocation().add(0, 1.0, 0), 20, 0.4, 0.4, 0.4, 0.1);
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.25f);
        }
        if (rolled.broadcast()) {
            for (Player online : Bukkit.getOnlinePlayers()) {
                boolean oId = plugin.getLanguageManager().getEffectiveLanguage(online).code().toLowerCase(Locale.ROOT).startsWith("id");
                String msg = oId
                        ? MessageService.hl(MessageStatus.SUCCESS, player.getName()) + " menangkap ikan "
                                + fishLabel + " (" + FishData.formatWeight(fish.weightKg()) + ")!"
                        : MessageService.hl(MessageStatus.SUCCESS, player.getName()) + " caught a "
                                + fishLabel + " (" + FishData.formatWeight(fish.weightKg()) + ")!";
                plugin.getMessageService().sendStatus(online, MessageStatus.SUCCESS, msg);
            }
        }
    }

    /*
     * Displays the active tournament BossBar to joining players.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(@NotNull PlayerJoinEvent event) {
        manager.handlePlayerJoin(event.getPlayer());
    }
}
