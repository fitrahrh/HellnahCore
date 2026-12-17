package com.harukiyu.hellnahcore.level;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerAdvancementDoneEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.Set;

/*
 * Tracks all gameplay Player Level EXP triggers: mob/elite/boss kills, PvP kills,
 * mature crop harvesting, natural ore mining, first-time biome exploration, and advancements.
 */
public final class LevelListener implements Listener {

    private static final Set<Material> NATURAL_ORES = Set.of(
            Material.COAL_ORE, Material.DEEPSLATE_COAL_ORE,
            Material.IRON_ORE, Material.DEEPSLATE_IRON_ORE,
            Material.COPPER_ORE, Material.DEEPSLATE_COPPER_ORE,
            Material.GOLD_ORE, Material.DEEPSLATE_GOLD_ORE,
            Material.REDSTONE_ORE, Material.DEEPSLATE_REDSTONE_ORE,
            Material.LAPIS_ORE, Material.DEEPSLATE_LAPIS_ORE,
            Material.DIAMOND_ORE, Material.DEEPSLATE_DIAMOND_ORE,
            Material.EMERALD_ORE, Material.DEEPSLATE_EMERALD_ORE,
            Material.NETHER_QUARTZ_ORE, Material.NETHER_GOLD_ORE,
            Material.ANCIENT_DEBRIS
    );

    private static final Set<Material> FARM_CROPS = Set.of(
            Material.WHEAT, Material.CARROTS, Material.POTATOES,
            Material.BEETROOTS, Material.NETHER_WART, Material.COCOA
    );

    private final LevelManager levelManager;

    /*
     * Creates the Player Level gameplay listener.
     */
    public LevelListener(@NotNull LevelManager levelManager) {
        this.levelManager = levelManager;
    }

    /*
     * Awards mob kill or PvP kill EXP on entity death.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityDeath(@NotNull EntityDeathEvent event) {
        LivingEntity entity = event.getEntity();
        Player killer = entity.getKiller();
        if (killer == null) {
            return;
        }
        if (entity instanceof Player victim) {
            levelManager.handlePvpKill(killer, victim);
        } else {
            levelManager.handleMobKill(killer, entity.getType());
        }
    }

    /*
     * Records placed ore blocks to guard against place-and-break EXP farming.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockPlace(@NotNull BlockPlaceEvent event) {
        Block block = event.getBlockPlaced();
        if (NATURAL_ORES.contains(block.getType())) {
            levelManager.markPlacedBlock(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        }
    }

    /*
     * Awards EXP for mature crop harvesting and natural ore mining.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(@NotNull BlockBreakEvent event) {
        Block block = event.getBlock();
        Player player = event.getPlayer();
        Material mat = block.getType();

        if (FARM_CROPS.contains(mat) && block.getBlockData() instanceof Ageable ageable) {
            if (ageable.getAge() >= ageable.getMaximumAge()) {
                levelManager.handleFarmingOrMining(player, false);
            }
            return;
        }

        if (NATURAL_ORES.contains(mat)) {
            if (levelManager.consumePlacedBlock(block.getWorld().getName(), block.getX(), block.getY(), block.getZ())) {
                return;
            }
            if (levelManager.isIgnoreSilkTouch()) {
                ItemStack tool = player.getInventory().getItemInMainHand();
                if (tool.containsEnchantment(Enchantment.SILK_TOUCH)) {
                    return;
                }
            }
            levelManager.handleFarmingOrMining(player, true);
        }
    }

    /*
     * Awards exploration EXP when a player steps into a newly discovered biome.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerMove(@NotNull PlayerMoveEvent event) {
        if (!event.hasChangedBlock()) {
            return;
        }
        Player player = event.getPlayer();
        if (player.getLocation().getBlockX() % 4 != 0 || player.getLocation().getBlockZ() % 4 != 0) {
            return;
        }
        String biomeKey = event.getTo().getBlock().getBiome().getKey().getKey();
        levelManager.handleBiomeVisit(player, biomeKey);
    }

    /*
     * Awards exploration EXP when a player completes a non-recipe Minecraft advancement.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onAdvancement(@NotNull PlayerAdvancementDoneEvent event) {
        String key = event.getAdvancement().getKey().getKey();
        if (key.startsWith("recipes/")) {
            return;
        }
        levelManager.handleAdvancement(event.getPlayer());
    }
}
