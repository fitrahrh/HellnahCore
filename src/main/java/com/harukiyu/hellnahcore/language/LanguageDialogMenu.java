package com.harukiyu.hellnahcore.language;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.hook.BedrockColorUtil;
import com.harukiyu.hellnahcore.hook.BedrockFormHook;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.ui.DialogButtons;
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
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.geysermc.cumulus.form.SimpleForm;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/*
 * Dual-platform 2-language selection dialog (Bahasa Indonesia & English)
 * using Paper Native Dialog API on Java and Cumulus SimpleForm on Bedrock.
 */
public final class LanguageDialogMenu {

    private final HellnahCore plugin;

    /*
     * Creates the language selection UI menu bound to HellnahCore.
     */
    public LanguageDialogMenu(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    /*
     * Opens the language selector dialog without inline feedback or back button.
     */
    public void open(@NotNull Player player) {
        open(player, null, null);
    }

    /*
     * Opens the language selector dialog with an optional Back callback (used when opened from /settings).
     */
    public void open(@NotNull Player player, @Nullable Runnable onBack) {
        open(player, null, onBack);
    }

    /*
     * Opens the language selector dialog with optional inline confirmation feedback and Back callback.
     */
    public void open(@NotNull Player player, @Nullable String inlineFeedback, @Nullable Runnable onBack) {
        LanguageManager lm = plugin.getLanguageManager();
        Language current = lm.getEffectiveLanguage(player);
        Locale clientLocale = player.locale();
        Language detected = lm.findMatchingLocale(clientLocale);
        String clientLabel = detected != null ? detected.name() : clientLocale.toString();

        if (BedrockFormHook.isBedrockPlayer(player)) {
            openBedrock(player, current, clientLabel, inlineFeedback, onBack);
            return;
        }

        String title = lm.getRaw("dialog.lang_title", player);
        String bodyMini = lm.getRaw("dialog.lang_body_header", player)
                + "\n" + lm.getRaw("dialog.lang_body_current", player)
                + "\n" + lm.getRaw("dialog.lang_body_client", player)
                + "\n" + lm.getRaw("dialog.lang_body_instruction", player);

        Component bodyComp = TextUtil.parse(bodyMini,
                Placeholder.unparsed("current_name", current.name()),
                Placeholder.unparsed("client_name", clientLabel));

        if (inlineFeedback != null && !inlineFeedback.isBlank()) {
            bodyComp = bodyComp.append(Component.newline()).append(Component.newline())
                    .append(TextUtil.parse(inlineFeedback));
        }

        List<ActionButton> buttons = new ArrayList<>();
        for (Language lang : lm.getRegisteredLanguages()) {
            boolean active = lang.code().equalsIgnoreCase(current.code());
            Component label = Component.text(lang.name(), active ? NamedTextColor.GREEN : NamedTextColor.WHITE);
            Component tooltip = TextUtil.parse(lm.getRaw("dialog.lang_button_tip", player),
                    Placeholder.unparsed("lang_name", lang.name()));
            buttons.add(ActionButton.builder(label)
                    .width(150)
                    .tooltip(tooltip)
                    .action(DialogAction.customClick((view, audience) -> {
                        if (audience instanceof Player p) {
                            handleSelection(p, lang, onBack);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }

        Component finalBody = bodyComp;
        ActionButton exitBtn = onBack != null
                ? DialogButtons.backButton(plugin, player, 150, onBack)
                : DialogButtons.closeButton(plugin, player, 150);
        Dialog dialog = Dialog.create(builder -> builder.empty()
                .base(DialogBase.builder(Component.text(title, NamedTextColor.WHITE))
                        .canCloseWithEscape(true)
                        .pause(false)
                        .afterAction(DialogBase.DialogAfterAction.NONE)
                        .body(List.of(DialogBody.plainMessage(finalBody)))
                        .build())
                .type(DialogType.multiAction(buttons, exitBtn, 2)));
        player.showDialog(dialog);
    }

    /*
     * Opens the Bedrock 7+1 compliant SimpleForm language picker.
     */
    private void openBedrock(@NotNull Player player,
                             @NotNull Language current,
                             @NotNull String clientLabel,
                             @Nullable String inlineFeedback,
                             @Nullable Runnable onBack) {
        LanguageManager lm = plugin.getLanguageManager();
        String title = BedrockColorUtil.sanitizeTitleText(lm.getRaw("dialog.lang_title", player));
        String bodyMini = lm.getRaw("dialog.lang_body_header", player)
                + "\n" + lm.getRaw("dialog.lang_body_current", player)
                + "\n" + lm.getRaw("dialog.lang_body_client", player)
                + "\n" + lm.getRaw("dialog.lang_body_instruction", player);

        Component bodyComp = TextUtil.parse(bodyMini,
                Placeholder.unparsed("current_name", current.name()),
                Placeholder.unparsed("client_name", clientLabel));
        StringBuilder content = new StringBuilder(BedrockColorUtil.sanitizeBodyText(BedrockColorUtil.toBedrockText(bodyComp)));
        if (inlineFeedback != null && !inlineFeedback.isBlank()) {
            content.append("\n\n").append(BedrockColorUtil.sanitizeBodyText(inlineFeedback));
        }

        List<Language> list = new ArrayList<>(lm.getRegisteredLanguages());
        SimpleForm.Builder fb = SimpleForm.builder()
                .title(title)
                .content(content.toString());
        for (Language lang : list) {
            fb.button(BedrockColorUtil.sanitizeButtonText(lang.name()));
        }
        fb.button(BedrockColorUtil.sanitizeButtonText(lm.getRaw(onBack != null ? "dialog.back" : "dialog.close", player)));
        fb.closedOrInvalidResultHandler(() -> {
            if (onBack != null) {
                onBack.run();
            } else {
                BedrockFormHook.forceCloseScreen(player);
            }
        });
        fb.validResultHandler(res -> {
            int idx = res.clickedButtonId();
            if (idx >= 0 && idx < list.size()) {
                handleSelection(player, list.get(idx), onBack);
            } else if (onBack != null) {
                onBack.run();
            } else {
                BedrockFormHook.forceCloseScreen(player);
            }
        });
        BedrockFormHook.sendForm(player, fb.build());
    }

    /*
     * Saves the chosen language, plays feedback sound, and refreshes the dialog inline.
     */
    private void handleSelection(@NotNull Player player, @NotNull Language chosen, @Nullable Runnable onBack) {
        plugin.getLanguageManager().setPlayerLanguage(player, chosen);
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.2f);
        String rawConfirm = plugin.getLanguageManager().getRaw("lang.changed", player)
                .replace("<lang_name>", chosen.name())
                .replace("<lang_code>", chosen.code());
        String cleanFeedback = MessageService.stripPrefixForDialog(rawConfirm);
        open(player, cleanFeedback, onBack);
    }
}
