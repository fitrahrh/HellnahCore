package com.harukiyu.hellnahcore.command;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.chat.AutoBroadcastCommands;
import com.harukiyu.hellnahcore.config.ChatConfig;
import com.harukiyu.hellnahcore.config.TabNametagConfig;
import com.harukiyu.hellnahcore.database.PlayerData;
import com.harukiyu.hellnahcore.economy.EconomyCommands;
import com.harukiyu.hellnahcore.home.HomeCommands;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.message.MessageStatus;
import com.harukiyu.hellnahcore.permission.RankGroup;
import com.harukiyu.hellnahcore.rtp.RtpCommands;
import com.harukiyu.hellnahcore.shop.ShopBoostCommands;
import com.harukiyu.hellnahcore.survival.KitManager;
import com.harukiyu.hellnahcore.survival.RedeemCode;
import com.harukiyu.hellnahcore.util.TextUtil;
import com.harukiyu.hellnahcore.warp.ServerWarp;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/*
 * Central /hellnah (/hn) administrative command router supporting both
 * in-game admins (group.admin+) and Console for live configuration and module CRUD.
 */
public final class HellnahAdminCommand implements BasicCommand {

    private static final List<String> SUBCOMMANDS = List.of(
            "createwarp", "delwarp", "listwarps",
            "autobroadcast", "chat", "tab", "nametag", "setprefix",
            "currency", "eco", "shopboost", "rtp", "fly",
            "homelimit", "kit", "changelog", "redeem", "reload"
    );

    private final HellnahCore plugin;
    private final AutoBroadcastCommands autoBroadcastCommands;
    private final EconomyCommands.EcoCmd ecoCmd;
    private final ShopBoostCommands shopBoostCommands;
    private final HomeCommands.HomeLimitCmd homeLimitCmd;

    /*
     * Constructs the central /hellnah admin router with delegated sub-handlers.
     */
    public HellnahAdminCommand(@NotNull HellnahCore plugin,
                               @NotNull AutoBroadcastCommands autoBroadcastCommands,
                               @NotNull EconomyCommands.EcoCmd ecoCmd,
                               @NotNull ShopBoostCommands shopBoostCommands,
                               @NotNull HomeCommands.HomeLimitCmd homeLimitCmd) {
        this.plugin = plugin;
        this.autoBroadcastCommands = autoBroadcastCommands;
        this.ecoCmd = ecoCmd;
        this.shopBoostCommands = shopBoostCommands;
        this.homeLimitCmd = homeLimitCmd;
    }

    /*
     * Dispatches /hellnah <subcommand> from In-Game Admin or Console.
     */
    @Override
    public void execute(@NotNull CommandSourceStack source, @NotNull String[] args) {
        CommandSender sender = source.getSender();
        if (!plugin.getPermissionService().isAdminOrAbove(sender)) {
            plugin.getMessageService().sendKey(sender, "general.no_permission");
            return;
        }
        if (args.length == 0) {
            sendHelp(sender);
            return;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        String[] tail = Arrays.copyOfRange(args, 1, args.length);

        switch (sub) {
            case "createwarp" -> handleCreateWarp(sender, tail);
            case "delwarp" -> handleDelWarp(sender, tail);
            case "listwarps" -> handleListWarps(sender);
            case "autobroadcast", "autobc" -> autoBroadcastCommands.handle(sender, tail);
            case "chat" -> handleChatConfig(sender, tail);
            case "tab" -> handleTabConfig(sender, tail);
            case "nametag" -> handleNametagConfig(sender, tail);
            case "setprefix" -> handleSetUnifiedPrefix(sender, tail);
            case "currency" -> EconomyCommands.handleCurrencyAdmin(plugin, sender, tail);
            case "eco" -> ecoCmd.handleEco(sender, tail);
            case "shopboost" -> shopBoostCommands.handle(sender, tail);
            case "rtp" -> RtpCommands.handleAdmin(plugin, sender, tail);
            case "fly" -> handleFlyAdmin(sender, tail);
            case "homelimit" -> homeLimitCmd.handleHomeLimit(sender, tail);
            case "kit" -> handleKitAdmin(sender, tail);
            case "changelog" -> handleChangelogAdmin(sender, tail);
            case "redeem" -> handleRedeemAdmin(sender, tail);
            case "reload" -> handleReload(sender);
            default -> sendHelp(sender);
        }
    }

    /*
     * Provides smart tab-completion for all /hellnah admin subcommands.
     */
    @Override
    public @NotNull Collection<String> suggest(@NotNull CommandSourceStack source, @NotNull String[] args) {
        CommandSender sender = source.getSender();
        if (!plugin.getPermissionService().isAdminOrAbove(sender)) {
            return List.of();
        }
        if (args.length <= 1) {
            String pfx = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
            return SUBCOMMANDS.stream().filter(s -> s.startsWith(pfx)).toList();
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        String[] tail = Arrays.copyOfRange(args, 1, args.length);
        return switch (sub) {
            case "delwarp" -> plugin.getWarpManager().getWarps().stream().map(ServerWarp::id)
                    .filter(id -> id.startsWith(tail[0].toLowerCase(Locale.ROOT))).toList();
            case "autobroadcast", "autobc" -> autoBroadcastCommands.suggestArgs(sender, tail);
            case "eco" -> ecoCmd.suggestEco(sender, tail);
            case "shopboost" -> shopBoostCommands.suggestFor(sender, tail);
            case "rtp" -> RtpCommands.suggestAdmin(tail);
            case "homelimit" -> homeLimitCmd.suggestHomeLimit(sender, tail);
            case "chat" -> tail.length <= 1
                    ? filterPrefix(List.of("setprefix", "setsuffix", "setformat", "setdefault", "setcolorgroup", "toggle"), tail[0])
                    : List.of();
            case "tab" -> tail.length <= 1
                    ? filterPrefix(List.of("setprefix", "setsuffix", "setformat", "header", "footer", "weight", "toggle"), tail[0])
                    : List.of();
            case "nametag" -> tail.length <= 1
                    ? filterPrefix(List.of("setprefix", "setsuffix", "setcolor", "weight", "belowname", "toggle"), tail[0])
                    : List.of();
            case "fly" -> tail.length <= 1
                    ? filterPrefix(List.of("give", "take", "set", "unlimited", "allowworld", "denyworld", "check"), tail[0])
                    : (tail.length == 2 ? onlineNames(tail[1]) : List.of());
            case "kit" -> tail.length <= 1
                    ? filterPrefix(List.of("create", "delete", "give", "list"), tail[0])
                    : List.of();
            case "changelog" -> tail.length <= 1
                    ? filterPrefix(List.of("setversion", "settitle", "add", "edit", "remove", "list", "toggle"), tail[0])
                    : List.of();
            case "redeem" -> tail.length <= 1
                    ? filterPrefix(List.of("create", "addcmd", "removecmd", "setexpiry", "setmax", "setip", "setplaytime", "toggle", "info", "list", "delete"), tail[0])
                    : List.of();
            case "currency" -> tail.length <= 1
                    ? filterPrefix(List.of("create", "delete", "list", "info"), tail[0])
                    : List.of();
            default -> List.of();
        };
    }

    /*
     * Creates a server warp persisted to warps.yml with quoted button text and tooltip support.
     */
    private void handleCreateWarp(@NotNull CommandSender sender, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            plugin.getMessageService().sendKey(sender, "general.only_players");
            return;
        }
        List<String> tokens = TextUtil.tokenizeQuoted(args);
        if (tokens.size() < 4) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                    "Usage: " + MessageService.hl(MessageStatus.WARNING,
                            "/hellnah createwarp <name> <icon> <\"button text\"> <tooltip description...>"));
            return;
        }
        String id = tokens.get(0).toLowerCase(Locale.ROOT);
        if (!id.matches("^[a-z0-9_-]{1,32}$")) {
            plugin.getMessageService().sendKey(sender, "general.invalid_input");
            return;
        }
        Material icon = Material.matchMaterial(tokens.get(1).toUpperCase(Locale.ROOT));
        if (icon == null || icon.isAir()) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR,
                    "Invalid material icon " + MessageService.hl(MessageStatus.ERROR, tokens.get(1)) + "!");
            return;
        }
        String buttonText = tokens.get(2);
        String tooltip = String.join(" ", tokens.subList(3, tokens.size()));
        plugin.getWarpManager().createWarp(id, icon, buttonText, tooltip, player.getLocation());
        plugin.getMessageService().sendKey(player, "warp.created", Placeholder.unparsed("warp", id));
    }

    /*
     * Deletes a server warp by ID from warps.yml.
     */
    private void handleDelWarp(@NotNull CommandSender sender, @NotNull String[] args) {
        if (args.length < 1) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                    "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah delwarp <name>"));
            return;
        }
        if (plugin.getWarpManager().deleteWarp(args[0])) {
            plugin.getMessageService().sendKey(sender, "warp.deleted", Placeholder.unparsed("warp", args[0]));
        } else {
            plugin.getMessageService().sendKey(sender, "warp.not_found", Placeholder.unparsed("warp", args[0]));
        }
    }

    /*
     * Lists all server warps saved in warps.yml.
     */
    private void handleListWarps(@NotNull CommandSender sender) {
        Collection<ServerWarp> warps = plugin.getWarpManager().getWarps();
        if (warps.isEmpty()) {
            plugin.getMessageService().sendKey(sender, "warp.empty");
            return;
        }
        StringBuilder sb = new StringBuilder("Registered Server Warps (" + warps.size() + "):");
        for (ServerWarp w : warps) {
            sb.append("<newline>- ")
                    .append(MessageService.hl(MessageStatus.INFO, w.id()))
                    .append(" [").append(w.icon().name()).append("] -> ")
                    .append(MessageService.hl(MessageStatus.INFO, w.worldName()));
        }
        plugin.getMessageService().sendStatus(sender, MessageStatus.INFO, sb.toString());
    }

    /*
     * Edits chat.yml live from in-game or console.
     */
    private void handleChatConfig(@NotNull CommandSender sender, @NotNull String[] args) {
        if (args.length < 1) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                    "Usage: " + MessageService.hl(MessageStatus.INFO,
                            "/hellnah chat <setprefix|setsuffix|setformat|setdefault|setcolorgroup|toggle> ..."));
            return;
        }
        ChatConfig cfg = plugin.getConfigManager().getChatConfig();
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "setprefix" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                String val = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
                cfg.setGroupPrefix(args[1], val);
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Updated chat.yml prefix for " + MessageService.hl(MessageStatus.SUCCESS, args[1]) + ".");
            }
            case "setsuffix" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                String val = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
                cfg.setGroupSuffix(args[1], val);
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Updated chat.yml suffix for " + MessageService.hl(MessageStatus.SUCCESS, args[1]) + ".");
            }
            case "setformat" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                String val = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
                cfg.setGroupFormat(args[1], val);
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Updated chat.yml format for " + MessageService.hl(MessageStatus.SUCCESS, args[1]) + ".");
            }
            case "setdefault" -> {
                if (args.length < 2) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                cfg.setDefaultFormat(String.join(" ", Arrays.copyOfRange(args, 1, args.length)));
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS, "Updated default chat format in chat.yml.");
            }
            case "setcolorgroup" -> {
                if (args.length < 2) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                cfg.setColorChatMinGroup(args[1]);
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Minimum color-chat group set to " + MessageService.hl(MessageStatus.SUCCESS, args[1]) + ".");
            }
            case "toggle" -> {
                boolean next = !cfg.isEnabled();
                cfg.setEnabled(next);
                plugin.getMessageService().sendStatus(sender, MessageStatus.CONFIRM,
                        "Custom chat formatting: " + MessageService.hl(MessageStatus.CONFIRM, next ? "ON" : "OFF") + ".");
            }
            default -> plugin.getMessageService().sendKey(sender, "general.invalid_input");
        }
    }

    /*
     * Edits Tablist settings inside tab-nametag.yml live and immediately refreshes online players.
     */
    private void handleTabConfig(@NotNull CommandSender sender, @NotNull String[] args) {
        if (args.length < 1) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                    "Usage: " + MessageService.hl(MessageStatus.INFO,
                            "/hellnah tab <setprefix|setsuffix|setformat|header|footer|weight|toggle> ..."));
            return;
        }
        TabNametagConfig cfg = plugin.getConfigManager().getTabNametagConfig();
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "setprefix" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                cfg.setTabPrefix(args[1], String.join(" ", Arrays.copyOfRange(args, 2, args.length)));
            }
            case "setsuffix" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                cfg.setTabSuffix(args[1], String.join(" ", Arrays.copyOfRange(args, 2, args.length)));
            }
            case "setformat" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                cfg.setTabFormat(args[1], String.join(" ", Arrays.copyOfRange(args, 2, args.length)));
            }
            case "header", "footer" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                List<String> lines = sub.equals("header") ? cfg.getHeaderLines() : cfg.getFooterLines();
                String action = args[1].toLowerCase(Locale.ROOT);
                if (action.equals("add")) {
                    lines.add(String.join(" ", Arrays.copyOfRange(args, 2, args.length)));
                } else if (action.equals("set") && args.length >= 4) {
                    int idx = parseInt(args[2], -1) - 1;
                    if (idx < 0 || idx >= lines.size()) {
                        plugin.getMessageService().sendKey(sender, "general.invalid_input");
                        return;
                    }
                    lines.set(idx, String.join(" ", Arrays.copyOfRange(args, 3, args.length)));
                } else if (action.equals("del")) {
                    int idx = parseInt(args[2], -1) - 1;
                    if (idx < 0 || idx >= lines.size()) {
                        plugin.getMessageService().sendKey(sender, "general.invalid_input");
                        return;
                    }
                    lines.remove(idx);
                } else {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                if (sub.equals("header")) {
                    cfg.setHeaderLines(lines);
                } else {
                    cfg.setFooterLines(lines);
                }
            }
            case "weight" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                cfg.setSortWeight(args[1], parseInt(args[2], 99));
            }
            case "toggle" -> cfg.setTablistEnabled(!cfg.isTablistEnabled());
            default -> {
                plugin.getMessageService().sendKey(sender, "general.invalid_input");
                return;
            }
        }
        plugin.getTabNametagManager().refreshAll();
        plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                "Updated tab-nametag.yml and refreshed Tablist for all online players.");
    }

    /*
     * Edits overhead Nametag settings inside tab-nametag.yml live and refreshes immediately.
     */
    private void handleNametagConfig(@NotNull CommandSender sender, @NotNull String[] args) {
        if (args.length < 1) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                    "Usage: " + MessageService.hl(MessageStatus.INFO,
                            "/hellnah nametag <setprefix|setsuffix|setcolor|weight|belowname|toggle> ..."));
            return;
        }
        TabNametagConfig cfg = plugin.getConfigManager().getTabNametagConfig();
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "setprefix" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                cfg.setNametagPrefix(args[1], String.join(" ", Arrays.copyOfRange(args, 2, args.length)));
            }
            case "setsuffix" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                cfg.setNametagSuffix(args[1], String.join(" ", Arrays.copyOfRange(args, 2, args.length)));
            }
            case "setcolor" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                cfg.setNameColor(args[1], args[2]);
            }
            case "weight" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                cfg.setSortWeight(args[1], parseInt(args[2], 99));
            }
            case "belowname" -> {
                if (args.length >= 2 && args[1].equalsIgnoreCase("toggle")) {
                    cfg.setBelowNameEnabled(!cfg.isBelowNameEnabled());
                } else if (args.length >= 2) {
                    cfg.setBelowNameFormat(String.join(" ", Arrays.copyOfRange(args, 1, args.length)));
                } else {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
            }
            case "toggle" -> cfg.setNametagEnabled(!cfg.isNametagEnabled());
            default -> {
                plugin.getMessageService().sendKey(sender, "general.invalid_input");
                return;
            }
        }
        plugin.getTabNametagManager().refreshAll();
        plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                "Updated Nametag settings in tab-nametag.yml and refreshed online players.");
    }

    /*
     * Synchronizes a group's prefix simultaneously across chat.yml, tablist, and overhead nametag.
     */
    private void handleSetUnifiedPrefix(@NotNull CommandSender sender, @NotNull String[] args) {
        if (args.length < 2) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                    "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah setprefix <group> <prefix...>"));
            return;
        }
        String group = args[0].toLowerCase(Locale.ROOT);
        String prefix = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
        plugin.getConfigManager().getChatConfig().setGroupPrefix(group, prefix);
        TabNametagConfig tabCfg = plugin.getConfigManager().getTabNametagConfig();
        tabCfg.setTabPrefix(group, prefix);
        tabCfg.setNametagPrefix(group, prefix);
        plugin.getTabNametagManager().refreshAll();
        plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                "Synchronized prefix for group " + MessageService.hl(MessageStatus.SUCCESS, group)
                        + " across Chat, Tablist, and Nametag!");
    }

    /*
     * Handles /hellnah fly <give|take|set|unlimited|allowworld|denyworld|check> from In-Game or Console.
     */
    private void handleFlyAdmin(@NotNull CommandSender sender, @NotNull String[] args) {
        if (args.length < 2) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                    "Usage: " + MessageService.hl(MessageStatus.INFO,
                            "/hellnah fly <give|take|set|unlimited|allowworld|denyworld|check> <player> [value]"));
            return;
        }
        String action = args[0].toLowerCase(Locale.ROOT);
        UUID targetUuid = plugin.getPlayerDataManager().findUuidByName(args[1]);
        if (targetUuid == null) {
            plugin.getMessageService().sendKey(sender, "general.player_not_found", Placeholder.unparsed("player", args[1]));
            return;
        }
        PlayerData data = plugin.getPlayerDataManager().getData(targetUuid);
        String targetName = data.getUsername();

        switch (action) {
            case "check" -> plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                    "Fly Status (" + MessageService.hl(MessageStatus.INFO, targetName) + "): Unlimited="
                            + MessageService.hl(MessageStatus.INFO, data.isFlyUnlimited() ? "YES" : "NO")
                            + ", Time=" + MessageService.hl(MessageStatus.INFO, TextUtil.formatDuration(data.getFlyTimeSeconds()))
                            + ", Worlds=" + MessageService.hl(MessageStatus.INFO,
                            data.getFlyAllowedWorlds().isEmpty() ? "overworld" : String.join(",", data.getFlyAllowedWorlds())));
            case "give", "take", "set" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                long sec = TextUtil.parseDurationSeconds(args[2]);
                if (sec < 0L) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                switch (action) {
                    case "give" -> data.setFlyTimeSeconds(data.getFlyTimeSeconds() + sec);
                    case "take" -> data.setFlyTimeSeconds(Math.max(0L, data.getFlyTimeSeconds() - sec));
                    case "set" -> data.setFlyTimeSeconds(sec);
                }
                plugin.getPlayerDataManager().saveAsync(data);
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Updated Fly Time for " + MessageService.hl(MessageStatus.SUCCESS, targetName)
                                + " -> " + MessageService.hl(MessageStatus.SUCCESS, TextUtil.formatDuration(data.getFlyTimeSeconds())) + ".");
            }
            case "unlimited" -> {
                boolean next = args.length >= 3 ? args[2].equalsIgnoreCase("on") || args[2].equalsIgnoreCase("true")
                        : !data.isFlyUnlimited();
                data.setFlyUnlimited(next);
                plugin.getPlayerDataManager().saveAsync(data);
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Unlimited Fly for " + MessageService.hl(MessageStatus.SUCCESS, targetName)
                                + " set to " + MessageService.hl(MessageStatus.SUCCESS, next ? "ON" : "OFF") + ".");
            }
            case "allowworld", "denyworld" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                String worldKey = args[2].trim().toLowerCase(Locale.ROOT);
                boolean allow = action.equals("allowworld");
                if (allow) {
                    data.getFlyAllowedWorlds().add(worldKey);
                    plugin.getPermissionService().grantScopedPermission(targetUuid, "hellnah.fly.world." + worldKey);
                } else {
                    data.getFlyAllowedWorlds().remove(worldKey);
                    plugin.getPermissionService().revokeScopedPermission(targetUuid, "hellnah.fly.world." + worldKey);
                }
                plugin.getPlayerDataManager().saveAsync(data);
                plugin.getMessageService().sendStatus(sender, allow ? MessageStatus.SUCCESS : MessageStatus.WARNING,
                        (allow ? "Granted" : "Revoked") + " fly world bypass "
                                + MessageService.hl(allow ? MessageStatus.SUCCESS : MessageStatus.WARNING, worldKey)
                                + " for " + MessageService.hl(allow ? MessageStatus.SUCCESS : MessageStatus.WARNING, targetName) + ".");
            }
            default -> plugin.getMessageService().sendKey(sender, "general.invalid_input");
        }
    }

    /*
     * Handles /hellnah kit <create|delete|give|list> live administration.
     */
    private void handleKitAdmin(@NotNull CommandSender sender, @NotNull String[] args) {
        if (args.length < 1 || args[0].equalsIgnoreCase("list")) {
            StringBuilder sb = new StringBuilder("Configured Kits:");
            for (KitManager.KitDefinition k : plugin.getKitManager().getKits()) {
                sb.append("<newline>- ").append(MessageService.hl(MessageStatus.INFO, k.id()))
                        .append(" (").append(k.displayName()).append(", cd: ")
                        .append(TextUtil.formatDuration(k.cooldownSeconds())).append(")");
            }
            plugin.getMessageService().sendStatus(sender, MessageStatus.INFO, sb.toString());
            return;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "create" -> {
                if (!(sender instanceof Player player)) {
                    plugin.getMessageService().sendKey(sender, "general.only_players");
                    return;
                }
                if (args.length < 2) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah kit create <id> [cooldown] [minGroup]"));
                    return;
                }
                long cd = args.length >= 3 ? Math.max(0L, TextUtil.parseDurationSeconds(args[2])) : 86400L;
                RankGroup parsedMin = args.length >= 4 ? RankGroup.fromName(args[3]) : null;
                RankGroup min = parsedMin != null ? parsedMin : RankGroup.DEFAULT;
                if (plugin.getKitManager().createKitFromInventory(player, args[1], cd, min)) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                            "Created kit " + MessageService.hl(MessageStatus.SUCCESS, args[1]) + " from your inventory and saved to kits.yml!");
                } else {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR,
                            "Invalid kit ID or your inventory is empty!");
                }
            }
            case "delete" -> {
                if (args.length < 2) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                if (plugin.getKitManager().deleteKit(args[1])) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Deleted kit " + MessageService.hl(MessageStatus.WARNING, args[1]) + ".");
                } else {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "Kit not found.");
                }
            }
            case "give" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah kit give <player> <kit>"));
                    return;
                }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) {
                    plugin.getMessageService().sendKey(sender, "general.player_not_found", Placeholder.unparsed("player", args[1]));
                    return;
                }
                if (plugin.getKitManager().claimKit(target, args[2], true)) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                            "Delivered kit " + MessageService.hl(MessageStatus.SUCCESS, args[2])
                                    + " to " + MessageService.hl(MessageStatus.SUCCESS, target.getName()) + ".");
                }
            }
            default -> plugin.getMessageService().sendKey(sender, "general.invalid_input");
        }
    }

    /*
     * Handles /hellnah changelog <setversion|settitle|add|edit|remove|list|toggle> live editing.
     */
    private void handleChangelogAdmin(@NotNull CommandSender sender, @NotNull String[] args) {
        if (args.length < 1 || args[0].equalsIgnoreCase("list")) {
            List<String> entries = plugin.getChangelogManager().getEntries();
            StringBuilder sb = new StringBuilder("Changelog (" + plugin.getChangelogManager().getCurrentUpdateId() + "):");
            for (int i = 0; i < entries.size(); i++) {
                sb.append("<newline>").append(i + 1).append(". ").append(MessageService.hl(MessageStatus.INFO, entries.get(i)));
            }
            plugin.getMessageService().sendStatus(sender, MessageStatus.INFO, sb.toString());
            return;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "setversion" -> {
                if (args.length < 2) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                plugin.getChangelogManager().setVersion(args[1]);
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Changelog version updated to " + MessageService.hl(MessageStatus.SUCCESS, args[1]) + ".");
            }
            case "settitle" -> {
                if (args.length < 2) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                String title = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
                plugin.getChangelogManager().setTitle(title);
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS, "Updated changelog dialog title.");
            }
            case "add" -> {
                if (args.length < 2) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                int idx = plugin.getChangelogManager().addEntry(String.join(" ", Arrays.copyOfRange(args, 1, args.length)));
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Added changelog entry " + MessageService.hl(MessageStatus.SUCCESS, "#" + idx) + ".");
            }
            case "edit" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                int idx = parseInt(args[1], -1);
                if (plugin.getChangelogManager().editEntry(idx, String.join(" ", Arrays.copyOfRange(args, 2, args.length)))) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                            "Updated changelog entry " + MessageService.hl(MessageStatus.SUCCESS, "#" + idx) + ".");
                } else {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "Invalid changelog entry index.");
                }
            }
            case "remove" -> {
                if (args.length < 2) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                int idx = parseInt(args[1], -1);
                if (plugin.getChangelogManager().removeEntry(idx)) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Removed changelog entry " + MessageService.hl(MessageStatus.WARNING, "#" + idx) + ".");
                } else {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "Invalid changelog entry index.");
                }
            }
            case "toggle" -> {
                boolean next = plugin.getChangelogManager().toggleReminder();
                plugin.getMessageService().sendStatus(sender, MessageStatus.CONFIRM,
                        "Join changelog popup reminder: " + MessageService.hl(MessageStatus.CONFIRM, next ? "ON" : "OFF") + ".");
            }
            default -> plugin.getMessageService().sendKey(sender, "general.invalid_input");
        }
    }

    /*
     * Handles /hellnah redeem anti-cheat gift code lifecycle management.
     */
    private void handleRedeemAdmin(@NotNull CommandSender sender, @NotNull String[] args) {
        if (args.length < 1 || args[0].equalsIgnoreCase("list")) {
            Collection<RedeemCode> all = plugin.getRedeemManager().getCodes();
            if (all.isEmpty()) {
                plugin.getMessageService().sendStatus(sender, MessageStatus.INFO, "No redeem codes created yet.");
                return;
            }
            StringBuilder sb = new StringBuilder("Redeem Codes (" + all.size() + "):");
            for (RedeemCode rc : all) {
                String cap = rc.getMaxUses() > 0 ? String.valueOf(rc.getMaxUses()) : "inf";
                sb.append("<newline>- ")
                        .append(MessageService.hl(MessageStatus.INFO, rc.getCode()))
                        .append(" [").append(rc.getUsedCount()).append("/").append(cap)
                        .append(", cmds: ").append(rc.getCommands().size())
                        .append(", ").append(rc.isEnabled() ? "ON" : "OFF").append("]");
            }
            plugin.getMessageService().sendStatus(sender, MessageStatus.INFO, sb.toString());
            return;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "create" -> {
                if (args.length < 2) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING,
                                    "/hellnah redeem create <code> [maxUses|-1] [expiry|never] [ipLimit|1]"));
                    return;
                }
                int maxUses = args.length >= 3 ? parseInt(args[2], -1) : -1;
                long expiresAt = args.length >= 4 ? plugin.getRedeemManager().parseExpirySpec(args[3]) : 0L;
                if (expiresAt < 0L) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR,
                            "Invalid expiry! Use never, duration (7d/2h), YYYY-MM-DD, or YYYY-MM-DD_HH:mm.");
                    return;
                }
                int ipLimit = args.length >= 5 ? parseInt(args[4], 1) : 1;
                if (plugin.getRedeemManager().createCode(args[1], maxUses, expiresAt, ipLimit, sender.getName())) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                            "Created redeem code " + MessageService.hl(MessageStatus.SUCCESS, args[1].toUpperCase(Locale.ROOT))
                                    + "! Add rewards with /hellnah redeem addcmd " + args[1].toUpperCase(Locale.ROOT) + " <cmd...>");
                } else {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "Redeem code invalid or already exists!");
                }
            }
            case "addcmd" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah redeem addcmd <code> <command...>"));
                    return;
                }
                String cmd = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
                if (plugin.getRedeemManager().addCommand(args[1], cmd)) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                            "Added reward command to " + MessageService.hl(MessageStatus.SUCCESS, args[1].toUpperCase(Locale.ROOT)) + ".");
                } else {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "Redeem code not found.");
                }
            }
            case "removecmd" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                if (plugin.getRedeemManager().removeCommand(args[1], parseInt(args[2], -1))) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING, "Removed reward command.");
                } else {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "Invalid code or command index.");
                }
            }
            case "setexpiry" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                long exp = plugin.getRedeemManager().parseExpirySpec(args[2]);
                if (exp < 0L || !plugin.getRedeemManager().setExpiry(args[1], exp)) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS, "Updated redeem code expiry.");
            }
            case "setmax" -> {
                if (args.length < 3 || !plugin.getRedeemManager().setMaxUses(args[1], parseInt(args[2], -1))) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS, "Updated redeem code max uses.");
            }
            case "setip" -> {
                if (args.length < 3 || !plugin.getRedeemManager().setIpLimit(args[1], parseInt(args[2], 1))) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS, "Updated redeem code IP limit.");
            }
            case "setplaytime" -> {
                if (args.length < 3 || !plugin.getRedeemManager().setMinPlaytime(args[1], parseInt(args[2], 0))) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS, "Updated redeem code minimum playtime.");
            }
            case "toggle" -> {
                if (args.length < 2) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                Boolean next = plugin.getRedeemManager().toggleCode(args[1]);
                if (next == null) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "Redeem code not found.");
                    return;
                }
                plugin.getMessageService().sendStatus(sender, MessageStatus.CONFIRM,
                        "Redeem code " + MessageService.hl(MessageStatus.CONFIRM, args[1].toUpperCase(Locale.ROOT))
                                + " is now " + MessageService.hl(MessageStatus.CONFIRM, next ? "ENABLED" : "DISABLED") + ".");
            }
            case "info" -> {
                if (args.length < 2) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                RedeemCode rc = plugin.getRedeemManager().getCode(args[1]);
                if (rc == null) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "Redeem code not found.");
                    return;
                }
                String expText = rc.getExpiresAtMs() <= 0L ? "Never"
                        : new SimpleDateFormat("yyyy-MM-dd HH:mm").format(new Date(rc.getExpiresAtMs()));
                StringBuilder sb = new StringBuilder("Redeem Info: " + MessageService.hl(MessageStatus.INFO, rc.getCode())
                        + "<newline>Uses: " + rc.getUsedCount() + "/" + (rc.getMaxUses() > 0 ? rc.getMaxUses() : "Unlimited")
                        + " | IP Limit: " + rc.getIpLimit() + " | Min Playtime: " + rc.getMinPlaytimeMinutes() + "m"
                        + "<newline>Expires: " + expText + " | Enabled: " + rc.isEnabled());
                for (int i = 0; i < rc.getCommands().size(); i++) {
                    sb.append("<newline>  ").append(i + 1).append(". /").append(rc.getCommands().get(i));
                }
                plugin.getMessageService().sendStatus(sender, MessageStatus.INFO, sb.toString());
            }
            case "delete" -> {
                if (args.length < 2) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                if (plugin.getRedeemManager().deleteCode(args[1])) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Deleted redeem code " + MessageService.hl(MessageStatus.WARNING, args[1].toUpperCase(Locale.ROOT)) + ".");
                } else {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "Redeem code not found.");
                }
            }
            default -> plugin.getMessageService().sendKey(sender, "general.invalid_input");
        }
    }

    /*
     * Hot-reloads all HellnahCore YAML files, languages, catalogs, and refresh tasks.
     */
    private void handleReload(@NotNull CommandSender sender) {
        long start = System.currentTimeMillis();
        plugin.reloadAll();
        long elapsed = System.currentTimeMillis() - start;
        plugin.getMessageService().sendKey(sender, "general.reload_success",
                Placeholder.unparsed("time", String.valueOf(elapsed)));
    }

    /*
     * Prints a concise admin subcommand overview.
     */
    private void sendHelp(@NotNull CommandSender sender) {
        plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                "<bold>HellnahCore Admin Commands:</bold><newline>"
                        + MessageService.hl(MessageStatus.INFO, "/hellnah createwarp|delwarp|listwarps") + "<newline>"
                        + MessageService.hl(MessageStatus.INFO, "/hellnah autobroadcast|chat|tab|nametag|setprefix") + "<newline>"
                        + MessageService.hl(MessageStatus.INFO, "/hellnah currency|eco|shopboost|rtp|fly|homelimit") + "<newline>"
                        + MessageService.hl(MessageStatus.INFO, "/hellnah kit|changelog|redeem|reload"));
    }

    /*
     * Parses an integer with a safe default fallback.
     */
    private int parseInt(@NotNull String raw, int fallback) {
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /*
     * Filters candidate tokens by lowercase prefix.
     */
    private @NotNull List<String> filterPrefix(@NotNull List<String> opts, @NotNull String prefix) {
        String low = prefix.toLowerCase(Locale.ROOT);
        return opts.stream().filter(s -> s.startsWith(low)).toList();
    }

    /*
     * Returns online player names matching a prefix.
     */
    private @NotNull List<String> onlineNames(@NotNull String prefix) {
        String low = prefix.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getName().toLowerCase(Locale.ROOT).startsWith(low)) {
                out.add(p.getName());
            }
        }
        return out;
    }
}
