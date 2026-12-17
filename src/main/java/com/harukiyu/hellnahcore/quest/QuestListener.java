package com.harukiyu.hellnahcore.quest;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityBreedEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.FurnaceExtractEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerShearEntityEvent;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/*
 * Listens to all Survival gameplay actions to update the player's single focused active Daily Quest.
 */
public final class QuestListener implements Listener {

    private final QuestManager questManager;
    private final Map<UUID, Integer> walkAccumulators = new ConcurrentHashMap<>();

    /*
     * Creates the Daily Quest gameplay listener.
     */
    public QuestListener(@NotNull QuestManager questManager) {
        this.questManager = questManager;
    }

    /*
     * Restores the player's active Quest BossBar shortly after joining.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(@NotNull PlayerJoinEvent event) {
        questManager.getDailyQuests(event.getPlayer());
    }

    /*
     * Cleans up walk accumulator and active BossBar on disconnect.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(@NotNull PlayerQuitEvent event) {
        walkAccumulators.remove(event.getPlayer().getUniqueId());
        questManager.handleQuit(event.getPlayer());
    }

    /*
     * Tracks PLANT_BLOCK quests and marks player-placed blocks for anti-exploit checks.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockPlace(@NotNull BlockPlaceEvent event) {
        Block block = event.getBlockPlaced();
        questManager.markPlacedBlock(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        questManager.recordProgress(event.getPlayer(), QuestObjectiveType.PLANT_BLOCK, block.getType().name(), 1);
    }

    /*
     * Tracks BREAK_BLOCK and HARVEST_BLOCK quests with anti-place-break and Silk Touch protection.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(@NotNull BlockBreakEvent event) {
        Block block = event.getBlock();
        Player player = event.getPlayer();
        Material mat = block.getType();
        if (block.getBlockData() instanceof Ageable ageable) {
            if (ageable.getAge() < ageable.getMaximumAge()) {
                return;
            }
            questManager.recordProgress(player, QuestObjectiveType.HARVEST_BLOCK, mat.name(), 1);
            questManager.recordProgress(player, QuestObjectiveType.BREAK_BLOCK, mat.name(), 1);
            return;
        }
        if (questManager.consumePlacedBlock(block.getWorld().getName(), block.getX(), block.getY(), block.getZ())) {
            return;
        }
        ItemStack tool = player.getInventory().getItemInMainHand();
        if (tool.containsEnchantment(Enchantment.SILK_TOUCH)) {
            return;
        }
        questManager.recordProgress(player, QuestObjectiveType.BREAK_BLOCK, mat.name(), 1);
    }

    /*
     * Tracks KILL_MOB quests when a player kills a living mob.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityDeath(@NotNull EntityDeathEvent event) {
        LivingEntity entity = event.getEntity();
        Player killer = entity.getKiller();
        if (killer == null || entity instanceof Player) {
            return;
        }
        questManager.recordProgress(killer, QuestObjectiveType.KILL_MOB, entity.getType().name(), 1);
    }

    /*
     * Tracks CRAFT_ITEM quests when a player crafts an item.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCraft(@NotNull CraftItemEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        ItemStack result = event.getRecipe().getResult();
        if (result.getType().isAir()) {
            return;
        }
        int amount = Math.max(1, result.getAmount());
        questManager.recordProgress(player, QuestObjectiveType.CRAFT_ITEM, result.getType().name(), amount);
    }

    /*
     * Tracks SMELT_ITEM quests when extracting smelted output from a furnace.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onSmelt(@NotNull FurnaceExtractEvent event) {
        questManager.recordProgress(event.getPlayer(), QuestObjectiveType.SMELT_ITEM,
                event.getItemType().name(), Math.max(1, event.getItemAmount()));
    }

    /*
     * Tracks FISH_ITEM quests when catching fish or treasure.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFish(@NotNull PlayerFishEvent event) {
        if (event.getState() != PlayerFishEvent.State.CAUGHT_FISH) {
            return;
        }
        Entity caught = event.getCaught();
        String key = (caught instanceof Item item) ? item.getItemStack().getType().name() : "COD";
        questManager.recordProgress(event.getPlayer(), QuestObjectiveType.FISH_ITEM, key, 1);
    }

    /*
     * Tracks BREED_ANIMAL quests when breeding animals.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreed(@NotNull EntityBreedEvent event) {
        if (event.getBreeder() instanceof Player player) {
            questManager.recordProgress(player, QuestObjectiveType.BREED_ANIMAL, event.getEntityType().name(), 1);
        }
    }

    /*
     * Tracks SHEAR_SHEEP quests when shearing sheep.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onShear(@NotNull PlayerShearEntityEvent event) {
        questManager.recordProgress(event.getPlayer(), QuestObjectiveType.SHEAR_SHEEP,
                event.getEntity().getType().name(), 1);
    }

    /*
     * Tracks MILK_COW quests when milking cows or mooshrooms.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBucketFill(@NotNull PlayerBucketFillEvent event) {
        ItemStack result = event.getItemStack();
        if (result != null && result.getType() == Material.MILK_BUCKET) {
            questManager.recordProgress(event.getPlayer(), QuestObjectiveType.MILK_COW, "MILK_BUCKET", 1);
        }
    }

    /*
     * Tracks WALK_DISTANCE quests in 10-block increments to avoid excessive BossBar churn.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(@NotNull PlayerMoveEvent event) {
        if (!event.hasChangedBlock()) {
            return;
        }
        Player player = event.getPlayer();
        if (player.isInsideVehicle() || player.isFlying()) {
            return;
        }
        int acc = walkAccumulators.merge(player.getUniqueId(), 1, Integer::sum);
        if (acc >= 10) {
            walkAccumulators.put(player.getUniqueId(), 0);
            questManager.recordProgress(player, QuestObjectiveType.WALK_DISTANCE, "WALK", 10);
        }
    }
}
