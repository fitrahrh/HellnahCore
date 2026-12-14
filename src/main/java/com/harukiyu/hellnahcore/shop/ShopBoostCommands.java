package com.harukiyu.hellnahcore.shop;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.database.PlayerData;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.message.MessageStatus;
import com.harukiyu.hellnahcore.util.TextUtil;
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

/*
 * Handles /shopboost, /sellboost, and /hellnah shopboost subcommands for both
 * players (status and BossBar toggle) and administrators/console (live boost CRUD).
 */
public final class ShopBoostCommands implements BasicCommand {

    private final HellnahCore plugin;

    /*
     * Constructs the shop boost command handler.
     */
    public ShopBoostCommands(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    /*
     * Executes /shopboost or /sellboost directly.
     */
    @Override
    public void execute(@NotNull CommandSourceStack source, @NotNull String[] args) {
        handle(source.getSender(), args);
    }

    /*
     * Provides tab-completion for /shopboost and /hellnah shopboost arguments.
     */
    @Override
    public @NotNull Collection<String> suggest(@NotNull CommandSourceStack source, @NotNull String[] args) {
        return suggestFor(source.getSender(), args);
    }

    /*
     * Routes shopboost arguments from either /shopboost or /hellnah shopboost.
     */
    public void handle(@NotNull CommandSender sender, @NotNull String[] args) {
        ShopBoostManager mgr = plugin.getShopBoostManager();
        if (args.length == 0 || args[0].equalsIgnoreCase("info")) {
            sendInfo(sender);
            return;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("bossbar")) {
            if (!(sender instanceof Player player)) {
                plugin.getMessageService().sendKey(sender, "general.only_players");
                return;
            }
            PlayerData data = plugin.getPlayerDataManager().getOrCreate(player);
            boolean next = !data.isBoostBossBarEnabled();
            data.setBoostBossBarEnabled(next);
            plugin.getPlayerDataManager().saveAsync(data);
            if (!next) {
                mgr.hideBossBar(player);
            }
            plugin.getMessageService().sendStatus(player, MessageStatus.CONFIRM,
                    "Shop Boost BossBar: " + MessageService.hl(MessageStatus.CONFIRM, next ? "ON" : "OFF") + ".");
            return;
        }

        if (!plugin.getPermissionService().isAdmin(sender)) {
            plugin.getMessageService().sendKey(sender, "general.no_permission");
            return;
        }

        switch (sub) {
            case "give" -> handleGive(sender, args);
            case "take", "clear" -> handleClear(sender, args);
            case "check" -> handleCheck(sender, args);
            case "start" -> handleStart(sender, args);
            case "create" -> handleCreate(sender, args);
            case "stop" -> handleStop(sender, args);
            case "toggle" -> handleToggle(sender, args);
            case "delete" -> handleDelete(sender, args);
            case "list" -> handleList(sender);
            case "setcap" -> handleSetCap(sender, args);
            default -> sendUsage(sender);
        }
    }

    /*
     * Sends active server and personal shop boost summary to the sender.
     */
    private void sendInfo(@NotNull CommandSender sender) {
        ShopBoostManager mgr = plugin.getShopBoostManager();
        double server = mgr.getHighestServerMultiplier("all");
        double personal = sender instanceof Player p ? mgr.getPlayerMultiplier(p.getUniqueId(), "all") : 1.0;
        double effective = ShopBoostManager.computeEffectiveMultiplier(server, personal, mgr.getMaxTotalMultiplier());
        String rem = sender instanceof Player p ? mgr.getPlayerBoostRemainingFormatted(p.getUniqueId()) : "0s";

        String body = "Active Shop Sell Boost Summary:<newline>"
                + "Server Boost: " + MessageService.hl(MessageStatus.INFO, ShopBoostManager.formatMult(server) + "x")
                + " | Personal Boost: " + MessageService.hl(MessageStatus.INFO, ShopBoostManager.formatMult(personal) + "x")
                + " (" + MessageService.hl(MessageStatus.INFO, rem) + ")<newline>"
                + "Effective Sell Multiplier: " + MessageService.hl(MessageStatus.INFO, ShopBoostManager.formatMult(effective) + "x")
                + " (Cap: " + MessageService.hl(MessageStatus.INFO, ShopBoostManager.formatMult(mgr.getMaxTotalMultiplier()) + "x") + ")";
        plugin.getMessageService().sendStatus(sender, MessageStatus.INFO, body);
    }

    /*
     * Grants a timed personal shop boost to an online or offline player (works from Console).
     */
    private void handleGive(@NotNull CommandSender sender, @NotNull String[] args) {
        if (args.length < 4) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                    "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah shopboost give <player> <multiplier> <duration> [category]"));
            return;
        }
        OfflinePlayer target = resolvePlayer(args[1]);
        if (target == null) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR,
                    "Player " + MessageService.hl(MessageStatus.ERROR, args[1]) + " was not found!");
            return;
        }
        double mult;
        try {
            mult = Double.parseDouble(args[2]);
        } catch (NumberFormatException e) {
            plugin.getMessageService().sendKey(sender, "general.invalid_input");
            return;
        }
        long seconds = TextUtil.parseDurationSeconds(args[3]);
        if (mult <= 1.0 || seconds <= 0L) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR,
                    "Multiplier must be > 1.0 and duration must be valid (e.g. 30m, 2h, 1d).");
            return;
        }
        String category = args.length >= 5 ? args[4] : "all";
        plugin.getShopBoostManager().givePlayerBoost(target.getUniqueId(), mult, seconds, category);
        String name = target.getName() != null ? target.getName() : args[1];

        plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                "Granted " + MessageService.hl(MessageStatus.SUCCESS, ShopBoostManager.formatMult(mult) + "x")
                        + " Shop Boost to " + MessageService.hl(MessageStatus.SUCCESS, name)
                        + " for " + MessageService.hl(MessageStatus.SUCCESS, TextUtil.formatDuration(seconds))
                        + " (" + MessageService.hl(MessageStatus.SUCCESS, category) + ").");

        Player online = target.getPlayer();
        if (online != null && online.isOnline()) {
            double eff = plugin.getShopBoostManager().getEffectiveMultiplier(online.getUniqueId(), category);
            plugin.getMessageService().sendStatus(online, MessageStatus.SUCCESS,
                    "You received a " + MessageService.hl(MessageStatus.SUCCESS, ShopBoostManager.formatMult(mult) + "x")
                            + " Personal Shop Boost for " + MessageService.hl(MessageStatus.SUCCESS, TextUtil.formatDuration(seconds))
                            + "! Combined Sell Boost: " + MessageService.hl(MessageStatus.SUCCESS, ShopBoostManager.formatMult(eff) + "x") + ".");
        }
    }

    /*
     * Clears all active personal shop boosts for a target player.
     */
    private void handleClear(@NotNull CommandSender sender, @NotNull String[] args) {
        if (args.length < 2) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                    "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah shopboost clear <player>"));
            return;
        }
        OfflinePlayer target = resolvePlayer(args[1]);
        if (target == null) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR,
                    "Player " + MessageService.hl(MessageStatus.ERROR, args[1]) + " was not found!");
            return;
        }
        int cleared = plugin.getShopBoostManager().clearPlayerBoosts(target.getUniqueId());
        String name = target.getName() != null ? target.getName() : args[1];
        plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                "Cleared " + MessageService.hl(MessageStatus.WARNING, String.valueOf(cleared))
                        + " personal shop boost(s) from " + MessageService.hl(MessageStatus.WARNING, name) + ".");
    }

    /*
     * Displays active personal and combined boosts for a target player.
     */
    private void handleCheck(@NotNull CommandSender sender, @NotNull String[] args) {
        if (args.length < 2) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                    "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah shopboost check <player>"));
            return;
        }
        OfflinePlayer target = resolvePlayer(args[1]);
        if (target == null) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR,
                    "Player " + MessageService.hl(MessageStatus.ERROR, args[1]) + " was not found!");
            return;
        }
        ShopBoostManager mgr = plugin.getShopBoostManager();
        double personal = mgr.getPlayerMultiplier(target.getUniqueId(), "all");
        double effective = mgr.getEffectiveMultiplier(target.getUniqueId(), "all");
        String rem = mgr.getPlayerBoostRemainingFormatted(target.getUniqueId());
        String name = target.getName() != null ? target.getName() : args[1];
        plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                "Player " + MessageService.hl(MessageStatus.INFO, name)
                        + ": Personal " + MessageService.hl(MessageStatus.INFO, ShopBoostManager.formatMult(personal) + "x")
                        + " (" + MessageService.hl(MessageStatus.INFO, rem) + ")"
                        + ", Effective " + MessageService.hl(MessageStatus.INFO, ShopBoostManager.formatMult(effective) + "x") + ".");
    }

    /*
     * Starts an instant server-wide shop boost event.
     */
    private void handleStart(@NotNull CommandSender sender, @NotNull String[] args) {
        if (args.length < 4) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                    "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah shopboost start <id> <multiplier> <duration> [category]"));
            return;
        }
        double mult;
        try {
            mult = Double.parseDouble(args[2]);
        } catch (NumberFormatException e) {
            plugin.getMessageService().sendKey(sender, "general.invalid_input");
            return;
        }
        long seconds = TextUtil.parseDurationSeconds(args[3]);
        if (mult <= 1.0 || seconds <= 0L) {
            plugin.getMessageService().sendKey(sender, "general.invalid_input");
            return;
        }
        String category = args.length >= 5 ? args[4] : "all";
        ShopBoostEvent ev = plugin.getShopBoostManager().startInstantEvent(args[1], mult, seconds, category);
        plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                "Started instant server boost " + MessageService.hl(MessageStatus.SUCCESS, ev.getId())
                        + " (" + MessageService.hl(MessageStatus.SUCCESS, ShopBoostManager.formatMult(ev.getMultiplier()) + "x")
                        + ") for " + MessageService.hl(MessageStatus.SUCCESS, TextUtil.formatDuration(seconds)) + ".");
    }

    /*
     * Creates a recurring scheduled server shop boost event.
     */
    private void handleCreate(@NotNull CommandSender sender, @NotNull String[] args) {
        if (args.length < 6) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                    "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah shopboost create <id> <mult> <HH:mm> <HH:mm> <DAYS|ALL> [category]"));
            return;
        }
        double mult;
        try {
            mult = Double.parseDouble(args[2]);
        } catch (NumberFormatException e) {
            plugin.getMessageService().sendKey(sender, "general.invalid_input");
            return;
        }
        String category = args.length >= 7 ? args[6] : "all";
        ShopBoostEvent ev = plugin.getShopBoostManager().createScheduledEvent(args[1], mult, args[3], args[4], args[5], category);
        if (ev == null) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR,
                    "Invalid time format! Use HH:mm (e.g. 12:00 18:00).");
            return;
        }
        plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                "Created scheduled shop boost " + MessageService.hl(MessageStatus.SUCCESS, ev.getId())
                        + " (" + MessageService.hl(MessageStatus.SUCCESS, ShopBoostManager.formatMult(ev.getMultiplier()) + "x") + ").");
    }

    /*
     * Stops an active server boost event.
     */
    private void handleStop(@NotNull CommandSender sender, @NotNull String[] args) {
        if (args.length < 2) {
            plugin.getMessageService().sendKey(sender, "general.invalid_input");
            return;
        }
        if (plugin.getShopBoostManager().stopEvent(args[1])) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                    "Stopped server boost event " + MessageService.hl(MessageStatus.WARNING, args[1]) + ".");
        } else {
            plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR,
                    "Boost event " + MessageService.hl(MessageStatus.ERROR, args[1]) + " was not found.");
        }
    }

    /*
     * Toggles a configured server boost event on or off.
     */
    private void handleToggle(@NotNull CommandSender sender, @NotNull String[] args) {
        if (args.length < 2) {
            plugin.getMessageService().sendKey(sender, "general.invalid_input");
            return;
        }
        Boolean next = plugin.getShopBoostManager().toggleEvent(args[1]);
        if (next == null) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR,
                    "Boost event " + MessageService.hl(MessageStatus.ERROR, args[1]) + " was not found.");
            return;
        }
        plugin.getMessageService().sendStatus(sender, MessageStatus.CONFIRM,
                "Boost event " + MessageService.hl(MessageStatus.CONFIRM, args[1])
                        + " is now " + MessageService.hl(MessageStatus.CONFIRM, next ? "ENABLED" : "DISABLED") + ".");
    }

    /*
     * Permanently deletes a configured server boost event.
     */
    private void handleDelete(@NotNull CommandSender sender, @NotNull String[] args) {
        if (args.length < 2) {
            plugin.getMessageService().sendKey(sender, "general.invalid_input");
            return;
        }
        if (plugin.getShopBoostManager().deleteEvent(args[1])) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                    "Deleted boost event " + MessageService.hl(MessageStatus.WARNING, args[1]) + ".");
        } else {
            plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR,
                    "Boost event " + MessageService.hl(MessageStatus.ERROR, args[1]) + " was not found.");
        }
    }

    /*
     * Lists all configured server boost events.
     */
    private void handleList(@NotNull CommandSender sender) {
        Collection<ShopBoostEvent> events = plugin.getShopBoostManager().getEvents();
        if (events.isEmpty()) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.INFO, "No server shop boost events configured.");
            return;
        }
        StringBuilder sb = new StringBuilder("Configured Server Shop Boost Events:");
        for (ShopBoostEvent ev : events) {
            sb.append("<newline>- ")
                    .append(MessageService.hl(MessageStatus.INFO, ev.getId()))
                    .append(" [").append(ev.getType()).append(", ")
                    .append(ShopBoostManager.formatMult(ev.getMultiplier())).append("x, ")
                    .append(ev.isEnabled() ? "ON" : "OFF").append("]");
        }
        plugin.getMessageService().sendStatus(sender, MessageStatus.INFO, sb.toString());
    }

    /*
     * Updates the combined maximum multiplier cap in shop_boosts.yml.
     */
    private void handleSetCap(@NotNull CommandSender sender, @NotNull String[] args) {
        if (args.length < 2) {
            plugin.getMessageService().sendKey(sender, "general.invalid_input");
            return;
        }
        try {
            double cap = Double.parseDouble(args[1]);
            plugin.getShopBoostManager().setMaxTotalMultiplier(cap);
            plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                    "Max combined Shop Boost cap set to "
                            + MessageService.hl(MessageStatus.SUCCESS, ShopBoostManager.formatMult(cap) + "x") + ".");
        } catch (NumberFormatException e) {
            plugin.getMessageService().sendKey(sender, "general.invalid_input");
        }
    }

    /*
     * Sends formatted shopboost admin usage hints.
     */
    private void sendUsage(@NotNull CommandSender sender) {
        plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                "Shop Boost Commands:<newline>"
                        + "- " + MessageService.hl(MessageStatus.INFO, "/shopboost info | bossbar") + "<newline>"
                        + "- " + MessageService.hl(MessageStatus.INFO, "/hellnah shopboost give|clear|check <player> ...") + "<newline>"
                        + "- " + MessageService.hl(MessageStatus.INFO, "/hellnah shopboost start|create|stop|toggle|delete|list|setcap"));
    }

    /*
     * Resolves an online or cached offline player safely by name.
     */
    private OfflinePlayer resolvePlayer(@NotNull String name) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) {
            return online;
        }
        OfflinePlayer cached = Bukkit.getOfflinePlayerIfCached(name);
        return cached != null ? cached : Bukkit.getOfflinePlayer(name);
    }

    /*
     * Computes tab-completion suggestions for shopboost subcommands.
     */
    public @NotNull List<String> suggestFor(@NotNull CommandSender sender, @NotNull String[] args) {
        if (args.length <= 1) {
            String prefix = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
            List<String> opts = new ArrayList<>(List.of("info", "bossbar"));
            if (plugin.getPermissionService().isAdmin(sender)) {
                opts.addAll(List.of("give", "take", "clear", "check", "start", "create", "stop", "toggle", "delete", "list", "setcap"));
            }
            return opts.stream().filter(s -> s.startsWith(prefix)).toList();
        }
        if (args.length == 2 && plugin.getPermissionService().isAdmin(sender)) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            String prefix = args[1].toLowerCase(Locale.ROOT);
            if (sub.equals("give") || sub.equals("take") || sub.equals("clear") || sub.equals("check")) {
                return Bukkit.getOnlinePlayers().stream().map(Player::getName)
                        .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(prefix)).toList();
            }
            if (sub.equals("stop") || sub.equals("toggle") || sub.equals("delete")) {
                return plugin.getShopBoostManager().getEvents().stream().map(ShopBoostEvent::getId)
                        .filter(id -> id.startsWith(prefix)).toList();
            }
        }
        return List.of();
    }
}
