package com.harukiyu.hellnahcore.fishing;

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
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.geysermc.cumulus.form.SimpleForm;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/*
 * Dual-platform /fish Hub, Fish Market (Sell All & Single Fish), and Tournament Leaderboard
 * using Paper Native Dialog API on Java and Cumulus SimpleForm on Bedrock.
 */
public final class FishingDialogMenu {

    private record SlottedFish(int slot, @NotNull ItemStack item, @NotNull FishData.CaughtFish fish) {
    }

    private final HellnahCore plugin;
    private final FishingManager manager;

    /*
     * Constructs the FishingDialogMenu presenter bound to HellnahCore.
     */
    public FishingDialogMenu(@NotNull HellnahCore plugin, @NotNull FishingManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    /*
     * Opens the main /fish Hub showing tournament status/countdown and navigation buttons.
     */
    public void openMain(@NotNull Player player) {
        boolean id = isIndonesian(player);
        String title = lm("dialog.fish_title", player);
        String statusLine;
        if (manager.isTournamentActive()) {
            statusLine = "<#00E676>" + (id ? "Turnamen AKTIF" : "Tournament ACTIVE") + "</#00E676> <gray>("
                    + manager.getActiveMode().getLabel(id) + " - <#FFD166>"
                    + FishingManager.formatCountdown(manager.getRemainingTournamentSeconds()) + "</#FFD166>)</gray>\n"
                    + "<gray>Boost: <#55FF55>+" + (int) manager.getRarityLuckBonusPercent() + "% Rarity</#55FF55> | <#55FF55>+"
                    + (int) manager.getWeightBonusPercent() + "% " + (id ? "Berat" : "Weight") + "</#55FF55></gray>";
        } else {
            FishingManager.NextScheduleInfo next = manager.getNextSchedule();
            statusLine = "<#FF5555>" + (id ? "Turnamen Tidak Aktif" : "Tournament Inactive") + "</#FF5555>"
                    + (next != null
                    ? "\n<gray>" + (id ? "Aktif dalam: " : "Starts in: ") + "<#FFD166>"
                            + FishingManager.formatCountdown(next.secondsUntil()) + "</#FFD166> ("
                            + next.schedule().mode().getLabel(id) + ")</gray>"
                    : "");
        }
        String body = lm("dialog.fish_body", player) + "\n\n" + statusLine;

        if (BedrockFormHook.isBedrockPlayer(player)) {
            SimpleForm form = SimpleForm.builder()
                    .title(BedrockColorUtil.sanitizeTitleText(title))
                    .content(BedrockColorUtil.sanitizeBodyText(body))
                    .button(BedrockColorUtil.sanitizeButtonText(lm("dialog.fish_btn_shop", player)))
                    .button(BedrockColorUtil.sanitizeButtonText(lm("dialog.fish_btn_top", player)))
                    .button(BedrockColorUtil.sanitizeButtonText(lm("dialog.fish_btn_rarities", player)))
                    .button(BedrockColorUtil.sanitizeButtonText(lm("dialog.close", player)))
                    .closedOrInvalidResultHandler(() -> BedrockFormHook.forceCloseScreen(player))
                    .validResultHandler(res -> {
                        switch (res.clickedButtonId()) {
                            case 0 -> openShop(player, null, () -> openMain(player));
                            case 1 -> openLeaderboard(player, () -> openMain(player));
                            case 2 -> openRarities(player);
                            default -> BedrockFormHook.forceCloseScreen(player);
                        }
                    })
                    .build();
            BedrockFormHook.sendForm(player, form);
            return;
        }

        List<ActionButton> buttons = new ArrayList<>();
        buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.GOLD_INGOT,
                        Component.text(lm("dialog.fish_btn_shop", player), NamedTextColor.GREEN)))
                .width(175)
                .tooltip(TextUtil.parse(lm("dialog.fish_tip_shop", player)))
                .action(DialogAction.customClick((v, a) -> {
                    if (a instanceof Player p) {
                        openShop(p, null, () -> openMain(p));
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());
        buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.FISHING_ROD,
                        Component.text(lm("dialog.fish_btn_top", player), NamedTextColor.YELLOW)))
                .width(175)
                .action(DialogAction.customClick((v, a) -> {
                    if (a instanceof Player p) {
                        openLeaderboard(p, () -> openMain(p));
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());
        buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.BOOK,
                        Component.text(lm("dialog.fish_btn_rarities", player), NamedTextColor.WHITE)))
                .width(175)
                .action(DialogAction.customClick((v, a) -> {
                    if (a instanceof Player p) {
                        openRarities(p);
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());

        DialogBase base = DialogBase.builder(Component.text(title, NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(TextUtil.parse(body))))
                .build();
        player.showDialog(Dialog.create(b -> b.empty().base(base)
                .type(DialogType.multiAction(buttons, DialogButtons.closeButton(plugin, player, 175), 2))));
    }

    /*
     * Opens the Fish Market dialog directly (callable from /fish shop or NPC command).
     */
    public void openShop(@NotNull Player player) {
        openShop(player, null, null);
    }

    /*
     * Renders the Fish Market dialog with Sell All Custom Fish and individual fish sell buttons.
     */
    private void openShop(@NotNull Player player, @Nullable String feedback, @Nullable Runnable onBack) {
        boolean id = isIndonesian(player);
        CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
        List<SlottedFish> found = collectPlayerFish(player);

        int totalCount = 0;
        double totalValue = 0.0;
        for (SlottedFish sf : found) {
            int amt = sf.item().getAmount();
            totalCount += amt;
            totalValue += sf.fish().worth() * amt;
        }
        String formattedTotal = primary.format(totalValue);

        StringBuilder body = new StringBuilder();
        if (feedback != null && !feedback.isBlank()) {
            body.append(feedback).append("\n\n");
        }
        body.append(lm("dialog.fish_shop_body", player)
                .replace("<count>", String.valueOf(totalCount))
                .replace("<total>", formattedTotal));

        String title = lm("dialog.fish_shop_title", player);
        if (BedrockFormHook.isBedrockPlayer(player)) {
            SimpleForm.Builder fb = SimpleForm.builder()
                    .title(BedrockColorUtil.sanitizeTitleText(title))
                    .content(BedrockColorUtil.sanitizeBodyText(body.toString()));
            if (totalCount > 0) {
                fb.button(BedrockColorUtil.sanitizeButtonText(
                        lm("dialog.fish_btn_sell_all", player) + " (" + totalCount + " - " + formattedTotal + ")"));
            }
            for (SlottedFish sf : found) {
                fb.button(BedrockColorUtil.sanitizeButtonText(
                        sf.fish().name() + " (" + FishData.formatWeight(sf.fish().weightKg())
                                + " - " + primary.format(sf.fish().worth() * sf.item().getAmount()) + ")"));
            }
            fb.button(BedrockColorUtil.sanitizeButtonText(lm(onBack != null ? "dialog.back" : "dialog.close", player)));
            final boolean hasSellAll = totalCount > 0;
            fb.closedOrInvalidResultHandler(() -> {
                if (onBack != null) {
                    onBack.run();
                } else {
                    BedrockFormHook.forceCloseScreen(player);
                }
            });
            fb.validResultHandler(res -> {
                int idx = res.clickedButtonId();
                if (hasSellAll && idx == 0) {
                    FishingManager.SellSummary sum = manager.sellAllFish(player);
                    String fbMsg = "<#00E676>" + (id ? "Berhasil menjual " : "Sold ") + sum.count()
                            + (id ? " ikan seharga " : " fish for ") + primary.format(sum.totalEarned()) + "!</#00E676>";
                    openShop(player, fbMsg, onBack);
                    return;
                }
                int fishIdx = hasSellAll ? (idx - 1) : idx;
                if (fishIdx >= 0 && fishIdx < found.size()) {
                    FishingManager.SellSummary sum = manager.sellFishSlot(player, found.get(fishIdx).slot());
                    String fbMsg = "<#00E676>" + (id ? "Berhasil menjual " : "Sold ") + sum.count()
                            + (id ? " ikan seharga " : " fish for ") + primary.format(sum.totalEarned()) + "!</#00E676>";
                    openShop(player, fbMsg, onBack);
                } else if (onBack != null) {
                    onBack.run();
                } else {
                    BedrockFormHook.forceCloseScreen(player);
                }
            });
            BedrockFormHook.sendForm(player, fb.build());
            return;
        }

        List<ActionButton> buttons = new ArrayList<>();
        if (totalCount > 0) {
            buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.EMERALD,
                            TextUtil.parse("<#00E676><bold>" + TextUtil.escape(lm("dialog.fish_btn_sell_all", player))
                                    + "</bold> <white>(" + totalCount + ")</white></#00E676>")))
                    .width(185)
                    .tooltip(TextUtil.parse("<gray>" + (id ? "Total pendapatan: " : "Total payout: ")
                            + "<#00E676>" + TextUtil.escape(formattedTotal) + "</#00E676></gray>"))
                    .action(DialogAction.customClick((v, a) -> {
                        if (a instanceof Player p) {
                            FishingManager.SellSummary sum = manager.sellAllFish(p);
                            String fbMsg = "<#00E676>" + (id ? "Berhasil menjual " : "Sold ") + sum.count()
                                    + (id ? " ikan seharga " : " fish for ") + primary.format(sum.totalEarned()) + "!</#00E676>";
                            openShop(p, fbMsg, onBack);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }

        int maxShown = Math.min(found.size(), 11);
        for (int i = 0; i < maxShown; i++) {
            SlottedFish sf = found.get(i);
            FishData.CaughtFish fish = sf.fish();
            FishRarity r = fish.rarity();
            double slotWorth = fish.worth() * sf.item().getAmount();
            String label = r.getColorTag() + TextUtil.escape(fish.name()) + r.getColorCloseTag()
                    + " <gray>" + FishData.formatWeight(fish.weightKg()) + "</gray>";
            String tip = r.getColorTag() + TextUtil.escape(fish.name()) + r.getColorCloseTag() + "\n"
                    + "<gray>Rarity: " + r.getColorTag() + r.getDisplayName() + r.getColorCloseTag() + "</gray>\n"
                    + "<gray>" + (id ? "Berat: " : "Weight: ") + "<white>" + FishData.formatWeight(fish.weightKg()) + "</white></gray>\n"
                    + "<gray>" + (id ? "Harga Jual: " : "Sell Price: ") + "<#00E676>" + TextUtil.escape(primary.format(slotWorth)) + "</#00E676></gray>\n"
                    + "<yellow>" + (id ? "Klik untuk jual ikan ini" : "Click to sell this fish") + "</yellow>";
            final int slot = sf.slot();
            buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, sf.item().getType(), TextUtil.parse(label)))
                    .width(185)
                    .tooltip(TextUtil.parse(tip))
                    .action(DialogAction.customClick((v, a) -> {
                        if (a instanceof Player p) {
                            FishingManager.SellSummary sum = manager.sellFishSlot(p, slot);
                            String fbMsg = "<#00E676>" + (id ? "Berhasil menjual " : "Sold ") + sum.count()
                                    + (id ? " ikan seharga " : " fish for ") + primary.format(sum.totalEarned()) + "!</#00E676>";
                            openShop(p, fbMsg, onBack);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }

        ActionButton exitBtn = onBack != null
                ? DialogButtons.backButton(plugin, player, 185, onBack)
                : DialogButtons.closeButton(plugin, player, 185);
        DialogBase base = DialogBase.builder(Component.text(title, NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(TextUtil.parse(body.toString()))))
                .build();
        player.showDialog(Dialog.create(b -> {
            if (buttons.isEmpty()) {
                b.empty().base(base).type(DialogType.notice(exitBtn));
            } else {
                b.empty().base(base).type(DialogType.multiAction(buttons, exitBtn, 2));
            }
        }));
    }

    /*
     * Opens the live Fishing Tournament Leaderboard or schedule countdown.
     */
    public void openLeaderboard(@NotNull Player player, @Nullable Runnable onBack) {
        boolean id = isIndonesian(player);
        String title = lm("dialog.fish_btn_top", player);
        StringBuilder sb = new StringBuilder();
        if (manager.isTournamentActive()) {
            sb.append("<#00E676>").append(id ? "Turnamen Aktif" : "Active Tournament")
                    .append("</#00E676> <gray>(").append(manager.getActiveMode().getLabel(id))
                    .append(" - <#FFD166>").append(FishingManager.formatCountdown(manager.getRemainingTournamentSeconds()))
                    .append("</#FFD166>)</gray>\n\n");
            List<FishingManager.TournamentScore> top = manager.getTopScores(10);
            if (top.isEmpty()) {
                sb.append("<gray>").append(id ? "Belum ada tangkapan di Spawn." : "No catches recorded in Spawn yet.").append("</gray>");
            } else {
                for (int i = 0; i < top.size(); i++) {
                    FishingManager.TournamentScore sc = top.get(i);
                    sb.append("<#FFD166>#").append(i + 1).append(" </#FFD166><white>")
                            .append(TextUtil.escape(sc.getName())).append("</white> <dark_gray>-</dark_gray> <#00E676>")
                            .append(FishData.formatWeight(sc.getScore(manager.getActiveMode()))).append("</#00E676>\n");
                }
            }
        } else {
            sb.append("<#FF5555>").append(id ? "Turnamen Mancing Tidak Aktif" : "Fishing Tournament Inactive").append("</#FF5555>\n\n");
            FishingManager.NextScheduleInfo next = manager.getNextSchedule();
            if (next != null) {
                sb.append("<gray>").append(id ? "Aktif dalam: " : "Starts in: ").append("<#FFD166>")
                        .append(FishingManager.formatCountdown(next.secondsUntil())).append("</#FFD166></gray>\n")
                        .append("<gray>").append(id ? "Mode Berikutnya: " : "Next Mode: ").append("<white>")
                        .append(next.schedule().mode().getLabel(id)).append("</white></gray>\n\n");
            }
            sb.append("<gold>").append(id ? "Jadwal Harian:" : "Daily Schedule:").append("</gold>\n");
            for (FishingManager.TournamentSchedule sc : manager.getSchedules()) {
                sb.append("<gray>- <white>").append(sc.timeHHmm()).append("</white> ")
                        .append(sc.mode().getLabel(id)).append(" (").append(sc.durationMinutes()).append("m)</gray>\n");
            }
        }

        if (BedrockFormHook.isBedrockPlayer(player)) {
            SimpleForm form = SimpleForm.builder()
                    .title(BedrockColorUtil.sanitizeTitleText(title))
                    .content(BedrockColorUtil.sanitizeBodyText(sb.toString()))
                    .button(BedrockColorUtil.sanitizeButtonText(lm(onBack != null ? "dialog.back" : "dialog.close", player)))
                    .closedOrInvalidResultHandler(() -> {
                        if (onBack != null) {
                            onBack.run();
                        } else {
                            BedrockFormHook.forceCloseScreen(player);
                        }
                    })
                    .validResultHandler(res -> {
                        if (onBack != null) {
                            onBack.run();
                        } else {
                            BedrockFormHook.forceCloseScreen(player);
                        }
                    })
                    .build();
            BedrockFormHook.sendForm(player, form);
            return;
        }

        ActionButton exitBtn = onBack != null
                ? DialogButtons.backButton(plugin, player, 160, onBack)
                : DialogButtons.closeButton(plugin, player, 160);
        DialogBase base = DialogBase.builder(Component.text(title, NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(TextUtil.parse(sb.toString()))))
                .build();
        player.showDialog(Dialog.create(b -> b.empty().base(base).type(DialogType.notice(exitBtn))));
    }

    /*
     * Opens the Fish Rarities overview displaying weight ranges and sell multipliers per tier.
     */
    private void openRarities(@NotNull Player player) {
        CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
        String title = lm("dialog.fish_btn_rarities", player);
        StringBuilder sb = new StringBuilder();
        for (FishRarity r : FishRarity.values()) {
            FishingManager.RarityConfig rc = manager.getRarityConfigs().get(r);
            if (rc == null) {
                continue;
            }
            sb.append(r.getColorTag()).append("<bold>").append(r.getDisplayName()).append("</bold>").append(r.getColorCloseTag())
                    .append(" <gray>(").append(String.format(Locale.US, "%.1f", rc.minKg())).append("-")
                    .append(String.format(Locale.US, "%.1f", rc.maxKg())).append(" kg | <#00E676>")
                    .append(primary.format(rc.pricePerKg())).append("/kg</#00E676>)</gray>\n");
        }

        if (BedrockFormHook.isBedrockPlayer(player)) {
            SimpleForm form = SimpleForm.builder()
                    .title(BedrockColorUtil.sanitizeTitleText(title))
                    .content(BedrockColorUtil.sanitizeBodyText(sb.toString()))
                    .button(BedrockColorUtil.sanitizeButtonText(lm("dialog.back", player)))
                    .closedOrInvalidResultHandler(() -> openMain(player))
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
        player.showDialog(Dialog.create(b -> b.empty().base(base)
                .type(DialogType.notice(DialogButtons.backButton(plugin, player, 160, () -> openMain(player))))));
    }

    private static @NotNull List<SlottedFish> collectPlayerFish(@NotNull Player player) {
        List<SlottedFish> out = new ArrayList<>();
        ItemStack[] contents = player.getInventory().getStorageContents();
        if (contents == null) {
            return out;
        }
        for (int i = 0; i < contents.length; i++) {
            ItemStack item = contents[i];
            FishData.CaughtFish fish = FishData.readFish(item);
            if (fish != null && item != null) {
                out.add(new SlottedFish(i, item, fish));
            }
        }
        return out;
    }

    private @NotNull String lm(@NotNull String key, @NotNull Player player) {
        return plugin.getLanguageManager().getRaw(key, player);
    }

    private boolean isIndonesian(@NotNull Player player) {
        return plugin.getLanguageManager().getEffectiveLanguage(player).code().toLowerCase(Locale.ROOT).startsWith("id");
    }
}
