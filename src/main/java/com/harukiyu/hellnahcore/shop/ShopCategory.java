package com.harukiyu.hellnahcore.shop;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/*
 * Immutable shop category containing its visual metadata and ordered catalog items.
 */
public record ShopCategory(
        @NotNull String id,
        @NotNull String name,
        @NotNull String icon,
        @NotNull String description,
        @NotNull String currencyId,
        @NotNull List<ShopItem> items
) {
}
