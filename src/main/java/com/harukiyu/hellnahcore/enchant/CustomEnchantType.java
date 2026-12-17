package com.harukiyu.hellnahcore.enchant;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/*
 * Registry of all 19 Survival-balanced Custom Enchantments inspired by AdvancedEnchantments.
 * Organized by rarity tier and target equipment category.
 */
public enum CustomEnchantType {

    DECAPITATION("decapitation", "Decapitation", EnchantGroup.SIMPLE, 3, EnchantTargetCategory.SWORD_AND_AXE,
            "Chance to drop victim heads upon killing mobs or players.",
            "Peluang menjatuhkan kepala target saat membunuh mob atau player."),
    AUTO_SMELT("auto_smelt", "Auto-Smelt", EnchantGroup.SIMPLE, 1, EnchantTargetCategory.PICKAXE_SHOVEL,
            "Automatically smelts mined ores and blocks into ingots.",
            "Otomatis melebur bijih tambang menjadi ingot saat digali."),
    EXPERIENCE("experience", "Experience", EnchantGroup.SIMPLE, 3, EnchantTargetCategory.TOOLS,
            "Grants +50%/100%/150% bonus vanilla EXP when mining.",
            "Menambah bonus +50%/100%/150% EXP vanilla saat menambang."),

    VENOM("venom", "Venom", EnchantGroup.UNIQUE, 3, EnchantTargetCategory.RANGED_BOW,
            "Arrows have a chance to poison struck targets.",
            "Panah berpeluang meracuni target (Poison) untuk beberapa detik."),
    TELEPATHY("telepathy", "Telepathy", EnchantGroup.UNIQUE, 1, EnchantTargetCategory.TOOLS,
            "Places broken block drops directly into your inventory.",
            "Memasukkan hasil tambang/tebang langsung ke inventaris Anda."),
    GEARS("gears", "Gears", EnchantGroup.UNIQUE, 2, EnchantTargetCategory.BOOTS,
            "Grants passive Speed boost while wearing the boots.",
            "Memberikan efek Speed pasif selama sepatu dipakai."),
    SPRINGS("springs", "Springs", EnchantGroup.UNIQUE, 2, EnchantTargetCategory.BOOTS,
            "Grants passive Jump Boost while wearing the boots.",
            "Memberikan efek Jump Boost pasif selama sepatu dipakai."),

    BLEED("bleed", "Bleed", EnchantGroup.ELITE, 3, EnchantTargetCategory.SWORD_AND_AXE,
            "Chance to inflict bleeding damage over 3 seconds on hit.",
            "Peluang melukai target dengan efek pendarahan selama 3 detik."),
    FROSTBITE("frostbite", "Frostbite", EnchantGroup.ELITE, 3, EnchantTargetCategory.RANGED_ALL,
            "Chills and slows targets hit by your projectile.",
            "Membekukan dan memperlambat target yang terkena serangan jarak jauh."),
    IMPACT("impact", "Impact", EnchantGroup.ELITE, 3, EnchantTargetCategory.RANGED_ALL,
            "Increases projectile impact damage by +10%/18%/25%.",
            "Meningkatkan damage serangan panah atau trident hingga +25%."),
    MOLTEN("molten", "Molten", EnchantGroup.ELITE, 3, EnchantTargetCategory.CHEST_HELMET,
            "Chance to ignite melee attackers who strike you.",
            "Peluang membakar penyerang jarak dekat saat Anda dipukul."),

    EXECUTIONER("executioner", "Executioner", EnchantGroup.ULTIMATE, 3, EnchantTargetCategory.SWORD_AND_AXE,
            "Deals +12%/20%/30% bonus damage when target HP is below 30%.",
            "Bonus +12%/20%/30% damage saat HP target berada di bawah 30%."),
    THUNDERSTRIKE("thunderstrike", "Thunderstrike", EnchantGroup.ULTIMATE, 3, EnchantTargetCategory.SWORD,
            "Chance on attack to strike the enemy with bonus lightning.",
            "Peluang menyambar target dengan petir dan bonus damage."),
    HARVEST("harvest", "Harvest", EnchantGroup.ULTIMATE, 3, EnchantTargetCategory.HOE,
            "Harvests mature crops in a 3x3 area and auto-replants seeds.",
            "Memanen tanaman siap panen area 3x3 dan menanam ulang otomatis."),
    JELLY_LEGS("jelly_legs", "Jelly Legs", EnchantGroup.ULTIMATE, 3, EnchantTargetCategory.BOOTS,
            "Reduces fall damage taken by 40%/70%/100%.",
            "Mengurangi kerusakan akibat jatuh sebesar 40%/70%/100%."),

    LIFESTEAL("lifesteal", "Lifesteal", EnchantGroup.LEGENDARY, 3, EnchantTargetCategory.SWORD_AND_AXE,
            "Chance to restore 1.0/1.5/2.0 HP on every melee strike.",
            "Peluang memulihkan 1.0/1.5/2.0 HP saat menyerang musuh."),
    TRENCH("trench", "Trench", EnchantGroup.LEGENDARY, 3, EnchantTargetCategory.PICKAXE,
            "Breaks surrounding stone and ores in a wide area.",
            "Menghancurkan batu dan bijih di area sekitar secara bersamaan."),
    ENLIGHTENED("enlightened", "Enlightened", EnchantGroup.LEGENDARY, 3, EnchantTargetCategory.CHEST_LEGS,
            "Chance to heal you when struck while below 50% HP.",
            "Peluang memulihkan HP saat diserang dalam kondisi darah rendah."),
    OVERLOAD("overload", "Overload", EnchantGroup.LEGENDARY, 3, EnchantTargetCategory.ALL_ARMOR,
            "Grants +2/+3/+4 bonus Max HP while this armor is equipped.",
            "Menambahkan +2/+3/+4 Max HP ekstra selama armor dipakai.");

    private final String id;
    private final String displayName;
    private final EnchantGroup group;
    private final int maxLevel;
    private final EnchantTargetCategory targetCategory;
    private final String descEn;
    private final String descId;

    /*
     * Constructs a CustomEnchantType metadata definition.
     */
    CustomEnchantType(@NotNull String id,
                      @NotNull String displayName,
                      @NotNull EnchantGroup group,
                      int maxLevel,
                      @NotNull EnchantTargetCategory targetCategory,
                      @NotNull String descEn,
                      @NotNull String descId) {
        this.id = id;
        this.displayName = displayName;
        this.group = group;
        this.maxLevel = maxLevel;
        this.targetCategory = targetCategory;
        this.descEn = descEn;
        this.descId = descId;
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
     * Returns rarity tier group for color formatting and lore ordering.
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
     * Returns eligible equipment category for this enchantment.
     */
    public @NotNull EnchantTargetCategory getTargetCategory() {
        return targetCategory;
    }

    /*
     * Returns localized description string in Indonesian or English.
     */
    public @NotNull String getDescription(boolean indonesian) {
        return indonesian ? descId : descEn;
    }

    /*
     * Resolves a CustomEnchantType from its ID or enum name case-insensitively.
     */
    public static @Nullable CustomEnchantType fromId(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        for (CustomEnchantType type : values()) {
            if (type.id.equals(norm) || type.name().equalsIgnoreCase(norm)) {
                return type;
            }
        }
        return null;
    }
}
