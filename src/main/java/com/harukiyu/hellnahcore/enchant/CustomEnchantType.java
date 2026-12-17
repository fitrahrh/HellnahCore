package com.harukiyu.hellnahcore.enchant;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/*
 * Dynamic data-driven registry for all 204 Custom Enchantments loaded from enchantments.yml
 * using MMORPG rarity tiers (Common -> Divine) and full AdvancedEnchantments trigger/effect specs.
 */
public final class CustomEnchantType {

    /*
     * Per-level trigger chance, cooldown, conditions, and AE effect definitions.
     */
    public record EnchantLevelSpec(
            double chance,
            int cooldownSeconds,
            @NotNull List<String> conditions,
            @NotNull List<String> effects
    ) {
    }

    private static final Map<String, CustomEnchantType> REGISTRY = new LinkedHashMap<>();
    private static final Map<String, String> LEGACY_ALIASES = Map.ofEntries(
            Map.entry("auto_smelt", "autosmelt"),
            Map.entry("jelly_legs", "jellylegs"),
            Map.entry("enlightened", "enlighted"),
            Map.entry("executioner", "execute"),
            Map.entry("frostbite", "frozen"),
            Map.entry("thunderstrike", "thunderingblow"),
            Map.entry("harvest", "planter"),
            Map.entry("trench", "obsidiandestroyer"),
            Map.entry("decapitation", "decapitation")
    );

    static {
        loadFromClasspathFallback();
    }

    private final String id;
    private final String displayName;
    private final EnchantGroup group;
    private final int maxLevel;
    private final String targetLabel;
    private final Set<String> appliesTags;
    private final Set<String> triggerTypes;
    private final String descEn;
    private final String descId;
    private final Map<Integer, EnchantLevelSpec> levels;

    /*
     * Constructs an immutable CustomEnchantType metadata and level-effect definition.
     */
    private CustomEnchantType(@NotNull String id,
                              @NotNull String displayName,
                              @NotNull EnchantGroup group,
                              int maxLevel,
                              @NotNull String targetLabel,
                              @NotNull Set<String> appliesTags,
                              @NotNull Set<String> triggerTypes,
                              @NotNull String descEn,
                              @NotNull String descId,
                              @NotNull Map<Integer, EnchantLevelSpec> levels) {
        this.id = id;
        this.displayName = displayName;
        this.group = group;
        this.maxLevel = maxLevel;
        this.targetLabel = targetLabel;
        this.appliesTags = appliesTags;
        this.triggerTypes = triggerTypes;
        this.descEn = descEn;
        this.descId = descId;
        this.levels = levels;
    }

    /*
     * Reloads all Custom Enchantment definitions from the live data-folder enchantments.yml
     * (falling back to the bundled resource YAML if missing).
     */
    public static synchronized void reload(@Nullable File dataFolder) {
        YamlConfiguration yaml = null;
        if (dataFolder != null) {
            File file = new File(dataFolder, "enchantments.yml");
            if (file.exists()) {
                yaml = YamlConfiguration.loadConfiguration(file);
            }
        }
        if (yaml == null || yaml.getKeys(false).isEmpty()) {
            loadFromClasspathFallback();
            return;
        }
        loadFromYaml(yaml);
    }

    /*
     * Loads the bundled enchantments.yml directly from classpath (for startup or pure unit tests).
     */
    private static synchronized void loadFromClasspathFallback() {
        try (InputStream is = CustomEnchantType.class.getResourceAsStream("/enchantments.yml")) {
            if (is != null) {
                YamlConfiguration yaml = YamlConfiguration.loadConfiguration(new InputStreamReader(is, StandardCharsets.UTF_8));
                loadFromYaml(yaml);
            }
        } catch (Throwable ignored) {
        }
    }

    /*
     * Parses every enchantment section from YAML into the runtime registry.
     */
    private static synchronized void loadFromYaml(@NotNull YamlConfiguration yaml) {
        Map<String, CustomEnchantType> next = new LinkedHashMap<>();
        for (String key : yaml.getKeys(false)) {
            ConfigurationSection sec = yaml.getConfigurationSection(key);
            if (sec == null) {
                continue;
            }
            String id = key.trim().toLowerCase(Locale.ROOT);
            String display = Objects.requireNonNullElse(sec.getString("display"), id).trim();
            EnchantGroup grp = EnchantGroup.fromName(sec.getString("group"));
            if (grp == null) {
                grp = EnchantGroup.COMMON;
            }
            String targetLabel = Objects.requireNonNullElse(sec.getString("applies-to"), "Equipment").trim();

            Set<String> applies = new LinkedHashSet<>();
            for (String tag : sec.getStringList("applies")) {
                if (tag != null && !tag.isBlank()) {
                    applies.add(tag.trim().toUpperCase(Locale.ROOT));
                }
            }
            if (applies.isEmpty()) {
                applies.addAll(inferAppliesFromLabel(targetLabel));
            }

            Set<String> triggers = new LinkedHashSet<>();
            String rawType = Objects.requireNonNullElse(sec.getString("type"), "ATTACK");
            for (String part : rawType.split(";")) {
                if (!part.isBlank()) {
                    triggers.add(part.trim().toUpperCase(Locale.ROOT));
                }
            }

            String descEn = Objects.requireNonNullElse(sec.getString("description"), display).trim();
            String descId = Objects.requireNonNullElse(sec.getString("description-id"), descEn).trim();

            Map<Integer, EnchantLevelSpec> levelSpecs = new LinkedHashMap<>();
            ConfigurationSection lvlsSec = sec.getConfigurationSection("levels");
            int maxLvl = 1;
            if (lvlsSec != null) {
                for (String lvlKey : lvlsSec.getKeys(false)) {
                    int lvlNum;
                    try {
                        lvlNum = Integer.parseInt(lvlKey.trim());
                    } catch (NumberFormatException ignored) {
                        continue;
                    }
                    ConfigurationSection lSec = lvlsSec.getConfigurationSection(lvlKey);
                    if (lSec == null) {
                        continue;
                    }
                    maxLvl = Math.max(maxLvl, lvlNum);
                    levelSpecs.put(lvlNum, new EnchantLevelSpec(
                            Math.max(0.0, Math.min(100.0, lSec.getDouble("chance", 100.0))),
                            Math.max(0, lSec.getInt("cooldown", 0)),
                            List.copyOf(lSec.getStringList("conditions")),
                            List.copyOf(lSec.getStringList("effects"))
                    ));
                }
            }
            if (levelSpecs.isEmpty()) {
                levelSpecs.put(1, new EnchantLevelSpec(100.0, 0, List.of(), List.of()));
            }
            next.put(id, new CustomEnchantType(
                    id, display, grp, maxLvl, targetLabel,
                    Collections.unmodifiableSet(applies),
                    Collections.unmodifiableSet(triggers),
                    descEn, descId,
                    Collections.unmodifiableMap(levelSpecs)
            ));
        }
        REGISTRY.clear();
        REGISTRY.putAll(next);
    }

    /*
     * Returns all loaded CustomEnchantType definitions in deterministic registry order.
     */
    public static @NotNull Collection<CustomEnchantType> values() {
        if (REGISTRY.isEmpty()) {
            loadFromClasspathFallback();
        }
        return Collections.unmodifiableCollection(REGISTRY.values());
    }

    /*
     * Resolves a CustomEnchantType by ID or legacy alias case-insensitively.
     */
    public static @Nullable CustomEnchantType fromId(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        if (REGISTRY.isEmpty()) {
            loadFromClasspathFallback();
        }
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        CustomEnchantType direct = REGISTRY.get(norm);
        if (direct != null) {
            return direct;
        }
        String mapped = LEGACY_ALIASES.get(norm);
        return mapped != null ? REGISTRY.get(mapped) : null;
    }

    /*
     * Returns unique lowercase identifier stored in PDC and SQL.
     */
    public @NotNull String getId() {
        return id;
    }

    /*
     * Returns clean human-readable display name.
     */
    public @NotNull String getDisplayName() {
        return displayName;
    }

    /*
     * Returns MMORPG rarity tier group for color formatting and lore sorting.
     */
    public @NotNull EnchantGroup getGroup() {
        return group;
    }

    /*
     * Returns maximum allowed level for this enchantment.
     */
    public int getMaxLevel() {
        return maxLevel;
    }

    /*
     * Returns human-readable equipment target label localized for Java/Bedrock UIs.
     */
    public @NotNull String getTargetLabel(boolean indonesian) {
        if (!indonesian) {
            return targetLabel;
        }
        return switch (targetLabel.toLowerCase(Locale.ROOT)) {
            case "sword", "swords" -> "Pedang";
            case "axe", "axes" -> "Kapak";
            case "swords, axes" -> "Pedang, Kapak";
            case "bow", "bows" -> "Busur";
            case "crossbow" -> "Crossbow";
            case "bow, crossbow" -> "Busur, Crossbow";
            case "trident" -> "Trident";
            case "pickaxe", "pickaxes" -> "Beliung";
            case "hoes" -> "Cangkul";
            case "tools" -> "Alat Tambang & Tani";
            case "fishing rod" -> "Pancing";
            case "helmet", "helmets" -> "Helm";
            case "chestplate" -> "Baju Armor";
            case "leggings" -> "Celana Armor";
            case "boots" -> "Sepatu Armor";
            case "armor" -> "Semua Armor";
            case "weapon", "weapons" -> "Semua Senjata";
            default -> targetLabel;
        };
    }

    /*
     * Returns true if this enchantment applies cleanly to the specified Material.
     */
    public boolean matchesTarget(@Nullable Material mat) {
        return EnchantTargetCategory.matchesAeApplies(mat, appliesTags);
    }

    /*
     * Returns all AdvancedEnchantments trigger event keys associated with this enchantment.
     */
    public @NotNull Set<String> getTriggerTypes() {
        return triggerTypes;
    }

    /*
     * Returns true if this enchantment listens to the specified AE trigger event key.
     */
    public boolean hasTrigger(@NotNull String triggerType) {
        return triggerTypes.contains(triggerType.toUpperCase(Locale.ROOT));
    }

    /*
     * Returns per-level chance, cooldown, condition, and effect definition with safe fallback.
     */
    public @NotNull EnchantLevelSpec getLevelSpec(int level) {
        int clamped = Math.max(1, Math.min(maxLevel, level));
        EnchantLevelSpec exact = levels.get(clamped);
        if (exact != null) {
            return exact;
        }
        return levels.values().iterator().next();
    }

    /*
     * Returns localized description string in Indonesian or English.
     */
    public @NotNull String getDescription(boolean indonesian) {
        return indonesian ? descId : descEn;
    }

    /*
     * Infers AE applies tags from human-readable applies-to labels as defensive fallback.
     */
    private static @NotNull Set<String> inferAppliesFromLabel(@NotNull String label) {
        String lower = label.toLowerCase(Locale.ROOT);
        Set<String> out = new LinkedHashSet<>();
        if (lower.contains("sword")) {
            out.add("ALL_SWORD");
        }
        if (lower.contains("axe")) {
            out.add("ALL_AXE");
        }
        if (lower.contains("bow") && !lower.contains("crossbow")) {
            out.add("BOW");
        }
        if (lower.contains("crossbow")) {
            out.add("CROSSBOW");
        }
        if (lower.contains("trident")) {
            out.add("TRIDENT");
        }
        if (lower.contains("pickaxe")) {
            out.add("ALL_PICKAXE");
        }
        if (lower.contains("hoe")) {
            out.add("ALL_HOE");
        }
        if (lower.contains("fishing")) {
            out.add("FISHING_ROD");
        }
        if (lower.contains("helmet")) {
            out.add("ALL_HELMET");
        }
        if (lower.contains("chestplate")) {
            out.add("ALL_CHESTPLATE");
        }
        if (lower.contains("legging")) {
            out.add("ALL_LEGGINGS");
        }
        if (lower.contains("boot")) {
            out.add("ALL_BOOTS");
        }
        if (lower.contains("armor")) {
            out.add("ALL_ARMOR");
        }
        if (lower.contains("weapon")) {
            out.add("ALL_SWORD");
            out.add("ALL_AXE");
        }
        if (lower.contains("tool")) {
            out.add("ALL_PICKAXE");
            out.add("ALL_AXE");
            out.add("ALL_SPADE");
            out.add("ALL_HOE");
        }
        if (out.isEmpty()) {
            out.add("ALL_SWORD");
        }
        return out;
    }

    @Override
    public boolean equals(Object obj) {
        return obj instanceof CustomEnchantType other && this.id.equals(other.id);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }

    @Override
    public String toString() {
        return id;
    }
}
