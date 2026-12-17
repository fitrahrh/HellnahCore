package com.harukiyu.hellnahcore.enchant;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.economy.CurrencyDefinition;
import com.harukiyu.hellnahcore.enchant.CustomEnchantManager.ActionFeedback;
import com.harukiyu.hellnahcore.enchant.CustomEnchantManager.ApplyBookResult;
import com.harukiyu.hellnahcore.enchant.CustomEnchantManager.ForgeTierConfig;
import com.harukiyu.hellnahcore.enchant.CustomEnchantManager.UpgradeStep;
import com.harukiyu.hellnahcore.enchant.CustomEnchantManager.VanillaIngredient;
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
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.cumulus.util.FormImage;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/*
 * Dual-platform Blacksmith Dialog & Bedrock Cumulus UI for Vanilla Equipment Upgrades (+1 to +10),
 * Timed Custom Enchantment Book Forging, Queue Claiming, 100%-Apply Socketing, and Enchant Extraction.
 */
public final class EnchantDialogMenu {

    private static final int MAIN_BTN_WIDTH = 185;
    private static final int ITEM_BTN_WIDTH = 160;

    private final HellnahCore plugin;
    private final CustomEnchantManager manager;

    /*
     * Constructs the Blacksmith Upgrade & Custom Enchantment dialog presenter.
     */
    public EnchantDialogMenu(@NotNull HellnahCore plugin, @NotNull CustomEnchantManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    /*
     * Opens the main Blacksmith hub for Java or Bedrock players.
     */
    public void openMain(@NotNull Player player) {
        openMain(player, null);
    }

    /*
     * Opens the main Blacksmith hub with an optional inline feedback banner.
     */
    public void openMain(@NotNull Player player, @Nullable ActionFeedback feedback) {
        if (BedrockFormHook.isBedrockPlayer(player)) {
            openBedrockMain(player, feedback);
        } else {
            openJavaMain(player, feedback);
        }
    }

    /*
     * Renders the Java Paper Native Dialog Blacksmith hub.
     */
    private void openJavaMain(@NotNull Player player, @Nullable ActionFeedback feedback) {
        ItemStack hand = player.getInventory().getItemInMainHand();
        boolean validGear = EnchantTargetCategory.isUpgradeableItem(hand.getType());
        int upgLvl = validGear ? CustomEnchantData.getUpgradeLevel(hand) : 0;
        int quota = CustomEnchantData.getUnlockedQuota(upgLvl);
        Map<CustomEnchantType, Integer> installed = validGear ? CustomEnchantData.getEnchants(hand) : Map.of();

        List<ForgeEnchantOrder> queue = manager.getQueueOrders(player.getUniqueId());
        long readyCount = queue.stream().filter(ForgeEnchantOrder::isCompleted).count();
        int maxQueue = manager.getMaxQueueSlots(player);

        StringBuilder body = new StringBuilder();
        appendFeedback(body, feedback);
        body.append(lm("dialog.enchant_main_intro", player)).append("\n\n");
        if (validGear) {
            body.append(lm("dialog.enchant_held_item", player)
                    .replace("<item>", CustomEnchantManager.formatMaterialDisplay(hand.getType()))
                    .replace("<level>", "+" + upgLvl)
                    .replace("<stars>", CustomEnchantData.buildStarLine(upgLvl))
                    .replace("<used>", String.valueOf(installed.size()))
                    .replace("<quota>", String.valueOf(quota)));
        } else {
            body.append(lm("dialog.enchant_no_gear_held", player));
        }

        Component gearTooltip = validGear
                ? plugin.getEnchantTooltipManager().buildWeaponTooltipComponent(hand, player)
                : TextUtil.parse(lm("dialog.enchant_no_gear_held", player));

        List<ActionButton> buttons = new ArrayList<>();
        buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.ANVIL,
                        Component.text(lm("dialog.enchant_btn_upgrade", player), NamedTextColor.WHITE)))
                .width(MAIN_BTN_WIDTH)
                .tooltip(gearTooltip)
                .action(DialogAction.customClick((v, a) -> {
                    if (a instanceof Player p) {
                        openUpgradeMenu(p, null);
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());

        buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.ENCHANTING_TABLE,
                        Component.text(lm("dialog.enchant_btn_craft", player), NamedTextColor.WHITE)))
                .width(MAIN_BTN_WIDTH)
                .tooltip(TextUtil.parse(lm("dialog.enchant_tip_craft", player)))
                .action(DialogAction.customClick((v, a) -> {
                    if (a instanceof Player p) {
                        openCraftCategoriesMenu(p, null);
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());

        String queueLabel = lm("dialog.enchant_btn_queue", player)
                .replace("<ready>", String.valueOf(readyCount))
                .replace("<active>", String.valueOf(queue.size()))
                .replace("<max>", String.valueOf(maxQueue));
        buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.FURNACE,
                        TextUtil.parse(queueLabel)))
                .width(MAIN_BTN_WIDTH)
                .tooltip(TextUtil.parse(lm("dialog.enchant_tip_queue", player)))
                .action(DialogAction.customClick((v, a) -> {
                    if (a instanceof Player p) {
                        openQueueMenu(p, null);
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());

        buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.ENCHANTED_BOOK,
                        Component.text(lm("dialog.enchant_btn_apply", player), NamedTextColor.WHITE)))
                .width(MAIN_BTN_WIDTH)
                .tooltip(TextUtil.parse(lm("dialog.enchant_tip_apply", player)))
                .action(DialogAction.customClick((v, a) -> {
                    if (a instanceof Player p) {
                        openApplyBookMenu(p, null);
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());

        buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.GRINDSTONE,
                        Component.text(lm("dialog.enchant_btn_extract", player), NamedTextColor.WHITE)))
                .width(MAIN_BTN_WIDTH)
                .tooltip(TextUtil.parse(lm("dialog.enchant_tip_extract", player)
                        .replace("<cost>", plugin.getEconomyManager().getPrimaryCurrency().format(manager.getExtractCostMoney()))))
                .action(DialogAction.customClick((v, a) -> {
                    if (a instanceof Player p) {
                        openExtractMenu(p, null);
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());

        ActionButton close = DialogButtons.closeButton(plugin, player, 185);
        DialogBase base = DialogBase.builder(Component.text(lm("dialog.enchant_main_title", player), NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(TextUtil.parse(body.toString()))))
                .build();

        player.showDialog(Dialog.create(b -> b.empty().base(base).type(DialogType.multiAction(buttons, close, 2))));
    }

    /*
     * Renders the Bedrock Cumulus SimpleForm Blacksmith hub adhering strictly to 7+1 styling.
     */
    private void openBedrockMain(@NotNull Player player, @Nullable ActionFeedback feedback) {
        ItemStack hand = player.getInventory().getItemInMainHand();
        boolean validGear = EnchantTargetCategory.isUpgradeableItem(hand.getType());
        int upgLvl = validGear ? CustomEnchantData.getUpgradeLevel(hand) : 0;
        int quota = CustomEnchantData.getUnlockedQuota(upgLvl);
        Map<CustomEnchantType, Integer> installed = validGear ? CustomEnchantData.getEnchants(hand) : Map.of();

        List<ForgeEnchantOrder> queue = manager.getQueueOrders(player.getUniqueId());
        long readyCount = queue.stream().filter(ForgeEnchantOrder::isCompleted).count();
        int maxQueue = manager.getMaxQueueSlots(player);

        StringBuilder body = new StringBuilder();
        appendFeedback(body, feedback);
        body.append(lm("dialog.enchant_main_intro", player)).append("\n\n");
        if (validGear) {
            body.append(lm("dialog.enchant_held_item", player)
                    .replace("<item>", CustomEnchantManager.formatMaterialDisplay(hand.getType()))
                    .replace("<level>", "+" + upgLvl)
                    .replace("<stars>", "+" + upgLvl + "/10")
                    .replace("<used>", String.valueOf(installed.size()))
                    .replace("<quota>", String.valueOf(quota)));
        } else {
            body.append(lm("dialog.enchant_no_gear_held", player));
        }

        String queuePlain = lm("dialog.enchant_btn_queue", player)
                .replace("<ready>", String.valueOf(readyCount))
                .replace("<active>", String.valueOf(queue.size()))
                .replace("<max>", String.valueOf(maxQueue));

        SimpleForm form = SimpleForm.builder()
                .title(BedrockColorUtil.sanitizeTitleText(lm("dialog.enchant_main_title", player)))
                .content(BedrockColorUtil.sanitizeBodyText(body.toString()))
                .button(BedrockColorUtil.sanitizeButtonText(lm("dialog.enchant_btn_upgrade", player)),
                        FormImage.Type.PATH, "textures/blocks/anvil_top_damaged_0.png")
                .button(BedrockColorUtil.sanitizeButtonText(lm("dialog.enchant_btn_craft", player)),
                        FormImage.Type.PATH, "textures/blocks/enchanting_table_top.png")
                .button(BedrockColorUtil.sanitizeButtonText(queuePlain),
                        FormImage.Type.PATH, "textures/blocks/furnace_front_on.png")
                .button(BedrockColorUtil.sanitizeButtonText(lm("dialog.enchant_btn_apply", player)),
                        FormImage.Type.PATH, "textures/items/book_enchanted.png")
                .button(BedrockColorUtil.sanitizeButtonText(lm("dialog.enchant_btn_extract", player)),
                        FormImage.Type.PATH, "textures/blocks/grindstone_side.png")
                .button(BedrockColorUtil.sanitizeButtonText(lm("dialog.close", player)))
                .closedOrInvalidResultHandler(() -> BedrockFormHook.forceCloseScreen(player))
                .validResultHandler(res -> {
                    switch (res.clickedButtonId()) {
                        case 0 -> openUpgradeMenu(player, null);
                        case 1 -> openCraftCategoriesMenu(player, null);
                        case 2 -> openQueueMenu(player, null);
                        case 3 -> openApplyBookMenu(player, null);
                        case 4 -> openExtractMenu(player, null);
                        default -> BedrockFormHook.forceCloseScreen(player);
                    }
                })
                .build();
        BedrockFormHook.sendForm(player, form);
    }

    /*
     * Opens the Equipment Upgrade screen displaying next-tier costs, risk zone, and Protection Charm counter.
     */
    private void openUpgradeMenu(@NotNull Player player, @Nullable ActionFeedback feedback) {
        ItemStack hand = player.getInventory().getItemInMainHand();
        boolean validGear = EnchantTargetCategory.isUpgradeableItem(hand.getType());
        CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
        int curLvl = validGear ? CustomEnchantData.getUpgradeLevel(hand) : 0;
        int curQuota = CustomEnchantData.getUnlockedQuota(curLvl);
        int charms = CustomEnchantManager.countProtectionCharms(player);

        StringBuilder body = new StringBuilder();
        appendFeedback(body, feedback);

        boolean canForge = false;
        if (!validGear) {
            body.append(lm("dialog.enchant_no_gear_held", player));
        } else if (curLvl >= CustomEnchantData.MAX_UPGRADE_LEVEL) {
            body.append(lm("dialog.enchant_upgrade_maxed", player)
                    .replace("<item>", CustomEnchantManager.formatMaterialDisplay(hand.getType()))
                    .replace("<quota>", String.valueOf(curQuota)));
        } else {
            canForge = true;
            UpgradeStep step = manager.getUpgradeStep(curLvl + 1);
            int nextQuota = CustomEnchantData.getUnlockedQuota(step.targetLevel());
            int ownedMat = CustomEnchantManager.countVanillaMaterial(player, step.material());
            String riskText = lm("dialog.enchant_risk_" + step.getRiskZoneKey(), player);

            body.append(lm("dialog.enchant_upgrade_details", player)
                    .replace("<item>", CustomEnchantManager.formatMaterialDisplay(hand.getType()))
                    .replace("<cur>", "+" + curLvl)
                    .replace("<next>", "+" + step.targetLevel())
                    .replace("<cur_quota>", String.valueOf(curQuota))
                    .replace("<next_quota>", String.valueOf(nextQuota))
                    .replace("<chance>", step.chancePercent() + "%")
                    .replace("<risk>", riskText)
                    .replace("<money>", primary.format(step.moneyCost()))
                    .replace("<exp>", String.valueOf(step.expLevels()))
                    .replace("<mat_owned>", String.valueOf(ownedMat))
                    .replace("<mat_need>", String.valueOf(step.materialAmount()))
                    .replace("<material>", CustomEnchantManager.formatMaterialDisplay(step.material()))
                    .replace("<charms>", String.valueOf(charms)));
        }

        if (BedrockFormHook.isBedrockPlayer(player)) {
            SimpleForm.Builder fb = SimpleForm.builder()
                    .title(BedrockColorUtil.sanitizeTitleText(lm("dialog.enchant_upgrade_title", player)))
                    .content(BedrockColorUtil.sanitizeBodyText(body.toString()));
            if (canForge) {
                fb.button(BedrockColorUtil.sanitizeButtonText(lm("dialog.enchant_btn_forge_upgrade", player)),
                        FormImage.Type.PATH, "textures/blocks/anvil_top_damaged_0.png");
            }
            fb.button(BedrockColorUtil.sanitizeButtonText(lm("dialog.back", player)));
            final boolean forgedBtn = canForge;
            fb.closedOrInvalidResultHandler(() -> openMain(player, null));
            fb.validResultHandler(res -> {
                if (forgedBtn && res.clickedButtonId() == 0) {
                    ActionFeedback out = manager.attemptUpgrade(player);
                    openUpgradeMenu(player, out);
                } else {
                    openMain(player, null);
                }
            });
            BedrockFormHook.sendForm(player, fb.build());
            return;
        }

        List<ActionButton> buttons = new ArrayList<>();
        if (canForge) {
            buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.ANVIL,
                            Component.text(lm("dialog.enchant_btn_forge_upgrade", player), NamedTextColor.GREEN)))
                    .width(MAIN_BTN_WIDTH)
                    .tooltip(plugin.getEnchantTooltipManager().buildWeaponTooltipComponent(hand, player))
                    .action(DialogAction.customClick((v, a) -> {
                        if (a instanceof Player p) {
                            ActionFeedback out = manager.attemptUpgrade(p);
                            openUpgradeMenu(p, out);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }
        ActionButton back = DialogButtons.backButton(plugin, player, 160, () -> openMain(player, null));
        DialogBase base = DialogBase.builder(Component.text(lm("dialog.enchant_upgrade_title", player), NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(TextUtil.parse(body.toString()))))
                .build();
        player.showDialog(Dialog.create(b -> {
            if (buttons.isEmpty()) {
                b.empty().base(base).type(DialogType.notice(back));
            } else {
                b.empty().base(base).type(DialogType.multiAction(buttons, back, 1));
            }
        }));
    }

    /*
     * Opens the Blacksmith Craft Category chooser (Simple..Legendary + Protection Charm).
     */
    private void openCraftCategoriesMenu(@NotNull Player player, @Nullable ActionFeedback feedback) {
        int active = manager.getQueueOrders(player.getUniqueId()).size();
        int maxQueue = manager.getMaxQueueSlots(player);
        CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
        ForgeTierConfig charmCfg = manager.getCharmForgeConfig();

        StringBuilder body = new StringBuilder();
        appendFeedback(body, feedback);
        body.append(lm("dialog.enchant_craft_cat_intro", player)
                .replace("<active>", String.valueOf(active))
                .replace("<max>", String.valueOf(maxQueue)));

        if (BedrockFormHook.isBedrockPlayer(player)) {
            SimpleForm.Builder fb = SimpleForm.builder()
                    .title(BedrockColorUtil.sanitizeTitleText(lm("dialog.enchant_craft_title", player)))
                    .content(BedrockColorUtil.sanitizeBodyText(body.toString()));
            for (EnchantGroup group : EnchantGroup.values()) {
                ForgeTierConfig cfg = manager.getTierForgeConfig(group);
                String btn = group.getDisplayName() + " (" + cfg.successChancePercent() + "% | "
                        + formatDuration(cfg.durationSeconds()) + ")";
                fb.button(BedrockColorUtil.sanitizeButtonText(btn));
            }
            fb.button(BedrockColorUtil.sanitizeButtonText(lm("dialog.enchant_btn_charm", player)
                    + " (" + charmCfg.successChancePercent() + "%)"));
            fb.button(BedrockColorUtil.sanitizeButtonText(lm("dialog.back", player)));
            fb.closedOrInvalidResultHandler(() -> openMain(player, null));
            fb.validResultHandler(res -> {
                int idx = res.clickedButtonId();
                EnchantGroup[] groups = EnchantGroup.values();
                if (idx >= 0 && idx < groups.length) {
                    openCraftTierMenu(player, groups[idx], 0, null);
                } else if (idx == groups.length) {
                    ActionFeedback out = manager.startCharmForge(player);
                    openCraftCategoriesMenu(player, out);
                } else {
                    openMain(player, null);
                }
            });
            BedrockFormHook.sendForm(player, fb.build());
            return;
        }

        List<ActionButton> buttons = new ArrayList<>();
        for (EnchantGroup group : EnchantGroup.values()) {
            ForgeTierConfig cfg = manager.getTierForgeConfig(group);
            String label = group.getColorTag() + group.getDisplayName() + group.getColorCloseTag();
            String tip = lm("dialog.enchant_tier_tip", player)
                    .replace("<tier>", group.getDisplayName())
                    .replace("<chance>", cfg.successChancePercent() + "%")
                    .replace("<time>", formatDuration(cfg.durationSeconds()))
                    .replace("<money>", primary.format(cfg.moneyCost()))
                    .replace("<exp>", String.valueOf(cfg.expLevels()))
                    .replace("<mats>", formatIngredients(cfg.materials()));
            buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, group.getBookIcon(), TextUtil.parse(label)))
                    .width(ITEM_BTN_WIDTH)
                    .tooltip(TextUtil.parse(tip))
                    .action(DialogAction.customClick((v, a) -> {
                        if (a instanceof Player p) {
                            openCraftTierMenu(p, group, 0, null);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }

        String charmTip = lm("dialog.enchant_charm_tip", player)
                .replace("<chance>", charmCfg.successChancePercent() + "%")
                .replace("<time>", formatDuration(charmCfg.durationSeconds()))
                .replace("<money>", primary.format(charmCfg.moneyCost()))
                .replace("<exp>", String.valueOf(charmCfg.expLevels()))
                .replace("<mats>", formatIngredients(charmCfg.materials()));
        buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.TOTEM_OF_UNDYING,
                        TextUtil.parse("<#FFD166>" + lm("dialog.enchant_btn_charm", player) + "</#FFD166>")))
                .width(ITEM_BTN_WIDTH)
                .tooltip(TextUtil.parse(charmTip))
                .action(DialogAction.customClick((v, a) -> {
                    if (a instanceof Player p) {
                        ActionFeedback out = manager.startCharmForge(p);
                        openCraftCategoriesMenu(p, out);
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());

        ActionButton back = DialogButtons.backButton(plugin, player, 160, () -> openMain(player, null));
        DialogBase base = DialogBase.builder(Component.text(lm("dialog.enchant_craft_title", player), NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(TextUtil.parse(body.toString()))))
                .build();
        player.showDialog(Dialog.create(b -> b.empty().base(base).type(DialogType.multiAction(buttons, back, 2))));
    }

    /*
     * Opens the paginated Enchantment Group crafting view listing all forgeable Book I entries in that rarity tier.
     */
    private void openCraftTierMenu(@NotNull Player player,
                                   @NotNull EnchantGroup group,
                                   int page,
                                   @Nullable ActionFeedback feedback) {
        ForgeTierConfig cfg = manager.getTierForgeConfig(group);
        CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
        boolean indo = isIndonesian(player);
        List<CustomEnchantType> matching = new ArrayList<>();
        for (CustomEnchantType type : CustomEnchantType.values()) {
            if (type.getGroup() == group) {
                matching.add(type);
            }
        }
        matching.sort(Comparator.comparing(CustomEnchantType::getDisplayName));

        int perPage = BedrockFormHook.isBedrockPlayer(player) ? 8 : 10;
        int totalPages = Math.max(1, (matching.size() + perPage - 1) / perPage);
        int safePage = Math.max(0, Math.min(totalPages - 1, page));
        int fromIdx = safePage * perPage;
        int toIdx = Math.min(matching.size(), fromIdx + perPage);
        List<CustomEnchantType> pageItems = matching.subList(fromIdx, toIdx);

        StringBuilder body = new StringBuilder();
        appendFeedback(body, feedback);
        body.append(lm("dialog.enchant_tier_body", player)
                .replace("<tier>", group.getColorTag() + group.getDisplayName() + group.getColorCloseTag())
                .replace("<chance>", cfg.successChancePercent() + "%")
                .replace("<time>", formatDuration(cfg.durationSeconds()))
                .replace("<money>", primary.format(cfg.moneyCost()))
                .replace("<exp>", String.valueOf(cfg.expLevels()))
                .replace("<mats>", formatIngredients(cfg.materials())));
        if (totalPages > 1) {
            body.append("\n<#A8DADC>Page: <#FFFFF0>").append(safePage + 1).append("/").append(totalPages)
                    .append("</#FFFFF0> (").append(matching.size()).append(" Enchants)</#A8DADC>");
        }

        if (BedrockFormHook.isBedrockPlayer(player)) {
            SimpleForm.Builder fb = SimpleForm.builder()
                    .title(BedrockColorUtil.sanitizeTitleText(group.getDisplayName() + " (" + (safePage + 1) + "/" + totalPages + ")"))
                    .content(BedrockColorUtil.sanitizeBodyText(body.toString()));
            for (CustomEnchantType type : pageItems) {
                fb.button(BedrockColorUtil.sanitizeButtonText(type.getDisplayName() + " I ("
                        + type.getTargetLabel(indo) + ")"));
            }
            boolean hasPrev = safePage > 0;
            boolean hasNext = safePage + 1 < totalPages;
            if (hasPrev) {
                fb.button(BedrockColorUtil.sanitizeButtonText("< Prev Page"));
            }
            if (hasNext) {
                fb.button(BedrockColorUtil.sanitizeButtonText("Next Page >"));
            }
            fb.button(BedrockColorUtil.sanitizeButtonText(lm("dialog.back", player)));
            fb.closedOrInvalidResultHandler(() -> openCraftCategoriesMenu(player, null));
            final int curPage = safePage;
            fb.validResultHandler(res -> {
                int idx = res.clickedButtonId();
                if (idx >= 0 && idx < pageItems.size()) {
                    ActionFeedback out = manager.startEnchantForge(player, pageItems.get(idx));
                    openCraftTierMenu(player, group, curPage, out);
                } else if (hasPrev && idx == pageItems.size()) {
                    openCraftTierMenu(player, group, curPage - 1, null);
                } else if (hasNext && idx == pageItems.size() + (hasPrev ? 1 : 0)) {
                    openCraftTierMenu(player, group, curPage + 1, null);
                } else {
                    openCraftCategoriesMenu(player, null);
                }
            });
            BedrockFormHook.sendForm(player, fb.build());
            return;
        }

        List<ActionButton> buttons = new ArrayList<>();
        final int curPage = safePage;
        for (CustomEnchantType type : pageItems) {
            String tip = group.getColorTag() + "<bold>" + type.getDisplayName() + " I</bold>" + group.getColorCloseTag()
                    + "\n<gray>" + type.getDescription(indo) + "</gray>"
                    + "\n<#A8DADC>Target: <#FFFFF0>" + type.getTargetLabel(indo) + "</#FFFFF0></#A8DADC>"
                    + "\n<#A8DADC>Max Level: <#FFFFF0>" + CustomEnchantData.toRoman(type.getMaxLevel()) + "</#FFFFF0></#A8DADC>"
                    + "\n<#00E676>" + lm("dialog.enchant_click_to_forge", player) + "</#00E676>";
            buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.ENCHANTED_BOOK,
                            TextUtil.parse(group.getColorTag() + type.getDisplayName() + " I" + group.getColorCloseTag())))
                    .width(ITEM_BTN_WIDTH)
                    .tooltip(TextUtil.parse(tip))
                    .action(DialogAction.customClick((v, a) -> {
                        if (a instanceof Player p) {
                            ActionFeedback out = manager.startEnchantForge(p, type);
                            openCraftTierMenu(p, group, curPage, out);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }
        if (safePage > 0) {
            buttons.add(ActionButton.builder(Component.text("<< Prev Page", NamedTextColor.WHITE))
                    .width(ITEM_BTN_WIDTH)
                    .action(DialogAction.customClick((v, a) -> {
                        if (a instanceof Player p) {
                            openCraftTierMenu(p, group, curPage - 1, null);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }
        if (safePage + 1 < totalPages) {
            buttons.add(ActionButton.builder(Component.text("Next Page >>", NamedTextColor.WHITE))
                    .width(ITEM_BTN_WIDTH)
                    .action(DialogAction.customClick((v, a) -> {
                        if (a instanceof Player p) {
                            openCraftTierMenu(p, group, curPage + 1, null);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }

        ActionButton back = DialogButtons.backButton(plugin, player, 160, () -> openCraftCategoriesMenu(player, null));
        DialogBase base = DialogBase.builder(Component.text(group.getDisplayName() + " (" + (safePage + 1) + "/" + totalPages + ")", NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(TextUtil.parse(body.toString()))))
                .build();
        player.showDialog(Dialog.create(b -> b.empty().base(base).type(DialogType.multiAction(buttons, back, 2))));
    }

    /*
     * Opens the active Blacksmith Forge Queue showing countdowns and Ready! claimable results.
     */
    private void openQueueMenu(@NotNull Player player, @Nullable ActionFeedback feedback) {
        List<ForgeEnchantOrder> queue = manager.getQueueOrders(player.getUniqueId());
        int maxQueue = manager.getMaxQueueSlots(player);

        StringBuilder body = new StringBuilder();
        appendFeedback(body, feedback);
        if (queue.isEmpty()) {
            body.append(lm("dialog.enchant_queue_empty", player)
                    .replace("<max>", String.valueOf(maxQueue)));
        } else {
            body.append(lm("dialog.enchant_queue_body", player)
                    .replace("<active>", String.valueOf(queue.size()))
                    .replace("<max>", String.valueOf(maxQueue)));
        }

        if (BedrockFormHook.isBedrockPlayer(player)) {
            SimpleForm.Builder fb = SimpleForm.builder()
                    .title(BedrockColorUtil.sanitizeTitleText(lm("dialog.enchant_queue_title", player)))
                    .content(BedrockColorUtil.sanitizeBodyText(body.toString()));
            for (ForgeEnchantOrder order : queue) {
                String name = formatOrderName(order, player);
                String status = order.isCompleted() ? lm("dialog.enchant_ready_badge", player) : order.getFormattedRemaining();
                fb.button(BedrockColorUtil.sanitizeButtonText(name + " - " + status));
            }
            fb.button(BedrockColorUtil.sanitizeButtonText(lm("dialog.enchant_btn_refresh", player)));
            fb.button(BedrockColorUtil.sanitizeButtonText(lm("dialog.back", player)));
            fb.closedOrInvalidResultHandler(() -> openMain(player, null));
            fb.validResultHandler(res -> {
                int idx = res.clickedButtonId();
                if (idx >= 0 && idx < queue.size()) {
                    ActionFeedback out = manager.claimForgeOrder(player, queue.get(idx).id());
                    openQueueMenu(player, out);
                } else if (idx == queue.size()) {
                    openQueueMenu(player, null);
                } else {
                    openMain(player, null);
                }
            });
            BedrockFormHook.sendForm(player, fb.build());
            return;
        }

        List<ActionButton> buttons = new ArrayList<>();
        for (ForgeEnchantOrder order : queue) {
            String name = formatOrderName(order, player);
            boolean ready = order.isCompleted();
            String label = ready
                    ? "<#00E676>" + name + " [READY]</#00E676>"
                    : "<#FFD166>" + name + " (" + order.getFormattedRemaining() + ")</#FFD166>";
            Material icon = order.charm() ? Material.TOTEM_OF_UNDYING : (ready ? Material.ENCHANTED_BOOK : Material.CLOCK);
            String tip = ready ? lm("dialog.enchant_tip_claim_ready", player) : lm("dialog.enchant_tip_still_forging", player);
            buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, icon, TextUtil.parse(label)))
                    .width(ITEM_BTN_WIDTH)
                    .tooltip(TextUtil.parse(tip))
                    .action(DialogAction.customClick((v, a) -> {
                        if (a instanceof Player p) {
                            ActionFeedback out = manager.claimForgeOrder(p, order.id());
                            openQueueMenu(p, out);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }
        buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.COMPASS,
                        Component.text(lm("dialog.enchant_btn_refresh", player), NamedTextColor.WHITE)))
                .width(ITEM_BTN_WIDTH)
                .action(DialogAction.customClick((v, a) -> {
                    if (a instanceof Player p) {
                        openQueueMenu(p, null);
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());

        ActionButton back = DialogButtons.backButton(plugin, player, 160, () -> openMain(player, null));
        DialogBase base = DialogBase.builder(Component.text(lm("dialog.enchant_queue_title", player), NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(TextUtil.parse(body.toString()))))
                .build();
        player.showDialog(Dialog.create(b -> b.empty().base(base).type(DialogType.multiAction(buttons, back, 2))));
    }

    /*
     * Opens the Apply Enchant Book menu allowing Java & Bedrock players to socket books from inventory onto Main-Hand gear.
     */
    private void openApplyBookMenu(@NotNull Player player, @Nullable ActionFeedback feedback) {
        ItemStack hand = player.getInventory().getItemInMainHand();
        boolean validGear = EnchantTargetCategory.isUpgradeableItem(hand.getType());
        int upgLvl = validGear ? CustomEnchantData.getUpgradeLevel(hand) : 0;
        int quota = CustomEnchantData.getUnlockedQuota(upgLvl);
        int used = validGear ? CustomEnchantData.getEnchants(hand).size() : 0;

        List<InventoryBookEntry> books = collectInventoryBooks(player);
        StringBuilder body = new StringBuilder();
        appendFeedback(body, feedback);
        if (!validGear) {
            body.append(lm("dialog.enchant_no_gear_held", player)).append("\n\n");
        } else {
            body.append(lm("dialog.enchant_held_item", player)
                    .replace("<item>", CustomEnchantManager.formatMaterialDisplay(hand.getType()))
                    .replace("<level>", "+" + upgLvl)
                    .replace("<stars>", "+" + upgLvl + "/10")
                    .replace("<used>", String.valueOf(used))
                    .replace("<quota>", String.valueOf(quota))).append("\n\n");
        }
        body.append(books.isEmpty()
                ? lm("dialog.enchant_apply_none", player)
                : lm("dialog.enchant_apply_intro", player));

        if (BedrockFormHook.isBedrockPlayer(player)) {
            SimpleForm.Builder fb = SimpleForm.builder()
                    .title(BedrockColorUtil.sanitizeTitleText(lm("dialog.enchant_apply_title", player)))
                    .content(BedrockColorUtil.sanitizeBodyText(body.toString()));
            for (InventoryBookEntry entry : books) {
                CustomEnchantData.EnchantBookPayload p = entry.payload();
                fb.button(BedrockColorUtil.sanitizeButtonText(p.type().getDisplayName() + " "
                        + CustomEnchantData.toRoman(p.level())), FormImage.Type.PATH, "textures/items/book_enchanted.png");
            }
            fb.button(BedrockColorUtil.sanitizeButtonText(lm("dialog.back", player)));
            fb.closedOrInvalidResultHandler(() -> openMain(player, null));
            fb.validResultHandler(res -> {
                int idx = res.clickedButtonId();
                if (idx >= 0 && idx < books.size()) {
                    ActionFeedback out = executeApplyBookFromSlot(player, books.get(idx));
                    openApplyBookMenu(player, out);
                } else {
                    openMain(player, null);
                }
            });
            BedrockFormHook.sendForm(player, fb.build());
            return;
        }

        List<ActionButton> buttons = new ArrayList<>();
        for (InventoryBookEntry entry : books) {
            CustomEnchantData.EnchantBookPayload payload = entry.payload();
            EnchantGroup grp = payload.type().getGroup();
            String label = grp.getColorTag() + payload.type().getDisplayName() + " "
                    + CustomEnchantData.toRoman(payload.level()) + grp.getColorCloseTag();
            Component tip = plugin.getEnchantTooltipManager().buildWeaponTooltipComponent(entry.snapshot(), player);
            buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.ENCHANTED_BOOK, TextUtil.parse(label)))
                    .width(ITEM_BTN_WIDTH)
                    .tooltip(tip)
                    .action(DialogAction.customClick((v, a) -> {
                        if (a instanceof Player p) {
                            ActionFeedback out = executeApplyBookFromSlot(p, entry);
                            openApplyBookMenu(p, out);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }

        ActionButton back = DialogButtons.backButton(plugin, player, 160, () -> openMain(player, null));
        DialogBase base = DialogBase.builder(Component.text(lm("dialog.enchant_apply_title", player), NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(TextUtil.parse(body.toString()))))
                .build();
        player.showDialog(Dialog.create(b -> {
            if (buttons.isEmpty()) {
                b.empty().base(base).type(DialogType.notice(back));
            } else {
                b.empty().base(base).type(DialogType.multiAction(buttons, back, 2));
            }
        }));
    }

    /*
     * Opens the Extract Enchant menu allowing installed Custom Enchantments to be pulled back as Books.
     */
    private void openExtractMenu(@NotNull Player player, @Nullable ActionFeedback feedback) {
        ItemStack hand = player.getInventory().getItemInMainHand();
        boolean validGear = EnchantTargetCategory.isUpgradeableItem(hand.getType());
        Map<CustomEnchantType, Integer> installed = validGear ? CustomEnchantData.getEnchants(hand) : Map.of();
        List<Map.Entry<CustomEnchantType, Integer>> entries = new ArrayList<>(installed.entrySet());
        String costStr = plugin.getEconomyManager().getPrimaryCurrency().format(manager.getExtractCostMoney());

        StringBuilder body = new StringBuilder();
        appendFeedback(body, feedback);
        if (!validGear) {
            body.append(lm("dialog.enchant_no_gear_held", player));
        } else if (entries.isEmpty()) {
            body.append(lm("dialog.enchant_extract_none", player));
        } else {
            body.append(lm("dialog.enchant_extract_intro", player).replace("<cost>", costStr));
        }

        if (BedrockFormHook.isBedrockPlayer(player)) {
            SimpleForm.Builder fb = SimpleForm.builder()
                    .title(BedrockColorUtil.sanitizeTitleText(lm("dialog.enchant_extract_title", player)))
                    .content(BedrockColorUtil.sanitizeBodyText(body.toString()));
            for (Map.Entry<CustomEnchantType, Integer> e : entries) {
                fb.button(BedrockColorUtil.sanitizeButtonText(e.getKey().getDisplayName() + " "
                        + CustomEnchantData.toRoman(e.getValue())));
            }
            fb.button(BedrockColorUtil.sanitizeButtonText(lm("dialog.back", player)));
            fb.closedOrInvalidResultHandler(() -> openMain(player, null));
            fb.validResultHandler(res -> {
                int idx = res.clickedButtonId();
                if (idx >= 0 && idx < entries.size()) {
                    ActionFeedback out = manager.extractEnchant(player, entries.get(idx).getKey());
                    openExtractMenu(player, out);
                } else {
                    openMain(player, null);
                }
            });
            BedrockFormHook.sendForm(player, fb.build());
            return;
        }

        List<ActionButton> buttons = new ArrayList<>();
        for (Map.Entry<CustomEnchantType, Integer> e : entries) {
            CustomEnchantType type = e.getKey();
            if (type == null) {
                continue;
            }
            int level = e.getValue();
            EnchantGroup grp = type.getGroup();
            String label = grp.getColorTag() + type.getDisplayName() + " " + CustomEnchantData.toRoman(level) + grp.getColorCloseTag();
            String tip = lm("dialog.enchant_tip_extract_btn", player)
                    .replace("<book>", type.getDisplayName() + " " + CustomEnchantData.toRoman(level))
                    .replace("<cost>", costStr);
            buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.GRINDSTONE, TextUtil.parse(label)))
                    .width(ITEM_BTN_WIDTH)
                    .tooltip(TextUtil.parse(tip))
                    .action(DialogAction.customClick((v, a) -> {
                        if (a instanceof Player p) {
                            ActionFeedback out = manager.extractEnchant(p, type);
                            openExtractMenu(p, out);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }

        ActionButton back = DialogButtons.backButton(plugin, player, 160, () -> openMain(player, null));
        DialogBase base = DialogBase.builder(Component.text(lm("dialog.enchant_extract_title", player), NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(TextUtil.parse(body.toString()))))
                .build();
        player.showDialog(Dialog.create(b -> {
            if (buttons.isEmpty()) {
                b.empty().base(base).type(DialogType.notice(back));
            } else {
                b.empty().base(base).type(DialogType.multiAction(buttons, back, 2));
            }
        }));
    }

    /*
     * Represents a snapshot reference to a Custom Enchantment Book in a player's storage slot.
     */
    private record InventoryBookEntry(
            int slotIndex,
            @NotNull ItemStack snapshot,
            @NotNull CustomEnchantData.EnchantBookPayload payload
    ) {
    }

    /*
     * Scans player storage slots for valid Custom Enchantment Books.
     */
    private static @NotNull List<InventoryBookEntry> collectInventoryBooks(@NotNull Player player) {
        List<InventoryBookEntry> list = new ArrayList<>();
        ItemStack[] contents = player.getInventory().getStorageContents();
        for (int i = 0; i < contents.length; i++) {
            ItemStack item = contents[i];
            CustomEnchantData.EnchantBookPayload payload = CustomEnchantData.getEnchantBook(item);
            if (payload != null) {
                list.add(new InventoryBookEntry(i, item.clone(), payload));
            }
        }
        return list;
    }

    /*
     * Applies a clicked inventory Enchantment Book onto the player's held Main-Hand item with slot re-verification.
     */
    private @NotNull ActionFeedback executeApplyBookFromSlot(@NotNull Player player, @NotNull InventoryBookEntry entry) {
        PlayerInventory inv = player.getInventory();
        ItemStack hand = inv.getItemInMainHand();
        if (!EnchantTargetCategory.isUpgradeableItem(hand.getType())) {
            return new ActionFeedback(false, lm("dialog.enchant_fb_hold_item", player));
        }
        ItemStack currentBook = inv.getItem(entry.slotIndex());
        CustomEnchantData.EnchantBookPayload livePayload = CustomEnchantData.getEnchantBook(currentBook);
        if (currentBook == null || livePayload == null
                || livePayload.type() != entry.payload().type()
                || livePayload.level() != entry.payload().level()) {
            return new ActionFeedback(false, lm("dialog.enchant_fb_book_missing", player));
        }

        ApplyBookResult result = manager.applyBookToItem(hand, livePayload);
        return switch (result) {
            case SUCCESS, UPGRADED -> {
                if (currentBook.getAmount() > 1) {
                    currentBook.setAmount(currentBook.getAmount() - 1);
                    inv.setItem(entry.slotIndex(), currentBook);
                } else {
                    inv.setItem(entry.slotIndex(), null);
                }
                inv.setItemInMainHand(hand);
                plugin.getWorthDisplayManager().refreshInventory(player);
                player.playSound(player.getLocation(), Sound.BLOCK_ENCHANTMENT_TABLE_USE, 0.9f, 1.25f);
                String bookName = livePayload.type().getDisplayName() + " " + CustomEnchantData.toRoman(livePayload.level());
                String key = result == ApplyBookResult.UPGRADED
                        ? "dialog.enchant_fb_book_upgraded"
                        : "dialog.enchant_fb_book_applied";
                yield new ActionFeedback(true, lm(key, player).replace("<book>", bookName));
            }
            case UPGRADE_REQUIRED -> new ActionFeedback(false, lm("dialog.enchant_fb_need_upgrade", player));
            case INCOMPATIBLE_TARGET -> new ActionFeedback(false, lm("dialog.enchant_fb_incompatible", player)
                    .replace("<target>", livePayload.type().getTargetLabel(isIndonesian(player))));
            case NO_QUOTA_LEFT -> new ActionFeedback(false, lm("dialog.enchant_fb_quota_full", player));
            case ALREADY_MAX_LEVEL -> new ActionFeedback(false, lm("dialog.enchant_fb_already_max", player));
        };
    }

    /*
     * Appends an optional inline feedback banner at the top of dialog body text.
     */
    private static void appendFeedback(@NotNull StringBuilder body, @Nullable ActionFeedback feedback) {
        if (feedback != null && !feedback.messageMiniMessage().isBlank()) {
            body.append(feedback.messageMiniMessage()).append("\n\n");
        }
    }

    /*
     * Formats an active ForgeEnchantOrder's output name for queue buttons.
     */
    private @NotNull String formatOrderName(@NotNull ForgeEnchantOrder order, @NotNull Player player) {
        if (order.charm()) {
            return lm("dialog.enchant_btn_charm", player);
        }
        CustomEnchantType type = CustomEnchantType.fromId(order.enchantId());
        if (type == null) {
            return order.enchantId();
        }
        return type.getDisplayName() + " " + CustomEnchantData.toRoman(order.enchantLevel());
    }

    /*
     * Formats vanilla forge material requirements as a clean comma-separated string.
     */
    private static @NotNull String formatIngredients(@NotNull List<VanillaIngredient> materials) {
        if (materials.isEmpty()) {
            return "-";
        }
        StringBuilder sb = new StringBuilder();
        for (VanillaIngredient ing : materials) {
            if (!sb.isEmpty()) {
                sb.append(", ");
            }
            sb.append(CustomEnchantManager.formatMaterialDisplay(ing.material())).append(" x").append(ing.amount());
        }
        return sb.toString();
    }

    /*
     * Formats seconds into compact human-readable wait durations (e.g. 5m, 2m 30s).
     */
    private static @NotNull String formatDuration(long seconds) {
        long mins = seconds / 60L;
        long rem = seconds % 60L;
        if (mins > 0L && rem > 0L) {
            return mins + "m " + rem + "s";
        }
        if (mins > 0L) {
            return mins + "m";
        }
        return rem + "s";
    }

    /*
     * Resolves a raw localized string for the viewing player.
     */
    private @NotNull String lm(@NotNull String key, @NotNull Player player) {
        return plugin.getLanguageManager().getRaw(key, player);
    }

    /*
     * Checks whether the player uses Indonesian localization.
     */
    private boolean isIndonesian(@NotNull Player player) {
        return plugin.getLanguageManager().getEffectiveLanguage(player).code().toLowerCase(Locale.ROOT).startsWith("id");
    }
}
