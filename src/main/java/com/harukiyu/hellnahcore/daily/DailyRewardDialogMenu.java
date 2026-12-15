package com.harukiyu.hellnahcore.daily;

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
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.cumulus.util.FormImage;
import org.jetbrains.annotations.NotNull;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/*
 * Dual-platform Monthly Daily Reward Attendance UI (Lost Saga inspired):
 * 5-column Paper Native Dialog calendar (Row 1 = 5/10/15/20/25 Streak Milestones,
 * Rows 2+ = Day 1..28/29/30/31) for Java and Cumulus 7+1 SimpleForm for Bedrock.
 */
public final class DailyRewardDialogMenu {

    private static final int BUTTON_WIDTH = 76;

    private final HellnahCore plugin;
    private final DailyRewardManager manager;

    /*
     * Constructs the Monthly Daily Reward dialog presenter bound to HellnahCore.
     */
    public DailyRewardDialogMenu(@NotNull HellnahCore plugin, @NotNull DailyRewardManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    /*
     * Opens the Monthly Daily Reward calendar for Java or Bedrock players.
     */
    public void openMain(@NotNull Player player) {
        if (BedrockFormHook.isBedrockPlayer(player)) {
            openBedrockMain(player);
        } else {
            openJavaMain(player);
        }
    }

    /*
     * Opens the 5-column Java Native Dialog monthly attendance calendar
     * with a single Streak Milestone button that opens a dedicated milestone sub-dialog.
     */
    private void openJavaMain(@NotNull Player player) {
        LocalDate today = manager.getToday();
        int totalDays = manager.getDaysInCurrentMonth();
        PlayerDailyData data = manager.getPlayerData(player.getUniqueId());
        int streak = manager.getEffectiveStreak(player.getUniqueId());
        Locale locale = isIndonesian(player) ? Locale.forLanguageTag("id-ID") : Locale.ENGLISH;
        String monthLabel = today.format(DateTimeFormatter.ofPattern("MMMM yyyy", locale));

        String titleText = lm("dialog.daily_title", player).replace("<month>", monthLabel);

        Component bodyComp = TextUtil.parse(lm("dialog.daily_body", player),
                Placeholder.unparsed("claimed", String.valueOf(data.getClaimedDays().size())),
                Placeholder.unparsed("total", String.valueOf(totalDays)),
                Placeholder.unparsed("streak", String.valueOf(streak)));

        List<ActionButton> buttons = new ArrayList<>(totalDays + 1);

        for (int day = 1; day <= totalDays; day++) {
            int targetDay = day;
            DailyRewardManager.DayState state = manager.getDayState(player.getUniqueId(), targetDay);
            String labelRaw = switch (state) {
                case CLAIMED -> "<white>Day " + targetDay + "</white> <#00E676>✔</#00E676>";
                case TODAY -> "<#55FF55>Day " + targetDay + "</#55FF55>";
                case MISSED -> "<gray><strikethrough>Day " + targetDay + "</strikethrough></gray>";
                case UPCOMING -> "<gray>Day " + targetDay + "</gray>";
            };
            Component tooltip = buildDayTooltip(player, today, targetDay, state, locale);
            buttons.add(ActionButton.builder(TextUtil.parse(labelRaw))
                    .width(BUTTON_WIDTH)
                    .tooltip(tooltip)
                    .action(DialogAction.customClick((v, a) -> {
                        if (a instanceof Player p) {
                            manager.claimDay(p, targetDay);
                            openJavaMain(p);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }

        Component msBtnLabel = SpriteResolver.createButtonLabel(player, Material.NETHER_STAR,
                Component.text(lm("dialog.daily_btn_milestones", player), NamedTextColor.WHITE));
        Component msBtnTip = TextUtil.parse(lm("dialog.daily_btn_milestones_tip", player),
                Placeholder.unparsed("streak", String.valueOf(streak)));
        buttons.add(ActionButton.builder(msBtnLabel)
                .width(130)
                .tooltip(msBtnTip)
                .action(DialogAction.customClick((v, a) -> {
                    if (a instanceof Player p) {
                        openJavaMilestones(p);
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());

        DialogBase base = DialogBase.builder(Component.text(titleText, NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(bodyComp)))
                .build();
        Dialog dialog = Dialog.create(b -> b.empty().base(base)
                .type(DialogType.multiAction(buttons, DialogButtons.closeButton(plugin, player, 180), 5)));
        player.showDialog(dialog);
    }

    /*
     * Opens the dedicated Java Native Dialog sub-menu for 5/10/15/20/25 consecutive streak milestones.
     */
    private void openJavaMilestones(@NotNull Player player) {
        int streak = manager.getEffectiveStreak(player.getUniqueId());
        String titleText = lm("dialog.daily_btn_milestones", player);
        Component bodyComp = TextUtil.parse(lm("dialog.daily_milestone_body", player),
                Placeholder.unparsed("streak", String.valueOf(streak)));

        List<ActionButton> buttons = new ArrayList<>(DailyRewardManager.MILESTONE_DAYS.size() + 1);
        String unit = lm("dialog.daily_milestone_unit", player);

        for (int milestone : DailyRewardManager.MILESTONE_DAYS) {
            DailyRewardManager.MilestoneState state = manager.getMilestoneState(player.getUniqueId(), milestone);
            DailyRewardDefinition def = manager.getMilestoneReward(milestone);
            String textRaw = switch (state) {
                case CLAIMED -> "<white>" + milestone + " " + unit + "</white> <#00E676>✔</#00E676>";
                case READY -> "<#55FF55>" + milestone + " " + unit + "</#55FF55>";
                case LOCKED -> "<gray>" + milestone + " " + unit + "</gray>";
            };
            Component label = SpriteResolver.createButtonLabel(player, def.icon(), TextUtil.parse(textRaw));
            Component tooltip = buildMilestoneTooltip(player, milestone, streak, state);
            buttons.add(ActionButton.builder(label)
                    .width(160)
                    .tooltip(tooltip)
                    .action(DialogAction.customClick((v, a) -> {
                        if (a instanceof Player p) {
                            manager.claimMilestone(p, milestone);
                            openJavaMilestones(p);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }

        buttons.add(DialogButtons.backButton(plugin, player, 160, () -> openJavaMain(player)));

        DialogBase base = DialogBase.builder(Component.text(titleText, NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(bodyComp)))
                .build();
        Dialog dialog = Dialog.create(b -> b.empty().base(base)
                .type(DialogType.multiAction(buttons, DialogButtons.closeButton(plugin, player, 160), 2)));
        player.showDialog(dialog);
    }

    /*
     * Opens the Bedrock 7+1 compliant SimpleForm Monthly Daily Reward menu.
     */
    private void openBedrockMain(@NotNull Player player) {
        LocalDate today = manager.getToday();
        int totalDays = manager.getDaysInCurrentMonth();
        int todayDom = today.getDayOfMonth();
        PlayerDailyData data = manager.getPlayerData(player.getUniqueId());
        int streak = manager.getEffectiveStreak(player.getUniqueId());
        Locale locale = isIndonesian(player) ? Locale.forLanguageTag("id-ID") : Locale.ENGLISH;
        String monthLabel = today.format(DateTimeFormatter.ofPattern("MMMM yyyy", locale));

        String title = BedrockColorUtil.sanitizeTitleText(
                lm("dialog.daily_title", player).replace("<month>", monthLabel));
        DailyRewardDefinition todayReward = manager.getDayReward(todayDom);

        String contentRaw = lm("dialog.daily_body", player)
                .replace("<claimed>", String.valueOf(data.getClaimedDays().size()))
                .replace("<total>", String.valueOf(totalDays))
                .replace("<streak>", String.valueOf(streak));

        SimpleForm.Builder fb = SimpleForm.builder()
                .title(title)
                .content(BedrockColorUtil.sanitizeBodyText(contentRaw));

        boolean claimedToday = manager.hasClaimedToday(player.getUniqueId());
        String todayBtnLabel = claimedToday
                ? lm("dialog.daily_btn_today_done", player).replace("<day>", String.valueOf(todayDom))
                : lm("dialog.daily_btn_claim_today", player).replace("<day>", String.valueOf(todayDom));
        fb.button(BedrockColorUtil.sanitizeButtonText(todayBtnLabel),
                FormImage.Type.URL, BedrockColorUtil.materialTexture(todayReward.icon()));

        fb.button(BedrockColorUtil.sanitizeButtonText(lm("dialog.daily_btn_milestones", player)),
                FormImage.Type.URL, BedrockColorUtil.itemTexture("nether_star"));

        for (int day = 1; day <= totalDays; day++) {
            DailyRewardManager.DayState state = manager.getDayState(player.getUniqueId(), day);
            String suffix = switch (state) {
                case CLAIMED -> " (" + lm("dialog.daily_status_claimed", player) + ")";
                case TODAY -> " (" + lm("dialog.daily_status_today", player) + ")";
                case MISSED -> " (" + lm("dialog.daily_status_missed", player) + ")";
                case UPCOMING -> "";
            };
            DailyRewardDefinition def = manager.getDayReward(day);
            fb.button(BedrockColorUtil.sanitizeButtonText("Day " + day + suffix),
                    FormImage.Type.URL, BedrockColorUtil.materialTexture(def.icon()));
        }

        fb.button(BedrockColorUtil.sanitizeButtonText(lm("dialog.close", player)));
        fb.closedOrInvalidResultHandler(() -> BedrockFormHook.forceCloseScreen(player));
        fb.validResultHandler(res -> {
            int idx = res.clickedButtonId();
            if (idx == 0) {
                manager.claimDay(player, todayDom);
                openBedrockMain(player);
            } else if (idx == 1) {
                openBedrockMilestones(player);
            } else if (idx >= 2 && idx < 2 + totalDays) {
                int chosenDay = idx - 1;
                manager.claimDay(player, chosenDay);
                openBedrockMain(player);
            } else {
                BedrockFormHook.forceCloseScreen(player);
            }
        });
        BedrockFormHook.sendForm(player, fb.build());
    }

    /*
     * Opens the Bedrock 7+1 SimpleForm sub-menu for 5/10/15/20/25 consecutive streak milestones.
     */
    private void openBedrockMilestones(@NotNull Player player) {
        int streak = manager.getEffectiveStreak(player.getUniqueId());
        String title = BedrockColorUtil.sanitizeTitleText(lm("dialog.daily_btn_milestones", player));
        String body = BedrockColorUtil.sanitizeBodyText(
                lm("dialog.daily_milestone_body", player).replace("<streak>", String.valueOf(streak)));

        SimpleForm.Builder fb = SimpleForm.builder()
                .title(title)
                .content(body);
        for (int milestone : DailyRewardManager.MILESTONE_DAYS) {
            DailyRewardManager.MilestoneState state = manager.getMilestoneState(player.getUniqueId(), milestone);
            String st = switch (state) {
                case CLAIMED -> lm("dialog.daily_status_claimed", player);
                case READY -> lm("dialog.daily_status_ready", player);
                case LOCKED -> lm("dialog.daily_status_locked", player);
            };
            DailyRewardDefinition def = manager.getMilestoneReward(milestone);
            String label = milestone + " " + lm("dialog.daily_milestone_unit", player) + " (" + st + ")";
            fb.button(BedrockColorUtil.sanitizeButtonText(label),
                    FormImage.Type.URL, BedrockColorUtil.materialTexture(def.icon()));
        }
        fb.button(BedrockColorUtil.sanitizeButtonText(lm("dialog.back", player)));
        fb.closedOrInvalidResultHandler(() -> BedrockFormHook.forceCloseScreen(player));
        fb.validResultHandler(res -> {
            int idx = res.clickedButtonId();
            if (idx >= 0 && idx < DailyRewardManager.MILESTONE_DAYS.size()) {
                int milestone = DailyRewardManager.MILESTONE_DAYS.get(idx);
                manager.claimMilestone(player, milestone);
                openBedrockMilestones(player);
            } else {
                openBedrockMain(player);
            }
        });
        BedrockFormHook.sendForm(player, fb.build());
    }

    /*
     * Builds a rich localized Java hover tooltip for a monthly calendar day button.
     */
    private @NotNull Component buildDayTooltip(@NotNull Player player,
                                               @NotNull LocalDate today,
                                               int day,
                                               @NotNull DailyRewardManager.DayState state,
                                               @NotNull Locale locale) {
        LocalDate date = today.withDayOfMonth(day);
        String dateText = date.format(DateTimeFormatter.ofPattern("EEE, d MMM", locale));
        String statusColored = switch (state) {
            case CLAIMED -> "<#00E676>" + TextUtil.escape(lm("dialog.daily_status_claimed", player)) + "</#00E676>";
            case TODAY -> "<#55FF55>" + TextUtil.escape(lm("dialog.daily_status_today", player)) + "</#55FF55>";
            case MISSED -> "<#ff2a2a>" + TextUtil.escape(lm("dialog.daily_status_missed", player)) + "</#ff2a2a>";
            case UPCOMING -> "<gray>" + TextUtil.escape(lm("dialog.daily_status_upcoming", player)) + "</gray>";
        };
        String rewardLines = manager.formatSummaryLines(player, manager.getDayReward(day));
        String hintLine = state == DailyRewardManager.DayState.TODAY
                ? "\n\n<#55FF55>" + TextUtil.escape(lm("dialog.daily_click_claim", player)) + "</#55FF55>"
                : "";
        return TextUtil.parse(lm("dialog.daily_day_tooltip", player),
                Placeholder.unparsed("day", String.valueOf(day)),
                Placeholder.unparsed("date", dateText),
                Placeholder.parsed("status", statusColored),
                Placeholder.parsed("rewards", rewardLines),
                Placeholder.parsed("hint", hintLine));
    }

    /*
     * Builds a rich localized Java hover tooltip for a consecutive login streak milestone button.
     */
    private @NotNull Component buildMilestoneTooltip(@NotNull Player player,
                                                     int milestone,
                                                     int currentStreak,
                                                     @NotNull DailyRewardManager.MilestoneState state) {
        String statusColored = switch (state) {
            case CLAIMED -> "<#00E676>" + TextUtil.escape(lm("dialog.daily_status_claimed", player)) + "</#00E676>";
            case READY -> "<#55FF55>" + TextUtil.escape(lm("dialog.daily_status_ready", player)) + "</#55FF55>";
            case LOCKED -> "<gray>" + TextUtil.escape(lm("dialog.daily_status_locked", player)) + "</gray>";
        };
        String rewardLines = manager.formatSummaryLines(player, manager.getMilestoneReward(milestone));
        String hintLine = state == DailyRewardManager.MilestoneState.READY
                ? "\n\n<#55FF55>" + TextUtil.escape(lm("dialog.daily_click_claim_milestone", player)) + "</#55FF55>"
                : "";
        return TextUtil.parse(lm("dialog.daily_milestone_tooltip", player),
                Placeholder.unparsed("days", String.valueOf(milestone)),
                Placeholder.unparsed("progress", Math.min(currentStreak, milestone) + "/" + milestone),
                Placeholder.parsed("status", statusColored),
                Placeholder.parsed("rewards", rewardLines),
                Placeholder.parsed("hint", hintLine));
    }

    /*
     * Checks whether the player's effective language is Indonesian.
     */
    private boolean isIndonesian(@NotNull Player player) {
        return plugin.getLanguageManager().getEffectiveLanguage(player).code().toLowerCase(Locale.ROOT).startsWith("id");
    }

    /*
     * Shorthand helper to retrieve a localized dialog string.
     */
    private @NotNull String lm(@NotNull String key, @NotNull Player player) {
        return plugin.getLanguageManager().getRaw(key, player);
    }
}
