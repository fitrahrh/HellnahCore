package com.harukiyu.hellnahcore.enchant;

import com.harukiyu.hellnahcore.util.TextUtil;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.TooltipDisplay;
import org.bukkit.FireworkEffect;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkEffectMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/*
 * Handles PersistentDataContainer (PDC) storage for upgraded vanilla weapons/armor (+0 to +10),
 * unlocked Custom Enchantment quota slots (0 to 9 matching AdvancedEnchantments slots.max=9),
 * 100%-apply Enchantment Books, and single-use Protection Charms.
 */
public final class CustomEnchantData {

    public static final int MAX_UPGRADE_LEVEL = 10;
    public static final int MAX_ENCHANT_SLOTS = 9;

    public static final NamespacedKey KEY_UPGRADE_LEVEL = new NamespacedKey("hellnahcore", "upgrade_level");
    public static final NamespacedKey KEY_ENCHANTS = new NamespacedKey("hellnahcore", "custom_enchants");
    public static final NamespacedKey KEY_ENCHANT_BOOK = new NamespacedKey("hellnahcore", "enchant_book");
    public static final NamespacedKey KEY_RANDOM_BOOK = new NamespacedKey("hellnahcore", "random_book");
    public static final NamespacedKey KEY_PROTECTION_CHARM = new NamespacedKey("hellnahcore", "protection_charm");

    /*
     * Parsed payload representing a physical 100%-apply Custom Enchantment Book item.
     */
    public record EnchantBookPayload(@NotNull CustomEnchantType type, int level) {
    }

    /*
     * Prevents instantiation of utility class.
     */
    private CustomEnchantData() {
    }

    /*
     * Returns the current weapon/armor upgrade level (0 to 10).
     */
    public static int getUpgradeLevel(@Nullable ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return 0;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return 0;
        }
        Integer lvl = meta.getPersistentDataContainer().get(KEY_UPGRADE_LEVEL, PersistentDataType.INTEGER);
        return lvl != null ? Math.max(0, Math.min(MAX_UPGRADE_LEVEL, lvl)) : 0;
    }

    /*
     * Sets the weapon/armor upgrade level (0 removes the tag).
     */
    public static void setUpgradeLevel(@NotNull ItemStack item, int level) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return;
        }
        int clamped = Math.max(0, Math.min(MAX_UPGRADE_LEVEL, level));
        if (clamped == 0) {
            meta.getPersistentDataContainer().remove(KEY_UPGRADE_LEVEL);
        } else {
            meta.getPersistentDataContainer().set(KEY_UPGRADE_LEVEL, PersistentDataType.INTEGER, clamped);
        }
        item.setItemMeta(meta);
    }

    /*
     * Maps upgrade level (+0..+10) to unlocked Custom Enchantment quota slots (0..9).
     * +0 grants 0 slots; +1..+8 grant 1..8 slots; +9 and +10 grant the full 9-slot AdvancedEnchantments cap.
     */
    public static int getUnlockedQuota(int upgradeLevel) {
        if (upgradeLevel <= 0) {
            return 0;
        }
        return Math.min(MAX_ENCHANT_SLOTS, upgradeLevel);
    }

    /*
     * Returns unlocked Custom Enchantment quota slots for an ItemStack.
     */
    public static int getUnlockedQuota(@Nullable ItemStack item) {
        if (item == null || !EnchantTargetCategory.isUpgradeableItem(item.getType())) {
            return 0;
        }
        return getUnlockedQuota(getUpgradeLevel(item));
    }

    /*
     * Returns the passive weapon attack damage bonus percentage granted by upgrade milestones:
     * +4..+6 grants +3%, +7..+9 grants +5%, and +10 grants +10%.
     */
    public static int getWeaponDamageBonusPercent(int upgradeLevel) {
        if (upgradeLevel >= 10) {
            return 10;
        }
        if (upgradeLevel >= 7) {
            return 5;
        }
        if (upgradeLevel >= 4) {
            return 3;
        }
        return 0;
    }

    /*
     * Returns the passive weapon attack damage bonus percentage for an ItemStack (0 for non-weapons).
     */
    public static int getWeaponDamageBonusPercent(@Nullable ItemStack item) {
        if (item == null || !EnchantTargetCategory.isWeapon(item.getType())) {
            return 0;
        }
        return getWeaponDamageBonusPercent(getUpgradeLevel(item));
    }

    /*
     * Returns the passive per-piece armor damage reduction percentage granted by upgrade milestones:
     * +4..+6 grants 1.5%, +7..+9 grants 3.0%, and +10 grants 5.0% (max 20% for a full 4-piece +10 set).
     */
    public static double getArmorDamageReductionPercent(int upgradeLevel) {
        if (upgradeLevel >= 10) {
            return 5.0;
        }
        if (upgradeLevel >= 7) {
            return 3.0;
        }
        if (upgradeLevel >= 4) {
            return 1.5;
        }
        return 0.0;
    }

    /*
     * Returns the passive per-piece armor damage reduction percentage for an ItemStack (0 for non-armor).
     */
    public static double getArmorDamageReductionPercent(@Nullable ItemStack item) {
        if (item == null || item.getType().isAir() || !EnchantTargetCategory.isArmor(item.getType())) {
            return 0.0;
        }
        return getArmorDamageReductionPercent(getUpgradeLevel(item));
    }

    /*
     * Returns the passive per-piece armor Max HP bonus granted by upgrade milestones:
     * +4..+6 grants +5 HP, +7..+9 grants +12 HP, and +10 grants +25 HP (max +100 HP for a full 4-piece +10 set).
     */
    public static double getArmorHealthBonus(int upgradeLevel) {
        if (upgradeLevel >= 10) {
            return 25.0;
        }
        if (upgradeLevel >= 7) {
            return 12.0;
        }
        if (upgradeLevel >= 4) {
            return 5.0;
        }
        return 0.0;
    }

    /*
     * Returns the passive per-piece armor Max HP bonus for an ItemStack (0 for non-armor).
     */
    public static double getArmorHealthBonus(@Nullable ItemStack item) {
        if (item == null || item.getType().isAir() || !EnchantTargetCategory.isArmor(item.getType())) {
            return 0.0;
        }
        return getArmorHealthBonus(getUpgradeLevel(item));
    }

    /*
     * Computes total equipped armor upgrade damage reduction percentage across all 4 slots (capped at 20%).
     */
    public static double getTotalEquippedArmorReductionPercent(@NotNull org.bukkit.entity.Player player) {
        double total = 0.0;
        ItemStack @Nullable [] armor = player.getInventory().getArmorContents();
        if (armor != null) {
            for (ItemStack piece : armor) {
                total += getArmorDamageReductionPercent(piece);
            }
        }
        return Math.min(20.0, total);
    }

    /*
     * Computes total equipped armor upgrade Max HP bonus across all 4 slots (max +100 HP).
     */
    public static double getTotalEquippedArmorHealthBonus(@NotNull org.bukkit.entity.Player player) {
        double total = 0.0;
        ItemStack @Nullable [] armor = player.getInventory().getArmorContents();
        if (armor != null) {
            for (ItemStack piece : armor) {
                total += getArmorHealthBonus(piece);
            }
        }
        return Math.min(100.0, total);
    }

    /*
     * Returns all Custom Enchantments attached to an ItemStack sorted by rarity (highest first) then name.
     */
    public static @NotNull Map<CustomEnchantType, Integer> getEnchants(@Nullable ItemStack item) {
        Map<CustomEnchantType, Integer> raw = new LinkedHashMap<>();
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return raw;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return raw;
        }
        String encoded = meta.getPersistentDataContainer().get(KEY_ENCHANTS, PersistentDataType.STRING);
        if (encoded == null || encoded.isBlank()) {
            return raw;
        }
        for (String entry : encoded.split(";")) {
            int sep = entry.indexOf(':');
            if (sep <= 0) {
                continue;
            }
            CustomEnchantType type = CustomEnchantType.fromId(entry.substring(0, sep));
            if (type == null) {
                continue;
            }
            try {
                int lvl = Integer.parseInt(entry.substring(sep + 1).trim());
                if (lvl >= 1) {
                    raw.put(type, Math.min(type.getMaxLevel(), lvl));
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return sortEnchants(raw);
    }

    /*
     * Persists a map of Custom Enchantments onto an ItemStack sorted cleanly by tier and name.
     */
    public static void setEnchants(@NotNull ItemStack item, @NotNull Map<CustomEnchantType, Integer> enchants) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return;
        }
        Map<CustomEnchantType, Integer> sorted = sortEnchants(enchants);
        if (sorted.isEmpty()) {
            meta.getPersistentDataContainer().remove(KEY_ENCHANTS);
        } else {
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<CustomEnchantType, Integer> e : sorted.entrySet()) {
                if (!sb.isEmpty()) {
                    sb.append(';');
                }
                sb.append(e.getKey().getId()).append(':').append(Math.max(1, Math.min(e.getKey().getMaxLevel(), e.getValue())));
            }
            meta.getPersistentDataContainer().set(KEY_ENCHANTS, PersistentDataType.STRING, sb.toString());
        }
        item.setItemMeta(meta);
    }

    /*
     * Returns true if the ItemStack carries any upgrade level or attached Custom Enchantment data.
     */
    public static boolean hasWeaponOrEnchantData(@Nullable ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return false;
        }
        return getUpgradeLevel(item) > 0 || !getEnchants(item).isEmpty();
    }

    /*
     * Creates a physical 100%-apply Custom Enchantment Book authenticated via PDC.
     */
    public static @NotNull ItemStack createEnchantBook(@NotNull CustomEnchantType type, int level) {
        int clamped = Math.max(1, Math.min(type.getMaxLevel(), level));
        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK, 1);
        ItemMeta meta = book.getItemMeta();
        if (meta != null) {
            meta.getPersistentDataContainer().set(KEY_ENCHANT_BOOK, PersistentDataType.STRING, type.getId() + ":" + clamped);
            String title = type.getGroup().getColorTag() + type.getDisplayName() + " " + toRoman(clamped)
                    + type.getGroup().getColorCloseTag();
            meta.displayName(TextUtil.parse(title).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
            meta.setMaxStackSize(1);
            book.setItemMeta(meta);
        }
        return book;
    }

    /*
     * Reads EnchantBookPayload from an ItemStack if it is a HellnahCore Custom Enchantment Book.
     */
    public static @Nullable EnchantBookPayload getEnchantBook(@Nullable ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return null;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return null;
        }
        String raw = meta.getPersistentDataContainer().get(KEY_ENCHANT_BOOK, PersistentDataType.STRING);
        if (raw == null || raw.isBlank()) {
            return null;
        }
        int sep = raw.indexOf(':');
        if (sep <= 0) {
            return null;
        }
        CustomEnchantType type = CustomEnchantType.fromId(raw.substring(0, sep));
        if (type == null) {
            return null;
        }
        try {
            int lvl = Integer.parseInt(raw.substring(sep + 1).trim());
            return new EnchantBookPayload(type, Math.max(1, Math.min(type.getMaxLevel(), lvl)));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /*
     * Creates a single-use Forge Protection Charm protecting +4..+10 upgrades from shattering or downgrading.
     */
    public static @NotNull ItemStack createProtectionCharm(int amount) {
        ItemStack charm = new ItemStack(Material.AMETHYST_SHARD, Math.max(1, Math.min(64, amount)));
        ItemMeta meta = charm.getItemMeta();
        if (meta != null) {
            meta.getPersistentDataContainer().set(KEY_PROTECTION_CHARM, PersistentDataType.BYTE, (byte) 1);
            meta.setEnchantmentGlintOverride(true);
            meta.displayName(TextUtil.parse("<#FFD166><bold>Protection Charm</bold></#FFD166>")
                    .decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
            charm.setItemMeta(meta);
        }
        return charm;
    }

    /*
     * Returns true if the ItemStack is an authentic Forge Protection Charm.
     */
    public static boolean isProtectionCharm(@Nullable ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        return meta != null && meta.getPersistentDataContainer().has(KEY_PROTECTION_CHARM, PersistentDataType.BYTE);
    }

    /*
     * Creates a colored Firework Star Random Enchantment Book for one of the 7 MMORPG rarities.
     */
    public static @NotNull ItemStack createRandomBook(@NotNull EnchantGroup group, int amount) {
        ItemStack star = new ItemStack(Material.FIREWORK_STAR, Math.max(1, Math.min(64, amount)));
        ItemMeta meta = star.getItemMeta();
        if (meta instanceof FireworkEffectMeta fwMeta) {
            fwMeta.setEffect(FireworkEffect.builder().withColor(group.getFireworkColor()).build());
            fwMeta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            fwMeta.getPersistentDataContainer().set(KEY_RANDOM_BOOK, PersistentDataType.STRING, group.name());
            String title = group.getColorTag() + "<bold>" + group.getDisplayName() + " Random Book</bold>"
                    + group.getColorCloseTag() + " <gray>(Right Click)</gray>";
            fwMeta.displayName(TextUtil.parse(title)
                    .decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
            star.setItemMeta(fwMeta);
            star.setData(DataComponentTypes.TOOLTIP_DISPLAY,
                    TooltipDisplay.tooltipDisplay().addHiddenComponents(DataComponentTypes.FIREWORK_EXPLOSION).build());
        }
        return star;
    }

    /*
     * Reads the rarity EnchantGroup from a Random Enchantment Book Firework Star, or null if not one.
     */
    public static @Nullable EnchantGroup getRandomBookGroup(@Nullable ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return null;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return null;
        }
        String raw = meta.getPersistentDataContainer().get(KEY_RANDOM_BOOK, PersistentDataType.STRING);
        return EnchantGroup.fromName(raw);
    }

    /*
     * Returns true if an ItemStack is a custom HellnahCore book, random book, or charm
     * that must never be consumed as plain vanilla material.
     */
    public static boolean isSpecialEnchantItem(@Nullable ItemStack item) {
        return getEnchantBook(item) != null || getRandomBookGroup(item) != null || isProtectionCharm(item);
    }

    /*
     * Transfers HellnahCore upgrade level and custom enchants cleanly between equipment items (e.g. Smithing Table).
     */
    public static void copyWeaponData(@NotNull ItemStack source, @NotNull ItemStack target) {
        int lvl = getUpgradeLevel(source);
        Map<CustomEnchantType, Integer> enchants = getEnchants(source);
        if (lvl > 0) {
            setUpgradeLevel(target, lvl);
        }
        if (!enchants.isEmpty()) {
            setEnchants(target, enchants);
        }
    }

    /*
     * Formats an integer level into Roman numerals (1..10).
     */
    public static @NotNull String toRoman(int number) {
        return switch (number) {
            case 1 -> "I";
            case 2 -> "II";
            case 3 -> "III";
            case 4 -> "IV";
            case 5 -> "V";
            case 6 -> "VI";
            case 7 -> "VII";
            case 8 -> "VIII";
            case 9 -> "IX";
            case 10 -> "X";
            default -> String.valueOf(number);
        };
    }

    /*
     * Builds a 10-star visual tier bar string for weapon lore and dialog headers.
     */
    public static @NotNull String buildStarLine(int level) {
        int clamped = Math.max(0, Math.min(MAX_UPGRADE_LEVEL, level));
        String colorOpen = clamped >= 8 ? "<#ff2a2a>" : (clamped >= 4 ? "<#FFB703>" : "<#FFD166>");
        String colorClose = "</" + colorOpen.substring(1);
        return colorOpen + "★".repeat(clamped) + colorClose + "<dark_gray>" + "★".repeat(MAX_UPGRADE_LEVEL - clamped) + "</dark_gray>";
    }

    /*
     * Sorts Custom Enchantments by descending rarity order then ascending display name (AdvancedEnchantments mode 2).
     */
    private static @NotNull Map<CustomEnchantType, Integer> sortEnchants(@NotNull Map<CustomEnchantType, Integer> raw) {
        List<Map.Entry<CustomEnchantType, Integer>> list = new ArrayList<>(raw.entrySet());
        list.sort(Comparator.comparingInt((Map.Entry<CustomEnchantType, Integer> e) -> e.getKey().getGroup().getRarityOrder())
                .reversed()
                .thenComparing(e -> e.getKey().getDisplayName()));
        Map<CustomEnchantType, Integer> sorted = new LinkedHashMap<>();
        for (Map.Entry<CustomEnchantType, Integer> e : list) {
            sorted.put(e.getKey(), e.getValue());
        }
        return sorted;
    }
}
