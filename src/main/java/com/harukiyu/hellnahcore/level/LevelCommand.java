package com.harukiyu.hellnahcore.level;

import com.harukiyu.hellnahcore.HellnahCore;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/*
 * Handles /level (alias /lv), opening the dual-platform Player Level overview dialog.
 */
public final class LevelCommand implements BasicCommand {

    private final HellnahCore plugin;

    /*
     * Creates the /level command handler bound to HellnahCore.
     */
    public LevelCommand(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public void execute(@NotNull CommandSourceStack source, @NotNull String[] args) {
        if (!(source.getSender() instanceof Player player)) {
            plugin.getMessageService().sendKey(source.getSender(), "general.only_players");
            return;
        }
        if (!plugin.getLevelManager().isEnabled()) {
            plugin.getMessageService().sendKey(player, "general.feature_locked");
            return;
        }
        if (args.length >= 1 && args[0].equalsIgnoreCase("top")) {
            plugin.getLevelDialogMenu().openTop(player);
            return;
        }
        plugin.getLevelDialogMenu().openMain(player);
    }
}
