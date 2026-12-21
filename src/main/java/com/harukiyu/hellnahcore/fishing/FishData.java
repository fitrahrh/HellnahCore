package com.harukiyu.hellnahcore.fishing;

import com.harukiyu.hellnahcore.util.TextUtil;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.TooltipDisplay;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/*
 * Handles PersistentDataContainer (PDC) encoding and item creation for Custom Fish
 * carrying species name, rarity tier, weight (kg), calculated sell worth, and catcher name.
 */
public final class FishData {

    public static final NamespacedKey KEY_CUSTOM_FISH = new NamespacedKey("hellnahcore", "custom_fish");

    /*
     * Parsed payload representing a caught custom fish item.
     */
    public record CaughtFish(
            @NotNull String name,
            @NotNull FishRarity rarity,
            double weightKg,
            double worth,
            @NotNull String catcherName
    ) {
    }

    private FishData() {
    }

    /*
     * Creates a physical Custom Fish ItemStack authenticated via PDC with localized weight and worth lore.
     */
    public static @NotNull ItemStack createFishItem(@NotNull String fishName,
                                                    @NotNull Material material,
                                                    @NotNull FishRarity rarity,
                                                    double weightKg,
                                                    double worth,
                                                    @NotNull String catcherName,
                                                    @NotNull String formattedWorth,
                                                    boolean indonesian) {
        double cleanWeight = Math.round(Math.max(0.1, weightKg) * 100.0) / 100.0;
        double cleanWorth = Math.round(Math.max(0.0, worth) * 100.0) / 100.0;

        ItemStack item = new ItemStack(material, 1);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            String safeName = fishName.replace("|", "");
            String safeCatcher = catcherName.replace("|", "");
            String encoded = safeName + "|" + rarity.name() + "|"
                    + String.format(Locale.US, "%.2f", cleanWeight) + "|"
                    + String.format(Locale.US, "%.2f", cleanWorth) + "|" + safeCatcher;
            meta.getPersistentDataContainer().set(KEY_CUSTOM_FISH, PersistentDataType.STRING, encoded);

            String title = rarity.getColorTag() + "<bold>" + TextUtil.escape(safeName) + "</bold>" + rarity.getColorCloseTag();
            meta.displayName(TextUtil.parse(title).decoration(TextDecoration.ITALIC, false));
            if (rarity.getOrder() >= FishRarity.EPIC.getOrder()) {
                meta.setEnchantmentGlintOverride(true);
            }

            List<Component> lore = new ArrayList<>();
            lore.add(noItalic(TextUtil.parse("<gray>Rarity: "
                    + rarity.getColorTag() + rarity.getDisplayName() + rarity.getColorCloseTag() + "</gray>")));
            lore.add(noItalic(TextUtil.parse("<gray>" + (indonesian ? "Berat: " : "Weight: ")
                    + "<#FFFFF0>" + formatWeight(cleanWeight) + "</#FFFFF0></gray>")));
            lore.add(Component.empty());
            lore.add(noItalic(TextUtil.parse("<dark_gray>" + (indonesian ? "Ditangkap oleh: " : "Caught by: ")
                    + "<gray>" + TextUtil.escape(safeCatcher) + "</gray></dark_gray>")));
            lore.add(noItalic(TextUtil.parse("<yellow>" + (indonesian ? "Jual di Fish Market (/fish shop)" : "Sell at Fish Market (/fish shop)") + "</yellow>")));
            lore.add(Component.empty());
            lore.add(noItalic(TextUtil.parse("<gray>" + (indonesian ? "Nilai Jual: " : "Sell Worth: ")
                    + "<#00E676>" + TextUtil.escape(formattedWorth) + "</#00E676></gray>")));
            meta.lore(lore);
            item.setItemMeta(meta);
            item.setData(DataComponentTypes.TOOLTIP_DISPLAY,
                    TooltipDisplay.tooltipDisplay().addHiddenComponents(DataComponentTypes.ATTRIBUTE_MODIFIERS).build());
        }
        return item;
    }

    /*
     * Parses CaughtFish metadata from an ItemStack, or returns null if it is not a custom fish.
     */
    public static @Nullable CaughtFish readFish(@Nullable ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return null;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return null;
        }
        String raw = meta.getPersistentDataContainer().get(KEY_CUSTOM_FISH, PersistentDataType.STRING);
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String[] parts = raw.split("\\|", -1);
        if (parts.length < 5) {
            return null;
        }
        FishRarity rarity = FishRarity.fromName(parts[1]);
        if (rarity == null) {
            return null;
        }
        try {
            double weight = Double.parseDouble(parts[2]);
            double worth = Double.parseDouble(parts[3]);
            return new CaughtFish(parts[0], rarity, weight, worth, parts[4]);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /*
     * Returns whether an ItemStack is a PDC-authenticated HellnahCore Custom Fish.
     */
    public static boolean isCustomFish(@Nullable ItemStack item) {
        return readFish(item) != null;
    }

    /*
     * Formats fish weight cleanly in kilograms (e.g. 14.25 kg).
     */
    public static @NotNull String formatWeight(double kg) {
        return String.format(Locale.US, "%.2f kg", Math.max(0.0, kg));
    }

    private static @NotNull Component noItalic(@NotNull Component c) {
        return c.decoration(TextDecoration.ITALIC, false);
    }
}
