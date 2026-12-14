package com.harukiyu.hellnahcore.language;

import com.harukiyu.hellnahcore.HellnahCore;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Sound;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/*
 * Brigadier command handler for /language (/bahasa, /lang).
 */
public final class LanguageCommand implements BasicCommand {

    private final HellnahCore plugin;

    /*
     * Creates the language command handler bound to HellnahCore.
     */
    public LanguageCommand(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public void execute(@NotNull CommandSourceStack stack, @NotNull String[] args) {
        CommandSender sender = Objects.requireNonNull(stack.getSender());
        LanguageManager lm = plugin.getLanguageManager();

        if (args.length == 0) {
            if (!(sender instanceof Player player)) {
                sendList(sender);
                return;
            }
            plugin.getLanguageDialogMenu().open(player);
            return;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("list")) {
            sendList(sender);
            return;
        }

        if (!(sender instanceof Player player)) {
            plugin.getMessageService().sendKey(sender, "general.only_players");
            return;
        }

        if (sub.equals("reset")) {
            lm.resetPlayerLanguage(player);
            Language effective = lm.getEffectiveLanguage(player);
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.2f);
            plugin.getMessageService().sendKey(player, "lang.reset",
                    Placeholder.unparsed("lang_name", effective.name()));
            return;
        }

        Language target = lm.findLanguage(args[0]);
        if (target == null) {
            plugin.getMessageService().sendKey(player, "lang.invalid",
                    Placeholder.unparsed("lang", args[0]));
            return;
        }
        lm.setPlayerLanguage(player, target);
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.2f);
        plugin.getMessageService().sendKey(player, "lang.changed",
                Placeholder.unparsed("lang_name", target.name()),
                Placeholder.unparsed("lang_code", target.code()));
    }

    @Override
    public @NotNull Collection<String> suggest(@NotNull CommandSourceStack stack, @NotNull String[] args) {
        if (args.length <= 1) {
            String prefix = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
            List<String> out = new ArrayList<>();
            for (String candidate : List.of("id_ID", "en_US", "list", "reset")) {
                if (candidate.toLowerCase(Locale.ROOT).startsWith(prefix)) {
                    out.add(candidate);
                }
            }
            return out;
        }
        return List.of();
    }

    /*
     * Prints the two supported languages and marks the sender's active language.
     */
    private void sendList(@NotNull CommandSender sender) {
        LanguageManager lm = plugin.getLanguageManager();
        String activeCode = sender instanceof Player p
                ? lm.getEffectiveLanguage(p).code()
                : lm.getLanguageOrDefault(null).code();
        String activeTag = sender instanceof Player p
                ? lm.getRaw("lang.active_tag", p)
                : lm.getRawDefault("lang.active_tag");

        plugin.getMessageService().sendKey(sender, "lang.list_header");
        for (Language lang : lm.getRegisteredLanguages()) {
            boolean active = lang.code().equalsIgnoreCase(activeCode);
            plugin.getMessageService().sendKey(sender, "lang.list_entry",
                    Placeholder.unparsed("lang_name", lang.name()),
                    Placeholder.unparsed("lang_code", lang.code()),
                    Placeholder.parsed("active", active ? activeTag : ""));
        }
    }
}
