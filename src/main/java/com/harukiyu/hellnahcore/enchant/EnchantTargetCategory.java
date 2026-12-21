package com.harukiyu.hellnahcore.enchant;

import org.bukkit.Material;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Set;

/*
 * Defines vanilla weapon, tool, fishing rod, and armor compatibility rules for Upgrades and Custom Enchantments.
 */
public enum EnchantTargetCategory {

    SWORD("Sword", "Pedang"),
    SWORD_AND_AXE("Sword, Axe", "Pedang, Kapak"),
    RANGED_BOW("Bow, Crossbow", "Busur, Crossbow"),
    RANGED_ALL("Bow, Crossbow, Trident", "Busur, Crossbow, Trident"),
    PICKAXE("Pickaxe", "Beliung"),
    PICKAXE_SHOVEL("Pickaxe, Shovel", "Beliung, Sekop"),
    HOE("Hoe", "Cangkul"),
    TOOLS("Pickaxe, Shovel, Axe, Hoe", "Alat Tambang & Tani"),
    BOOTS("Boots", "Sepatu Armor"),
    CHEST_HELMET("Helmet, Chestplate", "Helm, Baju Armor"),
    CHEST_LEGS("Chestplate, Leggings", "Baju, Celana Armor"),
    ALL_ARMOR("All Armor", "Semua Armor");

    private final String labelEn;
    private final String labelId;

    /*
     * Constructs a localized target equipment label pair.
     */
    EnchantTargetCategory(@NotNull String labelEn, @NotNull String labelId) {
        this.labelEn = labelEn;
        this.labelId = labelId;
    }

    /*
     * Returns the localized target label for English or Indonesian UIs.
     */
    public @NotNull String getLabel(boolean indonesian) {
        return indonesian ? labelId : labelEn;
    }

    /*
     * Returns true if the given Material is eligible for this enchantment target category.
     */
    public boolean matches(@Nullable Material mat) {
        if (mat == null || mat.isAir()) {
            return false;
        }
        return switch (this) {
            case SWORD -> isSword(mat);
            case SWORD_AND_AXE -> isSword(mat) || isAxe(mat) || isMace(mat);
            case RANGED_BOW -> mat == Material.BOW || mat == Material.CROSSBOW;
            case RANGED_ALL -> mat == Material.BOW || mat == Material.CROSSBOW || mat == Material.TRIDENT;
            case PICKAXE -> isPickaxe(mat);
            case PICKAXE_SHOVEL -> isPickaxe(mat) || isShovel(mat);
            case HOE -> isHoe(mat);
            case TOOLS -> isPickaxe(mat) || isShovel(mat) || isAxe(mat) || isHoe(mat);
            case BOOTS -> isBoots(mat);
            case CHEST_HELMET -> isHelmet(mat) || isChestplate(mat);
            case CHEST_LEGS -> isChestplate(mat) || isLeggings(mat);
            case ALL_ARMOR -> isArmor(mat);
        };
    }

    /*
     * Returns true if the given Material matches any AdvancedEnchantments applies tag in the provided set.
     */
    public static boolean matchesAeApplies(@Nullable Material mat, @NotNull Set<String> appliesTags) {
        if (mat == null || mat.isAir() || appliesTags.isEmpty()) {
            return false;
        }
        for (String tag : appliesTags) {
            if (tag == null) {
                continue;
            }
            boolean matched = switch (tag) {
                case "ALL_SWORD" -> isSword(mat) || isMace(mat);
                case "ALL_AXE" -> isAxe(mat);
                case "BOW" -> mat == Material.BOW;
                case "CROSSBOW" -> mat == Material.CROSSBOW;
                case "TRIDENT" -> mat == Material.TRIDENT;
                case "ALL_PICKAXE" -> isPickaxe(mat);
                case "ALL_SPADE" -> isShovel(mat);
                case "ALL_HOE" -> isHoe(mat);
                case "FISHING_ROD" -> mat == Material.FISHING_ROD;
                case "ALL_ARMOR" -> isArmor(mat);
                case "ALL_HELMET" -> isHelmet(mat);
                case "ALL_CHESTPLATE" -> isChestplate(mat);
                case "ALL_LEGGINGS" -> isLeggings(mat);
                case "ALL_BOOTS" -> isBoots(mat);
                default -> false;
            };
            if (matched) {
                return true;
            }
        }
        return false;
    }

    /*
     * Returns true if the given Material is a combat weapon eligible for upgrade bonus attack damage.
     */
    public static boolean isWeapon(@Nullable Material mat) {
        if (mat == null) {
            return false;
        }
        return isSword(mat) || isAxe(mat) || isMace(mat)
                || mat == Material.BOW || mat == Material.CROSSBOW || mat == Material.TRIDENT;
    }

    /*
     * Returns true if the given Material can be upgraded (+1 to +10) and receive Custom Enchants.
     */
    public static boolean isUpgradeableItem(@Nullable Material mat) {
        if (mat == null || mat.isAir()) {
            return false;
        }
        return isSword(mat) || isAxe(mat) || isMace(mat)
                || mat == Material.BOW || mat == Material.CROSSBOW || mat == Material.TRIDENT
                || mat == Material.FISHING_ROD
                || isPickaxe(mat) || isShovel(mat) || isHoe(mat)
                || isArmor(mat);
    }

    /*
     * Checks whether a Material is any sword type.
     */
    public static boolean isSword(@NotNull Material mat) {
        return mat.name().endsWith("_SWORD");
    }

    /*
     * Checks whether a Material is any axe type.
     */
    public static boolean isAxe(@NotNull Material mat) {
        return mat.name().endsWith("_AXE");
    }

    /*
     * Checks whether a Material is a Mace weapon.
     */
    public static boolean isMace(@NotNull Material mat) {
        return mat == Material.MACE;
    }

    /*
     * Checks whether a Material is any pickaxe type.
     */
    public static boolean isPickaxe(@NotNull Material mat) {
        return mat.name().endsWith("_PICKAXE");
    }

    /*
     * Checks whether a Material is any shovel type.
     */
    public static boolean isShovel(@NotNull Material mat) {
        return mat.name().endsWith("_SHOVEL");
    }

    /*
     * Checks whether a Material is any hoe type.
     */
    public static boolean isHoe(@NotNull Material mat) {
        return mat.name().endsWith("_HOE");
    }

    /*
     * Checks whether a Material is any helmet type.
     */
    public static boolean isHelmet(@NotNull Material mat) {
        return mat.name().endsWith("_HELMET") || mat == Material.TURTLE_HELMET;
    }

    /*
     * Checks whether a Material is any chestplate type.
     */
    public static boolean isChestplate(@NotNull Material mat) {
        return mat.name().endsWith("_CHESTPLATE");
    }

    /*
     * Checks whether a Material is any leggings type.
     */
    public static boolean isLeggings(@NotNull Material mat) {
        return mat.name().endsWith("_LEGGINGS");
    }

    /*
     * Checks whether a Material is any boots type.
     */
    public static boolean isBoots(@NotNull Material mat) {
        return mat.name().endsWith("_BOOTS");
    }

    /*
     * Checks whether a Material is any armor piece.
     */
    public static boolean isArmor(@NotNull Material mat) {
        return isHelmet(mat) || isChestplate(mat) || isLeggings(mat) || isBoots(mat);
    }
}
