package com.harukiyu.hellnahcore.chat;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.database.PlayerData;
import com.harukiyu.hellnahcore.guild.Guild;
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

/*
 * Hardcoded async public chat formatter powered directly by the 24-rank RankGroup
 * MiniMessage hierarchy, Guild tag (before Level), Player Level badge, PlaceholderAPI,
 * interactive Java hover/click actions, and Bedrock Mojangles safety.
 */
public final class ChatFormatManager implements Listener {

    private final HellnahCore plugin;

    /*
     * Constructs the hardcoded public chat formatter listener.
     */
    public ChatFormatManager(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    /*
     * Formats public player chat asynchronously with Guild -> Level -> Rank -> Name order.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onAsyncChat(@NotNull AsyncChatEvent event) {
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

        event.setCancelled(true);
        plugin.getAfkManager().recordActivity(sender);

        RankGroup actualRank = plugin.getPermissionService().resolveHighestGroup(sender);
        RankGroup displayRank = plugin.getPermissionService().resolveDisplayGroup(
                sender, plugin.getPlayerDataManager().get(sender.getUniqueId()));
        Guild senderGuild = plugin.getGuildManager().getPlayerGuild(sender.getUniqueId());
        String guildTag = senderGuild != null ? senderGuild.formatStyledPrefix(false) : "";
        String levelPrefix = plugin.getLevelManager().isEnabled()
                ? plugin.getLevelManager().formatPrefix(plugin.getLevelManager().getLevel(sender.getUniqueId()))
                : "";

        boolean allowColor = actualRank.getTier() >= RankGroup.HELPER.getTier();
        String msgColorOpen = actualRank.isStaff() ? "<#FFFFF0>" : "<gray>";
        String msgColorClose = actualRank.isStaff() ? "</#FFFFF0>" : "</gray>";

        String restHeader = levelPrefix
                + displayRank.getPrefix() + " "
                + displayRank.getNameColorTag() + TextUtil.escape(sender.getName()) + displayRank.getNameColorCloseTag()
                + " <gray>▷</gray> ";
        Component guildComp = guildTag.isEmpty()
                ? Component.empty()
                : TextUtil.parse(PlaceholderAPIHook.setPlaceholders(sender, guildTag));
        String resolvedRestHeader = PlaceholderAPIHook.setPlaceholders(sender, restHeader);
        Component rawHeaderComp = TextUtil.parse(resolvedRestHeader);

        com.harukiyu.hellnahcore.economy.CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
        String moneyStr = primary.format(plugin.getEconomyManager().getBalance(sender.getUniqueId(), primary.id()));
        String guildHover = senderGuild != null
                ? "<#FFD166>[" + TextUtil.escape(senderGuild.getTag()) + "] " + TextUtil.escape(senderGuild.getName()) + "</#FFD166>"
                : "<gray>None</gray>";
        int ping = Math.max(0, sender.getPing());
        String pingColor = ping <= 80 ? "<#00E676>" : (ping <= 160 ? "<#FFD166>" : "<#FF5555>");
        String pingClose = "</" + pingColor.substring(1);
        String afkSuffix = plugin.getAfkManager().isAfk(sender.getUniqueId()) ? " <gray>[AFK]</gray>" : "";

        String hoverRaw = "<bold><#ff2a2a>" + TextUtil.escape(sender.getName()) + "</#ff2a2a></bold>" + afkSuffix + "\n"
                + "<gray>Rank: " + displayRank.getPrefix() + "</gray>\n"
                + "<gray>Guild: " + guildHover + "</gray>\n"
                + "<gray>Level: <#FFFFF0>Lv. " + plugin.getLevelManager().getLevel(sender.getUniqueId()) + "✩</#FFFFF0></gray>\n"
                + "<gray>Money: <#00E676>" + TextUtil.escape(moneyStr) + "</#00E676></gray>\n"
                + "<gray>Ping: " + pingColor + ping + "ms" + pingClose
                + " <dark_gray>|</dark_gray> Kills: <#FFFFF0>%statistic_player_kills%</#FFFFF0>"
                + " <dark_gray>|</dark_gray> Deaths: <#FFFFF0>%statistic_deaths%</#FFFFF0></gray>\n"
                + "<yellow>Click to send a private message</yellow>";
        Component javaHover = TextUtil.toSmallCapsComponent(
                TextUtil.parse(PlaceholderAPIHook.setPlaceholders(sender, hoverRaw)));

        Component javaHeader = guildComp.append(TextUtil.toSmallCapsComponent(rawHeaderComp))
                .hoverEvent(HoverEvent.showText(javaHover))
                .clickEvent(ClickEvent.suggestCommand("/msg " + sender.getName() + " "));
        Component bedrockHeader = BedrockColorUtil.sanitizeChatComponentForBedrock(guildComp.append(rawHeaderComp));

        InteractiveChatManager.ProcessedMessage processed = plugin.getInteractiveChatManager()
                .processMessage(sender, actualRank, plain, allowColor, msgColorOpen, msgColorClose);

        Bukkit.getConsoleSender().sendMessage(
                TextUtil.fromSmallCapsComponent(guildComp.append(rawHeaderComp)).append(processed.renderConsole()));

        for (Player viewer : Bukkit.getOnlinePlayers()) {
            PlayerData viewerData = plugin.getPlayerDataManager().get(viewer.getUniqueId());
            if (viewerData != null && !viewerData.isPublicChatEnabled()
                    && !viewer.getUniqueId().equals(sender.getUniqueId())) {
                continue;
            }
            boolean bedrock = BedrockFormHook.isBedrockPlayer(viewer);
            Component body = processed.renderForViewer(viewer, bedrock);
            viewer.sendMessage((bedrock ? bedrockHeader : javaHeader).append(body));
            if (processed.isMentioned(viewer.getUniqueId())) {
                plugin.getInteractiveChatManager().notifyMentioned(viewer, sender.getName());
            }
        }
    }
}
