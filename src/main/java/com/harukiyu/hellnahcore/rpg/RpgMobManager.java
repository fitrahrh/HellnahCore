package com.harukiyu.hellnahcore.rpg;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.util.TextUtil;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Boss;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/*
 * Manages AuraMobs-inspired Leveled Hostile Mobs for HellnahCore Full RPG.
 * Scales mob HP, attack damage, capped movement speed, nametag display, and XP rewards
 * based on nearby players' average RPG skill level with a Spawn Safe Zone cap.
 */
public final class RpgMobManager {

    private final HellnahCore plugin;
    private final NamespacedKey keyMobLevel;
    private final NamespacedKey keyBaseName;

    private boolean enabled = true;
    private int maxMobLevel = 100;
    private double checkRadius = 40.0;
    private boolean spawnSafeZoneEnabled = true;
    private double spawnSafeZoneRadius = 600.0;
    private int maxLevelNearSpawn = 15;
    private double distanceBlocksPerLevel = 150.0;

    private double healthPercentPerLevel = 10.0;
    private double maxHealthMultiplier = 12.0;
    private double damagePercentPerLevel = 5.0;
    private double maxDamageMultiplier = 6.0;
    private double speedBonusPerLevel = 0.002;
    private double maxSpeedBonus = 0.20;
    private double xpBonusPercentPerLevel = 2.0;

    private boolean nametagEnabled = true;
    private boolean nametagAlwaysVisible = false;
    private final Set<String> disabledWorlds = new HashSet<>();

    /*
     * Initializes PDC keys and loads rpg-mobs.yml.
     */
    public RpgMobManager(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
        this.keyMobLevel = new NamespacedKey(plugin, "rpg_mob_level");
        this.keyBaseName = new NamespacedKey(plugin, "rpg_mob_base_name");
        reload();
    }

    /*
     * Reloads rpg-mobs.yml configuration.
     */
    public void reload() {
        disabledWorlds.clear();
        File file = new File(plugin.getDataFolder(), "rpg-mobs.yml");
        if (!file.exists()) {
            plugin.saveResource("rpg-mobs.yml", false);
        }
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        this.enabled = cfg.getBoolean("enabled", true);
        this.maxMobLevel = Math.max(1, cfg.getInt("max-mob-level", 100));
        this.checkRadius = Math.max(8.0, cfg.getDouble("check-radius", 40.0));
        this.spawnSafeZoneEnabled = cfg.getBoolean("spawn-safe-zone.enabled", true);
        this.spawnSafeZoneRadius = Math.max(50.0, cfg.getDouble("spawn-safe-zone.radius-blocks", 600.0));
        this.maxLevelNearSpawn = Math.max(1, cfg.getInt("spawn-safe-zone.max-level-near-spawn", 15));
        this.distanceBlocksPerLevel = Math.max(25.0, cfg.getDouble("distance-blocks-per-level", 150.0));

        this.healthPercentPerLevel = Math.max(0.0, cfg.getDouble("scaling.health-percent-per-level", 10.0));
        this.maxHealthMultiplier = Math.max(1.0, cfg.getDouble("scaling.max-health-multiplier", 12.0));
        this.damagePercentPerLevel = Math.max(0.0, cfg.getDouble("scaling.damage-percent-per-level", 5.0));
        this.maxDamageMultiplier = Math.max(1.0, cfg.getDouble("scaling.max-damage-multiplier", 6.0));
        this.speedBonusPerLevel = Math.max(0.0, cfg.getDouble("scaling.speed-bonus-per-level", 0.002));
        this.maxSpeedBonus = Math.max(0.0, cfg.getDouble("scaling.max-speed-bonus", 0.20));
        this.xpBonusPercentPerLevel = Math.max(0.0, cfg.getDouble("scaling.xp-bonus-percent-per-level", 2.0));

        this.nametagEnabled = cfg.getBoolean("nametag.enabled", true);
        this.nametagAlwaysVisible = cfg.getBoolean("nametag.always-visible", false);

        for (String w : cfg.getStringList("disabled-worlds")) {
            disabledWorlds.add(w.toLowerCase(Locale.ROOT));
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    /*
     * Applies RPG level scaling to a newly spawned hostile mob if eligible.
     */
    public void handleMobSpawn(@NotNull LivingEntity entity, @NotNull CreatureSpawnEvent.SpawnReason reason) {
        if (!enabled || !(entity instanceof Enemy) || entity instanceof Boss) {
            return;
        }
        if (entity.customName() != null) {
            return;
        }
        World world = entity.getWorld();
        if (disabledWorlds.contains(world.getName().toLowerCase(Locale.ROOT))) {
            return;
        }
        if (reason == CreatureSpawnEvent.SpawnReason.CUSTOM || reason == CreatureSpawnEvent.SpawnReason.COMMAND) {
            return;
        }

        int level = computeSpawnLevel(entity.getLocation());
        applyMobLevel(entity, level);
    }

    /*
     * Computes mob level from nearby players' average RPG skill level (within checkRadius),
     * falling back to distance from world spawn, and enforcing the Spawn Safe Zone cap.
     */
    public int computeSpawnLevel(@NotNull Location loc) {
        World world = loc.getWorld();
        if (world == null) {
            return 1;
        }

        RpgSkillManager skillMgr = plugin.getRpgSkillManager();
        double sumAvg = 0.0;
        int count = 0;
        double radiusSq = checkRadius * checkRadius;
        for (Player p : world.getPlayers()) {
            if (p.getLocation().distanceSquared(loc) <= radiusSq) {
                PlayerRpgProfile profile = skillMgr.getProfile(p.getUniqueId());
                sumAvg += profile.getAverageSkillLevel();
                count++;
            }
        }

        Location spawn = world.getSpawnLocation();
        double distFromSpawn = Math.hypot(loc.getX() - spawn.getX(), loc.getZ() - spawn.getZ());

        int computed;
        if (count > 0) {
            computed = (int) Math.round(sumAvg / count);
        } else {
            computed = 1 + (int) Math.floor(distFromSpawn / distanceBlocksPerLevel);
        }

        if (spawnSafeZoneEnabled && distFromSpawn <= spawnSafeZoneRadius) {
            computed = Math.min(computed, maxLevelNearSpawn);
        }
        return Math.max(1, Math.min(maxMobLevel, computed));
    }

    /*
     * Applies HP, Damage, capped Speed, PDC metadata, and nametag to a hostile mob.
     */
    public void applyMobLevel(@NotNull LivingEntity entity, int level) {
        int clamped = Math.max(1, Math.min(maxMobLevel, level));
        int extra = clamped - 1;

        AttributeInstance maxHpAttr = entity.getAttribute(Attribute.MAX_HEALTH);
        if (maxHpAttr != null) {
            double hpMult = Math.min(maxHealthMultiplier, 1.0 + (extra * (healthPercentPerLevel / 100.0)));
            double newMax = Math.max(1.0, Math.round(maxHpAttr.getBaseValue() * hpMult));
            maxHpAttr.setBaseValue(newMax);
            entity.setHealth(newMax);
        }

        AttributeInstance dmgAttr = entity.getAttribute(Attribute.ATTACK_DAMAGE);
        if (dmgAttr != null && dmgAttr.getBaseValue() > 0.0) {
            double dmgMult = Math.min(maxDamageMultiplier, 1.0 + (extra * (damagePercentPerLevel / 100.0)));
            dmgAttr.setBaseValue(dmgAttr.getBaseValue() * dmgMult);
        }

        AttributeInstance speedAttr = entity.getAttribute(Attribute.MOVEMENT_SPEED);
        if (speedAttr != null && extra > 0 && maxSpeedBonus > 0.0) {
            double speedBonus = Math.min(maxSpeedBonus, extra * speedBonusPerLevel);
            speedAttr.setBaseValue(speedAttr.getBaseValue() * (1.0 + speedBonus));
        }

        String prettyName = formatEntityName(entity.getType().name());
        PersistentDataContainer pdc = entity.getPersistentDataContainer();
        pdc.set(keyMobLevel, PersistentDataType.INTEGER, clamped);
        pdc.set(keyBaseName, PersistentDataType.STRING, prettyName);

        if (nametagEnabled) {
            updateMobNametag(entity, entity.getHealth());
        }
    }

    /*
     * Updates a leveled mob's custom nametag to display current HP cleanly.
     */
    public void updateMobNametag(@NotNull LivingEntity entity, double currentHealth) {
        if (!nametagEnabled) {
            return;
        }
        int lvl = getMobLevel(entity);
        if (lvl <= 0) {
            return;
        }
        PersistentDataContainer pdc = entity.getPersistentDataContainer();
        String baseName = pdc.getOrDefault(keyBaseName, PersistentDataType.STRING, formatEntityName(entity.getType().name()));
        AttributeInstance maxHpAttr = entity.getAttribute(Attribute.MAX_HEALTH);
        double maxHp = maxHpAttr != null ? maxHpAttr.getValue() : 20.0;
        long hpNow = Math.max(0L, Math.round(currentHealth));
        long hpMax = Math.max(1L, Math.round(maxHp));

        String lvlColor = lvl >= 75 ? "<#FF4D6D>"
                : (lvl >= 50 ? "<#FF9F1C>"
                : (lvl >= 25 ? "<#C77DFF>"
                : (lvl >= 10 ? "<#48CAE4>" : "<#55FF55>")));
        String lvlClose = "</" + lvlColor.substring(1);

        String tag = lvlColor + "Lvl " + lvl + lvlClose
                + " <dark_gray>|</dark_gray> <white>" + baseName + "</white>"
                + " <dark_gray>|</dark_gray> <#FF5555>❤ " + hpNow + "<gray>/" + hpMax + "</gray></#FF5555>";
        entity.customName(TextUtil.parse(tag));
        entity.setCustomNameVisible(nametagAlwaysVisible);
    }

    /*
     * Returns the assigned RPG level of a mob, or 0 if not a leveled RPG mob.
     */
    public int getMobLevel(@Nullable LivingEntity entity) {
        if (entity == null) {
            return 0;
        }
        return entity.getPersistentDataContainer().getOrDefault(keyMobLevel, PersistentDataType.INTEGER, 0);
    }

    /*
     * Computes XP reward multiplier granted when killing a mob of the given RPG level.
     */
    public double getXpMultiplierForMob(@Nullable LivingEntity entity) {
        int lvl = getMobLevel(entity);
        if (lvl <= 1) {
            return 1.0;
        }
        return 1.0 + ((lvl - 1) * (xpBonusPercentPerLevel / 100.0));
    }

    /*
     * Formats an EntityType enum name into clean Title Case.
     */
    private static @NotNull String formatEntityName(@NotNull String raw) {
        String[] parts = raw.toLowerCase(Locale.ROOT).split("_");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) {
                continue;
            }
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
        }
        return sb.toString();
    }
}
