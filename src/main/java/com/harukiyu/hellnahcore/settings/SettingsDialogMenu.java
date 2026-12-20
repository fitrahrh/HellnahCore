package com.harukiyu.hellnahcore.settings;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.database.PlayerData;
import com.harukiyu.hellnahcore.hook.BedrockColorUtil;
import com.harukiyu.hellnahcore.hook.BedrockFormHook;
import com.harukiyu.hellnahcore.permission.RankGroup;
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
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.geysermc.cumulus.form.SimpleForm;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/*
 * Dual-platform /settings preferences hub modeled after ClarityEssentials,
 * using Paper Native Dialog API on Java and Cumulus 7+1 SimpleForm on Bedrock.
 */
public final class SettingsDialogMenu {

    /*
     * Descriptor for a boolean toggle option within a settings category.
     */
    private record ToggleItem(@NotNull String labelKey,
                              @NotNull String tipKey,
                              @NotNull Material icon,
                              @NotNull BooleanSupplier getter,
                              @NotNull Runnable toggler) {
    }

    private final HellnahCore plugin;

    /*
     * Creates the /settings dialog hub presenter bound to HellnahCore.
     */
    public SettingsDialogMenu(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    /*
     * Opens the main /settings category hub for Java or Bedrock players.
     */
    public void openMain(@NotNull Player player) {
        if (BedrockFormHook.isBedrockPlayer(player)) {
            openMainBedrock(player);
        } else {
            openMainJava(player);
        }
    }

    /*
     * Opens the Java Native Dialog /settings category hub.
     */
    private void openMainJava(@NotNull Player player) {
        String title = lm("dialog.settings_title", player);
        String body = lm("dialog.settings_body", player);

        List<ActionButton> buttons = new ArrayList<>();
        buttons.add(catBtn(player, Material.WRITABLE_BOOK, "dialog.settings_cat_chat", "dialog.settings_cat_chat_tip",
                () -> openCategory(player, "chat")));
        buttons.add(catBtn(player, Material.ENDER_EYE, "dialog.settings_cat_privacy", "dialog.settings_cat_privacy_tip",
                () -> openCategory(player, "privacy")));
        buttons.add(catBtn(player, Material.IRON_PICKAXE, "dialog.settings_cat_gameplay", "dialog.settings_cat_gameplay_tip",
                () -> openCategory(player, "gameplay")));
        buttons.add(catBtn(player, Material.IRON_SWORD, "dialog.settings_cat_pvp", "dialog.settings_cat_pvp_tip",
                () -> openCategory(player, "pvp")));
        buttons.add(catBtn(player, Material.BELL, "dialog.settings_cat_notif", "dialog.settings_cat_notif_tip",
                () -> openCategory(player, "notif")));
        buttons.add(catBtn(player, Material.FILLED_MAP, "dialog.settings_cat_sb", "dialog.settings_cat_sb_tip",
                () -> plugin.getScoreboardDialogMenu().open(player, () -> openMain(player))));
        buttons.add(catBtn(player, Material.GOLD_INGOT, "dialog.settings_cat_prefix", "dialog.settings_cat_prefix_tip",
                () -> openPrefixMenu(player)));
        buttons.add(catBtn(player, Material.BOOK, "dialog.settings_cat_lang", "dialog.settings_cat_lang_tip",
                () -> plugin.getLanguageDialogMenu().open(player, () -> openMain(player))));

        DialogBase base = DialogBase.builder(Component.text(title, NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(TextUtil.parse(body))))
                .build();
        ActionButton close = DialogButtons.closeButton(plugin, player, 180);
        Dialog dialog = Dialog.create(b -> b.empty().base(base).type(DialogType.multiAction(buttons, close, 2)));
        player.showDialog(dialog);
    }

    /*
     * Opens the Bedrock 7+1 compliant SimpleForm /settings category hub.
     */
    private void openMainBedrock(@NotNull Player player) {
        SimpleForm.Builder fb = SimpleForm.builder()
                .title(BedrockColorUtil.sanitizeTitleText(lm("dialog.settings_title", player)))
                .content(BedrockColorUtil.sanitizeBodyText(lm("dialog.settings_body", player)))
                .button(BedrockColorUtil.sanitizeButtonText(lm("dialog.settings_cat_chat", player)))
                .button(BedrockColorUtil.sanitizeButtonText(lm("dialog.settings_cat_privacy", player)))
                .button(BedrockColorUtil.sanitizeButtonText(lm("dialog.settings_cat_gameplay", player)))
                .button(BedrockColorUtil.sanitizeButtonText(lm("dialog.settings_cat_pvp", player)))
                .button(BedrockColorUtil.sanitizeButtonText(lm("dialog.settings_cat_notif", player)))
                .button(BedrockColorUtil.sanitizeButtonText(lm("dialog.settings_cat_sb", player)))
                .button(BedrockColorUtil.sanitizeButtonText(lm("dialog.settings_cat_prefix", player)))
                .button(BedrockColorUtil.sanitizeButtonText(lm("dialog.settings_cat_lang", player)))
                .button(BedrockColorUtil.sanitizeButtonText(lm("dialog.close", player)))
                .closedOrInvalidResultHandler(() -> BedrockFormHook.forceCloseScreen(player))
                .validResultHandler(res -> {
                    switch (res.clickedButtonId()) {
                        case 0 -> openCategory(player, "chat");
                        case 1 -> openCategory(player, "privacy");
                        case 2 -> openCategory(player, "gameplay");
                        case 3 -> openCategory(player, "pvp");
                        case 4 -> openCategory(player, "notif");
                        case 5 -> plugin.getScoreboardDialogMenu().open(player, () -> openMain(player));
                        case 6 -> openPrefixMenu(player);
                        case 7 -> plugin.getLanguageDialogMenu().open(player, () -> openMain(player));
                        default -> BedrockFormHook.forceCloseScreen(player);
                    }
                });
        BedrockFormHook.sendForm(player, fb.build());
    }

    /*
     * Opens a specific settings category sub-dialog with live persisted toggle buttons.
     */
    public void openCategory(@NotNull Player player, @NotNull String category) {
        PlayerData data = plugin.getPlayerDataManager().getOrCreate(player);
        String titleKey;
        String bodyKey;
        List<ToggleItem> items = new ArrayList<>();

        switch (category) {
            case "chat" -> {
                titleKey = "dialog.settings_cat_chat";
                bodyKey = "dialog.settings_cat_chat_tip";
                items.add(new ToggleItem("dialog.settings_opt_public_chat", "dialog.settings_opt_public_chat_tip",
                        Material.PAPER, data::isPublicChatEnabled, () -> {
                    data.setPublicChatEnabled(!data.isPublicChatEnabled());
                    saveAndChime(player, data);
                }));
                items.add(new ToggleItem("dialog.settings_opt_pm", "dialog.settings_opt_pm_tip",
                        Material.BOOK, data::isMsgEnabled, () -> {
                    data.setMsgEnabled(!data.isMsgEnabled());
                    saveAndChime(player, data);
                }));
                items.add(new ToggleItem("dialog.settings_opt_join_leave", "dialog.settings_opt_join_leave_tip",
                        Material.OAK_DOOR, data::isJoinLeaveEnabled, () -> {
                    data.setJoinLeaveEnabled(!data.isJoinLeaveEnabled());
                    saveAndChime(player, data);
                }));
                items.add(new ToggleItem("dialog.settings_opt_mentions", "dialog.settings_opt_mentions_tip",
                        Material.BELL, data::isMentionsEnabled, () -> {
                    data.setMentionsEnabled(!data.isMentionsEnabled());
                    saveAndChime(player, data);
                }));
            }
            case "privacy" -> {
                titleKey = "dialog.settings_cat_privacy";
                bodyKey = "dialog.settings_cat_privacy_tip";
                items.add(new ToggleItem("dialog.settings_opt_tpa", "dialog.settings_opt_tpa_tip",
                        Material.ENDER_PEARL, data::isTpaEnabled, () -> {
                    data.setTpaEnabled(!data.isTpaEnabled());
                    saveAndChime(player, data);
                }));
                items.add(new ToggleItem("dialog.settings_opt_auto_tpa", "dialog.settings_opt_auto_tpa_tip",
                        Material.ENDER_EYE, data::isAutoAcceptTpa, () -> {
                    data.setAutoAcceptTpa(!data.isAutoAcceptTpa());
                    saveAndChime(player, data);
                }));
                items.add(new ToggleItem("dialog.settings_opt_pay", "dialog.settings_opt_pay_tip",
                        Material.GOLD_INGOT, data::isAllowPayments, () -> {
                    data.setAllowPayments(!data.isAllowPayments());
                    saveAndChime(player, data);
                }));
            }
            case "gameplay" -> {
                titleKey = "dialog.settings_cat_gameplay";
                bodyKey = "dialog.settings_cat_gameplay_tip";
                items.add(new ToggleItem("dialog.settings_opt_antidrop", "dialog.settings_opt_antidrop_tip",
                        Material.SHIELD, data::isAntiDrop, () -> {
                    data.setAntiDrop(!data.isAntiDrop());
                    saveAndChime(player, data);
                }));
                items.add(new ToggleItem("dialog.settings_opt_antipickup", "dialog.settings_opt_antipickup_tip",
                        Material.HOPPER, data::isAntiPickup, () -> {
                    data.setAntiPickup(!data.isAntiPickup());
                    saveAndChime(player, data);
                }));
                items.add(new ToggleItem("dialog.settings_opt_worth", "dialog.settings_opt_worth_tip",
                        Material.EMERALD, data::isWorthEnabled, () -> {
                    data.setWorthEnabled(!data.isWorthEnabled());
                    saveAndChime(player, data);
                    player.updateInventory();
                }));
                items.add(new ToggleItem("dialog.settings_opt_guild_particles", "dialog.settings_opt_guild_particles_tip",
                        Material.BLAZE_POWDER, data::isGuildParticlesEnabled, () -> {
                    data.setGuildParticlesEnabled(!data.isGuildParticlesEnabled());
                    saveAndChime(player, data);
                }));
            }
            case "pvp" -> {
                titleKey = "dialog.settings_cat_pvp";
                bodyKey = "dialog.settings_cat_pvp_tip";
                items.add(new ToggleItem("dialog.settings_opt_pvp", "dialog.settings_opt_pvp_tip",
                        Material.DIAMOND_SWORD, data::isPvpEnabled, () -> {
                    plugin.getCombatTagManager().togglePvp(player);
                }));
                items.add(new ToggleItem("dialog.settings_opt_pvp_guild", "dialog.settings_opt_pvp_guild_tip",
                        Material.WHITE_BANNER, data::isPvpProtectGuild, () -> {
                    data.setPvpProtectGuild(!data.isPvpProtectGuild());
                    saveAndChime(player, data);
                }));
            }
            default -> {
                titleKey = "dialog.settings_cat_notif";
                bodyKey = "dialog.settings_cat_notif_tip";
                items.add(new ToggleItem("dialog.settings_opt_sounds", "dialog.settings_opt_sounds_tip",
                        Material.NOTE_BLOCK, data::isServerSoundsEnabled, () -> {
                    data.setServerSoundsEnabled(!data.isServerSoundsEnabled());
                    saveAndChime(player, data);
                }));
                items.add(new ToggleItem("dialog.settings_opt_pay_alerts", "dialog.settings_opt_pay_alerts_tip",
                        Material.GOLD_NUGGET, data::isPayAlertsEnabled, () -> {
                    data.setPayAlertsEnabled(!data.isPayAlertsEnabled());
                    saveAndChime(player, data);
                }));
                items.add(new ToggleItem("dialog.settings_opt_bossbar", "dialog.settings_opt_bossbar_tip",
                        Material.BEACON, data::isBoostBossBarEnabled, () -> {
                    data.setBoostBossBarEnabled(!data.isBoostBossBarEnabled());
                    saveAndChime(player, data);
                }));
            }
        }

        if (BedrockFormHook.isBedrockPlayer(player)) {
            openCategoryBedrock(player, category, titleKey, bodyKey, items);
        } else {
            openCategoryJava(player, category, titleKey, bodyKey, items);
        }
    }

    /*
     * Opens a Java Native Dialog category sub-menu with toggle buttons.
     */
    private void openCategoryJava(@NotNull Player player,
                                  @NotNull String category,
                                  @NotNull String titleKey,
                                  @NotNull String bodyKey,
                                  @NotNull List<ToggleItem> items) {
        String onText = lm("dialog.state_on", player);
        String offText = lm("dialog.state_off", player);
        List<ActionButton> buttons = new ArrayList<>();

        for (ToggleItem item : items) {
            boolean state = item.getter().getAsBoolean();
            String name = lm(item.labelKey(), player);
            Component label = SpriteResolver.createButtonLabel(player, item.icon(),
                    TextUtil.parse("<white>" + TextUtil.escape(name) + ": </white>"
                            + (state ? "<#00E676>" + onText + "</#00E676>" : "<#D90429>" + offText + "</#D90429>")));
            buttons.add(ActionButton.builder(label)
                    .width(200)
                    .tooltip(Component.text(lm(item.tipKey(), player), NamedTextColor.GRAY))
                    .action(DialogAction.customClick((v, a) -> {
                        if (a instanceof Player p) {
                            item.toggler().run();
                            openCategory(p, category);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }
        buttons.add(DialogButtons.backButton(plugin, player, 200, () -> openMain(player)));

        DialogBase base = DialogBase.builder(Component.text(lm(titleKey, player), NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(TextUtil.parse("<gray>" + TextUtil.escape(lm(bodyKey, player)) + "</gray>"))))
                .build();
        ActionButton close = DialogButtons.closeButton(plugin, player, 200);
        Dialog dialog = Dialog.create(b -> b.empty().base(base).type(DialogType.multiAction(buttons, close, 1)));
        player.showDialog(dialog);
    }

    /*
     * Opens a Bedrock 7+1 compliant SimpleForm category sub-menu with toggle buttons.
     */
    private void openCategoryBedrock(@NotNull Player player,
                                     @NotNull String category,
                                     @NotNull String titleKey,
                                     @NotNull String bodyKey,
                                     @NotNull List<ToggleItem> items) {
        SimpleForm.Builder fb = SimpleForm.builder()
                .title(BedrockColorUtil.sanitizeTitleText(lm(titleKey, player)))
                .content(BedrockColorUtil.sanitizeBodyText(lm(bodyKey, player)));
        for (ToggleItem item : items) {
            fb.button(BedrockColorUtil.sanitizeToggleButtonText(lm(item.labelKey(), player), item.getter().getAsBoolean()));
        }
        fb.button(BedrockColorUtil.sanitizeButtonText(lm("dialog.back", player)));
        fb.button(BedrockColorUtil.sanitizeButtonText(lm("dialog.close", player)));
        fb.closedOrInvalidResultHandler(() -> BedrockFormHook.forceCloseScreen(player));
        fb.validResultHandler(res -> {
            int idx = res.clickedButtonId();
            if (idx >= 0 && idx < items.size()) {
                items.get(idx).toggler().run();
                openCategory(player, category);
            } else if (idx == items.size()) {
                openMain(player);
            } else {
                BedrockFormHook.forceCloseScreen(player);
            }
        });
        BedrockFormHook.sendForm(player, fb.build());
    }

    /*
     * Opens the cosmetic Rank Prefix switcher menu for Java or Bedrock players.
     */
    public void openPrefixMenu(@NotNull Player player) {
        if (BedrockFormHook.isBedrockPlayer(player)) {
            openPrefixMenuBedrock(player);
        } else {
            openPrefixMenuJava(player);
        }
    }

    /*
     * Opens the Java Native Dialog Rank Prefix switcher allowing players to select unlocked rank prefixes
     * without changing actual LuckPerms permissions.
     */
    private void openPrefixMenuJava(@NotNull Player player) {
        PlayerData data = plugin.getPlayerDataManager().getOrCreate(player);
        RankGroup actualRank = plugin.getPermissionService().resolveHighestGroup(player);
        String activeId = plugin.getPermissionService().getEffectiveDisplayPrefixId(player, data);
        String autoLabel = lm("dialog.settings_prefix_auto", player);
        String activeWord = lm("dialog.settings_prefix_active", player);
        String unlockedWord = lm("dialog.settings_prefix_unlocked", player);
        String lockedWord = lm("dialog.settings_prefix_locked", player);

        String currentLabel;
        if ("auto".equalsIgnoreCase(activeId)) {
            currentLabel = autoLabel;
        } else {
            RankGroup activeGroup = RankGroup.fromName(activeId);
            currentLabel = activeGroup != null ? activeGroup.getDisplayName() : actualRank.getDisplayName();
        }

        Component body = TextUtil.parse(lm("dialog.settings_prefix_body", player),
                Placeholder.unparsed("current", currentLabel),
                Placeholder.unparsed("rank", actualRank.getDisplayName()));

        List<ActionButton> buttons = new ArrayList<>();
        boolean autoActive = "auto".equalsIgnoreCase(activeId);
        Component autoBtnLabel = TextUtil.parse((autoActive ? "<#00E676>●</#00E676> " : "")
                + "<white>" + TextUtil.escape(autoLabel) + "</white>");
        String autoPreview = actualRank.getPrefix() + " " + actualRank.getNameColorTag()
                + TextUtil.escape(player.getName()) + actualRank.getNameColorCloseTag();
        Component autoTooltip = TextUtil.parse(lm("dialog.settings_prefix_tooltip", player),
                Placeholder.parsed("preview", autoPreview),
                Placeholder.unparsed("status", autoActive ? activeWord : unlockedWord));

        buttons.add(ActionButton.builder(autoBtnLabel)
                .width(135)
                .tooltip(autoTooltip)
                .action(DialogAction.customClick((v, a) -> {
                    if (a instanceof Player p) {
                        applyDisplayPrefix(p, "auto");
                        openPrefixMenuJava(p);
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());

        for (RankGroup rank : RankGroup.values()) {
            boolean unlocked = plugin.getPermissionService().isDisplayPrefixUnlocked(player, rank);
            boolean active = rank.getGroupName().equalsIgnoreCase(activeId);

            String rawLabel = unlocked
                    ? rank.getPrefix()
                    : "<gray>" + TextUtil.escape(rank.getDisplayName()) + " (" + TextUtil.escape(lockedWord) + ")</gray>";
            Component label = TextUtil.parse((active ? "<#00E676>●</#00E676> " : "") + rawLabel);
            String preview = rank.getPrefix() + " " + rank.getNameColorTag()
                    + TextUtil.escape(player.getName()) + rank.getNameColorCloseTag();
            String stateWord = active ? activeWord : (unlocked ? unlockedWord : lockedWord);
            Component tooltip = TextUtil.parse(lm("dialog.settings_prefix_tooltip", player),
                    Placeholder.parsed("preview", preview),
                    Placeholder.unparsed("status", stateWord));

            buttons.add(ActionButton.builder(label)
                    .width(135)
                    .tooltip(tooltip)
                    .action(DialogAction.customClick((v, a) -> {
                        if (a instanceof Player p) {
                            if (!plugin.getPermissionService().isDisplayPrefixUnlocked(p, rank)) {
                                plugin.getMessageService().sendKey(p, "settings.prefix_locked",
                                        Placeholder.unparsed("rank", rank.getDisplayName()));
                                openPrefixMenuJava(p);
                                return;
                            }
                            applyDisplayPrefix(p, rank.getGroupName());
                            openPrefixMenuJava(p);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }

        buttons.add(DialogButtons.backButton(plugin, player, 135, () -> openMain(player)));

        DialogBase base = DialogBase.builder(Component.text(lm("dialog.settings_prefix_title", player), NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(body)))
                .build();
        ActionButton close = DialogButtons.closeButton(plugin, player, 135);
        Dialog dialog = Dialog.create(b -> b.empty().base(base).type(DialogType.multiAction(buttons, close, 3)));
        player.showDialog(dialog);
    }

    /*
     * Opens the Bedrock 7+1 compliant SimpleForm Rank Prefix switcher.
     */
    private void openPrefixMenuBedrock(@NotNull Player player) {
        PlayerData data = plugin.getPlayerDataManager().getOrCreate(player);
        RankGroup actualRank = plugin.getPermissionService().resolveHighestGroup(player);
        String activeId = plugin.getPermissionService().getEffectiveDisplayPrefixId(player, data);
        String autoLabel = lm("dialog.settings_prefix_auto", player);
        String activeWord = lm("dialog.settings_prefix_active", player);
        String lockedWord = lm("dialog.settings_prefix_locked", player);

        String currentLabel;
        if ("auto".equalsIgnoreCase(activeId)) {
            currentLabel = autoLabel;
        } else {
            RankGroup activeGroup = RankGroup.fromName(activeId);
            currentLabel = activeGroup != null ? activeGroup.getDisplayName() : actualRank.getDisplayName();
        }

        String rawBody = lm("dialog.settings_prefix_body", player)
                .replace("<current>", currentLabel)
                .replace("<rank>", actualRank.getDisplayName());

        RankGroup[] ranks = RankGroup.values();
        SimpleForm.Builder fb = SimpleForm.builder()
                .title(BedrockColorUtil.sanitizeTitleText(lm("dialog.settings_prefix_title", player)))
                .content(BedrockColorUtil.sanitizeBodyText(rawBody));

        boolean autoActive = "auto".equalsIgnoreCase(activeId);
        fb.button(BedrockColorUtil.sanitizeButtonText(autoLabel + (autoActive ? " (" + activeWord + ")" : "")));
        for (RankGroup rank : ranks) {
            boolean unlocked = plugin.getPermissionService().isDisplayPrefixUnlocked(player, rank);
            boolean active = rank.getGroupName().equalsIgnoreCase(activeId);
            String status = active ? " (" + activeWord + ")" : (unlocked ? "" : " (" + lockedWord + ")");
            fb.button(BedrockColorUtil.sanitizeButtonText(rank.getDisplayName() + status));
        }
        fb.button(BedrockColorUtil.sanitizeButtonText(lm("dialog.back", player)));
        fb.closedOrInvalidResultHandler(() -> BedrockFormHook.forceCloseScreen(player));
        fb.validResultHandler(res -> {
            int idx = res.clickedButtonId();
            if (idx == 0) {
                applyDisplayPrefix(player, "auto");
                openPrefixMenuBedrock(player);
                return;
            }
            int rankIdx = idx - 1;
            if (rankIdx >= 0 && rankIdx < ranks.length) {
                RankGroup chosen = ranks[rankIdx];
                if (!plugin.getPermissionService().isDisplayPrefixUnlocked(player, chosen)) {
                    plugin.getMessageService().sendKey(player, "settings.prefix_locked",
                            Placeholder.unparsed("rank", chosen.getDisplayName()));
                    openPrefixMenuBedrock(player);
                    return;
                }
                applyDisplayPrefix(player, chosen.getGroupName());
                openPrefixMenuBedrock(player);
            } else {
                openMain(player);
            }
        });
        BedrockFormHook.sendForm(player, fb.build());
    }

    /*
     * Saves the player's chosen cosmetic display prefix and immediately refreshes Tab, Nametag, and Scoreboard.
     */
    private void applyDisplayPrefix(@NotNull Player player, @NotNull String prefixId) {
        PlayerData data = plugin.getPlayerDataManager().getOrCreate(player);
        data.setSelectedDisplayPrefix(prefixId);
        saveAndChime(player, data);
        plugin.getTabNametagManager().updatePlayer(player);
        plugin.getScoreboardManager().updatePlayer(player);
    }

    /*
     * Creates a category navigation ActionButton with sprite icon and localized tooltip.
     */
    private @NotNull ActionButton catBtn(@NotNull Player player,
                                         @NotNull Material icon,
                                         @NotNull String labelKey,
                                         @NotNull String tipKey,
                                         @NotNull Runnable action) {
        Component label = SpriteResolver.createButtonLabel(player, icon,
                Component.text(lm(labelKey, player), NamedTextColor.WHITE));
        return ActionButton.builder(label)
                .width(180)
                .tooltip(Component.text(lm(tipKey, player), NamedTextColor.GRAY))
                .action(DialogAction.customClick((v, a) -> {
                    if (a instanceof Player) {
                        action.run();
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build();
    }

    /*
     * Persists updated PlayerData asynchronously and plays a soft UI click sound if enabled.
     */
    private void saveAndChime(@NotNull Player player, @NotNull PlayerData data) {
        plugin.getPlayerDataManager().saveAsync(data);
        if (data.isServerSoundsEnabled()) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
        }
    }

    /*
     * Shorthand helper to retrieve a localized string for the player.
     */
    private @NotNull String lm(@NotNull String key, @NotNull Player player) {
        return plugin.getLanguageManager().getRaw(key, player);
    }
}
