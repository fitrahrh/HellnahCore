package com.harukiyu.hellnahcore.enchant;

import com.harukiyu.hellnahcore.HellnahCore;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.inventory.PrepareGrindstoneEvent;
import org.bukkit.event.inventory.PrepareSmithingEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/*
 * Runtime listener handling Custom Enchantment Book Drag-and-Drop socketing,
 * Smithing/Grindstone/Anvil safeguards, and all 19 Survival-balanced Custom Enchantments.
 */
public final class EnchantExecutionListener implements Listener {

    private static final NamespacedKey KEY_OVERLOAD_HP = new NamespacedKey("hellnahcore", "overload_hp");
    private static final NamespacedKey KEY_PROJ_ENCHANTS = new NamespacedKey("hellnahcore", "proj_enchants");

    private static final Map<Material, Material> SMELT_TABLE = Map.ofEntries(
            Map.entry(Material.RAW_IRON, Material.IRON_INGOT),
            Map.entry(Material.RAW_GOLD, Material.GOLD_INGOT),
            Map.entry(Material.RAW_COPPER, Material.COPPER_INGOT),
            Map.entry(Material.IRON_ORE, Material.IRON_INGOT),
            Map.entry(Material.DEEPSLATE_IRON_ORE, Material.IRON_INGOT),
            Map.entry(Material.GOLD_ORE, Material.GOLD_INGOT),
            Map.entry(Material.DEEPSLATE_GOLD_ORE, Material.GOLD_INGOT),
            Map.entry(Material.COPPER_ORE, Material.COPPER_INGOT),
            Map.entry(Material.DEEPSLATE_COPPER_ORE, Material.COPPER_INGOT),
            Map.entry(Material.ANCIENT_DEBRIS, Material.NETHERITE_SCRAP),
            Map.entry(Material.COBBLESTONE, Material.STONE),
            Map.entry(Material.SAND, Material.GLASS),
            Map.entry(Material.RED_SAND, Material.GLASS)
    );

    private static final Set<Material> TRENCH_UNBREAKABLE = Set.of(
            Material.BEDROCK, Material.BARRIER, Material.OBSIDIAN, Material.CRYING_OBSIDIAN,
            Material.SPAWNER, Material.REINFORCED_DEEPSLATE, Material.END_PORTAL_FRAME, Material.COMMAND_BLOCK,
            Material.CRAFTING_TABLE, Material.ENCHANTING_TABLE, Material.ENDER_CHEST, Material.GRINDSTONE,
            Material.LOOM, Material.CARTOGRAPHY_TABLE, Material.SMITHING_TABLE, Material.STONECUTTER,
            Material.BELL, Material.LECTERN, Material.JUKEBOX, Material.NOTE_BLOCK,
            Material.RESPAWN_ANCHOR, Material.LODESTONE, Material.BEACON, Material.CONDUIT, Material.TNT
    );

    private final HellnahCore plugin;
    private final CustomEnchantManager manager;
    private final Set<UUID> areaBreakGuard = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Long> enlightenedCooldown = new ConcurrentHashMap<>();

    /*
     * Initializes EnchantExecutionListener and starts the 2-second passive armor aura/stat loop.
     */
    public EnchantExecutionListener(@NotNull HellnahCore plugin, @NotNull CustomEnchantManager manager) {
        this.plugin = plugin;
        this.manager = manager;
        Bukkit.getGlobalRegionScheduler().runAtFixedRate(plugin, task -> tickPassiveArmor(), 40L, 40L);
    }

    /*
     * Prevents placing physical Protection Charms (Amethyst Shards) as blocks in the world.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlaceCharm(@NotNull BlockPlaceEvent event) {
        if (CustomEnchantData.isProtectionCharm(event.getItemInHand())) {
            event.setCancelled(true);
        }
    }

    /*
     * Handles Inventory Drag-and-Drop application of 100%-apply Custom Enchant Books onto upgraded equipment.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryClickBook(@NotNull InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player) || !manager.isEnabled()) {
            return;
        }
        ItemStack cursor = event.getCursor();
        ItemStack target = event.getCurrentItem();
        if (cursor.getType().isAir() || target == null || target.getType().isAir()) {
            return;
        }
        CustomEnchantData.EnchantBookPayload book = CustomEnchantData.getEnchantBook(cursor);
        if (book == null) {
            return;
        }
        if (!EnchantTargetCategory.isUpgradeableItem(target.getType())) {
            return;
        }

        event.setCancelled(true);
        CustomEnchantManager.ApplyBookResult res = manager.applyBookToItem(target, book);
        String bookName = book.type().getDisplayName() + " " + CustomEnchantData.toRoman(book.level());

        switch (res) {
            case SUCCESS, UPGRADED -> {
                if (cursor.getAmount() > 1) {
                    cursor.setAmount(cursor.getAmount() - 1);
                } else {
                    player.setItemOnCursor(null);
                }
                event.setCurrentItem(target);
                plugin.getWorthDisplayManager().refreshInventory(player);
                player.playSound(player.getLocation(), Sound.BLOCK_ENCHANTMENT_TABLE_USE, 0.9f, 1.3f);
                player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.7f, 1.4f);
                plugin.getMessageService().sendKey(player,
                        res == CustomEnchantManager.ApplyBookResult.UPGRADED ? "enchant.apply_upgraded" : "enchant.apply_success",
                        Placeholder.unparsed("enchant", bookName));
            }
            case UPGRADE_REQUIRED -> {
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                plugin.getMessageService().sendKey(player, "enchant.apply_upgrade_required");
            }
            case INCOMPATIBLE_TARGET -> {
                boolean id = plugin.getLanguageManager().getEffectiveLanguage(player).code().toLowerCase().startsWith("id");
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                plugin.getMessageService().sendKey(player, "enchant.apply_incompatible",
                        Placeholder.unparsed("target", book.type().getTargetCategory().getLabel(id)));
            }
            case NO_QUOTA_LEFT -> {
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                int quota = CustomEnchantData.getUnlockedQuota(target);
                plugin.getMessageService().sendKey(player, "enchant.apply_quota_full",
                        Placeholder.unparsed("quota", String.valueOf(quota)));
            }
            case ALREADY_MAX_LEVEL -> {
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                plugin.getMessageService().sendKey(player, "enchant.apply_max_level",
                        Placeholder.unparsed("enchant", book.type().getDisplayName()));
            }
        }
    }

    /*
     * Preserves HellnahCore upgrade levels and Custom Enchantments when upgrading Diamond gear to Netherite.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onPrepareSmithing(@NotNull PrepareSmithingEvent event) {
        ItemStack result = event.getResult();
        ItemStack base = event.getInventory().getInputEquipment();
        if (result == null || result.getType().isAir() || base == null || !CustomEnchantData.hasWeaponOrEnchantData(base)) {
            return;
        }
        ItemStack updated = result.clone();
        CustomEnchantData.copyWeaponData(base, updated);
        event.setResult(updated);
    }

    /*
     * Preserves HellnahCore upgrade levels and Custom Enchantments when stripping vanilla enchants at a Grindstone.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onPrepareGrindstone(@NotNull PrepareGrindstoneEvent event) {
        ItemStack result = event.getResult();
        if (result == null || result.getType().isAir()) {
            return;
        }
        ItemStack top = event.getInventory().getUpperItem();
        ItemStack bot = event.getInventory().getLowerItem();
        ItemStack source = CustomEnchantData.hasWeaponOrEnchantData(top) ? top
                : (CustomEnchantData.hasWeaponOrEnchantData(bot) ? bot : null);
        if (source != null) {
            ItemStack updated = result.clone();
            CustomEnchantData.copyWeaponData(source, updated);
            event.setResult(updated);
        }
    }

    /*
     * Prevents combining two upgraded/custom-enchanted items in a vanilla Anvil to guard against quota bypasses.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onPrepareAnvil(@NotNull PrepareAnvilEvent event) {
        ItemStack first = event.getInventory().getFirstItem();
        ItemStack second = event.getInventory().getSecondItem();
        if (CustomEnchantData.hasWeaponOrEnchantData(first) && CustomEnchantData.hasWeaponOrEnchantData(second)) {
            event.setResult(null);
            return;
        }
        if (CustomEnchantData.isSpecialEnchantItem(first) || CustomEnchantData.isSpecialEnchantItem(second)) {
            event.setResult(null);
        }
    }

    /*
     * Attaches shooter bow/crossbow ranged Custom Enchantment metadata onto fired arrows.
     */
    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onBowShoot(@NotNull EntityShootBowEvent event) {
        if (!manager.isEnabled() || !(event.getProjectile() instanceof Projectile proj)) {
            return;
        }
        tagProjectile(proj, event.getBow());
    }

    /*
     * Attaches thrown Trident Custom Enchantment metadata onto launched Trident projectiles.
     */
    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onProjectileLaunch(@NotNull ProjectileLaunchEvent event) {
        if (!manager.isEnabled()) {
            return;
        }
        Projectile proj = event.getEntity();
        if (proj.getType() == EntityType.TRIDENT && proj.getShooter() instanceof Player p) {
            ItemStack hand = p.getInventory().getItemInMainHand();
            if (hand.getType() != Material.TRIDENT) {
                hand = p.getInventory().getItemInOffHand();
            }
            tagProjectile(proj, hand);
        }
    }

    /*
     * Executes offensive melee/ranged Custom Enchants and defensive armor Custom Enchants in combat.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityDamageByEntity(@NotNull EntityDamageByEntityEvent event) {
        if (!manager.isEnabled() || !(event.getEntity() instanceof LivingEntity victim)) {
            return;
        }

        if (event.getDamager() instanceof Player attacker && !attacker.equals(victim)) {
            handleMeleeEnchants(event, attacker, victim);
        } else if (event.getDamager() instanceof Projectile proj) {
            handleProjectileEnchants(event, proj, victim);
        }

        if (victim instanceof Player defender) {
            handleArmorDefenseEnchants(event, defender);
        }
    }

    /*
     * Applies Jelly Legs fall damage reduction for Boots.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFallDamage(@NotNull EntityDamageEvent event) {
        if (!manager.isEnabled() || event.getCause() != EntityDamageEvent.DamageCause.FALL) {
            return;
        }
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        ItemStack boots = player.getInventory().getBoots();
        int lvl = CustomEnchantData.getEnchants(boots).getOrDefault(CustomEnchantType.JELLY_LEGS, 0);
        if (lvl <= 0) {
            return;
        }
        double mult = switch (lvl) {
            case 1 -> 0.60;
            case 2 -> 0.30;
            default -> 0.0;
        };
        if (mult <= 0.0) {
            event.setCancelled(true);
        } else {
            event.setDamage(event.getDamage() * mult);
        }
    }

    /*
     * Executes Decapitation chance to drop victim player or mob heads upon kill.
     */
    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onEntityDeath(@NotNull EntityDeathEvent event) {
        if (!manager.isEnabled()) {
            return;
        }
        LivingEntity victim = event.getEntity();
        Player killer = victim.getKiller();
        if (killer == null) {
            return;
        }
        ItemStack hand = killer.getInventory().getItemInMainHand();
        int lvl = CustomEnchantData.getEnchants(hand).getOrDefault(CustomEnchantType.DECAPITATION, 0);
        if (lvl <= 0) {
            return;
        }
        boolean pvp = victim instanceof Player;
        int chance = pvp ? (lvl * 15) : (lvl * 4);
        if (ThreadLocalRandom.current().nextInt(100) >= chance) {
            return;
        }
        ItemStack head = buildHeadDrop(victim);
        if (head != null) {
            event.getDrops().add(head);
        }
    }

    /*
     * Executes Experience EXP multiplier, Trench 3x3 mining, and Harvest 3x3 crop replanting.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(@NotNull BlockBreakEvent event) {
        if (!manager.isEnabled()) {
            return;
        }
        Player player = event.getPlayer();
        ItemStack tool = player.getInventory().getItemInMainHand();
        Map<CustomEnchantType, Integer> enchants = CustomEnchantData.getEnchants(tool);
        if (enchants.isEmpty()) {
            return;
        }

        int expLvl = enchants.getOrDefault(CustomEnchantType.EXPERIENCE, 0);
        if (expLvl > 0 && event.getExpToDrop() > 0) {
            int bonus = (int) Math.round(event.getExpToDrop() * (0.50 * expLvl));
            event.setExpToDrop(event.getExpToDrop() + bonus);
        }

        if (!areaBreakGuard.add(player.getUniqueId())) {
            return;
        }
        try {
            Block center = event.getBlock();
            int trenchLvl = enchants.getOrDefault(CustomEnchantType.TRENCH, 0);
            if (trenchLvl > 0 && !player.isSneaking() && isTrenchTarget(center.getType())) {
                executeTrench(player, center, tool, trenchLvl);
            }
            int harvestLvl = enchants.getOrDefault(CustomEnchantType.HARVEST, 0);
            if (harvestLvl > 0 && center.getBlockData() instanceof Ageable age && age.getAge() >= age.getMaximumAge()) {
                executeHarvest(player, center, harvestLvl);
            }
        } finally {
            areaBreakGuard.remove(player.getUniqueId());
        }
    }

    /*
     * Executes Auto-Smelt ore conversion and Telepathy direct-to-inventory drops.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockDropItems(@NotNull BlockDropItemEvent event) {
        if (!manager.isEnabled()) {
            return;
        }
        Player player = event.getPlayer();
        ItemStack hand = player.getInventory().getItemInMainHand();
        Map<CustomEnchantType, Integer> enchants = CustomEnchantData.getEnchants(hand);
        if (enchants.isEmpty()) {
            return;
        }
        boolean autoSmelt = enchants.containsKey(CustomEnchantType.AUTO_SMELT);
        boolean telepathy = enchants.containsKey(CustomEnchantType.TELEPATHY);
        if (!autoSmelt && !telepathy) {
            return;
        }

        List<Item> drops = event.getItems();
        for (int i = drops.size() - 1; i >= 0; i--) {
            Item dropEntity = drops.get(i);
            ItemStack stack = dropEntity.getItemStack();
            if (autoSmelt) {
                Material smelted = SMELT_TABLE.get(stack.getType());
                if (smelted != null) {
                    stack = new ItemStack(smelted, stack.getAmount());
                    dropEntity.setItemStack(stack);
                }
            }
            if (telepathy) {
                Map<Integer, ItemStack> overflow = player.getInventory().addItem(stack);
                if (overflow.isEmpty()) {
                    dropEntity.remove();
                    drops.remove(i);
                } else {
                    ItemStack rem = overflow.values().iterator().next();
                    dropEntity.setItemStack(rem);
                }
            }
        }
    }

    /*
     * Syncs Overload Max HP modifier on login.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(@NotNull PlayerJoinEvent event) {
        syncOverloadModifier(event.getPlayer());
    }

    /*
     * Cleans Overload modifier and cooldown state on quit.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(@NotNull PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        enlightenedCooldown.remove(uuid);
        areaBreakGuard.remove(uuid);
        AttributeInstance attr = event.getPlayer().getAttribute(Attribute.MAX_HEALTH);
        if (attr != null) {
            attr.removeModifier(KEY_OVERLOAD_HP);
        }
    }

    /*
     * Executes Sword/Axe/Mace melee Custom Enchantments (Executioner, Thunderstrike, Lifesteal, Bleed).
     */
    private void handleMeleeEnchants(@NotNull EntityDamageByEntityEvent event,
                                     @NotNull Player attacker,
                                     @NotNull LivingEntity victim) {
        ItemStack hand = attacker.getInventory().getItemInMainHand();
        Map<CustomEnchantType, Integer> enchants = CustomEnchantData.getEnchants(hand);
        if (enchants.isEmpty()) {
            return;
        }

        int execLvl = enchants.getOrDefault(CustomEnchantType.EXECUTIONER, 0);
        if (execLvl > 0) {
            AttributeInstance maxHpAttr = victim.getAttribute(Attribute.MAX_HEALTH);
            double maxHp = maxHpAttr != null ? maxHpAttr.getValue() : 20.0;
            if (maxHp > 0.0 && (victim.getHealth() / maxHp) <= 0.30) {
                double mult = switch (execLvl) {
                    case 1 -> 1.12;
                    case 2 -> 1.20;
                    default -> 1.30;
                };
                event.setDamage(event.getDamage() * mult);
            }
        }

        int thunderLvl = enchants.getOrDefault(CustomEnchantType.THUNDERSTRIKE, 0);
        if (thunderLvl > 0 && ThreadLocalRandom.current().nextInt(100) < (5 + thunderLvl * 5)) {
            victim.getWorld().strikeLightningEffect(victim.getLocation());
            event.setDamage(event.getDamage() + 1.0 + thunderLvl);
        }

        int lifeLvl = enchants.getOrDefault(CustomEnchantType.LIFESTEAL, 0);
        if (lifeLvl > 0 && ThreadLocalRandom.current().nextInt(100) < (6 + lifeLvl * 6)) {
            double heal = 0.5 + (lifeLvl * 0.5);
            AttributeInstance maxHpAttr = attacker.getAttribute(Attribute.MAX_HEALTH);
            double maxHp = maxHpAttr != null ? maxHpAttr.getValue() : 20.0;
            attacker.setHealth(Math.min(maxHp, attacker.getHealth() + heal));
            attacker.getWorld().spawnParticle(Particle.HEART, attacker.getLocation().add(0, 1.5, 0), 3, 0.3, 0.2, 0.3);
        }

        int bleedLvl = enchants.getOrDefault(CustomEnchantType.BLEED, 0);
        if (bleedLvl > 0 && ThreadLocalRandom.current().nextInt(100) < (8 + bleedLvl * 7)) {
            double tickDmg = 0.5 * bleedLvl;
            for (int tick = 1; tick <= 3; tick++) {
                victim.getScheduler().runDelayed(plugin, t -> {
                    if (victim.isDead() || !victim.isValid()) {
                        return;
                    }
                    victim.damage(tickDmg);
                    victim.getWorld().spawnParticle(Particle.DAMAGE_INDICATOR, victim.getLocation().add(0, 1.0, 0), 4, 0.2, 0.2, 0.2);
                }, null, tick * 20L);
            }
        }
    }

    /*
     * Executes tagged ranged projectile Custom Enchantments (Impact, Frostbite, Venom).
     */
    private void handleProjectileEnchants(@NotNull EntityDamageByEntityEvent event,
                                          @NotNull Projectile proj,
                                          @NotNull LivingEntity victim) {
        String encoded = proj.getPersistentDataContainer().get(KEY_PROJ_ENCHANTS, PersistentDataType.STRING);
        if (encoded == null || encoded.isBlank()) {
            return;
        }
        Map<CustomEnchantType, Integer> map = parseSerializedEnchants(encoded);
        int impactLvl = map.getOrDefault(CustomEnchantType.IMPACT, 0);
        if (impactLvl > 0) {
            double mult = switch (impactLvl) {
                case 1 -> 1.10;
                case 2 -> 1.18;
                default -> 1.25;
            };
            event.setDamage(event.getDamage() * mult);
        }

        int frostLvl = map.getOrDefault(CustomEnchantType.FROSTBITE, 0);
        if (frostLvl > 0) {
            int ticks = (frostLvl + 1) * 20;
            victim.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, frostLvl >= 3 ? 1 : 0, false, true));
            victim.setFreezeTicks(Math.max(victim.getFreezeTicks(), ticks));
            victim.getWorld().spawnParticle(Particle.SNOWFLAKE, victim.getLocation().add(0, 1.0, 0), 10, 0.3, 0.4, 0.3);
        }

        int venomLvl = map.getOrDefault(CustomEnchantType.VENOM, 0);
        if (venomLvl > 0 && ThreadLocalRandom.current().nextInt(100) < (10 + venomLvl * 15)) {
            int ticks = (venomLvl + 2) * 20;
            victim.addPotionEffect(new PotionEffect(PotionEffectType.POISON, ticks, venomLvl >= 3 ? 1 : 0, false, true));
        }
    }

    /*
     * Executes defensive Armor Custom Enchantments (Molten, Enlightened) when struck.
     */
    private void handleArmorDefenseEnchants(@NotNull EntityDamageByEntityEvent event, @NotNull Player defender) {
        ItemStack[] armor = defender.getInventory().getArmorContents();
        if (armor == null) {
            return;
        }
        int moltenLvl = 0;
        int enlightenedLvl = 0;
        for (ItemStack piece : armor) {
            if (piece == null || piece.getType().isAir()) {
                continue;
            }
            Map<CustomEnchantType, Integer> map = CustomEnchantData.getEnchants(piece);
            moltenLvl = Math.max(moltenLvl, map.getOrDefault(CustomEnchantType.MOLTEN, 0));
            enlightenedLvl = Math.max(enlightenedLvl, map.getOrDefault(CustomEnchantType.ENLIGHTENED, 0));
        }

        if (moltenLvl > 0 && event.getDamager() instanceof LivingEntity attacker
                && !attacker.equals(defender)
                && ThreadLocalRandom.current().nextInt(100) < (10 + moltenLvl * 10)) {
            attacker.setFireTicks(Math.max(attacker.getFireTicks(), (moltenLvl + 1) * 20));
        }

        if (enlightenedLvl > 0) {
            long now = System.currentTimeMillis();
            long nextAllowed = enlightenedCooldown.getOrDefault(defender.getUniqueId(), 0L);
            AttributeInstance maxHpAttr = defender.getAttribute(Attribute.MAX_HEALTH);
            double maxHp = maxHpAttr != null ? maxHpAttr.getValue() : 20.0;
            if (now >= nextAllowed && maxHp > 0.0 && (defender.getHealth() / maxHp) <= 0.50
                    && ThreadLocalRandom.current().nextInt(100) < (10 + enlightenedLvl * 10)) {
                enlightenedCooldown.put(defender.getUniqueId(), now + 6000L);
                double heal = 1.0 + enlightenedLvl;
                defender.setHealth(Math.min(maxHp, defender.getHealth() + heal));
                defender.getWorld().spawnParticle(Particle.END_ROD, defender.getLocation().add(0, 1.0, 0), 8, 0.3, 0.4, 0.3, 0.02);
            }
        }
    }

    /*
     * Refreshes passive Boots buffs (Gears, Springs) and Overload Max HP modifiers every 2 seconds.
     */
    private void tickPassiveArmor() {
        if (!manager.isEnabled()) {
            return;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!player.isOnline()) {
                continue;
            }
            syncOverloadModifier(player);
            ItemStack boots = player.getInventory().getBoots();
            Map<CustomEnchantType, Integer> bootMap = CustomEnchantData.getEnchants(boots);
            int gearsLvl = bootMap.getOrDefault(CustomEnchantType.GEARS, 0);
            if (gearsLvl > 0) {
                player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 65, gearsLvl - 1, true, false, false));
            }
            int springsLvl = bootMap.getOrDefault(CustomEnchantType.SPRINGS, 0);
            if (springsLvl > 0) {
                player.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, 65, springsLvl - 1, true, false, false));
            }
        }
    }

    /*
     * Synchronizes total Overload bonus Max HP across worn armor pieces cleanly via AttributeModifier.
     */
    private void syncOverloadModifier(@NotNull Player player) {
        AttributeInstance attr = player.getAttribute(Attribute.MAX_HEALTH);
        if (attr == null) {
            return;
        }
        double bonusHp = 0.0;
        if (manager.isEnabled()) {
            ItemStack[] armor = player.getInventory().getArmorContents();
            if (armor != null) {
                for (ItemStack piece : armor) {
                    int lvl = CustomEnchantData.getEnchants(piece).getOrDefault(CustomEnchantType.OVERLOAD, 0);
                    if (lvl > 0) {
                        bonusHp += (lvl + 1);
                    }
                }
            }
        }
        AttributeModifier existing = attr.getModifier(KEY_OVERLOAD_HP);
        double currentBonus = existing != null ? existing.getAmount() : 0.0;
        if (Math.abs(currentBonus - bonusHp) < 0.01) {
            return;
        }
        attr.removeModifier(KEY_OVERLOAD_HP);
        if (bonusHp > 0.0) {
            attr.addTransientModifier(new AttributeModifier(
                    KEY_OVERLOAD_HP,
                    bonusHp,
                    AttributeModifier.Operation.ADD_NUMBER,
                    EquipmentSlotGroup.ARMOR
            ));
        }
        if (player.getHealth() > attr.getValue()) {
            player.setHealth(attr.getValue());
        }
    }

    /*
     * Tags a fired projectile with serialized bow/crossbow/trident Custom Enchantments.
     */
    private static void tagProjectile(@NotNull Projectile proj, @Nullable ItemStack weapon) {
        Map<CustomEnchantType, Integer> map = CustomEnchantData.getEnchants(weapon);
        if (map.isEmpty()) {
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<CustomEnchantType, Integer> e : map.entrySet()) {
            if (!sb.isEmpty()) {
                sb.append(';');
            }
            sb.append(e.getKey().getId()).append(':').append(e.getValue());
        }
        proj.getPersistentDataContainer().set(KEY_PROJ_ENCHANTS, PersistentDataType.STRING, sb.toString());
    }

    /*
     * Deserializes compact enchant strings stored on projectiles.
     */
    private static @NotNull Map<CustomEnchantType, Integer> parseSerializedEnchants(@NotNull String raw) {
        Map<CustomEnchantType, Integer> out = new EnumMap<>(CustomEnchantType.class);
        for (String entry : raw.split(";")) {
            int sep = entry.indexOf(':');
            if (sep <= 0) {
                continue;
            }
            CustomEnchantType t = CustomEnchantType.fromId(entry.substring(0, sep));
            if (t == null) {
                continue;
            }
            try {
                out.put(t, Integer.valueOf(entry.substring(sep + 1).trim()));
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
    }

    /*
     * Breaks adjacent compatible blocks for Pickaxes enchanted with Trench while respecting protection hooks.
     */
    private void executeTrench(@NotNull Player player, @NotNull Block center, @NotNull ItemStack tool, int level) {
        int chance = switch (level) {
            case 1 -> 35;
            case 2 -> 70;
            default -> 100;
        };
        if (ThreadLocalRandom.current().nextInt(100) >= chance) {
            return;
        }
        Vector dir = player.getLocation().getDirection();
        boolean verticalLook = Math.abs(dir.getY()) > 0.65;
        boolean xPrimary = Math.abs(dir.getX()) >= Math.abs(dir.getZ());

        int radiusY = level == 1 ? 0 : 1;
        for (int a = -1; a <= 1; a++) {
            for (int b = -radiusY; b <= radiusY; b++) {
                if (a == 0 && b == 0) {
                    continue;
                }
                int dx = verticalLook ? a : (xPrimary ? 0 : a);
                int dy = verticalLook ? 0 : b;
                int dz = verticalLook ? b : (xPrimary ? a : 0);
                Block target = center.getRelative(dx, dy, dz);
                if (!isTrenchTarget(target.getType()) || target.getState() instanceof Container) {
                    continue;
                }
                if (tool.isEmpty()) {
                    return;
                }
                player.breakBlock(target);
            }
        }
    }

    /*
     * Harvests mature crops in a 3x3 area and automatically replants seeds from the player's inventory.
     */
    private void executeHarvest(@NotNull Player player, @NotNull Block center, int level) {
        int chance = switch (level) {
            case 1 -> 45;
            case 2 -> 75;
            default -> 100;
        };
        if (ThreadLocalRandom.current().nextInt(100) >= chance) {
            return;
        }
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                Block block = center.getRelative(dx, 0, dz);
                Material cropType = block.getType();
                if (!(block.getBlockData() instanceof Ageable age) || age.getAge() < age.getMaximumAge()) {
                    continue;
                }
                if (!(dx == 0 && dz == 0)) {
                    if (!player.breakBlock(block)) {
                        continue;
                    }
                }
                Material seedMat = resolveSeedMaterial(cropType);
                if (seedMat != null && CustomEnchantManager.consumeVanillaMaterial(player, seedMat, 1)) {
                    Location plantLoc = block.getLocation();
                    plugin.getServer().getRegionScheduler().runDelayed(plugin, plantLoc, task -> {
                        Block b = plantLoc.getBlock();
                        if (b.getType().isAir()) {
                            b.setType(cropType);
                        }
                    }, 1L);
                }
            }
        }
    }

    /*
     * Checks whether a block Material is safe and valid for Trench area mining.
     */
    private static boolean isTrenchTarget(@NotNull Material mat) {
        if (mat.isAir() || !mat.isBlock() || !mat.isSolid() || TRENCH_UNBREAKABLE.contains(mat)) {
            return false;
        }
        if (Tag.DOORS.isTagged(mat) || Tag.TRAPDOORS.isTagged(mat) || Tag.FENCE_GATES.isTagged(mat)
                || Tag.BEDS.isTagged(mat) || Tag.ANVIL.isTagged(mat) || Tag.ALL_SIGNS.isTagged(mat)
                || Tag.CAULDRONS.isTagged(mat) || Tag.BUTTONS.isTagged(mat)) {
            return false;
        }
        return mat.getHardness() >= 0.0f && mat.getHardness() <= 20.0f;
    }

    /*
     * Maps a harvested crop block Material to its replantable seed item Material.
     */
    private static @Nullable Material resolveSeedMaterial(@NotNull Material cropBlock) {
        return switch (cropBlock) {
            case WHEAT -> Material.WHEAT_SEEDS;
            case CARROTS -> Material.CARROT;
            case POTATOES -> Material.POTATO;
            case BEETROOTS -> Material.BEETROOT_SEEDS;
            case NETHER_WART -> Material.NETHER_WART;
            default -> null;
        };
    }

    /*
     * Builds the dropped head ItemStack for a slain victim under Decapitation.
     */
    private static @Nullable ItemStack buildHeadDrop(@NotNull LivingEntity victim) {
        if (victim instanceof Player p) {
            ItemStack skull = new ItemStack(Material.PLAYER_HEAD, 1);
            if (skull.getItemMeta() instanceof SkullMeta sm) {
                sm.setOwningPlayer(p);
                skull.setItemMeta(sm);
            }
            return skull;
        }
        Material mobHead = switch (victim.getType()) {
            case ZOMBIE -> Material.ZOMBIE_HEAD;
            case SKELETON -> Material.SKELETON_SKULL;
            case CREEPER -> Material.CREEPER_HEAD;
            case WITHER_SKELETON -> Material.WITHER_SKELETON_SKULL;
            case PIGLIN -> Material.PIGLIN_HEAD;
            default -> null;
        };
        return mobHead != null ? new ItemStack(mobHead, 1) : null;
    }
}
