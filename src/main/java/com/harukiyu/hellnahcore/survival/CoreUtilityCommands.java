package com.harukiyu.hellnahcore.survival;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.message.MessageStatus;
import com.harukiyu.hellnahcore.permission.RankGroup;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Ambient;
import org.bukkit.entity.Animals;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Boat;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.Ghast;
import org.bukkit.entity.Golem;
import org.bukkit.entity.Hoglin;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Phantom;
import org.bukkit.entity.Player;
import org.bukkit.entity.Shulker;
import org.bukkit.entity.Slime;
import org.bukkit.entity.Squid;
import org.bukkit.entity.Tameable;
import org.bukkit.entity.Villager;
import org.bukkit.entity.WaterMob;
import org.bukkit.inventory.MenuType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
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
     * Creates the /kill [player] command handler modeled after ClarityEssentials.
     */
    public @NotNull BasicCommand killCommand() {
        return new BasicCommand() {
            @Override
            public void execute(@NotNull CommandSourceStack source, @NotNull String[] args) {
                if (!plugin.getPermissionService().isAdminOrAbove(source.getSender())) {
                    plugin.getMessageService().sendKey(source.getSender(), "general.no_permission");
                    return;
                }
                if (args.length == 0) {
                    if (!(source.getSender() instanceof Player player)) {
                        plugin.getMessageService().sendKey(source.getSender(), "general.only_players");
                        return;
                    }
                    player.setHealth(0.0);
                    plugin.getMessageService().sendKey(player, "kill.self");
                    return;
                }
                Player target = Bukkit.getPlayerExact(args[0]);
                if (target == null) {
                    plugin.getMessageService().sendKey(source.getSender(), "general.player_not_found",
                            Placeholder.unparsed("player", args[0]));
                    return;
                }
                target.setHealth(0.0);
                plugin.getMessageService().sendKey(source.getSender(), "kill.other",
                        Placeholder.unparsed("target", target.getName()));
                if (!target.equals(source.getSender())) {
                    plugin.getMessageService().sendKey(target, "kill.killed_by",
                            Placeholder.unparsed("actor", source.getSender().getName()));
                }
            }

            @Override
            public @NotNull Collection<String> suggest(@NotNull CommandSourceStack source, @NotNull String[] args) {
                if (args.length <= 1 && plugin.getPermissionService().isAdminOrAbove(source.getSender())) {
                    return onlineNames(args.length == 0 ? "" : args[0]);
                }
                return List.of();
            }
        };
    }

    /*
     * Creates the /killall <type> [radius] [world] command handler supporting category groups
     * (all, mobs, hostile, passive, animals, items, drops, arrows, boats, minecarts, xp)
     * as well as any exact Bukkit EntityType name (e.g. zombie, creeper, villager).
     */
    public @NotNull BasicCommand killAllCommand() {
        return new BasicCommand() {
            @Override
            public void execute(@NotNull CommandSourceStack source, @NotNull String[] args) {
                CommandSender sender = source.getSender();
                if (!plugin.getPermissionService().isAdminOrAbove(sender)) {
                    plugin.getMessageService().sendKey(sender, "general.no_permission");
                    return;
                }
                if (args.length < 1) {
                    plugin.getMessageService().sendKey(sender, "kill.killall_usage");
                    return;
                }

                String rawType = args[0].toLowerCase(Locale.ROOT);
                EntityType exactType = resolveExactEntityType(rawType);
                boolean isCategory = isKillCategory(rawType);
                if (!isCategory && (exactType == null || exactType == EntityType.PLAYER)) {
                    plugin.getMessageService().sendKey(sender, "kill.invalid_type",
                            Placeholder.unparsed("type", args[0]));
                    return;
                }

                double radius = -1.0;
                World targetWorld = null;
                Location origin = null;
                if (source.getSender() instanceof Player p) {
                    targetWorld = p.getWorld();
                    origin = p.getLocation();
                }

                if (args.length >= 2) {
                    World parsedWorld = Bukkit.getWorld(args[1]);
                    if (parsedWorld != null) {
                        targetWorld = parsedWorld;
                    } else {
                        try {
                            radius = Double.parseDouble(args[1]);
                            if (radius <= 0.0 || Double.isNaN(radius) || Double.isInfinite(radius)) {
                                throw new NumberFormatException();
                            }
                        } catch (NumberFormatException ex) {
                            plugin.getMessageService().sendKey(sender, "general.invalid_input");
                            return;
                        }
                    }
                }
                if (args.length >= 3) {
                    World parsedWorld = Bukkit.getWorld(args[2]);
                    if (parsedWorld == null) {
                        plugin.getMessageService().sendKey(sender, "general.invalid_input");
                        return;
                    }
                    targetWorld = parsedWorld;
                }

                List<World> worlds = targetWorld != null ? List.of(targetWorld) : Bukkit.getWorlds();
                double radiusSq = radius > 0.0 ? radius * radius : -1.0;

                int removed = 0;
                for (World world : worlds) {
                    if (world == null) {
                        continue;
                    }
                    for (Entity entity : world.getEntities()) {
                        if (entity == null || entity instanceof Player) {
                            continue;
                        }
                        if (radiusSq > 0.0 && origin != null) {
                            World originWorld = origin.getWorld();
                            if (originWorld == null || !originWorld.equals(world)) {
                                continue;
                            }
                            if (entity.getLocation().distanceSquared(origin) > radiusSq) {
                                continue;
                            }
                        }
                        if (matchesKillFilter(entity, rawType, exactType)) {
                            entity.remove();
                            removed++;
                        }
                    }
                }

                String scope = targetWorld != null ? targetWorld.getName() : "all worlds";
                plugin.getMessageService().sendKey(sender, "kill.killall_result",
                        Placeholder.unparsed("count", String.valueOf(removed)),
                        Placeholder.unparsed("type", rawType),
                        Placeholder.unparsed("world", scope));
            }

            @Override
            public @NotNull Collection<String> suggest(@NotNull CommandSourceStack source, @NotNull String[] args) {
                if (!plugin.getPermissionService().isAdminOrAbove(source.getSender())) {
                    return List.of();
                }
                if (args.length <= 1) {
                    String prefix = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
                    List<String> suggestions = new ArrayList<>(List.of(
                            "all", "mobs", "hostile", "passive", "animals",
                            "items", "drops", "arrows", "boats", "minecarts", "xp"
                    ));
                    Arrays.stream(EntityType.values())
                            .filter(t -> t != EntityType.PLAYER && t != EntityType.UNKNOWN)
                            .map(t -> t.name().toLowerCase(Locale.ROOT))
                            .forEach(suggestions::add);
                    return suggestions.stream().filter(s -> s.startsWith(prefix)).limit(40).toList();
                }
                if (args.length == 2) {
                    String prefix = args[1].toLowerCase(Locale.ROOT);
                    List<String> opts = new ArrayList<>(List.of("10", "25", "50", "100"));
                    Bukkit.getWorlds().forEach(w -> opts.add(w.getName()));
                    return opts.stream().filter(s -> s.toLowerCase(Locale.ROOT).startsWith(prefix)).toList();
                }
                if (args.length == 3) {
                    String prefix = args[2].toLowerCase(Locale.ROOT);
                    return Bukkit.getWorlds().stream().map(World::getName)
                            .filter(w -> w.toLowerCase(Locale.ROOT).startsWith(prefix)).toList();
                }
                return List.of();
            }
        };
    }

    /*
     * Checks whether the raw type token matches a predefined /killall entity category.
     */
    private static boolean isKillCategory(@NotNull String raw) {
        return switch (raw) {
            case "all", "mobs", "mob", "hostile", "monsters", "monster",
                 "passive", "animals", "animal", "items", "drops", "item",
                 "arrows", "arrow", "boats", "boat", "minecarts", "minecart", "xp" -> true;
            default -> false;
        };
    }

    /*
     * Attempts to resolve an exact Bukkit EntityType enum from a user-supplied name.
     */
    private static @Nullable EntityType resolveExactEntityType(@NotNull String raw) {
        try {
            return EntityType.valueOf(raw.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    /*
     * Evaluates whether an entity should be removed for the requested /killall filter while protecting pets and named mobs.
     */
    private static boolean matchesKillFilter(@NotNull Entity entity,
                                             @NotNull String category,
                                             @Nullable EntityType exactType) {
        if (exactType != null && !isKillCategory(category)) {
            if (entity.getType() != exactType) {
                return false;
            }
            return !(entity instanceof Tameable tame && tame.isTamed());
        }

        boolean protectedEntity = entity.customName() != null
                || (entity instanceof Tameable tame && tame.isTamed())
                || entity instanceof ArmorStand;

        return switch (category) {
            case "items", "drops", "item" -> entity instanceof Item;
            case "arrows", "arrow" -> entity instanceof AbstractArrow;
            case "boats", "boat" -> entity instanceof Boat;
            case "minecarts", "minecart" -> entity instanceof Minecart;
            case "xp" -> entity instanceof ExperienceOrb;
            case "hostile", "monsters", "monster" -> !protectedEntity && isHostileEntity(entity);
            case "passive", "animals", "animal" -> !protectedEntity && isPassiveEntity(entity);
            case "mobs", "mob" -> !protectedEntity && entity instanceof LivingEntity;
            case "all" -> (!protectedEntity && entity instanceof LivingEntity)
                    || entity instanceof Item
                    || entity instanceof AbstractArrow
                    || entity instanceof ExperienceOrb;
            default -> false;
        };
    }

    /*
     * Determines whether an entity is a hostile mob.
     */
    private static boolean isHostileEntity(@NotNull Entity entity) {
        return entity instanceof Monster
                || entity instanceof Slime
                || entity instanceof Ghast
                || entity instanceof Phantom
                || entity instanceof Hoglin
                || entity instanceof Shulker;
    }

    /*
     * Determines whether an entity is a passive/neutral survival mob.
     */
    private static boolean isPassiveEntity(@NotNull Entity entity) {
        return entity instanceof Animals
                || entity instanceof Ambient
                || entity instanceof WaterMob
                || entity instanceof Squid
                || entity instanceof Villager
                || entity instanceof Golem;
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
