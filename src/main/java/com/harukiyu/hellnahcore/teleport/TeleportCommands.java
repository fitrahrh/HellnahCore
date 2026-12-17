package com.harukiyu.hellnahcore.teleport;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.message.MessageStatus;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.Collection;
import java.util.List;
import java.util.Locale;

/*
 * Brigadier command handlers for /tpa, /tpahere, /tpaccept, /tpdeny, /tptoggle, /spawn, /setspawn, and /back.
 */
public final class TeleportCommands {

    /*
     * Prevents instantiation of container class.
     */
    private TeleportCommands() {
    }

    /*
     * Handler for /tpa and /tpahere.
     */
    public static final class TpaCmd implements BasicCommand {

        private final HellnahCore plugin;
        private final TeleportManager.RequestType type;

        /*
         * Creates the TPA command handler for NORMAL or HERE mode.
         */
        public TpaCmd(@NotNull HellnahCore plugin, @NotNull TeleportManager.RequestType type) {
            this.plugin = plugin;
            this.type = type;
        }

        @Override
        public void execute(@NotNull CommandSourceStack stack, @NotNull String[] args) {
            if (!(stack.getSender() instanceof Player player)) {
                plugin.getMessageService().sendKey(stack.getSender(), "general.only_players");
                return;
            }
            if (args.length < 1) {
                String cmd = type == TeleportManager.RequestType.NORMAL ? "/tpa <player>" : "/tpahere <player>";
                plugin.getMessageService().sendStatus(player, MessageStatus.INFO,
                        "Usage: " + MessageService.hl(MessageStatus.INFO, cmd));
                return;
            }
            Player target = Bukkit.getPlayerExact(args[0]);
            if (target == null) {
                plugin.getMessageService().sendKey(player, "general.player_not_found",
                        Placeholder.unparsed("player", args[0]));
                return;
            }
            plugin.getTeleportManager().sendRequest(player, target, type);
        }

        @Override
        public @NotNull Collection<String> suggest(@NotNull CommandSourceStack stack, @NotNull String[] args) {
            if (args.length > 1) {
                return List.of();
            }
            String pfx = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
            return Bukkit.getOnlinePlayers().stream()
                    .filter(p -> plugin.getVanishManager().canSee(stack.getSender(), p))
                    .map(Player::getName)
                    .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(pfx))
                    .toList();
        }
    }

    /*
     * Handler for /tpaccept (/tpyes).
     */
    public static final class TpAcceptCmd implements BasicCommand {

        private final HellnahCore plugin;

        /*
         * Creates the /tpaccept handler.
         */
        public TpAcceptCmd(@NotNull HellnahCore plugin) {
            this.plugin = plugin;
        }

        @Override
        public void execute(@NotNull CommandSourceStack stack, @NotNull String[] args) {
            if (!(stack.getSender() instanceof Player player)) {
                plugin.getMessageService().sendKey(stack.getSender(), "general.only_players");
                return;
            }
            plugin.getTeleportManager().acceptRequest(player);
        }
    }

    /*
     * Handler for /tpdeny (/tpno).
     */
    public static final class TpDenyCmd implements BasicCommand {

        private final HellnahCore plugin;

        /*
         * Creates the /tpdeny handler.
         */
        public TpDenyCmd(@NotNull HellnahCore plugin) {
            this.plugin = plugin;
        }

        @Override
        public void execute(@NotNull CommandSourceStack stack, @NotNull String[] args) {
            if (!(stack.getSender() instanceof Player player)) {
                plugin.getMessageService().sendKey(stack.getSender(), "general.only_players");
                return;
            }
            plugin.getTeleportManager().denyRequest(player);
        }
    }

    /*
     * Handler for /tptoggle.
     */
    public static final class TpToggleCmd implements BasicCommand {

        private final HellnahCore plugin;

        /*
         * Creates the /tptoggle handler.
         */
        public TpToggleCmd(@NotNull HellnahCore plugin) {
            this.plugin = plugin;
        }

        @Override
        public void execute(@NotNull CommandSourceStack stack, @NotNull String[] args) {
            if (!(stack.getSender() instanceof Player player)) {
                plugin.getMessageService().sendKey(stack.getSender(), "general.only_players");
                return;
            }
            plugin.getTeleportManager().toggleTpa(player);
        }
    }

    /*
     * Handler for /spawn.
     */
    public static final class SpawnCmd implements BasicCommand {

        private final HellnahCore plugin;

        /*
         * Creates the /spawn handler.
         */
        public SpawnCmd(@NotNull HellnahCore plugin) {
            this.plugin = plugin;
        }

        @Override
        public void execute(@NotNull CommandSourceStack stack, @NotNull String[] args) {
            if (!(stack.getSender() instanceof Player player)) {
                plugin.getMessageService().sendKey(stack.getSender(), "general.only_players");
                return;
            }
            plugin.getTeleportManager().teleportWithWarmup(player,
                    plugin.getSpawnManager().getSpawn(),
                    plugin.getTeleportManager().getSpawnWarmupSeconds());
        }
    }

    /*
     * Handler for /setspawn (group.admin+).
     */
    public static final class SetSpawnCmd implements BasicCommand {

        private final HellnahCore plugin;

        /*
         * Creates the /setspawn handler.
         */
        public SetSpawnCmd(@NotNull HellnahCore plugin) {
            this.plugin = plugin;
        }

        @Override
        public void execute(@NotNull CommandSourceStack stack, @NotNull String[] args) {
            if (!(stack.getSender() instanceof Player player)) {
                plugin.getMessageService().sendKey(stack.getSender(), "general.only_players");
                return;
            }
            if (!plugin.getPermissionService().isAdminOrAbove(player)) {
                plugin.getMessageService().sendKey(player, "general.no_permission");
                return;
            }
            plugin.getSpawnManager().setSpawn(player.getLocation());
            plugin.getMessageService().sendKey(player, "teleport.spawn_set");
        }
    }

    /*
     * Handler for death-only /back.
     */
    public static final class BackCmd implements BasicCommand {

        private final HellnahCore plugin;

        /*
         * Creates the /back handler.
         */
        public BackCmd(@NotNull HellnahCore plugin) {
            this.plugin = plugin;
        }

        @Override
        public void execute(@NotNull CommandSourceStack stack, @NotNull String[] args) {
            if (!(stack.getSender() instanceof Player player)) {
                plugin.getMessageService().sendKey(stack.getSender(), "general.only_players");
                return;
            }
            plugin.getTeleportManager().teleportBack(player);
        }
    }
}
