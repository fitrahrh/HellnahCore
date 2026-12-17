package com.harukiyu.hellnahcore.ranked;

import com.harukiyu.hellnahcore.HellnahCore;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.Collection;
import java.util.List;
import java.util.Locale;

/*
 * Handles /ranked [join|leave|spectate|top] for PvP Ranked and Guild Ranked matches.
 */
public final class RankedCommand implements BasicCommand {

    private final HellnahCore plugin;

    /*
     * Creates the /ranked player command handler bound to HellnahCore.
     */
    public RankedCommand(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public void execute(@NotNull CommandSourceStack source, @NotNull String[] args) {
        if (!(source.getSender() instanceof Player player)) {
            plugin.getMessageService().sendKey(source.getSender(), "general.only_players");
            return;
        }
        if (!plugin.getRankedManager().isEnabled()) {
            plugin.getMessageService().sendKey(player, "general.feature_locked");
            return;
        }
        if (args.length == 0) {
            plugin.getRankedDialogMenu().openMain(player);
            return;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "join" -> plugin.getRankedManager().joinSession(player);
            case "leave", "quit" -> plugin.getRankedManager().leaveSession(player, false);
            case "spectate", "spec" -> plugin.getRankedManager().spectateSession(player);
            case "top", "leaderboard" -> {
                RankedMode mode = args.length >= 2 && args[1].equalsIgnoreCase("guild")
                        ? RankedMode.GUILD : RankedMode.PVP;
                plugin.getRankedDialogMenu().openLeaderboard(player, mode);
            }
            default -> plugin.getRankedDialogMenu().openMain(player);
        }
    }

    @Override
    public @NotNull Collection<String> suggest(@NotNull CommandSourceStack source, @NotNull String[] args) {
        if (args.length <= 1) {
            String pfx = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
            return List.of("join", "leave", "spectate", "top").stream().filter(s -> s.startsWith(pfx)).toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("top")) {
            String pfx = args[1].toLowerCase(Locale.ROOT);
            return List.of("pvp", "guild").stream().filter(s -> s.startsWith(pfx)).toList();
        }
        return List.of();
    }
}
