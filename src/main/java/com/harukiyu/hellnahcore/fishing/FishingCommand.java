package com.harukiyu.hellnahcore.fishing;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.message.MessageStatus;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/*
 * Player /fish command opening the Fishing Hub, Fish Market (/fish shop), or Tournament Leaderboard (/fish top).
 */
public final class FishingCommand implements BasicCommand {

    private final HellnahCore plugin;
    private final FishingManager manager;
    private final FishingDialogMenu dialogMenu;

    /*
     * Constructs the /fish player command handler.
     */
    public FishingCommand(@NotNull HellnahCore plugin,
                          @NotNull FishingManager manager,
                          @NotNull FishingDialogMenu dialogMenu) {
        this.plugin = plugin;
        this.manager = manager;
        this.dialogMenu = dialogMenu;
    }

    @Override
    public void execute(@NotNull CommandSourceStack source, @NotNull String[] args) {
        CommandSender sender = Objects.requireNonNull(source.getSender());
        if (!(sender instanceof Player player)) {
            plugin.getMessageService().sendKey(Objects.requireNonNull(sender), "general.only_players");
            return;
        }
        if (!manager.isEnabled()) {
            plugin.getMessageService().sendStatus(player, MessageStatus.WARNING, "Custom Fishing is currently disabled.");
            return;
        }
        if (args.length == 0) {
            dialogMenu.openMain(player);
            return;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "shop", "sell", "market" -> dialogMenu.openShop(player);
            case "top", "leaderboard", "lb" -> dialogMenu.openLeaderboard(player, null);
            default -> dialogMenu.openMain(player);
        }
    }

    @Override
    public @NotNull Collection<String> suggest(@NotNull CommandSourceStack source, @NotNull String[] args) {
        if (args.length <= 1) {
            String pfx = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
            return List.of("shop", "top").stream().filter(s -> s.startsWith(pfx)).toList();
        }
        return List.of();
    }
}
