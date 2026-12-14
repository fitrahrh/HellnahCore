package com.harukiyu.hellnahcore.chat;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.message.MessageStatus;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.bukkit.command.CommandSender;
import org.jetbrains.annotations.NotNull;

/*
 * Brigadier command handlers for /broadcast (/bc) and /broadcasttitle (/bctitle).
 */
public final class BroadcastCommands {

    /*
     * Prevents instantiation of container class.
     */
    private BroadcastCommands() {
    }

    /*
     * Handler for /broadcast (/bc) supporting both in-game admins and console.
     */
    public static final class BroadcastCmd implements BasicCommand {

        private final HellnahCore plugin;

        /*
         * Creates the /broadcast command handler.
         */
        public BroadcastCmd(@NotNull HellnahCore plugin) {
            this.plugin = plugin;
        }

        @Override
        public void execute(@NotNull CommandSourceStack stack, @NotNull String[] args) {
            CommandSender sender = stack.getSender();
            if (!plugin.getPermissionService().isAdminOrAbove(sender)) {
                plugin.getMessageService().sendKey(sender, "general.no_permission");
                return;
            }
            if (args.length == 0) {
                plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                        "Usage: " + MessageService.hl(MessageStatus.INFO, "/broadcast <message>"));
                return;
            }
            plugin.getBroadcastManager().broadcastChat(String.join(" ", args));
        }
    }

    /*
     * Handler for /broadcasttitle (/bctitle) supporting both in-game admins and console.
     */
    public static final class BroadcastTitleCmd implements BasicCommand {

        private final HellnahCore plugin;

        /*
         * Creates the /broadcasttitle command handler.
         */
        public BroadcastTitleCmd(@NotNull HellnahCore plugin) {
            this.plugin = plugin;
        }

        @Override
        public void execute(@NotNull CommandSourceStack stack, @NotNull String[] args) {
            CommandSender sender = stack.getSender();
            if (!plugin.getPermissionService().isAdminOrAbove(sender)) {
                plugin.getMessageService().sendKey(sender, "general.no_permission");
                return;
            }
            if (args.length == 0) {
                plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                        "Usage: " + MessageService.hl(MessageStatus.INFO, "/broadcasttitle <title> | <subtitle>"));
                return;
            }
            plugin.getBroadcastManager().broadcastTitle(String.join(" ", args));
            plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                    "Title broadcast delivered to all online players.");
        }
    }
}
