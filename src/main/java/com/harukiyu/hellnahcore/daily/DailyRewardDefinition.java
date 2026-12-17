package com.harukiyu.hellnahcore.daily;

import com.harukiyu.hellnahcore.ui.SpriteResolver;
import org.bukkit.Material;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/*
 * Immutable reward bundle definition for a monthly attendance day (1-31)
 * or a consecutive login streak milestone (5, 10, 15, 20, 25 days).
 */
public record DailyRewardDefinition(
        @NotNull Material icon,
        double money,
        long levelExp,
        long guildExp,
        long flySeconds,
        double shopBoostMultiplier,
        int shopBoostMinutes,
        @NotNull List<String> items,
        @NotNull List<String> commands
) {

    /*
     * Formats configured MATERIAL:AMOUNT entries into human-readable strings (e.g. Diamond x3).
     */
    public @NotNull String formatItemsReadable() {
        if (items.isEmpty()) {
            return "";
        }
        List<String> out = new ArrayList<>(items.size());
        for (String entry : items) {
            if (entry == null || entry.isBlank()) {
                continue;
            }
            String[] parts = entry.split(":");
            String matRaw = parts[0].trim();
            int amount = 1;
            if (parts.length >= 2) {
                try {
                    amount = Math.max(1, Integer.parseInt(parts[1].trim()));
                } catch (NumberFormatException ignored) {
                    amount = 1;
                }
            }
            Material mat = Material.matchMaterial(matRaw);
            String pretty = mat != null ? SpriteResolver.formatMaterialName(mat) : formatRawName(matRaw);
            out.add(pretty + " x" + amount);
        }
        return String.join(", ", out);
    }

    /*
     * Converts an underscore-delimited material key into Title Case as a fallback.
     */
    private static @NotNull String formatRawName(@NotNull String raw) {
        String[] words = raw.toLowerCase(Locale.ROOT).split("_");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < words.length; i++) {
            if (i > 0) {
                sb.append(' ');
            }
            if (!words[i].isEmpty()) {
                sb.append(Character.toUpperCase(words[i].charAt(0))).append(words[i].substring(1));
            }
        }
        return sb.toString();
    }
}
