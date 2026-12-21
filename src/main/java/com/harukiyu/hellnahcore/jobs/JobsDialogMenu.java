package com.harukiyu.hellnahcore.jobs;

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
import org.geysermc.cumulus.form.SimpleForm;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/*
 * Dual-platform Paper Native Dialog & Bedrock Cumulus UI for /jobs.
 * Supports browsing all 60 professions by category, viewing active & frozen jobs,
 * Prestige, Daily Contracts, Leaderboard, and BossBar toggling.
 */
public final class JobsDialogMenu {

    private static final DecimalFormat NUM_FMT = new DecimalFormat("#,##0");
    private static final int MAIN_BTN_WIDTH = 160;
    private static final int ITEM_BTN_WIDTH = 155;

    private final HellnahCore plugin;
    private final JobsManager manager;

    /*
     * Constructs the /jobs dialog menu controller.
     */
    public JobsDialogMenu(@NotNull HellnahCore plugin, @NotNull JobsManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    /*
     * Opens the main /jobs hub dialog.
     */
    public void openMain(@NotNull Player player, @Nullable JobsManager.ActionResult feedback) {
        boolean indo = manager.isIndonesian(player);
        PlayerJobsProfile profile = manager.getProfile(player.getUniqueId());
        manager.ensureDailyContracts(profile);
        int maxSlots = manager.getMaxJobsForPlayer(player);
        List<PlayerJobProgress> active = profile.getActiveJobs();

        StringBuilder body = new StringBuilder();
        appendFeedback(body, feedback);
        body.append("<#FFD166>").append(indo ? "Slot Job Aktif: " : "Active Job Slots: ")
                .append("<white>").append(active.size()).append("/").append(maxSlots).append("</white></#FFD166>\n");

        if (active.isEmpty()) {
            body.append("<gray>").append(indo
                    ? "Belum ada profesi aktif. Pilih dari 60 profesi!"
                    : "No active profession yet. Pick from 60 professions!").append("</gray>");
        } else {
            for (PlayerJobProgress jp : active) {
                JobDefinition def = manager.getJob(jp.getJobId());
                if (def != null) {
                    body.append(def.getDisplayName()).append(" <white>Lv.").append(jp.getLevel()).append("</white>");
                    if (jp.getPrestige() > 0) {
                        body.append(" <#FFD166>P").append(jp.getPrestige()).append("</#FFD166>");
                    }
                    body.append("\n");
                }
            }
            if (body.charAt(body.length() - 1) == '\n') {
                body.setLength(body.length() - 1);
            }
        }

        double maxDaily = manager.getMaxMoneyPerDay();
        if (maxDaily > 0.0) {
            CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
            double earnedToday = manager.getPlayerEarnedToday(player.getUniqueId());
            body.append("\n<gray>").append(indo ? "Batas Gaji Harian: " : "Daily Grinding Cap: ")
                    .append("<#55FF55>").append(primary.format(earnedToday)).append("</#55FF55>")
                    .append(" / <white>").append(primary.format(maxDaily)).append("</white></gray>");
        }

        double boost = manager.getActiveGlobalBoostMultiplier();
        if (boost > 1.0) {
            body.append("\n\n<#55FF55>Job Boost: ").append(String.format(Locale.US, "%.2gx", boost))
                    .append(" (").append(TextUtil.formatDuration(manager.getActiveGlobalBoostRemainingSeconds()))
                    .append(")</#55FF55>");
        }

        if (BedrockFormHook.isBedrockPlayer(player)) {
            SimpleForm.Builder fb = SimpleForm.builder()
                    .title(BedrockColorUtil.sanitizeTitleText("Jobs"))
                    .content(BedrockColorUtil.sanitizeBodyText(body.toString()))
                    .button(BedrockColorUtil.sanitizeButtonText(indo ? "Job Saya" : "My Jobs"))
                    .button(BedrockColorUtil.sanitizeButtonText(indo ? "Jelajahi Profesi (60)" : "Browse Professions (60)"))
                    .button(BedrockColorUtil.sanitizeButtonText(indo ? "Kontrak Harian" : "Daily Contracts"))
                    .button(BedrockColorUtil.sanitizeButtonText("Leaderboard"))
                    .button(BedrockColorUtil.sanitizeButtonText("BossBar: " + (profile.isBossBarEnabled() ? "ON" : "OFF")))
                    .button(BedrockColorUtil.sanitizeButtonText(indo ? "Tutup" : "Close"));
            fb.closedOrInvalidResultHandler(() -> BedrockFormHook.forceCloseScreen(player));
            fb.validResultHandler(res -> {
                switch (res.clickedButtonId()) {
                    case 0 -> openMyJobs(player, null);
                    case 1 -> openCategories(player);
                    case 2 -> openContracts(player);
                    case 3 -> openLeaderboard(player);
                    case 4 -> {
                        profile.setBossBarEnabled(!profile.isBossBarEnabled());
                        openMain(player, null);
                    }
                    default -> BedrockFormHook.forceCloseScreen(player);
                }
            });
            BedrockFormHook.sendForm(player, fb.build());
            return;
        }

        List<ActionButton> buttons = new ArrayList<>();
        buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.NETHERITE_PICKAXE,
                        TextUtil.parse("<white>" + (indo ? "Job Saya" : "My Jobs") + "</white>")))
                .width(MAIN_BTN_WIDTH)
                .tooltip(TextUtil.parse("<gray>" + (indo
                        ? "Lihat job aktif & job tersimpan (dibekukan)"
                        : "View active jobs & saved frozen jobs") + "</gray>"))
                .action(DialogAction.customClick((v, a) -> {
                    if (a instanceof Player p) {
                        openMyJobs(p, null);
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());

        buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.BOOK,
                        TextUtil.parse("<white>" + (indo ? "Jelajahi Profesi" : "Browse Professions") + "</white>")))
                .width(MAIN_BTN_WIDTH)
                .tooltip(TextUtil.parse("<gray>" + (indo
                        ? "Pilih dari 60 profesi dalam 6 kategori"
                        : "Browse all 60 professions across 6 categories") + "</gray>"))
                .action(DialogAction.customClick((v, a) -> {
                    if (a instanceof Player p) {
                        openCategories(p);
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());

        buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.PAPER,
                        TextUtil.parse("<#FFD166>" + (indo ? "Kontrak Harian" : "Daily Contracts") + "</#FFD166>")))
                .width(MAIN_BTN_WIDTH)
                .tooltip(TextUtil.parse("<gray>" + (indo
                        ? "Selesaikan kontrak harian untuk bonus uang & XP"
                        : "Complete daily contracts for bonus money & XP") + "</gray>"))
                .action(DialogAction.customClick((v, a) -> {
                    if (a instanceof Player p) {
                        openContracts(p);
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());

        buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.GOLD_INGOT,
                        TextUtil.parse("<#FFB703>Leaderboard</#FFB703>")))
                .width(MAIN_BTN_WIDTH)
                .tooltip(TextUtil.parse("<gray>" + (indo
                        ? "Peringkat pekerja terbaik di server"
                        : "Top ranked workers on the server") + "</gray>"))
                .action(DialogAction.customClick((v, a) -> {
                    if (a instanceof Player p) {
                        openLeaderboard(p);
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());

        String barState = profile.isBossBarEnabled() ? "<#55FF55>ON</#55FF55>" : "<#FF5555>OFF</#FF5555>";
        buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.COMPASS,
                        TextUtil.parse("<white>BossBar: " + barState + "</white>")))
                .width(MAIN_BTN_WIDTH)
                .action(DialogAction.customClick((v, a) -> {
                    if (a instanceof Player p) {
                        profile.setBossBarEnabled(!profile.isBossBarEnabled());
                        openMain(p, null);
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());

        ActionButton close = DialogButtons.closeButton(plugin, player, 160);
        DialogBase base = DialogBase.builder(Component.text("Jobs", NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(TextUtil.parse(body.toString()))))
                .build();
        player.showDialog(Dialog.create(b -> b.empty().base(base).type(DialogType.multiAction(buttons, close, 2))));
    }

    /*
     * Opens the player's active and frozen (saved) jobs list.
     */
    public void openMyJobs(@NotNull Player player, @Nullable JobsManager.ActionResult feedback) {
        boolean indo = manager.isIndonesian(player);
        PlayerJobsProfile profile = manager.getProfile(player.getUniqueId());
        List<PlayerJobProgress> active = profile.getActiveJobs();
        List<PlayerJobProgress> frozen = profile.getFrozenJobs();

        StringBuilder body = new StringBuilder();
        appendFeedback(body, feedback);
        body.append("<#55FF55>").append(indo ? "Aktif: " : "Active: ").append(active.size())
                .append("/").append(manager.getMaxJobsForPlayer(player)).append("</#55FF55>")
                .append(" <dark_gray>|</dark_gray> ")
                .append("<gray>").append(indo ? "Tersimpan: " : "Saved (Frozen): ").append(frozen.size()).append("</gray>");

        List<PlayerJobProgress> combined = new ArrayList<>();
        combined.addAll(active);
        combined.addAll(frozen);

        if (combined.isEmpty()) {
            body.append("\n\n<gray>").append(indo
                    ? "Kamu belum pernah bergabung ke job apapun."
                    : "You haven't joined any jobs yet.").append("</gray>");
        }

        if (BedrockFormHook.isBedrockPlayer(player)) {
            SimpleForm.Builder fb = SimpleForm.builder()
                    .title(BedrockColorUtil.sanitizeTitleText(indo ? "Job Saya" : "My Jobs"))
                    .content(BedrockColorUtil.sanitizeBodyText(body.toString()));
            for (PlayerJobProgress jp : combined) {
                JobDefinition def = manager.getJob(jp.getJobId());
                if (def != null) {
                    String tag = jp.isActive() ? "[Active] " : "[Saved] ";
                    fb.button(BedrockColorUtil.sanitizeButtonText(tag + def.getPlainName() + " Lv." + jp.getLevel()));
                }
            }
            fb.button(BedrockColorUtil.sanitizeButtonText(indo ? "Kembali" : "Back"));
            fb.closedOrInvalidResultHandler(() -> openMain(player, null));
            fb.validResultHandler(res -> {
                int idx = res.clickedButtonId();
                if (idx >= 0 && idx < combined.size()) {
                    JobDefinition def = manager.getJob(combined.get(idx).getJobId());
                    if (def != null) {
                        openJobDetail(player, def, null, 0, null);
                        return;
                    }
                }
                openMain(player, null);
            });
            BedrockFormHook.sendForm(player, fb.build());
            return;
        }

        List<ActionButton> buttons = new ArrayList<>();
        for (PlayerJobProgress jp : combined) {
            JobDefinition def = manager.getJob(jp.getJobId());
            if (def == null) {
                continue;
            }
            String label = jp.isActive()
                    ? "<#55FF55>" + def.getPlainName() + "</#55FF55> <gray>Lv." + jp.getLevel() + "</gray>"
                    : "<gray>" + def.getPlainName() + " (Lv." + jp.getLevel() + ")</gray>";
            String tip = def.getDisplayName()
                    + "\n<gray>" + (indo ? "Status: " : "Status: ")
                    + (jp.isActive() ? "<#55FF55>Active</#55FF55>" : "<#FFD166>Frozen / Saved</#FFD166>") + "</gray>"
                    + "\n<gray>Level: <white>" + jp.getLevel() + "/" + def.getMaxLevel() + "</white>"
                    + (jp.getPrestige() > 0 ? " <#FFD166>P" + jp.getPrestige() + "</#FFD166>" : "") + "</gray>";
            buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, def.getIcon(), TextUtil.parse(label)))
                    .width(ITEM_BTN_WIDTH)
                    .tooltip(TextUtil.parse(tip))
                    .action(DialogAction.customClick((v, a) -> {
                        if (a instanceof Player p) {
                            openJobDetail(p, def, null, 0, null);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }

        ActionButton back = DialogButtons.backButton(plugin, player, 160, () -> openMain(player, null));
        DialogBase base = DialogBase.builder(Component.text(indo ? "Job Saya" : "My Jobs", NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(TextUtil.parse(body.toString()))))
                .build();
        if (buttons.isEmpty()) {
            player.showDialog(Dialog.create(b -> b.empty().base(base).type(DialogType.notice(back))));
        } else {
            player.showDialog(Dialog.create(b -> b.empty().base(base).type(DialogType.multiAction(buttons, back, 2))));
        }
    }

    /*
     * Opens the 6-category profession directory.
     */
    public void openCategories(@NotNull Player player) {
        boolean indo = manager.isIndonesian(player);
        String body = "<gray>" + (indo
                ? "Pilih kategori profesi untuk melihat daftar job."
                : "Select a profession category to browse jobs.") + "</gray>";
        JobCategory[] cats = JobCategory.values();

        if (BedrockFormHook.isBedrockPlayer(player)) {
            SimpleForm.Builder fb = SimpleForm.builder()
                    .title(BedrockColorUtil.sanitizeTitleText(indo ? "Kategori Profesi" : "Job Categories"))
                    .content(BedrockColorUtil.sanitizeBodyText(body));
            for (JobCategory c : cats) {
                int count = manager.getJobsByCategory(c).size();
                fb.button(BedrockColorUtil.sanitizeButtonText(c.getDisplayName(indo) + " (" + count + ")"));
            }
            fb.button(BedrockColorUtil.sanitizeButtonText(indo ? "Kembali" : "Back"));
            fb.closedOrInvalidResultHandler(() -> openMain(player, null));
            fb.validResultHandler(res -> {
                int idx = res.clickedButtonId();
                if (idx >= 0 && idx < cats.length) {
                    openCategoryJobs(player, cats[idx], 0, null);
                } else {
                    openMain(player, null);
                }
            });
            BedrockFormHook.sendForm(player, fb.build());
            return;
        }

        List<ActionButton> buttons = new ArrayList<>();
        for (JobCategory c : cats) {
            int count = manager.getJobsByCategory(c).size();
            String label = c.getColorTag() + c.getDisplayName(indo) + c.getColorCloseTag() + " <gray>(" + count + ")</gray>";
            buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, c.getIcon(), TextUtil.parse(label)))
                    .width(MAIN_BTN_WIDTH)
                    .action(DialogAction.customClick((v, a) -> {
                        if (a instanceof Player p) {
                            openCategoryJobs(p, c, 0, null);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }

        ActionButton back = DialogButtons.backButton(plugin, player, 160, () -> openMain(player, null));
        DialogBase base = DialogBase.builder(Component.text(indo ? "Kategori Profesi" : "Job Categories", NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(TextUtil.parse(body))))
                .build();
        player.showDialog(Dialog.create(b -> b.empty().base(base).type(DialogType.multiAction(buttons, back, 2))));
    }

    /*
     * Opens a paginated profession list inside a category.
     */
    public void openCategoryJobs(@NotNull Player player,
                                 @NotNull JobCategory category,
                                 int page,
                                 @Nullable JobsManager.ActionResult feedback) {
        boolean indo = manager.isIndonesian(player);
        PlayerJobsProfile profile = manager.getProfile(player.getUniqueId());
        List<JobDefinition> jobs = manager.getJobsByCategory(category);
        int perPage = BedrockFormHook.isBedrockPlayer(player) ? 8 : 10;
        int totalPages = Math.max(1, (jobs.size() + perPage - 1) / perPage);
        int safePage = Math.max(0, Math.min(totalPages - 1, page));
        int from = safePage * perPage;
        int to = Math.min(jobs.size(), from + perPage);
        List<JobDefinition> slice = jobs.subList(from, to);

        StringBuilder body = new StringBuilder();
        appendFeedback(body, feedback);
        body.append(category.getColorTag()).append(category.getDisplayName(indo)).append(category.getColorCloseTag());
        if (totalPages > 1) {
            body.append(" <gray>(").append(safePage + 1).append("/").append(totalPages).append(")</gray>");
        }

        if (BedrockFormHook.isBedrockPlayer(player)) {
            SimpleForm.Builder fb = SimpleForm.builder()
                    .title(BedrockColorUtil.sanitizeTitleText(category.getDisplayName(indo)))
                    .content(BedrockColorUtil.sanitizeBodyText(body.toString()));
            for (JobDefinition def : slice) {
                PlayerJobProgress jp = profile.getProgress(def.getId());
                String suffix = jp != null ? (jp.isActive() ? " [Active Lv." + jp.getLevel() + "]" : " [Saved Lv." + jp.getLevel() + "]") : "";
                fb.button(BedrockColorUtil.sanitizeButtonText(def.getPlainName() + suffix));
            }
            boolean hasPrev = safePage > 0;
            boolean hasNext = safePage + 1 < totalPages;
            if (hasPrev) {
                fb.button("< Prev");
            }
            if (hasNext) {
                fb.button("Next >");
            }
            fb.button(BedrockColorUtil.sanitizeButtonText(indo ? "Kembali" : "Back"));
            fb.closedOrInvalidResultHandler(() -> openCategories(player));
            fb.validResultHandler(res -> {
                int idx = res.clickedButtonId();
                if (idx >= 0 && idx < slice.size()) {
                    openJobDetail(player, slice.get(idx), category, safePage, null);
                    return;
                }
                int cursor = slice.size();
                if (hasPrev && idx == cursor++) {
                    openCategoryJobs(player, category, safePage - 1, null);
                    return;
                }
                if (hasNext && idx == cursor) {
                    openCategoryJobs(player, category, safePage + 1, null);
                    return;
                }
                openCategories(player);
            });
            BedrockFormHook.sendForm(player, fb.build());
            return;
        }

        List<ActionButton> buttons = new ArrayList<>();
        for (JobDefinition def : slice) {
            PlayerJobProgress jp = profile.getProgress(def.getId());
            String label;
            if (jp != null && jp.isActive()) {
                label = "<#55FF55>" + def.getPlainName() + "</#55FF55> <gray>Lv." + jp.getLevel() + "</gray>";
            } else if (jp != null) {
                label = def.getColorTag() + def.getPlainName() + def.getColorCloseTag() + " <gray>(Lv." + jp.getLevel() + ")</gray>";
            } else {
                label = def.getColorTag() + def.getPlainName() + def.getColorCloseTag();
            }
            StringBuilder tip = new StringBuilder();
            tip.append(def.getDisplayName());
            for (String d : def.getDescription()) {
                tip.append("\n").append(d);
            }
            if (jp != null) {
                tip.append("\n<gray>").append(jp.isActive() ? "Active" : "Saved").append(": Lv.").append(jp.getLevel()).append("</gray>");
            }
            buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, def.getIcon(), TextUtil.parse(label)))
                    .width(ITEM_BTN_WIDTH)
                    .tooltip(TextUtil.parse(tip.toString()))
                    .action(DialogAction.customClick((v, a) -> {
                        if (a instanceof Player p) {
                            openJobDetail(p, def, category, safePage, null);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }

        if (safePage > 0) {
            buttons.add(ActionButton.builder(TextUtil.parse("<white>< Prev</white>"))
                    .width(ITEM_BTN_WIDTH)
                    .action(DialogAction.customClick((v, a) -> {
                        if (a instanceof Player p) {
                            openCategoryJobs(p, category, safePage - 1, null);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }
        if (safePage + 1 < totalPages) {
            buttons.add(ActionButton.builder(TextUtil.parse("<white>Next ></white>"))
                    .width(ITEM_BTN_WIDTH)
                    .action(DialogAction.customClick((v, a) -> {
                        if (a instanceof Player p) {
                            openCategoryJobs(p, category, safePage + 1, null);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }

        ActionButton back = DialogButtons.backButton(plugin, player, 160, () -> openCategories(player));
        DialogBase base = DialogBase.builder(Component.text(category.getDisplayName(indo), NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(TextUtil.parse(body.toString()))))
                .build();
        player.showDialog(Dialog.create(b -> b.empty().base(base).type(DialogType.multiAction(buttons, back, 2))));
    }

    /*
     * Opens the detailed view for a single profession with Join/Resume, Leave (Freeze), and Prestige actions.
     */
    public void openJobDetail(@NotNull Player player,
                              @NotNull JobDefinition def,
                              @Nullable JobCategory backCategory,
                              int backPage,
                              @Nullable JobsManager.ActionResult feedback) {
        boolean indo = manager.isIndonesian(player);
        PlayerJobsProfile profile = manager.getProfile(player.getUniqueId());
        PlayerJobProgress jp = profile.getProgress(def.getId());
        CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();

        StringBuilder body = new StringBuilder();
        appendFeedback(body, feedback);
        body.append(def.getDisplayName()).append("\n");
        for (String line : def.getDescription()) {
            body.append(line).append("\n");
        }
        body.append("\n");

        if (jp != null) {
            String status = jp.isActive()
                    ? "<#55FF55>" + (indo ? "Aktif" : "Active") + "</#55FF55>"
                    : "<#FFD166>" + (indo ? "Dibekukan (Tersimpan)" : "Frozen (Saved)") + "</#FFD166>";
            double needed = def.getXpRequired(jp.getLevel());
            body.append("<gray>Status: ").append(status).append("</gray>\n");
            body.append("<gray>Level: <white>").append(jp.getLevel()).append("/").append(def.getMaxLevel())
                    .append("</white></gray> <dark_gray>|</dark_gray> <gray>Prestige: <#FFD166>")
                    .append(jp.getPrestige()).append("/").append(def.getMaxPrestige()).append("</#FFD166></gray>\n");
            body.append("<gray>XP: <white>").append(NUM_FMT.format(Math.floor(jp.getXp())))
                    .append(" / ").append(NUM_FMT.format(needed)).append("</white></gray>\n");
            if (jp.getPrestige() > 0) {
                int bonus = (int) (jp.getPrestige() * manager.getPrestigeIncomeBonusPct());
                body.append("<#55FF55>Prestige Bonus: +").append(bonus).append("% Income & XP</#55FF55>\n");
            }
        } else {
            body.append("<gray>").append(indo ? "Status: Belum diikuti (Mulai Lv.1)" : "Status: Not joined (Starts Lv.1)").append("</gray>\n");
        }

        body.append("\n<gray>").append(indo ? "Contoh Tugas:" : "Sample Tasks:").append("</gray>\n");
        int shown = 0;
        for (Map.Entry<String, Map<String, JobDefinition.ActionPayout>> catEntry : def.getActions().entrySet()) {
            for (Map.Entry<String, JobDefinition.ActionPayout> actEntry : catEntry.getValue().entrySet()) {
                if (shown >= 4) {
                    break;
                }
                JobDefinition.ActionPayout p = actEntry.getValue();
                body.append("<white>").append(formatKey(actEntry.getKey())).append("</white> <gray>(")
                        .append(catEntry.getKey()).append(")</gray> <#55FF55>")
                        .append(primary.format(p.money())).append("</#55FF55> <gray>+</gray> <#48CAE4>")
                        .append(String.format(Locale.US, "%.1f XP", p.xp())).append("</#48CAE4>\n");
                shown++;
            }
            if (shown >= 4) {
                break;
            }
        }
        if (!body.isEmpty() && body.charAt(body.length() - 1) == '\n') {
            body.setLength(body.length() - 1);
        }

        Runnable goBack = () -> {
            if (backCategory != null) {
                openCategoryJobs(player, backCategory, backPage, null);
            } else {
                openMyJobs(player, null);
            }
        };

        boolean isActive = jp != null && jp.isActive();
        boolean canPrestige = isActive && jp.getLevel() >= def.getPrestigeLevelRequirement() && jp.getPrestige() < def.getMaxPrestige();

        if (BedrockFormHook.isBedrockPlayer(player)) {
            SimpleForm.Builder fb = SimpleForm.builder()
                    .title(BedrockColorUtil.sanitizeTitleText(def.getPlainName()))
                    .content(BedrockColorUtil.sanitizeBodyText(body.toString()));
            if (isActive) {
                if (canPrestige) {
                    fb.button("Prestige +" + (int) manager.getPrestigeIncomeBonusPct() + "%");
                }
                fb.button(BedrockColorUtil.sanitizeButtonText(indo ? "Berhenti (Simpan Progress)" : "Leave (Freeze Progress)"));
            } else {
                String joinText = jp != null
                        ? (indo ? "Lanjutkan Lv." + jp.getLevel() : "Resume Lv." + jp.getLevel())
                        : (indo ? "Gabung Job" : "Join Job");
                fb.button(BedrockColorUtil.sanitizeButtonText(joinText));
            }
            fb.button(BedrockColorUtil.sanitizeButtonText(indo ? "Kembali" : "Back"));
            fb.closedOrInvalidResultHandler(goBack);
            fb.validResultHandler(res -> {
                int idx = res.clickedButtonId();
                if (isActive) {
                    if (canPrestige && idx == 0) {
                        openJobDetail(player, def, backCategory, backPage, manager.prestigeJob(player, def.getId()));
                        return;
                    }
                    int leaveIdx = canPrestige ? 1 : 0;
                    if (idx == leaveIdx) {
                        openJobDetail(player, def, backCategory, backPage, manager.leaveJob(player, def.getId()));
                        return;
                    }
                } else if (idx == 0) {
                    openJobDetail(player, def, backCategory, backPage, manager.joinJob(player, def.getId()));
                    return;
                }
                goBack.run();
            });
            BedrockFormHook.sendForm(player, fb.build());
            return;
        }

        List<ActionButton> buttons = new ArrayList<>();
        if (isActive) {
            if (canPrestige) {
                double pCost = manager.getPrestigeCost(jp.getPrestige() + 1);
                String costNote = pCost > 0.0 ? "\n<gray>" + (indo ? "Biaya: " : "Cost: ") + "<#FFD166>" + primary.format(pCost) + "</#FFD166></gray>" : "";
                buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.NETHER_STAR,
                                TextUtil.parse("<#FFD166>Prestige</#FFD166>")))
                        .width(MAIN_BTN_WIDTH)
                        .tooltip(TextUtil.parse("<gray>+" + (int) manager.getPrestigeIncomeBonusPct()
                                + "% Income & XP + Random Book</gray>" + costNote))
                        .action(DialogAction.customClick((v, a) -> {
                            if (a instanceof Player p) {
                                openJobDetail(p, def, backCategory, backPage, manager.prestigeJob(p, def.getId()));
                            }
                        }, DialogButtons.CALLBACK_OPTIONS))
                        .build());
            }
            buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.BARRIER,
                            TextUtil.parse("<#FF5555>" + (indo ? "Berhenti (Bekukan)" : "Leave (Freeze)") + "</#FF5555>")))
                    .width(MAIN_BTN_WIDTH)
                    .tooltip(TextUtil.parse("<gray>" + (indo
                            ? "Level & Prestige tetap tersimpan jika kembali nanti"
                            : "Level & Prestige remain saved if you return later") + "</gray>"))
                    .action(DialogAction.customClick((v, a) -> {
                        if (a instanceof Player p) {
                            openJobDetail(p, def, backCategory, backPage, manager.leaveJob(p, def.getId()));
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        } else {
            String joinLabel = jp != null
                    ? "<#55FF55>" + (indo ? "Lanjutkan Lv." + jp.getLevel() : "Resume Lv." + jp.getLevel()) + "</#55FF55>"
                    : "<#55FF55>" + (indo ? "Gabung Job" : "Join Job") + "</#55FF55>";
            buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.EMERALD, TextUtil.parse(joinLabel)))
                    .width(MAIN_BTN_WIDTH)
                    .action(DialogAction.customClick((v, a) -> {
                        if (a instanceof Player p) {
                            openJobDetail(p, def, backCategory, backPage, manager.joinJob(p, def.getId()));
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }

        ActionButton back = DialogButtons.backButton(plugin, player, 160, goBack);
        DialogBase base = DialogBase.builder(Component.text(def.getPlainName(), NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(TextUtil.parse(body.toString()))))
                .build();
        player.showDialog(Dialog.create(b -> b.empty().base(base).type(DialogType.multiAction(buttons, back, 2))));
    }

    /*
     * Opens the Daily Job Contracts overview dialog.
     */
    public void openContracts(@NotNull Player player) {
        boolean indo = manager.isIndonesian(player);
        PlayerJobsProfile profile = manager.getProfile(player.getUniqueId());
        manager.ensureDailyContracts(profile);
        CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
        List<DailyJobContract> contracts = profile.getDailyContracts();

        StringBuilder body = new StringBuilder();
        body.append("<#FFD166>").append(indo ? "Kontrak Harian Profesi" : "Daily Job Contracts").append("</#FFD166>\n\n");
        if (contracts.isEmpty()) {
            body.append("<gray>").append(indo
                    ? "Gabung ke minimal 1 job untuk menerima kontrak harian!"
                    : "Join at least 1 job to receive daily contracts!").append("</gray>");
        } else {
            for (int i = 0; i < contracts.size(); i++) {
                DailyJobContract c = contracts.get(i);
                JobDefinition def = manager.getJob(c.getJobId());
                String jName = def != null ? def.getDisplayName() : c.getJobId();
                String status = c.isCompleted()
                        ? "<#55FF55>DONE</#55FF55>"
                        : "<white>" + c.getProgress() + "/" + c.getRequiredAmount() + "</white>";
                body.append(jName).append(" <dark_gray>|</dark_gray> ")
                        .append("<white>").append(formatKey(c.getTargetKey())).append("</white> ")
                        .append("<gray>(").append(c.getActionCategory()).append(")</gray>\n")
                        .append("<gray>Progress: ").append(status)
                        .append(" <dark_gray>|</dark_gray> <#55FF55>").append(primary.format(c.getMoneyReward()))
                        .append("</#55FF55> + <#48CAE4>").append(NUM_FMT.format(c.getXpReward())).append(" XP</#48CAE4></gray>");
                if (i + 1 < contracts.size()) {
                    body.append("\n\n");
                }
            }
        }

        if (BedrockFormHook.isBedrockPlayer(player)) {
            SimpleForm.Builder fb = SimpleForm.builder()
                    .title(BedrockColorUtil.sanitizeTitleText(indo ? "Kontrak Harian" : "Daily Contracts"))
                    .content(BedrockColorUtil.sanitizeBodyText(body.toString()))
                    .button(BedrockColorUtil.sanitizeButtonText(indo ? "Kembali" : "Back"));
            fb.closedOrInvalidResultHandler(() -> openMain(player, null));
            fb.validResultHandler(res -> openMain(player, null));
            BedrockFormHook.sendForm(player, fb.build());
            return;
        }

        ActionButton back = DialogButtons.backButton(plugin, player, 160, () -> openMain(player, null));
        DialogBase base = DialogBase.builder(Component.text(indo ? "Kontrak Harian" : "Daily Contracts", NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(TextUtil.parse(body.toString()))))
                .build();
        player.showDialog(Dialog.create(b -> b.empty().base(base).type(DialogType.notice(back))));
    }

    /*
     * Opens the per-job Leaderboard dialog, defaulting to the player's first active job (or Miner).
     */
    public void openLeaderboard(@NotNull Player player) {
        PlayerJobsProfile profile = manager.getProfile(player.getUniqueId());
        List<PlayerJobProgress> active = profile.getActiveJobs();
        String defaultJobId = !active.isEmpty() ? active.get(0).getJobId() : "miner";
        if (manager.getJob(defaultJobId) == null && !manager.getAllJobs().isEmpty()) {
            defaultJobId = manager.getAllJobs().iterator().next().getId();
        }
        openLeaderboard(player, defaultJobId, 0);
    }

    /*
     * Opens a dedicated per-job Leaderboard dialog with paginated buttons below to switch between all jobs.
     */
    public void openLeaderboard(@NotNull Player player, @NotNull String selectedJobId, int page) {
        boolean indo = manager.isIndonesian(player);
        List<JobDefinition> allJobs = new ArrayList<>(manager.getAllJobs());
        allJobs.sort(java.util.Comparator.comparing(JobDefinition::getPlainName));
        JobDefinition selected = manager.getJob(selectedJobId);
        if (selected == null && !allJobs.isEmpty()) {
            selected = allJobs.get(0);
        }
        if (selected == null) {
            openMain(player, null);
            return;
        }
        JobDefinition activeSelected = selected;
        List<JobsManager.LeaderboardEntry> top = manager.getJobLeaderboard(activeSelected.getId());

        int perPage = BedrockFormHook.isBedrockPlayer(player) ? 8 : 10;
        int totalPages = Math.max(1, (allJobs.size() + perPage - 1) / perPage);
        int safePage = Math.max(0, Math.min(totalPages - 1, page));
        int from = safePage * perPage;
        int to = Math.min(allJobs.size(), from + perPage);
        List<JobDefinition> pageJobs = allJobs.subList(from, to);

        String titleText = activeSelected.getPlainName() + " Leaderboard";
        StringBuilder body = new StringBuilder();
        body.append("<#FFB703>").append(indo ? "Top Pekerja " : "Top ")
                .append(activeSelected.getDisplayName()).append("</#FFB703>\n\n");
        if (top.isEmpty()) {
            body.append("<gray>").append(indo
                    ? "Belum ada pemain yang terdaftar di job ini."
                    : "No players ranked in this job yet.").append("</gray>");
        } else {
            int max = Math.min(10, top.size());
            for (int i = 0; i < max; i++) {
                JobsManager.LeaderboardEntry row = top.get(i);
                body.append("<#FFD166>#").append(i + 1).append(" </#FFD166><white>")
                        .append(TextUtil.escape(row.playerName())).append("</white> <dark_gray>-</dark_gray> ")
                        .append(activeSelected.getDisplayName()).append(" <white>Lv.").append(row.level()).append("</white>");
                if (row.prestige() > 0) {
                    body.append(" <#FFD166>P").append(row.prestige()).append("</#FFD166>");
                }
                if (i + 1 < max) {
                    body.append("\n");
                }
            }
        }
        body.append("\n\n<gray>").append(indo ? "Pilih Job Lain" : "Select Job")
                .append(" (").append(safePage + 1).append("/").append(totalPages).append(")</gray>");

        if (BedrockFormHook.isBedrockPlayer(player)) {
            SimpleForm.Builder fb = SimpleForm.builder()
                    .title(BedrockColorUtil.sanitizeTitleText(titleText))
                    .content(BedrockColorUtil.sanitizeBodyText(body.toString()));
            for (JobDefinition def : pageJobs) {
                String prefix = def.getId().equals(activeSelected.getId()) ? "> " : "";
                fb.button(BedrockColorUtil.sanitizeButtonText(prefix + def.getPlainName()));
            }
            boolean hasPrev = safePage > 0;
            boolean hasNext = safePage + 1 < totalPages;
            if (hasPrev) {
                fb.button("< Prev");
            }
            if (hasNext) {
                fb.button("Next >");
            }
            fb.button(BedrockColorUtil.sanitizeButtonText(indo ? "Kembali" : "Back"));
            fb.closedOrInvalidResultHandler(() -> openMain(player, null));
            fb.validResultHandler(res -> {
                int idx = res.clickedButtonId();
                if (idx >= 0 && idx < pageJobs.size()) {
                    openLeaderboard(player, pageJobs.get(idx).getId(), safePage);
                    return;
                }
                int cursor = pageJobs.size();
                if (hasPrev && idx == cursor++) {
                    openLeaderboard(player, activeSelected.getId(), safePage - 1);
                    return;
                }
                if (hasNext && idx == cursor) {
                    openLeaderboard(player, activeSelected.getId(), safePage + 1);
                    return;
                }
                openMain(player, null);
            });
            BedrockFormHook.sendForm(player, fb.build());
            return;
        }

        List<ActionButton> buttons = new ArrayList<>();
        for (JobDefinition def : pageJobs) {
            boolean isCurrent = def.getId().equals(activeSelected.getId());
            String label = isCurrent
                    ? "<#55FF55>" + def.getPlainName() + "</#55FF55>"
                    : def.getColorTag() + def.getPlainName() + def.getColorCloseTag();
            String tip = def.getDisplayName() + "\n<gray>" + (indo
                    ? "Klik untuk melihat leaderboard job ini"
                    : "Click to view leaderboard for this job") + "</gray>";
            buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, def.getIcon(), TextUtil.parse(label)))
                    .width(ITEM_BTN_WIDTH)
                    .tooltip(TextUtil.parse(tip))
                    .action(DialogAction.customClick((v, a) -> {
                        if (a instanceof Player p) {
                            openLeaderboard(p, def.getId(), safePage);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }

        if (safePage > 0) {
            buttons.add(ActionButton.builder(TextUtil.parse("<white>< Prev</white>"))
                    .width(ITEM_BTN_WIDTH)
                    .action(DialogAction.customClick((v, a) -> {
                        if (a instanceof Player p) {
                            openLeaderboard(p, activeSelected.getId(), safePage - 1);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }
        if (safePage + 1 < totalPages) {
            buttons.add(ActionButton.builder(TextUtil.parse("<white>Next ></white>"))
                    .width(ITEM_BTN_WIDTH)
                    .action(DialogAction.customClick((v, a) -> {
                        if (a instanceof Player p) {
                            openLeaderboard(p, activeSelected.getId(), safePage + 1);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }

        ActionButton back = DialogButtons.backButton(plugin, player, 160, () -> openMain(player, null));
        DialogBase base = DialogBase.builder(Component.text(titleText, NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(TextUtil.parse(body.toString()))))
                .build();
        player.showDialog(Dialog.create(b -> b.empty().base(base).type(DialogType.multiAction(buttons, back, 2))));
    }

    private static void appendFeedback(@NotNull StringBuilder body, @Nullable JobsManager.ActionResult feedback) {
        if (feedback != null && !feedback.messageMiniMessage().isBlank()) {
            body.append(feedback.messageMiniMessage()).append("\n\n");
        }
    }

    private static @NotNull String formatKey(@NotNull String raw) {
        String[] parts = raw.toLowerCase(Locale.ROOT).split("_");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) {
                continue;
            }
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
        }
        return sb.toString();
    }
}
