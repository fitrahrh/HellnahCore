package com.harukiyu.hellnahcore.home;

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
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.input.TextDialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.geysermc.cumulus.form.CustomForm;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.cumulus.util.FormImage;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/*
 * Dual-platform Survival Home Management UI using Paper Native Dialog API (6-column Java grid)
 * and Cumulus 7+1 SimpleForm/CustomForm (Bedrock) with zero Chest Inventory GUI.
 */
public final class HomeDialogMenu {

    private static final int GRID_BTN_WIDTH = 52;

    private static final List<Material> ICON_PALETTE = List.of(
            Material.RED_BED, Material.BLUE_BED, Material.GREEN_BED, Material.YELLOW_BED, Material.PURPLE_BED, Material.CYAN_BED,
            Material.GRASS_BLOCK, Material.OAK_SAPLING, Material.CHERRY_SAPLING, Material.BEACON, Material.ENDER_PEARL, Material.COMPASS,
            Material.CRAFTING_TABLE, Material.CHEST, Material.BARREL, Material.ENDER_CHEST, Material.ANVIL, Material.ENCHANTING_TABLE,
            Material.DIAMOND, Material.EMERALD, Material.NETHER_STAR, Material.AMETHYST_SHARD, Material.NETHERITE_SWORD, Material.LANTERN
    );

    private final HellnahCore plugin;
    private final HomeManager homeManager;

    /*
     * Creates the Home UI menu bound to HellnahCore and HomeManager.
     */
    public HomeDialogMenu(@NotNull HellnahCore plugin, @NotNull HomeManager homeManager) {
        this.plugin = plugin;
        this.homeManager = homeManager;
    }

    /*
     * Opens the main Home grid dialog (Java 6-column Native Dialog or Bedrock 7+1 SimpleForm).
     */
    public void openMain(@NotNull Player player) {
        if (BedrockFormHook.isBedrockPlayer(player)) {
            openBedrockMain(player);
            return;
        }
        Collection<Home> homes = homeManager.getHomes(player.getUniqueId());
        int max = homeManager.getMaxHomes(player.getUniqueId());
        int used = homes.size();

        Component body = TextUtil.parse(plugin.getLanguageManager().getRaw("dialog.home_body", player),
                Placeholder.unparsed("current", String.valueOf(used)),
                Placeholder.unparsed("max", String.valueOf(max)));

        List<DialogBody> bodies = List.of(
                DialogBody.item(new ItemStack(Material.RED_BED)).showDecorations(false).showTooltip(false).build(),
                DialogBody.plainMessage(body)
        );

        List<ActionButton> buttons = new ArrayList<>();
        String manageTip = plugin.getLanguageManager().getRaw("dialog.home_click_manage", player);
        for (Home home : homes) {
            buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, home.getIconMaterial(),
                            Component.text(home.getName(), NamedTextColor.WHITE)))
                    .tooltip(Component.text(home.getWorldName() + " (" + home.getFormattedCoordinates() + ") - " + manageTip, NamedTextColor.GRAY))
                    .width(GRID_BTN_WIDTH)
                    .action(DialogAction.customClick((view, audience) -> {
                        if (audience instanceof Player p) {
                            openManageHome(p, home);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }

        int freeSlots = Math.max(0, max - used);
        int showNew = Math.min(freeSlots, 6);
        String newLabel = plugin.getLanguageManager().getRaw("dialog.home_new", player);
        String newTip = plugin.getLanguageManager().getRaw("dialog.home_new_tip", player);
        for (int i = 0; i < showNew; i++) {
            buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.WHITE_BED,
                            Component.text(newLabel, NamedTextColor.GREEN)))
                    .tooltip(Component.text(newTip, NamedTextColor.GRAY))
                    .width(GRID_BTN_WIDTH)
                    .action(DialogAction.customClick((view, audience) -> {
                        if (audience instanceof Player p) {
                            openCreateInput(p);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }

        int occupied = used + showNew;
        int targetTotal = Math.max(6, ((occupied + 5) / 6) * 6);
        String lockedLabel = plugin.getLanguageManager().getRaw("dialog.locked_tag", player);
        String lockedTip = plugin.getLanguageManager().getRaw("dialog.home_locked_tip", player);
        for (int i = occupied; i < targetTotal; i++) {
            buttons.add(ActionButton.builder(Component.text(lockedLabel, NamedTextColor.GRAY))
                    .tooltip(Component.text(lockedTip, NamedTextColor.GRAY))
                    .width(GRID_BTN_WIDTH)
                    .action(DialogAction.customClick((view, audience) -> {
                        if (audience instanceof Player p) {
                            DialogButtons.showNotice(plugin, p,
                                    plugin.getLanguageManager().getRaw("dialog.home_limit_title", p),
                                    plugin.getLanguageManager().getRaw("dialog.home_limit_body", p)
                                            .replace("<max>", String.valueOf(max)),
                                    () -> openMain(p));
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }

        String title = plugin.getLanguageManager().getRaw("dialog.home_title", player);
        Dialog dialog = Dialog.create(b -> b.empty()
                .base(DialogBase.builder(Component.text(title, NamedTextColor.WHITE))
                        .canCloseWithEscape(true)
                        .pause(false)
                        .afterAction(DialogBase.DialogAfterAction.NONE)
                        .body(bodies)
                        .build())
                .type(DialogType.multiAction(buttons, DialogButtons.closeButton(plugin, player, 140), 6)));
        player.showDialog(dialog);
    }

    /*
     * Opens the Create Home TextDialogInput (Java) or CustomForm (Bedrock).
     */
    public void openCreateInput(@NotNull Player player) {
        if (BedrockFormHook.isBedrockPlayer(player)) {
            openBedrockCreate(player);
            return;
        }
        TextDialogInput input = DialogInput.text("home_name",
                        Component.text(plugin.getLanguageManager().getRaw("dialog.home_input_name", player), NamedTextColor.WHITE))
                .initial("home")
                .maxLength(16)
                .build();
        ActionButton saveBtn = ActionButton.builder(Component.text(plugin.getLanguageManager().getRaw("dialog.home_btn_save", player), NamedTextColor.GREEN))
                .width(140)
                .tooltip(Component.text(plugin.getLanguageManager().getRaw("dialog.home_new_tip", player), NamedTextColor.GRAY))
                .action(DialogAction.customClick((view, audience) -> {
                    if (audience instanceof Player p) {
                        String name = view.getText("home_name");
                        if (name == null || name.isBlank()) {
                            DialogButtons.showNotice(plugin, p,
                                    plugin.getLanguageManager().getRaw("dialog.home_invalid_title", p),
                                    plugin.getLanguageManager().getRaw("dialog.home_invalid_body", p),
                                    () -> openCreateInput(p));
                            return;
                        }
                        HomeManager.SetResult res = homeManager.setHome(p, name.trim());
                        switch (res) {
                            case SUCCESS -> openMain(p);
                            case LIMIT_REACHED -> DialogButtons.showNotice(plugin, p,
                                    plugin.getLanguageManager().getRaw("dialog.home_limit_title", p),
                                    plugin.getLanguageManager().getRaw("dialog.home_limit_body", p)
                                            .replace("<max>", String.valueOf(homeManager.getMaxHomes(p.getUniqueId()))),
                                    () -> openMain(p));
                            case INVALID_NAME -> DialogButtons.showNotice(plugin, p,
                                    plugin.getLanguageManager().getRaw("dialog.home_invalid_title", p),
                                    plugin.getLanguageManager().getRaw("dialog.home_invalid_body", p),
                                    () -> openCreateInput(p));
                        }
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build();
        ActionButton cancelBtn = DialogButtons.backButton(plugin, player, 140, () -> openMain(player));
        Dialog dialog = Dialog.create(b -> b.empty()
                .base(DialogBase.builder(Component.text(plugin.getLanguageManager().getRaw("dialog.home_create_title", player), NamedTextColor.WHITE))
                        .canCloseWithEscape(true)
                        .pause(false)
                        .afterAction(DialogBase.DialogAfterAction.NONE)
                        .inputs(List.of(input))
                        .build())
                .type(DialogType.confirmation(saveBtn, cancelBtn)));
        player.showDialog(dialog);
    }

    /*
     * Opens the per-home management dialog (Teleport, Update Location, Change Icon, Rename, Delete).
     */
    private void openManageHome(@NotNull Player player, @NotNull Home home) {
        List<DialogBody> bodies = List.of(
                DialogBody.item(new ItemStack(home.getIconMaterial())).showDecorations(false).showTooltip(false).build(),
                DialogBody.plainMessage(Component.text(home.getWorldName() + " (" + home.getFormattedCoordinates() + ")", NamedTextColor.GRAY))
        );
        List<ActionButton> buttons = List.of(
                ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.ENDER_PEARL,
                                Component.text(plugin.getLanguageManager().getRaw("dialog.home_btn_tp", player), NamedTextColor.GREEN)))
                        .width(145)
                        .tooltip(Component.text(plugin.getLanguageManager().getRaw("dialog.home_btn_tp_tip", player), NamedTextColor.GRAY))
                        .action(DialogAction.customClick((view, audience) -> {
                            if (audience instanceof Player p) {
                                BedrockFormHook.forceCloseScreen(p);
                                homeManager.teleportToHome(p, home.getName());
                            }
                        }, DialogButtons.CALLBACK_OPTIONS))
                        .build(),
                ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.COMPASS,
                                Component.text(plugin.getLanguageManager().getRaw("dialog.home_btn_update", player), NamedTextColor.WHITE)))
                        .width(145)
                        .tooltip(Component.text(plugin.getLanguageManager().getRaw("dialog.home_btn_update_tip", player), NamedTextColor.GRAY))
                        .action(DialogAction.customClick((view, audience) -> {
                            if (audience instanceof Player p) {
                                homeManager.setHome(p, home.getName());
                                openMain(p);
                            }
                        }, DialogButtons.CALLBACK_OPTIONS))
                        .build(),
                ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.ITEM_FRAME,
                                Component.text(plugin.getLanguageManager().getRaw("dialog.home_btn_icon", player), NamedTextColor.WHITE)))
                        .width(145)
                        .tooltip(Component.text(plugin.getLanguageManager().getRaw("dialog.home_btn_icon_tip", player), NamedTextColor.GRAY))
                        .action(DialogAction.customClick((view, audience) -> {
                            if (audience instanceof Player p) {
                                openIconSelect(p, home);
                            }
                        }, DialogButtons.CALLBACK_OPTIONS))
                        .build(),
                ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.NAME_TAG,
                                Component.text(plugin.getLanguageManager().getRaw("dialog.home_btn_rename", player), NamedTextColor.WHITE)))
                        .width(145)
                        .tooltip(Component.text(plugin.getLanguageManager().getRaw("dialog.home_btn_rename_tip", player), NamedTextColor.GRAY))
                        .action(DialogAction.customClick((view, audience) -> {
                            if (audience instanceof Player p) {
                                openRenameInput(p, home);
                            }
                        }, DialogButtons.CALLBACK_OPTIONS))
                        .build(),
                ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.BARRIER,
                                Component.text(plugin.getLanguageManager().getRaw("dialog.home_btn_delete", player), NamedTextColor.RED)))
                        .width(145)
                        .tooltip(Component.text(plugin.getLanguageManager().getRaw("dialog.home_btn_delete_tip", player), NamedTextColor.GRAY))
                        .action(DialogAction.customClick((view, audience) -> {
                            if (audience instanceof Player p) {
                                openConfirmDelete(p, home);
                            }
                        }, DialogButtons.CALLBACK_OPTIONS))
                        .build(),
                DialogButtons.backButton(plugin, player, 145, () -> openMain(player))
        );
        Dialog dialog = Dialog.create(b -> b.empty()
                .base(DialogBase.builder(Component.text(home.getName(), NamedTextColor.WHITE))
                        .canCloseWithEscape(true)
                        .pause(false)
                        .afterAction(DialogBase.DialogAfterAction.NONE)
                        .body(bodies)
                        .build())
                .type(DialogType.multiAction(buttons, DialogButtons.closeButton(plugin, player, 140), 2)));
        player.showDialog(dialog);
    }

    /*
     * Opens the 6-column vanilla icon selector palette for a home.
     */
    private void openIconSelect(@NotNull Player player, @NotNull Home home) {
        List<ActionButton> buttons = new ArrayList<>();
        for (Material mat : ICON_PALETTE) {
            buttons.add(ActionButton.builder(SpriteResolver.renderItemSprite(player, mat))
                    .tooltip(Component.text(SpriteResolver.formatMaterialName(mat), NamedTextColor.YELLOW))
                    .width(GRID_BTN_WIDTH)
                    .action(DialogAction.customClick((view, audience) -> {
                        if (audience instanceof Player p) {
                            homeManager.setIcon(p, home, mat.name());
                            openMain(p);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }
        buttons.add(DialogButtons.backButton(plugin, player, GRID_BTN_WIDTH, () -> openManageHome(player, home)));
        Dialog dialog = Dialog.create(b -> b.empty()
                .base(DialogBase.builder(Component.text("Select Home Icon", NamedTextColor.WHITE))
                        .canCloseWithEscape(true)
                        .pause(false)
                        .afterAction(DialogBase.DialogAfterAction.NONE)
                        .build())
                .type(DialogType.multiAction(buttons, DialogButtons.closeButton(plugin, player, 140), 6)));
        player.showDialog(dialog);
    }

    /*
     * Opens the Rename Home TextDialogInput dialog.
     */
    private void openRenameInput(@NotNull Player player, @NotNull Home home) {
        TextDialogInput input = DialogInput.text("new_home_name", Component.text("New Home Name", NamedTextColor.WHITE))
                .initial(home.getName())
                .maxLength(16)
                .build();
        ActionButton confirm = ActionButton.builder(Component.text("Rename", NamedTextColor.GREEN))
                .width(140)
                .tooltip(Component.text("Apply new name", NamedTextColor.GRAY))
                .action(DialogAction.customClick((view, audience) -> {
                    if (audience instanceof Player p) {
                        String next = view.getText("new_home_name");
                        if (next == null || next.isBlank()) {
                            openManageHome(p, home);
                            return;
                        }
                        HomeManager.RenameResult res = homeManager.renameHome(p, home, next.trim());
                        if (res == HomeManager.RenameResult.SUCCESS) {
                            openMain(p);
                        } else {
                            DialogButtons.showNotice(plugin, p, "Rename Failed",
                                    "<red>Name is invalid or already exists.</red>", () -> openRenameInput(p, home));
                        }
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build();
        ActionButton cancel = DialogButtons.backButton(plugin, player, 140, () -> openManageHome(player, home));
        Dialog dialog = Dialog.create(b -> b.empty()
                .base(DialogBase.builder(Component.text("Rename Home", NamedTextColor.WHITE))
                        .canCloseWithEscape(true)
                        .pause(false)
                        .afterAction(DialogBase.DialogAfterAction.NONE)
                        .inputs(List.of(input))
                        .build())
                .type(DialogType.confirmation(confirm, cancel)));
        player.showDialog(dialog);
    }

    /*
     * Opens a destructive confirmation dialog before deleting a home.
     */
    private void openConfirmDelete(@NotNull Player player, @NotNull Home home) {
        Component body = TextUtil.parse("<gray>Are you sure you want to delete home <white>"
                + TextUtil.escape(home.getName()) + "</white>?</gray>\n\n<red>This action cannot be undone!</red>");
        ActionButton deleteBtn = ActionButton.builder(Component.text("Delete", NamedTextColor.RED))
                .width(140)
                .tooltip(Component.text("Permanently remove this home", NamedTextColor.GRAY))
                .action(DialogAction.customClick((view, audience) -> {
                    if (audience instanceof Player p) {
                        homeManager.deleteHome(p, home.getName());
                        openMain(p);
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build();
        ActionButton cancelBtn = DialogButtons.backButton(plugin, player, 140, () -> openManageHome(player, home));
        Dialog dialog = Dialog.create(b -> b.empty()
                .base(DialogBase.builder(Component.text("Confirm Delete Home", NamedTextColor.WHITE))
                        .canCloseWithEscape(true)
                        .pause(false)
                        .afterAction(DialogBase.DialogAfterAction.NONE)
                        .body(List.of(DialogBody.plainMessage(body)))
                        .build())
                .type(DialogType.confirmation(deleteBtn, cancelBtn)));
        player.showDialog(dialog);
    }

    /*
     * Opens the Bedrock 7+1 compliant SimpleForm home list.
     */
    private void openBedrockMain(@NotNull Player player) {
        List<Home> list = new ArrayList<>(homeManager.getHomes(player.getUniqueId()));
        int max = homeManager.getMaxHomes(player.getUniqueId());
        Component bodyComp = TextUtil.parse(plugin.getLanguageManager().getRaw("dialog.home_body", player),
                Placeholder.unparsed("current", String.valueOf(list.size())),
                Placeholder.unparsed("max", String.valueOf(max)));

        SimpleForm.Builder fb = SimpleForm.builder()
                .title(BedrockColorUtil.sanitizeTitleText(plugin.getLanguageManager().getRaw("dialog.home_title", player)))
                .content(BedrockColorUtil.sanitizeBodyText(BedrockColorUtil.toBedrockText(bodyComp)));

        for (Home h : list) {
            fb.button(BedrockColorUtil.sanitizeButtonText(h.getName()),
                    FormImage.Type.URL, BedrockColorUtil.materialTexture(h.getIconMaterial()));
        }
        boolean canAdd = list.size() < max;
        if (canAdd) {
            fb.button(BedrockColorUtil.sanitizeButtonText(plugin.getLanguageManager().getRaw("dialog.home_create_title", player)),
                    FormImage.Type.URL, BedrockColorUtil.itemTexture("bed"));
        }
        fb.button(BedrockColorUtil.sanitizeButtonText(plugin.getLanguageManager().getRaw("dialog.close", player)));
        fb.closedOrInvalidResultHandler(() -> BedrockFormHook.forceCloseScreen(player));
        fb.validResultHandler(res -> {
            int idx = res.clickedButtonId();
            if (idx >= 0 && idx < list.size()) {
                openBedrockManage(player, list.get(idx));
            } else if (canAdd && idx == list.size()) {
                openBedrockCreate(player);
            } else {
                BedrockFormHook.forceCloseScreen(player);
            }
        });
        BedrockFormHook.sendForm(player, fb.build());
    }

    /*
     * Opens the Bedrock 7+1 SimpleForm manage submenu for a selected home.
     */
    private void openBedrockManage(@NotNull Player player, @NotNull Home home) {
        String content = BedrockColorUtil.sanitizeBodyText("§7World: §f" + home.getWorldName()
                + "\n§7Coords: §f" + home.getFormattedCoordinates());
        SimpleForm form = SimpleForm.builder()
                .title(BedrockColorUtil.sanitizeTitleText(home.getName()))
                .content(content)
                .button(BedrockColorUtil.sanitizeButtonText(plugin.getLanguageManager().getRaw("dialog.home_btn_tp", player)), FormImage.Type.URL, BedrockColorUtil.itemTexture("ender_pearl"))
                .button(BedrockColorUtil.sanitizeButtonText(plugin.getLanguageManager().getRaw("dialog.home_btn_update", player)), FormImage.Type.URL, BedrockColorUtil.itemTexture("compass"))
                .button(BedrockColorUtil.sanitizeButtonText(plugin.getLanguageManager().getRaw("dialog.home_btn_delete", player)), FormImage.Type.URL, BedrockColorUtil.itemTexture("barrier"))
                .button(BedrockColorUtil.sanitizeButtonText(plugin.getLanguageManager().getRaw("dialog.back", player)))
                .closedOrInvalidResultHandler(() -> BedrockFormHook.forceCloseScreen(player))
                .validResultHandler(res -> {
                    switch (res.clickedButtonId()) {
                        case 0 -> {
                            BedrockFormHook.forceCloseScreen(player);
                            homeManager.teleportToHome(player, home.getName());
                        }
                        case 1 -> {
                            homeManager.setHome(player, home.getName());
                            openBedrockMain(player);
                        }
                        case 2 -> {
                            homeManager.deleteHome(player, home.getName());
                            openBedrockMain(player);
                        }
                        default -> openBedrockMain(player);
                    }
                })
                .build();
        BedrockFormHook.sendForm(player, form);
    }

    /*
     * Opens the Bedrock 7+1 sanitized CustomForm for creating a new home.
     */
    private void openBedrockCreate(@NotNull Player player) {
        CustomForm form = CustomForm.builder()
                .title(BedrockColorUtil.sanitizeTitleText(plugin.getLanguageManager().getRaw("dialog.home_create_title", player)))
                .input(BedrockColorUtil.sanitizeBodyText(plugin.getLanguageManager().getRaw("dialog.home_input_name", player)), "home")
                .closedOrInvalidResultHandler(() -> BedrockFormHook.forceCloseScreen(player))
                .validResultHandler(res -> {
                    String name = res.asInput(0);
                    if (name != null && !name.isBlank()) {
                        HomeManager.SetResult r = homeManager.setHome(player, name.trim());
                        switch (r) {
                            case SUCCESS -> plugin.getMessageService().sendKey(player, "home.saved",
                                    Placeholder.unparsed("home", name.trim()));
                            case LIMIT_REACHED -> plugin.getMessageService().sendKey(player, "home.limit_reached",
                                    Placeholder.unparsed("limit", String.valueOf(homeManager.getMaxHomes(player.getUniqueId()))));
                            case INVALID_NAME -> plugin.getMessageService().sendKey(player, "home.invalid_name");
                        }
                    }
                    openBedrockMain(player);
                })
                .build();
        BedrockFormHook.sendForm(player, form);
    }
}
