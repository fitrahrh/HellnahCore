package com.harukiyu.hellnahcore.jobs;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.message.MessageStatus;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.Collection;
import java.util.List;
import java.util.Locale;

/*
 * Player command /jobs (alias /job) opening the Jobs Dialog UI or executing quick shortcuts.
 */
public final class JobsCommand implements BasicCommand {

    private final HellnahCore plugin;
    private final JobsManager manager;
    private final JobsDialogMenu menu;

    /*
     * Constructs the /jobs command handler.
     */
    public JobsCommand(@NotNull HellnahCore plugin,
                       @NotNull JobsManager manager,
                       @NotNull JobsDialogMenu menu) {
        this.plugin = plugin;
        this.manager = manager;
        this.menu = menu;
    }

    @Override
    public void execute(@NotNull CommandSourceStack source, @NotNull String[] args) {
        CommandSender sender = source.getSender();
        if (!(sender instanceof Player player)) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "Only players can use /jobs.");
            return;
        }
        if (!manager.isEnabled()) {
            plugin.getMessageService().sendStatus(player, MessageStatus.WARNING, "Jobs system is currently disabled.");
            return;
        }
        if (args.length == 0) {
            menu.openMain(player, null);
            return;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "join" -> {
                if (args.length < 2) {
                    menu.openCategories(player);
                    return;
                }
                JobsManager.ActionResult res = manager.joinJob(player, args[1]);
                plugin.getMessageService().sendStatus(player,
                        res.success() ? MessageStatus.SUCCESS : MessageStatus.WARNING, res.messageMiniMessage());
            }
            case "leave" -> {
                if (args.length < 2) {
                    menu.openMyJobs(player, null);
                    return;
                }
                JobsManager.ActionResult res = manager.leaveJob(player, args[1]);
                plugin.getMessageService().sendStatus(player,
                        res.success() ? MessageStatus.SUCCESS : MessageStatus.WARNING, res.messageMiniMessage());
            }
            case "prestige" -> {
                if (args.length < 2) {
                    menu.openMyJobs(player, null);
                    return;
                }
                JobsManager.ActionResult res = manager.prestigeJob(player, args[1]);
                plugin.getMessageService().sendStatus(player,
                        res.success() ? MessageStatus.SUCCESS : MessageStatus.WARNING, res.messageMiniMessage());
            }
            case "contracts", "contract" -> menu.openContracts(player);
            case "top", "leaderboard" -> menu.openLeaderboard(player);
            case "browse" -> menu.openCategories(player);
            case "bossbar" -> {
                PlayerJobsProfile profile = manager.getProfile(player.getUniqueId());
                boolean next = !profile.isBossBarEnabled();
                profile.setBossBarEnabled(next);
                plugin.getMessageService().sendStatus(player, MessageStatus.INFO,
                        "Jobs BossBar: " + MessageService.hl(MessageStatus.INFO, next ? "ON" : "OFF") + ".");
            }
            default -> menu.openMain(player, null);
        }
    }

    @Override
    public @NotNull Collection<String> suggest(@NotNull CommandSourceStack source, @NotNull String[] args) {
        if (args.length <= 1) {
            String pfx = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
            return List.of("browse", "join", "leave", "prestige", "contracts", "top", "bossbar").stream()
                    .filter(s -> s.startsWith(pfx)).toList();
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2 && (sub.equals("join") || sub.equals("leave") || sub.equals("prestige"))) {
            String pfx = args[1].toLowerCase(Locale.ROOT);
            return manager.getAllJobs().stream()
                    .map(JobDefinition::getId)
                    .filter(id -> id.startsWith(pfx))
                    .toList();
        }
        return List.of();
    }
}
