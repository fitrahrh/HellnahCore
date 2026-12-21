package com.harukiyu.hellnahcore.rpg;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.database.DatabaseManager;
import com.harukiyu.hellnahcore.economy.CurrencyDefinition;
import com.harukiyu.hellnahcore.enchant.CustomEnchantData;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.message.MessageStatus;
import com.harukiyu.hellnahcore.ranked.RankedKitMode;
import com.harukiyu.hellnahcore.ranked.RankedManager;
import com.harukiyu.hellnahcore.ranked.RankedSession;
import com.harukiyu.hellnahcore.util.TextUtil;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.text.DecimalFormat;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/*
 * Central engine for HellnahCore Full RPG Skills, Stats, High-HP Scaling (100-1000 HP),
 * Mana & Active Mana Abilities, Placed-Block Anti-Exploit, Ranked Vanilla Bypass, and SQL persistence.
 */
public final class RpgSkillManager {

    private static final DecimalFormat NUM_FMT = new DecimalFormat("#,##0");
    private static final int MAX_PLACED_TRACKED = 50_000;

    private final HellnahCore plugin;
    private final DatabaseManager db;
    private final Map<UUID, PlayerRpgProfile> profiles = new ConcurrentHashMap<>();
    private final Map<String, Long> abilityCooldowns = new ConcurrentHashMap<>();
    private final Set<String> placedBlocks = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private ScheduledTask tickerTask;
    private int tickCount = 0;

    private boolean enabled = true;
    private int maxSkillLevel = 100;
    private double baseXp = 120.0;
    private double xpExponent = 1.55;

    private boolean trackPlacedBlocks = true;
    private double spawnerMobXpMultiplier = 0.25;
    private boolean bypassInRankedVanilla = true;

    private double baseHealth = 20.0;
    private double maxHealthCap = 1000.0;
    private boolean healthScalingEnabled = true;
    private double minHeartsScale = 20.0;
    private double maxHeartsScale = 40.0;

    private double strengthDmgPerPoint = 0.40;
    private double maxStrengthBonusPercent = 150.0;
    private double pvpStrengthScaleFactor = 0.40;

    private double toughnessDiminishingK = 150.0;
    private double maxToughnessDrPercent = 65.0;

    private double regenHpPerPoint = 0.12;
    private double regenPctMaxHpOutOfCombat = 0.008;
    private double regenInCombatMultiplier = 0.35;
    private int regenMinFoodLevel = 14;

    private double luckDoubleDropPerPoint = 0.25;
    private double maxLuckDoubleDropPercent = 50.0;

    private double baseMana = 100.0;
    private double manaPerWisdom = 1.5;
    private double maxManaCap = 500.0;
    private double manaRegenPerSecond = 3.5;
    private double wisdomXpBonusPerPoint = 0.50;
    private double maxWisdomXpBonusPercent = 150.0;

    private boolean speedMineEnabled = true;
    private int speedMineUnlock = 5;
    private double speedMineMana = 25.0;
    private int speedMineCooldownSec = 120;
    private int speedMineDurationSec = 8;
    private int speedMineHasteAmp = 2;

    private boolean treecapEnabled = true;
    private int treecapUnlock = 5;
    private double treecapMana = 30.0;
    private int treecapCooldownSec = 120;
    private int treecapMaxLogs = 48;

    private boolean replenishEnabled = true;
    private int replenishUnlock = 5;
    private double replenishMana = 20.0;
    private int replenishCooldownSec = 90;
    private int replenishDurationSec = 15;

    private boolean absorptionEnabled = true;
    private int absorptionUnlock = 5;
    private double absorptionMana = 35.0;
    private int absorptionCooldownSec = 150;
    private int absorptionDurationSec = 12;
    private double absorptionShieldPct = 0.20;

    private double levelUpMoney = 150.0;
    private double milestone10Money = 2000.0;

    private boolean actionBarEnabled = true;
    private long xpFlashDurationMs = 3000L;

    /*
     * Constructs the RPG Skill manager, loads rpg-skills.yml, and starts the 1-second ticker.
     */
    public RpgSkillManager(@NotNull HellnahCore plugin, @NotNull DatabaseManager db) {
        this.plugin = plugin;
        this.db = db;
        reload();
        startTicker();
    }

    /*
     * Reloads rpg-skills.yml configuration values and re-applies attributes to all online players.
     */
    public void reload() {
        File file = new File(plugin.getDataFolder(), "rpg-skills.yml");
        if (!file.exists()) {
            plugin.saveResource("rpg-skills.yml", false);
        }
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        this.enabled = cfg.getBoolean("enabled", true);
        this.maxSkillLevel = Math.max(10, cfg.getInt("max-skill-level", 100));
        this.baseXp = Math.max(20.0, cfg.getDouble("xp-curve.base-xp", 120.0));
        this.xpExponent = Math.max(1.05, cfg.getDouble("xp-curve.exponent", 1.55));

        this.trackPlacedBlocks = cfg.getBoolean("anti-exploit.track-placed-blocks", true);
        this.spawnerMobXpMultiplier = Math.max(0.0, cfg.getDouble("anti-exploit.spawner-mob-xp-multiplier", 0.25));
        this.bypassInRankedVanilla = cfg.getBoolean("anti-exploit.bypass-in-ranked-vanilla", true);

        this.baseHealth = Math.max(20.0, cfg.getDouble("stats.base-health", 20.0));
        this.maxHealthCap = Math.max(20.0, cfg.getDouble("stats.max-health-cap", 1000.0));
        this.healthScalingEnabled = cfg.getBoolean("stats.health-scaling.enabled", true);
        this.minHeartsScale = Math.max(20.0, cfg.getDouble("stats.health-scaling.min-hearts-scale", 20.0));
        this.maxHeartsScale = Math.max(minHeartsScale, cfg.getDouble("stats.health-scaling.max-hearts-scale", 40.0));

        this.strengthDmgPerPoint = Math.max(0.0, cfg.getDouble("stats.strength.damage-percent-per-point", 0.40));
        this.maxStrengthBonusPercent = Math.max(0.0, cfg.getDouble("stats.strength.max-bonus-percent", 150.0));
        this.pvpStrengthScaleFactor = Math.max(0.0, Math.min(1.0, cfg.getDouble("stats.strength.pvp-scale-factor", 0.40)));

        this.toughnessDiminishingK = Math.max(20.0, cfg.getDouble("stats.toughness.diminishing-k", 150.0));
        this.maxToughnessDrPercent = Math.max(0.0, Math.min(85.0, cfg.getDouble("stats.toughness.max-reduction-percent", 65.0)));

        this.regenHpPerPoint = Math.max(0.0, cfg.getDouble("stats.regeneration.hp-per-point-per-tick-cycle", 0.12));
        this.regenPctMaxHpOutOfCombat = Math.max(0.0, cfg.getDouble("stats.regeneration.percent-max-hp-out-of-combat", 0.008));
        this.regenInCombatMultiplier = Math.max(0.0, Math.min(1.0, cfg.getDouble("stats.regeneration.in-combat-multiplier", 0.35)));
        this.regenMinFoodLevel = Math.max(0, cfg.getInt("stats.regeneration.min-food-level", 14));

        this.luckDoubleDropPerPoint = Math.max(0.0, cfg.getDouble("stats.luck.double-drop-percent-per-point", 0.25));
        this.maxLuckDoubleDropPercent = Math.max(0.0, Math.min(100.0, cfg.getDouble("stats.luck.max-double-drop-percent", 50.0)));

        this.baseMana = Math.max(20.0, cfg.getDouble("stats.wisdom.base-mana", 100.0));
        this.manaPerWisdom = Math.max(0.0, cfg.getDouble("stats.wisdom.mana-per-point", 1.5));
        this.maxManaCap = Math.max(baseMana, cfg.getDouble("stats.wisdom.max-mana-cap", 500.0));
        this.manaRegenPerSecond = Math.max(0.5, cfg.getDouble("stats.wisdom.mana-regen-per-second", 3.5));
        this.wisdomXpBonusPerPoint = Math.max(0.0, cfg.getDouble("stats.wisdom.xp-bonus-percent-per-point", 0.50));
        this.maxWisdomXpBonusPercent = Math.max(0.0, cfg.getDouble("stats.wisdom.max-xp-bonus-percent", 150.0));

        this.speedMineEnabled = cfg.getBoolean("mana-abilities.speed-mine.enabled", true);
        this.speedMineUnlock = Math.max(1, cfg.getInt("mana-abilities.speed-mine.unlock-level", 5));
        this.speedMineMana = Math.max(1.0, cfg.getDouble("mana-abilities.speed-mine.mana-cost", 25.0));
        this.speedMineCooldownSec = Math.max(5, cfg.getInt("mana-abilities.speed-mine.cooldown-seconds", 120));
        this.speedMineDurationSec = Math.max(2, cfg.getInt("mana-abilities.speed-mine.base-duration-seconds", 8));
        this.speedMineHasteAmp = Math.max(0, cfg.getInt("mana-abilities.speed-mine.haste-amplifier", 2));

        this.treecapEnabled = cfg.getBoolean("mana-abilities.treecapitator.enabled", true);
        this.treecapUnlock = Math.max(1, cfg.getInt("mana-abilities.treecapitator.unlock-level", 5));
        this.treecapMana = Math.max(1.0, cfg.getDouble("mana-abilities.treecapitator.mana-cost", 30.0));
        this.treecapCooldownSec = Math.max(5, cfg.getInt("mana-abilities.treecapitator.cooldown-seconds", 120));
        this.treecapMaxLogs = Math.max(4, cfg.getInt("mana-abilities.treecapitator.max-logs", 48));

        this.replenishEnabled = cfg.getBoolean("mana-abilities.replenish.enabled", true);
        this.replenishUnlock = Math.max(1, cfg.getInt("mana-abilities.replenish.unlock-level", 5));
        this.replenishMana = Math.max(1.0, cfg.getDouble("mana-abilities.replenish.mana-cost", 20.0));
        this.replenishCooldownSec = Math.max(5, cfg.getInt("mana-abilities.replenish.cooldown-seconds", 90));
        this.replenishDurationSec = Math.max(3, cfg.getInt("mana-abilities.replenish.base-duration-seconds", 15));

        this.absorptionEnabled = cfg.getBoolean("mana-abilities.absorption.enabled", true);
        this.absorptionUnlock = Math.max(1, cfg.getInt("mana-abilities.absorption.unlock-level", 5));
        this.absorptionMana = Math.max(1.0, cfg.getDouble("mana-abilities.absorption.mana-cost", 35.0));
        this.absorptionCooldownSec = Math.max(5, cfg.getInt("mana-abilities.absorption.cooldown-seconds", 150));
        this.absorptionDurationSec = Math.max(3, cfg.getInt("mana-abilities.absorption.base-duration-seconds", 12));
        this.absorptionShieldPct = Math.max(0.05, Math.min(0.60, cfg.getDouble("mana-abilities.absorption.shield-percent-max-hp", 0.20)));

        this.levelUpMoney = Math.max(0.0, cfg.getDouble("level-up-rewards.money-per-level", 150.0));
        this.milestone10Money = Math.max(0.0, cfg.getDouble("level-up-rewards.milestone-every-10-money", 2000.0));

        this.actionBarEnabled = cfg.getBoolean("actionbar.enabled", true);
        this.xpFlashDurationMs = Math.max(1000L, cfg.getLong("actionbar.xp-flash-duration-ms", 3000L));

        for (Player p : Bukkit.getOnlinePlayers()) {
            applyPlayerAttributes(p);
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    public int getMaxSkillLevel() {
        return maxSkillLevel;
    }

    public double getSpawnerMobXpMultiplier() {
        return spawnerMobXpMultiplier;
    }

    /*
     * Returns whether RPG stats and high-HP scaling are temporarily bypassed for a player
     * (e.g. inside a Ranked Arena Vanilla Kit match).
     */
    public boolean isBypassed(@NotNull Player player) {
        if (!enabled) {
            return true;
        }
        if (!bypassInRankedVanilla) {
            return false;
        }
        RankedManager rm = plugin.getRankedManager();
        RankedSession session = rm.getActiveSession();
        return session != null
                && rm.isInRanked(player.getUniqueId())
                && session.getKitMode() == RankedKitMode.VANILLA;
    }

    /*
     * Returns or creates the in-memory RPG profile for a UUID.
     */
    public @NotNull PlayerRpgProfile getProfile(@NotNull UUID uuid) {
        return profiles.computeIfAbsent(uuid, PlayerRpgProfile::new);
    }

    /*
     * Asynchronously loads a player's RPG skills from SQL on join and applies attributes on entity thread.
     */
    public void loadPlayer(@NotNull Player player) {
        UUID uuid = player.getUniqueId();
        PlayerRpgProfile profile = getProfile(uuid);
        db.executeAsync(conn -> {
            String sql = "SELECT skill_id, skill_level, skill_xp FROM " + db.getPrefix() + "player_skills WHERE player_uuid = ?";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        RpgSkillType type = RpgSkillType.fromName(rs.getString("skill_id"));
                        if (type != null) {
                            profile.loadSkill(type, rs.getInt("skill_level"), rs.getDouble("skill_xp"));
                        }
                    }
                }
            }
            profile.setMana(getMaxMana(profile));
            player.getScheduler().run(plugin, task -> {
                if (player.isOnline()) {
                    applyPlayerAttributes(player);
                }
            }, null);
        });
    }

    /*
     * Flushes a player's RPG skills to SQL asynchronously and cleans up cooldowns on quit.
     */
    public void saveAndUnloadPlayer(@NotNull UUID uuid) {
        PlayerRpgProfile profile = profiles.get(uuid);
        if (profile != null && profile.isDirty()) {
            saveProfileAsync(profile);
        }
    }

    /*
     * Saves a single RPG profile asynchronously to hn_player_skills.
     */
    public void saveProfileAsync(@NotNull PlayerRpgProfile profile) {
        profile.clearDirty();
        db.executeAsync(conn -> saveProfileInternal(conn, profile));
    }

    /*
     * Writes all 8 skills for a profile into hn_player_skills using dialect-safe upsert.
     */
    private void saveProfileInternal(@NotNull java.sql.Connection conn, @NotNull PlayerRpgProfile profile) throws java.sql.SQLException {
        String table = db.getPrefix() + "player_skills";
        String sql = db.isMysql()
                ? "INSERT INTO " + table + " (player_uuid, skill_id, skill_level, skill_xp) VALUES (?, ?, ?, ?) "
                + "ON DUPLICATE KEY UPDATE skill_level = VALUES(skill_level), skill_xp = VALUES(skill_xp)"
                : "INSERT OR REPLACE INTO " + table + " (player_uuid, skill_id, skill_level, skill_xp) VALUES (?, ?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (RpgSkillType type : RpgSkillType.values()) {
                ps.setString(1, profile.getPlayerUuid().toString());
                ps.setString(2, type.getId());
                ps.setInt(3, profile.getLevel(type));
                ps.setDouble(4, profile.getXp(type));
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    /*
     * Computes XP required to advance from the given level to level + 1.
     */
    public double getXpRequired(int currentLevel) {
        return Math.round(baseXp * Math.pow(Math.max(1, currentLevel), xpExponent));
    }

    /*
     * Grants RPG skill XP to a player, handling multi-level ups, rewards, sound, and ActionBar flash.
     */
    public void addSkillXp(@NotNull Player player, @NotNull RpgSkillType skill, double amount) {
        if (!enabled || amount <= 0.0 || isBypassed(player)) {
            return;
        }
        PlayerRpgProfile profile = getProfile(player.getUniqueId());
        int currentLevel = profile.getLevel(skill);
        if (currentLevel >= maxSkillLevel) {
            return;
        }

        double currentXp = profile.getXp(skill) + amount;
        boolean leveledUp = false;
        while (currentLevel < maxSkillLevel) {
            double needed = getXpRequired(currentLevel);
            if (currentXp < needed) {
                break;
            }
            currentXp -= needed;
            currentLevel++;
            leveledUp = true;
            onSkillLevelUp(player, skill, currentLevel);
        }
        if (currentLevel >= maxSkillLevel) {
            currentXp = 0.0;
        }
        profile.setLevel(skill, currentLevel);
        profile.setXp(skill, currentXp);

        double req = getXpRequired(currentLevel);
        boolean indo = isIndonesian(player);
        String flash = skill.getColorTag() + "+" + String.format(Locale.US, "%.1f", amount) + " "
                + skill.getDisplayName(indo) + " XP" + skill.getColorCloseTag()
                + " <gray>(" + NUM_FMT.format(Math.floor(currentXp)) + "/" + NUM_FMT.format(req) + ")</gray>";
        profile.setXpFlash(flash, xpFlashDurationMs);

        if (leveledUp) {
            applyPlayerAttributes(player);
            saveProfileAsync(profile);
        }
    }

    /*
     * Grants level-up money rewards and notifies the player on skill advancement.
     */
    private void onSkillLevelUp(@NotNull Player player, @NotNull RpgSkillType skill, int newLevel) {
        boolean indo = isIndonesian(player);
        double moneyReward = levelUpMoney;
        if (newLevel % 10 == 0) {
            moneyReward += milestone10Money;
        }
        CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
        if (moneyReward > 0.0) {
            plugin.getEconomyManager().deposit(player.getUniqueId(), player.getName(), primary.id(), moneyReward);
        }

        String msg = indo
                ? "Skill " + skill.getColorTag() + skill.getDisplayName(true) + skill.getColorCloseTag()
                + " naik ke " + MessageService.hl(MessageStatus.SUCCESS, "Level " + newLevel)
                + (moneyReward > 0.0 ? " <gray>(+" + primary.format(moneyReward) + ")</gray>" : "") + "!"
                : "Skill " + skill.getColorTag() + skill.getDisplayName(false) + skill.getColorCloseTag()
                + " reached " + MessageService.hl(MessageStatus.SUCCESS, "Level " + newLevel)
                + (moneyReward > 0.0 ? " <gray>(+" + primary.format(moneyReward) + ")</gray>" : "") + "!";
        plugin.getMessageService().sendStatus(player, MessageStatus.SUCCESS, msg);
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.85f, 1.2f);
    }

    /*
     * Sets a player's skill level directly (admin command).
     */
    public void setSkillLevel(@NotNull Player player, @NotNull RpgSkillType skill, int level) {
        PlayerRpgProfile profile = getProfile(player.getUniqueId());
        profile.setLevel(skill, Math.max(1, Math.min(maxSkillLevel, level)));
        profile.setXp(skill, 0.0);
        applyPlayerAttributes(player);
        saveProfileAsync(profile);
    }

    /*
     * Resets one or all skills for a player back to Level 1.
     */
    public void resetSkills(@NotNull Player player, @Nullable RpgSkillType singleSkill) {
        PlayerRpgProfile profile = getProfile(player.getUniqueId());
        if (singleSkill != null) {
            profile.setLevel(singleSkill, 1);
            profile.setXp(singleSkill, 0.0);
        } else {
            for (RpgSkillType t : RpgSkillType.values()) {
                profile.setLevel(t, 1);
                profile.setXp(t, 0.0);
            }
        }
        applyPlayerAttributes(player);
        saveProfileAsync(profile);
    }

    /*
     * Computes target Max HP combining Base HP + RPG Health Stat + Equipped Armor Upgrade (+4/+7/+10) HP.
     */
    public double computeTargetMaxHealth(@NotNull Player player) {
        if (isBypassed(player)) {
            return 20.0;
        }
        PlayerRpgProfile profile = getProfile(player.getUniqueId());
        double skillHp = profile.getStat(RpgStatType.HEALTH);
        double armorHp = CustomEnchantData.getTotalEquippedArmorHealthBonus(player);
        return Math.min(maxHealthCap, Math.max(20.0, Math.round(baseHealth + skillHp + armorHp)));
    }

    /*
     * Computes additive Strength attack damage bonus percentage (scaled down for PvP).
     */
    public double getStrengthDamageBonusPercent(@NotNull Player player, boolean pvpTarget) {
        if (isBypassed(player)) {
            return 0.0;
        }
        double strength = getProfile(player.getUniqueId()).getStat(RpgStatType.STRENGTH);
        double pct = Math.min(maxStrengthBonusPercent, strength * strengthDmgPerPoint);
        return pvpTarget ? (pct * pvpStrengthScaleFactor) : pct;
    }

    /*
     * Computes diminishing-returns Toughness damage reduction percentage (never reaches 100%).
     */
    public double getToughnessReductionPercent(@NotNull Player player) {
        if (isBypassed(player)) {
            return 0.0;
        }
        double toughness = getProfile(player.getUniqueId()).getStat(RpgStatType.TOUGHNESS);
        if (toughness <= 0.0) {
            return 0.0;
        }
        double dr = (toughness / (toughness + toughnessDiminishingK)) * 100.0;
        return Math.min(maxToughnessDrPercent, dr);
    }

    /*
     * Computes double-drop chance percentage from Luck stat.
     */
    public double getLuckDoubleDropPercent(@NotNull Player player) {
        if (isBypassed(player)) {
            return 0.0;
        }
        double luck = getProfile(player.getUniqueId()).getStat(RpgStatType.LUCK);
        return Math.min(maxLuckDoubleDropPercent, luck * luckDoubleDropPerPoint);
    }

    /*
     * Computes bonus Vanilla EXP percentage from Wisdom stat.
     */
    public double getWisdomXpBonusPercent(@NotNull Player player) {
        if (isBypassed(player)) {
            return 0.0;
        }
        double wisdom = getProfile(player.getUniqueId()).getStat(RpgStatType.WISDOM);
        return Math.min(maxWisdomXpBonusPercent, wisdom * wisdomXpBonusPerPoint);
    }

    /*
     * Computes Max Mana from Wisdom stat.
     */
    public double getMaxMana(@NotNull PlayerRpgProfile profile) {
        double wisdom = profile.getStat(RpgStatType.WISDOM);
        return Math.min(maxManaCap, baseMana + (wisdom * manaPerWisdom));
    }

    /*
     * Applies Max HP and clean Health Scaling (10-20 hearts visual cap) to a player.
     */
    public void applyPlayerAttributes(@NotNull Player player) {
        AttributeInstance attr = player.getAttribute(Attribute.MAX_HEALTH);
        if (attr == null) {
            return;
        }
        boolean bypassed = isBypassed(player);
        double targetMax = computeTargetMaxHealth(player);
        if (Math.abs(attr.getBaseValue() - targetMax) >= 0.5) {
            double ratio = attr.getBaseValue() > 0.0 ? Math.min(1.0, player.getHealth() / attr.getBaseValue()) : 1.0;
            attr.setBaseValue(targetMax);
            if (!player.isDead()) {
                player.setHealth(Math.max(1.0, Math.min(targetMax, targetMax * ratio)));
            }
        }
        if (bypassed || !healthScalingEnabled || targetMax <= 20.0) {
            if (player.isHealthScaled()) {
                player.setHealthScaled(false);
            }
        } else {
            double visualScale = minHeartsScale + ((targetMax - 20.0) / Math.max(1.0, maxHealthCap - 20.0)) * (maxHeartsScale - minHeartsScale);
            visualScale = Math.max(minHeartsScale, Math.min(maxHeartsScale, Math.round(visualScale / 2.0) * 2.0));
            if (!player.isHealthScaled() || Math.abs(player.getHealthScale() - visualScale) >= 0.5) {
                player.setHealthScaled(true);
                player.setHealthScale(visualScale);
            }
        }
    }

    /*
     * Activates Speed Mine (Mining Mana Ability) when sneaking + right-clicking with a Pickaxe.
     */
    public boolean tryActivateSpeedMine(@NotNull Player player) {
        if (!speedMineEnabled || isBypassed(player)) {
            return false;
        }
        PlayerRpgProfile profile = getProfile(player.getUniqueId());
        int lvl = profile.getLevel(RpgSkillType.MINING);
        if (lvl < speedMineUnlock) {
            return false;
        }
        if (!consumeManaAndCooldown(player, profile, "speed_mine", speedMineMana, speedMineCooldownSec)) {
            return false;
        }
        int durTicks = (speedMineDurationSec + (lvl / 15)) * 20;
        player.addPotionEffect(new PotionEffect(PotionEffectType.HASTE, durTicks, speedMineHasteAmp, true, true));
        player.playSound(player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.8f, 1.3f);
        plugin.getMessageService().sendStatus(player, MessageStatus.SUCCESS,
                "Activated <#48CAE4>Speed Mine</#48CAE4> (" + (durTicks / 20) + "s)!");
        return true;
    }

    /*
     * Activates Treecapitator (Foraging Mana Ability) when sneaking + right-clicking a log with an Axe.
     */
    public boolean tryActivateTreecapitator(@NotNull Player player, @NotNull Block startLog) {
        if (!treecapEnabled || isBypassed(player) || !Tag.LOGS.isTagged(startLog.getType())) {
            return false;
        }
        PlayerRpgProfile profile = getProfile(player.getUniqueId());
        int lvl = profile.getLevel(RpgSkillType.FORAGING);
        if (lvl < treecapUnlock) {
            return false;
        }
        if (!consumeManaAndCooldown(player, profile, "treecapitator", treecapMana, treecapCooldownSec)) {
            return false;
        }

        ItemStack tool = player.getInventory().getItemInMainHand();
        Material targetType = startLog.getType();
        Queue<Block> queue = new ArrayDeque<>();
        Set<Block> visited = new HashSet<>();
        queue.add(startLog);
        visited.add(startLog);
        int broken = 0;

        while (!queue.isEmpty() && broken < treecapMaxLogs) {
            Block b = queue.poll();
            if (b.getType() != targetType) {
                continue;
            }
            b.breakNaturally(tool);
            broken++;
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = 0; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0) {
                            continue;
                        }
                        Block rel = b.getRelative(dx, dy, dz);
                        if (rel.getType() == targetType && visited.add(rel)) {
                            queue.add(rel);
                        }
                    }
                }
            }
        }
        addSkillXp(player, RpgSkillType.FORAGING, broken * 4.0);
        player.playSound(player.getLocation(), Sound.ENTITY_ZOMBIE_BREAK_WOODEN_DOOR, 0.6f, 1.2f);
        plugin.getMessageService().sendStatus(player, MessageStatus.SUCCESS,
                "Activated <#8AC926>Treecapitator</#8AC926> (" + broken + " logs)!");
        return true;
    }

    /*
     * Activates Replenish (Farming Mana Ability) when sneaking + right-clicking with a Hoe.
     */
    public boolean tryActivateReplenish(@NotNull Player player) {
        if (!replenishEnabled || isBypassed(player)) {
            return false;
        }
        PlayerRpgProfile profile = getProfile(player.getUniqueId());
        int lvl = profile.getLevel(RpgSkillType.FARMING);
        if (lvl < replenishUnlock) {
            return false;
        }
        if (!consumeManaAndCooldown(player, profile, "replenish", replenishMana, replenishCooldownSec)) {
            return false;
        }
        int durSec = replenishDurationSec + (lvl / 10);
        profile.setReplenishActiveUntilMs(System.currentTimeMillis() + (durSec * 1000L));
        player.playSound(player.getLocation(), Sound.ITEM_BONE_MEAL_USE, 0.9f, 1.1f);
        plugin.getMessageService().sendStatus(player, MessageStatus.SUCCESS,
                "Activated <#55FF55>Replenish</#55FF55> (" + durSec + "s auto-replant)!");
        return true;
    }

    /*
     * Activates Absorption Shield (Fighting/Defense Mana Ability) when sneaking + right-clicking with a Sword.
     */
    public boolean tryActivateAbsorption(@NotNull Player player) {
        if (!absorptionEnabled || isBypassed(player)) {
            return false;
        }
        PlayerRpgProfile profile = getProfile(player.getUniqueId());
        int lvl = Math.max(profile.getLevel(RpgSkillType.FIGHTING), profile.getLevel(RpgSkillType.DEFENSE));
        if (lvl < absorptionUnlock) {
            return false;
        }
        if (!consumeManaAndCooldown(player, profile, "absorption", absorptionMana, absorptionCooldownSec)) {
            return false;
        }
        double maxHp = computeTargetMaxHealth(player);
        double shieldAmount = Math.max(4.0, Math.min(200.0, maxHp * absorptionShieldPct));
        int durTicks = (absorptionDurationSec + (lvl / 15)) * 20;
        int amp = Math.max(0, (int) Math.round(shieldAmount / 4.0) - 1);
        player.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, durTicks, Math.min(10, amp), true, true));
        player.playSound(player.getLocation(), Sound.ITEM_TOTEM_USE, 0.5f, 1.4f);
        plugin.getMessageService().sendStatus(player, MessageStatus.SUCCESS,
                "Activated <#C77DFF>Absorption Shield</#C77DFF> (+" + Math.round(shieldAmount) + " Shield HP)!");
        return true;
    }

    /*
     * Validates cooldown & mana cost for an active mana ability and deducts mana if ready.
     */
    private boolean consumeManaAndCooldown(@NotNull Player player,
                                           @NotNull PlayerRpgProfile profile,
                                           @NotNull String abilityId,
                                           double manaCost,
                                           int cooldownSec) {
        long now = System.currentTimeMillis();
        String cdKey = player.getUniqueId() + ":" + abilityId;
        long readyAt = abilityCooldowns.getOrDefault(cdKey, 0L);
        if (now < readyAt) {
            long remSec = Math.max(1L, (readyAt - now + 999L) / 1000L);
            plugin.getMessageService().sendStatus(player, MessageStatus.WARNING,
                    "Ability cooldown: " + MessageService.hl(MessageStatus.WARNING, remSec + "s") + ".");
            return false;
        }
        if (profile.getMana() < manaCost) {
            plugin.getMessageService().sendStatus(player, MessageStatus.WARNING,
                    "Not enough Mana! Needed " + MessageService.hl(MessageStatus.WARNING, NUM_FMT.format(manaCost) + " Mana") + ".");
            return false;
        }
        profile.setMana(profile.getMana() - manaCost);
        abilityCooldowns.put(cdKey, now + (cooldownSec * 1000L));
        return true;
    }

    /*
     * Records a player-placed block to prevent XP farming via place-and-break loops.
     */
    public void markPlacedBlock(@NotNull Block block) {
        if (!trackPlacedBlocks) {
            return;
        }
        if (placedBlocks.size() >= MAX_PLACED_TRACKED) {
            placedBlocks.clear();
        }
        placedBlocks.add(blockKey(block));
    }

    /*
     * Checks and removes a block from the player-placed tracker; returns true if it was player-placed.
     */
    public boolean consumePlacedBlock(@NotNull Block block) {
        if (!trackPlacedBlocks) {
            return false;
        }
        return placedBlocks.remove(blockKey(block));
    }

    private static @NotNull String blockKey(@NotNull Block b) {
        return b.getWorld().getName() + ":" + b.getX() + ":" + b.getY() + ":" + b.getZ();
    }

    /*
     * Starts the 1-second GlobalRegionScheduler tick handling mana regen, scaled HP regen,
     * attribute syncing (including Armor +4/+7/+10 & Ranked Vanilla bypass), ActionBar HUD, and periodic SQL saves.
     */
    private void startTicker() {
        tickerTask = Bukkit.getGlobalRegionScheduler().runAtFixedRate(plugin, task -> {
            if (!enabled) {
                return;
            }
            tickCount++;
            long now = System.currentTimeMillis();
            boolean regenCycle = (tickCount % 2 == 0);
            boolean saveCycle = (tickCount % 60 == 0);

            for (Player player : Bukkit.getOnlinePlayers()) {
                PlayerRpgProfile profile = getProfile(player.getUniqueId());
                if (saveCycle && profile.isDirty()) {
                    saveProfileAsync(profile);
                }

                player.getScheduler().run(plugin, entityTask -> {
                    if (!player.isOnline() || player.isDead()) {
                        return;
                    }
                    applyPlayerAttributes(player);
                    if (isBypassed(player)) {
                        return;
                    }

                    double maxMana = getMaxMana(profile);
                    if (profile.getMana() < maxMana) {
                        profile.setMana(Math.min(maxMana, profile.getMana() + manaRegenPerSecond));
                    }

                    AttributeInstance hpAttr = player.getAttribute(Attribute.MAX_HEALTH);
                    double maxHp = hpAttr != null ? hpAttr.getValue() : 20.0;

                    if (regenCycle && player.getHealth() < maxHp && player.getFoodLevel() >= regenMinFoodLevel) {
                        double regenStat = profile.getStat(RpgStatType.REGENERATION);
                        double heal = (regenStat * regenHpPerPoint) + (maxHp * regenPctMaxHpOutOfCombat);
                        if (profile.isInCombat(now)) {
                            heal *= regenInCombatMultiplier;
                        }
                        if (heal > 0.05) {
                            player.setHealth(Math.min(maxHp, player.getHealth() + heal));
                        }
                    }

                    if (actionBarEnabled && profile.isActionBarEnabled()) {
                        String flash = profile.getActiveXpFlash(now);
                        String bar = "<#FF5555>❤ " + Math.round(player.getHealth()) + "/" + Math.round(maxHp) + "</#FF5555>"
                                + (flash.isEmpty() ? "" : "   " + flash)
                                + "   <#48CAE4>✦ " + Math.round(profile.getMana()) + "/" + Math.round(maxMana) + " Mana</#48CAE4>";
                        player.sendActionBar(TextUtil.parse(bar));
                    }
                }, null);
            }
        }, 20L, 20L);
    }

    /*
     * Cancels ticker and synchronously flushes dirty RPG profiles to SQL on plugin shutdown.
     */
    public void shutdown() {
        if (tickerTask != null) {
            tickerTask.cancel();
            tickerTask = null;
        }
        for (PlayerRpgProfile profile : profiles.values()) {
            if (profile.isDirty()) {
                profile.clearDirty();
                db.executeSync(conn -> saveProfileInternal(conn, profile));
            }
        }
        placedBlocks.clear();
        abilityCooldowns.clear();
    }

    /*
     * Checks whether the player has Indonesian language active.
     */
    public boolean isIndonesian(@NotNull Player player) {
        return plugin.getLanguageManager().getEffectiveLanguage(player).code().toLowerCase(Locale.ROOT).startsWith("id");
    }
}
