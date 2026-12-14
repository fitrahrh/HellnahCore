package com.harukiyu.hellnahcore.session;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.message.MessageStatus;
import com.harukiyu.hellnahcore.permission.RankGroup;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.Collection;
import java.util.List;
import java.util.Locale;

/*
 * Handles /vanish (/v) and /seen <player> session utility commands.
 */
public final class SessionCommands {

    private final HellnahCore plugin;

    /*
     * Constructs session command handlers bound to HellnahCore.
     */
    public SessionCommands(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    /*
     * Creates the /vanish and /v staff command handler.
     */
    public @NotNull BasicCommand vanishCommand() {
        return (source, args) -> {
            if (!(source.getSender() instanceof Player player)) {
                plugin.getMessageService().sendKey(source.getSender(), "general.only_players");
                return;
            }
            if (!plugin.getPermissionService().hasAtLeast(player, RankGroup.HELPER)) {
                plugin.getMessageService().sendKey(player, "general.no_permission");
                return;
            }
            plugin.getVanishManager().toggleVanish(player);
        };
    }

    /*
     * Creates the /seen <player> command handler.
     */
    public @NotNull BasicCommand seenCommand() {
        return new BasicCommand() {
            @Override
            public void execute(@NotNull CommandSourceStack source, @NotNull String[] args) {
                if (args.length < 1) {
                    plugin.getMessageService().sendStatus(source.getSender(), MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/seen <player>"));
                    return;
                }
                plugin.getSeenManager().sendSeen(source.getSender(), args[0]);
            }

            @Override
            public @NotNull Collection<String> suggest(@NotNull CommandSourceStack source, @NotNull String[] args) {
                if (args.length <= 1) {
                    String prefix = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
                    return Bukkit.getOnlinePlayers().stream()
                            .filter(p -> plugin.getVanishManager().canSee(source.getSender(), p))
                            .map(Player::getName)
                            .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(prefix))
                            .toList();
                }
                return List.of();
            }
        };
    }
}
