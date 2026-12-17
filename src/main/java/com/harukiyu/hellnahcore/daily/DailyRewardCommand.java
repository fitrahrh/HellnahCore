package com.harukiyu.hellnahcore.daily;

import com.harukiyu.hellnahcore.HellnahCore;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/*
 * Brigadier command handler for /daily (aliases: /absen, /dailyreward, /reward).
 * Opens the Monthly Daily Reward calendar dialog for Java or Bedrock players.
 */
public final class DailyRewardCommand implements BasicCommand {

    private final HellnahCore plugin;

    /*
     * Constructs the /daily command handler bound to HellnahCore.
     */
    public DailyRewardCommand(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    /*
     * Executes /daily for online players and opens the monthly attendance menu.
     */
    @Override
    public void execute(@NotNull CommandSourceStack source, @NotNull String[] args) {
        CommandSender sender = source.getSender();
        if (!(sender instanceof Player player)) {
            plugin.getMessageService().sendKey(sender, "general.player_only");
            return;
        }
        if (!plugin.getDailyRewardManager().isEnabled()) {
            plugin.getMessageService().sendKey(player, "daily.disabled");
            return;
        }
        plugin.getDailyRewardDialogMenu().openMain(player);
    }
}
