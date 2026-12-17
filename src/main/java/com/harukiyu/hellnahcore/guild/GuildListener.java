package com.harukiyu.hellnahcore.guild;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.database.PlayerData;
import com.harukiyu.hellnahcore.util.TextUtil;
import io.papermc.paper.event.player.AsyncChatEvent;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerExpChangeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jetbrains.annotations.NotNull;

/*
 * Event listener integrating Guild Chat routing, guildmate/ally PvP protection,
 * PvP kill/death tracking, Tier 10+ passive XP bonuses, and join MOTD notifications.
 */
public final class GuildListener implements Listener {

    private final HellnahCore plugin;
    private final GuildManager guildManager;

    /*
     * Constructs the guild event listener bound to HellnahCore.
     */
    public GuildListener(@NotNull HellnahCore plugin, @NotNull GuildManager guildManager) {
        this.plugin = plugin;
        this.guildManager = guildManager;
    }

    /*
     * Routes public chat messages into Guild Chat when the player has /gc toggled ON.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAsyncChat(@NotNull AsyncChatEvent event) {
        Player player = event.getPlayer();
        if (!guildManager.isGuildChatToggled(player.getUniqueId())) {
            return;
        }
        Guild guild = guildManager.getPlayerGuild(player.getUniqueId());
        if (guild == null) {
            guildManager.clearGuildChatToggle(player.getUniqueId());
            return;
        }
        event.setCancelled(true);
        guildManager.sendGuildChat(player, TextUtil.plain(event.message()));
    }

    /*
     * Prevents accidental friendly-fire against guildmates or allied guild members.
     */
    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onEntityDamage(@NotNull EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) {
            return;
        }
        Player damager = null;
        if (event.getDamager() instanceof Player p) {
            damager = p;
        } else if (event.getDamager() instanceof Projectile proj && proj.getShooter() instanceof Player p) {
            damager = p;
        }
        if (damager == null || damager.getUniqueId().equals(victim.getUniqueId())) {
            return;
        }
        Guild victimGuild = guildManager.getPlayerGuild(victim.getUniqueId());
        Guild damagerGuild = guildManager.getPlayerGuild(damager.getUniqueId());
        if (victimGuild == null || damagerGuild == null) {
            return;
        }
        PlayerData damagerSettings = plugin.getPlayerDataManager().getData(damager);
        if (victimGuild.getId().equals(damagerGuild.getId())) {
            if (!victimGuild.isFriendlyFire() || damagerSettings.isPvpProtectGuild()) {
                event.setCancelled(true);
                damager.sendActionBar(TextUtil.parse(plugin.getLanguageManager().getRaw("guild.friendly_fire_blocked", damager)));
            }
        } else if (victimGuild.isAlly(damagerGuild.getId()) && damagerSettings.isPvpProtectGuild()) {
            event.setCancelled(true);
            damager.sendActionBar(TextUtil.parse(plugin.getLanguageManager().getRaw("guild.ally_fire_blocked", damager)));
        }
    }

    /*
     * Tracks PvP kills and deaths for guild leaderboards and KDR statistics.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerDeath(@NotNull PlayerDeathEvent event) {
        Player victim = event.getEntity();
        guildManager.recordPvpKill(victim.getKiller(), victim);
    }

    /*
     * Grants passive vanilla EXP gain bonuses to members of Tier 10+ guilds.
     */
    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onExpChange(@NotNull PlayerExpChangeEvent event) {
        if (event.getAmount() <= 0) {
            return;
        }
        Guild guild = guildManager.getPlayerGuild(event.getPlayer().getUniqueId());
        if (guild == null) {
            return;
        }
        int bonusPct = guild.getExpBonusPercent();
        if (bonusPct > 0) {
            int bonus = (int) Math.floor(event.getAmount() * (bonusPct / 100.0));
            if (bonus > 0) {
                event.setAmount(event.getAmount() + bonus);
            }
        }
    }

    /*
     * Notifies guild members of their guild MOTD on login.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(@NotNull PlayerJoinEvent event) {
        guildManager.handlePlayerJoin(event.getPlayer());
    }

    /*
     * Clears guild chat toggle state cleanly on disconnect.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(@NotNull PlayerQuitEvent event) {
        guildManager.clearGuildChatToggle(event.getPlayer().getUniqueId());
    }
}
