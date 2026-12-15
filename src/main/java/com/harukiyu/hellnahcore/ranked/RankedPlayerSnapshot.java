package com.harukiyu.hellnahcore.ranked;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/*
 * Safe survival state snapshot taken before entering a Ranked arena and restored
 * cleanly on elimination, leave, disconnect, or server shutdown.
 */
public final class RankedPlayerSnapshot {

    private final Location returnLocation;
    private final GameMode gameMode;
    private final ItemStack[] storageContents;
    private final ItemStack[] armorContents;
    private final ItemStack offHand;
    private final double health;
    private final int foodLevel;
    private final float saturation;
    private final int expLevel;
    private final float expProgress;
    private final List<PotionEffect> potionEffects;
    private final boolean restoreInventory;

    /*
     * Captures the player's current survival state before entering a Ranked match.
     */
    public RankedPlayerSnapshot(@NotNull Player player, boolean restoreInventory) {
        this.returnLocation = player.getLocation().clone();
        this.gameMode = player.getGameMode();
        this.storageContents = cloneArray(player.getInventory().getStorageContents());
        this.armorContents = cloneArray(player.getInventory().getArmorContents());
        ItemStack off = player.getInventory().getItemInOffHand();
        this.offHand = off.getType().isAir() ? null : off.clone();
        this.health = player.getHealth();
        this.foodLevel = player.getFoodLevel();
        this.saturation = player.getSaturation();
        this.expLevel = player.getLevel();
        this.expProgress = player.getExp();
        this.potionEffects = new ArrayList<>(player.getActivePotionEffects());
        this.restoreInventory = restoreInventory;
    }

    /*
     * Restores the player's survival location, vitals, effects, and inventory safely.
     */
    public void restore(@NotNull Player player) {
        player.setFireTicks(0);
        for (PotionEffect active : new ArrayList<>(player.getActivePotionEffects())) {
            player.removePotionEffect(active.getType());
        }
        if (restoreInventory) {
            player.getInventory().clear();
            player.getInventory().setStorageContents(cloneArray(storageContents));
            player.getInventory().setArmorContents(cloneArray(armorContents));
            player.getInventory().setItemInOffHand(offHand != null ? offHand.clone() : null);
        }
        player.setGameMode(gameMode);
        AttributeInstance maxHpAttr = player.getAttribute(Attribute.MAX_HEALTH);
        double maxHp = maxHpAttr != null ? maxHpAttr.getValue() : 20.0;
        player.setHealth(Math.max(1.0, Math.min(maxHp, health)));
        player.setFoodLevel(foodLevel);
        player.setSaturation(saturation);
        player.setLevel(expLevel);
        player.setExp(expProgress);
        for (PotionEffect eff : potionEffects) {
            player.addPotionEffect(eff);
        }
        player.setWorldBorder(null);
        if (returnLocation.getWorld() != null) {
            player.teleportAsync(returnLocation);
        }
    }

    /*
     * Returns the saved return location.
     */
    public @NotNull Location getReturnLocation() {
        return returnLocation;
    }

    /*
     * Deep-clones an ItemStack array so mutations during combat never leak into the snapshot.
     */
    private static ItemStack[] cloneArray(ItemStack[] source) {
        if (source == null) {
            return new ItemStack[0];
        }
        ItemStack[] copy = new ItemStack[source.length];
        for (int i = 0; i < source.length; i++) {
            copy[i] = source[i] != null ? source[i].clone() : null;
        }
        return copy;
    }
}
