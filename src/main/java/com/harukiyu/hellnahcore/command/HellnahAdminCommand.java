package com.harukiyu.hellnahcore.command;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.afkzone.AfkZoneManager;
import com.harukiyu.hellnahcore.afkzone.AfkZoneRarity;
import com.harukiyu.hellnahcore.afkzone.AfkZoneRegion;
import com.harukiyu.hellnahcore.afkzone.AfkZoneReward;
import com.harukiyu.hellnahcore.sellwand.SellWandManager;
import com.harukiyu.hellnahcore.sellwand.SellWandTier;
import com.harukiyu.hellnahcore.rpg.PlayerRpgProfile;
import com.harukiyu.hellnahcore.rpg.RpgSkillManager;
import com.harukiyu.hellnahcore.rpg.RpgSkillType;
import com.harukiyu.hellnahcore.jobs.JobDefinition;
import com.harukiyu.hellnahcore.jobs.JobsManager;
import com.harukiyu.hellnahcore.chat.AutoBroadcastCommands;
import com.harukiyu.hellnahcore.database.PlayerData;
import com.harukiyu.hellnahcore.economy.EconomyCommands;
import com.harukiyu.hellnahcore.economy.PlayerPointsBridge;
import com.harukiyu.hellnahcore.enchant.CustomEnchantData;
import com.harukiyu.hellnahcore.enchant.CustomEnchantType;
import com.harukiyu.hellnahcore.enchant.EnchantGroup;
import com.harukiyu.hellnahcore.enchant.EnchantTargetCategory;
import com.harukiyu.hellnahcore.fishing.FishingManager;
import com.harukiyu.hellnahcore.home.HomeCommands;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.message.MessageStatus;
import com.harukiyu.hellnahcore.permission.RankGroup;
import com.harukiyu.hellnahcore.ranked.RankedAdminHandler;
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
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.UUID;

/*
 * Central /hellnah (/hn) administrative command router supporting both
 * in-game admins (group.admin+) and Console for live configuration and module CRUD.
 */
public final class HellnahAdminCommand implements BasicCommand {

    private static final List<String> SUBCOMMANDS = List.of(
            "createwarp", "delwarp", "listwarps", "setwarmup",
            "autobroadcast",
            "currency", "eco", "hnsaldo", "shopboost", "rtp", "fly",
            "homelimit", "kit", "changelog", "redeem",
            "level", "ranked", "daily", "enchant", "fish", "afkzone", "sellwand", "rpg", "jobs", "reload"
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
            case "setwarmup" -> handleSetWarmup(sender, tail);
            case "autobroadcast", "autobc" -> autoBroadcastCommands.handle(sender, tail);
            case "currency" -> EconomyCommands.handleCurrencyAdmin(plugin, sender, tail);
            case "eco" -> ecoCmd.handleEco(sender, tail);
            case "hnsaldo" -> handleHnSaldoAdmin(sender, tail);
            case "shopboost" -> shopBoostCommands.handle(sender, tail);
            case "rtp" -> RtpCommands.handleAdmin(plugin, sender, tail);
            case "fly" -> handleFlyAdmin(sender, tail);
            case "homelimit" -> homeLimitCmd.handleHomeLimit(sender, tail);
            case "kit" -> handleKitAdmin(sender, tail);
            case "changelog" -> handleChangelogAdmin(sender, tail);
            case "redeem" -> handleRedeemAdmin(sender, tail);
            case "level" -> handleLevelAdmin(sender, tail);
            case "ranked" -> RankedAdminHandler.handle(plugin, sender, tail);
            case "daily" -> handleDailyAdmin(sender, tail);
            case "enchant" -> handleEnchantAdmin(sender, tail);
            case "fish" -> handleFishAdmin(sender, tail);
            case "afkzone" -> handleAfkZoneAdmin(sender, tail);
            case "sellwand" -> handleSellWandAdmin(sender, tail);
            case "rpg" -> handleRpgAdmin(sender, tail);
            case "jobs" -> handleJobsAdmin(sender, tail);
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
            case "setwarmup" -> tail.length <= 1
                    ? filterPrefix(List.of("warp", "spawn", "tpa"), tail[0])
                    : (tail.length == 2 ? List.of("0", "3", "5", "10") : List.of());
            case "autobroadcast", "autobc" -> autoBroadcastCommands.suggestArgs(sender, tail);
            case "eco" -> ecoCmd.suggestEco(sender, tail);
            case "hnsaldo" -> suggestHnSaldoAdmin(tail);
            case "shopboost" -> shopBoostCommands.suggestFor(sender, tail);
            case "rtp" -> RtpCommands.suggestAdmin(tail);
            case "homelimit" -> homeLimitCmd.suggestHomeLimit(sender, tail);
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
            case "level" -> tail.length <= 1
                    ? filterPrefix(List.of("set", "addexp", "takeexp", "reset", "check", "boost"), tail[0])
                    : (tail.length == 2 && !tail[0].equalsIgnoreCase("boost") ? onlineNames(tail[1]) : List.of());
            case "ranked" -> RankedAdminHandler.suggest(plugin, tail);
            case "daily" -> tail.length <= 1
                    ? filterPrefix(List.of("reset", "setstreak", "reload"), tail[0])
                    : (tail.length == 2 && !tail[0].equalsIgnoreCase("reload") ? onlineNames(tail[1]) : List.of());
            case "enchant" -> suggestEnchantAdmin(tail);
            case "fish" -> suggestFishAdmin(tail);
            case "afkzone" -> suggestAfkZoneAdmin(tail);
            case "sellwand" -> suggestSellWandAdmin(tail);
            case "rpg" -> suggestRpgAdmin(tail);
            case "jobs" -> suggestJobsAdmin(tail);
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
     * Updates warp, spawn, or tpa warmup seconds live in-game or from Console.
     */
    private void handleSetWarmup(@NotNull CommandSender sender, @NotNull String[] args) {
        if (args.length < 2) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                    "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah setwarmup <warp|spawn|tpa> <seconds>"));
            return;
        }
        String type = args[0].toLowerCase(Locale.ROOT);
        int seconds = parseInt(args[1], -1);
        if (seconds < 0 || seconds > 60) {
            plugin.getMessageService().sendKey(sender, "general.invalid_input");
            return;
        }
        if (!plugin.getTeleportManager().setWarmupSeconds(type, seconds)) {
            plugin.getMessageService().sendKey(sender, "general.invalid_input");
            return;
        }
        plugin.getMessageService().sendKey(sender, "teleport.warmup_updated",
                Placeholder.unparsed("type", type),
                Placeholder.unparsed("seconds", String.valueOf(seconds)));
    }

    /*
     * Manages Player Level administration (/hellnah level <set|addexp|takeexp|reset|check|boost>).
     */
    private void handleLevelAdmin(@NotNull CommandSender sender, @NotNull String[] args) {
        if (args.length < 1) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                    "Usage: " + MessageService.hl(MessageStatus.WARNING,
                            "/hellnah level <set|addexp|takeexp|reset|check|boost> <args...>"));
            return;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("boost")) {
            if (args.length < 3) {
                plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                        "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah level boost <multiplier> <duration>"));
                return;
            }
            double mult;
            try {
                mult = Double.parseDouble(args[1]);
            } catch (NumberFormatException ex) {
                plugin.getMessageService().sendKey(sender, "general.invalid_input");
                return;
            }
            long sec = TextUtil.parseDurationSeconds(args[2]);
            if (sec <= 0L || mult < 1.0) {
                plugin.getMessageService().sendKey(sender, "general.invalid_input");
                return;
            }
            plugin.getLevelManager().startExpBoost(mult, sec);
            return;
        }
        if (args.length < 2) {
            plugin.getMessageService().sendKey(sender, "general.invalid_input");
            return;
        }
        UUID targetId = plugin.getPlayerDataManager().findUuidByName(args[1]);
        if (targetId == null) {
            plugin.getMessageService().sendKey(sender, "general.player_not_found",
                    Placeholder.unparsed("player", args[1]));
            return;
        }
        String targetName = plugin.getPlayerDataManager().getData(targetId).getUsername();
        switch (sub) {
            case "check" -> {
                int lv = plugin.getLevelManager().getLevel(targetId);
                long exp = plugin.getLevelManager().getExp(targetId);
                long req = plugin.getLevelManager().getRequiredExp(lv);
                plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                        MessageService.hl(MessageStatus.INFO, targetName) + " -> Lv." + lv + " (" + exp + "/" + req + " EXP)");
            }
            case "reset" -> {
                plugin.getLevelManager().resetAdmin(targetId);
                plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                        "Reset Player Level of " + MessageService.hl(MessageStatus.WARNING, targetName) + " to Lv. 1.");
            }
            case "set" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                int lv = parseInt(args[2], -1);
                if (lv < 1) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                plugin.getLevelManager().setLevelAdmin(targetId, lv);
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Set level of " + MessageService.hl(MessageStatus.SUCCESS, targetName) + " to Lv. " + lv + ".");
            }
            case "addexp" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                long amt = parseInt(args[2], -1);
                if (amt <= 0L) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                plugin.getLevelManager().addExpAdmin(targetId, amt);
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Added " + MessageService.hl(MessageStatus.SUCCESS, amt + " EXP") + " to " + targetName + ".");
            }
            case "takeexp" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                long amt = parseInt(args[2], -1);
                if (amt <= 0L) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                plugin.getLevelManager().takeExpAdmin(targetId, amt);
                plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                        "Deducted " + MessageService.hl(MessageStatus.WARNING, amt + " EXP") + " from " + targetName + ".");
            }
            default -> plugin.getMessageService().sendKey(sender, "general.invalid_input");
        }
    }

    /*
     * Handles /hellnah daily <reset|setstreak|reload> administrative subcommands.
     */
    private void handleDailyAdmin(@NotNull CommandSender sender, @NotNull String[] args) {
        if (args.length == 0) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                    "Usage: " + MessageService.hl(MessageStatus.INFO, "/hellnah daily <reset <player> | setstreak <player> <days> | reload>"));
            return;
        }
        String action = args[0].toLowerCase(Locale.ROOT);
        if (action.equals("reload")) {
            plugin.getDailyRewardManager().reload();
            plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                    "Reloaded " + MessageService.hl(MessageStatus.SUCCESS, "dailyrewards.yml") + ".");
            return;
        }
        if (args.length < 2) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                    "Usage: " + MessageService.hl(MessageStatus.INFO, "/hellnah daily " + action + " <player>"));
            return;
        }
        UUID targetUuid = plugin.getPlayerDataManager().findUuidByName(args[1]);
        if (targetUuid == null) {
            plugin.getMessageService().sendKey(sender, "general.player_not_found",
                    Placeholder.unparsed("player", args[1]));
            return;
        }
        switch (action) {
            case "reset" -> {
                plugin.getDailyRewardManager().adminReset(targetUuid);
                plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                        "Reset monthly daily attendance for " + MessageService.hl(MessageStatus.WARNING, args[1]) + ".");
            }
            case "setstreak" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                            "Usage: " + MessageService.hl(MessageStatus.INFO, "/hellnah daily setstreak <player> <days>"));
                    return;
                }
                int days = parseInt(args[2], -1);
                if (days < 0 || days > 31) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                plugin.getDailyRewardManager().adminSetStreak(targetUuid, days);
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Set daily login streak of " + MessageService.hl(MessageStatus.SUCCESS, args[1])
                                + " to " + MessageService.hl(MessageStatus.SUCCESS, days + " days") + ".");
            }
            default -> plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                    "Usage: " + MessageService.hl(MessageStatus.INFO, "/hellnah daily <reset <player> | setstreak <player> <days> | reload>"));
        }
    }

    /*
     * Handles /hellnah enchant <openmenu|givebook|givecharm|setupgrade|reload> NPC triggers and admin tools.
     */
    private void handleEnchantAdmin(@NotNull CommandSender sender, @NotNull String[] args) {
        if (args.length == 0) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                    "Usage: " + MessageService.hl(MessageStatus.INFO,
                            "/hellnah enchant <openmenu <player> | givebook <player> <enchant> [lvl] | givecharm <player> [amt] | setupgrade <player> <0..10> | reload>"));
            return;
        }
        String action = args[0].toLowerCase(Locale.ROOT);
        if (action.equals("reload")) {
            plugin.getCustomEnchantManager().reload();
            plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                    "Reloaded " + MessageService.hl(MessageStatus.SUCCESS, "custom-enchants.yml") + ".");
            return;
        }
        if (args.length < 2) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                    "Usage: " + MessageService.hl(MessageStatus.INFO, "/hellnah enchant " + action + " <player> ..."));
            return;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null || !target.isOnline()) {
            plugin.getMessageService().sendKey(sender, "general.player_not_found",
                    Placeholder.unparsed("player", args[1]));
            return;
        }

        switch (action) {
            case "openmenu" -> {
                if (!plugin.getCustomEnchantManager().isEnabled()) {
                    plugin.getMessageService().sendKey(target, "enchant.disabled");
                    return;
                }
                plugin.getEnchantDialogMenu().openMain(target);
            }
            case "openshop" -> {
                if (!plugin.getCustomEnchantManager().isEnabled()) {
                    plugin.getMessageService().sendKey(target, "enchant.disabled");
                    return;
                }
                plugin.getEnchantDialogMenu().openRandomBookShop(target);
            }
            case "givebook" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                            "Usage: " + MessageService.hl(MessageStatus.INFO, "/hellnah enchant givebook <player> <enchant> [level]"));
                    return;
                }
                CustomEnchantType type = CustomEnchantType.fromId(args[2]);
                if (type == null) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                int level = args.length >= 4 ? parseInt(args[3], 1) : 1;
                int clamped = Math.max(1, Math.min(type.getMaxLevel(), level));
                ItemStack book = CustomEnchantData.createEnchantBook(type, clamped);
                giveOrDrop(target, book);
                plugin.getWorthDisplayManager().refreshInventory(target);
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Gave " + MessageService.hl(MessageStatus.SUCCESS, type.getDisplayName() + " " + CustomEnchantData.toRoman(clamped))
                                + " book to " + MessageService.hl(MessageStatus.SUCCESS, target.getName()) + ".");
            }
            case "giverandombook" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                            "Usage: " + MessageService.hl(MessageStatus.INFO, "/hellnah enchant giverandombook <player> <rarity> [amount]"));
                    return;
                }
                EnchantGroup group = EnchantGroup.fromName(args[2]);
                if (group == null) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                int amt = args.length >= 4 ? Math.max(1, Math.min(64, parseInt(args[3], 1))) : 1;
                ItemStack star = CustomEnchantData.createRandomBook(group, amt);
                giveOrDrop(target, star);
                plugin.getWorthDisplayManager().refreshInventory(target);
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Gave " + MessageService.hl(MessageStatus.SUCCESS, amt + "x " + group.getDisplayName() + " Random Book")
                                + " to " + MessageService.hl(MessageStatus.SUCCESS, target.getName()) + ".");
            }
            case "givecharm" -> {
                int amt = args.length >= 3 ? Math.max(1, Math.min(64, parseInt(args[2], 1))) : 1;
                ItemStack charm = CustomEnchantData.createProtectionCharm(amt);
                giveOrDrop(target, charm);
                plugin.getWorthDisplayManager().refreshInventory(target);
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Gave " + MessageService.hl(MessageStatus.SUCCESS, amt + "x Protection Charm")
                                + " to " + MessageService.hl(MessageStatus.SUCCESS, target.getName()) + ".");
            }
            case "setupgrade" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                            "Usage: " + MessageService.hl(MessageStatus.INFO, "/hellnah enchant setupgrade <player> <0..10>"));
                    return;
                }
                int level = parseInt(args[2], -1);
                if (level < 0 || level > CustomEnchantData.MAX_UPGRADE_LEVEL) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                ItemStack hand = target.getInventory().getItemInMainHand();
                if (!EnchantTargetCategory.isUpgradeableItem(hand.getType())) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            MessageService.hl(MessageStatus.WARNING, target.getName()) + " is not holding an upgradeable tool/weapon/armor item.");
                    return;
                }
                CustomEnchantData.setUpgradeLevel(hand, level);
                target.getInventory().setItemInMainHand(hand);
                plugin.getWorthDisplayManager().refreshInventory(target);
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Set upgrade tier of " + MessageService.hl(MessageStatus.SUCCESS, target.getName())
                                + "'s held item to " + MessageService.hl(MessageStatus.SUCCESS, "+" + level) + ".");
            }
            default -> plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                    "Usage: " + MessageService.hl(MessageStatus.INFO,
                            "/hellnah enchant <openmenu <player> | openshop <player> | givebook <player> <enchant> [lvl] | giverandombook <player> <rarity> [amt] | givecharm <player> [amt] | setupgrade <player> <0..10> | reload>"));
        }
    }

    /*
     * Provides tab completion for /hellnah enchant administrative subcommands.
     */
    private @NotNull List<String> suggestEnchantAdmin(@NotNull String[] args) {
        if (args.length <= 1) {
            return filterPrefix(List.of("openmenu", "openshop", "givebook", "giverandombook", "givecharm", "setupgrade", "reload"), args.length == 0 ? "" : args[0]);
        }
        String action = args[0].toLowerCase(Locale.ROOT);
        if (action.equals("reload")) {
            return List.of();
        }
        if (args.length == 2) {
            return onlineNames(args[1]);
        }
        if (action.equals("givebook") && args.length == 3) {
            String pfx = args[2].toLowerCase(Locale.ROOT);
            List<String> ids = new ArrayList<>();
            for (CustomEnchantType type : CustomEnchantType.values()) {
                if (type.getId().startsWith(pfx)) {
                    ids.add(type.getId());
                }
            }
            return ids;
        }
        if (action.equals("giverandombook") && args.length == 3) {
            String pfx = args[2].toLowerCase(Locale.ROOT);
            List<String> groups = new ArrayList<>();
            for (EnchantGroup g : EnchantGroup.values()) {
                String low = g.name().toLowerCase(Locale.ROOT);
                if (low.startsWith(pfx)) {
                    groups.add(low);
                }
            }
            return groups;
        }
        if (action.equals("giverandombook") && args.length == 4) {
            return List.of("1", "3", "5", "10");
        }
        if (action.equals("setupgrade") && args.length == 3) {
            return List.of("0", "1", "3", "5", "8", "10");
        }
        return List.of();
    }

    /*
     * Places an ItemStack into a player inventory or safely drops overflow at their feet.
     */
    private static void giveOrDrop(@NotNull Player target, @NotNull ItemStack item) {
        java.util.Map<Integer, ItemStack> overflow = target.getInventory().addItem(item);
        for (ItemStack extra : overflow.values()) {
            if (extra != null && !extra.getType().isAir()) {
                target.getWorld().dropItemNaturally(target.getLocation(), extra);
            }
        }
    }

    /*
     * Manages synchronized hn-saldo balances via the external PlayerPoints MySQL bridge.
     */
    private void handleHnSaldoAdmin(@NotNull CommandSender sender, @NotNull String[] args) {
        PlayerPointsBridge bridge = plugin.getPlayerPointsBridge();
        if (args.length < 1) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                    "Usage: " + MessageService.hl(MessageStatus.WARNING,
                            "/hellnah hnsaldo <give|take|set|check|sync|reload> [player] [amount]"));
            return;
        }
        String action = args[0].toLowerCase(Locale.ROOT);
        if (action.equals("reload")) {
            bridge.reload();
            plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                    "Reloaded " + MessageService.hl(MessageStatus.SUCCESS, "playerpoints.yml")
                            + " bridge (active=" + bridge.isActive() + ").");
            return;
        }
        if (action.equals("sync")) {
            if (args.length >= 2) {
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) {
                    plugin.getMessageService().sendKey(sender, "general.player_not_found");
                    return;
                }
                bridge.refreshPlayerAsync(target.getUniqueId());
                plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                        "Queued hn-saldo MySQL sync for " + MessageService.hl(MessageStatus.INFO, target.getName()) + ".");
            } else {
                bridge.refreshAllOnlineAsync();
                plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                        "Queued hn-saldo MySQL sync for all online players.");
            }
            return;
        }
        if (args.length < 2) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                    "Usage: " + MessageService.hl(MessageStatus.WARNING,
                            "/hellnah hnsaldo <give|take|set|check> <player> [amount]"));
            return;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        UUID targetUuid = target != null ? target.getUniqueId() : Bukkit.getOfflinePlayer(args[1]).getUniqueId();
        String targetName = target != null ? target.getName() : args[1];
        String currencyId = bridge.getLinkedCurrencyId();

        switch (action) {
            case "check" -> {
                int pts = bridge.isActive()
                        ? bridge.getCachedPoints(targetUuid)
                        : (int) Math.max(0L, Math.round(plugin.getEconomyManager().getBalance(targetUuid, currencyId)));
                plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                        MessageService.hl(MessageStatus.INFO, targetName) + " hn-saldo: "
                                + MessageService.hl(MessageStatus.INFO, PlayerPointsBridge.formatPoints(pts))
                                + " (" + (bridge.isActive() ? "MySQL Bridge" : "Local Fallback") + ")");
            }
            case "give", "add" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah hnsaldo give <player> <amount>"));
                    return;
                }
                int amount = parseInt(args[2], 0);
                if (amount <= 0) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                boolean ok = plugin.getEconomyManager().deposit(targetUuid, targetName, currencyId, amount);
                plugin.getMessageService().sendStatus(sender, ok ? MessageStatus.SUCCESS : MessageStatus.ERROR,
                        ok ? "Added " + MessageService.hl(MessageStatus.SUCCESS, PlayerPointsBridge.formatPoints(amount))
                                + " hn-saldo to " + MessageService.hl(MessageStatus.SUCCESS, targetName) + "."
                                : "Failed to update hn-saldo for " + targetName + ".");
            }
            case "take", "remove" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah hnsaldo take <player> <amount>"));
                    return;
                }
                int amount = parseInt(args[2], 0);
                if (amount <= 0) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                boolean ok = plugin.getEconomyManager().withdraw(targetUuid, targetName, currencyId, amount);
                plugin.getMessageService().sendStatus(sender, ok ? MessageStatus.SUCCESS : MessageStatus.ERROR,
                        ok ? "Took " + MessageService.hl(MessageStatus.SUCCESS, PlayerPointsBridge.formatPoints(amount))
                                + " hn-saldo from " + MessageService.hl(MessageStatus.SUCCESS, targetName) + "."
                                : "Insufficient hn-saldo or update failed for " + targetName + ".");
            }
            case "set" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah hnsaldo set <player> <amount>"));
                    return;
                }
                int amount = Math.max(0, parseInt(args[2], -1));
                if (parseInt(args[2], -1) < 0) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                plugin.getEconomyManager().setBalance(targetUuid, targetName, currencyId, amount);
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Set " + MessageService.hl(MessageStatus.SUCCESS, targetName) + "'s hn-saldo to "
                                + MessageService.hl(MessageStatus.SUCCESS, PlayerPointsBridge.formatPoints(amount)) + ".");
            }
            default -> plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                    "Usage: " + MessageService.hl(MessageStatus.WARNING,
                            "/hellnah hnsaldo <give|take|set|check|sync|reload> [player] [amount]"));
        }
    }

    /*
     * Provides tab completion for /hellnah hnsaldo administrative subcommands.
     */
    private @NotNull List<String> suggestHnSaldoAdmin(@NotNull String[] args) {
        if (args.length <= 1) {
            return filterPrefix(List.of("give", "take", "set", "check", "sync", "reload"), args.length == 0 ? "" : args[0]);
        }
        String action = args[0].toLowerCase(Locale.ROOT);
        if (action.equals("reload")) {
            return List.of();
        }
        if (args.length == 2) {
            return onlineNames(args[1]);
        }
        if (args.length == 3 && (action.equals("give") || action.equals("take") || action.equals("set"))) {
            return List.of("100", "500", "1000", "5000");
        }
        return List.of();
    }

    /*
     * Manages Custom Fishing worlds, Spawn Tournament schedules, manual start/stop, Fish Market NPC opens, and Hologram.
     */
    private void handleFishAdmin(@NotNull CommandSender sender, @NotNull String[] args) {
        FishingManager fm = plugin.getFishingManager();
        if (args.length < 1) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                    "Usage: " + MessageService.hl(MessageStatus.INFO,
                            "/hellnah fish <openshop <player> | start [mins] [largest|total] | stop | addschedule <HH:mm> <mins> [largest|total] | removeschedule <HH:mm> | listschedules | sethologram | removehologram | addworld <world> | removeworld <world> | reload>"));
            return;
        }
        String action = args[0].toLowerCase(Locale.ROOT);
        switch (action) {
            case "openshop" -> {
                if (args.length < 2) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah fish openshop <player>"));
                    return;
                }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null || !target.isOnline()) {
                    plugin.getMessageService().sendKey(sender, "general.player_not_found",
                            Placeholder.unparsed("player", args[1]));
                    return;
                }
                plugin.getFishingDialogMenu().openShop(target);
            }
            case "start" -> {
                int mins = args.length >= 2 ? Math.max(1, parseInt(args[1], 15)) : 15;
                FishingManager.TournamentMode mode = args.length >= 3
                        ? FishingManager.TournamentMode.fromInput(args[2])
                        : FishingManager.TournamentMode.LARGEST_FISH;
                if (fm.startTournament(mins, mode)) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                            "Started Fishing Tournament (" + mode.name() + ", " + mins + "m).");
                } else {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING, "A Fishing Tournament is already running.");
                }
            }
            case "stop" -> {
                if (fm.stopTournament(true)) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS, "Stopped active Fishing Tournament and paid rewards.");
                } else {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING, "No active Fishing Tournament to stop.");
                }
            }
            case "addschedule" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah fish addschedule <HH:mm> <duration_minutes> [largest|total]"));
                    return;
                }
                int mins = Math.max(1, parseInt(args[2], 15));
                FishingManager.TournamentMode mode = args.length >= 4
                        ? FishingManager.TournamentMode.fromInput(args[3])
                        : FishingManager.TournamentMode.LARGEST_FISH;
                if (fm.addSchedule(args[1], mins, mode)) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                            "Scheduled Fishing Tournament at " + MessageService.hl(MessageStatus.SUCCESS, args[1])
                                    + " (" + mins + "m, " + mode.name() + ").");
                } else {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "Invalid time format! Use HH:mm (e.g. 19:30).");
                }
            }
            case "removeschedule" -> {
                if (args.length < 2) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah fish removeschedule <HH:mm>"));
                    return;
                }
                if (fm.removeSchedule(args[1])) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                            "Removed fishing schedule " + MessageService.hl(MessageStatus.SUCCESS, args[1]) + ".");
                } else {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING, "No schedule found at " + args[1] + ".");
                }
            }
            case "listschedules" -> {
                List<FishingManager.TournamentSchedule> all = fm.getSchedules();
                if (all.isEmpty()) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.INFO, "No fishing tournament schedules configured.");
                    return;
                }
                StringBuilder sb = new StringBuilder("Fishing Tournament Schedules (" + all.size() + "):");
                for (FishingManager.TournamentSchedule sc : all) {
                    sb.append("<newline>- ").append(MessageService.hl(MessageStatus.INFO, sc.timeHHmm()))
                            .append(" (").append(sc.durationMinutes()).append("m, ").append(sc.mode().name()).append(")");
                }
                plugin.getMessageService().sendStatus(sender, MessageStatus.INFO, sb.toString());
            }
            case "sethologram" -> {
                if (!(sender instanceof Player player)) {
                    plugin.getMessageService().sendKey(sender, "general.only_players");
                    return;
                }
                fm.setHologramLocation(player.getLocation().add(0, 1.5, 0));
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Spawned Fishing Tournament Leaderboard Hologram at your location.");
            }
            case "removehologram" -> {
                fm.removeHologram();
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS, "Removed Fishing Tournament Hologram.");
            }
            case "addworld" -> {
                if (args.length < 2) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah fish addworld <world>"));
                    return;
                }
                fm.addAllowedWorld(args[1]);
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Enabled Custom Fishing in world " + MessageService.hl(MessageStatus.SUCCESS, args[1]) + ".");
            }
            case "removeworld" -> {
                if (args.length < 2) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah fish removeworld <world>"));
                    return;
                }
                fm.removeAllowedWorld(args[1]);
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Disabled Custom Fishing in world " + MessageService.hl(MessageStatus.SUCCESS, args[1]) + ".");
            }
            case "reload" -> {
                fm.reload();
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Reloaded " + MessageService.hl(MessageStatus.SUCCESS, "fishing.yml") + ".");
            }
            default -> plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                    "Usage: " + MessageService.hl(MessageStatus.INFO,
                            "/hellnah fish <openshop|start|stop|addschedule|removeschedule|listschedules|sethologram|removehologram|addworld|removeworld|reload>"));
        }
    }

    /*
     * Provides tab completion for /hellnah fish administrative subcommands.
     */
    private @NotNull List<String> suggestFishAdmin(@NotNull String[] args) {
        if (args.length <= 1) {
            return filterPrefix(List.of("openshop", "start", "stop", "addschedule", "removeschedule",
                    "listschedules", "sethologram", "removehologram", "addworld", "removeworld", "reload"),
                    args.length == 0 ? "" : args[0]);
        }
        String action = args[0].toLowerCase(Locale.ROOT);
        if (action.equals("openshop") && args.length == 2) {
            return onlineNames(args[1]);
        }
        if (action.equals("start")) {
            return args.length == 2 ? List.of("10", "15", "20", "30") : (args.length == 3 ? List.of("largest", "total") : List.of());
        }
        if (action.equals("addschedule")) {
            return switch (args.length) {
                case 2 -> List.of("13:00", "17:00", "20:00");
                case 3 -> List.of("15", "20", "30");
                case 4 -> List.of("largest", "total");
                default -> List.of();
            };
        }
        if (action.equals("removeschedule") && args.length == 2) {
            return plugin.getFishingManager().getSchedules().stream().map(FishingManager.TournamentSchedule::timeHHmm).toList();
        }
        if ((action.equals("addworld") || action.equals("removeworld")) && args.length == 2) {
            return Bukkit.getWorlds().stream().map(org.bukkit.World::getName).toList();
        }
        return List.of();
    }

    /*
     * Manages AFK Zones, per-region IP limits, reward intervals, and custom rarity rewards (held item or console cmd).
     */
    private void handleAfkZoneAdmin(@NotNull CommandSender sender, @NotNull String[] args) {
        AfkZoneManager azm = plugin.getAfkZoneManager();
        if (args.length < 1) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                    "Usage: " + MessageService.hl(MessageStatus.INFO,
                            "/hellnah afkzone <wand | create <name> | delete <name> | list | info <name> | setinterval <name> <sec> | setiplimit <name> <max|-1> | setperm <name> <perm|none> | toggle <name> | addrewarditem <name> <rarity> [display...] | addrewardcmd <name> <rarity> <cmd...> | listrewards <name> [rarity] | removereward <name> <rarity> <index> | setweight <name> <rarity> <weight> | reload>"));
            return;
        }
        String action = args[0].toLowerCase(Locale.ROOT);
        switch (action) {
            case "wand" -> {
                if (!(sender instanceof Player player)) {
                    plugin.getMessageService().sendKey(sender, "general.only_players");
                    return;
                }
                giveOrDrop(player, azm.createSelectionWand());
                plugin.getMessageService().sendStatus(player, MessageStatus.SUCCESS,
                        "Given " + MessageService.hl(MessageStatus.SUCCESS, "AFK Zone Selection Wand") + ".");
            }
            case "create" -> {
                if (!(sender instanceof Player player)) {
                    plugin.getMessageService().sendKey(sender, "general.only_players");
                    return;
                }
                if (args.length < 2) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah afkzone create <name>"));
                    return;
                }
                AfkZoneRegion created = azm.createZoneFromSelection(player.getUniqueId(), args[1]);
                if (created == null) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR,
                            "Select Pos1 & Pos2 with /hellnah afkzone wand first, or zone name already exists.");
                    return;
                }
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Created AFK Zone " + MessageService.hl(MessageStatus.SUCCESS, created.getName())
                                + " (interval=" + created.getRewardIntervalSeconds() + "s, ip-limit=" + created.getMaxAccountsPerIp()
                                + ", blocks=" + created.volume() + ").");
            }
            case "delete", "remove" -> {
                if (args.length < 2) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah afkzone delete <name>"));
                    return;
                }
                if (azm.deleteZone(args[1])) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                            "Deleted AFK Zone " + MessageService.hl(MessageStatus.SUCCESS, args[1]) + ".");
                } else {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "AFK Zone not found: " + args[1]);
                }
            }
            case "list" -> {
                Collection<AfkZoneRegion> all = azm.getAllZones();
                if (all.isEmpty()) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.INFO, "No AFK Zones configured yet.");
                    return;
                }
                StringBuilder sb = new StringBuilder("AFK Zones (" + all.size() + "):");
                for (AfkZoneRegion z : all) {
                    sb.append("<newline>- ").append(MessageService.hl(MessageStatus.INFO, z.getName()))
                            .append(" [").append(z.isEnabled() ? "ON" : "OFF").append("] interval=")
                            .append(z.getRewardIntervalSeconds()).append("s, ip-limit=").append(z.getMaxAccountsPerIp());
                }
                plugin.getMessageService().sendStatus(sender, MessageStatus.INFO, sb.toString());
            }
            case "info" -> {
                if (args.length < 2) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah afkzone info <name>"));
                    return;
                }
                AfkZoneRegion z = azm.getZone(args[1]);
                if (z == null) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "AFK Zone not found: " + args[1]);
                    return;
                }
                plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                        "AFK Zone " + MessageService.hl(MessageStatus.INFO, z.getName())
                                + "<newline>Enabled: " + z.isEnabled()
                                + " | Interval: " + z.getRewardIntervalSeconds() + "s"
                                + " | IP Limit: " + (z.getMaxAccountsPerIp() < 0 ? "Unlimited" : z.getMaxAccountsPerIp())
                                + "<newline>Permission: " + (z.getRequiredPermission().isEmpty() ? "(none)" : z.getRequiredPermission())
                                + "<newline>Region: " + z.getWorldName() + " (" + z.getMinX() + "," + z.getMinY() + "," + z.getMinZ()
                                + " -> " + z.getMaxX() + "," + z.getMaxY() + "," + z.getMaxZ() + ")");
            }
            case "setinterval" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah afkzone setinterval <name> <seconds>"));
                    return;
                }
                AfkZoneRegion z = azm.getZone(args[1]);
                if (z == null) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "AFK Zone not found: " + args[1]);
                    return;
                }
                int secs = Math.max(10, parseInt(args[2], 600));
                z.setRewardIntervalSeconds(secs);
                azm.save();
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Set reward interval for " + MessageService.hl(MessageStatus.SUCCESS, z.getName()) + " to " + secs + "s.");
            }
            case "setiplimit" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah afkzone setiplimit <name> <max|-1>"));
                    return;
                }
                AfkZoneRegion z = azm.getZone(args[1]);
                if (z == null) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "AFK Zone not found: " + args[1]);
                    return;
                }
                int limit = parseInt(args[2], 2);
                z.setMaxAccountsPerIp(limit);
                azm.save();
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Set per-IP account limit for " + MessageService.hl(MessageStatus.SUCCESS, z.getName())
                                + " to " + (limit < 0 ? "Unlimited" : limit) + ".");
            }
            case "setperm" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah afkzone setperm <name> <perm|none>"));
                    return;
                }
                AfkZoneRegion z = azm.getZone(args[1]);
                if (z == null) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "AFK Zone not found: " + args[1]);
                    return;
                }
                String perm = args[2].equalsIgnoreCase("none") ? "" : args[2];
                z.setRequiredPermission(perm);
                azm.save();
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Updated permission for " + MessageService.hl(MessageStatus.SUCCESS, z.getName())
                                + " to " + (perm.isEmpty() ? "(none)" : perm) + ".");
            }
            case "toggle" -> {
                if (args.length < 2) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah afkzone toggle <name>"));
                    return;
                }
                AfkZoneRegion z = azm.getZone(args[1]);
                if (z == null) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "AFK Zone not found: " + args[1]);
                    return;
                }
                z.setEnabled(!z.isEnabled());
                azm.save();
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "AFK Zone " + MessageService.hl(MessageStatus.SUCCESS, z.getName())
                                + " is now " + (z.isEnabled() ? "ENABLED" : "DISABLED") + ".");
            }
            case "addrewarditem" -> {
                if (!(sender instanceof Player player)) {
                    plugin.getMessageService().sendKey(sender, "general.only_players");
                    return;
                }
                if (args.length < 3) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah afkzone addrewarditem <name> <rarity> [display...]"));
                    return;
                }
                AfkZoneRegion z = azm.getZone(args[1]);
                AfkZoneRarity rarity = AfkZoneRarity.fromName(args[2]);
                if (z == null || rarity == null) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                ItemStack hand = player.getInventory().getItemInMainHand();
                if (hand.getType().isAir()) {
                    plugin.getMessageService().sendStatus(player, MessageStatus.WARNING, "Hold an item in your Main Hand to add as reward!");
                    return;
                }
                String display = args.length >= 4 ? String.join(" ", Arrays.copyOfRange(args, 3, args.length)) : null;
                azm.addHeldItemReward(z, rarity, hand.clone(), display);
                plugin.getMessageService().sendStatus(player, MessageStatus.SUCCESS,
                        "Added held item reward to " + MessageService.hl(MessageStatus.SUCCESS, z.getName())
                                + " [" + rarity.getDisplayName() + "].");
            }
            case "addrewardcmd" -> {
                if (args.length < 4) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah afkzone addrewardcmd <name> <rarity> <command...>"));
                    return;
                }
                AfkZoneRegion z = azm.getZone(args[1]);
                AfkZoneRarity rarity = AfkZoneRarity.fromName(args[2]);
                if (z == null || rarity == null) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                String cmd = String.join(" ", Arrays.copyOfRange(args, 3, args.length));
                azm.addCommandReward(z, rarity, cmd, null);
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Added console command reward to " + MessageService.hl(MessageStatus.SUCCESS, z.getName())
                                + " [" + rarity.getDisplayName() + "].");
            }
            case "listrewards" -> {
                if (args.length < 2) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah afkzone listrewards <name> [rarity]"));
                    return;
                }
                AfkZoneRegion z = azm.getZone(args[1]);
                if (z == null) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "AFK Zone not found: " + args[1]);
                    return;
                }
                AfkZoneRarity filter = args.length >= 3 ? AfkZoneRarity.fromName(args[2]) : null;
                StringBuilder sb = new StringBuilder("Rewards for " + z.getName() + ":");
                for (AfkZoneRarity r : AfkZoneRarity.values()) {
                    if (filter != null && filter != r) {
                        continue;
                    }
                    List<AfkZoneReward> list = z.getRewards(r);
                    sb.append("<newline>").append(r.getColorTag()).append(r.getDisplayName()).append(r.getColorCloseTag())
                            .append(" (weight=").append(z.getRarityWeight(r)).append("):");
                    for (int i = 0; i < list.size(); i++) {
                        sb.append("<newline>  #").append(i + 1).append(" ").append(TextUtil.escape(list.get(i).displayName()));
                    }
                }
                plugin.getMessageService().sendStatus(sender, MessageStatus.INFO, sb.toString());
            }
            case "removereward" -> {
                if (args.length < 4) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah afkzone removereward <name> <rarity> <index>"));
                    return;
                }
                AfkZoneRegion z = azm.getZone(args[1]);
                AfkZoneRarity rarity = AfkZoneRarity.fromName(args[2]);
                if (z == null || rarity == null) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                int idx = parseInt(args[3], -1);
                if (azm.removeReward(z, rarity, idx)) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                            "Removed reward #" + idx + " from " + z.getName() + " [" + rarity.getDisplayName() + "].");
                } else {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "Invalid reward index: " + args[3]);
                }
            }
            case "setweight" -> {
                if (args.length < 4) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah afkzone setweight <name> <rarity> <weight>"));
                    return;
                }
                AfkZoneRegion z = azm.getZone(args[1]);
                AfkZoneRarity rarity = AfkZoneRarity.fromName(args[2]);
                if (z == null || rarity == null) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                double w;
                try {
                    w = Double.parseDouble(args[3].trim());
                } catch (NumberFormatException ex) {
                    plugin.getMessageService().sendKey(sender, "general.invalid_input");
                    return;
                }
                z.setRarityWeight(rarity, w);
                azm.save();
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Set weight for " + z.getName() + " [" + rarity.getDisplayName() + "] to " + w + ".");
            }
            case "reload" -> {
                azm.reload();
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Reloaded " + MessageService.hl(MessageStatus.SUCCESS, "afkzone.yml") + ".");
            }
            default -> plugin.getMessageService().sendStatus(sender, MessageStatus.INFO,
                    "Usage: " + MessageService.hl(MessageStatus.INFO,
                            "/hellnah afkzone <wand|create|delete|list|info|setinterval|setiplimit|setperm|toggle|addrewarditem|addrewardcmd|listrewards|removereward|setweight|reload>"));
        }
    }

    /*
     * Provides tab completion for /hellnah afkzone administrative subcommands.
     */
    private @NotNull List<String> suggestAfkZoneAdmin(@NotNull String[] args) {
        if (args.length <= 1) {
            return filterPrefix(List.of("wand", "create", "delete", "list", "info", "setinterval", "setiplimit",
                    "setperm", "toggle", "addrewarditem", "addrewardcmd", "listrewards", "removereward", "setweight", "reload"),
                    args.length == 0 ? "" : args[0]);
        }
        String action = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2 && !action.equals("wand") && !action.equals("list") && !action.equals("reload") && !action.equals("create")) {
            String pfx = args[1].toLowerCase(Locale.ROOT);
            return plugin.getAfkZoneManager().getAllZones().stream().map(AfkZoneRegion::getName)
                    .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(pfx)).toList();
        }
        if (args.length == 3 && (action.equals("addrewarditem") || action.equals("addrewardcmd")
                || action.equals("listrewards") || action.equals("removereward") || action.equals("setweight"))) {
            String pfx = args[2].toLowerCase(Locale.ROOT);
            List<String> rarities = new ArrayList<>();
            for (AfkZoneRarity r : AfkZoneRarity.values()) {
                String low = r.name().toLowerCase(Locale.ROOT);
                if (low.startsWith(pfx)) {
                    rarities.add(low);
                }
            }
            return rarities;
        }
        if (args.length == 3 && action.equals("setinterval")) {
            return List.of("300", "600", "900", "1200");
        }
        if (args.length == 3 && action.equals("setiplimit")) {
            return List.of("-1", "1", "2", "3");
        }
        return List.of();
    }

    /*
     * Handles /hellnah sellwand administrative commands (give, live multiplier/uses/cooldown tuning, list, reload).
     */
    private void handleSellWandAdmin(@NotNull CommandSender sender, @NotNull String[] args) {
        SellWandManager swm = plugin.getSellWandManager();
        if (args.length == 0) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                    "Usage: " + MessageService.hl(MessageStatus.WARNING,
                            "/hellnah sellwand <give <player> <tier> [uses] [mult] | setmultiplier <tier> <mult> | setuses <tier> <uses|-1> | setcooldown <tier> <ms> | list | reload>"));
            return;
        }
        String action = args[0].toLowerCase(Locale.ROOT);
        switch (action) {
            case "give" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah sellwand give <player> <tier> [uses] [multiplier]"));
                    return;
                }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "Player not found: " + args[1]);
                    return;
                }
                SellWandTier tier = swm.getTier(args[2]);
                if (tier == null) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "Unknown Sell Wand tier: " + args[2]);
                    return;
                }
                Integer usesOverride = args.length >= 4 ? parseInt(args[3], tier.getDefaultUses()) : null;
                Double multOverride = args.length >= 5 ? parseDouble(args[4], -1.0) : null;
                if (multOverride != null && multOverride <= 0.0) {
                    multOverride = null;
                }
                ItemStack wand = swm.createSellWand(tier, usesOverride, multOverride, target);
                Map<Integer, ItemStack> overflow = target.getInventory().addItem(wand);
                for (ItemStack drop : overflow.values()) {
                    target.getWorld().dropItemNaturally(target.getLocation(), drop);
                }
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Gave " + tier.getColorTag() + tier.getDisplayName() + " Sell Wand" + tier.getColorCloseTag()
                                + " to " + MessageService.hl(MessageStatus.SUCCESS, target.getName()) + ".");
            }
            case "setmultiplier" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah sellwand setmultiplier <tier> <multiplier>"));
                    return;
                }
                double mult = parseDouble(args[2], -1.0);
                if (mult < 0.1 || mult > 20.0) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "Multiplier must be between 0.1 and 20.0.");
                    return;
                }
                if (!swm.setTierMultiplier(args[1], mult)) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "Unknown Sell Wand tier: " + args[1]);
                    return;
                }
                SellWandTier updated = swm.getTier(args[1]);
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Updated " + (updated != null ? updated.getDisplayName() : args[1]) + " Sell Wand multiplier to "
                                + MessageService.hl(MessageStatus.SUCCESS, com.harukiyu.hellnahcore.shop.ShopBoostManager.formatMult(mult) + "x")
                                + " (online wands refreshed automatically).");
            }
            case "setuses" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah sellwand setuses <tier> <uses|-1>"));
                    return;
                }
                int uses = parseInt(args[2], -2);
                if (uses < -1 || uses == 0) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "Uses must be -1 (unlimited) or >= 1.");
                    return;
                }
                if (!swm.setTierDefaultUses(args[1], uses)) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "Unknown Sell Wand tier: " + args[1]);
                    return;
                }
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Updated default uses for tier " + MessageService.hl(MessageStatus.SUCCESS, args[1])
                                + " to " + MessageService.hl(MessageStatus.SUCCESS, uses < 0 ? "Unlimited" : String.valueOf(uses)) + ".");
            }
            case "setcooldown" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah sellwand setcooldown <tier> <milliseconds>"));
                    return;
                }
                long cd = Math.max(0L, parseInt(args[2], 0));
                if (!swm.setTierCooldown(args[1], cd)) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "Unknown Sell Wand tier: " + args[1]);
                    return;
                }
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Updated cooldown for tier " + MessageService.hl(MessageStatus.SUCCESS, args[1])
                                + " to " + MessageService.hl(MessageStatus.SUCCESS, cd + "ms") + ".");
            }
            case "list" -> {
                StringBuilder sb = new StringBuilder("<bold>Sell Wand Tiers:</bold>");
                for (SellWandTier t : swm.getTiers()) {
                    sb.append("<newline>- ").append(t.getColorTag()).append(t.getDisplayName()).append(t.getColorCloseTag())
                            .append(" <gray>(").append(t.getId()).append(") | Mult: </gray><white>")
                            .append(com.harukiyu.hellnahcore.shop.ShopBoostManager.formatMult(t.getMultiplier())).append("x</white>")
                            .append("<gray> | Uses: </gray><white>")
                            .append(t.getDefaultUses() < 0 ? "Unlimited" : t.getDefaultUses()).append("</white>")
                            .append("<gray> | Cooldown: </gray><white>").append(t.getCooldownMs()).append("ms</white>");
                }
                plugin.getMessageService().sendStatus(sender, MessageStatus.INFO, sb.toString());
            }
            case "reload" -> {
                swm.reload();
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Reloaded " + MessageService.hl(MessageStatus.SUCCESS, "sellwands.yml") + " and synced online wands.");
            }
            default -> plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                    "Usage: " + MessageService.hl(MessageStatus.WARNING,
                            "/hellnah sellwand <give|setmultiplier|setuses|setcooldown|list|reload>"));
        }
    }

    /*
     * Provides tab completion for /hellnah sellwand administrative subcommands.
     */
    private @NotNull List<String> suggestSellWandAdmin(@NotNull String[] args) {
        if (args.length <= 1) {
            return filterPrefix(List.of("give", "setmultiplier", "setuses", "setcooldown", "list", "reload"),
                    args.length == 0 ? "" : args[0]);
        }
        String action = args[0].toLowerCase(Locale.ROOT);
        if (action.equals("give")) {
            if (args.length == 2) {
                return onlineNames(args[1]);
            }
            if (args.length == 3) {
                String pfx = args[2].toLowerCase(Locale.ROOT);
                return plugin.getSellWandManager().getTiers().stream().map(SellWandTier::getId)
                        .filter(id -> id.startsWith(pfx)).toList();
            }
            if (args.length == 4) {
                return List.of("100", "250", "500", "1000", "-1");
            }
            if (args.length == 5) {
                return List.of("1.0", "1.25", "1.5", "2.0");
            }
        }
        if ((action.equals("setmultiplier") || action.equals("setuses") || action.equals("setcooldown")) && args.length == 2) {
            String pfx = args[1].toLowerCase(Locale.ROOT);
            return plugin.getSellWandManager().getTiers().stream().map(SellWandTier::getId)
                    .filter(id -> id.startsWith(pfx)).toList();
        }
        if (action.equals("setmultiplier") && args.length == 3) {
            return List.of("1.0", "1.1", "1.25", "1.4", "1.5", "1.6", "2.0");
        }
        if (action.equals("setuses") && args.length == 3) {
            return List.of("-1", "100", "250", "500", "1000");
        }
        if (action.equals("setcooldown") && args.length == 3) {
            return List.of("0", "500", "1000", "1500", "2000");
        }
        return List.of();
    }

    /*
     * Handles /hellnah rpg administrative commands (info, setlevel, addxp, reset, reload).
     */
    private void handleRpgAdmin(@NotNull CommandSender sender, @NotNull String[] args) {
        RpgSkillManager rsm = plugin.getRpgSkillManager();
        if (args.length == 0) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                    "Usage: " + MessageService.hl(MessageStatus.WARNING,
                            "/hellnah rpg <info <player> | setlevel <player> <skill> <lvl> | addxp <player> <skill> <xp> | reset <player> [skill] | reload>"));
            return;
        }
        String action = args[0].toLowerCase(Locale.ROOT);
        switch (action) {
            case "info" -> {
                if (args.length < 2) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah rpg info <player>"));
                    return;
                }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "Player not online: " + args[1]);
                    return;
                }
                PlayerRpgProfile p = rsm.getProfile(target.getUniqueId());
                StringBuilder sb = new StringBuilder("<bold>RPG Profile: " + target.getName() + "</bold> (Power: " + p.getPowerLevel() + ")");
                for (RpgSkillType t : RpgSkillType.values()) {
                    sb.append("<newline>- ").append(t.getColorTag()).append(t.getDisplayName(false)).append(t.getColorCloseTag())
                            .append(": <white>Lv.").append(p.getLevel(t)).append("</white>");
                }
                plugin.getMessageService().sendStatus(sender, MessageStatus.INFO, sb.toString());
            }
            case "setlevel" -> {
                if (args.length < 4) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah rpg setlevel <player> <skill> <level>"));
                    return;
                }
                Player target = Bukkit.getPlayerExact(args[1]);
                RpgSkillType skill = RpgSkillType.fromName(args[2]);
                if (target == null || skill == null) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "Invalid player or skill.");
                    return;
                }
                int lvl = Math.max(1, Math.min(rsm.getMaxSkillLevel(), parseInt(args[3], 1)));
                rsm.setSkillLevel(target, skill, lvl);
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Set " + target.getName() + "'s " + skill.getDisplayName(false) + " level to "
                                + MessageService.hl(MessageStatus.SUCCESS, String.valueOf(lvl)) + ".");
            }
            case "addxp" -> {
                if (args.length < 4) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah rpg addxp <player> <skill> <amount>"));
                    return;
                }
                Player target = Bukkit.getPlayerExact(args[1]);
                RpgSkillType skill = RpgSkillType.fromName(args[2]);
                double amt = parseDouble(args[3], 0.0);
                if (target == null || skill == null || amt <= 0.0) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "Invalid player, skill, or XP amount.");
                    return;
                }
                rsm.addSkillXp(target, skill, amt);
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Added " + MessageService.hl(MessageStatus.SUCCESS, amt + " " + skill.getDisplayName(false) + " XP")
                                + " to " + target.getName() + ".");
            }
            case "reset" -> {
                if (args.length < 2) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah rpg reset <player> [skill]"));
                    return;
                }
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "Player not online: " + args[1]);
                    return;
                }
                RpgSkillType single = args.length >= 3 ? RpgSkillType.fromName(args[2]) : null;
                rsm.resetSkills(target, single);
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Reset " + (single != null ? single.getDisplayName(false) : "all RPG skills") + " for " + target.getName() + ".");
            }
            case "reload" -> {
                rsm.reload();
                plugin.getRpgMobManager().reload();
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Reloaded " + MessageService.hl(MessageStatus.SUCCESS, "rpg-skills.yml & rpg-mobs.yml") + ".");
            }
            default -> plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                    "Usage: " + MessageService.hl(MessageStatus.WARNING,
                            "/hellnah rpg <info|setlevel|addxp|reset|reload>"));
        }
    }

    /*
     * Provides tab completion for /hellnah rpg administrative subcommands.
     */
    private @NotNull List<String> suggestRpgAdmin(@NotNull String[] args) {
        if (args.length <= 1) {
            return filterPrefix(List.of("info", "setlevel", "addxp", "reset", "reload"),
                    args.length == 0 ? "" : args[0]);
        }
        String action = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2 && !action.equals("reload")) {
            return onlineNames(args[1]);
        }
        if (args.length == 3 && (action.equals("setlevel") || action.equals("addxp") || action.equals("reset"))) {
            String pfx = args[2].toLowerCase(Locale.ROOT);
            List<String> out = new ArrayList<>();
            for (RpgSkillType t : RpgSkillType.values()) {
                if (t.getId().startsWith(pfx)) {
                    out.add(t.getId());
                }
            }
            return out;
        }
        if (args.length == 4 && action.equals("setlevel")) {
            return List.of("1", "10", "25", "50", "100");
        }
        if (args.length == 4 && action.equals("addxp")) {
            return List.of("100", "500", "1000", "5000");
        }
        return List.of();
    }

    /*
     * Handles /hellnah jobs administrative commands (per-group/per-player slots, boost, level/xp, reload).
     */
    private void handleJobsAdmin(@NotNull CommandSender sender, @NotNull String[] args) {
        JobsManager jm = plugin.getJobsManager();
        if (args.length == 0) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                    "Usage: " + MessageService.hl(MessageStatus.WARNING,
                            "/hellnah jobs <setgroupslots <group> <slots|0> | setplayerslots <player> <slots|0> | slots | boost <mult> <mins> | setlevel <player> <job> <lvl> | addxp <player> <job> <xp> | reload>"));
            return;
        }
        String action = args[0].toLowerCase(Locale.ROOT);
        switch (action) {
            case "setgroupslots" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah jobs setgroupslots <group> <slots|0>"));
                    return;
                }
                int slots = parseInt(args[2], -1);
                if (slots < 0) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "Slots must be 0 (reset) or >= 1.");
                    return;
                }
                jm.setGroupSlots(args[1], slots);
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        slots == 0
                                ? "Removed custom job slot override for group " + MessageService.hl(MessageStatus.SUCCESS, args[1]) + "."
                                : "Set max job slots for group " + MessageService.hl(MessageStatus.SUCCESS, args[1])
                                + " to " + MessageService.hl(MessageStatus.SUCCESS, String.valueOf(slots)) + ".");
            }
            case "setplayerslots" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah jobs setplayerslots <player> <slots|0>"));
                    return;
                }
                int slots = parseInt(args[2], -1);
                if (slots < 0) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "Slots must be 0 (reset) or >= 1.");
                    return;
                }
                Player online = Bukkit.getPlayerExact(args[1]);
                org.bukkit.OfflinePlayer target = online != null ? online : Bukkit.getOfflinePlayer(args[1]);
                jm.setPlayerSlots(target.getUniqueId(), slots);
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        slots == 0
                                ? "Removed custom job slot override for player " + MessageService.hl(MessageStatus.SUCCESS, args[1]) + "."
                                : "Set max job slots for player " + MessageService.hl(MessageStatus.SUCCESS, args[1])
                                + " to " + MessageService.hl(MessageStatus.SUCCESS, String.valueOf(slots)) + ".");
            }
            case "slots" -> {
                StringBuilder sb = new StringBuilder("<bold>Jobs Slot Overrides:</bold>");
                sb.append("<newline>Groups: ").append(jm.getGroupSlotsMap().isEmpty() ? "<gray>None</gray>" : jm.getGroupSlotsMap().toString());
                sb.append("<newline>Players: ").append(jm.getPlayerSlotsMap().size()).append(" custom override(s)");
                plugin.getMessageService().sendStatus(sender, MessageStatus.INFO, sb.toString());
            }
            case "boost" -> {
                if (args.length < 3) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah jobs boost <multiplier> <minutes>"));
                    return;
                }
                double mult = parseDouble(args[1], 1.0);
                int mins = parseInt(args[2], 30);
                if (mult < 1.0 || mins <= 0) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "Invalid multiplier or duration.");
                    return;
                }
                jm.startGlobalBoost(mult, mins);
            }
            case "setlevel" -> {
                if (args.length < 4) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah jobs setlevel <player> <job> <level>"));
                    return;
                }
                Player target = Bukkit.getPlayerExact(args[1]);
                int lvl = parseInt(args[3], 1);
                if (target == null || !jm.setJobLevelAdmin(target, args[2], lvl)) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "Invalid online player or job ID.");
                    return;
                }
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Set " + target.getName() + "'s " + args[2] + " level to " + MessageService.hl(MessageStatus.SUCCESS, String.valueOf(lvl)) + ".");
            }
            case "addxp" -> {
                if (args.length < 4) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/hellnah jobs addxp <player> <job> <xp>"));
                    return;
                }
                Player target = Bukkit.getPlayerExact(args[1]);
                double amt = parseDouble(args[3], 0.0);
                if (target == null || !jm.addJobXpAdmin(target, args[2], amt)) {
                    plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "Invalid player, job ID, or player has not joined that job.");
                    return;
                }
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Added " + MessageService.hl(MessageStatus.SUCCESS, amt + " XP") + " to " + target.getName() + "'s " + args[2] + ".");
            }
            case "reload" -> {
                jm.reload();
                plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                        "Reloaded " + MessageService.hl(MessageStatus.SUCCESS, "jobs.yml & jobs-catalog.yml") + ".");
            }
            default -> plugin.getMessageService().sendStatus(sender, MessageStatus.WARNING,
                    "Usage: " + MessageService.hl(MessageStatus.WARNING,
                            "/hellnah jobs <setgroupslots|setplayerslots|slots|boost|setlevel|addxp|reload>"));
        }
    }

    /*
     * Provides tab completion for /hellnah jobs administrative subcommands.
     */
    private @NotNull List<String> suggestJobsAdmin(@NotNull String[] args) {
        if (args.length <= 1) {
            return filterPrefix(List.of("setgroupslots", "setplayerslots", "slots", "boost", "setlevel", "addxp", "reload"),
                    args.length == 0 ? "" : args[0]);
        }
        String action = args[0].toLowerCase(Locale.ROOT);
        if (action.equals("setgroupslots")) {
            if (args.length == 2) {
                return List.of("default", "vip", "mvp", "admin");
            }
            if (args.length == 3) {
                return List.of("1", "2", "3", "4", "5", "0");
            }
        }
        if (action.equals("setplayerslots")) {
            if (args.length == 2) {
                return onlineNames(args[1]);
            }
            if (args.length == 3) {
                return List.of("1", "2", "3", "4", "5", "0");
            }
        }
        if (action.equals("boost")) {
            if (args.length == 2) {
                return List.of("1.5", "2.0", "2.5", "3.0");
            }
            if (args.length == 3) {
                return List.of("30", "60", "120");
            }
        }
        if (action.equals("setlevel") || action.equals("addxp")) {
            if (args.length == 2) {
                return onlineNames(args[1]);
            }
            if (args.length == 3) {
                String pfx = args[2].toLowerCase(Locale.ROOT);
                return plugin.getJobsManager().getAllJobs().stream()
                        .map(JobDefinition::getId)
                        .filter(id -> id.startsWith(pfx))
                        .toList();
            }
            if (args.length == 4) {
                return action.equals("setlevel") ? List.of("10", "25", "50", "100") : List.of("100", "500", "2000");
            }
        }
        return List.of();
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
                        + MessageService.hl(MessageStatus.INFO, "/hellnah createwarp|delwarp|listwarps|setwarmup") + "<newline>"
                        + MessageService.hl(MessageStatus.INFO, "/hellnah autobroadcast|currency|eco|hnsaldo|shopboost|rtp|fly|homelimit") + "<newline>"
                        + MessageService.hl(MessageStatus.INFO, "/hellnah kit|changelog|redeem|level|ranked|daily|enchant|fish|afkzone|sellwand|rpg|jobs|reload"));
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
     * Parses a double with a safe default fallback.
     */
    private double parseDouble(@NotNull String raw, double fallback) {
        try {
            return Double.parseDouble(raw.trim());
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
