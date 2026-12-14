package com.harukiyu.hellnahcore.leaderboard;

import com.harukiyu.hellnahcore.HellnahCore;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.Collection;
import java.util.List;
import java.util.Locale;

/*
 * Brigadier command handler for /leaderboard (/lb, /top, /baltop).
 */
public final class LeaderboardCommand implements BasicCommand {

    private final HellnahCore plugin;
    private final LeaderboardManager.Category defaultCategory;

    /*
     * Creates a leaderboard command defaulting to the provided category.
     */
    public LeaderboardCommand(@NotNull HellnahCore plugin, @NotNull LeaderboardManager.Category defaultCategory) {
        this.plugin = plugin;
        this.defaultCategory = defaultCategory;
    }

    @Override
    public void execute(@NotNull CommandSourceStack stack, @NotNull String[] args) {
        if (!(stack.getSender() instanceof Player player)) {
            plugin.getMessageService().sendKey(stack.getSender(), "general.only_players");
            return;
        }
        LeaderboardManager.Category cat = args.length >= 1
                ? LeaderboardManager.Category.parse(args[0])
                : defaultCategory;
        plugin.getLeaderboardManager().openDialog(player, cat);
    }

    @Override
    public @NotNull Collection<String> suggest(@NotNull CommandSourceStack stack, @NotNull String[] args) {
        if (args.length <= 1) {
            String pfx = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
            return List.of("money", "kills", "deaths").stream().filter(s -> s.startsWith(pfx)).toList();
        }
        return List.of();
    }
}
