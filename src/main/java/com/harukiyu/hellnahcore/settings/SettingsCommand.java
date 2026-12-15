package com.harukiyu.hellnahcore.settings;

import com.harukiyu.hellnahcore.HellnahCore;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/*
 * Handles /settings (alias /setting), opening the dual-platform player preferences hub.
 */
public final class SettingsCommand implements BasicCommand {

    private final HellnahCore plugin;

    /*
     * Creates the /settings command handler bound to HellnahCore.
     */
    public SettingsCommand(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public void execute(@NotNull CommandSourceStack source, @NotNull String[] args) {
        if (!(source.getSender() instanceof Player player)) {
            plugin.getMessageService().sendKey(source.getSender(), "general.only_players");
            return;
        }
        plugin.getSettingsDialogMenu().openMain(player);
    }
}
