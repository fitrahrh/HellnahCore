package com.harukiyu.hellnahcore.guild;

import com.harukiyu.hellnahcore.HellnahCore;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

/*
 * Brigadier command handlers for /guild (/g) and /gc (/guildchat).
 */
public final class GuildCommands {

    private final HellnahCore plugin;

    /*
     * Constructs guild command handlers bound to HellnahCore.
     */
    public GuildCommands(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    /*
     * Creates the /guild and /g command handler.
     */
    public @NotNull BasicCommand guildCommand() {
        return new BasicCommand() {
            @Override
            public void execute(@NotNull CommandSourceStack source, @NotNull String[] args) {
                if (!(source.getSender() instanceof Player player)) {
                    plugin.getMessageService().sendKey(source.getSender(), "general.only_players");
                    return;
                }
                GuildManager gm = plugin.getGuildManager();
                if (!gm.isEnabled()) {
                    plugin.getMessageService().sendKey(player, "general.feature_locked");
                    return;
                }
                if (args.length == 0) {
                    plugin.getGuildDialogMenu().openMain(player);
                    return;
                }
                String sub = args[0].toLowerCase(Locale.ROOT);
                switch (sub) {
                    case "create" -> {
                        if (args.length < 3) {
                            plugin.getMessageService().sendKey(player, "guild.usage_create");
                            return;
                        }
                        gm.createGuild(player, args[1], String.join(" ", Arrays.copyOfRange(args, 2, args.length)));
                    }
                    case "disband" -> gm.disbandGuild(player);
                    case "invite" -> {
                        if (args.length < 2) {
                            plugin.getMessageService().sendKey(player, "guild.usage_invite");
                            return;
                        }
                        Player target = Bukkit.getPlayerExact(args[1]);
                        if (target == null || !plugin.getVanishManager().canSee(player, target)) {
                            plugin.getMessageService().sendKey(player, "general.player_not_found",
                                    Placeholder.unparsed("player", args[1]));
                            return;
                        }
                        gm.invitePlayer(player, target);
                    }
                    case "accept", "join" -> {
                        Guild g = resolveTargetGuild(player, args);
                        if (g == null) {
                            plugin.getMessageService().sendKey(player, "guild.no_invite",
                                    Placeholder.unparsed("name", args.length >= 2 ? args[1] : ""));
                            return;
                        }
                        gm.joinGuild(player, g);
                    }
                    case "decline", "deny" -> {
                        Guild g = resolveTargetGuild(player, args);
                        if (g == null) {
                            plugin.getMessageService().sendKey(player, "guild.no_invite",
                                    Placeholder.unparsed("name", args.length >= 2 ? args[1] : ""));
                            return;
                        }
                        gm.declineInvite(player, g);
                    }
                    case "leave" -> gm.leaveGuild(player);
                    case "kick" -> {
                        if (args.length < 2) {
                            plugin.getMessageService().sendKey(player, "guild.usage_kick");
                            return;
                        }
                        Guild g = gm.getPlayerGuild(player.getUniqueId());
                        GuildMember m = g != null ? findMember(g, args[1]) : null;
                        if (m == null) {
                            plugin.getMessageService().sendKey(player, "guild.target_not_member");
                            return;
                        }
                        gm.kickMember(player, m.getPlayerUuid());
                    }
                    case "promote" -> {
                        if (args.length < 2) {
                            plugin.getMessageService().sendKey(player, "guild.usage_promote");
                            return;
                        }
                        Guild g = gm.getPlayerGuild(player.getUniqueId());
                        GuildMember m = g != null ? findMember(g, args[1]) : null;
                        if (m == null) {
                            plugin.getMessageService().sendKey(player, "guild.target_not_member");
                            return;
                        }
                        gm.promoteMember(player, m.getPlayerUuid());
                    }
                    case "demote" -> {
                        if (args.length < 2) {
                            plugin.getMessageService().sendKey(player, "guild.usage_demote");
                            return;
                        }
                        Guild g = gm.getPlayerGuild(player.getUniqueId());
                        GuildMember m = g != null ? findMember(g, args[1]) : null;
                        if (m == null) {
                            plugin.getMessageService().sendKey(player, "guild.target_not_member");
                            return;
                        }
                        gm.demoteMember(player, m.getPlayerUuid());
                    }
                    case "transfer" -> {
                        if (args.length < 2) {
                            plugin.getMessageService().sendKey(player, "guild.usage_transfer");
                            return;
                        }
                        Guild g = gm.getPlayerGuild(player.getUniqueId());
                        GuildMember m = g != null ? findMember(g, args[1]) : null;
                        if (m == null) {
                            plugin.getMessageService().sendKey(player, "guild.target_not_member");
                            return;
                        }
                        gm.transferLeadership(player, m.getPlayerUuid());
                    }
                    case "bank" -> {
                        if (args.length < 3) {
                            plugin.getMessageService().sendKey(player, "guild.usage_bank");
                            return;
                        }
                        double amt = parseDouble(args[2]);
                        if (args[1].equalsIgnoreCase("deposit") || args[1].equalsIgnoreCase("dep")) {
                            gm.depositMoney(player, amt);
                        } else if (args[1].equalsIgnoreCase("withdraw") || args[1].equalsIgnoreCase("wd")) {
                            gm.withdrawMoney(player, amt);
                        } else {
                            plugin.getMessageService().sendKey(player, "guild.usage_bank");
                        }
                    }
                    case "exp" -> gm.depositExp(player, 0);
                    case "cosmetics", "cosmetic" -> {
                        Guild g = gm.getPlayerGuild(player.getUniqueId());
                        if (g == null) {
                            plugin.getMessageService().sendKey(player, "guild.not_in_guild");
                        } else {
                            plugin.getGuildDialogMenu().openCosmetics(player, g);
                        }
                    }
                    case "sethome" -> gm.setHome(player);
                    case "home" -> gm.teleportHome(player);
                    case "motd" -> {
                        if (args.length < 2) {
                            plugin.getMessageService().sendKey(player, "guild.usage_motd");
                            return;
                        }
                        gm.setMotd(player, String.join(" ", Arrays.copyOfRange(args, 1, args.length)));
                    }
                    case "ff", "friendlyfire" -> gm.toggleFriendlyFire(player);
                    case "open" -> gm.toggleOpenJoin(player);
                    case "ally" -> {
                        if (args.length < 3) {
                            plugin.getMessageService().sendKey(player, "guild.usage_ally");
                            return;
                        }
                        if (args[1].equalsIgnoreCase("remove") || args[1].equalsIgnoreCase("del")) {
                            gm.removeRelation(player, args[2]);
                        } else {
                            gm.requestAlly(player, args[2]);
                        }
                    }
                    case "rival" -> {
                        if (args.length < 3) {
                            plugin.getMessageService().sendKey(player, "guild.usage_rival");
                            return;
                        }
                        if (args[1].equalsIgnoreCase("remove") || args[1].equalsIgnoreCase("del")) {
                            gm.removeRelation(player, args[2]);
                        } else {
                            gm.setRival(player, args[2]);
                        }
                    }
                    case "chat", "c" -> {
                        if (args.length >= 2) {
                            gm.sendGuildChat(player, String.join(" ", Arrays.copyOfRange(args, 1, args.length)));
                        } else {
                            gm.toggleGuildChat(player);
                        }
                    }
                    case "alert", "bc" -> {
                        if (args.length < 2) {
                            plugin.getMessageService().sendKey(player, "guild.usage_alert");
                            return;
                        }
                        gm.sendGuildAlert(player, String.join(" ", Arrays.copyOfRange(args, 1, args.length)));
                    }
                    case "upgrade" -> gm.upgradeMemberSlot(player);
                    case "browse", "list" -> plugin.getGuildDialogMenu().openBrowse(player, false);
                    case "top" -> plugin.getGuildDialogMenu().openBrowse(player, true);
                    default -> plugin.getGuildDialogMenu().openMain(player);
                }
            }

            @Override
            public @NotNull Collection<String> suggest(@NotNull CommandSourceStack source, @NotNull String[] args) {
                if (args.length <= 1) {
                    String pfx = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
                    return List.of("create", "invite", "accept", "decline", "leave", "kick", "promote", "demote",
                                    "transfer", "disband", "bank", "cosmetics", "home", "sethome", "motd", "ff", "open",
                                    "ally", "rival", "chat", "alert", "browse", "top")
                            .stream().filter(s -> s.startsWith(pfx)).toList();
                }
                if (args.length == 2 && args[0].equalsIgnoreCase("invite")) {
                    String pfx = args[1].toLowerCase(Locale.ROOT);
                    return Bukkit.getOnlinePlayers().stream()
                            .filter(p -> plugin.getVanishManager().canSee(source.getSender(), p))
                            .map(Player::getName)
                            .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(pfx))
                            .toList();
                }
                return List.of();
            }
        };
    }

    /*
     * Creates the /gc (/guildchat) quick guild chat command handler.
     */
    public @NotNull BasicCommand guildChatCommand() {
        return (source, args) -> {
            if (!(source.getSender() instanceof Player player)) {
                plugin.getMessageService().sendKey(source.getSender(), "general.only_players");
                return;
            }
            if (args.length == 0) {
                plugin.getGuildManager().toggleGuildChat(player);
            } else {
                plugin.getGuildManager().sendGuildChat(player, String.join(" ", args));
            }
        };
    }

    /*
     * Resolves the target guild for /guild accept or /guild decline.
     */
    private Guild resolveTargetGuild(@NotNull Player player, @NotNull String[] args) {
        if (args.length >= 2) {
            return plugin.getGuildManager().findGuild(args[1]);
        }
        List<Guild> pending = plugin.getGuildManager().getPendingInvites(player.getUniqueId());
        return pending.isEmpty() ? null : pending.getFirst();
    }

    /*
     * Looks up a guild member by case-insensitive username.
     */
    private GuildMember findMember(@NotNull Guild guild, @NotNull String name) {
        for (GuildMember mem : guild.getMembersMap().values()) {
            if (mem.getPlayerName().equalsIgnoreCase(name)) {
                return mem;
            }
        }
        return null;
    }

    /*
     * Parses a double value safely, returning 0 on invalid input.
     */
    private double parseDouble(@NotNull String raw) {
        try {
            return Double.parseDouble(raw.trim());
        } catch (NumberFormatException e) {
            return 0.0;
        }
    }
}
