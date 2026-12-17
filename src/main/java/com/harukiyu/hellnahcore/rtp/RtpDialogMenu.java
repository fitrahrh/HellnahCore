package com.harukiyu.hellnahcore.rtp;

import com.harukiyu.hellnahcore.HellnahCore;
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
import org.bukkit.entity.Player;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.cumulus.util.FormImage;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/*
 * Dual-platform 3-Dimension RTP selection dialog (Java Paper Native Dialog & Bedrock 7+1 SimpleForm).
 */
public final class RtpDialogMenu {

    private final HellnahCore plugin;

    /*
     * Creates the RTP Dialog Menu bound to HellnahCore.
     */
    public RtpDialogMenu(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    /*
     * Opens the 3-dimension RTP picker for Java or Bedrock players.
     */
    public void open(@NotNull Player player) {
        if (BedrockFormHook.isBedrockPlayer(player)) {
            openBedrock(player);
            return;
        }
        List<ActionButton> buttons = new ArrayList<>();
        for (RtpDimension dim : RtpDimension.values()) {
            boolean unlocked = plugin.getRtpManager().isUnlocked(player.getUniqueId(), dim);
            Component label = SpriteResolver.createButtonLabel(player, dim.getIcon(),
                    Component.text(dim.getDisplayName(), unlocked ? NamedTextColor.WHITE : NamedTextColor.GRAY));
            Component tip = unlocked
                    ? TextUtil.parse(plugin.getLanguageManager().getRaw("dialog.rtp_unlocked_tip", player),
                            net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("dimension", dim.getDisplayName()))
                    : TextUtil.parse(plugin.getLanguageManager().getRaw("dialog.rtp_locked_tip", player),
                            net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("dimension", dim.getDisplayName()));
            buttons.add(ActionButton.builder(label)
                    .width(120)
                    .tooltip(tip)
                    .action(DialogAction.customClick((view, audience) -> {
                        if (audience instanceof Player p) {
                            BedrockFormHook.forceCloseScreen(p);
                            plugin.getRtpManager().startRtp(p, dim);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }

        String title = plugin.getLanguageManager().getRaw("dialog.rtp_title", player);
        Component body = TextUtil.parse(plugin.getLanguageManager().getRaw("dialog.rtp_body", player));
        Dialog dialog = Dialog.create(b -> b.empty()
                .base(DialogBase.builder(Component.text(title, NamedTextColor.WHITE))
                        .canCloseWithEscape(true)
                        .pause(false)
                        .afterAction(DialogBase.DialogAfterAction.NONE)
                        .body(List.of(DialogBody.plainMessage(body)))
                        .build())
                .type(DialogType.multiAction(buttons, DialogButtons.closeButton(plugin, player, 140), 3)));
        player.showDialog(dialog);
    }

    /*
     * Opens the Bedrock 7+1 SimpleForm 3-dimension RTP selector.
     */
    private void openBedrock(@NotNull Player player) {
        String title = BedrockColorUtil.sanitizeTitleText(plugin.getLanguageManager().getRaw("dialog.rtp_title", player));
        String content = BedrockColorUtil.sanitizeBodyText(plugin.getLanguageManager().getRaw("dialog.rtp_body", player));
        RtpDimension[] dims = RtpDimension.values();

        String lockedTag = plugin.getLanguageManager().getRaw("dialog.locked_tag", player);
        SimpleForm.Builder fb = SimpleForm.builder().title(title).content(content);
        for (RtpDimension dim : dims) {
            boolean unlocked = plugin.getRtpManager().isUnlocked(player.getUniqueId(), dim);
            String text = dim.getDisplayName() + (unlocked ? "" : " (" + lockedTag + ")");
            fb.button(BedrockColorUtil.sanitizeButtonText(text),
                    FormImage.Type.URL, BedrockColorUtil.materialTexture(dim.getIcon()));
        }
        fb.button(BedrockColorUtil.sanitizeButtonText(plugin.getLanguageManager().getRaw("dialog.close", player)));
        fb.closedOrInvalidResultHandler(() -> BedrockFormHook.forceCloseScreen(player));
        fb.validResultHandler(res -> {
            int idx = res.clickedButtonId();
            if (idx >= 0 && idx < dims.length) {
                BedrockFormHook.forceCloseScreen(player);
                plugin.getRtpManager().startRtp(player, dims[idx]);
            } else {
                BedrockFormHook.forceCloseScreen(player);
            }
        });
        BedrockFormHook.sendForm(player, fb.build());
    }
}
