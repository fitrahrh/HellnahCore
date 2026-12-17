package com.harukiyu.hellnahcore.quest;

import org.bukkit.Material;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/*
 * Immutable template definition for a single quest loaded from quests.yml.
 * Button names stay English universally while descriptions localize to en_US or id_ID.
 */
public record QuestDefinition(
        @NotNull String id,
        @NotNull String name,
        @NotNull String descriptionEn,
        @NotNull String descriptionId,
        @NotNull Material icon,
        @NotNull QuestObjectiveType objectiveType,
        @NotNull String targetKey,
        int targetCount,
        double rewardMoney,
        long rewardLevelExp,
        long rewardGuildExp,
        @NotNull List<String> rewardItems
) {
    /*
     * Returns the quest description matching the player's active language code.
     */
    public @NotNull String getDescription(@NotNull String langCode) {
        if (langCode.toLowerCase(java.util.Locale.ROOT).startsWith("id")) {
            return descriptionId.isBlank() ? descriptionEn : descriptionId;
        }
        return descriptionEn.isBlank() ? descriptionId : descriptionEn;
    }
}
