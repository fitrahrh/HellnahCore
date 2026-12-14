package com.harukiyu.hellnahcore.chat;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.message.MessageStatus;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/*
 * Brigadier command handlers for /msg, /reply (/r), /msgtoggle, /socialspy, and /sc.
 */
public final class PrivateMessageCommands {

    /*
     * Prevents instantiation of container class.
     */
    private PrivateMessageCommands() {
    }

    /*
     * Handler for /msg (/tell, /w, /whisper).
     */
    public static final class MsgCmd implements BasicCommand {

        private final HellnahCore plugin;

        /*
         * Creates the /msg command handler.
         */
        public MsgCmd(@NotNull HellnahCore plugin) {
            this.plugin = plugin;
        }

        @Override
        public void execute(@NotNull CommandSourceStack stack, @NotNull String[] args) {
            if (!(stack.getSender() instanceof Player player)) {
                plugin.getMessageService().sendKey(stack.getSender(), "general.only_players");
                return;
            }
            if (args.length < 2) {
                plugin.getMessageService().sendStatus(player, MessageStatus.INFO,
                        "Usage: " + MessageService.hl(MessageStatus.INFO, "/msg <player> <message>"));
                return;
            }
            Player target = Bukkit.getPlayerExact(args[0]);
            if (target == null) {
                plugin.getMessageService().sendKey(player, "general.player_not_found",
                        Placeholder.unparsed("player", args[0]));
                return;
            }
            String message = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
            plugin.getPrivateMessageManager().sendPrivateMessage(player, target, message);
        }

        @Override
        public @NotNull Collection<String> suggest(@NotNull CommandSourceStack stack, @NotNull String[] args) {
            if (args.length > 1) {
                return List.of();
            }
            String prefix = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
            return Bukkit.getOnlinePlayers().stream()
                    .filter(p -> plugin.getVanishManager().canSee(stack.getSender(), p))
                    .map(Player::getName)
                    .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(prefix))
                    .toList();
        }
    }

    /*
     * Handler for /reply (/r).
     */
    public static final class ReplyCmd implements BasicCommand {

        private final HellnahCore plugin;

        /*
         * Creates the /reply command handler.
         */
        public ReplyCmd(@NotNull HellnahCore plugin) {
            this.plugin = plugin;
        }

        @Override
        public void execute(@NotNull CommandSourceStack stack, @NotNull String[] args) {
            if (!(stack.getSender() instanceof Player player)) {
                plugin.getMessageService().sendKey(stack.getSender(), "general.only_players");
                return;
            }
            if (args.length == 0) {
                plugin.getMessageService().sendStatus(player, MessageStatus.INFO,
                        "Usage: " + MessageService.hl(MessageStatus.INFO, "/r <message>"));
                return;
            }
            plugin.getPrivateMessageManager().reply(player, String.join(" ", args));
        }
    }

    /*
     * Handler for /msgtoggle.
     */
    public static final class MsgToggleCmd implements BasicCommand {

        private final HellnahCore plugin;

        /*
         * Creates the /msgtoggle command handler.
         */
        public MsgToggleCmd(@NotNull HellnahCore plugin) {
            this.plugin = plugin;
        }

        @Override
        public void execute(@NotNull CommandSourceStack stack, @NotNull String[] args) {
            if (!(stack.getSender() instanceof Player player)) {
                plugin.getMessageService().sendKey(stack.getSender(), "general.only_players");
                return;
            }
            plugin.getPrivateMessageManager().toggleMessages(player);
        }
    }

    /*
     * Handler for /socialspy (group.helper+).
     */
    public static final class SocialSpyCmd implements BasicCommand {

        private final HellnahCore plugin;

        /*
         * Creates the /socialspy command handler.
         */
        public SocialSpyCmd(@NotNull HellnahCore plugin) {
            this.plugin = plugin;
        }

        @Override
        public void execute(@NotNull CommandSourceStack stack, @NotNull String[] args) {
            if (!(stack.getSender() instanceof Player player)) {
                plugin.getMessageService().sendKey(stack.getSender(), "general.only_players");
                return;
            }
            if (!plugin.getPermissionService().isHelperOrAbove(player)) {
                plugin.getMessageService().sendKey(player, "general.no_permission");
                return;
            }
            plugin.getPrivateMessageManager().toggleSocialSpy(player);
        }
    }

    /*
     * Handler for /sc (Staff Chat, group.helper+).
     */
    public static final class StaffChatCmd implements BasicCommand {

        private final HellnahCore plugin;

        /*
         * Creates the /sc command handler.
         */
        public StaffChatCmd(@NotNull HellnahCore plugin) {
            this.plugin = plugin;
        }

        @Override
        public void execute(@NotNull CommandSourceStack stack, @NotNull String[] args) {
            CommandSender sender = Objects.requireNonNull(stack.getSender());
            if (!plugin.getPermissionService().isHelperOrAbove(sender)) {
                plugin.getMessageService().sendKey(sender, "general.no_permission");
                return;
            }
            if (args.length == 0) {
                if (sender instanceof Player player) {
                    boolean active = plugin.getPrivateMessageManager().toggleStaffChat(player);
                    plugin.getMessageService().sendStatus(player, MessageStatus.CONFIRM,
                            "Staff Chat: " + MessageService.hl(MessageStatus.CONFIRM, active ? "ON" : "OFF"));
                } else {
                    plugin.getMessageService().sendStatus(Objects.requireNonNull(sender), MessageStatus.INFO,
                            "Usage: " + MessageService.hl(MessageStatus.INFO, "/sc <message>"));
                }
                return;
            }
            plugin.getPrivateMessageManager().sendStaffChat(sender, String.join(" ", args));
        }
    }
}
