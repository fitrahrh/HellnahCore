package com.harukiyu.hellnahcore.rpg;

import org.jetbrains.annotations.NotNull;

/*
 * The 6 core RPG Stats derived from a player's skill levels.
 */
public enum RpgStatType {

    HEALTH("Health", "Kesehatan", "<#FF5555>"),
    STRENGTH("Strength", "Kekuatan", "<#FF9F1C>"),
    TOUGHNESS("Toughness", "Ketahanan", "<#48CAE4>"),
    REGENERATION("Regeneration", "Regenerasi", "<#55FF55>"),
    LUCK("Luck", "Keberuntungan", "<#FFD166>"),
    WISDOM("Wisdom", "Kebijaksanaan", "<#C77DFF>");

    private final String nameEn;
    private final String nameId;
    private final String colorTag;

    /*
     * Constructs an RPG Stat descriptor.
     */
    RpgStatType(@NotNull String nameEn, @NotNull String nameId, @NotNull String colorTag) {
        this.nameEn = nameEn;
        this.nameId = nameId;
        this.colorTag = colorTag;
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
}
