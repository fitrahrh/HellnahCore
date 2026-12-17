package com.harukiyu.hellnahcore.enchant;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.database.DatabaseManager;
import com.harukiyu.hellnahcore.economy.CurrencyDefinition;
import com.harukiyu.hellnahcore.util.TextUtil;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;

/*
 * Central engine managing Weapon/Armor Upgrades (+1 to +10 -> 1 to 9 Custom Enchantment slots),
 * Blacksmith real-time Crucible Forge Queue crafting (with Money, Vanilla EXP, Vanilla Materials,
 * and locked success/failure RNG), 100%-apply book socketing/upgrading, and enchant extraction.
 */
public final class CustomEnchantManager {

    /*
     * Upgrade cost, required vanilla material, and success rate for target level (+1..+10).
     */
    public record UpgradeStep(
            int targetLevel,
            int chancePercent,
            double moneyCost,
            int expLevels,
            @NotNull Material material,
            int materialAmount
    ) {
        /*
         * Returns risk zone key ("safe", "danger", or "extreme").
         */
        public @NotNull String getRiskZoneKey() {
            if (targetLevel <= 3) {
                return "safe";
            }
            if (targetLevel <= 7) {
                return "danger";
            }
            return "extreme";
        }
    }

    /*
     * Single vanilla material requirement inside a Blacksmith forge recipe.
     */
    public record VanillaIngredient(@NotNull Material material, int amount) {
    }

    /*
     * Blacksmith crafting cost, wait duration, and success rate configuration for a tier or charm.
     */
    public record ForgeTierConfig(
            long durationSeconds,
            int successChancePercent,
            double moneyCost,
            int expLevels,
            @NotNull List<VanillaIngredient> materials
    ) {
    }

    /*
     * Outcome returned to Dialog UIs with inline localized feedback and optional broadcast notification.
     */
    public record ActionFeedback(boolean success, @NotNull String messageMiniMessage) {
    }

    /*
     * Outcome codes when applying a Custom Enchantment Book to an item.
     */
    public enum ApplyBookResult {
        SUCCESS,
        UPGRADED,
        UPGRADE_REQUIRED,
        INCOMPATIBLE_TARGET,
        NO_QUOTA_LEFT,
        ALREADY_MAX_LEVEL
    }

    private final HellnahCore plugin;
    private final DatabaseManager db;
    private final Map<Integer, UpgradeStep> upgradeSteps = new LinkedHashMap<>();
    private final Map<EnchantGroup, ForgeTierConfig> tierForgeConfigs = new LinkedHashMap<>();
    private final Map<UUID, List<ForgeEnchantOrder>> activeQueues = new ConcurrentHashMap<>();

    private boolean enabled = true;
    private int defaultQueueSlots = 2;
    private double extractCostMoney = 2500.0;
    private ForgeTierConfig charmForgeConfig;

    /*
     * Initializes CustomEnchantManager, loads custom-enchants.yml, and restores queued Blacksmith orders.
     */
    public CustomEnchantManager(@NotNull HellnahCore plugin, @NotNull DatabaseManager db) {
        this.plugin = plugin;
        this.db = db;
        reload();
        loadQueuesAsync();
    }

    /*
     * Reloads custom-enchants.yml rules, upgrade step tables, and Blacksmith forge tier recipes.
     */
    public synchronized void reload() {
        plugin.getConfigManager().ensureResource("custom-enchants.yml");
        plugin.getConfigManager().ensureResource("enchantments.yml");
        CustomEnchantType.reload(plugin.getDataFolder());
        File file = new File(plugin.getDataFolder(), "custom-enchants.yml");
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);

        this.enabled = yaml.getBoolean("enabled", true);
        this.defaultQueueSlots = Math.max(1, yaml.getInt("blacksmith.default-queue-slots", 2));
        this.extractCostMoney = Math.max(0.0, yaml.getDouble("blacksmith.extract-cost-money", 2500.0));

        upgradeSteps.clear();
        ConfigurationSection stepsSec = yaml.getConfigurationSection("upgrade.steps");
        for (int lvl = 1; lvl <= CustomEnchantData.MAX_UPGRADE_LEVEL; lvl++) {
            ConfigurationSection sec = stepsSec != null ? stepsSec.getConfigurationSection(String.valueOf(lvl)) : null;
            UpgradeStep step = parseUpgradeStep(lvl, sec);
            upgradeSteps.put(lvl, step);
        }

        tierForgeConfigs.clear();
        ConfigurationSection tiersSec = yaml.getConfigurationSection("blacksmith.tiers");
        for (EnchantGroup group : EnchantGroup.values()) {
            ConfigurationSection sec = tiersSec != null ? tiersSec.getConfigurationSection(group.name()) : null;
            tierForgeConfigs.put(group, parseTierConfig(group, sec));
        }

        ConfigurationSection charmSec = yaml.getConfigurationSection("blacksmith.protection-charm");
        this.charmForgeConfig = parseCharmConfig(charmSec);
    }

    /*
     * Returns whether the Custom Enchant & Weapon Upgrade system is enabled.
     */
    public boolean isEnabled() {
        return enabled;
    }

    /*
     * Returns the extraction Money cost for removing an applied Custom Enchant back into a Book.
     */
    public double getExtractCostMoney() {
        return extractCostMoney;
    }

    /*
     * Returns the UpgradeStep specification for the given target level (+1..+10).
     */
    public @NotNull UpgradeStep getUpgradeStep(int targetLevel) {
        int clamped = Math.max(1, Math.min(CustomEnchantData.MAX_UPGRADE_LEVEL, targetLevel));
        return upgradeSteps.getOrDefault(clamped, parseUpgradeStep(clamped, null));
    }

    /*
     * Returns Blacksmith crafting configuration for the given EnchantGroup rarity tier.
     */
    public @NotNull ForgeTierConfig getTierForgeConfig(@NotNull EnchantGroup group) {
        return tierForgeConfigs.getOrDefault(group, parseTierConfig(group, null));
    }

    /*
     * Returns Blacksmith crafting configuration for Protection Charms.
     */
    public @NotNull ForgeTierConfig getCharmForgeConfig() {
        return charmForgeConfig;
    }

    /*
     * Resolves a player's active Blacksmith queue slot limit honoring hellnahcore.blacksmith.slots.<N>.
     */
    public int getMaxQueueSlots(@NotNull Player player) {
        int max = defaultQueueSlots;
        for (int n = 10; n >= 1; n--) {
            if (player.hasPermission("hellnahcore.blacksmith.slots." + n)) {
                max = Math.max(max, n);
                break;
            }
        }
        return max;
    }

    /*
     * Returns an immutable snapshot list of active Blacksmith forge orders for a player UUID.
     */
    public @NotNull List<ForgeEnchantOrder> getQueueOrders(@NotNull UUID uuid) {
        List<ForgeEnchantOrder> list = activeQueues.get(uuid);
        return list != null ? List.copyOf(list) : List.of();
    }

    /*
     * Counts strictly pure vanilla items of a Material (ignoring custom Enchant Books and Protection Charms).
     */
    public static int countVanillaMaterial(@NotNull Player player, @NotNull Material mat) {
        int total = 0;
        ItemStack[] contents = player.getInventory().getStorageContents();
        if (contents == null) {
            return 0;
        }
        for (ItemStack item : contents) {
            if (item != null && item.getType() == mat && !CustomEnchantData.isSpecialEnchantItem(item)) {
                total += item.getAmount();
            }
        }
        return total;
    }

    /*
     * Consumes strictly pure vanilla items of a Material safely from storage inventory.
     */
    public static boolean consumeVanillaMaterial(@NotNull Player player, @NotNull Material mat, int amount) {
        if (amount <= 0) {
            return true;
        }
        if (countVanillaMaterial(player, mat) < amount) {
            return false;
        }
        int remaining = amount;
        ItemStack[] contents = player.getInventory().getStorageContents();
        if (contents == null) {
            return false;
        }
        for (int i = 0; i < contents.length && remaining > 0; i++) {
            ItemStack item = contents[i];
            if (item != null && item.getType() == mat && !CustomEnchantData.isSpecialEnchantItem(item)) {
                int take = Math.min(remaining, item.getAmount());
                remaining -= take;
                if (item.getAmount() - take <= 0) {
                    player.getInventory().setItem(i, null);
                } else {
                    item.setAmount(item.getAmount() - take);
                }
            }
        }
        return remaining <= 0;
    }

    /*
     * Counts authentic Forge Protection Charms in the player's storage inventory.
     */
    public static int countProtectionCharms(@NotNull Player player) {
        int total = 0;
        ItemStack[] contents = player.getInventory().getStorageContents();
        if (contents == null) {
            return 0;
        }
        for (ItemStack item : contents) {
            if (CustomEnchantData.isProtectionCharm(item)) {
                total += item.getAmount();
            }
        }
        return total;
    }

    /*
     * Consumes one Forge Protection Charm from storage inventory.
     */
    public static boolean consumeProtectionCharm(@NotNull Player player) {
        ItemStack[] contents = player.getInventory().getStorageContents();
        if (contents == null) {
            return false;
        }
        for (int i = 0; i < contents.length; i++) {
            ItemStack item = contents[i];
            if (CustomEnchantData.isProtectionCharm(item)) {
                if (item.getAmount() <= 1) {
                    player.getInventory().setItem(i, null);
                } else {
                    item.setAmount(item.getAmount() - 1);
                }
                return true;
            }
        }
        return false;
    }

    /*
     * Attempts to upgrade the player's Main-Hand vanilla weapon or armor by +1 level (up to +10),
     * consuming Money, Vanilla EXP Levels, and Vanilla Materials. Protects +4..+10 via Protection Charm if carried.
     */
    public @NotNull ActionFeedback attemptUpgrade(@NotNull Player player) {
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (!EnchantTargetCategory.isUpgradeableItem(hand.getType())) {
            return new ActionFeedback(false, lm("dialog.enchant_fb_hold_item", player));
        }
        int curLevel = CustomEnchantData.getUpgradeLevel(hand);
        if (curLevel >= CustomEnchantData.MAX_UPGRADE_LEVEL) {
            return new ActionFeedback(false, lm("dialog.enchant_fb_max_upgrade", player));
        }
        UpgradeStep step = getUpgradeStep(curLevel + 1);
        CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();

        if (!plugin.getEconomyManager().has(player.getUniqueId(), primary.id(), step.moneyCost())) {
            return new ActionFeedback(false, lm("dialog.enchant_fb_need_money", player)
                    .replace("<money>", primary.format(step.moneyCost())));
        }
        if (player.getLevel() < step.expLevels()) {
            return new ActionFeedback(false, lm("dialog.enchant_fb_need_exp", player)
                    .replace("<exp>", String.valueOf(step.expLevels())));
        }
        if (countVanillaMaterial(player, step.material()) < step.materialAmount()) {
            return new ActionFeedback(false, lm("dialog.enchant_fb_need_mat", player)
                    .replace("<amount>", String.valueOf(step.materialAmount()))
                    .replace("<mat>", TextUtil.toSmallCaps(step.material().name()).toLowerCase(Locale.ROOT)));
        }

        plugin.getEconomyManager().withdraw(player.getUniqueId(), player.getName(), primary.id(), step.moneyCost());
        player.setLevel(Math.max(0, player.getLevel() - step.expLevels()));
        consumeVanillaMaterial(player, step.material(), step.materialAmount());

        boolean success = ThreadLocalRandom.current().nextInt(100) < step.chancePercent();
        String itemName = formatMaterialDisplay(hand.getType());

        if (success) {
            int nextLvl = curLevel + 1;
            CustomEnchantData.setUpgradeLevel(hand, nextLvl);
            player.getInventory().setItemInMainHand(hand);
            plugin.getWorthDisplayManager().refreshInventory(player);
            player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_USE, 0.9f, 1.3f);
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.4f);
            player.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, player.getLocation().add(0, 1.0, 0), 18, 0.4, 0.4, 0.4);

            if (nextLvl >= 8) {
                for (Player online : Bukkit.getOnlinePlayers()) {
                    plugin.getMessageService().sendKey(online, "enchant.broadcast_upgrade_success",
                            Placeholder.unparsed("player", player.getName()),
                            Placeholder.unparsed("item", itemName),
                            Placeholder.unparsed("level", "+" + nextLvl));
                }
            }
            String fb = lm("dialog.enchant_fb_upgrade_ok", player)
                    .replace("<level>", "+" + nextLvl)
                    .replace("<slots>", String.valueOf(CustomEnchantData.getUnlockedQuota(nextLvl)));
            return new ActionFeedback(true, fb);
        }

        if (step.targetLevel() <= 3) {
            player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.7f, 0.8f);
            return new ActionFeedback(false, lm("dialog.enchant_fb_upgrade_safe_fail", player)
                    .replace("<level>", "+" + curLevel));
        }

        if (consumeProtectionCharm(player)) {
            player.playSound(player.getLocation(), Sound.ITEM_SHIELD_BLOCK, 0.9f, 1.2f);
            plugin.getWorthDisplayManager().refreshInventory(player);
            return new ActionFeedback(false, lm("dialog.enchant_fb_upgrade_charm_saved", player)
                    .replace("<level>", "+" + curLevel));
        }

        if (step.targetLevel() <= 7) {
            int nextLvl = Math.max(0, curLevel - 1);
            CustomEnchantData.setUpgradeLevel(hand, nextLvl);
            player.getInventory().setItemInMainHand(hand);
            plugin.getWorthDisplayManager().refreshInventory(player);
            player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.9f, 0.6f);
            return new ActionFeedback(false, lm("dialog.enchant_fb_upgrade_downgrade", player)
                    .replace("<level>", "+" + nextLvl));
        }

        boolean shattered = ThreadLocalRandom.current().nextBoolean();
        if (shattered) {
            player.getInventory().setItemInMainHand(null);
            plugin.getWorthDisplayManager().refreshInventory(player);
            player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 1.0f, 0.7f);
            player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_DESTROY, 0.8f, 0.9f);
            for (Player online : Bukkit.getOnlinePlayers()) {
                plugin.getMessageService().sendKey(online, "enchant.broadcast_upgrade_shattered",
                        Placeholder.unparsed("player", player.getName()),
                        Placeholder.unparsed("item", itemName),
                        Placeholder.unparsed("level", "+" + step.targetLevel()));
            }
            return new ActionFeedback(false, lm("dialog.enchant_fb_upgrade_shattered", player));
        }

        int nextLvl = Math.max(0, curLevel - 2);
        CustomEnchantData.setUpgradeLevel(hand, nextLvl);
        player.getInventory().setItemInMainHand(hand);
        plugin.getWorthDisplayManager().refreshInventory(player);
        player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.9f, 0.5f);
        return new ActionFeedback(false, lm("dialog.enchant_fb_upgrade_downgrade", player)
                .replace("<level>", "+" + nextLvl));
    }

    /*
     * Submits a new Custom Enchantment Book crafting order into the player's Blacksmith Forge Queue.
     */
    public @NotNull ActionFeedback startEnchantForge(@NotNull Player player, @NotNull CustomEnchantType type) {
        return submitForgeOrder(player, type.getId(), 1, false, getTierForgeConfig(type.getGroup()));
    }

    /*
     * Submits a new Forge Protection Charm crafting order into the player's Blacksmith Forge Queue.
     */
    public @NotNull ActionFeedback startCharmForge(@NotNull Player player) {
        return submitForgeOrder(player, "protection_charm", 1, true, charmForgeConfig);
    }

    /*
     * Validates queue capacity and costs, deducts resources, locks RNG roll, and saves the forge order to SQL.
     */
    private @NotNull ActionFeedback submitForgeOrder(@NotNull Player player,
                                                     @NotNull String enchantId,
                                                     int enchantLevel,
                                                     boolean isCharm,
                                                     @NotNull ForgeTierConfig cfg) {
        List<ForgeEnchantOrder> queue = activeQueues.computeIfAbsent(player.getUniqueId(), k -> new CopyOnWriteArrayList<>());
        if (queue.size() >= getMaxQueueSlots(player)) {
            return new ActionFeedback(false, lm("dialog.enchant_fb_queue_full", player));
        }
        CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
        if (!plugin.getEconomyManager().has(player.getUniqueId(), primary.id(), cfg.moneyCost())) {
            return new ActionFeedback(false, lm("dialog.enchant_fb_need_money", player)
                    .replace("<money>", primary.format(cfg.moneyCost())));
        }
        if (player.getLevel() < cfg.expLevels()) {
            return new ActionFeedback(false, lm("dialog.enchant_fb_need_exp", player)
                    .replace("<exp>", String.valueOf(cfg.expLevels())));
        }
        for (VanillaIngredient ing : cfg.materials()) {
            if (countVanillaMaterial(player, ing.material()) < ing.amount()) {
                return new ActionFeedback(false, lm("dialog.enchant_fb_need_mat", player)
                        .replace("<amount>", String.valueOf(ing.amount()))
                        .replace("<mat>", formatMaterialDisplay(ing.material())));
            }
        }

        plugin.getEconomyManager().withdraw(player.getUniqueId(), player.getName(), primary.id(), cfg.moneyCost());
        player.setLevel(Math.max(0, player.getLevel() - cfg.expLevels()));
        for (VanillaIngredient ing : cfg.materials()) {
            consumeVanillaMaterial(player, ing.material(), ing.amount());
        }

        long now = System.currentTimeMillis();
        long completeAt = now + (Math.max(5L, cfg.durationSeconds()) * 1000L);
        boolean success = ThreadLocalRandom.current().nextInt(100) < cfg.successChancePercent();
        ForgeEnchantOrder order = new ForgeEnchantOrder(
                UUID.randomUUID().toString(),
                player.getUniqueId(),
                enchantId,
                enchantLevel,
                isCharm,
                now,
                completeAt,
                success
        );
        queue.add(order);
        insertOrderAsync(order);
        player.playSound(player.getLocation(), Sound.BLOCK_BLASTFURNACE_FIRE_CRACKLE, 0.8f, 1.1f);

        return new ActionFeedback(true, lm("dialog.enchant_fb_forge_started", player)
                .replace("<time>", order.getFormattedRemaining()));
    }

    /*
     * Claims a completed Blacksmith Forge order, granting the crafted Book/Charm on success or failure notice on fail.
     */
    public @NotNull ActionFeedback claimForgeOrder(@NotNull Player player, @NotNull String orderId) {
        List<ForgeEnchantOrder> queue = activeQueues.get(player.getUniqueId());
        if (queue == null) {
            return new ActionFeedback(false, lm("dialog.enchant_fb_order_missing", player));
        }
        ForgeEnchantOrder target = null;
        for (ForgeEnchantOrder o : queue) {
            if (o.id().equals(orderId)) {
                target = o;
                break;
            }
        }
        if (target == null) {
            return new ActionFeedback(false, lm("dialog.enchant_fb_order_missing", player));
        }
        if (!target.isCompleted()) {
            return new ActionFeedback(false, lm("dialog.enchant_fb_order_not_ready", player)
                    .replace("<time>", target.getFormattedRemaining()));
        }
        queue.remove(target);
        deleteOrderAsync(target.id());

        if (!target.rollSuccess()) {
            player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 0.8f, 0.8f);
            return new ActionFeedback(false, lm("dialog.enchant_fb_forge_failed", player));
        }

        ItemStack reward;
        String outputName;
        if (target.charm()) {
            reward = CustomEnchantData.createProtectionCharm(1);
            outputName = "Protection Charm";
        } else {
            CustomEnchantType type = CustomEnchantType.fromId(target.enchantId());
            if (type == null) {
                type = CustomEnchantType.fromId("decapitation");
            }
            if (type == null) {
                type = CustomEnchantType.values().iterator().next();
            }
            reward = CustomEnchantData.createEnchantBook(type, target.enchantLevel());
            outputName = type.getDisplayName() + " " + CustomEnchantData.toRoman(target.enchantLevel());
            if (type.getGroup().getRarityOrder() >= EnchantGroup.LEGENDARY.getRarityOrder()) {
                for (Player online : Bukkit.getOnlinePlayers()) {
                    plugin.getMessageService().sendKey(online, "enchant.broadcast_forge_success",
                            Placeholder.unparsed("player", player.getName()),
                            Placeholder.unparsed("book", outputName));
                }
            }
        }

        Map<Integer, ItemStack> overflow = player.getInventory().addItem(reward);
        for (ItemStack extra : overflow.values()) {
            if (extra != null && !extra.getType().isAir()) {
                player.getWorld().dropItemNaturally(player.getLocation(), extra);
            }
        }
        plugin.getWorthDisplayManager().refreshInventory(player);
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.3f);
        return new ActionFeedback(true, lm("dialog.enchant_fb_forge_claimed", player)
                .replace("<item>", outputName));
    }

    /*
     * Applies a Custom Enchantment Book onto an equipment ItemStack at 100% success rate,
     * respecting upgrade quota limits and combining/upgrading duplicate enchants cleanly.
     */
    public @NotNull ApplyBookResult applyBookToItem(@NotNull ItemStack targetItem, @NotNull CustomEnchantData.EnchantBookPayload book) {
        if (!EnchantTargetCategory.isUpgradeableItem(targetItem.getType())) {
            return ApplyBookResult.INCOMPATIBLE_TARGET;
        }
        CustomEnchantType type = book.type();
        if (!type.matchesTarget(targetItem.getType())) {
            return ApplyBookResult.INCOMPATIBLE_TARGET;
        }
        int upgradeLvl = CustomEnchantData.getUpgradeLevel(targetItem);
        int maxQuota = CustomEnchantData.getUnlockedQuota(upgradeLvl);
        if (maxQuota <= 0) {
            return ApplyBookResult.UPGRADE_REQUIRED;
        }

        Map<CustomEnchantType, Integer> current = CustomEnchantData.getEnchants(targetItem);
        Integer existingLvl = current.get(type);
        if (existingLvl != null) {
            if (existingLvl >= type.getMaxLevel()) {
                return ApplyBookResult.ALREADY_MAX_LEVEL;
            }
            int nextLvl = (existingLvl.equals(book.level()))
                    ? Math.min(type.getMaxLevel(), existingLvl + 1)
                    : Math.max(existingLvl, book.level());
            if (nextLvl <= existingLvl) {
                return ApplyBookResult.ALREADY_MAX_LEVEL;
            }
            current.put(type, nextLvl);
            CustomEnchantData.setEnchants(targetItem, current);
            return ApplyBookResult.UPGRADED;
        }

        if (current.size() >= maxQuota) {
            return ApplyBookResult.NO_QUOTA_LEFT;
        }
        current.put(type, Math.min(type.getMaxLevel(), book.level()));
        CustomEnchantData.setEnchants(targetItem, current);
        return ApplyBookResult.SUCCESS;
    }

    /*
     * Extracts an attached Custom Enchantment from the player's Main-Hand item back into a 100%-apply Book.
     */
    public @NotNull ActionFeedback extractEnchant(@NotNull Player player, @NotNull CustomEnchantType type) {
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (!EnchantTargetCategory.isUpgradeableItem(hand.getType())) {
            return new ActionFeedback(false, lm("dialog.enchant_fb_hold_item", player));
        }
        Map<CustomEnchantType, Integer> current = CustomEnchantData.getEnchants(hand);
        Integer level = current.get(type);
        if (level == null) {
            return new ActionFeedback(false, lm("dialog.enchant_fb_not_installed", player));
        }
        CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
        if (!plugin.getEconomyManager().has(player.getUniqueId(), primary.id(), extractCostMoney)) {
            return new ActionFeedback(false, lm("dialog.enchant_fb_need_money", player)
                    .replace("<money>", primary.format(extractCostMoney)));
        }

        plugin.getEconomyManager().withdraw(player.getUniqueId(), player.getName(), primary.id(), extractCostMoney);
        current.remove(type);
        CustomEnchantData.setEnchants(hand, current);
        player.getInventory().setItemInMainHand(hand);

        ItemStack book = CustomEnchantData.createEnchantBook(type, level);
        Map<Integer, ItemStack> overflow = player.getInventory().addItem(book);
        for (ItemStack extra : overflow.values()) {
            if (extra != null && !extra.getType().isAir()) {
                player.getWorld().dropItemNaturally(player.getLocation(), extra);
            }
        }
        plugin.getWorthDisplayManager().refreshInventory(player);
        player.playSound(player.getLocation(), Sound.BLOCK_GRINDSTONE_USE, 0.8f, 1.2f);
        String bookName = type.getDisplayName() + " " + CustomEnchantData.toRoman(level);
        return new ActionFeedback(true, lm("dialog.enchant_fb_extracted", player)
                .replace("<book>", bookName));
    }

    /*
     * Formats a Material enum into clean Title Case text for dialog display.
     */
    public static @NotNull String formatMaterialDisplay(@NotNull Material mat) {
        String[] words = mat.name().toLowerCase(Locale.ROOT).split("_");
        StringBuilder sb = new StringBuilder();
        for (String word : words) {
            if (word.isEmpty()) {
                continue;
            }
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            sb.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return sb.toString();
    }

    /*
     * Flushes any pending state cleanly during plugin shutdown.
     */
    public void shutdown() {
    }

    /*
     * Parses a configured upgrade step entry with balanced default fallbacks.
     */
    private static @NotNull UpgradeStep parseUpgradeStep(int lvl, @Nullable ConfigurationSection sec) {
        if (sec != null) {
            Material mat = Material.matchMaterial(Objects.requireNonNullElse(sec.getString("material"), "DIAMOND").trim().toUpperCase(Locale.ROOT));
            if (mat == null || mat.isAir()) {
                mat = Material.DIAMOND;
            }
            return new UpgradeStep(
                    lvl,
                    Math.max(1, Math.min(100, sec.getInt("chance-percent", 50))),
                    Math.max(0.0, sec.getDouble("money", 1000.0 * lvl)),
                    Math.max(0, sec.getInt("exp-levels", lvl * 3)),
                    mat,
                    Math.max(1, sec.getInt("amount", 4))
            );
        }
        return new UpgradeStep(lvl, Math.max(10, 100 - (lvl * 9)), 1000.0 * lvl, lvl * 3, Material.DIAMOND, 4);
    }

    /*
     * Parses a Blacksmith forge tier recipe entry from custom-enchants.yml.
     */
    private static @NotNull ForgeTierConfig parseTierConfig(@NotNull EnchantGroup group, @Nullable ConfigurationSection sec) {
        if (sec != null) {
            List<VanillaIngredient> ings = parseIngredients(sec.getStringList("materials"));
            return new ForgeTierConfig(
                    Math.max(5L, sec.getLong("duration-seconds", 120L)),
                    Math.max(1, Math.min(100, sec.getInt("success-chance", 70))),
                    Math.max(0.0, sec.getDouble("money", 2000.0)),
                    Math.max(0, sec.getInt("exp-levels", 10)),
                    ings
            );
        }
        long dur = group.getRarityOrder() * 60L;
        int chance = Math.max(40, 95 - (group.getRarityOrder() * 8));
        return new ForgeTierConfig(dur, chance, 1000.0 * group.getRarityOrder(), group.getRarityOrder() * 5,
                List.of(new VanillaIngredient(Material.BOOK, 1), new VanillaIngredient(Material.DIAMOND, 2)));
    }

    /*
     * Parses Protection Charm forge recipe settings from custom-enchants.yml.
     */
    private static @NotNull ForgeTierConfig parseCharmConfig(@Nullable ConfigurationSection sec) {
        if (sec != null) {
            return new ForgeTierConfig(
                    Math.max(5L, sec.getLong("duration-seconds", 180L)),
                    Math.max(1, Math.min(100, sec.getInt("success-chance", 80))),
                    Math.max(0.0, sec.getDouble("money", 5000.0)),
                    Math.max(0, sec.getInt("exp-levels", 15)),
                    parseIngredients(sec.getStringList("materials"))
            );
        }
        return new ForgeTierConfig(180L, 80, 5000.0, 15,
                List.of(new VanillaIngredient(Material.AMETHYST_SHARD, 8), new VanillaIngredient(Material.DIAMOND, 2)));
    }

    /*
     * Parses MATERIAL:AMOUNT config entries into immutable VanillaIngredient instances.
     */
    private static @NotNull List<VanillaIngredient> parseIngredients(@NotNull List<String> raw) {
        List<VanillaIngredient> list = new ArrayList<>();
        for (String line : raw) {
            if (line == null || line.isBlank()) {
                continue;
            }
            String[] parts = line.split(":");
            Material mat = Material.matchMaterial(parts[0].trim().toUpperCase(Locale.ROOT));
            if (mat == null || mat.isAir()) {
                continue;
            }
            int amt = 1;
            if (parts.length >= 2) {
                try {
                    amt = Math.max(1, Integer.parseInt(parts[1].trim()));
                } catch (NumberFormatException ignored) {
                    amt = 1;
                }
            }
            list.add(new VanillaIngredient(mat, amt));
        }
        return list;
    }

    /*
     * Restores persisted Blacksmith queue entries asynchronously on startup.
     */
    private void loadQueuesAsync() {
        db.executeAsync(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("SELECT * FROM " + db.getPrefix() + "blacksmith_queue ORDER BY start_at ASC");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    UUID uuid = UUID.fromString(rs.getString("player_uuid"));
                    ForgeEnchantOrder order = new ForgeEnchantOrder(
                            rs.getString("id"),
                            uuid,
                            Objects.requireNonNullElse(rs.getString("enchant_id"), "decapitation"),
                            Math.max(1, rs.getInt("enchant_level")),
                            rs.getBoolean("is_charm"),
                            rs.getLong("start_at"),
                            rs.getLong("complete_at"),
                            rs.getBoolean("roll_success")
                    );
                    activeQueues.computeIfAbsent(uuid, k -> new CopyOnWriteArrayList<>()).add(order);
                }
            }
        });
    }

    /*
     * Persists a newly submitted Blacksmith forge order asynchronously to hn_blacksmith_queue.
     */
    private void insertOrderAsync(@NotNull ForgeEnchantOrder order) {
        db.executeAsync(conn -> {
            String sql = "INSERT INTO " + db.getPrefix() + "blacksmith_queue (id, player_uuid, enchant_id, enchant_level, is_charm, start_at, complete_at, roll_success) VALUES (?, ?, ?, ?, ?, ?, ?, ?)";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, order.id());
                ps.setString(2, order.playerUuid().toString());
                ps.setString(3, order.enchantId());
                ps.setInt(4, order.enchantLevel());
                ps.setBoolean(5, order.charm());
                ps.setLong(6, order.startAtMs());
                ps.setLong(7, order.completeAtMs());
                ps.setBoolean(8, order.rollSuccess());
                ps.executeUpdate();
            }
        });
    }

    /*
     * Removes a claimed Blacksmith forge order asynchronously from hn_blacksmith_queue.
     */
    private void deleteOrderAsync(@NotNull String orderId) {
        db.executeAsync(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM " + db.getPrefix() + "blacksmith_queue WHERE id = ?")) {
                ps.setString(1, orderId);
                ps.executeUpdate();
            }
        });
    }

    /*
     * Shorthand localization helper.
     */
    private @NotNull String lm(@NotNull String key, @NotNull Player player) {
        return plugin.getLanguageManager().getRaw(key, player);
    }
}
