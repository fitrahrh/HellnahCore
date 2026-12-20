package com.harukiyu.hellnahcore.enchant;

import org.bukkit.Color;
import org.bukkit.Material;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/*
 * MMORPG Rarity tiers for HellnahCore Custom Enchantments (Common up to Divine).
 * Controls display colors, lore sorting priority, and Blacksmith Crucible difficulty.
 */
public enum EnchantGroup {

    COMMON(1, "Common", "<#B8C0CC>", Material.IRON_NUGGET, Color.fromRGB(200, 200, 200),
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvOTY3Y2M1MzBjYzg1YjE2MDNlNzk5MzY3NDE0NmU4MjEyMGJjNWE0MTIzZWZlYjE0NTI0OWE3YmZlYjE3M2QyZCJ9fX0="),
    UNCOMMON(2, "Uncommon", "<#55FF55>", Material.EMERALD, Color.fromRGB(122, 255, 80),
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvOWNhOWNmZWVjMGM2ZjJkMGMxYjI5NWJhZjJkZmZlMDAwZDRiOWYzNzI1ODI3ZjFkZDY3ZWI0NmFjMmFhZDY1NiJ9fX0="),
    RARE(3, "Rare", "<#48CAE4>", Material.LAPIS_LAZULI, Color.fromRGB(20, 250, 255),
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvYTI2MGJjNWJmYzExNWNjY2MxMzIzYzc0NzM2Yzc5NGRlODg0YWQwMTFjOTEzMjJlZGJlNWMwMWY2YTk0MzA1ZCJ9fX0="),
    EPIC(4, "Epic", "<#C77DFF>", Material.AMETHYST_SHARD, Color.fromRGB(133, 50, 168),
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNzFkYTFhN2FmOGYyODdhYTVkMDlmYThhNDc3MDM5YjQ2OWIyZmQyYjM2M2Y3NzI5MzI2MGU3YTdlMzU4MjA4OCJ9fX0="),
    LEGENDARY(5, "Legendary", "<#FF9F1C>", Material.DIAMOND, Color.fromRGB(255, 159, 28),
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvOWNiYTgxZGE2YzNhYjRlMGIzYWM3NzFlZmM1MmMyM2E1ZTAxZjI2MGU0OWZlYWY0YjQ3NzljMjY0YmFjOTFhNCJ9fX0="),
    MYTHIC(6, "Mythic", "<#FF2A6D>", Material.BLAZE_POWDER, Color.fromRGB(255, 42, 109),
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNjk3ODU2ZjZkZTRjYmI3NWE2MzRlMWMxODk2N2MxZjY4OWQ2ZWYxNDgyNjY1ZGRkMzZjOWYxYjI3NDMyYThiYyJ9fX0="),
    DIVINE(7, "Divine", "<#FFD166>", Material.NETHER_STAR, Color.fromRGB(250, 255, 0),
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvZDI3ZWIzOWY0NmQ2NzE2ZTI5ZmM5YTc1NTA3N2QxZTRlODY3Y2EyMTIwMzUyMjA1M2NkZGFjZTE0MTQ5YzQ5ZiJ9fX0=");

    private final int rarityOrder;
    private final String displayName;
    private final String colorTag;
    private final Material bookIcon;
    private final Color fireworkColor;
    private final @Nullable String headTextureBase64;

    /*
     * Constructs an MMORPG rarity tier descriptor.
     */
    EnchantGroup(int rarityOrder,
                 @NotNull String displayName,
                 @NotNull String colorTag,
                 @NotNull Material bookIcon,
                 @NotNull Color fireworkColor,
                 @Nullable String headTextureBase64) {
        this.rarityOrder = rarityOrder;
        this.displayName = displayName;
        this.colorTag = colorTag;
        this.bookIcon = bookIcon;
        this.fireworkColor = fireworkColor;
        this.headTextureBase64 = headTextureBase64;
    }

    /*
     * Returns numeric rarity rank (1 = Common up to 7 = Divine).
     */
    public int getRarityOrder() {
        return rarityOrder;
    }

    /*
     * Returns human-readable MMORPG rarity tier name.
     */
    public @NotNull String getDisplayName() {
        return displayName;
    }

    /*
     * Returns opening MiniMessage color tag for this rarity.
     */
    public @NotNull String getColorTag() {
        return colorTag;
    }

    /*
     * Returns matching closing MiniMessage color tag for this rarity.
     */
    public @NotNull String getColorCloseTag() {
        return "</" + colorTag.substring(1);
    }

    /*
     * Returns representative Dialog sprite Material for this rarity.
     */
    public @NotNull Material getBookIcon() {
        return bookIcon;
    }

    /*
     * Returns optional Base64 custom player-head texture for Dialog book icons.
     */
    public @Nullable String getHeadTextureBase64() {
        return headTextureBase64;
    }

    /*
     * Returns the Firework Star RGB color matching this rarity tier.
     */
    public @NotNull Color getFireworkColor() {
        return fireworkColor;
    }

    /*
     * Parses an EnchantGroup by name or legacy AdvancedEnchantments tier alias.
     */
    public static @Nullable EnchantGroup fromName(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String norm = raw.trim().toUpperCase(Locale.ROOT);
        for (EnchantGroup g : values()) {
            if (g.name().equals(norm)) {
                return g;
            }
        }
        return switch (norm) {
            case "SIMPLE" -> COMMON;
            case "UNIQUE" -> UNCOMMON;
            case "ELITE" -> RARE;
            case "ULTIMATE" -> EPIC;
            case "SOUL" -> LEGENDARY;
            case "HEROIC", "MASTERY", "FABLED" -> MYTHIC;
            default -> null;
        };
    }
}
