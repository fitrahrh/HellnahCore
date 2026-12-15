package com.harukiyu.hellnahcore.level;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.database.PlayerData;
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

import java.util.List;
import java.util.Locale;

/*
 * Dual-platform /level (/lv) dialog displaying personal level progress, EXP sources,
 * active server EXP boost, and Top Level leaderboard.
 */
public final class LevelDialogMenu {

    private final HellnahCore plugin;
    private final LevelManager levelManager;

    /*
     * Creates the /level dialog presenter bound to HellnahCore.
     */
    public LevelDialogMenu(@NotNull HellnahCore plugin, @NotNull LevelManager levelManager) {
        this.plugin = plugin;
        this.levelManager = levelManager;
    }

    /*
     * Opens the personal Level overview dialog for Java or Bedrock players.
     */
    public void openMain(@NotNull Player player) {
        PlayerData data = plugin.getPlayerDataManager().getOrCreate(player);
        int level = data.getPlayerLevel();
        long exp = data.getPlayerLevelExp();
        long req = levelManager.getRequiredExp(level);
        double pct = level >= levelManager.getMaxLevel() ? 100.0 : Math.min(100.0, (exp * 100.0) / Math.max(1L, req));
        double boost = levelManager.getActiveBoostMultiplier();
        String boostText = boost > 1.0
                ? String.format(Locale.US, "%.1fx (%s)", boost, levelManager.getBoostRemainingFormatted())
                : "1.0x";

        String bodyRaw = plugin.getLanguageManager().getRaw("dialog.level_body", player);
        Component bodyComp = TextUtil.parse(bodyRaw,
                Placeholder.unparsed("level", String.valueOf(level)),
                Placeholder.unparsed("max", String.valueOf(levelManager.getMaxLevel())),
                Placeholder.unparsed("exp", String.valueOf(exp)),
                Placeholder.unparsed("req", String.valueOf(req)),
                Placeholder.unparsed("percent", String.format(Locale.US, "%.1f", pct)),
                Placeholder.unparsed("biomes", String.valueOf(data.getVisitedBiomes().size())),
                Placeholder.unparsed("boost", boostText));

        if (BedrockFormHook.isBedrockPlayer(player)) {
            SimpleForm form = SimpleForm.builder()
                    .title(BedrockColorUtil.sanitizeTitleText(lm("dialog.level_title", player)))
                    .content(BedrockColorUtil.sanitizeBodyText(BedrockColorUtil.toBedrockText(bodyComp)))
                    .button(BedrockColorUtil.sanitizeButtonText(lm("dialog.level_btn_top", player)))
                    .button(BedrockColorUtil.sanitizeButtonText(lm("dialog.quest_title", player)))
                    .button(BedrockColorUtil.sanitizeButtonText(lm("dialog.close", player)))
                    .closedOrInvalidResultHandler(() -> BedrockFormHook.forceCloseScreen(player))
                    .validResultHandler(res -> {
                        if (res.clickedButtonId() == 0) {
                            openTop(player);
                        } else if (res.clickedButtonId() == 1) {
                            plugin.getQuestDialogMenu().openMain(player);
                        } else {
                            BedrockFormHook.forceCloseScreen(player);
                        }
                    })
                    .build();
            BedrockFormHook.sendForm(player, form);
            return;
        }

        List<ActionButton> buttons = List.of(
                ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.NETHER_STAR,
                                Component.text(lm("dialog.level_btn_top", player), NamedTextColor.YELLOW)))
                        .width(170)
                        .tooltip(Component.text(lm("dialog.level_btn_top_tip", player), NamedTextColor.GRAY))
                        .action(DialogAction.customClick((v, a) -> {
                            if (a instanceof Player p) {
                                openTop(p);
                            }
                        }, DialogButtons.CALLBACK_OPTIONS))
                        .build(),
                ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.WRITABLE_BOOK,
                                Component.text(lm("dialog.quest_title", player), NamedTextColor.GREEN)))
                        .width(170)
                        .tooltip(Component.text(lm("dialog.level_btn_quest_tip", player), NamedTextColor.GRAY))
                        .action(DialogAction.customClick((v, a) -> {
                            if (a instanceof Player p) {
                                plugin.getQuestDialogMenu().openMain(p);
                            }
                        }, DialogButtons.CALLBACK_OPTIONS))
                        .build()
        );
        DialogBase base = DialogBase.builder(Component.text(lm("dialog.level_title", player), NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(bodyComp)))
                .build();
        Dialog dialog = Dialog.create(b -> b.empty().base(base)
                .type(DialogType.multiAction(buttons, DialogButtons.closeButton(plugin, player, 170), 2)));
        player.showDialog(dialog);
    }

    /*
     * Opens the Top 10 Player Level ranking dialog.
     */
    public void openTop(@NotNull Player player) {
        List<LevelManager.LevelEntry> top = levelManager.getTopLevels(10);
        StringBuilder sb = new StringBuilder();
        if (top.isEmpty()) {
            sb.append("<gray>").append(TextUtil.escape(lm("dialog.lb_empty", player))).append("</gray>");
        } else {
            for (int i = 0; i < top.size(); i++) {
                LevelManager.LevelEntry e = top.get(i);
                String color = i == 0 ? "<#FFD166>" : (i == 1 ? "<#E0FBFC>" : (i == 2 ? "<#F4A261>" : "<gray>"));
                sb.append(color).append("#").append(i + 1).append(" <white>")
                        .append(TextUtil.escape(e.name())).append("</white> <dark_gray>-</dark_gray> ")
                        .append(levelManager.formatBadge(e.level())).append("\n");
            }
        }
        if (BedrockFormHook.isBedrockPlayer(player)) {
            SimpleForm form = SimpleForm.builder()
                    .title(BedrockColorUtil.sanitizeTitleText(lm("dialog.level_btn_top", player)))
                    .content(BedrockColorUtil.sanitizeBodyText(BedrockColorUtil.toBedrockText(TextUtil.parse(sb.toString()))))
                    .button(BedrockColorUtil.sanitizeButtonText(lm("dialog.back", player)))
                    .closedOrInvalidResultHandler(() -> BedrockFormHook.forceCloseScreen(player))
                    .validResultHandler(res -> openMain(player))
                    .build();
            BedrockFormHook.sendForm(player, form);
            return;
        }
        DialogBase base = DialogBase.builder(Component.text(lm("dialog.level_btn_top", player), NamedTextColor.WHITE))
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
     * Shorthand localization helper.
     */
    private @NotNull String lm(@NotNull String key, @NotNull Player player) {
        return plugin.getLanguageManager().getRaw(key, player);
    }
}
