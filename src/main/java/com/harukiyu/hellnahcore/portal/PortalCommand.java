package com.harukiyu.hellnahcore.portal;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.message.MessageStatus;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/*
 * Administrative /portal command for creating, configuring, filling, and managing Custom Portals.
 */
public final class PortalCommand implements BasicCommand {

    private static final List<String> SUBS = List.of(
            "wand", "create", "delete", "list", "info",
            "setdest", "setrtp", "addcmd", "clearcmds",
            "settrigger", "fill", "setcooldown", "setperm", "toggle", "reload"
    );

    private final HellnahCore plugin;
    private final PortalManager manager;

    /*
     * Constructs the /portal administrative command.
     */
    public PortalCommand(@NotNull HellnahCore plugin, @NotNull PortalManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    @Override
    public void execute(@NotNull CommandSourceStack source, @NotNull String[] args) {
        CommandSender sender = Objects.requireNonNull(source.getSender());
        if (!plugin.getPermissionService().isAdminOrAbove(sender)) {
            plugin.getMessageService().sendKey(sender, "general.no_permission");
            return;
        }
        if (args.length == 0) {
            sendUsage(sender);
            return;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "wand" -> {
                if (!(sender instanceof Player player)) {
                    plugin.getMessageService().sendKey(Objects.requireNonNull(sender), "general.only_players");
                    return;
                }
                player.getInventory().addItem(manager.createSelectionWand());
                manager.sendAdminStatus(player, MessageStatus.SUCCESS,
                        "Given " + MessageService.hl(MessageStatus.SUCCESS, "Portal Selection Wand") + ".");
            }
            case "create" -> {
                if (!(sender instanceof Player player)) {
                    plugin.getMessageService().sendKey(Objects.requireNonNull(sender), "general.only_players");
                    return;
                }
                if (args.length < 2) {
                    manager.sendAdminStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/portal create <name> [trigger]"));
                    return;
                }
                PortalCuboid cuboid = manager.getSelectionCuboid(player.getUniqueId());
                if (cuboid == null) {
                    manager.sendAdminStatus(sender, MessageStatus.WARNING,
                            "Select Pos1 & Pos2 with " + MessageService.hl(MessageStatus.WARNING, "/portal wand") + " first!");
                    return;
                }
                String name = args[1].trim();
                PortalTrigger trigger = args.length >= 3
                        ? PortalTrigger.fromInput(args[2]).orElse(PortalTrigger.ANY)
                        : PortalTrigger.ANY;
                CustomPortal portal = new CustomPortal(name, cuboid, trigger);
                if (!manager.registerPortal(portal)) {
                    manager.sendAdminStatus(sender, MessageStatus.ERROR,
                            "Portal " + MessageService.hl(MessageStatus.ERROR, name) + " already exists.");
                    return;
                }
                manager.clearSelection(player.getUniqueId());
                manager.sendAdminStatus(sender, MessageStatus.SUCCESS,
                        "Created portal " + MessageService.hl(MessageStatus.SUCCESS, name)
                                + " (trigger=" + trigger.name() + ", blocks=" + cuboid.volume() + ").");
            }
            case "delete", "remove" -> {
                if (args.length < 2) {
                    manager.sendAdminStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/portal delete <name>"));
                    return;
                }
                if (manager.removePortal(args[1])) {
                    manager.sendAdminStatus(sender, MessageStatus.SUCCESS,
                            "Deleted portal " + MessageService.hl(MessageStatus.SUCCESS, args[1]) + ".");
                } else {
                    manager.sendAdminStatus(sender, MessageStatus.ERROR, "Portal not found: " + args[1]);
                }
            }
            case "list" -> {
                Collection<CustomPortal> all = manager.getAllPortals();
                if (all.isEmpty()) {
                    manager.sendAdminStatus(sender, MessageStatus.INFO, "No Custom Portals configured yet.");
                    return;
                }
                StringBuilder sb = new StringBuilder("Custom Portals (" + all.size() + "):");
                for (CustomPortal p : all) {
                    sb.append("<newline>- ")
                            .append(MessageService.hl(MessageStatus.INFO, p.getName()))
                            .append(" [").append(p.isEnabled() ? "ON" : "OFF").append("] ")
                            .append(p.getActionType().name()).append(" / ").append(p.getTrigger().name());
                }
                manager.sendAdminStatus(sender, MessageStatus.INFO, sb.toString());
            }
            case "info" -> {
                CustomPortal p = requirePortal(sender, args);
                if (p == null) {
                    return;
                }
                PortalCuboid r = p.getRegion();
                manager.sendAdminStatus(sender, MessageStatus.INFO,
                        "Portal " + MessageService.hl(MessageStatus.INFO, p.getName())
                                + "<newline>Enabled: " + p.isEnabled() + " | Trigger: " + p.getTrigger().name()
                                + "<newline>Action: " + p.getActionType().name() + " | Cooldown: " + p.getCooldownSeconds() + "s"
                                + "<newline>Region: " + r.worldName() + " (" + r.minX() + "," + r.minY() + "," + r.minZ()
                                + " -> " + r.maxX() + "," + r.maxY() + "," + r.maxZ() + ")"
                                + "<newline>Player Cmds: " + p.getPlayerCommands().size()
                                + " | Console Cmds: " + p.getConsoleCommands().size());
            }
            case "setdest" -> {
                if (!(sender instanceof Player player)) {
                    plugin.getMessageService().sendKey(Objects.requireNonNull(sender), "general.only_players");
                    return;
                }
                CustomPortal p = requirePortal(sender, args);
                if (p == null) {
                    return;
                }
                p.setDestination(player.getLocation());
                p.setActionType(CustomPortal.ActionType.TELEPORT);
                manager.save();
                manager.sendAdminStatus(sender, MessageStatus.SUCCESS,
                        "Set teleport destination for portal " + MessageService.hl(MessageStatus.SUCCESS, p.getName()) + ".");
            }
            case "setrtp" -> {
                CustomPortal p = requirePortal(sender, args);
                if (p == null) {
                    return;
                }
                String dim = args.length >= 3 ? args[2] : "overworld";
                p.setRtpDimension(dim);
                p.setActionType(CustomPortal.ActionType.RTP_SOLO);
                manager.save();
                manager.sendAdminStatus(sender, MessageStatus.SUCCESS,
                        "Set RTP_SOLO (" + dim + ") for portal " + MessageService.hl(MessageStatus.SUCCESS, p.getName()) + ".");
            }
            case "addcmd" -> {
                CustomPortal p = requirePortal(sender, args);
                if (p == null) {
                    return;
                }
                if (args.length < 4) {
                    manager.sendAdminStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/portal addcmd <name> <player|console> <command...>"));
                    return;
                }
                String mode = args[2].toLowerCase(Locale.ROOT);
                String cmd = String.join(" ", Arrays.copyOfRange(args, 3, args.length));
                if (mode.equals("console")) {
                    p.addConsoleCommand(cmd);
                } else {
                    p.addPlayerCommand(cmd);
                }
                if (p.getActionType() == CustomPortal.ActionType.NONE) {
                    p.setActionType(CustomPortal.ActionType.COMMAND_ONLY);
                }
                manager.save();
                manager.sendAdminStatus(sender, MessageStatus.SUCCESS,
                        "Added " + mode + " command to portal " + MessageService.hl(MessageStatus.SUCCESS, p.getName()) + ".");
            }
            case "clearcmds" -> {
                CustomPortal p = requirePortal(sender, args);
                if (p == null) {
                    return;
                }
                p.clearCommands();
                manager.save();
                manager.sendAdminStatus(sender, MessageStatus.SUCCESS,
                        "Cleared all commands on portal " + MessageService.hl(MessageStatus.SUCCESS, p.getName()) + ".");
            }
            case "settrigger" -> {
                CustomPortal p = requirePortal(sender, args);
                if (p == null) {
                    return;
                }
                if (args.length < 3) {
                    manager.sendAdminStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/portal settrigger <name> <trigger>"));
                    return;
                }
                PortalTrigger trigger = PortalTrigger.fromInput(args[2]).orElse(null);
                if (trigger == null) {
                    manager.sendAdminStatus(sender, MessageStatus.ERROR, "Invalid trigger: " + args[2]);
                    return;
                }
                p.setTrigger(trigger);
                manager.save();
                manager.sendAdminStatus(sender, MessageStatus.SUCCESS,
                        "Updated trigger for " + MessageService.hl(MessageStatus.SUCCESS, p.getName()) + " to " + trigger.name() + ".");
            }
            case "fill" -> {
                CustomPortal p = requirePortal(sender, args);
                if (p == null) {
                    return;
                }
                int filled = manager.fillPortal(p);
                switch (filled) {
                    case -1 -> manager.sendAdminStatus(sender, MessageStatus.WARNING, "Trigger ANY has no placement material.");
                    case -2 -> manager.sendAdminStatus(sender, MessageStatus.ERROR, "Portal volume exceeds 5000 blocks.");
                    case -3 -> manager.sendAdminStatus(sender, MessageStatus.ERROR, "Portal world is not loaded.");
                    default -> manager.sendAdminStatus(sender, MessageStatus.SUCCESS,
                            "Filled " + filled + " blocks in portal " + MessageService.hl(MessageStatus.SUCCESS, p.getName()) + ".");
                }
            }
            case "setcooldown" -> {
                CustomPortal p = requirePortal(sender, args);
                if (p == null) {
                    return;
                }
                int secs = args.length >= 3 ? parseInt(args[2], 3) : 3;
                p.setCooldownSeconds(secs);
                manager.save();
                manager.sendAdminStatus(sender, MessageStatus.SUCCESS,
                        "Set cooldown for " + MessageService.hl(MessageStatus.SUCCESS, p.getName()) + " to " + secs + "s.");
            }
            case "setperm" -> {
                CustomPortal p = requirePortal(sender, args);
                if (p == null) {
                    return;
                }
                String perm = args.length >= 3 ? (args[2].equalsIgnoreCase("none") ? "" : args[2]) : "";
                p.setRequiredPermission(perm);
                manager.save();
                manager.sendAdminStatus(sender, MessageStatus.SUCCESS,
                        "Set permission for " + MessageService.hl(MessageStatus.SUCCESS, p.getName())
                                + " to " + (perm.isEmpty() ? "(none)" : perm) + ".");
            }
            case "toggle" -> {
                CustomPortal p = requirePortal(sender, args);
                if (p == null) {
                    return;
                }
                p.setEnabled(!p.isEnabled());
                manager.save();
                manager.sendAdminStatus(sender, MessageStatus.SUCCESS,
                        "Portal " + MessageService.hl(MessageStatus.SUCCESS, p.getName())
                                + " is now " + (p.isEnabled() ? "ENABLED" : "DISABLED") + ".");
            }
            case "reload" -> {
                manager.load();
                manager.sendAdminStatus(sender, MessageStatus.SUCCESS,
                        "Reloaded " + MessageService.hl(MessageStatus.SUCCESS, "portals.yml") + ".");
            }
            default -> sendUsage(sender);
        }
    }

    @Override
    public @NotNull Collection<String> suggest(@NotNull CommandSourceStack source, @NotNull String[] args) {
        if (!plugin.getPermissionService().isAdminOrAbove(source.getSender())) {
            return List.of();
        }
        if (args.length <= 1) {
            String pfx = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
            return SUBS.stream().filter(s -> s.startsWith(pfx)).toList();
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2 && !sub.equals("wand") && !sub.equals("list") && !sub.equals("reload") && !sub.equals("create")) {
            String pfx = args[1].toLowerCase(Locale.ROOT);
            return manager.getAllPortals().stream().map(CustomPortal::getName)
                    .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(pfx)).toList();
        }
        if (args.length == 3 && (sub.equals("create") || sub.equals("settrigger"))) {
            String pfx = args[2].toUpperCase(Locale.ROOT);
            return PortalTrigger.names().stream().filter(t -> t.startsWith(pfx)).toList();
        }
        if (args.length == 3 && sub.equals("setrtp")) {
            return List.of("overworld", "nether", "the_end");
        }
        if (args.length == 3 && sub.equals("addcmd")) {
            return List.of("player", "console");
        }
        return List.of();
    }

    private CustomPortal requirePortal(@NotNull CommandSender sender, @NotNull String[] args) {
        if (args.length < 2) {
            sendUsage(sender);
            return null;
        }
        CustomPortal p = manager.getPortal(args[1]);
        if (p == null) {
            manager.sendAdminStatus(sender, MessageStatus.ERROR, "Portal not found: " + args[1]);
        }
        return p;
    }

    private void sendUsage(@NotNull CommandSender sender) {
        manager.sendAdminStatus(sender, MessageStatus.INFO,
                "Usage: " + MessageService.hl(MessageStatus.INFO,
                        "/portal <wand|create|delete|list|info|setdest|setrtp|addcmd|clearcmds|settrigger|fill|setcooldown|setperm|toggle|reload>"));
    }

    private static int parseInt(@NotNull String raw, int fallback) {
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }
}
