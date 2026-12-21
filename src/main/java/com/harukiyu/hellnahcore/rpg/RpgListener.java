package com.harukiyu.hellnahcore.rpg;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.enchant.EnchantTargetCategory;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerExpChangeEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;

import java.util.concurrent.ThreadLocalRandom;

/*
 * Event listener driving HellnahCore Full RPG skill XP, stat combat modifiers,
 * passive abilities, active mana abilities, placed-block anti-exploit, and leveled mobs.
 */
public final class RpgListener implements Listener {

    private final HellnahCore plugin;
    private final RpgSkillManager skillManager;
    private final RpgMobManager mobManager;
    private final NamespacedKey keySpawnerMob;

    /*
     * Constructs the RPG listener.
     */
    public RpgListener(@NotNull HellnahCore plugin,
                       @NotNull RpgSkillManager skillManager,
                       @NotNull RpgMobManager mobManager) {
        this.plugin = plugin;
        this.skillManager = skillManager;
        this.mobManager = mobManager;
        this.keySpawnerMob = new NamespacedKey(plugin, "rpg_spawner_mob");
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(@NotNull PlayerJoinEvent event) {
        skillManager.loadPlayer(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(@NotNull PlayerQuitEvent event) {
        skillManager.saveAndUnloadPlayer(event.getPlayer().getUniqueId());
    }

    /*
     * Scales newly spawned hostile mobs and marks spawner-origin mobs for XP dampening.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCreatureSpawn(@NotNull CreatureSpawnEvent event) {
        LivingEntity entity = event.getEntity();
        CreatureSpawnEvent.SpawnReason reason = event.getSpawnReason();
        if (reason == CreatureSpawnEvent.SpawnReason.SPAWNER
                || reason == CreatureSpawnEvent.SpawnReason.TRIAL_SPAWNER) {
            entity.getPersistentDataContainer().set(keySpawnerMob, PersistentDataType.BYTE, (byte) 1);
        }
        mobManager.handleMobSpawn(entity, reason);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockPlace(@NotNull BlockPlaceEvent event) {
        if (event.getPlayer().getGameMode() == GameMode.CREATIVE) {
            return;
        }
        skillManager.markPlacedBlock(event.getBlockPlaced());
    }

    /*
     * Awards Mining, Farming, Foraging, and Excavation XP plus Luck double-drops and Replenish auto-replant.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(@NotNull BlockBreakEvent event) {
        if (!skillManager.isEnabled()) {
            return;
        }
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.CREATIVE || skillManager.isBypassed(player)) {
            return;
        }
        Block block = event.getBlock();
        Material mat = block.getType();
        boolean wasPlaced = skillManager.consumePlacedBlock(block);

        if (block.getBlockData() instanceof Ageable ageable && isCrop(mat)) {
            if (ageable.getAge() >= ageable.getMaximumAge()) {
                skillManager.addSkillXp(player, RpgSkillType.FARMING, 8.0);
                tryLuckDoubleDrop(player, block);
                PlayerRpgProfile profile = skillManager.getProfile(player.getUniqueId());
                if (profile.isReplenishActive(System.currentTimeMillis())) {
                    Material cropType = mat;
                    Bukkit.getRegionScheduler().runDelayed(plugin, block.getLocation(), task -> {
                        if (block.getType().isAir()) {
                            block.setType(cropType);
                            if (block.getBlockData() instanceof Ageable replanted) {
                                replanted.setAge(0);
                                block.setBlockData(replanted);
                            }
                        }
                    }, 3L);
                }
            }
            return;
        }

        if (wasPlaced) {
            return;
        }

        double miningXp = getMiningXp(mat);
        if (miningXp > 0.0) {
            skillManager.addSkillXp(player, RpgSkillType.MINING, miningXp);
            if (miningXp >= 5.0) {
                tryLuckDoubleDrop(player, block);
            }
            return;
        }

        if (Tag.LOGS.isTagged(mat)) {
            skillManager.addSkillXp(player, RpgSkillType.FORAGING, 6.0);
            tryLuckDoubleDrop(player, block);
            return;
        }

        double excavationXp = getExcavationXp(mat);
        if (excavationXp > 0.0) {
            skillManager.addSkillXp(player, RpgSkillType.EXCAVATION, excavationXp);
            tryLuckDoubleDrop(player, block);
            int excLvl = skillManager.getProfile(player.getUniqueId()).getLevel(RpgSkillType.EXCAVATION);
            if (excLvl >= 5 && ThreadLocalRandom.current().nextDouble() < Math.min(0.06, excLvl * 0.0006)) {
                Material treasure = ThreadLocalRandom.current().nextBoolean() ? Material.IRON_NUGGET : Material.GOLD_NUGGET;
                block.getWorld().dropItemNaturally(block.getLocation().add(0.5, 0.5, 0.5), new ItemStack(treasure, 1));
            }
        }
    }

    /*
     * Awards Fishing RPG XP when catching fish (synergizes with Custom Fishing).
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFish(@NotNull PlayerFishEvent event) {
        if (event.getState() == PlayerFishEvent.State.CAUGHT_FISH) {
            skillManager.addSkillXp(event.getPlayer(), RpgSkillType.FISHING, 18.0);
        }
    }

    /*
     * Applies Wisdom stat bonus to vanilla experience orb gains.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onExpChange(@NotNull PlayerExpChangeEvent event) {
        if (event.getAmount() <= 0 || !skillManager.isEnabled()) {
            return;
        }
        double bonusPct = skillManager.getWisdomXpBonusPercent(event.getPlayer());
        if (bonusPct > 0.0) {
            int extra = (int) Math.round(event.getAmount() * (bonusPct / 100.0));
            event.setAmount(event.getAmount() + extra);
        }
    }

    /*
     * Applies Strength additive damage, First Strike passive, Toughness diminishing-returns DR,
     * Defense XP, and updates leveled mob HP nametags.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityDamageByEntity(@NotNull EntityDamageByEntityEvent event) {
        if (!skillManager.isEnabled()) {
            return;
        }
        Player attacker = null;
        if (event.getDamager() instanceof Player p) {
            attacker = p;
        } else if (event.getDamager() instanceof Projectile proj && proj.getShooter() instanceof Player p) {
            attacker = p;
        }

        if (attacker != null && !skillManager.isBypassed(attacker)) {
            PlayerRpgProfile atkProfile = skillManager.getProfile(attacker.getUniqueId());
            atkProfile.markCombat();
            boolean isPvp = event.getEntity() instanceof Player;
            double strBonusPct = skillManager.getStrengthDamageBonusPercent(attacker, isPvp);

            double passivePct = 0.0;
            if (!isPvp && event.getEntity() instanceof LivingEntity mobVictim) {
                var maxAttr = mobVictim.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
                if (maxAttr != null && mobVictim.getHealth() >= maxAttr.getValue() - 0.5) {
                    int fightLvl = atkProfile.getLevel(RpgSkillType.FIGHTING);
                    if (fightLvl >= 3) {
                        passivePct = Math.min(20.0, 5.0 + (fightLvl * 0.15));
                    }
                }
            }
            double totalBonusPct = strBonusPct + passivePct;
            if (totalBonusPct > 0.0) {
                event.setDamage(event.getDamage() * (1.0 + (totalBonusPct / 100.0)));
            }
        }

        if (event.getEntity() instanceof Player defender && !skillManager.isBypassed(defender)) {
            PlayerRpgProfile defProfile = skillManager.getProfile(defender.getUniqueId());
            defProfile.markCombat();
            double drPct = skillManager.getToughnessReductionPercent(defender);
            if (drPct > 0.0) {
                event.setDamage(event.getDamage() * (1.0 - (drPct / 100.0)));
            }
            double xpGain = Math.min(18.0, Math.max(1.0, event.getFinalDamage() * 0.45));
            skillManager.addSkillXp(defender, RpgSkillType.DEFENSE, xpGain);
        }

        if (event.getEntity() instanceof LivingEntity living && mobManager.getMobLevel(living) > 0) {
            living.getScheduler().runDelayed(plugin, task -> {
                if (living.isValid() && !living.isDead()) {
                    mobManager.updateMobNametag(living, living.getHealth());
                }
            }, null, 1L);
        }
    }

    /*
     * Applies Light Fall passive for Defense skill and updates leveled mob nametags on environmental damage.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityDamage(@NotNull EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player
                && event.getCause() == EntityDamageEvent.DamageCause.FALL
                && !skillManager.isBypassed(player)) {
            int defLvl = skillManager.getProfile(player.getUniqueId()).getLevel(RpgSkillType.DEFENSE);
            if (defLvl >= 2) {
                double reducePct = Math.min(40.0, defLvl * 0.45);
                event.setDamage(event.getDamage() * (1.0 - (reducePct / 100.0)));
            }
        } else if (event.getEntity() instanceof LivingEntity living && mobManager.getMobLevel(living) > 0) {
            living.getScheduler().runDelayed(plugin, task -> {
                if (living.isValid() && !living.isDead()) {
                    mobManager.updateMobNametag(living, living.getHealth());
                }
            }, null, 1L);
        }
    }

    /*
     * Awards Fighting or Archery XP on hostile mob kills scaled by Leveled Mob level and spawner dampening.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onEntityDeath(@NotNull EntityDeathEvent event) {
        LivingEntity victim = event.getEntity();
        Player killer = victim.getKiller();
        if (killer == null || !(victim instanceof Enemy) || skillManager.isBypassed(killer)) {
            return;
        }
        double baseXp = 14.0;
        double mobMult = mobManager.getXpMultiplierForMob(victim);
        boolean fromSpawner = victim.getPersistentDataContainer().has(keySpawnerMob, PersistentDataType.BYTE);
        double totalXp = baseXp * mobMult * (fromSpawner ? skillManager.getSpawnerMobXpMultiplier() : 1.0);

        ItemStack main = killer.getInventory().getItemInMainHand();
        boolean ranged = main.getType() == Material.BOW || main.getType() == Material.CROSSBOW;
        skillManager.addSkillXp(killer, ranged ? RpgSkillType.ARCHERY : RpgSkillType.FIGHTING, totalXp);
    }

    /*
     * Triggers active Mana Abilities when sneaking + right-clicking with Pickaxe, Axe, Hoe, or Sword.
     */
    @EventHandler(priority = EventPriority.NORMAL)
    public void onInteract(@NotNull PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Player player = event.getPlayer();
        if (!player.isSneaking() || skillManager.isBypassed(player)) {
            return;
        }
        ItemStack hand = player.getInventory().getItemInMainHand();
        Material mat = hand.getType();
        if (mat.isAir()) {
            return;
        }
        if (EnchantTargetCategory.isPickaxe(mat)) {
            skillManager.tryActivateSpeedMine(player);
        } else if (EnchantTargetCategory.isAxe(mat) && action == Action.RIGHT_CLICK_BLOCK && event.getClickedBlock() != null) {
            if (Tag.LOGS.isTagged(event.getClickedBlock().getType())) {
                skillManager.tryActivateTreecapitator(player, event.getClickedBlock());
            }
        } else if (EnchantTargetCategory.isHoe(mat)) {
            skillManager.tryActivateReplenish(player);
        } else if (EnchantTargetCategory.isSword(mat)) {
            skillManager.tryActivateAbsorption(player);
        }
    }

    private void tryLuckDoubleDrop(@NotNull Player player, @NotNull Block block) {
        double luckPct = skillManager.getLuckDoubleDropPercent(player);
        if (luckPct <= 0.0 || ThreadLocalRandom.current().nextDouble() * 100.0 >= luckPct) {
            return;
        }
        ItemStack tool = player.getInventory().getItemInMainHand();
        for (ItemStack drop : block.getDrops(tool, player)) {
            if (drop != null && !drop.getType().isAir()) {
                block.getWorld().dropItemNaturally(block.getLocation().add(0.5, 0.5, 0.5), drop.clone());
            }
        }
    }

    private static boolean isCrop(@NotNull Material mat) {
        return mat == Material.WHEAT || mat == Material.CARROTS || mat == Material.POTATOES
                || mat == Material.BEETROOTS || mat == Material.NETHER_WART || mat == Material.COCOA;
    }

    private static double getMiningXp(@NotNull Material mat) {
        return switch (mat) {
            case STONE, COBBLESTONE, DEEPSLATE, NETHERRACK, END_STONE, GRANITE, DIORITE, ANDESITE, TUFF -> 1.5;
            case COAL_ORE, DEEPSLATE_COAL_ORE, COPPER_ORE, DEEPSLATE_COPPER_ORE, NETHER_QUARTZ_ORE -> 5.0;
            case IRON_ORE, DEEPSLATE_IRON_ORE, REDSTONE_ORE, DEEPSLATE_REDSTONE_ORE, LAPIS_ORE, DEEPSLATE_LAPIS_ORE -> 8.0;
            case GOLD_ORE, DEEPSLATE_GOLD_ORE, NETHER_GOLD_ORE -> 11.0;
            case DIAMOND_ORE, DEEPSLATE_DIAMOND_ORE, EMERALD_ORE, DEEPSLATE_EMERALD_ORE -> 22.0;
            case ANCIENT_DEBRIS -> 40.0;
            default -> 0.0;
        };
    }

    private static double getExcavationXp(@NotNull Material mat) {
        return switch (mat) {
            case DIRT, GRASS_BLOCK, COARSE_DIRT, ROOTED_DIRT, SAND, RED_SAND, GRAVEL, SOUL_SAND, SOUL_SOIL, MUD -> 2.0;
            case CLAY, MYCELIUM, PODZOL -> 5.0;
            default -> 0.0;
        };
    }
}
