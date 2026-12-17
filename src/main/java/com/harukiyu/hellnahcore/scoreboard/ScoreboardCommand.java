package com.harukiyu.hellnahcore.scoreboard;

import com.harukiyu.hellnahcore.HellnahCore;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.Collection;
import java.util.List;
import java.util.Locale;

/*
 * Brigadier command handler for /scoreboard (/sb) opening the per-column customization
 * Dialog/Form or directly toggling visibility via /sb toggle.
 */
public final class ScoreboardCommand implements BasicCommand {

    private final HellnahCore plugin;

    /*
     * Creates the /scoreboard command handler bound to HellnahCore.
     */
    public ScoreboardCommand(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public void execute(@NotNull CommandSourceStack stack, @NotNull String[] args) {
        if (!(stack.getSender() instanceof Player player)) {
            plugin.getMessageService().sendKey(stack.getSender(), "general.only_players");
            return;
        }
        if (args.length >= 1 && args[0].equalsIgnoreCase("toggle")) {
            plugin.getScoreboardManager().toggle(player);
            return;
        }
        plugin.getScoreboardDialogMenu().open(player, null);
    }

    @Override
    public @NotNull Collection<String> suggest(@NotNull CommandSourceStack stack, @NotNull String[] args) {
        if (args.length <= 1) {
            String pfx = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
            return List.of("toggle").stream().filter(s -> s.startsWith(pfx)).toList();
        }
        return List.of();
    }
}
