package com.harukiyu.hellnahcore.combat;

import com.harukiyu.hellnahcore.HellnahCore;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/*
 * Handles the /pvp toggle command.
 */
public final class CombatCommands implements BasicCommand {

    private final HellnahCore plugin;

    /*
     * Constructs the /pvp command handler.
     */
    public CombatCommands(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    /*
     * Toggles the executing player's personal PvP status.
     */
    @Override
    public void execute(@NotNull CommandSourceStack source, @NotNull String[] args) {
        if (!(source.getSender() instanceof Player player)) {
            plugin.getMessageService().sendKey(source.getSender(), "general.only_players");
            return;
        }
        plugin.getCombatTagManager().togglePvp(player);
    }
}
