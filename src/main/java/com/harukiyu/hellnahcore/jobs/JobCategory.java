package com.harukiyu.hellnahcore.jobs;

import org.bukkit.Material;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/*
 * Six UI categories organizing all 60 HellnahCore professions cleanly into a 2-column Dialog grid.
 */
public enum JobCategory {

    MINING("Mining", "Pertambangan", "<#48CAE4>", Material.DIAMOND_PICKAXE),
    FARMING("Farming & Nature", "Pertanian & Alam", "<#55FF55>", Material.GOLDEN_HOE),
    COMBAT("Combat & Hunting", "Tempur & Berburu", "<#FF4D6D>", Material.DIAMOND_SWORD),
    CRAFTING("Crafting & Building", "Kerajinan & Bangunan", "<#FFB703>", Material.CRAFTING_TABLE),
    EXPLORATION("Exploration", "Eksplorasi", "<#00B4D8>", Material.COMPASS),
    TRADING("Trading & Collection", "Perdagangan & Koleksi", "<#C77DFF>", Material.EMERALD);

    private final String nameEn;
    private final String nameId;
    private final String colorTag;
    private final Material icon;

    /*
     * Constructs a JobCategory descriptor.
     */
    JobCategory(@NotNull String nameEn,
                @NotNull String nameId,
                @NotNull String colorTag,
                @NotNull Material icon) {
        this.nameEn = nameEn;
        this.nameId = nameId;
        this.colorTag = colorTag;
        this.icon = icon;
    }

    public @NotNull String getDisplayName(boolean indonesian) {
        return indonesian ? nameId : nameEn;
    }

    public @NotNull String getColorTag() {
        return colorTag;
    }

    public @NotNull String getColorCloseTag() {
        return "</" + colorTag.substring(1);
    }

    public @NotNull Material getIcon() {
        return icon;
    }

    /*
     * Maps raw catalog category strings (including COLLECTION) onto one of the 6 UI categories.
     */
    public static @NotNull JobCategory fromRaw(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return CRAFTING;
        }
        String norm = raw.trim().toUpperCase(Locale.ROOT);
        return switch (norm) {
            case "MINING" -> MINING;
            case "FARMING" -> FARMING;
            case "COMBAT" -> COMBAT;
            case "EXPLORATION" -> EXPLORATION;
            case "TRADING", "COLLECTION" -> TRADING;
            default -> CRAFTING;
        };
    }
}
