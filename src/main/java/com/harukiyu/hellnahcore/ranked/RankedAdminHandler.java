package com.harukiyu.hellnahcore.ranked;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.message.MessageStatus;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Locale;

/*
 * Handles /hellnah ranked admin subcommands for multi-arena setup, Gladiator flags,
 * manual match start/stop, and automated schedule CRUD (In-Game & Console).
 */
public final class RankedAdminHandler {

    /*
     * Prevents instantiation of utility router.
     */
    private RankedAdminHandler() {
    }

    /*
     * Dispatches /hellnah ranked <subcommand>.
     */
    public static void handle(@NotNull HellnahCore plugin, @NotNull CommandSender sender, @NotNull String[] args) {
        RankedManager rm = plugin.getRankedManager();
        if (args.length == 0) {
            sendUsage(plugin, sender);
            return;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "arena" -> handleArena(plugin, rm, sender, args);
            case "setcenter", "setsize", "setheight", "setspawn", "addspawn", "clearspawns", "setspectator", "flag" ->
                    handleArenaEdit(plugin, rm, sender, sub, args);
            case "start" -> handleStart(plugin, rm, sender, args);
            case "stop" -> {
                if (rm.getActiveSession() == null) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING, "No active Ranked session is running.");
                } else {
                    rm.stopActiveSession(true);
                    plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS, "Stopped active Ranked session cleanly.");
                }
            }
            case "schedule" -> handleSchedule(plugin, rm, sender, args);
            default -> sendUsage(plugin, sender);
        }
    }

    /*
     * Provides smart tab-completion for /hellnah ranked subcommands.
     */
    public static @NotNull List<String> suggest(@NotNull HellnahCore plugin, @NotNull String[] args) {
        if (args.length <= 1) {
            String pfx = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
            return List.of("arena", "setcenter", "setsize", "setheight", "setspawn", "addspawn",
                            "clearspawns", "setspectator", "flag", "start", "stop", "schedule")
                    .stream().filter(s -> s.startsWith(pfx)).toList();
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("arena") && args.length == 2) {
            return List.of("create", "select", "delete", "list").stream()
                    .filter(s -> s.startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
        }
        if (sub.equals("flag") && args.length == 2) {
            return List.of("grief", "crystal", "spread", "dropkit").stream()
                    .filter(s -> s.startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
        }
        if (sub.equals("flag") && args.length == 3) {
            return List.of("true", "false");
        }
        if (sub.equals("start")) {
            if (args.length == 2) {
                return List.of("pvp", "guild");
            }
            if (args.length == 3) {
                return plugin.getRankedManager().getArenas().stream().map(RankedArena::getId).toList();
            }
            if (args.length == 4) {
                return List.of("vanilla", "own");
            }
            if (args.length == 5) {
                return List.of("3", "4", "5");
            }
        }
        if (sub.equals("schedule") && args.length == 2) {
            return List.of("add", "remove", "list");
        }
        return List.of();
    }

    /*
     * Handles arena creation, selection, deletion, and listing.
     */
    private static void handleArena(@NotNull HellnahCore plugin,
                                    @NotNull RankedManager rm,
                                    @NotNull CommandSender sender,
                                    @NotNull String[] args) {
        if (args.length < 2 || args[1].equalsIgnoreCase("list")) {
            StringBuilder sb = new StringBuilder("<bold>Ranked Arenas:</bold>");
            for (RankedArena a : rm.getArenas()) {
                sb.append("<newline>- ").append(MessageService.hl(MessageStatus.INFO, a.getId()))
                        .append(" (Ready: ").append(a.isConfigured()).append(", Size: ")
                        .append((int) a.getInitialDiameter()).append("->").append((int) a.getMinDiameter()).append(")");
            }
            plugin.getMessageService().sendStatus(sender, MessageStatus.INFO, sb.toString());
            return;
        }
        String action = args[1].toLowerCase(Locale.ROOT);
        if (args.length < 3) {
            plugin.getMessageService().sendKey(sender, "general.invalid_input");
            return;
        }
        String id = args[2].toLowerCase(Locale.ROOT);
        switch (action) {
            case "create" -> {
                if (rm.createArena(id)) {
                    if (sender instanceof Player p) {
                        rm.selectEditArena(p.getUniqueId(), id);
                    }
                    plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                            "Created and selected arena " + MessageService.hl(MessageStatus.SUCCESS, id) + ".");
                } else {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "Arena ID invalid or already exists.");
                }
            }
            case "select" -> {
                if (!(sender instanceof Player p)) {
                    plugin.getMessageService().sendKey(sender, "general.only_players");
                    return;
                }
                if (rm.selectEditArena(p.getUniqueId(), id)) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                            "Selected arena " + MessageService.hl(MessageStatus.SUCCESS, id) + " for editing.");
                } else {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "Arena not found.");
                }
            }
            case "delete" -> {
                if (rm.deleteArena(id)) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Deleted arena " + MessageService.hl(MessageStatus.WARNING, id) + ".");
                } else {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "Cannot delete default or unknown arena.");
                }
            }
            default -> plugin.getMessageService().sendKey(sender, "general.invalid_input");
        }
    }

    /*
     * Handles arena coordinate, diameter, height, spawn, and flag edits.
     */
    private static void handleArenaEdit(@NotNull HellnahCore plugin,
                                        @NotNull RankedManager rm,
                                        @NotNull CommandSender sender,
                                        @NotNull String sub,
                                        @NotNull String[] args) {
        if (!(sender instanceof Player p)) {
            plugin.getMessageService().sendKey(sender, "general.only_players");
            return;
        }
        RankedArena arena = rm.getEditArena(p.getUniqueId());
        switch (sub) {
            case "setcenter" -> {
                Location l = p.getLocation();
                arena.setCenter(l);
                rm.saveArenas();
                plugin.getMessageService().sendStatus(p, MessageStatus.SUCCESS,
                        "Saved center for arena " + MessageService.hl(MessageStatus.SUCCESS, arena.getId()) + ".");
            }
            case "setsize" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendKey(p, "general.invalid_input");
                    return;
                }
                try {
                    arena.setDiameters(Double.parseDouble(args[1]), Double.parseDouble(args[2]));
                    rm.saveArenas();
                    plugin.getMessageService().sendStatus(p, MessageStatus.SUCCESS,
                            "Updated diameter for " + MessageService.hl(MessageStatus.SUCCESS, arena.getId()) + ".");
                } catch (NumberFormatException ex) {
                    plugin.getMessageService().sendKey(p, "general.invalid_input");
                }
            }
            case "setheight" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendKey(p, "general.invalid_input");
                    return;
                }
                try {
                    arena.setHeightBounds(Double.parseDouble(args[1]), Double.parseDouble(args[2]));
                    rm.saveArenas();
                    plugin.getMessageService().sendStatus(p, MessageStatus.SUCCESS,
                            "Updated height bounds for " + MessageService.hl(MessageStatus.SUCCESS, arena.getId()) + ".");
                } catch (NumberFormatException ex) {
                    plugin.getMessageService().sendKey(p, "general.invalid_input");
                }
            }
            case "setspawn" -> {
                arena.setMainSpawn(p.getLocation());
                rm.saveArenas();
                plugin.getMessageService().sendStatus(p, MessageStatus.SUCCESS,
                        "Saved main spawn for " + MessageService.hl(MessageStatus.SUCCESS, arena.getId()) + ".");
            }
            case "addspawn" -> {
                arena.addExtraSpawn(p.getLocation());
                rm.saveArenas();
                plugin.getMessageService().sendStatus(p, MessageStatus.SUCCESS,
                        "Added extra spawn #" + arena.getExtraSpawnPoints().size()
                                + " for " + MessageService.hl(MessageStatus.SUCCESS, arena.getId()) + ".");
            }
            case "clearspawns" -> {
                arena.clearExtraSpawns();
                rm.saveArenas();
                plugin.getMessageService().sendStatus(p, MessageStatus.WARNING,
                        "Cleared extra spawns for " + MessageService.hl(MessageStatus.WARNING, arena.getId()) + ".");
            }
            case "setspectator" -> {
                arena.setSpectatorSpawn(p.getLocation());
                rm.saveArenas();
                plugin.getMessageService().sendStatus(p, MessageStatus.SUCCESS,
                        "Saved spectator spawn for " + MessageService.hl(MessageStatus.SUCCESS, arena.getId()) + ".");
            }
            case "flag" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendKey(p, "general.invalid_input");
                    return;
                }
                boolean val = Boolean.parseBoolean(args[2]);
                switch (args[1].toLowerCase(Locale.ROOT)) {
                    case "grief" -> arena.setAllowGrief(val);
                    case "crystal" -> arena.setAllowCrystalPvp(val);
                    case "spread" -> arena.setAutoSpreadSpawn(val);
                    case "dropkit" -> arena.setDropKitOnDeath(val);
                    default -> {
                        plugin.getMessageService().sendKey(p, "general.invalid_input");
                        return;
                    }
                }
                rm.saveArenas();
                plugin.getMessageService().sendStatus(p, MessageStatus.SUCCESS,
                        "Flag " + MessageService.hl(MessageStatus.SUCCESS, args[1]) + " set to " + val + ".");
            }
            default -> sendUsage(plugin, sender);
        }
    }

    /*
     * Starts a PvP Ranked or Guild Ranked session manually from In-Game or Console.
     */
    private static void handleStart(@NotNull HellnahCore plugin,
                                    @NotNull RankedManager rm,
                                    @NotNull CommandSender sender,
                                    @NotNull String[] args) {
        if (args.length < 2) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                    "Usage: " + MessageService.hl(MessageStatus.WARNING,
                            "/hellnah ranked start <pvp|guild> [arena] [vanilla|own] [maxPerGuild]"));
            return;
        }
        RankedMode mode = args[1].equalsIgnoreCase("guild") ? RankedMode.GUILD : RankedMode.PVP;
        String arenaId = args.length >= 3 ? args[2] : "default";
        RankedKitMode kit = args.length >= 4 && args[3].equalsIgnoreCase("own")
                ? RankedKitMode.OWN : RankedKitMode.VANILLA;
        int cap = 4;
        if (args.length >= 5) {
            try {
                cap = Math.max(1, Integer.parseInt(args[4]));
            } catch (NumberFormatException ignored) {
            }
        }
        if (rm.startSession(mode, arenaId, kit, cap, true)) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                    "Started " + MessageService.hl(MessageStatus.SUCCESS, mode.name() + " RANKED (" + kit.name() + ")") + ".");
        } else {
            plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR,
                    "Failed to start Ranked session (another match is active or arena is not configured).");
        }
    }

    /*
     * Handles automated schedule add, remove, and list operations.
     */
    private static void handleSchedule(@NotNull HellnahCore plugin,
                                       @NotNull RankedManager rm,
                                       @NotNull CommandSender sender,
                                       @NotNull String[] args) {
        if (args.length < 2 || args[1].equalsIgnoreCase("list")) {
            StringBuilder sb = new StringBuilder("<bold>Automated Ranked Schedules:</bold>");
            for (RankedSchedule s : rm.getSchedules()) {
                sb.append("<newline>- ").append(MessageService.hl(MessageStatus.INFO, s.id()))
                        .append(" | ").append(s.timeHHmm()).append(" | ").append(s.mode().name())
                        .append(" | Kit: ").append(s.kitMode().name()).append(" | Arena: ").append(s.arenaId())
                        .append(" | Max/Guild: ").append(s.maxPerGuild());
            }
            plugin.getMessageService().sendStatus(sender, MessageStatus.INFO, sb.toString());
            return;
        }
        if (args[1].equalsIgnoreCase("add")) {
            if (args.length < 6) {
                plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                        "Usage: " + MessageService.hl(MessageStatus.WARNING,
                                "/hellnah ranked schedule add <id> <pvp|guild> <HH:mm> <vanilla|own> [arena] [maxPerGuild]"));
                return;
            }
            String id = args[2].toLowerCase(Locale.ROOT);
            RankedMode mode = args[3].equalsIgnoreCase("guild") ? RankedMode.GUILD : RankedMode.PVP;
            String hhmm = args[4];
            RankedKitMode kit = args[5].equalsIgnoreCase("own") ? RankedKitMode.OWN : RankedKitMode.VANILLA;
            String arenaId = args.length >= 7 ? args[6] : "default";
            int cap = 4;
            if (args.length >= 8) {
                try {
                    cap = Math.max(1, Integer.parseInt(args[7]));
                } catch (NumberFormatException ignored) {
                }
            }
            rm.addSchedule(new RankedSchedule(id, mode, hhmm, arenaId, kit, cap));
            plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                    "Saved Ranked schedule " + MessageService.hl(MessageStatus.SUCCESS, id) + " at " + hhmm + ".");
            return;
        }
        if (args[1].equalsIgnoreCase("remove") && args.length >= 3) {
            if (rm.removeSchedule(args[2])) {
                plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                        "Removed Ranked schedule " + MessageService.hl(MessageStatus.WARNING, args[2]) + ".");
            } else {
                plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "Schedule not found.");
            }
            return;
        }
        plugin.getMessageService().sendKey(sender, "general.invalid_input");
    }

    /*
     * Prints concise usage guide for /hellnah ranked.
     */
    private static void sendUsage(@NotNull HellnahCore plugin, @NotNull CommandSender sender) {
        plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                "<bold>Ranked Admin:</bold> "
                        + MessageService.hl(MessageStatus.INFO,
                        "/hellnah ranked <arena|setcenter|setsize|setheight|setspawn|addspawn|setspectator|flag|start|stop|schedule>"));
    }
}
