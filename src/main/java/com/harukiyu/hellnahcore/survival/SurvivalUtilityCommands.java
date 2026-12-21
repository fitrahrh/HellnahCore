package com.harukiyu.hellnahcore.survival;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.message.MessageStatus;
import com.harukiyu.hellnahcore.util.TextUtil;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

/*
 * Handles Survival utility commands: /sit, /lay, /crawl, /mail, /kit, /clearlag, and /update (/changelog).
 */
public final class SurvivalUtilityCommands {

    private final HellnahCore plugin;

    /*
     * Constructs survival utility command handlers bound to HellnahCore.
     */
    public SurvivalUtilityCommands(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    /*
     * Creates the /sit command handler.
     */
    public @NotNull BasicCommand sitCommand() {
        return (source, args) -> {
            if (!(source.getSender() instanceof Player player)) {
                plugin.getMessageService().sendKey(source.getSender(), "general.only_players");
                return;
            }
            plugin.getSitManager().toggleSit(player);
        };
    }

    /*
     * Creates the /lay command handler.
     */
    public @NotNull BasicCommand layCommand() {
        return (source, args) -> {
            if (!(source.getSender() instanceof Player player)) {
                plugin.getMessageService().sendKey(source.getSender(), "general.only_players");
                return;
            }
            plugin.getSitManager().toggleLay(player);
        };
    }

    /*
     * Creates the /crawl command handler.
     */
    public @NotNull BasicCommand crawlCommand() {
        return (source, args) -> {
            if (!(source.getSender() instanceof Player player)) {
                plugin.getMessageService().sendKey(source.getSender(), "general.only_players");
                return;
            }
            plugin.getSitManager().toggleCrawl(player);
        };
    }

    /*
     * Creates the /legsup command handler.
     */
    public @NotNull BasicCommand legsUpCommand() {
        return (source, args) -> {
            if (!(source.getSender() instanceof Player player)) {
                plugin.getMessageService().sendKey(source.getSender(), "general.only_players");
                return;
            }
            plugin.getSitManager().toggleLegsUp(player);
        };
    }

    /*
     * Creates the /bellyflop command handler.
     */
    public @NotNull BasicCommand bellyflopCommand() {
        return (source, args) -> {
            if (!(source.getSender() instanceof Player player)) {
                plugin.getMessageService().sendKey(source.getSender(), "general.only_players");
                return;
            }
            plugin.getSitManager().toggleBellyflop(player);
        };
    }

    /*
     * Creates the /spin command handler.
     */
    public @NotNull BasicCommand spinCommand() {
        return (source, args) -> {
            if (!(source.getSender() instanceof Player player)) {
                plugin.getMessageService().sendKey(source.getSender(), "general.only_players");
                return;
            }
            plugin.getSitManager().toggleSpin(player);
        };
    }

    /*
     * Creates the /mail command handler supporting send, read, clear, and admin sendall.
     */
    public @NotNull BasicCommand mailCommand() {
        return new BasicCommand() {
            @Override
            public void execute(@NotNull CommandSourceStack source, @NotNull String[] args) {
                if (args.length == 0 || args[0].equalsIgnoreCase("read")) {
                    if (!(source.getSender() instanceof Player player)) {
                        plugin.getMessageService().sendKey(source.getSender(), "general.only_players");
                        return;
                    }
                    plugin.getMailManager().readMail(player);
                    return;
                }
                String sub = args[0].toLowerCase(Locale.ROOT);
                switch (sub) {
                    case "clear" -> {
                        if (!(source.getSender() instanceof Player player)) {
                            plugin.getMessageService().sendKey(source.getSender(), "general.only_players");
                            return;
                        }
                        plugin.getMailManager().clearMail(player);
                    }
                    case "send" -> {
                        if (args.length < 3) {
                            plugin.getMessageService().sendStatus(source.getSender(), MessageStatus.WARNING,
                                    "Usage: " + MessageService.hl(MessageStatus.WARNING, "/mail send <player> <message>"));
                            return;
                        }
                        String msg = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
                        plugin.getMailManager().sendMail(source.getSender(), args[1], msg);
                    }
                    case "sendall" -> {
                        if (!plugin.getPermissionService().isAdmin(source.getSender())) {
                            plugin.getMessageService().sendKey(source.getSender(), "general.no_permission");
                            return;
                        }
                        if (args.length < 2) {
                            plugin.getMessageService().sendStatus(source.getSender(), MessageStatus.WARNING,
                                    "Usage: " + MessageService.hl(MessageStatus.WARNING, "/mail sendall <message>"));
                            return;
                        }
                        String msg = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
                        plugin.getMailManager().sendAll(source.getSender(), msg);
                    }
                    default -> plugin.getMessageService().sendStatus(source.getSender(), MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/mail <read|send|clear>"));
                }
            }

            @Override
            public @NotNull Collection<String> suggest(@NotNull CommandSourceStack source, @NotNull String[] args) {
                if (args.length <= 1) {
                    String prefix = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
                    List<String> opts = plugin.getPermissionService().isAdmin(source.getSender())
                            ? List.of("read", "send", "clear", "sendall")
                            : List.of("read", "send", "clear");
                    return opts.stream().filter(s -> s.startsWith(prefix)).toList();
                }
                if (args.length == 2 && args[0].equalsIgnoreCase("send")) {
                    String prefix = args[1].toLowerCase(Locale.ROOT);
                    return Bukkit.getOnlinePlayers().stream().map(Player::getName)
                            .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(prefix)).toList();
                }
                return List.of();
            }
        };
    }

    /*
     * Creates the /kit [name] command handler opening the Kit Dialog or claiming directly.
     */
    public @NotNull BasicCommand kitCommand() {
        return new BasicCommand() {
            @Override
            public void execute(@NotNull CommandSourceStack source, @NotNull String[] args) {
                if (!(source.getSender() instanceof Player player)) {
                    plugin.getMessageService().sendKey(source.getSender(), "general.only_players");
                    return;
                }
                if (args.length == 0) {
                    plugin.getKitManager().openKitMenu(player);
                } else {
                    plugin.getKitManager().claimKit(player, args[0], false);
                }
            }

            @Override
            public @NotNull Collection<String> suggest(@NotNull CommandSourceStack source, @NotNull String[] args) {
                if (args.length <= 1) {
                    String prefix = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
                    return plugin.getKitManager().getKits().stream()
                            .map(KitManager.KitDefinition::id)
                            .filter(id -> id.startsWith(prefix))
                            .toList();
                }
                return List.of();
            }
        };
    }

    /*
     * Creates the /clearlag [now] command handler.
     */
    public @NotNull BasicCommand clearLagCommand() {
        return new BasicCommand() {
            @Override
            public void execute(@NotNull CommandSourceStack source, @NotNull String[] args) {
                if (args.length >= 1 && args[0].equalsIgnoreCase("now")) {
                    if (!plugin.getPermissionService().isAdmin(source.getSender())) {
                        plugin.getMessageService().sendKey(source.getSender(), "general.no_permission");
                        return;
                    }
                    int removed = plugin.getClearLagManager().sweepNow();
                    plugin.getClearLagManager().broadcastCleared(removed);
                    return;
                }
                long rem = plugin.getClearLagManager().getSecondsRemaining();
                plugin.getMessageService().sendStatus(source.getSender(), MessageStatus.INFO,
                        "Next ClearLag sweep in " + MessageService.hl(MessageStatus.INFO, TextUtil.formatDuration(rem)) + ".");
            }

            @Override
            public @NotNull Collection<String> suggest(@NotNull CommandSourceStack source, @NotNull String[] args) {
                if (args.length <= 1 && plugin.getPermissionService().isAdmin(source.getSender())) {
                    return List.of("now");
                }
                return List.of();
            }
        };
    }

    /*
     * Creates the /update and /changelog native dialog command handler.
     */
    public @NotNull BasicCommand updateCommand() {
        return (source, args) -> {
            if (!(source.getSender() instanceof Player player)) {
                plugin.getMessageService().sendKey(source.getSender(), "general.only_players");
                return;
            }
            plugin.getChangelogManager().openChangelog(player);
        };
    }
}
