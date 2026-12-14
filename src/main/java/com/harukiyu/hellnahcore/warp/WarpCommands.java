package com.harukiyu.hellnahcore.warp;

import com.harukiyu.hellnahcore.HellnahCore;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.Collection;
import java.util.List;
import java.util.Locale;

/*
 * Brigadier command handler for /warp (/warps).
 */
public final class WarpCommands implements BasicCommand {

    private final HellnahCore plugin;

    /*
     * Creates the /warp command handler bound to HellnahCore.
     */
    public WarpCommands(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public void execute(@NotNull CommandSourceStack stack, @NotNull String[] args) {
        if (!(stack.getSender() instanceof Player player)) {
            plugin.getMessageService().sendKey(stack.getSender(), "general.only_players");
            return;
        }
        if (args.length == 0) {
            plugin.getWarpDialogMenu().open(player);
            return;
        }
        plugin.getWarpManager().teleportToWarp(player, args[0]);
    }

    @Override
    public @NotNull Collection<String> suggest(@NotNull CommandSourceStack stack, @NotNull String[] args) {
        if (args.length > 1) {
            return List.of();
        }
        String pfx = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        return plugin.getWarpManager().getWarps().stream()
                .map(ServerWarp::id)
                .filter(id -> id.startsWith(pfx))
                .toList();
    }
}
