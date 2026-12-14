package com.harukiyu.hellnahcore.ui;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.hook.BedrockColorUtil;
import com.harukiyu.hellnahcore.hook.BedrockFormHook;
import com.harukiyu.hellnahcore.util.TextUtil;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.geysermc.cumulus.form.SimpleForm;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/*
 * Standardized Paper Native Dialog API & Bedrock Cumulus helpers.
 * Guarantees plain white icon-less Back/Close buttons, 365-day callback options,
 * and zero chat prefixes or vertical bars inside UI screens.
 */
public final class DialogButtons {

    public static final ClickCallback.Options CALLBACK_OPTIONS = ClickCallback.Options.builder()
            .uses(-1)
            .lifetime(Duration.ofDays(365))
            .build();

    /*
     * Prevents instantiation of utility class.
     */
    private DialogButtons() {
    }

    /*
     * Creates a standardized plain white Back button with zero sprite icon.
     */
    public static @NotNull ActionButton backButton(@NotNull HellnahCore plugin,
                                                   @NotNull Player player,
                                                   int width,
                                                   @NotNull Runnable onBack) {
        String label = plugin.getLanguageManager().getRaw("dialog.back", player);
        String tip = plugin.getLanguageManager().getRaw("dialog.back_tip", player);
        return ActionButton.builder(Component.text(label, NamedTextColor.WHITE))
                .width(width)
                .tooltip(Component.text(tip, NamedTextColor.GRAY))
                .action(DialogAction.customClick((view, audience) -> {
                    if (audience instanceof Player) {
                        onBack.run();
                    }
                }, CALLBACK_OPTIONS))
                .build();
    }

    /*
     * Creates a standardized plain white Close button with zero sprite icon.
     */
    public static @NotNull ActionButton closeButton(@NotNull HellnahCore plugin,
                                                    @NotNull Player player,
                                                    int width) {
        String label = plugin.getLanguageManager().getRaw("dialog.close", player);
        String tip = plugin.getLanguageManager().getRaw("dialog.close_tip", player);
        return ActionButton.builder(Component.text(label, NamedTextColor.WHITE))
                .width(width)
                .tooltip(Component.text(tip, NamedTextColor.GRAY))
                .action(DialogAction.customClick((view, audience) -> {
                    if (audience instanceof Player p) {
                        BedrockFormHook.forceCloseScreen(p);
                    }
                }, CALLBACK_OPTIONS))
                .build();
    }

    /*
     * Displays a dual-platform notice modal with optional Back callback.
     */
    public static void showNotice(@NotNull HellnahCore plugin,
                                  @NotNull Player player,
                                  @NotNull String titleText,
                                  @NotNull String bodyMini,
                                  @Nullable Runnable onBack) {
        if (BedrockFormHook.isBedrockPlayer(player)) {
            SimpleForm.Builder fb = SimpleForm.builder()
                    .title(BedrockColorUtil.sanitizeTitleText(titleText))
                    .content(BedrockColorUtil.sanitizeBodyText(bodyMini));
            if (onBack != null) {
                fb.button(BedrockColorUtil.sanitizeButtonText(plugin.getLanguageManager().getRaw("dialog.back", player)));
            }
            fb.button(BedrockColorUtil.sanitizeButtonText(plugin.getLanguageManager().getRaw("dialog.close", player)));
            fb.closedOrInvalidResultHandler(() -> BedrockFormHook.forceCloseScreen(player));
            fb.validResultHandler(res -> {
                if (onBack != null && res.clickedButtonId() == 0) {
                    onBack.run();
                } else {
                    BedrockFormHook.forceCloseScreen(player);
                }
            });
            BedrockFormHook.sendForm(player, fb.build());
            return;
        }

        List<ActionButton> buttons = new ArrayList<>();
        if (onBack != null) {
            buttons.add(backButton(plugin, player, 140, onBack));
        }
        ActionButton close = closeButton(plugin, player, 140);
        DialogBase base = DialogBase.builder(Component.text(titleText, NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(TextUtil.parse(bodyMini))))
                .build();

        Dialog dialog = Dialog.create(b -> {
            if (buttons.isEmpty()) {
                b.empty().base(base).type(DialogType.notice(close));
            } else {
                b.empty().base(base).type(DialogType.multiAction(buttons, close, 1));
            }
        });
        player.showDialog(dialog);
    }
}
