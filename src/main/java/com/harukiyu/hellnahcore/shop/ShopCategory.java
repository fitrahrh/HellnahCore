package com.harukiyu.hellnahcore.shop;

import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Locale;

/*
 * Immutable shop category containing its visual metadata, localized descriptions, and ordered catalog items.
 */
public record ShopCategory(
        @NotNull String id,
        @NotNull String name,
        @NotNull String icon,
        @NotNull String description,
        @NotNull String descriptionId,
        @NotNull String currencyId,
        @NotNull List<ShopItem> items
) {

    /*
     * Returns the English display name for built-in categories (keeping buttons consistent in English).
     */
    public @NotNull String getEnglishName() {
        return switch (id.toLowerCase(Locale.ROOT)) {
            case "adventuring" -> "Adventuring & Exploration";
            case "alchemy" -> "Alchemy & Potions";
            case "excavation" -> "Excavation & Stones";
            case "farming" -> "Farming & Crops";
            case "fishing" -> "Fishing & Ocean";
            case "livestock" -> "Livestock & Meats";
            case "mining" -> "Mining & Minerals";
            case "mob_drops" -> "Mob Drops & Hunting";
            case "smithing" -> "Smithing & Gear";
            case "wood" -> "Wood & Forestry";
            default -> name;
        };
    }

    /*
     * Returns the localized category description for English or Indonesian tooltips.
     */
    public @NotNull String getLocalizedDescription(boolean indonesian) {
        if (indonesian) {
            if (!descriptionId.isBlank()) {
                return descriptionId;
            }
            return switch (id.toLowerCase(Locale.ROOT)) {
                case "adventuring" -> "Barang petualang, dekorasi, pewarna, dan piringan musik";
                case "alchemy" -> "Bahan ramuan, botol, dan ekstrak alkimia";
                case "excavation" -> "Tanah, pasir, kerikil, dan bebatuan alam";
                case "farming" -> "Bibit, tanaman, dan hasil pertanian";
                case "fishing" -> "Tangkapan ikan, biota laut, dan harta perairan";
                case "livestock" -> "Daging, wol, dan hasil ternak hewan";
                case "mining" -> "Bijih, mineral, dan logam hasil tambang";
                case "mob_drops" -> "Rampasan berburu dan drop monster";
                case "smithing" -> "Senjata, peralatan, dan zirah tempur";
                case "wood" -> "Kayu gelondongan, papan, dan bibit pohon";
                default -> description;
            };
        }
        return switch (id.toLowerCase(Locale.ROOT)) {
            case "adventuring" -> "Exploration gear, decor, dyes, and music discs";
            case "alchemy" -> "Brewing ingredients, bottles, and potion extracts";
            case "excavation" -> "Dirt, sand, gravel, and natural terrain blocks";
            case "farming" -> "Seeds, crops, and agricultural harvests";
            case "fishing" -> "Fish catches, sea creatures, and ocean treasures";
            case "livestock" -> "Meats, wool, and animal husbandry products";
            case "mining" -> "Ores, gems, minerals, and smelted metals";
            case "mob_drops" -> "Hunting spoils and hostile monster loot";
            case "smithing" -> "Weapons, tools, and combat armor";
            case "wood" -> "Logs, planks, and tree saplings";
            default -> description;
        };
    }
}
