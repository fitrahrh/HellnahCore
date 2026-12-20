package com.harukiyu.hellnahcore.shop;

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
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.geysermc.cumulus.form.CustomForm;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.cumulus.util.FormImage;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/*
 * Dual-platform Survival Shop interface using Paper Native Dialog API (Java)
 * and Cumulus 7+1 Forms (Bedrock) with category navigation, search, pagination,
 * quick Buy/Sell buttons, and live Shop Boost pricing.
 */
public final class ShopDialogMenu {

    private static final int ITEMS_PER_PAGE = 12;

    private final HellnahCore plugin;

    /*
     * Constructs the shop menu presenter bound to HellnahCore.
     */
    public ShopDialogMenu(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    /*
     * Opens the main shop category hub for Java or Bedrock players.
     */
    public void openMainMenu(@NotNull Player player) {
        if (!plugin.getShopManager().isEnabled()) {
            plugin.getMessageService().sendStatus(player, com.harukiyu.hellnahcore.message.MessageStatus.WARNING,
                    "The server shop is currently disabled.");
            return;
        }
        if (BedrockFormHook.isBedrockPlayer(player)) {
            openBedrockMain(player);
        } else {
            openJavaMain(player);
        }
    }

    /*
     * Opens the Paper Native Dialog main shop menu with 2-column categories and live search input.
     */
    private void openJavaMain(@NotNull Player player) {
        CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
        double bal = plugin.getEconomyManager().getBalance(player.getUniqueId(), primary.id());
        double boost = plugin.getShopBoostManager().getEffectiveMultiplier(player.getUniqueId(), "all");

        String title = plugin.getLanguageManager().getRaw("dialog.shop_title", player);
        String bodyRaw = plugin.getLanguageManager().getRaw("dialog.shop_body", player);
        Component bodyComp = TextUtil.parse(bodyRaw,
                Placeholder.unparsed("balance", primary.format(bal)),
                Placeholder.unparsed("boost", ShopBoostManager.formatMult(boost)));

        boolean id = isIndonesian(player);
        List<ActionButton> buttons = new ArrayList<>();
        buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.COMPASS,
                        Component.text("Search Items", NamedTextColor.AQUA)))
                .width(180)
                .tooltip(Component.text(id ? "Cari item di seluruh kategori toko" : "Search across all shop categories", NamedTextColor.GRAY))
                .action(DialogAction.customClick((view, audience) -> {
                    if (audience instanceof Player p) {
                        String query = view.getText("search_query");
                        if (query == null || query.isBlank()) {
                            openJavaMain(p);
                        } else {
                            openJavaSearchResults(p, query.trim());
                        }
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());

        buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.GOLD_INGOT,
                        Component.text("Sell All Inventory", NamedTextColor.GREEN)))
                .width(180)
                .tooltip(Component.text(id ? "Jual semua item yang bisa dijual di inventaris" : "Sell all sellable items in your inventory", NamedTextColor.GRAY))
                .action(DialogAction.customClick((view, audience) -> {
                    if (audience instanceof Player p) {
                        plugin.getShopManager().sellAll(p);
                        openJavaMain(p);
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());

        for (ShopCategory cat : plugin.getShopManager().getCategories()) {
            Material icon = Material.matchMaterial(cat.icon());
            Component label = SpriteResolver.createButtonLabel(player, icon != null ? icon : Material.CHEST,
                    Component.text(cat.getEnglishName(), NamedTextColor.WHITE));
            String localizedDesc = cat.getLocalizedDescription(id);
            Component tip = Component.text(localizedDesc.isEmpty() ? (cat.items().size() + " items") : localizedDesc,
                    NamedTextColor.GRAY);
            buttons.add(ActionButton.builder(label)
                    .width(180)
                    .tooltip(tip)
                    .action(DialogAction.customClick((view, audience) -> {
                        if (audience instanceof Player p) {
                            openJavaCategory(p, cat, 0);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }

        DialogBase base = DialogBase.builder(Component.text(title, NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(bodyComp)))
                .inputs(List.of(DialogInput.text("search_query", Component.text("Search Item", NamedTextColor.GRAY))
                        .maxLength(32)
                        .build()))
                .build();

        ActionButton close = DialogButtons.closeButton(plugin, player, 180);
        Dialog dialog = Dialog.create(b -> b.empty().base(base).type(DialogType.multiAction(buttons, close, 2)));
        player.showDialog(dialog);
    }

    /*
     * Opens a paginated Java Dialog item grid with sprite + item name labels and auto-fitted column widths.
     */
    private void openJavaCategory(@NotNull Player player, @NotNull ShopCategory category, int page) {
        boolean id = isIndonesian(player);
        List<ShopItem> items = category.items();
        int totalPages = Math.max(1, (int) Math.ceil(items.size() / (double) ITEMS_PER_PAGE));
        int safePage = Math.max(0, Math.min(page, totalPages - 1));
        int start = safePage * ITEMS_PER_PAGE;
        int end = Math.min(items.size(), start + ITEMS_PER_PAGE);

        CurrencyDefinition cur = plugin.getEconomyManager().getCurrency(category.currencyId());
        if (cur == null) {
            cur = plugin.getEconomyManager().getPrimaryCurrency();
        }
        double boost = plugin.getShopBoostManager().getEffectiveMultiplier(player.getUniqueId(), category.id());
        String pageLabel = id ? "Halaman" : "Page";
        String bodyMini = "<gray>" + TextUtil.escape(category.getLocalizedDescription(id)) + "</gray>\n"
                + "<gray>" + pageLabel + " <white>" + (safePage + 1) + "/" + totalPages + "</white>"
                + " - Sell Boost: <yellow>" + ShopBoostManager.formatMult(boost) + "x</yellow></gray>";

        int maxNameLen = 0;
        for (int i = start; i < end; i++) {
            maxNameLen = Math.max(maxNameLen, items.get(i).name().length());
        }
        int columns = maxNameLen <= 14 ? 3 : 2;
        int btnWidth = columns == 3
                ? Math.max(115, Math.min(138, maxNameLen * 7 + 38))
                : Math.max(155, Math.min(200, maxNameLen * 7 + 42));

        List<ActionButton> buttons = new ArrayList<>();
        for (int i = start; i < end; i++) {
            ShopItem item = items.get(i);
            String buyPrefix = id ? "Beli: " : "Buy: ";
            String sellPrefix = id ? "Jual: " : "Sell: ";
            String buyText = item.canBuy() ? buyPrefix + cur.format(item.buyPrice()) : buyPrefix + "N/A";
            double effSell = plugin.getShopManager().getEffectiveSellPrice(player, item);
            String sellText = item.canSell() ? sellPrefix + cur.format(effSell) : sellPrefix + "N/A";

            StringBuilder tipBuilder = new StringBuilder();
            tipBuilder.append("<white>").append(TextUtil.escape(item.name())).append("</white>\n")
                    .append("<green>").append(buyText).append("</green>\n")
                    .append("<yellow>").append(sellText).append("</yellow>");
            if (id && !item.description().isBlank()) {
                tipBuilder.append("\n<gray>").append(TextUtil.escape(item.description())).append("</gray>");
            }
            Component tip = TextUtil.parse(tipBuilder.toString());

            Component label = SpriteResolver.createButtonLabel(player, item.material(),
                    Component.text(item.name(), NamedTextColor.WHITE));
            buttons.add(ActionButton.builder(label)
                    .width(btnWidth)
                    .tooltip(tip)
                    .action(DialogAction.customClick((view, audience) -> {
                        if (audience instanceof Player p) {
                            openJavaItemDetail(p, item, () -> openJavaCategory(p, category, safePage));
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }

        if (safePage > 0) {
            buttons.add(ActionButton.builder(Component.text(id ? "Sebelumnya" : "Prev", NamedTextColor.WHITE))
                    .width(btnWidth)
                    .action(DialogAction.customClick((view, audience) -> {
                        if (audience instanceof Player p) {
                            openJavaCategory(p, category, safePage - 1);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }
        if (safePage + 1 < totalPages) {
            buttons.add(ActionButton.builder(Component.text(id ? "Berikutnya" : "Next", NamedTextColor.WHITE))
                    .width(btnWidth)
                    .action(DialogAction.customClick((view, audience) -> {
                        if (audience instanceof Player p) {
                            openJavaCategory(p, category, safePage + 1);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }
        buttons.add(DialogButtons.backButton(plugin, player, btnWidth, () -> openJavaMain(player)));

        DialogBase base = DialogBase.builder(Component.text(category.getEnglishName(), NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(TextUtil.parse(bodyMini))))
                .build();

        ActionButton close = DialogButtons.closeButton(plugin, player, 160);
        Dialog dialog = Dialog.create(b -> b.empty().base(base).type(DialogType.multiAction(buttons, close, columns)));
        player.showDialog(dialog);
    }

    /*
     * Opens a Java Dialog listing item matches from a shop search query.
     */
    private void openJavaSearchResults(@NotNull Player player, @NotNull String query) {
        List<ShopItem> matches = plugin.getShopManager().searchItems(query);
        if (matches.isEmpty()) {
            DialogButtons.showNotice(plugin, player, "Search Results",
                    "<gray>No items matched <white>" + TextUtil.escape(query) + "</white>.</gray>",
                    () -> openJavaMain(player));
            return;
        }
        List<ActionButton> buttons = new ArrayList<>();
        for (ShopItem item : matches) {
            CurrencyDefinition cur = plugin.getEconomyManager().getCurrency(item.currencyId());
            if (cur == null) {
                cur = plugin.getEconomyManager().getPrimaryCurrency();
            }
            double effSell = plugin.getShopManager().getEffectiveSellPrice(player, item);
            Component tip = TextUtil.parse("<white>" + TextUtil.escape(item.name()) + "</white>\n"
                    + "<green>Buy: " + (item.canBuy() ? cur.format(item.buyPrice()) : "N/A") + "</green>\n"
                    + "<yellow>Sell: " + (item.canSell() ? cur.format(effSell) : "N/A") + "</yellow>");
            buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, item.material(),
                            Component.text(item.name(), NamedTextColor.WHITE)))
                    .width(180)
                    .tooltip(tip)
                    .action(DialogAction.customClick((view, audience) -> {
                        if (audience instanceof Player p) {
                            openJavaItemDetail(p, item, () -> openJavaSearchResults(p, query));
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }
        buttons.add(DialogButtons.backButton(plugin, player, 180, () -> openJavaMain(player)));

        DialogBase base = DialogBase.builder(Component.text("Search: " + query, NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(TextUtil.parse("<gray>Found <white>" + matches.size() + "</white> matching item(s).</gray>"))))
                .build();

        ActionButton close = DialogButtons.closeButton(plugin, player, 180);
        Dialog dialog = Dialog.create(b -> b.empty().base(base).type(DialogType.multiAction(buttons, close, 2)));
        player.showDialog(dialog);
    }

    /*
     * Opens the Java Dialog transaction screen for a single item (Buy/Sell 1/16/64/Custom/Sell All).
     */
    private void openJavaItemDetail(@NotNull Player player, @NotNull ShopItem item, @NotNull Runnable onBack) {
        CurrencyDefinition cur = plugin.getEconomyManager().getCurrency(item.currencyId());
        if (cur == null) {
            cur = plugin.getEconomyManager().getPrimaryCurrency();
        }
        double bal = plugin.getEconomyManager().getBalance(player.getUniqueId(), cur.id());
        double effSell = plugin.getShopManager().getEffectiveSellPrice(player, item);
        int owned = plugin.getShopManager().countSellableMaterial(player, item.material());

        String bodyMini = "<white>" + TextUtil.escape(item.name()) + "</white>\n"
                + "<gray>" + TextUtil.escape(item.description()) + "</gray>\n"
                + "<gray>Balance: <green>" + cur.format(bal) + "</green> - In Inventory: <white>" + owned + "</white></gray>\n"
                + "<gray>Buy Price: <green>" + (item.canBuy() ? cur.format(item.buyPrice()) : "N/A") + "</green></gray>\n"
                + "<gray>Sell Price: <yellow>" + (item.canSell() ? cur.format(effSell) : "N/A") + "</yellow></gray>";

        List<ActionButton> buttons = new ArrayList<>();
        if (item.canBuy()) {
            for (int qty : new int[]{1, 16, 64}) {
                buttons.add(ActionButton.builder(Component.text("Buy " + qty, NamedTextColor.GREEN))
                        .width(115)
                        .tooltip(Component.text("Cost: " + cur.format(item.buyPrice() * qty), NamedTextColor.GRAY))
                        .action(DialogAction.customClick((view, audience) -> {
                            if (audience instanceof Player p) {
                                plugin.getShopManager().buyItem(p, item, qty);
                                openJavaItemDetail(p, item, onBack);
                            }
                        }, DialogButtons.CALLBACK_OPTIONS))
                        .build());
            }
            buttons.add(ActionButton.builder(Component.text("Buy Custom", NamedTextColor.AQUA))
                    .width(115)
                    .tooltip(Component.text("Buy the custom quantity typed above", NamedTextColor.GRAY))
                    .action(DialogAction.customClick((view, audience) -> {
                        if (audience instanceof Player p) {
                            int qty = parseQty(view.getText("custom_qty"));
                            if (qty > 0) {
                                plugin.getShopManager().buyItem(p, item, qty);
                            }
                            openJavaItemDetail(p, item, onBack);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }
        if (item.canSell()) {
            for (int qty : new int[]{1, 16, 64}) {
                buttons.add(ActionButton.builder(Component.text("Sell " + qty, NamedTextColor.YELLOW))
                        .width(115)
                        .tooltip(Component.text("Earn: " + cur.format(effSell * qty), NamedTextColor.GRAY))
                        .action(DialogAction.customClick((view, audience) -> {
                            if (audience instanceof Player p) {
                                plugin.getShopManager().sellItem(p, item, qty);
                                openJavaItemDetail(p, item, onBack);
                            }
                        }, DialogButtons.CALLBACK_OPTIONS))
                        .build());
            }
            buttons.add(ActionButton.builder(Component.text("Sell All (" + owned + ")", NamedTextColor.GOLD))
                    .width(115)
                    .tooltip(Component.text("Sell every stack of this item in inventory", NamedTextColor.GRAY))
                    .action(DialogAction.customClick((view, audience) -> {
                        if (audience instanceof Player p) {
                            if (owned > 0) {
                                plugin.getShopManager().sellItem(p, item, owned);
                            }
                            openJavaItemDetail(p, item, onBack);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
            buttons.add(ActionButton.builder(Component.text("Sell Custom", NamedTextColor.AQUA))
                    .width(115)
                    .tooltip(Component.text("Sell the custom quantity typed above", NamedTextColor.GRAY))
                    .action(DialogAction.customClick((view, audience) -> {
                        if (audience instanceof Player p) {
                            int qty = parseQty(view.getText("custom_qty"));
                            if (qty > 0) {
                                plugin.getShopManager().sellItem(p, item, qty);
                            }
                            openJavaItemDetail(p, item, onBack);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }
        buttons.add(DialogButtons.backButton(plugin, player, 115, onBack));

        DialogBase base = DialogBase.builder(SpriteResolver.createButtonLabel(player, item.material(),
                        Component.text(item.name(), NamedTextColor.WHITE)))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(TextUtil.parse(bodyMini))))
                .inputs(List.of(DialogInput.text("custom_qty", Component.text("Custom Amount", NamedTextColor.GRAY))
                        .initial("1")
                        .maxLength(5)
                        .build()))
                .build();

        ActionButton close = DialogButtons.closeButton(plugin, player, 140);
        Dialog dialog = Dialog.create(b -> b.empty().base(base).type(DialogType.multiAction(buttons, close, 3)));
        player.showDialog(dialog);
    }

    /*
     * Opens the Bedrock 7+1 SimpleForm main shop menu.
     */
    private void openBedrockMain(@NotNull Player player) {
        CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
        double bal = plugin.getEconomyManager().getBalance(player.getUniqueId(), primary.id());
        double boost = plugin.getShopBoostManager().getEffectiveMultiplier(player.getUniqueId(), "all");

        List<ShopCategory> cats = new ArrayList<>(plugin.getShopManager().getCategories());
        SimpleForm.Builder fb = SimpleForm.builder()
                .title(BedrockColorUtil.sanitizeTitleText(plugin.getLanguageManager().getRaw("dialog.shop_title", player)))
                .content(BedrockColorUtil.sanitizeBodyText(
                        "§7Balance: §a" + primary.format(bal) + "\n§7Active Sell Boost: §e" + ShopBoostManager.formatMult(boost) + "x"))
                .button(BedrockColorUtil.sanitizeButtonText("Search Items"),
                        FormImage.Type.URL, BedrockColorUtil.itemTexture("compass"))
                .button(BedrockColorUtil.sanitizeButtonText("Sell All Inventory"),
                        FormImage.Type.URL, BedrockColorUtil.itemTexture("gold_ingot"));

        for (ShopCategory cat : cats) {
            Material mat = Material.matchMaterial(cat.icon());
            fb.button(BedrockColorUtil.sanitizeButtonText(cat.getEnglishName()),
                    FormImage.Type.URL, BedrockColorUtil.materialTexture(mat));
        }

        fb.closedOrInvalidResultHandler(() -> BedrockFormHook.forceCloseScreen(player));
        fb.validResultHandler(res -> {
            int idx = res.clickedButtonId();
            if (idx == 0) {
                openBedrockSearchInput(player);
            } else if (idx == 1) {
                plugin.getShopManager().sellAll(player);
                openBedrockMain(player);
            } else {
                int catIdx = idx - 2;
                if (catIdx >= 0 && catIdx < cats.size()) {
                    openBedrockCategory(player, cats.get(catIdx));
                }
            }
        });
        BedrockFormHook.sendForm(player, fb.build());
    }

    /*
     * Opens a Bedrock CustomForm search input screen.
     */
    private void openBedrockSearchInput(@NotNull Player player) {
        CustomForm form = CustomForm.builder()
                .title(BedrockColorUtil.sanitizeTitleText("Search Shop"))
                .input("§fItem Name", "diamond")
                .closedOrInvalidResultHandler(() -> openBedrockMain(player))
                .validResultHandler(res -> {
                    String query = res.asInput(0);
                    if (query == null || query.isBlank()) {
                        openBedrockMain(player);
                        return;
                    }
                    List<ShopItem> matches = plugin.getShopManager().searchItems(query.trim());
                    openBedrockItemList(player, "Search: " + query.trim(), matches, () -> openBedrockMain(player));
                })
                .build();
        BedrockFormHook.sendForm(player, form);
    }

    /*
     * Opens a Bedrock SimpleForm listing all items inside a category.
     */
    private void openBedrockCategory(@NotNull Player player, @NotNull ShopCategory category) {
        openBedrockItemList(player, category.getEnglishName(), category.items(), () -> openBedrockMain(player));
    }

    /*
     * Opens a Bedrock SimpleForm for an arbitrary list of shop items.
     */
    private void openBedrockItemList(@NotNull Player player,
                                     @NotNull String title,
                                     @NotNull List<ShopItem> items,
                                     @NotNull Runnable onBack) {
        SimpleForm.Builder fb = SimpleForm.builder()
                .title(BedrockColorUtil.sanitizeTitleText(title))
                .content(BedrockColorUtil.sanitizeBodyText(items.isEmpty()
                        ? "§7No items available."
                        : "§7Select an item to buy or sell."));

        for (ShopItem item : items) {
            fb.button(BedrockColorUtil.sanitizeButtonText(item.name()),
                    FormImage.Type.URL, BedrockColorUtil.materialTexture(item.material()));
        }
        fb.button(BedrockColorUtil.sanitizeButtonText(plugin.getLanguageManager().getRaw("dialog.back", player)));
        fb.closedOrInvalidResultHandler(() -> BedrockFormHook.forceCloseScreen(player));
        fb.validResultHandler(res -> {
            int idx = res.clickedButtonId();
            if (idx >= 0 && idx < items.size()) {
                openBedrockItemDetail(player, items.get(idx), () -> openBedrockItemList(player, title, items, onBack));
            } else {
                onBack.run();
            }
        });
        BedrockFormHook.sendForm(player, fb.build());
    }

    /*
     * Opens a Bedrock CustomForm transaction form for a single shop item.
     */
    private void openBedrockItemDetail(@NotNull Player player, @NotNull ShopItem item, @NotNull Runnable onBack) {
        CurrencyDefinition cur = plugin.getEconomyManager().getCurrency(item.currencyId());
        if (cur == null) {
            cur = plugin.getEconomyManager().getPrimaryCurrency();
        }
        double effSell = plugin.getShopManager().getEffectiveSellPrice(player, item);
        int owned = plugin.getShopManager().countSellableMaterial(player, item.material());

        List<String> modes = new ArrayList<>();
        if (item.canBuy()) {
            modes.add("Buy");
        }
        if (item.canSell()) {
            modes.add("Sell");
            modes.add("Sell All (" + owned + ")");
        }
        if (modes.isEmpty()) {
            onBack.run();
            return;
        }

        String info = BedrockColorUtil.sanitizeBodyText(
                "§f" + item.name() + "\n§7Buy: §a" + (item.canBuy() ? cur.format(item.buyPrice()) : "N/A")
                        + "\n§7Sell: §e" + (item.canSell() ? cur.format(effSell) : "N/A")
                        + "\n§7Owned: §f" + owned);

        CustomForm form = CustomForm.builder()
                .title(BedrockColorUtil.sanitizeTitleText(item.name()))
                .label(info)
                .dropdown("§fAction", modes)
                .input("§fQuantity", "1", "1")
                .closedOrInvalidResultHandler(onBack)
                .validResultHandler(res -> {
                    int modeIdx = res.asDropdown(1);
                    String chosen = modes.get(Math.max(0, Math.min(modeIdx, modes.size() - 1)));
                    int qty = parseQty(res.asInput(2));
                    if (chosen.equals("Buy") && qty > 0) {
                        plugin.getShopManager().buyItem(player, item, qty);
                    } else if (chosen.equals("Sell") && qty > 0) {
                        plugin.getShopManager().sellItem(player, item, qty);
                    } else if (chosen.startsWith("Sell All") && owned > 0) {
                        plugin.getShopManager().sellItem(player, item, owned);
                    }
                    onBack.run();
                })
                .build();
        BedrockFormHook.sendForm(player, form);
    }

    /*
     * Checks whether the player uses Indonesian localization.
     */
    private boolean isIndonesian(@NotNull Player player) {
        return plugin.getLanguageManager().getEffectiveLanguage(player).code().toLowerCase(Locale.ROOT).startsWith("id");
    }

    /*
     * Safely parses a positive integer quantity input.
     */
    private int parseQty(String raw) {
        if (raw == null || raw.isBlank()) {
            return 0;
        }
        try {
            int val = Integer.parseInt(raw.trim());
            return Math.max(0, Math.min(val, 2304));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
