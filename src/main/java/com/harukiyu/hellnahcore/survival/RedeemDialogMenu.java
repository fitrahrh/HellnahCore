package com.harukiyu.hellnahcore.survival;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.hook.BedrockColorUtil;
import com.harukiyu.hellnahcore.hook.BedrockFormHook;
import com.harukiyu.hellnahcore.ui.DialogButtons;
import com.harukiyu.hellnahcore.util.TextUtil;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.geysermc.cumulus.form.CustomForm;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/*
 * Dual-platform /redeem input dialog using Paper Native Dialog TextDialogInput (Java)
 * and Cumulus CustomForm (Bedrock) with zero chat prefixes or vertical bars.
 */
public final class RedeemDialogMenu {

    private final HellnahCore plugin;

    /*
     * Constructs the redeem dialog menu bound to HellnahCore.
     */
    public RedeemDialogMenu(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    /*
     * Opens the redeem code input form for Java or Bedrock players.
     */
    public void open(@NotNull Player player) {
        String title = plugin.getLanguageManager().getRaw("dialog.redeem_title", player);
        String body = plugin.getLanguageManager().getRaw("dialog.redeem_body", player);
        String inputLabel = plugin.getLanguageManager().getRaw("dialog.redeem_input_label", player);
        String submitLabel = plugin.getLanguageManager().getRaw("dialog.redeem_submit", player);

        if (BedrockFormHook.isBedrockPlayer(player)) {
            CustomForm form = CustomForm.builder()
                    .title(BedrockColorUtil.sanitizeTitleText(title))
                    .label(BedrockColorUtil.sanitizeBodyText(body))
                    .input("§f" + inputLabel, "WELCOME2026")
                    .closedOrInvalidResultHandler(() -> BedrockFormHook.forceCloseScreen(player))
                    .validResultHandler(res -> {
                        String code = res.asInput(1);
                        if (code != null && !code.isBlank()) {
                            plugin.getRedeemManager().attemptRedeem(player, code.trim());
                        }
                    })
                    .build();
            BedrockFormHook.sendForm(player, form);
            return;
        }

        ActionButton submitBtn = ActionButton.builder(Component.text(submitLabel, NamedTextColor.GREEN))
                .width(150)
                .tooltip(Component.text("Submit and claim rewards for this code", NamedTextColor.GRAY))
                .action(DialogAction.customClick((view, audience) -> {
                    if (audience instanceof Player p) {
                        String code = view.getText("redeem_code");
                        BedrockFormHook.forceCloseScreen(p);
                        if (code != null && !code.isBlank()) {
                            plugin.getRedeemManager().attemptRedeem(p, code.trim());
                        }
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build();

        ActionButton closeBtn = DialogButtons.closeButton(plugin, player, 150);
        DialogBase base = DialogBase.builder(Component.text(title, NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(TextUtil.parse(body))))
                .inputs(List.of(DialogInput.text("redeem_code", Component.text(inputLabel, NamedTextColor.GRAY))
                        .maxLength(48)
                        .build()))
                .build();

        Dialog dialog = Dialog.create(b -> b.empty().base(base).type(DialogType.multiAction(List.of(submitBtn), closeBtn, 1)));
        player.showDialog(dialog);
    }
}
