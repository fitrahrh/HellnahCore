package com.harukiyu.hellnahcore.bounty;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.economy.CurrencyDefinition;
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
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.geysermc.cumulus.form.CustomForm;
import org.geysermc.cumulus.form.SimpleForm;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/*
 * Dual-platform /bounty Dialog UI (Java Paper Native Dialog & Bedrock Cumulus Forms)
 * for viewing active bounties, placing new bounties, and activating the ActionBar Bounty Tracker.
 */
public final class BountyDialogMenu {

    private final HellnahCore plugin;
    private final BountyManager manager;

    /*
     * Constructs the BountyDialogMenu presenter bound to HellnahCore.
     */
    public BountyDialogMenu(@NotNull HellnahCore plugin, @NotNull BountyManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    /*
     * Opens the main Bounty Board showing active targets and a Place Bounty action.
     */
    public void openMain(@NotNull Player player) {
        List<BountyEntry> bounties = manager.getSortedBounties();
        CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
        String title = lm("dialog.bounty_title", player);
        String bodyText = bounties.isEmpty()
                ? lm("dialog.bounty_empty", player)
                : lm("dialog.bounty_body", player)
                        .replace("<count>", String.valueOf(bounties.size()))
                        .replace("<min>", primary.format(manager.getMinAmount()));

        if (BedrockFormHook.isBedrockPlayer(player)) {
            openBedrockMain(player, title, bodyText, bounties, primary);
            return;
        }

        List<ActionButton> buttons = new ArrayList<>();
        buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.GOLD_INGOT,
                        Component.text(lm("dialog.bounty_btn_place", player), NamedTextColor.GREEN)))
                .width(180)
                .tooltip(TextUtil.parse(lm("dialog.bounty_tip_place", player)
                        .replace("<min>", primary.format(manager.getMinAmount()))))
                .action(DialogAction.customClick((v, a) -> {
                    if (a instanceof Player p) {
                        openPlaceDialog(p, "");
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());

        for (BountyEntry entry : bounties) {
            boolean online = Bukkit.getPlayer(entry.getTargetUuid()) != null;
            String statusColor = online ? "<#00E676>" : "<gray>";
            String statusClose = online ? "</#00E676>" : "</gray>";
            String label = statusColor + TextUtil.escape(entry.getTargetName()) + statusClose
                    + " <yellow>" + TextUtil.escape(primary.format(entry.getTotalAmount())) + "</yellow>";
            String tip = "<white>" + TextUtil.escape(entry.getTargetName()) + "</white>\n"
                    + "<gray>Reward: <yellow>" + TextUtil.escape(primary.format(entry.getTotalAmount())) + "</yellow></gray>\n"
                    + "<gray>Status: " + (online ? "<#00E676>Online</#00E676>" : "<gray>Offline</gray>") + "</gray>";
            buttons.add(ActionButton.builder(SpriteResolver.renderPlayerHead(entry.getTargetUuid(), entry.getTargetName())
                            .append(Component.space()).append(TextUtil.parse(label)))
                    .width(180)
                    .tooltip(TextUtil.parse(tip))
                    .action(DialogAction.customClick((v, a) -> {
                        if (a instanceof Player p) {
                            openTargetDetail(p, entry);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }

        DialogBase base = DialogBase.builder(Component.text(title, NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(TextUtil.parse(bodyText))))
                .build();
        Dialog dialog = Dialog.create(b -> b.empty().base(base)
                .type(DialogType.multiAction(buttons, DialogButtons.closeButton(plugin, player, 180), 2)));
        player.showDialog(dialog);
    }

    /*
     * Opens the Bedrock SimpleForm Bounty Board.
     */
    private void openBedrockMain(@NotNull Player player,
                                 @NotNull String title,
                                 @NotNull String bodyText,
                                 @NotNull List<BountyEntry> bounties,
                                 @NotNull CurrencyDefinition primary) {
        SimpleForm.Builder fb = SimpleForm.builder()
                .title(BedrockColorUtil.sanitizeTitleText(title))
                .content(BedrockColorUtil.sanitizeBodyText(bodyText))
                .button(BedrockColorUtil.sanitizeButtonText(lm("dialog.bounty_btn_place", player)));
        for (BountyEntry entry : bounties) {
            boolean online = Bukkit.getPlayer(entry.getTargetUuid()) != null;
            fb.button(BedrockColorUtil.sanitizeButtonText(
                    entry.getTargetName() + " - " + primary.format(entry.getTotalAmount()) + (online ? " (Online)" : " (Offline)")));
        }
        fb.button(BedrockColorUtil.sanitizeButtonText(lm("dialog.close", player)));
        fb.closedOrInvalidResultHandler(() -> BedrockFormHook.forceCloseScreen(player));
        fb.validResultHandler(res -> {
            int idx = res.clickedButtonId();
            if (idx == 0) {
                openPlaceDialog(player, "");
            } else if (idx - 1 >= 0 && idx - 1 < bounties.size()) {
                openTargetDetail(player, bounties.get(idx - 1));
            } else {
                BedrockFormHook.forceCloseScreen(player);
            }
        });
        BedrockFormHook.sendForm(player, fb.build());
    }

    /*
     * Opens a target detail dialog with Add Bounty and ActionBar Bounty Tracker actions.
     */
    private void openTargetDetail(@NotNull Player player, @NotNull BountyEntry entry) {
        CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
        boolean online = Bukkit.getPlayer(entry.getTargetUuid()) != null;
        String detailBody = lm("dialog.bounty_detail_body", player)
                .replace("<target>", TextUtil.escape(entry.getTargetName()))
                .replace("<reward>", TextUtil.escape(primary.format(entry.getTotalAmount())))
                .replace("<status>", online ? "<#00E676>Online</#00E676>" : "<gray>Offline</gray>")
                .replace("<tracker_cost>", TextUtil.escape(primary.format(manager.getTrackerCost())))
                .replace("<tracker_sec>", String.valueOf(manager.getTrackerDurationSeconds()));

        if (BedrockFormHook.isBedrockPlayer(player)) {
            SimpleForm form = SimpleForm.builder()
                    .title(BedrockColorUtil.sanitizeTitleText(entry.getTargetName()))
                    .content(BedrockColorUtil.sanitizeBodyText(detailBody))
                    .button(BedrockColorUtil.sanitizeButtonText(lm("dialog.bounty_btn_track", player)))
                    .button(BedrockColorUtil.sanitizeButtonText(lm("dialog.bounty_btn_add", player)))
                    .button(BedrockColorUtil.sanitizeButtonText(lm("dialog.back", player)))
                    .closedOrInvalidResultHandler(() -> openMain(player))
                    .validResultHandler(res -> {
                        if (res.clickedButtonId() == 0) {
                            manager.startTracker(player, entry.getTargetUuid());
                        } else if (res.clickedButtonId() == 1) {
                            openPlaceDialog(player, entry.getTargetName());
                        } else {
                            openMain(player);
                        }
                    })
                    .build();
            BedrockFormHook.sendForm(player, form);
            return;
        }

        List<ActionButton> buttons = new ArrayList<>();
        buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.COMPASS,
                        Component.text(lm("dialog.bounty_btn_track", player), NamedTextColor.AQUA)))
                .width(175)
                .tooltip(TextUtil.parse(lm("dialog.bounty_tip_track", player)
                        .replace("<cost>", primary.format(manager.getTrackerCost()))
                        .replace("<sec>", String.valueOf(manager.getTrackerDurationSeconds()))))
                .action(DialogAction.customClick((v, a) -> {
                    if (a instanceof Player p) {
                        BedrockFormHook.forceCloseScreen(p);
                        manager.startTracker(p, entry.getTargetUuid());
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());
        buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.GOLD_INGOT,
                        Component.text(lm("dialog.bounty_btn_add", player), NamedTextColor.YELLOW)))
                .width(175)
                .action(DialogAction.customClick((v, a) -> {
                    if (a instanceof Player p) {
                        openPlaceDialog(p, entry.getTargetName());
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());

        DialogBase base = DialogBase.builder(Component.text(entry.getTargetName(), NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(TextUtil.parse(detailBody))))
                .build();
        Dialog dialog = Dialog.create(b -> b.empty().base(base)
                .type(DialogType.multiAction(buttons, DialogButtons.backButton(plugin, player, 175, () -> openMain(player)), 2)));
        player.showDialog(dialog);
    }

    /*
     * Opens the Place / Add Bounty input form for Java Native Dialog or Bedrock CustomForm.
     */
    private void openPlaceDialog(@NotNull Player player, @NotNull String initialTarget) {
        CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
        String title = lm("dialog.bounty_btn_place", player);
        String defaultAmt = String.valueOf((int) manager.getMinAmount());

        if (BedrockFormHook.isBedrockPlayer(player)) {
            CustomForm form = CustomForm.builder()
                    .title(BedrockColorUtil.sanitizeTitleText(title))
                    .input("Player Name", "Steve", initialTarget)
                    .input("Amount (Min " + primary.format(manager.getMinAmount()) + ")", defaultAmt, defaultAmt)
                    .closedOrInvalidResultHandler(() -> openMain(player))
                    .validResultHandler(res -> {
                        String tName = res.asInput(0);
                        String amtStr = res.asInput(1);
                        submitBountyForm(player, tName, amtStr);
                    })
                    .build();
            BedrockFormHook.sendForm(player, form);
            return;
        }

        ActionButton submit = ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.GOLD_INGOT,
                        Component.text(lm("dialog.bounty_btn_place", player), NamedTextColor.GREEN)))
                .width(160)
                .action(DialogAction.customClick((view, audience) -> {
                    if (audience instanceof Player p) {
                        BedrockFormHook.forceCloseScreen(p);
                        submitBountyForm(p, view.getText("bounty_target"), view.getText("bounty_amount"));
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build();
        ActionButton back = DialogButtons.backButton(plugin, player, 160, () -> openMain(player));
        DialogBase base = DialogBase.builder(Component.text(title, NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(TextUtil.parse(
                        lm("dialog.bounty_tip_place", player).replace("<min>", primary.format(manager.getMinAmount()))))))
                .inputs(List.of(
                        DialogInput.text("bounty_target", Component.text("Target Player", NamedTextColor.GRAY))
                                .initial(initialTarget).maxLength(24).build(),
                        DialogInput.text("bounty_amount", Component.text("Amount", NamedTextColor.GRAY))
                                .initial(defaultAmt).maxLength(16).build()
                ))
                .build();
        player.showDialog(Dialog.create(b -> b.empty().base(base).type(DialogType.confirmation(submit, back))));
    }

    private void submitBountyForm(@NotNull Player placer, String targetName, String amountRaw) {
        if (targetName == null || targetName.isBlank() || amountRaw == null || amountRaw.isBlank()) {
            plugin.getMessageService().sendKey(placer, "general.invalid_input");
            return;
        }
        double amt;
        try {
            amt = Double.parseDouble(amountRaw.trim());
        } catch (NumberFormatException ex) {
            plugin.getMessageService().sendKey(placer, "general.invalid_input");
            return;
        }
        Player online = Bukkit.getPlayerExact(targetName.trim());
        OfflinePlayer target = online != null ? online : Bukkit.getOfflinePlayer(targetName.trim());
        manager.placeBounty(placer, target, amt);
    }

    private @NotNull String lm(@NotNull String key, @NotNull Player player) {
        return plugin.getLanguageManager().getRaw(key, player);
    }
}
