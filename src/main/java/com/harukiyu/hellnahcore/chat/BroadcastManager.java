package com.harukiyu.hellnahcore.chat;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.hook.BedrockColorUtil;
import com.harukiyu.hellnahcore.hook.BedrockFormHook;
import com.harukiyu.hellnahcore.hook.PlaceholderAPIHook;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.util.TextUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.time.Duration;

/*
 * Handles /broadcast (/bc) chat announcements and /broadcasttitle (/bctitle) screen titles.
 */
public final class BroadcastManager {

    private final HellnahCore plugin;

    /*
     * Creates the broadcast dispatcher bound to HellnahCore.
     */
    public BroadcastManager(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    /*
     * Broadcasts a Hellnah-prefixed formatted chat announcement to all players and console.
     */
    public void broadcastChat(@NotNull String rawMessage) {
        String converted = TextUtil.convertLegacyToMiniMessage(rawMessage);
        String line = MessageService.PREFIX + "<#FFB703><bold>[ANNOUNCEMENT]</bold></#FFB703> <#FFFFF0>" + converted + "</#FFFFF0>";
        boolean sound = plugin.getConfig().getBoolean("broadcast.chat-sound-enabled", true);

        for (Player player : Bukkit.getOnlinePlayers()) {
            plugin.getMessageService().sendRaw(player, line);
            if (sound) {
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 0.5f, 1.2f);
            }
        }
        plugin.getMessageService().sendRaw(Bukkit.getConsoleSender(), line);
    }

    /*
     * Broadcasts a screen Title and optional Subtitle (split by '|') strictly without chat prefixes or vertical bars.
     */
    public void broadcastTitle(@NotNull String rawInput) {
        String titleRaw;
        String subtitleRaw;
        int sep = rawInput.indexOf('|');
        if (sep >= 0) {
            titleRaw = rawInput.substring(0, sep).trim();
            subtitleRaw = rawInput.substring(sep + 1).trim();
        } else {
            titleRaw = rawInput.trim();
            subtitleRaw = "";
        }

        titleRaw = TextUtil.convertLegacyToMiniMessage(titleRaw).replace("│", "");
        subtitleRaw = TextUtil.convertLegacyToMiniMessage(subtitleRaw).replace("│", "");

        long fadeInMs = Math.max(0L, plugin.getConfig().getLong("broadcast.title-fade-in-ticks", 5L)) * 50L;
        long stayMs = Math.max(10L, plugin.getConfig().getLong("broadcast.title-stay-ticks", 40L)) * 50L;
        long fadeOutMs = Math.max(0L, plugin.getConfig().getLong("broadcast.title-fade-out-ticks", 10L)) * 50L;
        Title.Times times = Title.Times.times(
                Duration.ofMillis(fadeInMs),
                Duration.ofMillis(stayMs),
                Duration.ofMillis(fadeOutMs)
        );

        for (Player player : Bukkit.getOnlinePlayers()) {
            Component tComp = TextUtil.parse(PlaceholderAPIHook.setPlaceholders(player, titleRaw));
            Component sComp = TextUtil.parse(PlaceholderAPIHook.setPlaceholders(player, subtitleRaw));
            if (BedrockFormHook.isBedrockPlayer(player)) {
                tComp = BedrockColorUtil.sanitizeChatComponentForBedrock(tComp);
                sComp = BedrockColorUtil.sanitizeChatComponentForBedrock(sComp);
            }
            player.showTitle(Title.title(tComp, sComp, times));
        }
    }
}
