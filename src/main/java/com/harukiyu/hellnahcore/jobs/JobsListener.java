package com.harukiyu.hellnahcore.jobs;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.fishing.FishData;
import com.harukiyu.hellnahcore.fishing.FishRarity;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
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
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.FurnaceExtractEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;

/*
 * Event listener routing gameplay actions (mining, farming, building, combat, fishing,
 * crafting, smelting) to JobsManager with anti-exploit guards and Custom Fishing / Leveled Mobs synergies.
 */
public final class JobsListener implements Listener {

    private final HellnahCore plugin;
    private final JobsManager manager;
    private final NamespacedKey keySpawnerMob;

    /*
     * Constructs the Jobs event listener.
     */
    public JobsListener(@NotNull HellnahCore plugin, @NotNull JobsManager manager) {
        this.plugin = plugin;
        this.manager = manager;
        this.keySpawnerMob = new NamespacedKey(plugin, "jobs_spawner_mob");
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(@NotNull PlayerJoinEvent event) {
        manager.loadPlayer(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(@NotNull PlayerQuitEvent event) {
        manager.saveAndCleanupPlayer(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCreatureSpawn(@NotNull CreatureSpawnEvent event) {
        CreatureSpawnEvent.SpawnReason reason = event.getSpawnReason();
        if (reason == CreatureSpawnEvent.SpawnReason.SPAWNER
                || reason == CreatureSpawnEvent.SpawnReason.TRIAL_SPAWNER) {
            event.getEntity().getPersistentDataContainer().set(keySpawnerMob, PersistentDataType.BYTE, (byte) 1);
        }
    }

    /*
     * Tracks placed blocks to prevent break-place loops and triggers block-place jobs (e.g. Builder).
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockPlace(@NotNull BlockPlaceEvent event) {
        if (!manager.isEnabled()) {
            return;
        }
        Player player = event.getPlayer();
        if (manager.isIgnoreCreative() && player.getGameMode() == GameMode.CREATIVE) {
            return;
        }
        Block placed = event.getBlockPlaced();
        manager.markPlacedBlock(placed);
        manager.processAction(player, "block-place", placed.getType().name(), 1, 1.0);
    }

    /*
     * Awards farming (mature crops only) and block-break jobs while ignoring placed blocks and Silk Touch ores.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(@NotNull BlockBreakEvent event) {
        if (!manager.isEnabled()) {
            return;
        }
        Player player = event.getPlayer();
        if (manager.isIgnoreCreative() && player.getGameMode() == GameMode.CREATIVE) {
            return;
        }
        Block block = event.getBlock();
        Material type = block.getType();
        boolean wasPlaced = manager.consumePlacedBlock(block);

        if (isCrop(type)) {
            if (block.getBlockData() instanceof Ageable ageable && ageable.getAge() >= ageable.getMaximumAge()) {
                manager.processAction(player, "farming", type.name(), 1, 1.0);
                manager.processAction(player, "block-break", type.name(), 1, 1.0);
            }
            return;
        }

        if (wasPlaced) {
            return;
        }

        if (manager.isIgnoreSilkTouchOres() && isOre(type)) {
            ItemStack hand = player.getInventory().getItemInMainHand();
            if (hand.containsEnchantment(Enchantment.SILK_TOUCH)) {
                return;
            }
        }

        manager.processAction(player, "block-break", type.name(), 1, 1.0);
    }

    /*
     * Awards combat/hunting jobs with spawner dampening and Leveled Mobs synergy multiplier.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onEntityDeath(@NotNull EntityDeathEvent event) {
        if (!manager.isEnabled()) {
            return;
        }
        LivingEntity victim = event.getEntity();
        Player killer = victim.getKiller();
        if (killer == null) {
            return;
        }
        if (manager.isIgnoreCreative() && killer.getGameMode() == GameMode.CREATIVE) {
            return;
        }
        double mult = 1.0;
        if (victim.getPersistentDataContainer().has(keySpawnerMob, PersistentDataType.BYTE)) {
            mult *= manager.getSpawnerMobMultiplier();
        }
        int mobLvl = plugin.getRpgMobManager().getMobLevel(victim);
        if (mobLvl > 1) {
            mult *= (1.0 + ((mobLvl - 1) * (manager.getLeveledMobBonusPerLevelPct() / 100.0)));
        }
        manager.processAction(killer, "mob-kill", victim.getType().name(), 1, mult);
    }

    /*
     * Awards fishing jobs with Custom Fish rarity bonus multiplier.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFish(@NotNull PlayerFishEvent event) {
        if (!manager.isEnabled() || event.getState() != PlayerFishEvent.State.CAUGHT_FISH) {
            return;
        }
        Player player = event.getPlayer();
        if (manager.isIgnoreCreative() && player.getGameMode() == GameMode.CREATIVE) {
            return;
        }
        Entity caught = event.getCaught();
        if (!(caught instanceof Item itemEntity)) {
            return;
        }
        ItemStack stack = itemEntity.getItemStack();
        double bonus = 1.0;
        String key = stack.getType().name();
        if (manager.isCustomFishRarityBonus() && FishData.isCustomFish(stack)) {
            FishData.CaughtFish fish = FishData.readFish(stack);
            if (fish != null) {
                FishRarity rarity = fish.rarity();
                bonus = switch (rarity) {
                    case JUNK -> 0.85;
                    case COMMON -> 1.0;
                    case UNCOMMON -> 1.25;
                    case RARE -> 1.60;
                    case EPIC -> 2.00;
                    case LEGENDARY -> 2.75;
                };
                if (!isVanillaFishMaterial(stack.getType())) {
                    key = Material.COD.name();
                }
            }
        }
        manager.processAction(player, "fishing", key, 1, bonus);
    }

    /*
     * Awards crafting jobs using the real crafted count (safely capped for shift-click bulk crafts).
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCraft(@NotNull CraftItemEvent event) {
        if (!manager.isEnabled() || !(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (manager.isIgnoreCreative() && player.getGameMode() == GameMode.CREATIVE) {
            return;
        }
        ItemStack result = event.getCurrentItem();
        if (result == null || result.getType().isAir()) {
            return;
        }
        int crafted = result.getAmount();
        if (event.isShiftClick()) {
            int maxTimes = computeShiftCraftTimes(event.getInventory());
            crafted = Math.min(64, Math.max(1, maxTimes) * result.getAmount());
        }
        manager.processAction(player, "crafting", result.getType().name(), Math.max(1, crafted), 1.0);
    }

    /*
     * Awards smelting jobs when extracting smelted output from furnaces/blast furnaces/smokers.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSmelt(@NotNull FurnaceExtractEvent event) {
        if (!manager.isEnabled()) {
            return;
        }
        Player player = event.getPlayer();
        if (manager.isIgnoreCreative() && player.getGameMode() == GameMode.CREATIVE) {
            return;
        }
        int amt = Math.max(1, event.getItemAmount());
        manager.processAction(player, "smelting", event.getItemType().name(), amt, 1.0);
    }

    private static int computeShiftCraftTimes(@NotNull CraftingInventory inv) {
        int minStack = Integer.MAX_VALUE;
        for (ItemStack item : inv.getMatrix()) {
            if (item != null && !item.getType().isAir()) {
                minStack = Math.min(minStack, item.getAmount());
            }
        }
        return minStack == Integer.MAX_VALUE ? 1 : Math.min(64, minStack);
    }

    private static boolean isCrop(@NotNull Material mat) {
        return mat == Material.WHEAT || mat == Material.CARROTS || mat == Material.POTATOES
                || mat == Material.BEETROOTS || mat == Material.NETHER_WART
                || mat == Material.COCOA || mat == Material.SWEET_BERRY_BUSH;
    }

    private static boolean isOre(@NotNull Material mat) {
        String name = mat.name();
        return name.endsWith("_ORE") || mat == Material.ANCIENT_DEBRIS;
    }

    private static boolean isVanillaFishMaterial(@NotNull Material mat) {
        return mat == Material.COD || mat == Material.SALMON
                || mat == Material.TROPICAL_FISH || mat == Material.PUFFERFISH;
    }
}
