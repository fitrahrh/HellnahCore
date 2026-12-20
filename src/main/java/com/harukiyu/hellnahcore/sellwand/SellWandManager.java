package com.harukiyu.hellnahcore.sellwand;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.economy.CurrencyDefinition;
import com.harukiyu.hellnahcore.hook.BedrockFormHook;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.message.MessageStatus;
import com.harukiyu.hellnahcore.shop.ShopBoostManager;
import com.harukiyu.hellnahcore.shop.ShopItem;
import com.harukiyu.hellnahcore.shop.ShopManager;
import com.harukiyu.hellnahcore.util.TextUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/*
 * Manages HellnahCore Sell Wands: tier config, STICK item creation with PDC stats,
 * dynamic multiplier/locale lore syncing, ShopBoost additive stacking, container selling,
 * and temporary TextDisplay holograms.
 */
public final class SellWandManager {

    private static final DecimalFormat MONEY_FMT = new DecimalFormat("#,##0.00");
    private static final DecimalFormat INT_FMT = new DecimalFormat("#,##0");

    private final HellnahCore plugin;
    private final NamespacedKey keyTier;
    private final NamespacedKey keyUses;
    private final NamespacedKey keyMaxUses;
    private final NamespacedKey keyCustomMult;
    private final NamespacedKey keySoldItems;
    private final NamespacedKey keySoldMoney;
    private final NamespacedKey keyUid;
    private final NamespacedKey keyRenderSig;

    private final Map<String, SellWandTier> tiers = new LinkedHashMap<>();
    private final Set<Material> allowedContainers = EnumSet.noneOf(Material.class);
    private final Map<UUID, Long> cooldowns = new ConcurrentHashMap<>();
    private final Set<TextDisplay> activeHolograms = Collections.newSetFromMap(new ConcurrentHashMap<>());

    private boolean enabled = true;
    private boolean hologramEnabled = true;
    private long hologramStayTicks = 60L;

    /*
     * Initializes PDC keys and loads sellwands.yml.
     */
    public SellWandManager(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
        this.keyTier = new NamespacedKey(plugin, "sellwand_tier");
        this.keyUses = new NamespacedKey(plugin, "sellwand_uses");
        this.keyMaxUses = new NamespacedKey(plugin, "sellwand_max_uses");
        this.keyCustomMult = new NamespacedKey(plugin, "sellwand_custom_mult");
        this.keySoldItems = new NamespacedKey(plugin, "sellwand_sold_items");
        this.keySoldMoney = new NamespacedKey(plugin, "sellwand_sold_money");
        this.keyUid = new NamespacedKey(plugin, "sellwand_uid");
        this.keyRenderSig = new NamespacedKey(plugin, "sellwand_render_sig");
        reload();
    }

    /*
     * Loads or reloads sellwands.yml configuration and refreshes online players' wands.
     */
    public void reload() {
        tiers.clear();
        allowedContainers.clear();

        File file = new File(plugin.getDataFolder(), "sellwands.yml");
        if (!file.exists()) {
            plugin.saveResource("sellwands.yml", false);
        }
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        this.enabled = cfg.getBoolean("enabled", true);
        this.hologramEnabled = cfg.getBoolean("hologram.enabled", true);
        this.hologramStayTicks = Math.max(20L, cfg.getLong("hologram.stay-time-ticks", 60L));

        List<String> containers = cfg.getStringList("allowed-containers");
        if (containers.isEmpty()) {
            allowedContainers.add(Material.CHEST);
            allowedContainers.add(Material.TRAPPED_CHEST);
            allowedContainers.add(Material.BARREL);
            allowedContainers.add(Material.HOPPER);
            allowedContainers.add(Material.DISPENSER);
            allowedContainers.add(Material.DROPPER);
            allowedContainers.add(Material.SHULKER_BOX);
        } else {
            for (String matName : containers) {
                Material mat = Material.matchMaterial(matName);
                if (mat != null) {
                    allowedContainers.add(mat);
                }
            }
        }

        ConfigurationSection tierSec = cfg.getConfigurationSection("tiers");
        if (tierSec != null) {
            for (String key : tierSec.getKeys(false)) {
                ConfigurationSection ts = tierSec.getConfigurationSection(key);
                if (ts == null) {
                    continue;
                }
                String id = key.toLowerCase(Locale.ROOT);
                String display = ts.getString("display-name", capitalize(id));
                String color = ts.getString("color", "<#B8C0CC>");
                double mult = Math.max(0.1, ts.getDouble("multiplier", 1.0));
                int uses = ts.getInt("uses", 100);
                long cdMs = Math.max(0L, ts.getLong("cooldown-ms", 1000L));
                tiers.put(id, new SellWandTier(id, display, color, mult, uses, cdMs));
            }
        }

        if (tiers.isEmpty()) {
            tiers.put("common", new SellWandTier("common", "Common", "<#B8C0CC>", 1.0, 100, 2000L));
            tiers.put("uncommon", new SellWandTier("uncommon", "Uncommon", "<#55FF55>", 1.1, 250, 1500L));
            tiers.put("rare", new SellWandTier("rare", "Rare", "<#48CAE4>", 1.25, 500, 1000L));
            tiers.put("epic", new SellWandTier("epic", "Epic", "<#C77DFF>", 1.4, 1000, 500L));
            tiers.put("legendary", new SellWandTier("legendary", "Legendary", "<#FF9F1C>", 1.6, -1, 0L));
        }

        refreshAllOnlinePlayers();
    }

    /*
     * Persists updated tier definitions back to sellwands.yml.
     */
    public void save() {
        File file = new File(plugin.getDataFolder(), "sellwands.yml");
        YamlConfiguration cfg = file.exists() ? YamlConfiguration.loadConfiguration(file) : new YamlConfiguration();
        cfg.set("enabled", enabled);
        cfg.set("hologram.enabled", hologramEnabled);
        cfg.set("hologram.stay-time-ticks", hologramStayTicks);
        for (SellWandTier tier : tiers.values()) {
            String base = "tiers." + tier.getId();
            cfg.set(base + ".display-name", tier.getDisplayName());
            cfg.set(base + ".color", tier.getColorTag());
            cfg.set(base + ".multiplier", tier.getMultiplier());
            cfg.set(base + ".uses", tier.getDefaultUses());
            cfg.set(base + ".cooldown-ms", tier.getCooldownMs());
        }
        try {
            cfg.save(file);
        } catch (IOException ex) {
            plugin.getLogger().log(Level.WARNING, "Failed to save sellwands.yml", ex);
        }
    }

    /*
     * Returns whether the Sell Wand module is enabled.
     */
    public boolean isEnabled() {
        return enabled;
    }

    /*
     * Returns all configured Sell Wand tiers in registration order.
     */
    public @NotNull Collection<SellWandTier> getTiers() {
        return Collections.unmodifiableCollection(tiers.values());
    }

    /*
     * Looks up a Sell Wand tier by lowercase id.
     */
    public @Nullable SellWandTier getTier(@Nullable String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        return tiers.get(id.trim().toLowerCase(Locale.ROOT));
    }

    /*
     * Updates a tier's multiplier in-game, saves sellwands.yml, and refreshes all online wands immediately.
     */
    public boolean setTierMultiplier(@NotNull String tierId, double multiplier) {
        SellWandTier tier = getTier(tierId);
        if (tier == null) {
            return false;
        }
        tier.setMultiplier(multiplier);
        save();
        refreshAllOnlinePlayers();
        return true;
    }

    /*
     * Updates a tier's default uses in-game and saves sellwands.yml.
     */
    public boolean setTierDefaultUses(@NotNull String tierId, int uses) {
        SellWandTier tier = getTier(tierId);
        if (tier == null) {
            return false;
        }
        tier.setDefaultUses(uses);
        save();
        return true;
    }

    /*
     * Updates a tier's cooldown in-game and saves sellwands.yml.
     */
    public boolean setTierCooldown(@NotNull String tierId, long cooldownMs) {
        SellWandTier tier = getTier(tierId);
        if (tier == null) {
            return false;
        }
        tier.setCooldownMs(cooldownMs);
        save();
        return true;
    }

    /*
     * Creates a new STICK Sell Wand ItemStack for the given tier and optional custom uses/multiplier.
     */
    public @NotNull ItemStack createSellWand(@NotNull SellWandTier tier,
                                             @Nullable Integer usesOverride,
                                             @Nullable Double multiplierOverride,
                                             @Nullable Player viewer) {
        ItemStack stack = new ItemStack(Material.STICK, 1);
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return stack;
        }

        int maxUses = usesOverride != null ? (usesOverride < 0 ? -1 : Math.max(1, usesOverride)) : tier.getDefaultUses();
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.set(keyTier, PersistentDataType.STRING, tier.getId());
        pdc.set(keyUses, PersistentDataType.INTEGER, maxUses);
        pdc.set(keyMaxUses, PersistentDataType.INTEGER, maxUses);
        if (multiplierOverride != null && multiplierOverride > 0.0) {
            pdc.set(keyCustomMult, PersistentDataType.DOUBLE, multiplierOverride);
        }
        pdc.set(keySoldItems, PersistentDataType.LONG, 0L);
        pdc.set(keySoldMoney, PersistentDataType.DOUBLE, 0.0);
        pdc.set(keyUid, PersistentDataType.STRING, UUID.randomUUID().toString());
        meta.setEnchantmentGlintOverride(true);
        stack.setItemMeta(meta);

        refreshWandItem(stack, viewer, true);
        return stack;
    }

    /*
     * Returns whether the given ItemStack is a valid HellnahCore Sell Wand.
     */
    public boolean isSellWand(@Nullable ItemStack stack) {
        if (stack == null || stack.getType() != Material.STICK || !stack.hasItemMeta()) {
            return false;
        }
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return false;
        }
        return meta.getPersistentDataContainer().has(keyTier, PersistentDataType.STRING);
    }

    /*
     * Refreshes all Sell Wand items inside every online player's inventory.
     */
    public void refreshAllOnlinePlayers() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            refreshPlayerInventory(player);
        }
    }

    /*
     * Refreshes all Sell Wand items inside a specific player's inventory (safe for Folia entity scheduler).
     */
    public void refreshPlayerInventory(@NotNull Player player) {
        player.getScheduler().run(plugin, task -> {
            if (!player.isOnline()) {
                return;
            }
            Inventory inv = player.getInventory();
            for (int i = 0; i < inv.getSize(); i++) {
                ItemStack stack = inv.getItem(i);
                if (isSellWand(stack)) {
                    refreshWandItem(stack, player, false);
                }
            }
        }, null);
    }

    /*
     * Synchronizes a Sell Wand's display name and lore with the live tier multiplier and viewer platform/language.
     */
    public void refreshWandItem(@Nullable ItemStack stack, @Nullable Player viewer, boolean force) {
        if (!isSellWand(stack) || stack == null) {
            return;
        }
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return;
        }
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        String tierId = pdc.get(keyTier, PersistentDataType.STRING);
        SellWandTier tier = getTier(tierId);
        if (tier == null) {
            tier = tiers.values().iterator().next();
        }

        double effectiveMult = resolveWandMultiplier(pdc, tier);
        int uses = pdc.getOrDefault(keyUses, PersistentDataType.INTEGER, tier.getDefaultUses());
        int maxUses = pdc.getOrDefault(keyMaxUses, PersistentDataType.INTEGER, tier.getDefaultUses());
        long soldItems = pdc.getOrDefault(keySoldItems, PersistentDataType.LONG, 0L);
        double soldMoney = pdc.getOrDefault(keySoldMoney, PersistentDataType.DOUBLE, 0.0);

        boolean bedrock = viewer != null && BedrockFormHook.isBedrockPlayer(viewer);
        boolean indo = viewer != null && isIndonesian(viewer);

        String sig = tier.getId() + "|" + ShopBoostManager.formatMult(effectiveMult)
                + "|" + uses + "|" + maxUses + "|" + soldItems + "|" + MONEY_FMT.format(soldMoney)
                + "|" + (bedrock ? "BE" : "JE") + "|" + (indo ? "ID" : "EN");
        String prevSig = pdc.get(keyRenderSig, PersistentDataType.STRING);
        if (!force && sig.equals(prevSig)) {
            return;
        }

        String cOpen = tier.getColorTag();
        String cClose = tier.getColorCloseTag();
        String multStr = ShopBoostManager.formatMult(effectiveMult) + "x";

        Component displayName = TextUtil.parse(cOpen + tier.getDisplayName() + " Sell Wand" + cClose
                + " <gray>(" + multStr + ")</gray>").decoration(TextDecoration.ITALIC, false);
        meta.displayName(displayName);

        String usesDisplay = maxUses < 0
                ? cOpen + (indo ? "Tak Terbatas" : "Unlimited") + cClose
                : cOpen + INT_FMT.format(Math.max(0, uses)) + "</" + cOpen.substring(1)
                + "<gray> / " + INT_FMT.format(maxUses) + "</gray>";

        List<Component> lore = new ArrayList<>();
        lore.add(Component.empty());
        lore.add(noItalic("<gray>" + (indo ? "Rarity" : "Rarity") + ": " + cOpen + tier.getDisplayName() + cClose));
        lore.add(noItalic("<gray>Multiplier: " + cOpen + multStr + cClose));
        lore.add(noItalic("<gray>" + (indo ? "Pemakaian" : "Uses") + ": " + usesDisplay));
        lore.add(Component.empty());
        lore.add(noItalic(cOpen + (indo ? "Statistik:" : "Stats:") + cClose));
        lore.add(noItalic("<dark_gray> • <gray>" + (indo ? "Item Terjual" : "Items Sold") + ": <white>"
                + INT_FMT.format(soldItems) + "</white>"));
        lore.add(noItalic("<dark_gray> • <gray>" + (indo ? "Total Pendapatan" : "Total Earned") + ": <#55FF55>$"
                + MONEY_FMT.format(soldMoney) + "</#55FF55>"));
        lore.add(Component.empty());

        if (bedrock) {
            if (indo) {
                lore.add(noItalic(cOpen + "Tekan / Ketuk Chest: <gray>Cek total harga"));
                lore.add(noItalic(cOpen + "Gunakan / Sentuh Chest: <gray>Jual semua item"));
            } else {
                lore.add(noItalic(cOpen + "Tap / Break Chest: <gray>Inspect worth"));
                lore.add(noItalic(cOpen + "Use / Interact Chest: <gray>Sell all items"));
            }
        } else {
            if (indo) {
                lore.add(noItalic(cOpen + "Klik Kiri Chest: <gray>Cek total harga"));
                lore.add(noItalic(cOpen + "Klik Kanan Chest: <gray>Jual semua item"));
            } else {
                lore.add(noItalic(cOpen + "Left-Click Chest: <gray>Inspect worth"));
                lore.add(noItalic(cOpen + "Right-Click Chest: <gray>Sell all items"));
            }
        }

        meta.lore(lore);
        meta.setEnchantmentGlintOverride(true);
        pdc.set(keyRenderSig, PersistentDataType.STRING, sig);
        stack.setItemMeta(meta);
    }

    /*
     * Returns whether the given block is an allowed container for Sell Wand actions.
     */
    public boolean isAllowedContainer(@Nullable Block block) {
        if (block == null) {
            return false;
        }
        return allowedContainers.contains(block.getType()) && block.getState() instanceof Container;
    }

    /*
     * Inspects a container and reports total sellable items and estimated payout without consuming uses.
     */
    public void handleInspect(@NotNull Player player, @NotNull Block block, @NotNull ItemStack wand) {
        if (!enabled) {
            return;
        }
        BlockState state = block.getState();
        if (!(state instanceof Container container)) {
            return;
        }
        if (container.isLocked()) {
            plugin.getMessageService().sendStatus(player, MessageStatus.ERROR,
                    isIndonesian(player) ? "Container ini terkunci." : "This container is locked.");
            return;
        }

        refreshWandItem(wand, player, false);
        ItemMeta meta = wand.getItemMeta();
        if (meta == null) {
            return;
        }
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        SellWandTier tier = resolveTier(pdc);
        double wandMult = resolveWandMultiplier(pdc, tier);

        Inventory inv = container.getInventory();
        ShopManager shop = plugin.getShopManager();
        int totalItems = 0;
        double totalWorth = 0.0;

        for (ItemStack slot : inv.getContents()) {
            if (slot == null || slot.getType().isAir() || isSellWand(slot)) {
                continue;
            }
            ShopItem shopItem = shop.findSellableItem(slot);
            if (shopItem == null || !shopItem.canSell()) {
                continue;
            }
            double unitMult = computeCombinedMultiplier(player, shopItem.categoryId(), wandMult);
            totalItems += slot.getAmount();
            totalWorth += shopItem.sellPrice() * unitMult * slot.getAmount();
        }

        CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
        if (totalItems <= 0) {
            String msg = isIndonesian(player)
                    ? "Tidak ada item yang bisa dijual di dalam container ini."
                    : "No sellable items found in this container.";
            plugin.getMessageService().sendStatus(player, MessageStatus.WARNING, msg);
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            return;
        }

        String formattedWorth = primary.format(totalWorth);
        String msg = isIndonesian(player)
                ? "Inspect: " + MessageService.hl(MessageStatus.INFO, INT_FMT.format(totalItems) + " item")
                + " senilai " + MessageService.hl(MessageStatus.CONFIRM, formattedWorth)
                + " <gray>(Wand " + ShopBoostManager.formatMult(wandMult) + "x + ShopBoost)</gray>."
                : "Inspect: " + MessageService.hl(MessageStatus.INFO, INT_FMT.format(totalItems) + " items")
                + " worth " + MessageService.hl(MessageStatus.CONFIRM, formattedWorth)
                + " <gray>(Wand " + ShopBoostManager.formatMult(wandMult) + "x + ShopBoost)</gray>.";
        plugin.getMessageService().sendStatus(player, MessageStatus.INFO, msg);
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.7f, 1.3f);

        if (hologramEnabled) {
            spawnTemporaryHologram(block.getLocation(),
                    tier.getColorTag() + "Inspect: <#55FF55>" + formattedWorth + "</#55FF55>\n"
                            + "<gray>" + INT_FMT.format(totalItems) + " items</gray>");
        }
    }

    /*
     * Sells all eligible shop items from a container, applying additive ShopBoost + Sell Wand stacking.
     */
    public void handleSell(@NotNull Player player, @NotNull Block block, @NotNull ItemStack wand) {
        if (!enabled) {
            return;
        }
        BlockState state = block.getState();
        if (!(state instanceof Container container)) {
            return;
        }
        if (container.isLocked()) {
            plugin.getMessageService().sendStatus(player, MessageStatus.ERROR,
                    isIndonesian(player) ? "Container ini terkunci." : "This container is locked.");
            return;
        }

        refreshWandItem(wand, player, false);
        ItemMeta meta = wand.getItemMeta();
        if (meta == null) {
            return;
        }
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        SellWandTier tier = resolveTier(pdc);

        long cdMs = tier.getCooldownMs();
        if (cdMs > 0L) {
            long now = System.currentTimeMillis();
            long last = cooldowns.getOrDefault(player.getUniqueId(), 0L);
            long rem = (last + cdMs) - now;
            if (rem > 0L) {
                double sec = rem / 1000.0;
                String msg = isIndonesian(player)
                        ? "Tunggu " + MessageService.hl(MessageStatus.WARNING, String.format(Locale.US, "%.1fs", sec)) + " sebelum memakai Sell Wand lagi."
                        : "Please wait " + MessageService.hl(MessageStatus.WARNING, String.format(Locale.US, "%.1fs", sec)) + " before using Sell Wand again.";
                plugin.getMessageService().sendStatus(player, MessageStatus.WARNING, msg);
                return;
            }
        }

        int uses = pdc.getOrDefault(keyUses, PersistentDataType.INTEGER, tier.getDefaultUses());
        int maxUses = pdc.getOrDefault(keyMaxUses, PersistentDataType.INTEGER, tier.getDefaultUses());
        if (maxUses >= 0 && uses <= 0) {
            plugin.getMessageService().sendStatus(player, MessageStatus.ERROR,
                    isIndonesian(player) ? "Sell Wand ini sudah habis pemakaiannya!" : "This Sell Wand has no uses left!");
            return;
        }

        double wandMult = resolveWandMultiplier(pdc, tier);
        Inventory inv = container.getInventory();
        ShopManager shop = plugin.getShopManager();
        CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();

        int totalSoldItems = 0;
        Map<String, Double> earningsByCurrency = new LinkedHashMap<>();

        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack slot = inv.getItem(i);
            if (slot == null || slot.getType().isAir() || isSellWand(slot)) {
                continue;
            }
            ShopItem shopItem = shop.findSellableItem(slot);
            if (shopItem == null || !shopItem.canSell()) {
                continue;
            }
            int qty = slot.getAmount();
            double unitMult = computeCombinedMultiplier(player, shopItem.categoryId(), wandMult);
            double payout = shopItem.sellPrice() * unitMult * qty;
            if (payout <= 0.0) {
                continue;
            }
            String curId = shopItem.currencyId() != null && !shopItem.currencyId().isBlank()
                    ? shopItem.currencyId() : primary.id();
            earningsByCurrency.merge(curId, payout, Double::sum);
            totalSoldItems += qty;
            inv.setItem(i, null);
        }

        if (totalSoldItems <= 0) {
            String msg = isIndonesian(player)
                    ? "Tidak ada item yang bisa dijual di dalam container ini."
                    : "No sellable items found in this container.";
            plugin.getMessageService().sendStatus(player, MessageStatus.WARNING, msg);
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1.0f);
            return;
        }

        if (cdMs > 0L) {
            cooldowns.put(player.getUniqueId(), System.currentTimeMillis());
        }

        double primaryEarned = 0.0;
        for (Map.Entry<String, Double> entry : earningsByCurrency.entrySet()) {
            plugin.getEconomyManager().deposit(player.getUniqueId(), player.getName(), entry.getKey(), entry.getValue());
            if (entry.getKey().equalsIgnoreCase(primary.id())) {
                primaryEarned += entry.getValue();
            }
        }
        double totalMoneyDisplay = primaryEarned > 0.0
                ? primaryEarned
                : earningsByCurrency.values().stream().mapToDouble(Double::doubleValue).sum();

        long prevSoldItems = pdc.getOrDefault(keySoldItems, PersistentDataType.LONG, 0L);
        double prevSoldMoney = pdc.getOrDefault(keySoldMoney, PersistentDataType.DOUBLE, 0.0);
        pdc.set(keySoldItems, PersistentDataType.LONG, prevSoldItems + totalSoldItems);
        pdc.set(keySoldMoney, PersistentDataType.DOUBLE, prevSoldMoney + totalMoneyDisplay);

        boolean broken = false;
        if (maxUses >= 0) {
            int nextUses = uses - 1;
            pdc.set(keyUses, PersistentDataType.INTEGER, Math.max(0, nextUses));
            if (nextUses <= 0) {
                broken = true;
            }
        }
        wand.setItemMeta(meta);

        if (broken) {
            wand.setAmount(0);
            player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 1.0f, 0.9f);
        } else {
            refreshWandItem(wand, player, true);
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.85f, 1.25f);
        }

        String formattedMoney = primary.format(totalMoneyDisplay);
        String msg = isIndonesian(player)
                ? "Berhasil menjual " + MessageService.hl(MessageStatus.SUCCESS, INT_FMT.format(totalSoldItems) + " item")
                + " seharga " + MessageService.hl(MessageStatus.SUCCESS, formattedMoney) + "!"
                : "Sold " + MessageService.hl(MessageStatus.SUCCESS, INT_FMT.format(totalSoldItems) + " items")
                + " for " + MessageService.hl(MessageStatus.SUCCESS, formattedMoney) + "!";
        plugin.getMessageService().sendStatus(player, MessageStatus.SUCCESS, msg);

        if (broken) {
            plugin.getMessageService().sendStatus(player, MessageStatus.WARNING,
                    isIndonesian(player)
                            ? "Sell Wand kamu telah hancur karena pemakaian habis."
                            : "Your Sell Wand broke after running out of uses.");
        }

        if (hologramEnabled) {
            spawnTemporaryHologram(block.getLocation(),
                    "<#55FF55><bold>+" + formattedMoney + "</bold></#55FF55>\n"
                            + "<gray>" + INT_FMT.format(totalSoldItems) + " items</gray>");
        }
    }

    /*
     * Computes additive stacking between ShopBoost (Server + Personal) and Sell Wand multiplier,
     * capped at ShopBoost's maxTotalMultiplier (or wandMult if wandMult itself exceeds cap).
     */
    public double computeCombinedMultiplier(@NotNull Player player, @Nullable String categoryId, double wandMult) {
        ShopBoostManager boostMgr = plugin.getShopBoostManager();
        double shopBoost = boostMgr.getEffectiveMultiplier(player.getUniqueId(), categoryId);
        double cap = boostMgr.getMaxTotalMultiplier();
        if (wandMult >= 1.0) {
            double additive = shopBoost + (wandMult - 1.0);
            return Math.min(Math.max(cap, wandMult), additive);
        }
        return Math.max(0.1, shopBoost * wandMult);
    }

    /*
     * Spawns a temporary transparent full-brightness TextDisplay above the sold/inspected container.
     */
    private void spawnTemporaryHologram(@NotNull Location blockLoc, @NotNull String miniMessageText) {
        if (blockLoc.getWorld() == null) {
            return;
        }
        Location holoLoc = blockLoc.clone().add(0.5, 1.35, 0.5);
        Bukkit.getRegionScheduler().run(plugin, holoLoc, task -> {
            if (holoLoc.getWorld() == null) {
                return;
            }
            TextDisplay display = holoLoc.getWorld().spawn(holoLoc, TextDisplay.class, entity -> {
                entity.text(TextUtil.parse(miniMessageText));
                entity.setBillboard(Display.Billboard.CENTER);
                entity.setAlignment(TextDisplay.TextAlignment.CENTER);
                entity.setShadowed(true);
                entity.setSeeThrough(false);
                entity.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
                entity.setBrightness(new Display.Brightness(15, 15));
                entity.setPersistent(false);
            });
            activeHolograms.add(display);
            Bukkit.getRegionScheduler().runDelayed(plugin, holoLoc, removeTask -> {
                activeHolograms.remove(display);
                if (display.isValid()) {
                    display.remove();
                }
            }, hologramStayTicks);
        });
    }

    /*
     * Removes all temporary Sell Wand holograms cleanly on plugin disable.
     */
    public void shutdown() {
        for (TextDisplay display : new ArrayList<>(activeHolograms)) {
            if (display.isValid()) {
                display.remove();
            }
        }
        activeHolograms.clear();
        cooldowns.clear();
    }

    /*
     * Resolves the SellWandTier stored in PDC, falling back to the first tier if removed from config.
     */
    private @NotNull SellWandTier resolveTier(@NotNull PersistentDataContainer pdc) {
        String id = pdc.get(keyTier, PersistentDataType.STRING);
        SellWandTier tier = getTier(id);
        return tier != null ? tier : tiers.values().iterator().next();
    }

    /*
     * Resolves active multiplier: uses custom per-item override if set, otherwise live tier multiplier.
     */
    private double resolveWandMultiplier(@NotNull PersistentDataContainer pdc, @NotNull SellWandTier tier) {
        Double custom = pdc.get(keyCustomMult, PersistentDataType.DOUBLE);
        return (custom != null && custom > 0.0) ? custom : tier.getMultiplier();
    }

    /*
     * Checks whether the player has Indonesian language active.
     */
    private boolean isIndonesian(@NotNull Player player) {
        return plugin.getLanguageManager().getEffectiveLanguage(player).code().toLowerCase(Locale.ROOT).startsWith("id");
    }

    /*
     * Parses a MiniMessage string with italic explicitly disabled for clean item lore.
     */
    private static @NotNull Component noItalic(@NotNull String miniMessage) {
        return TextUtil.parse(miniMessage).decoration(TextDecoration.ITALIC, false);
    }

    /*
     * Capitalizes the first character of a string.
     */
    private static @NotNull String capitalize(@NotNull String input) {
        if (input.isEmpty()) {
            return input;
        }
        return Character.toUpperCase(input.charAt(0)) + input.substring(1).toLowerCase(Locale.ROOT);
    }
}
