package com.harukiyu.hellnahcore.chat;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.config.ChatConfig;
import com.harukiyu.hellnahcore.hook.BedrockColorUtil;
import com.harukiyu.hellnahcore.hook.BedrockFormHook;
import com.harukiyu.hellnahcore.hook.PlaceholderAPIHook;
import com.harukiyu.hellnahcore.permission.RankGroup;
import com.harukiyu.hellnahcore.util.TextUtil;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/*
 * Async public chat formatter driven exclusively by chat.yml,
 * LuckPerms group.<name>, Vault Chat, PlaceholderAPI, and Bedrock Mojangles safety.
 */
public final class ChatFormatManager implements Listener {

    private final HellnahCore plugin;

    /*
     * Constructs the public chat formatter listener.
     */
    public ChatFormatManager(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    /*
     * Formats public player chat asynchronously and delivers per-viewer Java/Bedrock components.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onAsyncChat(AsyncChatEvent event) {
        Player sender = event.getPlayer();
        String plain = TextUtil.plain(event.message());
        if (plain.isBlank()) {
            return;
        }

        if (plugin.getPrivateMessageManager().isStaffChatToggled(sender.getUniqueId())) {
            event.setCancelled(true);
            plugin.getPrivateMessageManager().sendStaffChat(sender, plain);
            return;
        }

        ChatConfig cfg = plugin.getConfigManager().getChatConfig();
        if (!cfg.isEnabled()) {
            return;
        }

        event.setCancelled(true);
        plugin.getAfkManager().recordActivity(sender);

        String groupName = plugin.getPermissionService().resolveGroupName(sender);
        String prefix = cfg.getGroupPrefix(groupName);
        if (prefix.isEmpty()) {
            prefix = TextUtil.convertLegacyToMiniMessage(plugin.getVaultHook().getPlayerPrefix(sender));
        }
        String suffix = cfg.getGroupSuffix(groupName);
        if (suffix.isEmpty()) {
            suffix = TextUtil.convertLegacyToMiniMessage(plugin.getVaultHook().getPlayerSuffix(sender));
        }

        RankGroup minColor = RankGroup.fromName(cfg.getColorChatMinGroup());
        boolean allowColor = minColor != null && plugin.getPermissionService().hasAtLeast(sender, minColor);
        String formattedMsg = allowColor ? TextUtil.convertLegacyToMiniMessage(plain) : TextUtil.escape(plain);

        String template = cfg.getGroupFormat(groupName)
                .replace("{prefix}", prefix)
                .replace("{suffix}", suffix)
                .replace("{player}", TextUtil.escape(sender.getName()))
                .replace("{displayname}", TextUtil.escape(TextUtil.plain(sender.displayName())))
                .replace("{world}", sender.getWorld().getName());

        String resolvedHeader = PlaceholderAPIHook.setPlaceholders(sender, template);
        String finalLine = resolvedHeader.replace("{message}", formattedMsg);
        Component baseComp = TextUtil.parse(finalLine);

        Component javaComp = baseComp;
        if (cfg.isHoverEnabled()) {
            List<String> hoverLines = cfg.getHoverLines();
            if (!hoverLines.isEmpty()) {
                String joined = String.join("\n", hoverLines)
                        .replace("{player}", TextUtil.escape(sender.getName()));
                joined = PlaceholderAPIHook.setPlaceholders(sender, joined);
                javaComp = javaComp.hoverEvent(HoverEvent.showText(TextUtil.parse(joined)));
            }
            String suggest = cfg.getClickSuggestCommand().replace("{player}", sender.getName());
            if (!suggest.isBlank()) {
                javaComp = javaComp.clickEvent(ClickEvent.suggestCommand(suggest));
            }
        }

        Bukkit.getConsoleSender().sendMessage(baseComp);
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            if (BedrockFormHook.isBedrockPlayer(viewer)) {
                viewer.sendMessage(BedrockColorUtil.sanitizeChatComponentForBedrock(baseComp));
            } else {
                viewer.sendMessage(javaComp);
            }
        }
    }
}
