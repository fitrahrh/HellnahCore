package com.harukiyu.hellnahcore.survival;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.message.MessageStatus;
import com.harukiyu.hellnahcore.permission.RankGroup;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.MenuType;
import org.jetbrains.annotations.NotNull;

import java.util.Collection;
import java.util.List;
import java.util.Locale;

/*
 * Handles core Essentials utility commands: /gm (/gamemode, /gmc, /gms, /gmsp, /gma),
 * /fly, /speed, /feed, /heal, /afk, /craft, /ec, and /redeem.
 */
public final class CoreUtilityCommands {

    private final HellnahCore plugin;

    /*
     * Constructs core utility command handlers bound to HellnahCore.
     */
    public CoreUtilityCommands(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    /*
     * Creates the /gm and /gamemode command handler supporting survival, creative, spectator, and adventure.
     */
    public @NotNull BasicCommand gamemodeCommand() {
        return new BasicCommand() {
            @Override
            public void execute(@NotNull CommandSourceStack source, @NotNull String[] args) {
                if (!plugin.getPermissionService().isAdmin(source.getSender())) {
                    plugin.getMessageService().sendKey(source.getSender(), "general.no_permission");
                    return;
                }
                if (args.length < 1) {
                    plugin.getMessageService().sendStatus(source.getSender(), MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/gm <s|c|sp|a> [player]"));
                    return;
                }
                GameMode mode = parseGameMode(args[0]);
                if (mode == null) {
                    plugin.getMessageService().sendKey(source.getSender(), "general.invalid_input");
                    return;
                }
                applyGameMode(source.getSender(), mode, args.length >= 2 ? args[1] : null);
            }

            @Override
            public @NotNull Collection<String> suggest(@NotNull CommandSourceStack source, @NotNull String[] args) {
                if (args.length <= 1) {
                    String prefix = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
                    return List.of("survival", "creative", "spectator", "adventure")
                            .stream().filter(s -> s.startsWith(prefix)).toList();
                }
                if (args.length == 2) {
                    return onlineNames(args[1]);
                }
                return List.of();
            }
        };
    }

    /*
     * Creates a shortcut gamemode command handler (/gmc, /gms, /gmsp, /gma).
     */
    public @NotNull BasicCommand fixedGamemodeCommand(@NotNull GameMode mode) {
        return new BasicCommand() {
            @Override
            public void execute(@NotNull CommandSourceStack source, @NotNull String[] args) {
                if (!plugin.getPermissionService().isAdmin(source.getSender())) {
                    plugin.getMessageService().sendKey(source.getSender(), "general.no_permission");
                    return;
                }
                applyGameMode(source.getSender(), mode, args.length >= 1 ? args[0] : null);
            }

            @Override
            public @NotNull Collection<String> suggest(@NotNull CommandSourceStack source, @NotNull String[] args) {
                return args.length <= 1 ? onlineNames(args.length == 0 ? "" : args[0]) : List.of();
            }
        };
    }

    /*
     * Creates the /fly toggle command handler delegating to FlyManager.
     */
    public @NotNull BasicCommand flyCommand() {
        return new BasicCommand() {
            @Override
            public void execute(@NotNull CommandSourceStack source, @NotNull String[] args) {
                if (args.length >= 1 && plugin.getPermissionService().isAdmin(source.getSender())) {
                    Player target = Bukkit.getPlayerExact(args[0]);
                    if (target == null) {
                        plugin.getMessageService().sendStatus(source.getSender(), MessageStatus.ERROR,
                                "Player " + MessageService.hl(MessageStatus.ERROR, args[0]) + " is offline.");
                        return;
                    }
                    plugin.getFlyManager().toggleFly(target);
                    return;
                }
                if (!(source.getSender() instanceof Player player)) {
                    plugin.getMessageService().sendKey(source.getSender(), "general.only_players");
                    return;
                }
                plugin.getFlyManager().toggleFly(player);
            }

            @Override
            public @NotNull Collection<String> suggest(@NotNull CommandSourceStack source, @NotNull String[] args) {
                if (args.length <= 1 && plugin.getPermissionService().isAdmin(source.getSender())) {
                    return onlineNames(args.length == 0 ? "" : args[0]);
                }
                return List.of();
            }
        };
    }

    /*
     * Creates the /speed <1-10|reset> [walk|fly] [player] command handler.
     */
    public @NotNull BasicCommand speedCommand() {
        return new BasicCommand() {
            @Override
            public void execute(@NotNull CommandSourceStack source, @NotNull String[] args) {
                if (!plugin.getPermissionService().hasAtLeast(source.getSender(), RankGroup.ADMIN)) {
                    plugin.getMessageService().sendKey(source.getSender(), "general.no_permission");
                    return;
                }
                if (args.length < 1) {
                    plugin.getMessageService().sendStatus(source.getSender(), MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/speed <1-10|reset> [walk|fly] [player]"));
                    return;
                }
                Player target = source.getSender() instanceof Player p ? p : null;
                boolean reset = args[0].equalsIgnoreCase("reset");
                float val = 1.0f;
                if (!reset) {
                    try {
                        val = Float.parseFloat(args[0]);
                    } catch (NumberFormatException e) {
                        plugin.getMessageService().sendKey(source.getSender(), "general.invalid_input");
                        return;
                    }
                    if (val < 0.1f || val > 10.0f) {
                        plugin.getMessageService().sendStatus(source.getSender(), MessageStatus.ERROR,
                                "Speed value must be between 0.1 and 10.");
                        return;
                    }
                }
                String mode = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "auto";
                if (args.length >= 3) {
                    target = Bukkit.getPlayerExact(args[2]);
                }
                if (target == null) {
                    plugin.getMessageService().sendKey(source.getSender(), "general.only_players");
                    return;
                }
                boolean fly = mode.equals("fly") || (mode.equals("auto") && target.isFlying());
                if (reset) {
                    target.setWalkSpeed(0.2f);
                    target.setFlySpeed(0.1f);
                    plugin.getMessageService().sendStatus(source.getSender(), MessageStatus.SUCCESS,
                            "Reset walk and fly speed for " + MessageService.hl(MessageStatus.SUCCESS, target.getName()) + ".");
                    return;
                }
                float mapped = fly ? Math.min(1.0f, val / 10.0f) : Math.min(1.0f, val / 10.0f * 2.0f);
                if (fly) {
                    target.setFlySpeed(mapped);
                } else {
                    target.setWalkSpeed(mapped);
                }
                plugin.getMessageService().sendStatus(source.getSender(), MessageStatus.SUCCESS,
                        "Set " + MessageService.hl(MessageStatus.SUCCESS, fly ? "fly" : "walk")
                                + " speed of " + MessageService.hl(MessageStatus.SUCCESS, target.getName())
                                + " to " + MessageService.hl(MessageStatus.SUCCESS, String.valueOf(val)) + ".");
            }

            @Override
            public @NotNull Collection<String> suggest(@NotNull CommandSourceStack source, @NotNull String[] args) {
                if (args.length <= 1) {
                    return List.of("1", "2", "3", "5", "reset");
                }
                if (args.length == 2) {
                    return List.of("walk", "fly");
                }
                if (args.length == 3) {
                    return onlineNames(args[2]);
                }
                return List.of();
            }
        };
    }

    /*
     * Creates the /feed [player] command handler.
     */
    public @NotNull BasicCommand feedCommand() {
        return new BasicCommand() {
            @Override
            public void execute(@NotNull CommandSourceStack source, @NotNull String[] args) {
                if (!plugin.getPermissionService().hasAtLeast(source.getSender(), RankGroup.HELPER)
                        && !source.getSender().hasPermission("hellnah.feed")) {
                    plugin.getMessageService().sendKey(source.getSender(), "general.no_permission");
                    return;
                }
                Player target = resolveTarget(source.getSender(), args);
                if (target == null) {
                    return;
                }
                target.setFoodLevel(20);
                target.setSaturation(20.0f);
                target.setExhaustion(0.0f);
                plugin.getMessageService().sendStatus(target, MessageStatus.SUCCESS, "Your hunger has been fully restored!");
                if (!target.equals(source.getSender())) {
                    plugin.getMessageService().sendStatus(source.getSender(), MessageStatus.SUCCESS,
                            "Restored hunger for " + MessageService.hl(MessageStatus.SUCCESS, target.getName()) + ".");
                }
            }

            @Override
            public @NotNull Collection<String> suggest(@NotNull CommandSourceStack source, @NotNull String[] args) {
                return args.length <= 1 && plugin.getPermissionService().isAdmin(source.getSender())
                        ? onlineNames(args.length == 0 ? "" : args[0]) : List.of();
            }
        };
    }

    /*
     * Creates the /heal [player] command handler.
     */
    public @NotNull BasicCommand healCommand() {
        return new BasicCommand() {
            @Override
            public void execute(@NotNull CommandSourceStack source, @NotNull String[] args) {
                if (!plugin.getPermissionService().hasAtLeast(source.getSender(), RankGroup.HELPER)
                        && !source.getSender().hasPermission("hellnah.heal")) {
                    plugin.getMessageService().sendKey(source.getSender(), "general.no_permission");
                    return;
                }
                Player target = resolveTarget(source.getSender(), args);
                if (target == null) {
                    return;
                }
                if (plugin.getCombatTagManager().blockIfTagged(target)) {
                    return;
                }
                AttributeInstance attr = target.getAttribute(Attribute.MAX_HEALTH);
                double maxHp = attr != null ? attr.getValue() : 20.0;
                target.setHealth(maxHp);
                target.setFoodLevel(20);
                target.setSaturation(20.0f);
                target.setFireTicks(0);
                plugin.getMessageService().sendStatus(target, MessageStatus.SUCCESS, "Your health and hunger have been fully restored!");
                if (!target.equals(source.getSender())) {
                    plugin.getMessageService().sendStatus(source.getSender(), MessageStatus.SUCCESS,
                            "Healed player " + MessageService.hl(MessageStatus.SUCCESS, target.getName()) + ".");
                }
            }

            @Override
            public @NotNull Collection<String> suggest(@NotNull CommandSourceStack source, @NotNull String[] args) {
                return args.length <= 1 && plugin.getPermissionService().isAdmin(source.getSender())
                        ? onlineNames(args.length == 0 ? "" : args[0]) : List.of();
            }
        };
    }

    /*
     * Creates the /afk [reason] command handler.
     */
    public @NotNull BasicCommand afkCommand() {
        return (source, args) -> {
            if (!(source.getSender() instanceof Player player)) {
                plugin.getMessageService().sendKey(source.getSender(), "general.only_players");
                return;
            }
            String reason = args.length > 0 ? String.join(" ", args) : null;
            plugin.getAfkManager().toggleAfk(player, reason);
        };
    }

    /*
     * Creates the /craft (/wb, /workbench) portable crafting table command handler.
     */
    public @NotNull BasicCommand craftCommand() {
        return (source, args) -> {
            if (!(source.getSender() instanceof Player player)) {
                plugin.getMessageService().sendKey(source.getSender(), "general.only_players");
                return;
            }
            if (!plugin.getPermissionService().hasAtLeast(player, RankGroup.HELPER)
                    && !player.hasPermission("hellnah.craft")) {
                plugin.getMessageService().sendKey(player, "general.no_permission");
                return;
            }
            MenuType.CRAFTING.builder().checkReachable(false).build(player).open();
        };
    }

    /*
     * Creates the /ec (/enderchest) command handler supporting staff inspection of other players.
     */
    public @NotNull BasicCommand enderChestCommand() {
        return new BasicCommand() {
            @Override
            public void execute(@NotNull CommandSourceStack source, @NotNull String[] args) {
                if (!(source.getSender() instanceof Player player)) {
                    plugin.getMessageService().sendKey(source.getSender(), "general.only_players");
                    return;
                }
                if (!plugin.getPermissionService().hasAtLeast(player, RankGroup.HELPER)
                        && !player.hasPermission("hellnah.enderchest")) {
                    plugin.getMessageService().sendKey(player, "general.no_permission");
                    return;
                }
                if (plugin.getCombatTagManager().blockIfTagged(player)) {
                    return;
                }
                if (args.length >= 1 && plugin.getPermissionService().isAdmin(player)) {
                    Player target = Bukkit.getPlayerExact(args[0]);
                    if (target == null) {
                        plugin.getMessageService().sendStatus(player, MessageStatus.ERROR,
                                "Player " + MessageService.hl(MessageStatus.ERROR, args[0]) + " is offline.");
                        return;
                    }
                    player.openInventory(target.getEnderChest());
                    return;
                }
                player.openInventory(player.getEnderChest());
            }

            @Override
            public @NotNull Collection<String> suggest(@NotNull CommandSourceStack source, @NotNull String[] args) {
                return args.length <= 1 && plugin.getPermissionService().isAdmin(source.getSender())
                        ? onlineNames(args.length == 0 ? "" : args[0]) : List.of();
            }
        };
    }

    /*
     * Creates the /redeem [code] command handler opening the input dialog or redeeming instantly.
     */
    public @NotNull BasicCommand redeemCommand() {
        return (source, args) -> {
            if (!(source.getSender() instanceof Player player)) {
                plugin.getMessageService().sendKey(source.getSender(), "general.only_players");
                return;
            }
            if (args.length == 0) {
                plugin.getRedeemDialogMenu().open(player);
            } else {
                plugin.getRedeemManager().attemptRedeem(player, args[0]);
            }
        };
    }

    /*
     * Applies a GameMode change to self or an online target player.
     */
    private void applyGameMode(@NotNull CommandSender sender, @NotNull GameMode mode, String targetName) {
        Player target;
        if (targetName != null) {
            target = Bukkit.getPlayerExact(targetName);
            if (target == null) {
                plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR,
                        "Player " + MessageService.hl(MessageStatus.ERROR, targetName) + " is offline.");
                return;
            }
        } else if (sender instanceof Player p) {
            target = p;
        } else {
            plugin.getMessageService().sendKey(sender, "general.only_players");
            return;
        }
        target.setGameMode(mode);
        plugin.getMessageService().sendStatus(target, MessageStatus.SUCCESS,
                "GameMode changed to " + MessageService.hl(MessageStatus.SUCCESS, mode.name()) + ".");
        if (!target.equals(sender)) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                    "Changed GameMode of " + MessageService.hl(MessageStatus.SUCCESS, target.getName())
                            + " to " + MessageService.hl(MessageStatus.SUCCESS, mode.name()) + ".");
        }
    }

    /*
     * Parses shorthand or full GameMode tokens.
     */
    private GameMode parseGameMode(@NotNull String raw) {
        return switch (raw.toLowerCase(Locale.ROOT)) {
            case "0", "s", "survival" -> GameMode.SURVIVAL;
            case "1", "c", "creative" -> GameMode.CREATIVE;
            case "2", "a", "adventure" -> GameMode.ADVENTURE;
            case "3", "sp", "spectator" -> GameMode.SPECTATOR;
            default -> null;
        };
    }

    /*
     * Resolves an optional admin-targeted player or defaults to the executing player.
     */
    private Player resolveTarget(@NotNull CommandSender sender, @NotNull String[] args) {
        if (args.length >= 1 && plugin.getPermissionService().isAdmin(sender)) {
            Player target = Bukkit.getPlayerExact(args[0]);
            if (target == null) {
                plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR,
                        "Player " + MessageService.hl(MessageStatus.ERROR, args[0]) + " is offline.");
            }
            return target;
        }
        if (sender instanceof Player p) {
            return p;
        }
        plugin.getMessageService().sendKey(sender, "general.only_players");
        return null;
    }

    /*
     * Returns online player names matching a lowercase prefix.
     */
    private @NotNull List<String> onlineNames(@NotNull String prefix) {
        String low = prefix.toLowerCase(Locale.ROOT);
        return Bukkit.getOnlinePlayers().stream().map(Player::getName)
                .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(low)).toList();
    }
}
