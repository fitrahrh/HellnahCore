package com.harukiyu.hellnahcore.shop;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.economy.CurrencyDefinition;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.message.MessageStatus;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/*
 * Loads modular Survival shop categories from shops/*.yml and processes
 * buy, sell, sellhand, sell all, search, and custom-item protection logic.
 */
public final class ShopManager {

    private static final List<String> DEFAULT_SHOPS = List.of(
            "shops/adventuring.yml",
            "shops/alchemy.yml",
            "shops/excavation.yml",
            "shops/farming.yml",
            "shops/fishing.yml",
            "shops/livestock.yml",
            "shops/mining.yml",
            "shops/mob_drops.yml",
            "shops/smithing.yml",
            "shops/wood.yml",
            "shops/_template.yml"
    );

    /*
     * Result summary returned after a bulk /sell all operation.
     */
    public record SellSummary(int itemsSold, double totalEarned, double effectiveMultiplier, @NotNull String currencyId) {
    }

    private final HellnahCore plugin;
    private final File shopConfigFile;
    private final File shopsDir;

    private boolean enabled = true;
    private boolean protectCustomItems = true;
    private boolean worthEnabled = true;
    private String worthLoreFormat = "<gray>Worth: <#00E676>{price}</#00E676>";
    private String worthBoostedFormat = "<gray>Worth: <#00E676>{price}</#00E676> <#FFB703>({boost}x)</#FFB703>";
    private List<String> blacklistedGuiTitles = List.of("Auction", "Anvil", "Trade", "Crate", "Shop");

    private final Map<String, ShopCategory> categories = new LinkedHashMap<>();
    private final Map<Material, ShopItem> sellLookup = new EnumMap<>(Material.class);
    private final List<ShopItem> allItems = new ArrayList<>();

    /*
     * Initializes shop configuration and extracts default category catalogs.
     */
    public ShopManager(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
        this.shopConfigFile = new File(plugin.getDataFolder(), "shop.yml");
        this.shopsDir = new File(plugin.getDataFolder(), "shops");
        reload();
    }

    /*
     * Reloads shop.yml settings and every category YAML inside the shops/ directory.
     */
    public synchronized void reload() {
        plugin.getConfigManager().ensureResource("shop.yml");
        if (!shopsDir.exists()) {
            shopsDir.mkdirs();
        }
        for (String res : DEFAULT_SHOPS) {
            plugin.getConfigManager().ensureResource(res);
        }

        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(shopConfigFile);
        this.enabled = cfg.getBoolean("enabled", true);
        this.protectCustomItems = cfg.getBoolean("protect-custom-items", true);
        this.worthEnabled = cfg.getBoolean("worth.enabled", true);
        this.worthLoreFormat = cfg.getString("worth.lore-format", "<gray>Worth: <#00E676>{price}</#00E676>");
        this.worthBoostedFormat = cfg.getString("worth.lore-boosted-format", "<gray>Worth: <#00E676>{price}</#00E676> <#FFB703>({boost}x)</#FFB703>");
        this.blacklistedGuiTitles = cfg.getStringList("worth.blacklisted-gui-titles");

        categories.clear();
        sellLookup.clear();
        allItems.clear();

        File[] files = shopsDir.listFiles((dir, name) -> name.endsWith(".yml") && !name.startsWith("_"));
        if (files == null) {
            return;
        }
        java.util.Arrays.sort(files, java.util.Comparator.comparing(File::getName));
        String defaultCurrency = plugin.getEconomyManager().getPrimaryCurrency().id();

        for (File file : files) {
            String catId = file.getName().substring(0, file.getName().length() - 4).toLowerCase(Locale.ROOT);
            YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
            String catName = yaml.getString("name", catId);
            String catIcon = yaml.getString("icon", "CHEST");
            String catDesc = yaml.getString("description", "");
            String catDescId = yaml.getString("description-id", "");
            String catCurrency = java.util.Objects.requireNonNullElse(yaml.getString("currency"), defaultCurrency).toLowerCase(Locale.ROOT);

            List<ShopItem> items = new ArrayList<>();
            ConfigurationSection itemsSec = yaml.getConfigurationSection("items");
            if (itemsSec != null) {
                for (String itemKey : itemsSec.getKeys(false)) {
                    ConfigurationSection sub = itemsSec.getConfigurationSection(itemKey);
                    if (sub == null) {
                        continue;
                    }
                    String matName = java.util.Objects.requireNonNullElse(sub.getString("material"), itemKey).toUpperCase(Locale.ROOT);
                    Material mat = Material.matchMaterial(matName);
                    if (mat == null || mat.isAir()) {
                        continue;
                    }
                    double buy = sub.getDouble("buy_price", sub.getDouble("buy-price", -1.0));
                    double sell = sub.getDouble("sell_price", sub.getDouble("sell-price", -1.0));
                    String itemName = sub.getString("name", mat.name());
                    String itemDesc = sub.getString("description", "");
                    String itemIcon = sub.getString("icon", mat.name());
                    String itemCurrency = java.util.Objects.requireNonNullElse(sub.getString("currency"), catCurrency).toLowerCase(Locale.ROOT);

                    ShopItem item = new ShopItem(itemKey, catId, mat, itemName, buy, sell, itemDesc, itemIcon, itemCurrency);
                    items.add(item);
                    allItems.add(item);
                    if (item.canSell()) {
                        sellLookup.merge(mat, item, (existing, candidate) ->
                                candidate.sellPrice() > existing.sellPrice() ? candidate : existing);
                    }
                }
            }
            categories.put(catId, new ShopCategory(catId, catName, catIcon, catDesc, catDescId, catCurrency, List.copyOf(items)));
        }
    }

    /*
     * Returns whether the shop system is enabled.
     */
    public boolean isEnabled() {
        return enabled;
    }

    /*
     * Returns whether PacketEvents worth lore is enabled globally.
     */
    public boolean isWorthEnabled() {
        return worthEnabled;
    }

    /*
     * Returns the base MiniMessage lore template for unboosted item worth.
     */
    public @NotNull String getWorthLoreFormat() {
        return worthLoreFormat;
    }

    /*
     * Returns the MiniMessage lore template for boosted item worth.
     */
    public @NotNull String getWorthBoostedFormat() {
        return worthBoostedFormat;
    }

    /*
     * Returns GUI title substrings where PacketEvents worth lore must never be injected.
     */
    public @NotNull List<String> getBlacklistedGuiTitles() {
        return blacklistedGuiTitles;
    }

    /*
     * Returns all loaded shop categories in deterministic order.
     */
    public @NotNull Collection<ShopCategory> getCategories() {
        return Collections.unmodifiableCollection(categories.values());
    }

    /*
     * Looks up a shop category by lowercase ID.
     */
    public @Nullable ShopCategory getCategory(@NotNull String id) {
        return categories.get(id.trim().toLowerCase(Locale.ROOT));
    }

    /*
     * Searches all shop catalog items matching a query by display name, ID, or material.
     */
    public @NotNull List<ShopItem> searchItems(@NotNull String query) {
        String q = query.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) {
            return List.of();
        }
        return allItems.stream()
                .filter(i -> i.name().toLowerCase(Locale.ROOT).contains(q)
                        || i.id().toLowerCase(Locale.ROOT).contains(q)
                        || i.material().name().toLowerCase(Locale.ROOT).contains(q))
                .limit(45)
                .toList();
    }

    /*
     * Finds the sellable catalog entry for an ItemStack, respecting custom-item protection.
     */
    public @Nullable ShopItem findSellableItem(@Nullable ItemStack stack) {
        if (stack == null || stack.getType().isAir()) {
            return null;
        }
        if (protectCustomItems && isProtectedCustomItem(stack)) {
            return null;
        }
        return sellLookup.get(stack.getType());
    }

    /*
     * Detects whether an ItemStack has custom display name, enchantments, real lore, or persistent data.
     * Empty lore lists or leaked virtual Worth lines are ignored so normal shop items remain sellable.
     */
    public boolean isProtectedCustomItem(@NotNull ItemStack stack) {
        if (!stack.hasItemMeta()) {
            return false;
        }
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return false;
        }
        if (meta.hasDisplayName() || meta.hasEnchants()) {
            return true;
        }
        if (meta.hasLore()) {
            List<net.kyori.adventure.text.Component> lore = meta.lore();
            if (lore != null) {
                for (net.kyori.adventure.text.Component line : lore) {
                    String plain = com.harukiyu.hellnahcore.util.TextUtil.plain(line);
                    if (!plain.isBlank() && !plain.contains("Worth:")) {
                        return true;
                    }
                }
            }
        }
        return !meta.getPersistentDataContainer().getKeys().isEmpty();
    }

    /*
     * Computes the boosted unit sell price for a player and catalog item.
     */
    public double getEffectiveSellPrice(@NotNull Player player, @NotNull ShopItem item) {
        if (!item.canSell()) {
            return 0.0;
        }
        double mult = plugin.getShopBoostManager().getEffectiveMultiplier(player.getUniqueId(), item.categoryId());
        return item.sellPrice() * mult;
    }

    /*
     * Purchases the requested quantity of a shop item for a player, withdrawing currency and delivering items.
     */
    public boolean buyItem(@NotNull Player player, @NotNull ShopItem item, int quantity) {
        if (!enabled || !item.canBuy() || quantity <= 0) {
            return false;
        }
        int safeQty = Math.min(quantity, 2304);
        double totalCost = item.buyPrice() * safeQty;
        CurrencyDefinition cur = plugin.getEconomyManager().getCurrency(item.currencyId());
        if (cur == null) {
            cur = plugin.getEconomyManager().getPrimaryCurrency();
        }
        if (!plugin.getEconomyManager().withdraw(player.getUniqueId(), player.getName(), cur.id(), totalCost)) {
            plugin.getMessageService().sendStatus(player, MessageStatus.ERROR,
                    "Insufficient balance! Needed " + MessageService.hl(MessageStatus.ERROR, cur.format(totalCost)) + ".");
            return false;
        }
        int remaining = safeQty;
        int maxStack = item.material().getMaxStackSize();
        while (remaining > 0) {
            int batch = Math.min(remaining, maxStack);
            Map<Integer, ItemStack> overflow = player.getInventory().addItem(new ItemStack(item.material(), batch));
            for (ItemStack drop : overflow.values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), drop);
            }
            remaining -= batch;
        }
        plugin.getMessageService().sendStatus(player, MessageStatus.SUCCESS,
                "Purchased " + MessageService.hl(MessageStatus.SUCCESS, safeQty + "x " + item.name())
                        + " for " + MessageService.hl(MessageStatus.SUCCESS, cur.format(totalCost)) + ".");
        return true;
    }

    /*
     * Sells up to the requested quantity of a specific catalog item from the player's inventory.
     */
    public boolean sellItem(@NotNull Player player, @NotNull ShopItem item, int requestedQty) {
        if (!enabled || !item.canSell() || requestedQty <= 0) {
            return false;
        }
        int sold = removeSellableMaterial(player, item.material(), requestedQty);
        if (sold <= 0) {
            plugin.getMessageService().sendStatus(player, MessageStatus.WARNING,
                    "You do not have any sellable " + MessageService.hl(MessageStatus.WARNING, item.name()) + " in your inventory.");
            return false;
        }
        double mult = plugin.getShopBoostManager().getEffectiveMultiplier(player.getUniqueId(), item.categoryId());
        double earned = item.sellPrice() * sold * mult;
        CurrencyDefinition cur = plugin.getEconomyManager().getCurrency(item.currencyId());
        if (cur == null) {
            cur = plugin.getEconomyManager().getPrimaryCurrency();
        }
        plugin.getEconomyManager().deposit(player.getUniqueId(), player.getName(), cur.id(), earned);

        String boostSuffix = mult > 1.001
                ? " (" + MessageService.hl(MessageStatus.SUCCESS, ShopBoostManager.formatMult(mult) + "x Boost") + ")"
                : "";
        plugin.getMessageService().sendStatus(player, MessageStatus.SUCCESS,
                "Sold " + MessageService.hl(MessageStatus.SUCCESS, sold + "x " + item.name())
                        + " for " + MessageService.hl(MessageStatus.SUCCESS, cur.format(earned)) + boostSuffix + ".");
        return true;
    }

    /*
     * Sells the item currently held in the player's main hand.
     */
    public boolean sellHand(@NotNull Player player) {
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) {
            plugin.getMessageService().sendStatus(player, MessageStatus.ERROR, "Hold an item in your main hand to sell it!");
            return false;
        }
        ShopItem item = findSellableItem(hand);
        if (item == null) {
            plugin.getMessageService().sendStatus(player, MessageStatus.ERROR, "This item cannot be sold (or is protected as a custom item).");
            return false;
        }
        int qty = hand.getAmount();
        player.getInventory().setItemInMainHand(null);

        double mult = plugin.getShopBoostManager().getEffectiveMultiplier(player.getUniqueId(), item.categoryId());
        double earned = item.sellPrice() * qty * mult;
        CurrencyDefinition cur = plugin.getEconomyManager().getCurrency(item.currencyId());
        if (cur == null) {
            cur = plugin.getEconomyManager().getPrimaryCurrency();
        }
        plugin.getEconomyManager().deposit(player.getUniqueId(), player.getName(), cur.id(), earned);

        String boostSuffix = mult > 1.001
                ? " (" + MessageService.hl(MessageStatus.SUCCESS, ShopBoostManager.formatMult(mult) + "x Boost") + ")"
                : "";
        plugin.getMessageService().sendStatus(player, MessageStatus.SUCCESS,
                "Sold " + MessageService.hl(MessageStatus.SUCCESS, qty + "x " + item.name())
                        + " for " + MessageService.hl(MessageStatus.SUCCESS, cur.format(earned)) + boostSuffix + ".");
        return true;
    }

    /*
     * Sells every sellable non-protected item inside the player's main storage inventory.
     */
    public @NotNull SellSummary sellAll(@NotNull Player player) {
        int totalCount = 0;
        Map<String, Double> earningsByCurrency = new LinkedHashMap<>();
        double highestMult = 1.0;

        ItemStack[] contents = player.getInventory().getStorageContents();
        if (contents == null) {
            plugin.getMessageService().sendStatus(player, MessageStatus.WARNING, "You have no sellable items in your inventory.");
            return new SellSummary(0, 0.0, 1.0, plugin.getEconomyManager().getPrimaryCurrency().id());
        }
        for (int i = 0; i < contents.length; i++) {
            ItemStack stack = contents[i];
            ShopItem item = findSellableItem(stack);
            if (item == null || stack == null) {
                continue;
            }
            int amt = stack.getAmount();
            double mult = plugin.getShopBoostManager().getEffectiveMultiplier(player.getUniqueId(), item.categoryId());
            highestMult = Math.max(highestMult, mult);
            double value = item.sellPrice() * amt * mult;
            earningsByCurrency.merge(item.currencyId(), value, Double::sum);
            totalCount += amt;
            contents[i] = null;
        }

        if (totalCount == 0) {
            plugin.getMessageService().sendStatus(player, MessageStatus.WARNING, "You have no sellable items in your inventory.");
            return new SellSummary(0, 0.0, 1.0, plugin.getEconomyManager().getPrimaryCurrency().id());
        }
        player.getInventory().setStorageContents(contents);

        double primaryTotal = 0.0;
        StringBuilder earnedText = new StringBuilder();
        for (Map.Entry<String, Double> entry : earningsByCurrency.entrySet()) {
            CurrencyDefinition cur = plugin.getEconomyManager().getCurrency(entry.getKey());
            if (cur == null) {
                cur = plugin.getEconomyManager().getPrimaryCurrency();
            }
            plugin.getEconomyManager().deposit(player.getUniqueId(), player.getName(), cur.id(), entry.getValue());
            if (!earnedText.isEmpty()) {
                earnedText.append(", ");
            }
            earnedText.append(cur.format(entry.getValue()));
            primaryTotal += entry.getValue();
        }
        String boostSuffix = highestMult > 1.001
                ? " (" + MessageService.hl(MessageStatus.SUCCESS, ShopBoostManager.formatMult(highestMult) + "x Boost") + ")"
                : "";
        plugin.getMessageService().sendStatus(player, MessageStatus.SUCCESS,
                "Sold " + MessageService.hl(MessageStatus.SUCCESS, totalCount + " items")
                        + " for " + MessageService.hl(MessageStatus.SUCCESS, earnedText.toString()) + boostSuffix + ".");
        return new SellSummary(totalCount, primaryTotal, highestMult, plugin.getEconomyManager().getPrimaryCurrency().id());
    }

    /*
     * Counts how many sellable non-protected items of a material a player currently holds.
     */
    public int countSellableMaterial(@NotNull Player player, @NotNull Material material) {
        int total = 0;
        ItemStack[] contents = player.getInventory().getStorageContents();
        if (contents == null) {
            return 0;
        }
        for (ItemStack stack : contents) {
            if (stack != null && stack.getType() == material && (!protectCustomItems || !isProtectedCustomItem(stack))) {
                total += stack.getAmount();
            }
        }
        return total;
    }

    /*
     * Removes up to requestedQty of sellable non-protected items of a material from storage slots.
     */
    private int removeSellableMaterial(@NotNull Player player, @NotNull Material material, int requestedQty) {
        int remaining = requestedQty;
        int removed = 0;
        ItemStack[] contents = player.getInventory().getStorageContents();
        if (contents == null) {
            return 0;
        }
        for (int i = 0; i < contents.length && remaining > 0; i++) {
            ItemStack stack = contents[i];
            if (stack == null || stack.getType() != material) {
                continue;
            }
            if (protectCustomItems && isProtectedCustomItem(stack)) {
                continue;
            }
            int take = Math.min(remaining, stack.getAmount());
            remaining -= take;
            removed += take;
            if (take >= stack.getAmount()) {
                contents[i] = null;
            } else {
                stack.setAmount(stack.getAmount() - take);
            }
        }
        if (removed > 0) {
            player.getInventory().setStorageContents(contents);
        }
        return removed;
    }
}
