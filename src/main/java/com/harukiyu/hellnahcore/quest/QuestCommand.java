package com.harukiyu.hellnahcore.quest;

import com.harukiyu.hellnahcore.HellnahCore;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/*
 * Handles /quest and /quests, opening the 6-quest Daily Quest Board dialog.
 */
public final class QuestCommand implements BasicCommand {

    private final HellnahCore plugin;

    /*
     * Creates the /quest command handler bound to HellnahCore.
     */
    public QuestCommand(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public void execute(@NotNull CommandSourceStack source, @NotNull String[] args) {
        if (!(source.getSender() instanceof Player player)) {
            plugin.getMessageService().sendKey(source.getSender(), "general.only_players");
            return;
        }
        if (!plugin.getQuestManager().isEnabled()) {
            plugin.getMessageService().sendKey(player, "general.feature_locked");
            return;
        }
        plugin.getQuestDialogMenu().openMain(player);
    }
}
