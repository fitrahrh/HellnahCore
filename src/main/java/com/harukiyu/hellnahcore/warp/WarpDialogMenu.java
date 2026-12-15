package com.harukiyu.hellnahcore.warp;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.hook.BedrockColorUtil;
import com.harukiyu.hellnahcore.hook.BedrockFormHook;
import com.harukiyu.hellnahcore.hook.PlaceholderAPIHook;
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
import org.bukkit.entity.Player;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.cumulus.util.FormImage;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/*
 * Dual-platform Server Warp Directory UI using Paper Native Dialog API (Java)
 * and Cumulus 7+1 SimpleForm (Bedrock).
 */
public final class WarpDialogMenu {

    private final HellnahCore plugin;

    /*
     * Creates the Warp directory UI bound to HellnahCore.
     */
    public WarpDialogMenu(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    /*
     * Opens the Server Warps dialog menu for Java or Bedrock players.
     */
    public void open(@NotNull Player player) {
        List<ServerWarp> list = new ArrayList<>(plugin.getWarpManager().getWarps());
        if (list.isEmpty()) {
            plugin.getMessageService().sendKey(player, "warp.empty");
            return;
        }
        if (BedrockFormHook.isBedrockPlayer(player)) {
            openBedrock(player, list);
            return;
        }

        String title = plugin.getLanguageManager().getRaw("dialog.warp_title", player);
        Component body = TextUtil.parse(plugin.getLanguageManager().getRaw("dialog.warp_body", player));
        int cols = list.size() >= 6 ? 3 : 2;
        int colWidth = cols == 3 ? 120 : 150;

        List<ActionButton> sizedButtons = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            ServerWarp warp = list.get(i);
            String btnText = PlaceholderAPIHook.setPlaceholders(player, warp.buttonText());
            String tooltipRaw = PlaceholderAPIHook.setPlaceholders(player, warp.tooltip().replace("\\n", "\n"));
            Component label = SpriteResolver.createButtonLabel(player, warp.icon(),
                    TextUtil.parse(TextUtil.convertLegacyToMiniMessage(btnText)).colorIfAbsent(NamedTextColor.WHITE));
            String clickTp = plugin.getLanguageManager().getRaw("dialog.warp_click_tp", player);
            String fullTip = "<#FFD166>" + TextUtil.escape(TextUtil.plain(TextUtil.parse(btnText))) + "</#FFD166>"
                    + (tooltipRaw.isBlank() ? "" : "\n<gray>" + TextUtil.convertLegacyToMiniMessage(tooltipRaw) + "</gray>")
                    + "\n<green>" + TextUtil.escape(clickTp) + "</green>";
            sizedButtons.add(ActionButton.builder(label)
                    .width(colWidth)
                    .tooltip(TextUtil.parse(fullTip))
                    .action(DialogAction.customClick((view, audience) -> {
                        if (audience instanceof Player p) {
                            BedrockFormHook.forceCloseScreen(p);
                            plugin.getWarpManager().teleportToWarp(p, warp.id());
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }

        Dialog dialog = Dialog.create(b -> b.empty()
                .base(DialogBase.builder(Component.text(title, NamedTextColor.WHITE))
                        .canCloseWithEscape(true)
                        .pause(false)
                        .afterAction(DialogBase.DialogAfterAction.NONE)
                        .body(List.of(DialogBody.plainMessage(body)))
                        .build())
                .type(DialogType.multiAction(sizedButtons, DialogButtons.closeButton(plugin, player, 140), cols)));
        player.showDialog(dialog);
    }

    /*
     * Opens the Bedrock 7+1 compliant SimpleForm server warp picker.
     */
    private void openBedrock(@NotNull Player player, @NotNull List<ServerWarp> list) {
        String title = BedrockColorUtil.sanitizeTitleText(plugin.getLanguageManager().getRaw("dialog.warp_title", player));
        String content = BedrockColorUtil.sanitizeBodyText(plugin.getLanguageManager().getRaw("dialog.warp_body", player));

        SimpleForm.Builder fb = SimpleForm.builder().title(title).content(content);
        for (ServerWarp warp : list) {
            String btnText = PlaceholderAPIHook.setPlaceholders(player, warp.buttonText());
            fb.button(BedrockColorUtil.sanitizeButtonText(btnText),
                    FormImage.Type.URL, BedrockColorUtil.materialTexture(warp.icon()));
        }
        fb.button(BedrockColorUtil.sanitizeButtonText(plugin.getLanguageManager().getRaw("dialog.close", player)));
        fb.closedOrInvalidResultHandler(() -> BedrockFormHook.forceCloseScreen(player));
        fb.validResultHandler(res -> {
            int idx = res.clickedButtonId();
            if (idx >= 0 && idx < list.size()) {
                BedrockFormHook.forceCloseScreen(player);
                plugin.getWarpManager().teleportToWarp(player, list.get(idx).id());
            } else {
                BedrockFormHook.forceCloseScreen(player);
            }
        });
        BedrockFormHook.sendForm(player, fb.build());
    }
}
