package com.harukiyu.hellnahcore.shop;

import org.bukkit.Material;
import org.jetbrains.annotations.NotNull;

/*
 * Immutable shop catalog entry representing a buyable and/or sellable Minecraft item.
 */
public record ShopItem(
        @NotNull String id,
        @NotNull String categoryId,
        @NotNull Material material,
        @NotNull String name,
        double buyPrice,
        double sellPrice,
        @NotNull String description,
        @NotNull String icon,
        @NotNull String currencyId
) {

    /*
     * Returns whether players can purchase this item from the shop.
     */
    public boolean canBuy() {
        return buyPrice > 0.0;
    }

    /*
     * Returns whether players can sell this item to the shop.
     */
    public boolean canSell() {
        return sellPrice > 0.0;
    }
}
