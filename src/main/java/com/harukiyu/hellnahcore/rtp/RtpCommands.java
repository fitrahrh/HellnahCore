package com.harukiyu.hellnahcore.rtp;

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

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/*
 * Brigadier command handler for /rtp [dimension] and /hellnah rtp <unlock|lock|status>.
 */
public final class RtpCommands implements BasicCommand {

    private final HellnahCore plugin;

    /*
     * Creates the /rtp command handler bound to HellnahCore.
     */
    public RtpCommands(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public void execute(@NotNull CommandSourceStack stack, @NotNull String[] args) {
        if (!(stack.getSender() instanceof Player player)) {
            plugin.getMessageService().sendKey(stack.getSender(), "general.only_players");
            return;
        }
        if (args.length == 0) {
            plugin.getRtpDialogMenu().open(player);
            return;
        }
        RtpDimension dim = RtpDimension.parse(args[0]);
        if (dim == null) {
            plugin.getMessageService().sendStatus(player, MessageStatus.ERROR,
                    "Unknown dimension! Options: " + MessageService.hl(MessageStatus.ERROR, "overworld, nether, end"));
            return;
        }
        plugin.getRtpManager().startRtp(player, dim);
    }

    @Override
    public @NotNull Collection<String> suggest(@NotNull CommandSourceStack stack, @NotNull String[] args) {
        if (args.length <= 1) {
            String pfx = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
            return List.of("overworld", "nether", "end").stream().filter(s -> s.startsWith(pfx)).toList();
        }
        return List.of();
    }

    /*
     * Handles /hellnah rtp <unlock|lock|status> from In-Game Admin or Console.
     */
    public static void handleAdmin(@NotNull HellnahCore plugin, @NotNull CommandSender sender, @NotNull String[] args) {
        if (!plugin.getPermissionService().isAdminOrAbove(sender)) {
            plugin.getMessageService().sendKey(sender, "general.no_permission");
            return;
        }
        if (args.length == 0) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                    "Usage: " + MessageService.hl(MessageStatus.INFO, "/hellnah rtp <unlock|lock> <nether|end> <player|all> | status [player]"));
            return;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        RtpManager mgr = plugin.getRtpManager();

        if (sub.equals("status")) {
            if (args.length >= 2) {
                UUID uuid = plugin.getPlayerDataManager().findUuidByName(args[1]);
                if (uuid == null) {
                    plugin.getMessageService().sendKey(sender, "general.player_not_found",
                            Placeholder.unparsed("player", args[1]));
                    return;
                }
                plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                        "RTP Access (" + MessageService.hl(MessageStatus.INFO, args[1]) + "): Overworld="
                                + MessageService.hl(MessageStatus.INFO, "OPEN")
                                + ", Nether=" + MessageService.hl(MessageStatus.INFO, mgr.isUnlocked(uuid, RtpDimension.NETHER) ? "UNLOCKED" : "LOCKED")
                                + ", End=" + MessageService.hl(MessageStatus.INFO, mgr.isUnlocked(uuid, RtpDimension.THE_END) ? "UNLOCKED" : "LOCKED"));
            } else {
                plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                        "Global RTP Status: Overworld=" + MessageService.hl(MessageStatus.INFO, "OPEN")
                                + ", Nether=" + MessageService.hl(MessageStatus.INFO, mgr.isGlobalUnlocked(RtpDimension.NETHER) ? "UNLOCKED" : "LOCKED")
                                + ", End=" + MessageService.hl(MessageStatus.INFO, mgr.isGlobalUnlocked(RtpDimension.THE_END) ? "UNLOCKED" : "LOCKED"));
            }
            return;
        }

        if ((sub.equals("unlock") || sub.equals("lock")) && args.length >= 2) {
            RtpDimension dim = RtpDimension.parse(args[1]);
            if (dim == null || dim == RtpDimension.OVERWORLD) {
                plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR,
                        "Specify " + MessageService.hl(MessageStatus.ERROR, "nether") + " or "
                                + MessageService.hl(MessageStatus.ERROR, "end") + " (Overworld is always unlocked).");
                return;
            }
            boolean unlock = sub.equals("unlock");
            String targetArg = args.length >= 3 ? args[2] : "all";
            if (targetArg.equalsIgnoreCase("all") || targetArg.equalsIgnoreCase("global")) {
                mgr.setGlobalUnlock(dim, unlock);
                plugin.getMessageService().sendStatus(sender, unlock ? MessageStatus.SUCCESS : MessageStatus.WARNING,
                        "Globally " + (unlock ? "UNLOCKED" : "LOCKED") + " RTP access to "
                                + MessageService.hl(unlock ? MessageStatus.SUCCESS : MessageStatus.WARNING, dim.getDisplayName()) + ".");
            } else {
                UUID targetUuid = plugin.getPlayerDataManager().findUuidByName(targetArg);
                if (targetUuid == null) {
                    plugin.getMessageService().sendKey(sender, "general.player_not_found",
                            Placeholder.unparsed("player", targetArg));
                    return;
                }
                mgr.setPlayerUnlock(targetUuid, dim, unlock);
                plugin.getMessageService().sendStatus(sender, unlock ? MessageStatus.SUCCESS : MessageStatus.WARNING,
                        (unlock ? "Unlocked" : "Locked") + " RTP access to "
                                + MessageService.hl(unlock ? MessageStatus.SUCCESS : MessageStatus.WARNING, dim.getDisplayName())
                                + " for " + MessageService.hl(unlock ? MessageStatus.SUCCESS : MessageStatus.WARNING, targetArg) + ".");
            }
            return;
        }

        plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                "Usage: " + MessageService.hl(MessageStatus.INFO, "/hellnah rtp <unlock|lock> <nether|end> <player|all> | status [player]"));
    }

    /*
     * Provides tab-completion for /hellnah rtp subcommands.
     */
    public static @NotNull Collection<String> suggestAdmin(@NotNull String[] args) {
        if (args.length <= 1) {
            String pfx = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
            return List.of("unlock", "lock", "status").stream().filter(s -> s.startsWith(pfx)).toList();
        }
        if (args.length == 2) {
            String pfx = args[1].toLowerCase(Locale.ROOT);
            if (args[0].equalsIgnoreCase("status")) {
                return Bukkit.getOnlinePlayers().stream().map(Player::getName)
                        .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(pfx)).toList();
            }
            return List.of("nether", "end").stream().filter(s -> s.startsWith(pfx)).toList();
        }
        if (args.length == 3 && (args[0].equalsIgnoreCase("unlock") || args[0].equalsIgnoreCase("lock"))) {
            String pfx = args[2].toLowerCase(Locale.ROOT);
            List<String> out = new java.util.ArrayList<>();
            if ("all".startsWith(pfx)) {
                out.add("all");
            }
            Bukkit.getOnlinePlayers().stream().map(Player::getName)
                    .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(pfx))
                    .forEach(out::add);
            return out;
        }
        return List.of();
    }
}
