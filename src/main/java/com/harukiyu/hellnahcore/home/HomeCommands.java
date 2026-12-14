package com.harukiyu.hellnahcore.home;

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
 * Brigadier command handlers for /home, /sethome, /delhome, and dynamic /homelimit.
 */
public final class HomeCommands {

    /*
     * Prevents instantiation of container class.
     */
    private HomeCommands() {
    }

    /*
     * Handler for /home [name] opening Native Dialog / Bedrock Form or teleporting directly.
     */
    public static final class HomeCmd implements BasicCommand {

        private final HellnahCore plugin;

        /*
         * Creates the /home command handler.
         */
        public HomeCmd(@NotNull HellnahCore plugin) {
            this.plugin = plugin;
        }

        @Override
        public void execute(@NotNull CommandSourceStack stack, @NotNull String[] args) {
            if (!(stack.getSender() instanceof Player player)) {
                plugin.getMessageService().sendKey(stack.getSender(), "general.only_players");
                return;
            }
            if (args.length == 0) {
                plugin.getHomeDialogMenu().openMain(player);
                return;
            }
            plugin.getHomeManager().teleportToHome(player, args[0]);
        }

        @Override
        public @NotNull Collection<String> suggest(@NotNull CommandSourceStack stack, @NotNull String[] args) {
            if (!(stack.getSender() instanceof Player player) || args.length > 1) {
                return List.of();
            }
            String pfx = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
            return plugin.getHomeManager().getHomes(player.getUniqueId()).stream()
                    .map(Home::getName)
                    .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(pfx))
                    .toList();
        }
    }

    /*
     * Handler for /sethome [name] saving directly or opening the Create Home input dialog.
     */
    public static final class SetHomeCmd implements BasicCommand {

        private final HellnahCore plugin;

        /*
         * Creates the /sethome command handler.
         */
        public SetHomeCmd(@NotNull HellnahCore plugin) {
            this.plugin = plugin;
        }

        @Override
        public void execute(@NotNull CommandSourceStack stack, @NotNull String[] args) {
            if (!(stack.getSender() instanceof Player player)) {
                plugin.getMessageService().sendKey(stack.getSender(), "general.only_players");
                return;
            }
            if (args.length == 0) {
                plugin.getHomeDialogMenu().openCreateInput(player);
                return;
            }
            String name = args[0].trim();
            HomeManager.SetResult res = plugin.getHomeManager().setHome(player, name);
            switch (res) {
                case SUCCESS -> plugin.getMessageService().sendKey(player, "home.saved",
                        Placeholder.unparsed("home", name));
                case LIMIT_REACHED -> plugin.getMessageService().sendKey(player, "home.limit_reached",
                        Placeholder.unparsed("limit", String.valueOf(plugin.getHomeManager().getMaxHomes(player.getUniqueId()))));
                case INVALID_NAME -> plugin.getMessageService().sendKey(player, "home.invalid_name");
            }
        }
    }

    /*
     * Handler for /delhome [name].
     */
    public static final class DelHomeCmd implements BasicCommand {

        private final HellnahCore plugin;

        /*
         * Creates the /delhome command handler.
         */
        public DelHomeCmd(@NotNull HellnahCore plugin) {
            this.plugin = plugin;
        }

        @Override
        public void execute(@NotNull CommandSourceStack stack, @NotNull String[] args) {
            if (!(stack.getSender() instanceof Player player)) {
                plugin.getMessageService().sendKey(stack.getSender(), "general.only_players");
                return;
            }
            if (args.length == 0) {
                plugin.getHomeDialogMenu().openMain(player);
                return;
            }
            if (plugin.getHomeManager().deleteHome(player, args[0])) {
                plugin.getMessageService().sendKey(player, "home.deleted",
                        Placeholder.unparsed("home", args[0]));
            } else {
                plugin.getMessageService().sendKey(player, "home.not_found",
                        Placeholder.unparsed("home", args[0]));
            }
        }

        @Override
        public @NotNull Collection<String> suggest(@NotNull CommandSourceStack stack, @NotNull String[] args) {
            if (!(stack.getSender() instanceof Player player) || args.length > 1) {
                return List.of();
            }
            String pfx = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
            return plugin.getHomeManager().getHomes(player.getUniqueId()).stream()
                    .map(Home::getName)
                    .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(pfx))
                    .toList();
        }
    }

    /*
     * Handler for dynamic /homelimit (self check or admin/console give/take/set/check).
     */
    public static final class HomeLimitCmd implements BasicCommand {

        private final HellnahCore plugin;

        /*
         * Creates the /homelimit command handler.
         */
        public HomeLimitCmd(@NotNull HellnahCore plugin) {
            this.plugin = plugin;
        }

        @Override
        public void execute(@NotNull CommandSourceStack stack, @NotNull String[] args) {
            handleHomeLimit(stack.getSender(), args);
        }

        @Override
        public @NotNull Collection<String> suggest(@NotNull CommandSourceStack stack, @NotNull String[] args) {
            return suggestHomeLimit(stack.getSender(), args);
        }

        /*
         * Executes /homelimit from either /homelimit or /hellnah homelimit.
         */
        public void handleHomeLimit(@NotNull CommandSender sender, @NotNull String[] args) {
            if (args.length == 0) {
                if (!(sender instanceof Player player)) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                            "Usage: " + MessageService.hl(MessageStatus.INFO, "/homelimit <give|take|set|check> <player> [amount]"));
                    return;
                }
                sendQuotaSummary(sender, player.getUniqueId(), player.getName());
                return;
            }
            if (!plugin.getPermissionService().isAdminOrAbove(sender)) {
                plugin.getMessageService().sendKey(sender, "general.no_permission");
                return;
            }
            String action = args[0].toLowerCase(Locale.ROOT);
            if (args.length < 2) {
                plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                        "Usage: " + MessageService.hl(MessageStatus.INFO, "/homelimit <give|take|set|check> <player> [amount]"));
                return;
            }
            UUID targetUuid = plugin.getPlayerDataManager().findUuidByName(args[1]);
            if (targetUuid == null) {
                plugin.getMessageService().sendKey(sender, "general.player_not_found",
                        Placeholder.unparsed("player", args[1]));
                return;
            }
            PlayerData data = plugin.getPlayerDataManager().getData(targetUuid);
            if (action.equals("check")) {
                sendQuotaSummary(sender, targetUuid, data.getUsername());
                return;
            }
            if (args.length < 3) {
                plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                        "Usage: " + MessageService.hl(MessageStatus.INFO, "/homelimit " + action + " <player> <amount>"));
                return;
            }
            int amt;
            try {
                amt = Integer.parseInt(args[2]);
                if (amt < 0) {
                    throw new NumberFormatException();
                }
            } catch (NumberFormatException ex) {
                plugin.getMessageService().sendKey(sender, "general.invalid_input");
                return;
            }
            switch (action) {
                case "give", "add" -> data.setExtraHomes(data.getExtraHomes() + amt);
                case "take", "remove" -> data.setExtraHomes(Math.max(0, data.getExtraHomes() - amt));
                case "set" -> data.setExtraHomes(amt);
                default -> {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
            }
            plugin.getPlayerDataManager().saveAsync(data);
            plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                    "Updated extra home slots for " + MessageService.hl(MessageStatus.SUCCESS, data.getUsername())
                            + " -> Extra: " + MessageService.hl(MessageStatus.SUCCESS, String.valueOf(data.getExtraHomes()))
                            + " (Total Max: " + MessageService.hl(MessageStatus.SUCCESS, String.valueOf(plugin.getHomeManager().getMaxHomes(targetUuid))) + ").");
        }

        /*
         * Provides tab-completion for /homelimit admin subcommands.
         */
        public @NotNull Collection<String> suggestHomeLimit(@NotNull CommandSender sender, @NotNull String[] args) {
            if (!plugin.getPermissionService().isAdminOrAbove(sender)) {
                return List.of();
            }
            if (args.length <= 1) {
                String pfx = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
                return List.of("give", "take", "set", "check").stream().filter(s -> s.startsWith(pfx)).toList();
            }
            if (args.length == 2) {
                String pfx = args[1].toLowerCase(Locale.ROOT);
                return Bukkit.getOnlinePlayers().stream().map(Player::getName)
                        .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(pfx)).toList();
            }
            return List.of();
        }

        /*
         * Displays a player's home slot breakdown.
         */
        private void sendQuotaSummary(@NotNull CommandSender sender, @NotNull UUID uuid, @NotNull String name) {
            int base = plugin.getHomeManager().getBaseQuota(uuid);
            int extra = plugin.getPlayerDataManager().getData(uuid).getExtraHomes();
            int used = plugin.getHomeManager().getHomes(uuid).size();
            int total = base + extra;
            plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                    "Home Quota (" + MessageService.hl(MessageStatus.INFO, name) + "): Used "
                            + MessageService.hl(MessageStatus.INFO, used + "/" + total)
                            + " (Base: " + MessageService.hl(MessageStatus.INFO, String.valueOf(base))
                            + ", Extra: " + MessageService.hl(MessageStatus.INFO, String.valueOf(extra)) + ")");
        }
    }
}
