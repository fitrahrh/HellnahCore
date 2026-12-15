package com.harukiyu.hellnahcore.scoreboard;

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
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.geysermc.cumulus.form.SimpleForm;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/*
 * Dual-platform /scoreboard (/sb) customization menu allowing players to toggle
 * the sidebar globally or disable/enable individual scoreboard columns.
 */
public final class ScoreboardDialogMenu {

    /*
     * Column metadata entry for building uniform Java Dialog and Bedrock Form buttons.
     */
    private record ColumnOption(@NotNull String key, @NotNull String labelKey, @NotNull Material icon) {
    }

    private static final List<ColumnOption> COLUMN_OPTIONS = List.of(
            new ColumnOption(ScoreboardManager.COL_PLAYER, "dialog.sb_col_player", Material.PLAYER_HEAD),
            new ColumnOption(ScoreboardManager.COL_RANK, "dialog.sb_col_rank", Material.NAME_TAG),
            new ColumnOption(ScoreboardManager.COL_MONEY, "dialog.sb_col_money", Material.GOLD_INGOT),
            new ColumnOption(ScoreboardManager.COL_SALDO, "dialog.sb_col_saldo", Material.EMERALD),
            new ColumnOption(ScoreboardManager.COL_GUILD, "dialog.sb_col_guild", Material.WHITE_BANNER),
            new ColumnOption(ScoreboardManager.COL_CLAIM, "dialog.sb_col_claim", Material.GOLDEN_SHOVEL),
            new ColumnOption(ScoreboardManager.COL_LANDS, "dialog.sb_col_lands", Material.GRASS_BLOCK),
            new ColumnOption(ScoreboardManager.COL_FOOTER, "dialog.sb_col_footer", Material.BOOK)
    );

    private final HellnahCore plugin;

    /*
     * Creates the scoreboard customization dialog presenter bound to HellnahCore.
     */
    public ScoreboardDialogMenu(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    /*
     * Opens the scoreboard customization dialog with optional Back navigation callback.
     */
    public void open(@NotNull Player player, @Nullable Runnable onBack) {
        if (BedrockFormHook.isBedrockPlayer(player)) {
            openBedrock(player, onBack);
        } else {
            openJava(player, onBack);
        }
    }

    /*
     * Opens the Paper Native Dialog API scoreboard toggle menu for Java Edition.
     */
    private void openJava(@NotNull Player player, @Nullable Runnable onBack) {
        PlayerData data = plugin.getPlayerDataManager().getData(player);
        String title = plugin.getLanguageManager().getRaw("dialog.sb_title", player);
        String bodyRaw = plugin.getLanguageManager().getRaw("dialog.sb_body", player);
        String onText = plugin.getLanguageManager().getRaw("dialog.state_on", player);
        String offText = plugin.getLanguageManager().getRaw("dialog.state_off", player);

        List<ActionButton> buttons = new ArrayList<>();
        String masterLabel = plugin.getLanguageManager().getRaw("dialog.sb_master", player);
        boolean masterOn = data.isScoreboardEnabled();
        Component masterComp = SpriteResolver.createButtonLabel(player, Material.FILLED_MAP,
                TextUtil.parse("<white>" + TextUtil.escape(masterLabel) + ": </white>"
                        + (masterOn ? "<#00E676>" + onText + "</#00E676>" : "<#D90429>" + offText + "</#D90429>")));
        buttons.add(ActionButton.builder(masterComp)
                .width(180)
                .tooltip(Component.text(plugin.getLanguageManager().getRaw("dialog.sb_master_tip", player), NamedTextColor.GRAY))
                .action(DialogAction.customClick((view, audience) -> {
                    if (audience instanceof Player p) {
                        plugin.getScoreboardManager().toggle(p);
                        openJava(p, onBack);
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());

        for (ColumnOption opt : COLUMN_OPTIONS) {
            boolean visible = data.isScoreboardColumnVisible(opt.key());
            String colName = plugin.getLanguageManager().getRaw(opt.labelKey(), player);
            Component btnLabel = SpriteResolver.createButtonLabel(player, opt.icon(),
                    TextUtil.parse("<white>" + TextUtil.escape(colName) + ": </white>"
                            + (visible ? "<#00E676>" + onText + "</#00E676>" : "<#D90429>" + offText + "</#D90429>")));
            buttons.add(ActionButton.builder(btnLabel)
                    .width(180)
                    .tooltip(Component.text(plugin.getLanguageManager().getRaw("dialog.sb_col_tip", player), NamedTextColor.GRAY))
                    .action(DialogAction.customClick((view, audience) -> {
                        if (audience instanceof Player p) {
                            plugin.getScoreboardManager().toggleColumn(p, opt.key());
                            openJava(p, onBack);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }

        if (onBack != null) {
            buttons.add(DialogButtons.backButton(plugin, player, 180, onBack));
        }

        DialogBase base = DialogBase.builder(Component.text(title, NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(TextUtil.parse(bodyRaw))))
                .build();
        ActionButton close = DialogButtons.closeButton(plugin, player, 180);
        Dialog dialog = Dialog.create(b -> b.empty().base(base).type(DialogType.multiAction(buttons, close, 2)));
        player.showDialog(dialog);
    }

    /*
     * Opens the Bedrock 7+1 compliant SimpleForm scoreboard customization menu.
     */
    private void openBedrock(@NotNull Player player, @Nullable Runnable onBack) {
        PlayerData data = plugin.getPlayerDataManager().getData(player);
        String title = BedrockColorUtil.sanitizeTitleText(plugin.getLanguageManager().getRaw("dialog.sb_title", player));
        String content = BedrockColorUtil.sanitizeBodyText(plugin.getLanguageManager().getRaw("dialog.sb_body", player));

        SimpleForm.Builder fb = SimpleForm.builder().title(title).content(content);
        fb.button(BedrockColorUtil.sanitizeToggleButtonText(
                plugin.getLanguageManager().getRaw("dialog.sb_master", player), data.isScoreboardEnabled()));

        for (ColumnOption opt : COLUMN_OPTIONS) {
            String colName = plugin.getLanguageManager().getRaw(opt.labelKey(), player);
            fb.button(BedrockColorUtil.sanitizeToggleButtonText(colName, data.isScoreboardColumnVisible(opt.key())));
        }
        if (onBack != null) {
            fb.button(BedrockColorUtil.sanitizeButtonText(plugin.getLanguageManager().getRaw("dialog.back", player)));
        }
        fb.button(BedrockColorUtil.sanitizeButtonText(plugin.getLanguageManager().getRaw("dialog.close", player)));

        fb.closedOrInvalidResultHandler(() -> BedrockFormHook.forceCloseScreen(player));
        fb.validResultHandler(res -> {
            int idx = res.clickedButtonId();
            if (idx == 0) {
                plugin.getScoreboardManager().toggle(player);
                openBedrock(player, onBack);
            } else if (idx >= 1 && idx <= COLUMN_OPTIONS.size()) {
                plugin.getScoreboardManager().toggleColumn(player, COLUMN_OPTIONS.get(idx - 1).key());
                openBedrock(player, onBack);
            } else if (onBack != null && idx == COLUMN_OPTIONS.size() + 1) {
                onBack.run();
            } else {
                BedrockFormHook.forceCloseScreen(player);
            }
        });
        BedrockFormHook.sendForm(player, fb.build());
    }
}
