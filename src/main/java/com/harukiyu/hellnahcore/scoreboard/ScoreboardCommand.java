package com.harukiyu.hellnahcore.scoreboard;

import com.harukiyu.hellnahcore.HellnahCore;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/*
 * Brigadier command handler for /scoreboard (/sb) personal toggle.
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
        plugin.getScoreboardManager().toggle(player);
    }
}
