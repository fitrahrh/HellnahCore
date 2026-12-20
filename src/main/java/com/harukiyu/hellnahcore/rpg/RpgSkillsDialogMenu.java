package com.harukiyu.hellnahcore.rpg;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.enchant.CustomEnchantData;
import com.harukiyu.hellnahcore.hook.BedrockFormHook;
import com.harukiyu.hellnahcore.ui.DialogButtons;
import com.harukiyu.hellnahcore.ui.SpriteResolver;
import com.harukiyu.hellnahcore.hook.BedrockColorUtil;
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
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.geysermc.cumulus.form.SimpleForm;
import org.jetbrains.annotations.NotNull;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/*
 * Dual-platform Paper Native Dialog & Bedrock Cumulus UI for /skills showing
 * Power Level, 6 RPG Stats, High-HP/Mana summary, and detailed per-skill views.
 */
public final class RpgSkillsDialogMenu {

    private static final DecimalFormat NUM_FMT = new DecimalFormat("#,##0");
    private static final int SKILL_BTN_WIDTH = 155;

    private final HellnahCore plugin;
    private final RpgSkillManager manager;

    /*
     * Constructs the /skills dialog menu controller.
     */
    public RpgSkillsDialogMenu(@NotNull HellnahCore plugin, @NotNull RpgSkillManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    /*
     * Opens the main /skills overview dialog.
     */
    public void openMain(@NotNull Player player) {
        boolean indo = manager.isIndonesian(player);
        PlayerRpgProfile profile = manager.getProfile(player.getUniqueId());
        AttributeInstance hpAttr = player.getAttribute(Attribute.MAX_HEALTH);
        double maxHp = hpAttr != null ? hpAttr.getValue() : 20.0;
        double maxMana = manager.getMaxMana(profile);
        double armorHp = CustomEnchantData.getTotalEquippedArmorHealthBonus(player);
        double armorDr = CustomEnchantData.getTotalEquippedArmorReductionPercent(player);
        double strPct = manager.getStrengthDamageBonusPercent(player, false);
        double toughPct = manager.getToughnessReductionPercent(player);
        double luckPct = manager.getLuckDoubleDropPercent(player);
        double wisPct = manager.getWisdomXpBonusPercent(player);

        StringBuilder body = new StringBuilder();
        body.append("<#FFD166>Power Level: <white>").append(profile.getPowerLevel()).append("</white></#FFD166>\n")
                .append("<#FF5555>HP: <white>").append(Math.round(player.getHealth())).append("/").append(Math.round(maxHp))
                .append("</white></#FF5555> <dark_gray>|</dark_gray> ")
                .append("<#48CAE4>Mana: <white>").append(Math.round(profile.getMana())).append("/").append(Math.round(maxMana))
                .append("</white></#48CAE4>\n\n");

        body.append("<#FF9F1C>Strength: <white>+").append(String.format(Locale.US, "%.1f%%", strPct))
                .append("</white></#FF9F1C> <dark_gray>|</dark_gray> ")
                .append("<#48CAE4>Toughness: <white>-").append(String.format(Locale.US, "%.1f%%", toughPct))
                .append(" DR</white></#48CAE4>\n");
        body.append("<#FFD166>Luck: <white>").append(String.format(Locale.US, "%.1f%%", luckPct))
                .append("</white></#FFD166> <dark_gray>|</dark_gray> ")
                .append("<#C77DFF>Wisdom: <white>+").append(String.format(Locale.US, "%.1f%% XP", wisPct))
                .append("</white></#C77DFF>");

        if (armorHp > 0.0 || armorDr > 0.0) {
            body.append("\n<gray>Armor Bonus: <#FF5555>+").append((int) armorHp).append(" HP</#FF5555> & <#48CAE4>-")
                    .append(String.format(Locale.US, "%.1f%% DR", armorDr)).append("</#48CAE4></gray>");
        }

        RpgSkillType[] skills = RpgSkillType.values();
        if (BedrockFormHook.isBedrockPlayer(player)) {
            SimpleForm.Builder fb = SimpleForm.builder()
                    .title(BedrockColorUtil.sanitizeTitleText(indo ? "RPG Skills" : "RPG Skills"))
                    .content(BedrockColorUtil.sanitizeBodyText(body.toString()));
            for (RpgSkillType s : skills) {
                fb.button(BedrockColorUtil.sanitizeButtonText(s.getDisplayName(indo) + " - Lvl " + profile.getLevel(s)));
            }
            fb.button(BedrockColorUtil.sanitizeButtonText("ActionBar HUD: " + (profile.isActionBarEnabled() ? "ON" : "OFF")));
            fb.button(BedrockColorUtil.sanitizeButtonText(indo ? "Tutup" : "Close"));
            fb.closedOrInvalidResultHandler(() -> BedrockFormHook.forceCloseScreen(player));
            fb.validResultHandler(res -> {
                int idx = res.clickedButtonId();
                if (idx >= 0 && idx < skills.length) {
                    openSkillDetail(player, skills[idx]);
                } else if (idx == skills.length) {
                    profile.setActionBarEnabled(!profile.isActionBarEnabled());
                    openMain(player);
                } else {
                    BedrockFormHook.forceCloseScreen(player);
                }
            });
            BedrockFormHook.sendForm(player, fb.build());
            return;
        }

        List<ActionButton> buttons = new ArrayList<>();
        for (RpgSkillType s : skills) {
            int lvl = profile.getLevel(s);
            double curXp = profile.getXp(s);
            double reqXp = manager.getXpRequired(lvl);
            String label = s.getColorTag() + s.getDisplayName(indo) + s.getColorCloseTag() + " <gray>(Lv." + lvl + ")</gray>";
            String tip = s.getColorTag() + s.getDisplayName(indo) + " Level " + lvl + "/" + manager.getMaxSkillLevel() + s.getColorCloseTag()
                    + "\n<gray>XP: <white>" + NUM_FMT.format(Math.floor(curXp)) + " / " + NUM_FMT.format(reqXp) + "</white></gray>"
                    + "\n<gray>Passive: <white>" + s.getPassiveSummary() + "</white></gray>"
                    + "\n<gray>Active: <#48CAE4>" + s.getActiveSummary() + "</#48CAE4></gray>";
            buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, s.getIcon(), TextUtil.parse(label)))
                    .width(SKILL_BTN_WIDTH)
                    .tooltip(TextUtil.parse(tip))
                    .action(DialogAction.customClick((v, a) -> {
                        if (a instanceof Player p) {
                            openSkillDetail(p, s);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }

        String hudLabel = (indo ? "ActionBar HUD: " : "ActionBar HUD: ")
                + (profile.isActionBarEnabled() ? "<#55FF55>ON</#55FF55>" : "<#FF5555>OFF</#FF5555>");
        buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.COMPASS, TextUtil.parse(hudLabel)))
                .width(SKILL_BTN_WIDTH)
                .action(DialogAction.customClick((v, a) -> {
                    if (a instanceof Player p) {
                        profile.setActionBarEnabled(!profile.isActionBarEnabled());
                        openMain(p);
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());

        ActionButton close = DialogButtons.closeButton(plugin, player, 160);
        DialogBase base = DialogBase.builder(Component.text("RPG Skills", NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(TextUtil.parse(body.toString()))))
                .build();
        player.showDialog(Dialog.create(b -> b.empty().base(base).type(DialogType.multiAction(buttons, close, 2))));
    }

    /*
     * Opens the detail dialog for a single RPG Skill.
     */
    private void openSkillDetail(@NotNull Player player, @NotNull RpgSkillType skill) {
        boolean indo = manager.isIndonesian(player);
        PlayerRpgProfile profile = manager.getProfile(player.getUniqueId());
        int lvl = profile.getLevel(skill);
        double curXp = profile.getXp(skill);
        double reqXp = manager.getXpRequired(lvl);
        int gained = Math.max(0, lvl - 1);

        StringBuilder body = new StringBuilder();
        body.append(skill.getColorTag()).append(skill.getDisplayName(indo)).append(" Level ")
                .append(lvl).append("/").append(manager.getMaxSkillLevel()).append(skill.getColorCloseTag()).append("\n");
        body.append("<gray>XP: <white>").append(NUM_FMT.format(Math.floor(curXp)))
                .append(" / ").append(NUM_FMT.format(reqXp)).append("</white></gray>\n\n");

        body.append("<gray>").append(indo ? "Bonus Stat dari Skill ini:" : "Stats from this Skill:").append("</gray>\n");
        if (skill.getHealthPerLevel() > 0) {
            body.append("<#FF5555>Health: +").append(String.format(Locale.US, "%.1f", skill.getHealthPerLevel() * gained))
                    .append(" HP</#FF5555> <gray>(+").append(skill.getHealthPerLevel()).append("/lvl)</gray>\n");
        }
        if (skill.getStrengthPerLevel() > 0) {
            body.append("<#FF9F1C>Strength: +").append(String.format(Locale.US, "%.1f", skill.getStrengthPerLevel() * gained))
                    .append("</#FF9F1C> <gray>(+").append(skill.getStrengthPerLevel()).append("/lvl)</gray>\n");
        }
        if (skill.getToughnessPerLevel() > 0) {
            body.append("<#48CAE4>Toughness: +").append(String.format(Locale.US, "%.1f", skill.getToughnessPerLevel() * gained))
                    .append("</#48CAE4> <gray>(+").append(skill.getToughnessPerLevel()).append("/lvl)</gray>\n");
        }
        if (skill.getRegenPerLevel() > 0) {
            body.append("<#55FF55>Regeneration: +").append(String.format(Locale.US, "%.1f", skill.getRegenPerLevel() * gained))
                    .append("</#55FF55> <gray>(+").append(skill.getRegenPerLevel()).append("/lvl)</gray>\n");
        }
        if (skill.getLuckPerLevel() > 0) {
            body.append("<#FFD166>Luck: +").append(String.format(Locale.US, "%.1f", skill.getLuckPerLevel() * gained))
                    .append("</#FFD166> <gray>(+").append(skill.getLuckPerLevel()).append("/lvl)</gray>\n");
        }
        if (skill.getWisdomPerLevel() > 0) {
            body.append("<#C77DFF>Wisdom: +").append(String.format(Locale.US, "%.1f", skill.getWisdomPerLevel() * gained))
                    .append("</#C77DFF> <gray>(+").append(skill.getWisdomPerLevel()).append("/lvl)</gray>\n");
        }

        body.append("\n<gray>Passive: <white>").append(skill.getPassiveSummary()).append("</white></gray>");
        String activeText = skill.getActiveSummary();
        int parenIdx = activeText.indexOf(" (");
        if (parenIdx > 0) {
            String activeName = activeText.substring(0, parenIdx);
            String activeHow = activeText.substring(parenIdx + 1);
            body.append("\n<gray>Active: <#48CAE4>").append(activeName).append("</#48CAE4>\n<gray>")
                    .append(activeHow).append("</gray>");
        } else {
            body.append("\n<gray>Active: <#48CAE4>").append(activeText).append("</#48CAE4></gray>");
        }

        if (BedrockFormHook.isBedrockPlayer(player)) {
            SimpleForm.Builder fb = SimpleForm.builder()
                    .title(BedrockColorUtil.sanitizeTitleText(skill.getDisplayName(indo)))
                    .content(BedrockColorUtil.sanitizeBodyText(body.toString()))
                    .button(BedrockColorUtil.sanitizeButtonText(indo ? "Kembali" : "Back"));
            fb.closedOrInvalidResultHandler(() -> openMain(player));
            fb.validResultHandler(res -> openMain(player));
            BedrockFormHook.sendForm(player, fb.build());
            return;
        }

        ActionButton back = DialogButtons.backButton(plugin, player, 160, () -> openMain(player));
        DialogBase base = DialogBase.builder(Component.text(skill.getDisplayName(indo), NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(TextUtil.parse(body.toString()))))
                .build();
        player.showDialog(Dialog.create(b -> b.empty().base(base).type(DialogType.notice(back))));
    }
}
