package com.harukiyu.hellnahcore.bounty;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.economy.CurrencyDefinition;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.message.MessageStatus;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/*
 * Player and Admin /bounty command supporting the Bounty Board dialog, placing bounties,
 * ActionBar Bounty Tracker activation, and administrative removal/reload.
 */
public final class BountyCommand implements BasicCommand {

    private final HellnahCore plugin;
    private final BountyManager manager;
    private final BountyDialogMenu dialogMenu;

    /*
     * Constructs the /bounty command handler.
     */
    public BountyCommand(@NotNull HellnahCore plugin,
                         @NotNull BountyManager manager,
                         @NotNull BountyDialogMenu dialogMenu) {
        this.plugin = plugin;
        this.manager = manager;
        this.dialogMenu = dialogMenu;
    }

    @Override
    public void execute(@NotNull CommandSourceStack source, @NotNull String[] args) {
        CommandSender sender = Objects.requireNonNull(source.getSender());
        if (!manager.isEnabled()) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING, "The Bounty system is currently disabled.");
            return;
        }
        if (args.length == 0) {
            if (!(sender instanceof Player player)) {
                sendList(Objects.requireNonNull(sender));
                return;
            }
            dialogMenu.openMain(player);
            return;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "set", "place", "add" -> {
                if (!(sender instanceof Player player)) {
                    plugin.getMessageService().sendKey(Objects.requireNonNull(sender), "general.only_players");
                    return;
                }
                if (args.length < 3) {
                    plugin.getMessageService().sendStatus(player, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/bounty set <player> <amount>"));
                    return;
                }
                double amount;
                try {
                    amount = Double.parseDouble(args[2].trim());
                } catch (NumberFormatException ex) {
                    plugin.getMessageService().sendKey(player, "general.invalid_input");
                    return;
                }
                Player online = Bukkit.getPlayerExact(args[1]);
                OfflinePlayer target = online != null ? online : Bukkit.getOfflinePlayer(args[1]);
                manager.placeBounty(player, target, amount);
            }
            case "track" -> {
                if (!(sender instanceof Player player)) {
                    plugin.getMessageService().sendKey(Objects.requireNonNull(sender), "general.only_players");
                    return;
                }
                if (args.length < 2) {
                    plugin.getMessageService().sendStatus(player, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/bounty track <player>"));
                    return;
                }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) {
                    plugin.getMessageService().sendKey(player, "general.player_not_found");
                    return;
                }
                manager.startTracker(player, target.getUniqueId());
            }
            case "stoptrack", "cancel" -> {
                if (!(sender instanceof Player player)) {
                    plugin.getMessageService().sendKey(Objects.requireNonNull(sender), "general.only_players");
                    return;
                }
                boolean stopped = manager.stopTracker(player.getUniqueId());
                plugin.getMessageService().sendStatus(player, MessageStatus.INFO,
                        stopped ? "Stopped your active Bounty Tracker." : "You do not have an active Bounty Tracker.");
            }
            case "list" -> sendList(sender);
            case "remove" -> {
                if (!plugin.getPermissionService().isAdminOrAbove(sender)) {
                    plugin.getMessageService().sendKey(sender, "general.no_permission");
                    return;
                }
                if (args.length < 2) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/bounty remove <player>"));
                    return;
                }
                Player online = Bukkit.getPlayerExact(args[1]);
                OfflinePlayer target = online != null ? online : Bukkit.getOfflinePlayer(args[1]);
                if (manager.removeBountyAdmin(target.getUniqueId())) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                            "Removed active bounty on " + MessageService.hl(MessageStatus.SUCCESS, args[1]) + ".");
                } else {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING, "No active bounty found on " + args[1] + ".");
                }
            }
            case "poster" -> {
                if (!plugin.getPermissionService().isAdminOrAbove(sender)) {
                    plugin.getMessageService().sendKey(sender, "general.no_permission");
                    return;
                }
                if (!(sender instanceof Player player)) {
                    plugin.getMessageService().sendKey(Objects.requireNonNull(sender), "general.only_players");
                    return;
                }
                if (args.length < 3) {
                    plugin.getMessageService().sendStatus(player, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/bounty poster <top <rank> | player <name>>"));
                    return;
                }
                String mode = args[1].toLowerCase(Locale.ROOT);
                BountyPosterManager posterMgr = plugin.getBountyPosterManager();
                if (mode.equals("top")) {
                    int rank;
                    try {
                        rank = Math.max(1, Math.min(50, Integer.parseInt(args[2].trim())));
                    } catch (NumberFormatException ex) {
                        plugin.getMessageService().sendKey(player, "general.invalid_input");
                        return;
                    }
                    org.bukkit.inventory.ItemStack poster = posterMgr.createTopPosterItem(player.getWorld(), rank);
                    player.getInventory().addItem(poster);
                    plugin.getMessageService().sendStatus(player, MessageStatus.SUCCESS,
                            "Given " + MessageService.hl(MessageStatus.SUCCESS, "Wanted Poster Top #" + rank)
                                    + ". Place in an Item Frame at spawn!");
                } else if (mode.equals("player")) {
                    Player online = Bukkit.getPlayerExact(args[2]);
                    OfflinePlayer target = online != null ? online : Bukkit.getOfflinePlayer(args[2]);
                    String targetName = target.getName() != null ? target.getName() : args[2];
                    BountyEntry entry = manager.getBounty(target.getUniqueId());
                    double amt = entry != null ? entry.getTotalAmount() : 0.0;
                    org.bukkit.inventory.ItemStack poster = posterMgr.createPlayerPosterItem(
                            player.getWorld(), target.getUniqueId(), targetName, amt);
                    player.getInventory().addItem(poster);
                    plugin.getMessageService().sendStatus(player, MessageStatus.SUCCESS,
                            "Given Wanted Poster for " + MessageService.hl(MessageStatus.SUCCESS, targetName) + ".");
                } else {
                    plugin.getMessageService().sendStatus(player, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/bounty poster <top <rank> | player <name>>"));
                }
            }
            case "reload" -> {
                if (!plugin.getPermissionService().isAdminOrAbove(sender)) {
                    plugin.getMessageService().sendKey(sender, "general.no_permission");
                    return;
                }
                manager.reload();
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Reloaded " + MessageService.hl(MessageStatus.SUCCESS, "bounty.yml") + ".");
            }
            default -> {
                if (sender instanceof Player player) {
                    dialogMenu.openMain(player);
                } else {
                    sendList(Objects.requireNonNull(sender));
                }
            }
        }
    }

    @Override
    public @NotNull Collection<String> suggest(@NotNull CommandSourceStack source, @NotNull String[] args) {
        CommandSender sender = source.getSender();
        boolean admin = plugin.getPermissionService().isAdminOrAbove(sender);
        if (args.length <= 1) {
            List<String> base = admin
                    ? List.of("set", "track", "stoptrack", "list", "poster", "remove", "reload")
                    : List.of("set", "track", "stoptrack", "list");
            String pfx = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
            return base.stream().filter(s -> s.startsWith(pfx)).toList();
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("poster") && admin) {
            if (args.length == 2) {
                String pfx = args[1].toLowerCase(Locale.ROOT);
                return List.of("top", "player").stream().filter(s -> s.startsWith(pfx)).toList();
            }
            if (args.length == 3) {
                if (args[1].equalsIgnoreCase("top")) {
                    return List.of("1", "2", "3", "4", "5");
                }
                if (args[1].equalsIgnoreCase("player")) {
                    String pfx = args[2].toLowerCase(Locale.ROOT);
                    List<String> names = new ArrayList<>();
                    for (Player p : Bukkit.getOnlinePlayers()) {
                        if (p.getName().toLowerCase(Locale.ROOT).startsWith(pfx)) {
                            names.add(p.getName());
                        }
                    }
                    return names;
                }
            }
            return List.of();
        }
        if (args.length == 2 && (sub.equals("set") || sub.equals("track") || sub.equals("remove"))) {
            String pfx = args[1].toLowerCase(Locale.ROOT);
            List<String> names = new ArrayList<>();
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase(Locale.ROOT).startsWith(pfx)) {
                    names.add(p.getName());
                }
            }
            return names;
        }
        if (args.length == 3 && sub.equals("set")) {
            return List.of("500", "1000", "5000", "10000");
        }
        return List.of();
    }

    private void sendList(@NotNull CommandSender sender) {
        List<BountyEntry> list = manager.getSortedBounties();
        if (list.isEmpty()) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.INFO, "No active bounties right now.");
            return;
        }
        CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
        StringBuilder sb = new StringBuilder("Active Bounties (" + list.size() + "):");
        int max = Math.min(10, list.size());
        for (int i = 0; i < max; i++) {
            BountyEntry e = list.get(i);
            sb.append("<newline>#").append(i + 1).append(" ")
                    .append(MessageService.hl(MessageStatus.INFO, e.getTargetName()))
                    .append(" - ").append(primary.format(e.getTotalAmount()));
        }
        plugin.getMessageService().sendStatus(sender, MessageStatus.INFO, sb.toString());
    }
}
