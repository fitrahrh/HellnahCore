package com.harukiyu.hellnahcore.rpg;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.message.MessageStatus;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/*
 * Player command /skills (aliases /skill, /stats) opening the RPG Skills & Stats Dialog Menu.
 */
public final class RpgSkillsCommand implements BasicCommand {

    private final HellnahCore plugin;
    private final RpgSkillsDialogMenu menu;

    /*
     * Constructs the /skills command handler.
     */
    public RpgSkillsCommand(@NotNull HellnahCore plugin, @NotNull RpgSkillsDialogMenu menu) {
        this.plugin = plugin;
        this.menu = menu;
    }

    @Override
    public void execute(@NotNull CommandSourceStack source, @NotNull String[] args) {
        CommandSender sender = source.getSender();
        if (!(sender instanceof Player player)) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR, "Only players can open /skills.");
            return;
        }
        menu.openMain(player);
    }
}
