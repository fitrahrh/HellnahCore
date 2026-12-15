package com.harukiyu.hellnahcore.economy;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.database.PlayerData;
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
 * Brigadier command handlers for /balance (/bal, /money), /pay, /eco, and /hellnah currency.
 */
public final class EconomyCommands {

    /*
     * Prevents instantiation of container class.
     */
    private EconomyCommands() {
    }

    /*
     * Handler for /balance (/bal, /money).
     */
    public static final class BalanceCmd implements BasicCommand {

        private final HellnahCore plugin;

        /*
         * Creates the /balance command handler.
         */
        public BalanceCmd(@NotNull HellnahCore plugin) {
            this.plugin = plugin;
        }

        @Override
        public void execute(@NotNull CommandSourceStack stack, @NotNull String[] args) {
            if (!(stack.getSender() instanceof Player player)) {
                plugin.getMessageService().sendKey(stack.getSender(), "general.only_players");
                return;
            }
            EconomyManager eco = plugin.getEconomyManager();
            if (args.length == 0) {
                StringBuilder sb = new StringBuilder("<bold>Your Balances:</bold>");
                for (CurrencyDefinition cur : eco.getCurrencies()) {
                    double bal = eco.getBalance(player.getUniqueId(), cur.id());
                    sb.append("<newline>- ").append(cur.displayName()).append(": ")
                            .append(MessageService.hl(MessageStatus.INFO, cur.format(bal)));
                }
                plugin.getMessageService().sendStatus(player, MessageStatus.INFO, sb.toString());
                return;
            }
            CurrencyDefinition cur = eco.getCurrency(args[0]);
            if (cur == null) {
                plugin.getMessageService().sendStatus(player, MessageStatus.ERROR,
                        "Currency " + MessageService.hl(MessageStatus.ERROR, args[0]) + " does not exist!");
                return;
            }
            double bal = eco.getBalance(player.getUniqueId(), cur.id());
            plugin.getMessageService().sendStatus(player, MessageStatus.INFO,
                    cur.displayName() + " Balance: " + MessageService.hl(MessageStatus.INFO, cur.format(bal)));
        }

        @Override
        public @NotNull Collection<String> suggest(@NotNull CommandSourceStack stack, @NotNull String[] args) {
            if (args.length > 1) {
                return List.of();
            }
            String pfx = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
            return plugin.getEconomyManager().getCurrencies().stream()
                    .map(CurrencyDefinition::id)
                    .filter(id -> id.startsWith(pfx))
                    .toList();
        }
    }

    /*
     * Handler for /pay <player> <amount> [currency].
     */
    public static final class PayCmd implements BasicCommand {

        private final HellnahCore plugin;

        /*
         * Creates the /pay command handler.
         */
        public PayCmd(@NotNull HellnahCore plugin) {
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
                        "Usage: " + MessageService.hl(MessageStatus.INFO, "/pay <player> <amount> [currency]"));
                return;
            }
            Player target = Bukkit.getPlayerExact(args[0]);
            if (target == null || !plugin.getVanishManager().canSee(player, target)) {
                plugin.getMessageService().sendKey(player, "general.player_not_found",
                        Placeholder.unparsed("player", args[0]));
                return;
            }
            if (target.getUniqueId().equals(player.getUniqueId())) {
                plugin.getMessageService().sendKey(player, "general.cannot_target_self");
                return;
            }
            PlayerData targetData = plugin.getPlayerDataManager().getData(target);
            if (!targetData.isAllowPayments()) {
                plugin.getMessageService().sendKey(player, "economy.pay_disabled_target",
                        Placeholder.unparsed("target", target.getName()));
                return;
            }
            EconomyManager eco = plugin.getEconomyManager();
            CurrencyDefinition cur = args.length >= 3 ? eco.getCurrency(args[2]) : eco.getPrimaryCurrency();
            if (cur == null) {
                plugin.getMessageService().sendStatus(player, MessageStatus.ERROR,
                        "Unknown currency " + MessageService.hl(MessageStatus.ERROR, args[2]) + "!");
                return;
            }
            if (!cur.payable()) {
                plugin.getMessageService().sendStatus(player, MessageStatus.ERROR,
                        "Currency " + MessageService.hl(MessageStatus.ERROR, cur.displayName()) + " cannot be transferred.");
                return;
            }
            double amount;
            try {
                amount = cur.normalize(Double.parseDouble(args[1]));
                if (amount <= 0.0) {
                    throw new NumberFormatException();
                }
            } catch (NumberFormatException ex) {
                plugin.getMessageService().sendKey(player, "general.invalid_input");
                return;
            }
            if (!eco.transfer(player.getUniqueId(), player.getName(), target.getUniqueId(), target.getName(), cur.id(), amount)) {
                plugin.getMessageService().sendStatus(player, MessageStatus.ERROR,
                        "Insufficient " + MessageService.hl(MessageStatus.ERROR, cur.displayName()) + " balance!");
                return;
            }
            String formatted = cur.format(amount);
            plugin.getMessageService().sendKey(player, "economy.pay_sent",
                    Placeholder.unparsed("amount", formatted),
                    Placeholder.unparsed("target", target.getName()));
            if (targetData.isPayAlertsEnabled()) {
                plugin.getMessageService().sendKey(target, "economy.pay_received",
                        Placeholder.unparsed("amount", formatted),
                        Placeholder.unparsed("sender", player.getName()));
            }
        }

        @Override
        public @NotNull Collection<String> suggest(@NotNull CommandSourceStack stack, @NotNull String[] args) {
            if (args.length <= 1) {
                String pfx = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
                return Bukkit.getOnlinePlayers().stream()
                        .filter(p -> plugin.getVanishManager().canSee(stack.getSender(), p))
                        .map(Player::getName)
                        .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(pfx))
                        .toList();
            }
            if (args.length == 3) {
                String pfx = args[2].toLowerCase(Locale.ROOT);
                return plugin.getEconomyManager().getCurrencies().stream()
                        .filter(CurrencyDefinition::payable)
                        .map(CurrencyDefinition::id)
                        .filter(id -> id.startsWith(pfx))
                        .toList();
            }
            return List.of();
        }
    }

    /*
     * Handler for /eco <give|take|set|reset> <player> <amount> [currency] (group.admin+ & Console).
     */
    public static final class EcoCmd implements BasicCommand {

        private final HellnahCore plugin;

        /*
         * Creates the /eco admin command handler.
         */
        public EcoCmd(@NotNull HellnahCore plugin) {
            this.plugin = plugin;
        }

        @Override
        public void execute(@NotNull CommandSourceStack stack, @NotNull String[] args) {
            handleEco(stack.getSender(), args);
        }

        @Override
        public @NotNull Collection<String> suggest(@NotNull CommandSourceStack stack, @NotNull String[] args) {
            return suggestEco(stack.getSender(), args);
        }

        /*
         * Executes economy admin actions from either /eco or /hellnah eco.
         */
        public void handleEco(@NotNull CommandSender sender, @NotNull String[] args) {
            if (!plugin.getPermissionService().isAdminOrAbove(sender)) {
                plugin.getMessageService().sendKey(sender, "general.no_permission");
                return;
            }
            if (args.length < 2) {
                plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                        "Usage: " + MessageService.hl(MessageStatus.INFO, "/eco <give|take|set|reset> <player> [amount] [currency]"));
                return;
            }
            String action = args[0].toLowerCase(Locale.ROOT);
            UUID targetUuid = plugin.getPlayerDataManager().findUuidByName(args[1]);
            if (targetUuid == null) {
                plugin.getMessageService().sendKey(sender, "general.player_not_found",
                        Placeholder.unparsed("player", args[1]));
                return;
            }
            String targetName = plugin.getPlayerDataManager().getData(targetUuid).getUsername();
            EconomyManager eco = plugin.getEconomyManager();

            if (action.equals("reset")) {
                CurrencyDefinition cur = args.length >= 3 ? eco.getCurrency(args[2]) : eco.getPrimaryCurrency();
                if (cur == null) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "Unknown currency.");
                    return;
                }
                eco.setBalance(targetUuid, targetName, cur.id(), cur.startingBalance());
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Reset " + MessageService.hl(MessageStatus.SUCCESS, targetName) + "'s "
                                + MessageService.hl(MessageStatus.SUCCESS, cur.displayName()) + " to "
                                + MessageService.hl(MessageStatus.SUCCESS, cur.format(cur.startingBalance())) + ".");
                return;
            }

            if (args.length < 3) {
                plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                        "Usage: " + MessageService.hl(MessageStatus.INFO, "/eco " + action + " <player> <amount> [currency]"));
                return;
            }
            CurrencyDefinition cur = args.length >= 4 ? eco.getCurrency(args[3]) : eco.getPrimaryCurrency();
            if (cur == null) {
                plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "Unknown currency.");
                return;
            }
            double amount;
            try {
                amount = Double.parseDouble(args[2]);
                if (amount < 0.0 || Double.isNaN(amount) || Double.isInfinite(amount)) {
                    throw new NumberFormatException();
                }
            } catch (NumberFormatException ex) {
                plugin.getMessageService().sendKey(sender, "general.invalid_input");
                return;
            }

            switch (action) {
                case "give", "add" -> eco.deposit(targetUuid, targetName, cur.id(), amount);
                case "take", "remove" -> eco.withdraw(targetUuid, targetName, cur.id(), amount);
                case "set" -> eco.setBalance(targetUuid, targetName, cur.id(), amount);
                default -> {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "Unknown action: " + action);
                    return;
                }
            }
            double updated = eco.getBalance(targetUuid, cur.id());
            plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                    "Updated " + MessageService.hl(MessageStatus.SUCCESS, targetName) + "'s "
                            + MessageService.hl(MessageStatus.SUCCESS, cur.displayName()) + " to "
                            + MessageService.hl(MessageStatus.SUCCESS, cur.format(updated)) + ".");
        }

        /*
         * Provides tab-completion for /eco subcommands.
         */
        public @NotNull Collection<String> suggestEco(@NotNull CommandSender sender, @NotNull String[] args) {
            if (!plugin.getPermissionService().isAdminOrAbove(sender)) {
                return List.of();
            }
            if (args.length <= 1) {
                String pfx = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
                return List.of("give", "take", "set", "reset").stream().filter(s -> s.startsWith(pfx)).toList();
            }
            if (args.length == 2) {
                String pfx = args[1].toLowerCase(Locale.ROOT);
                return Bukkit.getOnlinePlayers().stream().map(Player::getName)
                        .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(pfx)).toList();
            }
            if (args.length == 4 || (args.length == 3 && args[0].equalsIgnoreCase("reset"))) {
                String pfx = args[args.length - 1].toLowerCase(Locale.ROOT);
                return plugin.getEconomyManager().getCurrencies().stream()
                        .map(CurrencyDefinition::id).filter(id -> id.startsWith(pfx)).toList();
            }
            return List.of();
        }
    }

    /*
     * Handles /hellnah currency <create|delete|list|info> from In-Game or Console.
     */
    public static void handleCurrencyAdmin(@NotNull HellnahCore plugin, @NotNull CommandSender sender, @NotNull String[] args) {
        if (!plugin.getPermissionService().isAdminOrAbove(sender)) {
            plugin.getMessageService().sendKey(sender, "general.no_permission");
            return;
        }
        EconomyManager eco = plugin.getEconomyManager();
        if (args.length == 0 || args[0].equalsIgnoreCase("list")) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.INFO, "<bold>Registered Currencies:</bold>");
            for (CurrencyDefinition cur : eco.getCurrencies()) {
                plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                        "- " + MessageService.hl(MessageStatus.INFO, cur.id()) + " (" + cur.displayName()
                                + ", symbol: " + cur.symbol() + (cur.vaultPrimary() ? ", Vault Primary" : "") + ")");
            }
            return;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "create" -> {
                if (args.length < 4) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                            "Usage: " + MessageService.hl(MessageStatus.INFO, "/hellnah currency create <id> <name> <symbol> [start_balance]"));
                    return;
                }
                double start = 0.0;
                if (args.length >= 5) {
                    try {
                        start = Math.max(0.0, Double.parseDouble(args[4]));
                    } catch (NumberFormatException ignored) {
                    }
                }
                if (eco.createCurrency(args[1], args[2], args[3], start)) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                            "Created currency " + MessageService.hl(MessageStatus.SUCCESS, args[1].toLowerCase(Locale.ROOT)) + " and saved to currencies.yml!");
                } else {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR,
                            "Currency ID invalid or already exists!");
                }
            }
            case "delete" -> {
                if (args.length < 2) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                            "Usage: " + MessageService.hl(MessageStatus.INFO, "/hellnah currency delete <id>"));
                    return;
                }
                if (eco.deleteCurrency(args[1])) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Deleted custom currency " + MessageService.hl(MessageStatus.WARNING, args[1]) + ".");
                } else {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR,
                            "Cannot delete primary Vault currency or unknown currency ID.");
                }
            }
            case "info" -> {
                if (args.length < 2) {
                    return;
                }
                CurrencyDefinition cur = eco.getCurrency(args[1]);
                if (cur == null) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "Unknown currency.");
                    return;
                }
                plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                        "Currency " + MessageService.hl(MessageStatus.INFO, cur.id())
                                + " | Name: " + MessageService.hl(MessageStatus.INFO, cur.displayName())
                                + " | Symbol: " + MessageService.hl(MessageStatus.INFO, cur.symbol())
                                + " | Start: " + MessageService.hl(MessageStatus.INFO, cur.format(cur.startingBalance())));
            }
            default -> plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                    "Usage: " + MessageService.hl(MessageStatus.INFO, "/hellnah currency <create|delete|list|info>"));
        }
    }
}
