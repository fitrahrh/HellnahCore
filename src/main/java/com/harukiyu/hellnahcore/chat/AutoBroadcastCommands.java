package com.harukiyu.hellnahcore.chat;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.message.MessageStatus;
import com.harukiyu.hellnahcore.util.TextUtil;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.bukkit.command.CommandSender;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

/*
 * In-game and Console command handler for /autobc (/ab) and /hellnah autobroadcast.
 * Allows live CRUD of autobroadcast.yml without manually editing files.
 */
public final class AutoBroadcastCommands implements BasicCommand {

    private final HellnahCore plugin;

    /*
     * Creates the auto-broadcast command handler bound to HellnahCore.
     */
    public AutoBroadcastCommands(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public void execute(@NotNull CommandSourceStack stack, @NotNull String[] args) {
        handle(stack.getSender(), args);
    }

    @Override
    public @NotNull Collection<String> suggest(@NotNull CommandSourceStack stack, @NotNull String[] args) {
        return suggestArgs(stack.getSender(), args);
    }

    /*
     * Executes auto-broadcast subcommands from either /autobc or /hellnah autobroadcast.
     */
    public void handle(@NotNull CommandSender sender, @NotNull String[] args) {
        if (!plugin.getPermissionService().isAdminOrAbove(sender)) {
            plugin.getMessageService().sendKey(sender, "general.no_permission");
            return;
        }
        if (args.length == 0) {
            sendUsage(sender);
            return;
        }

        AutoBroadcastManager mgr = plugin.getAutoBroadcastManager();
        String sub = args[0].toLowerCase(Locale.ROOT);

        switch (sub) {
            case "add", "edit" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                            "Usage: " + MessageService.hl(MessageStatus.INFO, "/autobc " + sub + " <id> <message...>"));
                    return;
                }
                String id = args[1].toLowerCase(Locale.ROOT);
                if (!id.matches("^[a-z0-9_-]{1,32}$")) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR,
                            "Broadcast ID may only contain letters, digits, hyphens, or underscores.");
                    return;
                }
                String msg = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
                AutoBroadcastEntry entry = mgr.putEntry(id, msg);
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Auto-broadcast " + MessageService.hl(MessageStatus.SUCCESS, entry.getId())
                                + " saved (" + MessageService.hl(MessageStatus.SUCCESS, entry.getLines().size() + " lines") + ").");
            }
            case "addline" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                            "Usage: " + MessageService.hl(MessageStatus.INFO, "/autobc addline <id> <text...>"));
                    return;
                }
                String text = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
                if (mgr.addLine(args[1], text)) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                            "Line added to auto-broadcast " + MessageService.hl(MessageStatus.SUCCESS, args[1]) + ".");
                } else {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR,
                            "Auto-broadcast " + MessageService.hl(MessageStatus.ERROR, args[1]) + " was not found!");
                }
            }
            case "setline" -> {
                if (args.length < 4) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                            "Usage: " + MessageService.hl(MessageStatus.INFO, "/autobc setline <id> <line> <text...>"));
                    return;
                }
                try {
                    int lineNo = Integer.parseInt(args[2]);
                    String text = String.join(" ", Arrays.copyOfRange(args, 3, args.length));
                    if (mgr.setLine(args[1], lineNo, text)) {
                        plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                                "Updated line " + MessageService.hl(MessageStatus.SUCCESS, "#" + lineNo)
                                        + " of " + MessageService.hl(MessageStatus.SUCCESS, args[1]) + ".");
                    } else {
                        plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR,
                                "Invalid broadcast ID or line number.");
                    }
                } catch (NumberFormatException ex) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "Line number must be a valid integer.");
                }
            }
            case "delline" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                            "Usage: " + MessageService.hl(MessageStatus.INFO, "/autobc delline <id> <line>"));
                    return;
                }
                try {
                    int lineNo = Integer.parseInt(args[2]);
                    if (mgr.deleteLine(args[1], lineNo)) {
                        plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                                "Deleted line " + MessageService.hl(MessageStatus.WARNING, "#" + lineNo)
                                        + " of " + MessageService.hl(MessageStatus.WARNING, args[1]) + ".");
                    } else {
                        plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR,
                                "Cannot delete line (not found or broadcast only has 1 line).");
                    }
                } catch (NumberFormatException ex) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "Line number must be a valid integer.");
                }
            }
            case "remove", "delete" -> {
                if (args.length < 2) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                            "Usage: " + MessageService.hl(MessageStatus.INFO, "/autobc remove <id>"));
                    return;
                }
                if (mgr.removeEntry(args[1])) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Removed auto-broadcast " + MessageService.hl(MessageStatus.WARNING, args[1]) + ".");
                } else {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR,
                            "Auto-broadcast " + MessageService.hl(MessageStatus.ERROR, args[1]) + " was not found!");
                }
            }
            case "list" -> {
                plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                        "<bold>Auto-Broadcasts</bold> (State: "
                                + MessageService.hl(MessageStatus.INFO, mgr.isEnabled() ? "ON" : "OFF")
                                + ", Interval: " + MessageService.hl(MessageStatus.INFO, mgr.getIntervalSeconds() + "s") + ")");
                if (mgr.getEntries().isEmpty()) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING, "No auto-broadcast messages configured.");
                    return;
                }
                for (AutoBroadcastEntry entry : mgr.getEntries()) {
                    String preview = TextUtil.escape(entry.getLines().getFirst());
                    plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                            "- " + MessageService.hl(MessageStatus.INFO, entry.getId())
                                    + " (" + entry.getLines().size() + "L): " + preview);
                }
            }
            case "interval" -> {
                if (args.length < 2) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                            "Usage: " + MessageService.hl(MessageStatus.INFO, "/autobc interval <seconds>"));
                    return;
                }
                try {
                    int sec = Integer.parseInt(args[1]);
                    if (sec < 10) {
                        plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "Minimum interval is 10 seconds.");
                        return;
                    }
                    mgr.setIntervalSeconds(sec);
                    plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                            "Auto-broadcast interval updated to " + MessageService.hl(MessageStatus.SUCCESS, sec + "s") + ".");
                } catch (NumberFormatException ex) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "Interval must be a valid integer.");
                }
            }
            case "toggle" -> {
                boolean next = args.length >= 2 ? args[1].equalsIgnoreCase("on") : !mgr.isEnabled();
                mgr.setEnabled(next);
                plugin.getMessageService().sendStatus(sender, next ? MessageStatus.SUCCESS : MessageStatus.WARNING,
                        "Auto-broadcast is now " + MessageService.hl(next ? MessageStatus.SUCCESS : MessageStatus.WARNING, next ? "ON" : "OFF") + ".");
            }
            case "send" -> {
                if (args.length < 2) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                            "Usage: " + MessageService.hl(MessageStatus.INFO, "/autobc send <id>"));
                    return;
                }
                AutoBroadcastEntry entry = mgr.getEntry(args[1]);
                if (entry == null) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR,
                            "Auto-broadcast " + MessageService.hl(MessageStatus.ERROR, args[1]) + " was not found!");
                    return;
                }
                mgr.broadcastEntry(entry);
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Broadcasted " + MessageService.hl(MessageStatus.SUCCESS, entry.getId()) + " to all online players.");
            }
            default -> sendUsage(sender);
        }
    }

    /*
     * Provides tab-completion suggestions for auto-broadcast subcommands and existing IDs.
     */
    public @NotNull Collection<String> suggestArgs(@NotNull CommandSender sender, @NotNull String[] args) {
        if (!plugin.getPermissionService().isAdminOrAbove(sender)) {
            return List.of();
        }
        if (args.length <= 1) {
            String pfx = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
            return List.of("add", "edit", "addline", "setline", "delline", "remove", "list", "interval", "toggle", "send")
                    .stream().filter(s -> s.startsWith(pfx)).toList();
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2) {
            String pfx = args[1].toLowerCase(Locale.ROOT);
            if (sub.equals("toggle")) {
                return List.of("on", "off").stream().filter(s -> s.startsWith(pfx)).toList();
            }
            if (List.of("edit", "addline", "setline", "delline", "remove", "delete", "send").contains(sub)) {
                List<String> ids = new ArrayList<>();
                for (AutoBroadcastEntry e : plugin.getAutoBroadcastManager().getEntries()) {
                    if (e.getId().startsWith(pfx)) {
                        ids.add(e.getId());
                    }
                }
                return ids;
            }
        }
        return List.of();
    }

    /*
     * Prints usage help for auto-broadcast commands.
     */
    private void sendUsage(@NotNull CommandSender sender) {
        plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                "<bold>Auto-Broadcast Commands:</bold><newline>"
                        + MessageService.hl(MessageStatus.INFO, "/autobc add|edit <id> <message...>") + "<newline>"
                        + MessageService.hl(MessageStatus.INFO, "/autobc addline|setline|delline <id> ...") + "<newline>"
                        + MessageService.hl(MessageStatus.INFO, "/autobc remove <id> | list | interval <sec> | toggle [on|off] | send <id>"));
    }
}
