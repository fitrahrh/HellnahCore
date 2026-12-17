package com.harukiyu.hellnahcore.quest;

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
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.cumulus.util.FormImage;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/*
 * Dual-platform /quest (/quests) Daily Quest Board using Paper Native Dialog (Java)
 * and Cumulus 7+1 SimpleForm (Bedrock) with zero NPC dependency and focused 1-quest activation.
 */
public final class QuestDialogMenu {

    private final HellnahCore plugin;
    private final QuestManager questManager;

    /*
     * Creates the Daily Quest Dialog presenter bound to HellnahCore.
     */
    public QuestDialogMenu(@NotNull HellnahCore plugin, @NotNull QuestManager questManager) {
        this.plugin = plugin;
        this.questManager = questManager;
    }

    /*
     * Opens the main 6-quest Daily Board for Java or Bedrock players.
     */
    public void openMain(@NotNull Player player) {
        List<PlayerQuestEntry> entries = questManager.getDailyQuests(player);
        int done = (int) entries.stream().filter(e -> e.getStatus() == QuestStatus.COMPLETED).count();
        PlayerQuestEntry active = questManager.getActiveQuest(player);
        String activeName = active != null && questManager.getDefinition(active.getQuestId()) != null
                ? questManager.getDefinition(active.getQuestId()).name()
                : lm("scoreboard.value_none", player);

        Component bodyComp = TextUtil.parse(lm("dialog.quest_body", player),
                Placeholder.unparsed("done", String.valueOf(done)),
                Placeholder.unparsed("total", String.valueOf(entries.size())),
                Placeholder.unparsed("active", activeName));

        if (BedrockFormHook.isBedrockPlayer(player)) {
            openBedrockMain(player, entries, bodyComp);
            return;
        }

        String langCode = plugin.getLanguageManager().getEffectiveLanguage(player).code();
        List<ActionButton> buttons = new ArrayList<>();
        for (PlayerQuestEntry entry : entries) {
            QuestDefinition def = questManager.getDefinition(entry.getQuestId());
            if (def == null) {
                continue;
            }
            String nameFormatted = switch (entry.getStatus()) {
                case ACTIVE -> "<#00E676>" + TextUtil.escape(def.name()) + "</#00E676>";
                case COMPLETED -> "<gray>[" + lm("dialog.quest_status_done", player) + "] " + TextUtil.escape(def.name()) + "</gray>";
                case AVAILABLE -> "<white>" + TextUtil.escape(def.name()) + "</white>";
            };
            Component label = SpriteResolver.createButtonLabel(player, def.icon(),
                    TextUtil.parse(nameFormatted));
            String localizedDesc = def.getDescription(langCode);
            String tipRaw = "<white>" + TextUtil.escape(def.name()) + "</white>\n"
                    + "<gray>" + TextUtil.escape(localizedDesc) + "</gray>\n"
                    + "<yellow>" + entry.getProgress() + "/" + def.targetCount() + "</yellow>";
            buttons.add(ActionButton.builder(label)
                    .width(200)
                    .tooltip(TextUtil.parse(tipRaw))
                    .action(DialogAction.customClick((v, a) -> {
                        if (a instanceof Player p) {
                            openDetail(p, entry, def);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }

        DialogBase base = DialogBase.builder(Component.text(lm("dialog.quest_title", player), NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(bodyComp)))
                .build();
        Dialog dialog = Dialog.create(b -> b.empty().base(base)
                .type(DialogType.multiAction(buttons, DialogButtons.closeButton(plugin, player, 200), 2)));
        player.showDialog(dialog);
    }

    /*
     * Opens the Bedrock 7+1 SimpleForm Daily Quest list.
     */
    private void openBedrockMain(@NotNull Player player,
                                 @NotNull List<PlayerQuestEntry> entries,
                                 @NotNull Component bodyComp) {
        SimpleForm.Builder fb = SimpleForm.builder()
                .title(BedrockColorUtil.sanitizeTitleText(lm("dialog.quest_title", player)))
                .content(BedrockColorUtil.sanitizeBodyText(BedrockColorUtil.toBedrockText(bodyComp)));
        List<QuestDefinition> defs = new ArrayList<>();
        for (PlayerQuestEntry entry : entries) {
            QuestDefinition def = questManager.getDefinition(entry.getQuestId());
            if (def == null) {
                continue;
            }
            defs.add(def);
            String labelText = switch (entry.getStatus()) {
                case ACTIVE -> def.name() + " (" + lm("dialog.quest_status_active", player) + ")";
                case COMPLETED -> def.name() + " (" + lm("dialog.quest_status_done", player) + ")";
                case AVAILABLE -> def.name();
            };
            fb.button(BedrockColorUtil.sanitizeButtonText(labelText),
                    FormImage.Type.URL, BedrockColorUtil.materialTexture(def.icon()));
        }
        fb.button(BedrockColorUtil.sanitizeButtonText(lm("dialog.close", player)));
        fb.closedOrInvalidResultHandler(() -> BedrockFormHook.forceCloseScreen(player));
        fb.validResultHandler(res -> {
            int idx = res.clickedButtonId();
            if (idx >= 0 && idx < defs.size()) {
                openDetail(player, entries.get(idx), defs.get(idx));
            } else {
                BedrockFormHook.forceCloseScreen(player);
            }
        });
        BedrockFormHook.sendForm(player, fb.build());
    }

    /*
     * Opens a specific quest's Detail Dialog with Accept, Switch, Deliver Items, or Pause actions.
     */
    private void openDetail(@NotNull Player player, @NotNull PlayerQuestEntry entry, @NotNull QuestDefinition def) {
        CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
        boolean hasGuild = plugin.getGuildManager().getPlayerGuild(player.getUniqueId()) != null;
        String guildPart = (hasGuild && def.rewardGuildExp() > 0)
                ? ", Guild EXP <gold>+" + def.rewardGuildExp() + "</gold>"
                : "";
        String formattedItems = formatRewardItems(def.rewardItems());
        String itemsLine = formattedItems.isEmpty()
                ? ""
                : "\n<white>" + TextUtil.escape(formattedItems) + "</white>";

        String langCode = plugin.getLanguageManager().getEffectiveLanguage(player).code();
        Component bodyComp = TextUtil.parse(lm("dialog.quest_detail_body", player),
                Placeholder.unparsed("desc", def.getDescription(langCode)),
                Placeholder.unparsed("progress", String.valueOf(entry.getProgress())),
                Placeholder.unparsed("target", String.valueOf(def.targetCount())),
                Placeholder.unparsed("money", primary.format(def.rewardMoney())),
                Placeholder.unparsed("level_exp", String.valueOf(def.rewardLevelExp())),
                Placeholder.parsed("guild_exp", guildPart),
                Placeholder.parsed("items_line", itemsLine));

        PlayerQuestEntry currentActive = questManager.getActiveQuest(player);
        boolean anotherActive = currentActive != null && !currentActive.getQuestId().equals(entry.getQuestId());

        if (BedrockFormHook.isBedrockPlayer(player)) {
            openBedrockDetail(player, entry, def, bodyComp, anotherActive);
            return;
        }

        List<ActionButton> buttons = new ArrayList<>();
        if (entry.getStatus() == QuestStatus.AVAILABLE) {
            String btnKey = anotherActive ? "dialog.quest_btn_switch" : "dialog.quest_btn_accept";
            buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.EMERALD,
                            Component.text(lm(btnKey, player), NamedTextColor.GREEN)))
                    .width(180)
                    .action(DialogAction.customClick((v, a) -> {
                        if (a instanceof Player p) {
                            questManager.acceptQuest(p, def.id(), anotherActive);
                            openMain(p);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        } else if (entry.getStatus() == QuestStatus.ACTIVE) {
            if (def.objectiveType() == QuestObjectiveType.DELIVER_ITEM) {
                buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.CHEST,
                                Component.text(lm("dialog.quest_btn_deliver", player), NamedTextColor.YELLOW)))
                        .width(180)
                        .action(DialogAction.customClick((v, a) -> {
                            if (a instanceof Player p) {
                                questManager.deliverItems(p, def.id());
                                openMain(p);
                            }
                        }, DialogButtons.CALLBACK_OPTIONS))
                        .build());
            }
            buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.BARRIER,
                            Component.text(lm("dialog.quest_btn_pause", player), NamedTextColor.RED)))
                    .width(180)
                    .action(DialogAction.customClick((v, a) -> {
                        if (a instanceof Player p) {
                            questManager.pauseQuest(p, def.id());
                            openMain(p);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }

        buttons.add(DialogButtons.backButton(plugin, player, 180, () -> openMain(player)));
        DialogBase base = DialogBase.builder(Component.text(def.name(), NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(bodyComp)))
                .build();
        Dialog dialog = Dialog.create(b -> b.empty().base(base)
                .type(DialogType.multiAction(buttons, DialogButtons.closeButton(plugin, player, 180), 1)));
        player.showDialog(dialog);
    }

    /*
     * Opens the Bedrock 7+1 SimpleForm detail screen for a selected quest.
     */
    private void openBedrockDetail(@NotNull Player player,
                                   @NotNull PlayerQuestEntry entry,
                                   @NotNull QuestDefinition def,
                                   @NotNull Component bodyComp,
                                   boolean anotherActive) {
        SimpleForm.Builder fb = SimpleForm.builder()
                .title(BedrockColorUtil.sanitizeTitleText(def.name()))
                .content(BedrockColorUtil.sanitizeBodyText(BedrockColorUtil.toBedrockText(bodyComp)));
        List<Runnable> actions = new ArrayList<>();

        if (entry.getStatus() == QuestStatus.AVAILABLE) {
            String btnKey = anotherActive ? "dialog.quest_btn_switch" : "dialog.quest_btn_accept";
            fb.button(BedrockColorUtil.sanitizeButtonText(lm(btnKey, player)));
            actions.add(() -> {
                questManager.acceptQuest(player, def.id(), anotherActive);
                openMain(player);
            });
        } else if (entry.getStatus() == QuestStatus.ACTIVE) {
            if (def.objectiveType() == QuestObjectiveType.DELIVER_ITEM) {
                fb.button(BedrockColorUtil.sanitizeButtonText(lm("dialog.quest_btn_deliver", player)));
                actions.add(() -> {
                    questManager.deliverItems(player, def.id());
                    openMain(player);
                });
            }
            fb.button(BedrockColorUtil.sanitizeButtonText(lm("dialog.quest_btn_pause", player)));
            actions.add(() -> {
                questManager.pauseQuest(player, def.id());
                openMain(player);
            });
        }
        fb.button(BedrockColorUtil.sanitizeButtonText(lm("dialog.back", player)));
        actions.add(() -> openMain(player));
        fb.closedOrInvalidResultHandler(() -> BedrockFormHook.forceCloseScreen(player));
        fb.validResultHandler(res -> {
            int idx = res.clickedButtonId();
            if (idx >= 0 && idx < actions.size()) {
                actions.get(idx).run();
            } else {
                BedrockFormHook.forceCloseScreen(player);
            }
        });
        BedrockFormHook.sendForm(player, fb.build());
    }

    /*
     * Formats raw MATERIAL:AMOUNT reward entries into readable Title Case strings (e.g. Experience Bottle x4).
     */
    private static @NotNull String formatRewardItems(@NotNull List<String> rawItems) {
        if (rawItems.isEmpty()) {
            return "";
        }
        List<String> formatted = new ArrayList<>(rawItems.size());
        for (String item : rawItems) {
            if (item == null || item.isBlank()) {
                continue;
            }
            String[] parts = item.split(":");
            String matRaw = parts[0].trim();
            int amount = 1;
            if (parts.length >= 2) {
                try {
                    amount = Math.max(1, Integer.parseInt(parts[1].trim()));
                } catch (NumberFormatException ignored) {
                    amount = 1;
                }
            }
            Material mat = Material.matchMaterial(matRaw);
            String prettyName = mat != null ? SpriteResolver.formatMaterialName(mat) : formatRawMaterialKey(matRaw);
            formatted.add(prettyName + " x" + amount);
        }
        return String.join(", ", formatted);
    }

    /*
     * Converts an underscore-delimited material identifier to Title Case as a fallback.
     */
    private static @NotNull String formatRawMaterialKey(@NotNull String raw) {
        String[] words = raw.toLowerCase(java.util.Locale.ROOT).split("_");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < words.length; i++) {
            if (i > 0) {
                sb.append(' ');
            }
            if (!words[i].isEmpty()) {
                sb.append(Character.toUpperCase(words[i].charAt(0))).append(words[i].substring(1));
            }
        }
        return sb.toString();
    }

    /*
     * Shorthand localization helper.
     */
    private @NotNull String lm(@NotNull String key, @NotNull Player player) {
        return plugin.getLanguageManager().getRaw(key, player);
    }
}
