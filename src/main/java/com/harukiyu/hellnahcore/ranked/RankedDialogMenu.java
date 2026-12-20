package com.harukiyu.hellnahcore.ranked;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.guild.Guild;
import com.harukiyu.hellnahcore.hook.BedrockColorUtil;
import com.harukiyu.hellnahcore.hook.BedrockFormHook;
import com.harukiyu.hellnahcore.ui.DialogButtons;
import com.harukiyu.hellnahcore.ui.SpriteResolver;
import com.harukiyu.hellnahcore.util.TextUtil;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.geysermc.cumulus.form.SimpleForm;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/*
 * Dual-platform /ranked Hub UI (Java Paper Native Dialog & Bedrock 7+1 SimpleForm)
 * displaying solo PvP RP, Guild RP, live match join/spectate/leave, automated schedules,
 * and Top PvP / Top Guild Ranked leaderboards.
 */
public final class RankedDialogMenu {

    private final HellnahCore plugin;
    private final RankedManager manager;

    /*
     * Creates the /ranked Dialog presenter bound to HellnahCore.
     */
    public RankedDialogMenu(@NotNull HellnahCore plugin, @NotNull RankedManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    /*
     * Opens the main /ranked Hub dialog.
     */
    public void openMain(@NotNull Player player) {
        RankedManager.PlayerRankedStats pStats = manager.getPlayerStats(player.getUniqueId(), player.getName());
        RankedDivision pDiv = RankedDivision.fromRp(pStats.rp());

        Guild guild = plugin.getGuildManager().getPlayerGuild(player.getUniqueId());
        String guildLine;
        if (guild != null) {
            RankedManager.GuildRankedStats gStats = manager.getGuildStats(guild);
            guildLine = "[" + guild.getTag() + "] " + gStats.rp() + " RP (" + RankedDivision.fromRp(gStats.rp()).getDisplayName() + ")";
        } else {
            guildLine = lm("scoreboard.value_none", player);
        }

        RankedSession session = manager.getActiveSession();
        String matchLine = session != null
                ? session.getMode().name() + " (" + session.getKitMode().name() + ") - " + session.getPhase().name()
                + " [" + session.getAlivePlayers().size() + "]"
                : lm("dialog.ranked_no_match", player);

        String schedLine = manager.getSchedules().stream()
                .map(sc -> sc.timeHHmm() + " " + sc.mode().name() + "/" + sc.kitMode().name())
                .collect(Collectors.joining(", "));
        if (schedLine.isBlank()) {
            schedLine = "-";
        }

        Component bodyComp = TextUtil.parse(lm("dialog.ranked_body", player),
                Placeholder.unparsed("rp", String.valueOf(pStats.rp())),
                Placeholder.unparsed("division", pDiv.getDisplayName()),
                Placeholder.unparsed("wins", String.valueOf(pStats.wins())),
                Placeholder.unparsed("kills", String.valueOf(pStats.kills())),
                Placeholder.unparsed("guild_ranked", guildLine),
                Placeholder.unparsed("match", matchLine),
                Placeholder.unparsed("schedules", schedLine));

        boolean inMatch = manager.isInRanked(player.getUniqueId());
        if (BedrockFormHook.isBedrockPlayer(player)) {
            openBedrockMain(player, bodyComp, session, inMatch);
            return;
        }

        List<ActionButton> buttons = new ArrayList<>();
        if (inMatch) {
            buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.BARRIER,
                            Component.text(lm("dialog.ranked_btn_leave", player), NamedTextColor.RED)))
                    .width(175)
                    .action(DialogAction.customClick((v, a) -> {
                        if (a instanceof Player p) {
                            BedrockFormHook.forceCloseScreen(p);
                            manager.leaveSession(p, false);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        } else if (session != null && session.getPhase() == RankedSession.Phase.LOBBY) {
            buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.DIAMOND_SWORD,
                            Component.text(lm("dialog.ranked_btn_join", player), NamedTextColor.GREEN)))
                    .width(175)
                    .action(DialogAction.customClick((v, a) -> {
                        if (a instanceof Player p) {
                            BedrockFormHook.forceCloseScreen(p);
                            manager.joinSession(p);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }
        if (!inMatch && session != null) {
            buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.ENDER_EYE,
                            Component.text(lm("dialog.ranked_btn_spectate", player), NamedTextColor.AQUA)))
                    .width(175)
                    .action(DialogAction.customClick((v, a) -> {
                        if (a instanceof Player p) {
                            BedrockFormHook.forceCloseScreen(p);
                            manager.spectateSession(p);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }
        buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.GOLDEN_SWORD,
                        Component.text(lm("dialog.ranked_btn_top_pvp", player), NamedTextColor.YELLOW)))
                .width(175)
                .action(DialogAction.customClick((v, a) -> {
                    if (a instanceof Player p) {
                        openLeaderboard(p, RankedMode.PVP);
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());
        buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.NETHER_STAR,
                        Component.text(lm("dialog.ranked_btn_top_guild", player), NamedTextColor.GOLD)))
                .width(175)
                .action(DialogAction.customClick((v, a) -> {
                    if (a instanceof Player p) {
                        openLeaderboard(p, RankedMode.GUILD);
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());
        buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.BOOK,
                        Component.text(lm("dialog.ranked_btn_guide", player), NamedTextColor.WHITE)))
                .width(175)
                .tooltip(TextUtil.parse(lm("dialog.ranked_tip_guide", player)))
                .action(DialogAction.customClick((v, a) -> {
                    if (a instanceof Player p) {
                        openGuide(p);
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());

        DialogBase base = DialogBase.builder(Component.text(lm("dialog.ranked_title", player), NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(bodyComp)))
                .build();
        Dialog dialog = Dialog.create(b -> b.empty().base(base)
                .type(DialogType.multiAction(buttons, DialogButtons.closeButton(plugin, player, 175), 2)));
        player.showDialog(dialog);
    }

    /*
     * Opens the Bedrock 7+1 SimpleForm /ranked Hub.
     */
    private void openBedrockMain(@NotNull Player player,
                                 @NotNull Component bodyComp,
                                 RankedSession session,
                                 boolean inMatch) {
        SimpleForm.Builder fb = SimpleForm.builder()
                .title(BedrockColorUtil.sanitizeTitleText(lm("dialog.ranked_title", player)))
                .content(BedrockColorUtil.sanitizeBodyText(BedrockColorUtil.toBedrockText(bodyComp)));
        List<Runnable> actions = new ArrayList<>();
        if (inMatch) {
            fb.button(BedrockColorUtil.sanitizeButtonText(lm("dialog.ranked_btn_leave", player)));
            actions.add(() -> manager.leaveSession(player, false));
        } else if (session != null && session.getPhase() == RankedSession.Phase.LOBBY) {
            fb.button(BedrockColorUtil.sanitizeButtonText(lm("dialog.ranked_btn_join", player)));
            actions.add(() -> manager.joinSession(player));
        }
        if (!inMatch && session != null) {
            fb.button(BedrockColorUtil.sanitizeButtonText(lm("dialog.ranked_btn_spectate", player)));
            actions.add(() -> manager.spectateSession(player));
        }
        fb.button(BedrockColorUtil.sanitizeButtonText(lm("dialog.ranked_btn_top_pvp", player)));
        actions.add(() -> openLeaderboard(player, RankedMode.PVP));
        fb.button(BedrockColorUtil.sanitizeButtonText(lm("dialog.ranked_btn_top_guild", player)));
        actions.add(() -> openLeaderboard(player, RankedMode.GUILD));
        fb.button(BedrockColorUtil.sanitizeButtonText(lm("dialog.ranked_btn_guide", player)));
        actions.add(() -> openGuide(player));
        fb.button(BedrockColorUtil.sanitizeButtonText(lm("dialog.close", player)));
        actions.add(() -> BedrockFormHook.forceCloseScreen(player));

        fb.closedOrInvalidResultHandler(() -> BedrockFormHook.forceCloseScreen(player));
        fb.validResultHandler(res -> {
            int idx = res.clickedButtonId();
            if (idx >= 0 && idx < actions.size()) {
                actions.get(idx).run();
            } else {
                BedrockFormHook.forceCloseScreen(player);
            }
        });
        BedrockFormHook.sendForm(player, fb.build());
    }

    /*
     * Opens the Top 10 PvP Ranked or Guild Ranked standings dialog.
     */
    public void openLeaderboard(@NotNull Player player, @NotNull RankedMode mode) {
        String title = mode == RankedMode.GUILD
                ? lm("dialog.ranked_btn_top_guild", player)
                : lm("dialog.ranked_btn_top_pvp", player);
        StringBuilder sb = new StringBuilder();
        if (mode == RankedMode.PVP) {
            List<RankedManager.PlayerRankedStats> top = manager.getTopPlayers(10);
            if (top.isEmpty()) {
                sb.append("<gray>").append(TextUtil.escape(lm("dialog.lb_empty", player))).append("</gray>");
            } else {
                for (int i = 0; i < top.size(); i++) {
                    RankedManager.PlayerRankedStats e = top.get(i);
                    sb.append("<#FFD166>#").append(i + 1).append(" <white>").append(TextUtil.escape(e.name()))
                            .append("</white> <dark_gray>-</dark_gray> ").append(RankedDivision.fromRp(e.rp()).formatBadge())
                            .append(" <gray>(").append(e.rp()).append(" RP, ").append(e.wins()).append("W)</gray>\n");
                }
            }
        } else {
            List<RankedManager.GuildRankedStats> top = manager.getTopGuilds(10);
            if (top.isEmpty()) {
                sb.append("<gray>").append(TextUtil.escape(lm("dialog.lb_empty", player))).append("</gray>");
            } else {
                for (int i = 0; i < top.size(); i++) {
                    RankedManager.GuildRankedStats e = top.get(i);
                    sb.append("<#FFD166>#").append(i + 1).append(" <white>[").append(TextUtil.escape(e.tag()))
                            .append("] ").append(TextUtil.escape(e.name()))
                            .append("</white> <dark_gray>-</dark_gray> ").append(RankedDivision.fromRp(e.rp()).formatBadge())
                            .append(" <gray>(").append(e.rp()).append(" RP, ").append(e.wins()).append("W)</gray>\n");
                }
            }
        }

        if (BedrockFormHook.isBedrockPlayer(player)) {
            SimpleForm form = SimpleForm.builder()
                    .title(BedrockColorUtil.sanitizeTitleText(title))
                    .content(BedrockColorUtil.sanitizeBodyText(BedrockColorUtil.toBedrockText(TextUtil.parse(sb.toString()))))
                    .button(BedrockColorUtil.sanitizeButtonText(lm("dialog.back", player)))
                    .closedOrInvalidResultHandler(() -> BedrockFormHook.forceCloseScreen(player))
                    .validResultHandler(res -> openMain(player))
                    .build();
            BedrockFormHook.sendForm(player, form);
            return;
        }
        DialogBase base = DialogBase.builder(Component.text(title, NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(TextUtil.parse(sb.toString()))))
                .build();
        Dialog dialog = Dialog.create(b -> b.empty().base(base)
                .type(DialogType.notice(DialogButtons.backButton(plugin, player, 160, () -> openMain(player)))));
        player.showDialog(dialog);
    }

    /*
     * Opens the Ranked Arena Guide dialog detailing PvP/Guild rules, kits, stats, and automated schedule.
     */
    public void openGuide(@NotNull Player player) {
        RankedManager.PlayerRankedStats pStats = manager.getPlayerStats(player.getUniqueId(), player.getName());
        String schedList = manager.getSchedules().stream()
                .map(sc -> "<gray>- <white>" + sc.timeHHmm() + "</white> " + sc.mode().name() + " (" + sc.kitMode().name() + ")</gray>")
                .collect(Collectors.joining("\n"));
        if (schedList.isBlank()) {
            schedList = "<gray>-</gray>";
        }

        Component guideBody = TextUtil.parse(lm("dialog.ranked_guide_body", player)
                .replace("<schedules>", schedList),
                Placeholder.unparsed("wins", String.valueOf(pStats.wins())),
                Placeholder.unparsed("kills", String.valueOf(pStats.kills())));
        String title = lm("dialog.ranked_guide_title", player);

        if (BedrockFormHook.isBedrockPlayer(player)) {
            SimpleForm form = SimpleForm.builder()
                    .title(BedrockColorUtil.sanitizeTitleText(title))
                    .content(BedrockColorUtil.sanitizeBodyText(BedrockColorUtil.toBedrockText(guideBody)))
                    .button(BedrockColorUtil.sanitizeButtonText(lm("dialog.back", player)))
                    .closedOrInvalidResultHandler(() -> BedrockFormHook.forceCloseScreen(player))
                    .validResultHandler(res -> openMain(player))
                    .build();
            BedrockFormHook.sendForm(player, form);
            return;
        }

        DialogBase base = DialogBase.builder(Component.text(title, NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(guideBody)))
                .build();
        Dialog dialog = Dialog.create(b -> b.empty().base(base)
                .type(DialogType.notice(DialogButtons.backButton(plugin, player, 160, () -> openMain(player)))));
        player.showDialog(dialog);
    }

    /*
     * Shorthand localization helper.
     */
    private @NotNull String lm(@NotNull String key, @NotNull Player player) {
        return plugin.getLanguageManager().getRaw(key, player);
    }
}
