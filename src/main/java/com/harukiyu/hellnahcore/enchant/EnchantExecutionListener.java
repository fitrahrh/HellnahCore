package com.harukiyu.hellnahcore.enchant;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.economy.CurrencyDefinition;
import com.harukiyu.hellnahcore.enchant.CustomEnchantType.EnchantLevelSpec;
import com.harukiyu.hellnahcore.message.MessageStatus;
import com.harukiyu.hellnahcore.util.TextUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Fireball;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Tameable;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDamageEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.inventory.PrepareGrindstoneEvent;
import org.bukkit.event.inventory.PrepareSmithingEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/*
 * Runtime listener and AdvancedEnchantments effect interpreter executing all 204 Custom Enchantments,
 * drag-and-drop 100% socketing, and anvil/grindstone/smithing safeguards safely in Survival.
 */
public final class EnchantExecutionListener implements Listener {

    private static final NamespacedKey KEY_OVERLOAD_HP = new NamespacedKey("hellnahcore", "overload_hp");
    private static final NamespacedKey KEY_PROJ_ENCHANTS = new NamespacedKey("hellnahcore", "proj_enchants");
    private static final NamespacedKey KEY_PROJ_UPGRADE_BONUS = new NamespacedKey("hellnahcore", "proj_upgrade_bonus");
    private static final Pattern RANDOM_NUM_PATTERN = Pattern.compile("<random number>(-?\\d+)-(-?\\d+)</random number>");
    private static final Pattern WAIT_PATTERN = Pattern.compile("^WAIT:(\\d+)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern AOE_PATTERN = Pattern.compile("@Aoe\\{([^}]+)}", Pattern.CASE_INSENSITIVE);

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

    private static final Map<String, String> LEGACY_POTIONS = Map.ofEntries(
            Map.entry("SLOW", "SLOWNESS"),
            Map.entry("FAST_DIGGING", "HASTE"),
            Map.entry("SLOW_DIGGING", "MINING_FATIGUE"),
            Map.entry("INCREASE_DAMAGE", "STRENGTH"),
            Map.entry("DAMAGE_RESISTANCE", "RESISTANCE"),
            Map.entry("CONFUSION", "NAUSEA"),
            Map.entry("HARM", "INSTANT_DAMAGE"),
            Map.entry("HEAL", "INSTANT_HEALTH"),
            Map.entry("JUMP", "JUMP_BOOST")
    );

    private static final Set<Material> CROP_SEEDS = Set.of(
            Material.WHEAT_SEEDS, Material.CARROT, Material.POTATO, Material.BEETROOT_SEEDS
    );

    private final HellnahCore plugin;
    private final CustomEnchantManager manager;
    private final Set<UUID> areaBreakGuard = ConcurrentHashMap.newKeySet();
    private final Map<String, Long> cooldowns = new ConcurrentHashMap<>();
    private final Map<String, Long> silencedUntil = new ConcurrentHashMap<>();
    private final Map<UUID, Long> pearlBlockedUntil = new ConcurrentHashMap<>();
    private final Map<UUID, Long> bleedingUntil = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> attackCombo = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> lastAttackedTarget = new ConcurrentHashMap<>();
    private final Map<UUID, ItemStack> savedHelmets = new ConcurrentHashMap<>();
    private final Set<Block> tempLavaObsidian = ConcurrentHashMap.newKeySet();

    /*
     * Captures mutable execution context during an enchantment trigger invocation.
     */
    private static final class EffectContext {
        final Player owner;
        final @Nullable LivingEntity attacker;
        final @Nullable LivingEntity victim;
        final @Nullable Block block;
        final @Nullable EntityDamageEvent damageEvent;
        final @Nullable PlayerFishEvent fishEvent;
        final @Nullable EntityDeathEvent deathEvent;
        double baseDamage;
        int bonusExp;
        int bonusDrops;
        boolean smeltTriggered;
        boolean tpDropsTriggered;
        boolean stopKnockback;
        boolean keepOnDeath;
        boolean cancelled;

        EffectContext(@NotNull Player owner,
                      @Nullable LivingEntity attacker,
                      @Nullable LivingEntity victim,
                      @Nullable Block block,
                      @Nullable EntityDamageEvent damageEvent,
                      @Nullable PlayerFishEvent fishEvent,
                      @Nullable EntityDeathEvent deathEvent,
                      double baseDamage) {
            this.owner = owner;
            this.attacker = attacker;
            this.victim = victim;
            this.block = block;
            this.damageEvent = damageEvent;
            this.fishEvent = fishEvent;
            this.deathEvent = deathEvent;
            this.baseDamage = baseDamage;
        }
    }

    /*
     * Initializes EnchantExecutionListener and starts the 2-second passive armor and held-item ticker.
     */
    public EnchantExecutionListener(@NotNull HellnahCore plugin, @NotNull CustomEnchantManager manager) {
        this.plugin = plugin;
        this.manager = manager;
        Bukkit.getGlobalRegionScheduler().runAtFixedRate(plugin, task -> tickPassiveEnchants(), 40L, 40L);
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
        if (book == null || !EnchantTargetCategory.isUpgradeableItem(target.getType())) {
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
                boolean id = plugin.getLanguageManager().getEffectiveLanguage(player).code().toLowerCase(Locale.ROOT).startsWith("id");
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                plugin.getMessageService().sendKey(player, "enchant.apply_incompatible",
                        Placeholder.unparsed("target", book.type().getTargetLabel(id)));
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
            case USE_BLACKSMITH_UPGRADE -> {
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                plugin.getMessageService().sendKey(player, "enchant.use_blacksmith_upgrade",
                        Placeholder.unparsed("enchant", book.type().getDisplayName()));
            }
        }
    }

    /*
     * Preserves upgrade tier and custom enchantments cleanly when upgrading Diamond gear to Netherite in a Smithing Table.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onPrepareSmithing(@NotNull PrepareSmithingEvent event) {
        ItemStack eq = event.getInventory().getInputEquipment();
        ItemStack res = event.getResult();
        if (eq != null && res != null && !res.getType().isAir() && CustomEnchantData.hasWeaponOrEnchantData(eq)) {
            ItemStack copy = res.clone();
            CustomEnchantData.copyWeaponData(eq, copy);
            event.setResult(copy);
        }
    }

    /*
     * Protects custom enchantments from accidental Grindstone stripping and blocks disenchanting Books/Charms.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onPrepareGrindstone(@NotNull PrepareGrindstoneEvent event) {
        ItemStack upper = event.getInventory().getUpperItem();
        ItemStack lower = event.getInventory().getLowerItem();
        if (CustomEnchantData.isSpecialEnchantItem(upper) || CustomEnchantData.isSpecialEnchantItem(lower)) {
            event.setResult(null);
            return;
        }
        ItemStack result = event.getResult();
        if (result == null || result.getType().isAir()) {
            return;
        }
        ItemStack source = upper != null && CustomEnchantData.hasWeaponOrEnchantData(upper) ? upper : lower;
        if (source != null && CustomEnchantData.hasWeaponOrEnchantData(source)) {
            ItemStack copy = result.clone();
            CustomEnchantData.copyWeaponData(source, copy);
            event.setResult(copy);
        }
    }

    /*
     * Preserves upgrade tiers and custom enchantments during Anvil repairs while preventing Books/Charms in Anvils.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onPrepareAnvil(@NotNull PrepareAnvilEvent event) {
        ItemStack first = event.getInventory().getFirstItem();
        ItemStack second = event.getInventory().getSecondItem();
        if (CustomEnchantData.isSpecialEnchantItem(first) || CustomEnchantData.isSpecialEnchantItem(second)) {
            event.setResult(null);
            return;
        }
        ItemStack res = event.getResult();
        if (res != null && !res.getType().isAir() && first != null && CustomEnchantData.hasWeaponOrEnchantData(first)) {
            ItemStack copy = res.clone();
            CustomEnchantData.copyWeaponData(first, copy);
            event.setResult(copy);
        }
    }

    /*
     * Cleans per-player cached attribute modifiers, teleblock timers, and temporary helmets cleanly on quit.
     */
    @EventHandler
    public void onQuit(@NotNull PlayerQuitEvent event) {
        Player p = event.getPlayer();
        UUID uuid = p.getUniqueId();
        clearOverloadModifier(p);
        pearlBlockedUntil.remove(uuid);
        bleedingUntil.remove(uuid);
        attackCombo.remove(uuid);
        lastAttackedTarget.remove(uuid);
        restoreSavedHelmet(p);
    }

    /*
     * Recomputes passive armor stats immediately on join.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(@NotNull PlayerJoinEvent event) {
        Player player = event.getPlayer();
        player.getScheduler().runDelayed(plugin, t -> applyPassiveForPlayer(player), null, 10L);
    }

    /*
     * Executes SWING mining enchantments such as Obsidian Destroyer on block hit.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockSwing(@NotNull BlockDamageEvent event) {
        if (!manager.isEnabled()) {
            return;
        }
        Player player = event.getPlayer();
        ItemStack hand = player.getInventory().getItemInMainHand();
        Map<CustomEnchantType, Integer> enchants = CustomEnchantData.getEnchants(hand);
        if (enchants.isEmpty()) {
            return;
        }
        Block block = event.getBlock();
        for (Map.Entry<CustomEnchantType, Integer> e : enchants.entrySet()) {
            if (e.getKey().hasTrigger("SWING")) {
                EffectContext ctx = new EffectContext(player, player, null, block, null, null, null, 0);
                if (tryTriggerEnchant(e.getKey(), e.getValue(), ctx)) {
                    if (block.getType() == Material.OBSIDIAN) {
                        event.setInstaBreak(true);
                    }
                }
            }
        }
    }

    /*
     * Executes MINING enchantments (Timber, Oxygenate, Haste/Hasten, Experience) cleanly.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(@NotNull BlockBreakEvent event) {
        if (!manager.isEnabled()) {
            return;
        }
        Player player = event.getPlayer();
        if (areaBreakGuard.contains(player.getUniqueId())) {
            return;
        }
        ItemStack hand = player.getInventory().getItemInMainHand();
        Map<CustomEnchantType, Integer> enchants = CustomEnchantData.getEnchants(hand);
        if (enchants.isEmpty()) {
            return;
        }
        Block block = event.getBlock();
        EffectContext ctx = new EffectContext(player, player, null, block, null, null, null, 0);
        for (Map.Entry<CustomEnchantType, Integer> e : enchants.entrySet()) {
            if (e.getKey().hasTrigger("MINING")) {
                tryTriggerEnchant(e.getKey(), e.getValue(), ctx);
            }
        }
        if (ctx.bonusExp > 0 && event.getExpToDrop() > 0) {
            event.setExpToDrop(event.getExpToDrop() + ctx.bonusExp);
        }
    }

    /*
     * Executes Auto-Smelt, Telepathy, and ore multiplier drops on block drop items.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockDropItem(@NotNull BlockDropItemEvent event) {
        if (!manager.isEnabled()) {
            return;
        }
        Player player = event.getPlayer();
        ItemStack tool = player.getInventory().getItemInMainHand();
        Map<CustomEnchantType, Integer> enchants = CustomEnchantData.getEnchants(tool);
        if (enchants.isEmpty()) {
            return;
        }
        EffectContext ctx = new EffectContext(player, player, null, event.getBlock(), null, null, null, 0);
        for (Map.Entry<CustomEnchantType, Integer> e : enchants.entrySet()) {
            CustomEnchantType type = e.getKey();
            if (!type.hasTrigger("MINING")) {
                continue;
            }
            EnchantLevelSpec spec = type.getLevelSpec(e.getValue());
            for (String eff : spec.effects()) {
                if (eff.startsWith("SMELT") || eff.startsWith("TP_DROPS") || eff.startsWith("MORE_DROPS")) {
                    if (rollChanceAndCooldown(type, e.getValue(), ctx)) {
                        runEffects(type, e.getValue(), ctx, spec.effects());
                    }
                    break;
                }
            }
        }

        if (!ctx.smeltTriggered && !ctx.tpDropsTriggered && ctx.bonusDrops <= 0) {
            return;
        }

        List<Item> spawned = event.getItems();
        List<Item> toRemove = new ArrayList<>();
        for (Item itemEntity : spawned) {
            ItemStack drop = itemEntity.getItemStack();
            if (ctx.smeltTriggered) {
                Material smelted = SMELT_TABLE.get(drop.getType());
                if (smelted != null) {
                    drop = new ItemStack(smelted, drop.getAmount());
                    itemEntity.setItemStack(drop);
                }
            }
            if (ctx.bonusDrops > 0) {
                drop.setAmount(Math.min(64, drop.getAmount() + ctx.bonusDrops));
                itemEntity.setItemStack(drop);
            }
            if (ctx.tpDropsTriggered) {
                Map<Integer, ItemStack> overflow = player.getInventory().addItem(drop.clone());
                if (overflow.isEmpty()) {
                    toRemove.add(itemEntity);
                } else {
                    itemEntity.setItemStack(overflow.values().iterator().next());
                }
            }
        }
        spawned.removeAll(toRemove);
        if (ctx.smeltTriggered) {
            player.getWorld().spawnParticle(Particle.FLAME, event.getBlock().getLocation().add(0.5, 0.5, 0.5), 8, 0.25, 0.25, 0.25, 0.02);
        }
    }

    /*
     * Tags shot arrows and thrown tridents with serialized Custom Enchantments from the launching weapon.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBowShoot(@NotNull EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player) || !manager.isEnabled()) {
            return;
        }
        stampProjectile(event.getProjectile(), event.getBow());
    }

    /*
     * Tags thrown Tridents with serialized Custom Enchantments upon launch.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onProjectileLaunch(@NotNull ProjectileLaunchEvent event) {
        if (!manager.isEnabled()) {
            return;
        }
        Projectile proj = event.getEntity();
        if (proj.getShooter() instanceof Player shooter) {
            ItemStack hand = shooter.getInventory().getItemInMainHand();
            if (!CustomEnchantData.getEnchants(hand).isEmpty()
                    || CustomEnchantData.getWeaponDamageBonusPercent(hand) > 0) {
                stampProjectile(proj, hand);
            }
        }
    }

    /*
     * Executes ATTACK, ATTACK_MOB, SHOOT, SHOOT_MOB, DEFENSE, DEFENSE_MOB, DEFENSE_PROJECTILE,
     * and lethal-hit Phoenix revive effects cleanly in Survival.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityDamageByEntity(@NotNull EntityDamageByEntityEvent event) {
        if (!manager.isEnabled() || !(event.getEntity() instanceof LivingEntity victim)) {
            return;
        }

        Player attackerPlayer = null;
        Projectile projectile = null;
        if (event.getDamager() instanceof Player p) {
            attackerPlayer = p;
        } else if (event.getDamager() instanceof Projectile proj && proj.getShooter() instanceof Player p) {
            attackerPlayer = p;
            projectile = proj;
        }

        if (attackerPlayer != null) {
            updateCombo(attackerPlayer, victim);
            int upgradeDamageBonusPct = projectile != null
                    ? readProjectileUpgradeBonus(projectile)
                    : CustomEnchantData.getWeaponDamageBonusPercent(attackerPlayer.getInventory().getItemInMainHand());
            if (upgradeDamageBonusPct > 0) {
                event.setDamage(event.getDamage() * (1.0 + (upgradeDamageBonusPct / 100.0)));
            }
            Map<CustomEnchantType, Integer> weaponEnchants = projectile != null
                    ? readProjectileEnchants(projectile)
                    : CustomEnchantData.getEnchants(attackerPlayer.getInventory().getItemInMainHand());

            if (!weaponEnchants.isEmpty()) {
                boolean isVictimPlayer = victim instanceof Player;
                EffectContext atkCtx = new EffectContext(attackerPlayer, attackerPlayer, victim, null, event, null, null, event.getDamage());
                for (Map.Entry<CustomEnchantType, Integer> e : weaponEnchants.entrySet()) {
                    CustomEnchantType t = e.getKey();
                    boolean match = projectile != null
                            ? (t.hasTrigger(isVictimPlayer ? "SHOOT" : "SHOOT_MOB") || t.hasTrigger(isVictimPlayer ? "ATTACK" : "ATTACK_MOB"))
                            : t.hasTrigger(isVictimPlayer ? "ATTACK" : "ATTACK_MOB");
                    if (match) {
                        tryTriggerEnchant(t, e.getValue(), atkCtx);
                    }
                }
                if (atkCtx.cancelled) {
                    event.setCancelled(true);
                    return;
                }
                event.setDamage(Math.max(0.0, atkCtx.baseDamage));
                if (atkCtx.stopKnockback) {
                    victim.getScheduler().runDelayed(plugin, task -> victim.setVelocity(new Vector(0, victim.getVelocity().getY(), 0)), null, 1L);
                }
            }
        }

        if (victim instanceof Player defender) {
            double armorDrPct = CustomEnchantData.getTotalEquippedArmorReductionPercent(defender);
            if (armorDrPct > 0.0) {
                event.setDamage(event.getDamage() * (1.0 - (armorDrPct / 100.0)));
            }
            LivingEntity damagerLiving = event.getDamager() instanceof LivingEntity l
                    ? l
                    : (event.getDamager() instanceof Projectile proj && proj.getShooter() instanceof LivingEntity l ? l : null);
            boolean isMobAttacker = damagerLiving != null && !(damagerLiving instanceof Player);
            boolean isProj = event.getDamager() instanceof Projectile;

            EffectContext defCtx = new EffectContext(defender, damagerLiving, defender, null, event, null, null, event.getDamage());
            List<ItemStack> armorAndHand = new ArrayList<>();
            ItemStack @Nullable [] armorContents = defender.getInventory().getArmorContents();
            if (armorContents != null) {
                for (ItemStack armor : armorContents) {
                    if (armor != null && !armor.getType().isAir()) {
                        armorAndHand.add(armor);
                    }
                }
            }
            ItemStack main = defender.getInventory().getItemInMainHand();
            if (!main.getType().isAir()) {
                armorAndHand.add(main);
            }
            for (ItemStack piece : armorAndHand) {
                Map<CustomEnchantType, Integer> enchants = CustomEnchantData.getEnchants(piece);
                for (Map.Entry<CustomEnchantType, Integer> e : enchants.entrySet()) {
                    CustomEnchantType t = e.getKey();
                    boolean triggerMatch = t.hasTrigger(isMobAttacker ? "DEFENSE_MOB" : "DEFENSE")
                            || (isProj && t.hasTrigger("DEFENSE_PROJECTILE"));
                    if (triggerMatch) {
                        tryTriggerEnchant(t, e.getValue(), defCtx);
                    }
                }
            }
            if (defCtx.cancelled) {
                event.setCancelled(true);
                return;
            }
            event.setDamage(Math.max(0.0, defCtx.baseDamage));
        }
    }

    /*
     * Handles FALL_DAMAGE (Jelly Legs, Aegis, Plummet) and EXPLOSION (Creeper Armor) protection triggers.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerDamageGeneral(@NotNull EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player) || !manager.isEnabled()) {
            return;
        }
        String trigger = null;
        if (event.getCause() == EntityDamageEvent.DamageCause.FALL) {
            trigger = "FALL_DAMAGE";
        } else if (event.getCause() == EntityDamageEvent.DamageCause.BLOCK_EXPLOSION
                || event.getCause() == EntityDamageEvent.DamageCause.ENTITY_EXPLOSION) {
            trigger = "EXPLOSION";
        }
        if (trigger == null) {
            return;
        }
        EffectContext ctx = new EffectContext(player, null, player, null, event, null, null, event.getDamage());
        ItemStack @Nullable [] armorContents = player.getInventory().getArmorContents();
        if (armorContents != null) {
            for (ItemStack armor : armorContents) {
                if (armor == null || armor.getType().isAir()) {
                    continue;
                }
                for (Map.Entry<CustomEnchantType, Integer> e : CustomEnchantData.getEnchants(armor).entrySet()) {
                    if (e.getKey().hasTrigger(trigger)) {
                        tryTriggerEnchant(e.getKey(), e.getValue(), ctx);
                    }
                }
            }
        }
        if (ctx.cancelled) {
            event.setCancelled(true);
        } else {
            event.setDamage(Math.max(0.0, ctx.baseDamage));
        }
    }

    /*
     * Executes KILL_MOB and KILL_PLAYER effects (Decapitation, Headless, Inquisitive, Diploid, Soulgrind).
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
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
        Map<CustomEnchantType, Integer> enchants = CustomEnchantData.getEnchants(hand);
        if (enchants.isEmpty()) {
            return;
        }
        String trigger = victim instanceof Player ? "KILL_PLAYER" : "KILL_MOB";
        EffectContext ctx = new EffectContext(killer, killer, victim, null, null, null, event, 0);
        for (Map.Entry<CustomEnchantType, Integer> e : enchants.entrySet()) {
            if (e.getKey().hasTrigger(trigger)) {
                tryTriggerEnchant(e.getKey(), e.getValue(), ctx);
            }
        }
        if (ctx.bonusExp > 0) {
            event.setDroppedExp(event.getDroppedExp() + ctx.bonusExp);
        }
        if (ctx.bonusDrops > 0 && !event.getDrops().isEmpty()) {
            List<ItemStack> extras = new ArrayList<>();
            for (ItemStack drop : event.getDrops()) {
                if (drop != null && !drop.getType().isAir()) {
                    ItemStack clone = drop.clone();
                    clone.setAmount(Math.min(drop.getMaxStackSize(), drop.getAmount() * 2));
                    extras.add(clone);
                }
            }
            event.getDrops().clear();
            event.getDrops().addAll(extras);
        }
    }

    /*
     * Executes DEATH and PASSIVE_DEATH enchantments such as Soulbound keep-on-death and Lifebloom.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerDeath(@NotNull PlayerDeathEvent event) {
        if (!manager.isEnabled()) {
            return;
        }
        Player player = event.getEntity();
        List<ItemStack> drops = new ArrayList<>(event.getDrops());
        for (ItemStack item : drops) {
            if (item == null || item.getType().isAir()) {
                continue;
            }
            Map<CustomEnchantType, Integer> enchants = CustomEnchantData.getEnchants(item);
            if (enchants.isEmpty()) {
                continue;
            }
            EffectContext ctx = new EffectContext(player, player.getKiller(), player, null, null, null, null, 0);
            for (Map.Entry<CustomEnchantType, Integer> e : enchants.entrySet()) {
                CustomEnchantType t = e.getKey();
                if (t.hasTrigger("DEATH") || t.hasTrigger("PASSIVE_DEATH")) {
                    tryTriggerEnchant(t, e.getValue(), ctx);
                }
            }
            if (ctx.keepOnDeath) {
                event.getDrops().remove(item);
                event.getItemsToKeep().add(item);
            }
        }
    }

    /*
     * Executes BITE_HOOK (Auto-Reel), CATCH_FISH (Bait/Hook/Snap), and HOOK_ENTITY (Fishing Rod combat enchants).
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerFish(@NotNull PlayerFishEvent event) {
        if (!manager.isEnabled()) {
            return;
        }
        Player player = event.getPlayer();
        ItemStack rod = player.getInventory().getItemInMainHand();
        if (rod.getType() != Material.FISHING_ROD) {
            rod = player.getInventory().getItemInOffHand();
        }
        if (rod.getType() != Material.FISHING_ROD) {
            return;
        }
        Map<CustomEnchantType, Integer> enchants = CustomEnchantData.getEnchants(rod);
        if (enchants.isEmpty()) {
            return;
        }
        String trigger = switch (event.getState()) {
            case BITE -> "BITE_HOOK";
            case CAUGHT_FISH -> "CATCH_FISH";
            case CAUGHT_ENTITY -> "HOOK_ENTITY";
            default -> null;
        };
        if (trigger == null) {
            return;
        }
        LivingEntity hooked = event.getCaught() instanceof LivingEntity le ? le : null;
        EffectContext ctx = new EffectContext(player, player, hooked, null, null, event, null, 0);
        for (Map.Entry<CustomEnchantType, Integer> e : enchants.entrySet()) {
            if (e.getKey().hasTrigger(trigger)) {
                tryTriggerEnchant(e.getKey(), e.getValue(), ctx);
            }
        }
        if (ctx.bonusExp > 0) {
            event.setExpToDrop(event.getExpToDrop() + ctx.bonusExp);
        }
        if (ctx.bonusDrops > 0 && event.getCaught() instanceof Item caughtItem) {
            ItemStack st = caughtItem.getItemStack();
            st.setAmount(Math.min(64, st.getAmount() + ctx.bonusDrops));
            caughtItem.setItemStack(st);
        }
    }

    /*
     * Handles Teleblock Ender Pearl prevention and RIGHT_CLICK enchantments (Planter, Launch, Lucky).
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerInteract(@NotNull PlayerInteractEvent event) {
        if (!manager.isEnabled()) {
            return;
        }
        Player player = event.getPlayer();
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        ItemStack hand = event.getItem();
        if (hand != null && hand.getType() == Material.ENDER_PEARL) {
            Long blockedUntil = pearlBlockedUntil.get(player.getUniqueId());
            if (blockedUntil != null && System.currentTimeMillis() < blockedUntil) {
                event.setUseItemInHand(Event.Result.DENY);
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
                return;
            }
        }
        if (event.getHand() != EquipmentSlot.HAND || hand == null || hand.getType().isAir()) {
            return;
        }
        EnchantGroup randomGroup = CustomEnchantData.getRandomBookGroup(hand);
        if (randomGroup != null) {
            event.setCancelled(true);
            openRandomBook(player, hand, randomGroup);
            return;
        }
        Map<CustomEnchantType, Integer> enchants = CustomEnchantData.getEnchants(hand);
        if (enchants.isEmpty()) {
            return;
        }
        Block clicked = event.getClickedBlock();
        EffectContext ctx = new EffectContext(player, player, null, clicked, null, null, null, 0);
        for (Map.Entry<CustomEnchantType, Integer> e : enchants.entrySet()) {
            if (e.getKey().hasTrigger("RIGHT_CLICK")) {
                tryTriggerEnchant(e.getKey(), e.getValue(), ctx);
            }
        }
    }

    /*
     * Opens a held Random Enchantment Book Firework Star, rolling a random enchantment and level
     * within that rarity group and granting the physical Custom Enchantment Book with cosmetics.
     */
    private void openRandomBook(@NotNull Player player, @NotNull ItemStack hand, @NotNull EnchantGroup group) {
        List<CustomEnchantType> pool = new ArrayList<>();
        for (CustomEnchantType type : CustomEnchantType.values()) {
            if (type.getGroup() == group) {
                pool.add(type);
            }
        }
        if (pool.isEmpty()) {
            return;
        }
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        CustomEnchantType chosen = pool.get(rng.nextInt(pool.size()));
        int rolledLevel = 1;

        if (hand.getAmount() <= 1) {
            player.getInventory().setItemInMainHand(null);
        } else {
            hand.setAmount(hand.getAmount() - 1);
            player.getInventory().setItemInMainHand(hand);
        }

        ItemStack book = CustomEnchantData.createEnchantBook(chosen, rolledLevel);
        Map<Integer, ItemStack> overflow = player.getInventory().addItem(book);
        for (ItemStack extra : overflow.values()) {
            if (extra != null && !extra.getType().isAir()) {
                player.getWorld().dropItemNaturally(player.getLocation(), extra);
            }
        }
        plugin.getWorthDisplayManager().refreshInventory(player);

        player.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, player.getLocation().add(0, 1.1, 0), 18, 0.45, 0.45, 0.45, 0.05);
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.9f, 1.15f);

        boolean id = plugin.getLanguageManager().getEffectiveLanguage(player).code().toLowerCase(Locale.ROOT).startsWith("id");
        String bookName = group.getColorTag() + chosen.getDisplayName() + " " + CustomEnchantData.toRoman(rolledLevel)
                + group.getColorCloseTag();
        String msg = id
                ? "Kamu membuka Random Book dan mendapatkan " + bookName + "!"
                : "You opened a Random Book and received " + bookName + "!";
        plugin.getMessageService().sendStatus(player, MessageStatus.SUCCESS, msg);
    }

    /*
     * Executes Lava Walker temporary magma/obsidian freezing and Web Walker movement assist cleanly.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerMove(@NotNull PlayerMoveEvent event) {
        if (!manager.isEnabled()) {
            return;
        }
        if (event.getFrom().getBlockX() == event.getTo().getBlockX()
                && event.getFrom().getBlockY() == event.getTo().getBlockY()
                && event.getFrom().getBlockZ() == event.getTo().getBlockZ()) {
            return;
        }
        Player player = event.getPlayer();
        ItemStack boots = player.getInventory().getBoots();
        if (boots.getType().isAir()) {
            return;
        }
        Map<CustomEnchantType, Integer> enchants = CustomEnchantData.getEnchants(boots);
        if (enchants.isEmpty()) {
            return;
        }
        boolean hasLavaWalker = false;
        boolean hasWebWalker = false;
        for (CustomEnchantType t : enchants.keySet()) {
            for (String eff : t.getLevelSpec(enchants.get(t)).effects()) {
                if (eff.startsWith("LAVA_WALKER")) {
                    hasLavaWalker = true;
                } else if (eff.startsWith("WEB_WALKER")) {
                    hasWebWalker = true;
                }
            }
        }
        if (hasLavaWalker) {
            freezeNearbyLava(player.getLocation());
        }
        if (hasWebWalker && event.getTo().getBlock().getType() == Material.COBWEB) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 40, 2, true, false, false));
        }
    }

    /*
     * Evaluates conditions, chance, and cooldown for an enchantment level and runs its AE effects.
     */
    private boolean tryTriggerEnchant(@NotNull CustomEnchantType type, int level, @NotNull EffectContext ctx) {
        String silKey = ctx.owner.getUniqueId() + ":" + type.getId();
        Long blocked = silencedUntil.get(silKey);
        if (blocked != null && System.currentTimeMillis() < blocked) {
            return false;
        }
        EnchantLevelSpec spec = type.getLevelSpec(level);
        EntityDamageEvent dmgEv = ctx.damageEvent;
        boolean lethalPhoenix = type.getId().equals("phoenix")
                && dmgEv != null
                && dmgEv.getFinalDamage() >= ctx.owner.getHealth();
        if (!lethalPhoenix && !evaluateConditions(spec.conditions(), ctx)) {
            return false;
        }
        if (!rollChanceAndCooldown(type, level, ctx)) {
            return false;
        }
        runEffects(type, level, ctx, spec.effects());
        return true;
    }

    /*
     * Checks per-level cooldown and probability roll (including %chance%+N condition bonuses).
     */
    private boolean rollChanceAndCooldown(@NotNull CustomEnchantType type, int level, @NotNull EffectContext ctx) {
        EnchantLevelSpec spec = type.getLevelSpec(level);
        double chance = spec.chance() + getChanceBonus(spec.conditions(), ctx);
        if (chance < 100.0 && ThreadLocalRandom.current().nextDouble(100.0) >= chance) {
            return false;
        }
        int cd = spec.cooldownSeconds();
        if (cd > 0) {
            String key = ctx.owner.getUniqueId() + ":" + type.getId();
            long now = System.currentTimeMillis();
            Long until = cooldowns.get(key);
            if (until != null && now < until) {
                return false;
            }
            cooldowns.put(key, now + (cd * 1000L));
        }
        return true;
    }

    /*
     * Computes additive chance modifiers from AE %chance%+N condition lines.
     */
    private double getChanceBonus(@NotNull List<String> conditions, @NotNull EffectContext ctx) {
        double bonus = 0.0;
        for (String cond : conditions) {
            int idx = cond.indexOf("%chance%+");
            if (idx > 0 && conditionMatches(cond.substring(0, cond.indexOf(':')).trim(), ctx)) {
                try {
                    bonus += Double.parseDouble(cond.substring(idx + 9).trim());
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return bonus;
    }

    /*
     * Evaluates all %stop% / %allow% conditions attached to an enchantment level.
     */
    private boolean evaluateConditions(@NotNull List<String> conditions, @NotNull EffectContext ctx) {
        for (String raw : conditions) {
            int sep = raw.lastIndexOf(':');
            if (sep <= 0) {
                continue;
            }
            String expr = raw.substring(0, sep).trim();
            String action = raw.substring(sep + 1).trim().toLowerCase(Locale.ROOT);
            boolean matched = conditionMatches(expr, ctx);
            if (action.equals("%stop%") && matched) {
                return false;
            }
            if ((action.equals("%allow%") || action.equals("%continue%")) && !matched) {
                return false;
            }
        }
        return true;
    }

    /*
     * Evaluates an individual boolean expression line from AE conditions.
     */
    private boolean conditionMatches(@NotNull String expr, @NotNull EffectContext ctx) {
        if (expr.contains(" or ")) {
            for (String part : expr.split(" or ")) {
                if (conditionMatches(part.trim(), ctx)) {
                    return true;
                }
            }
            return false;
        }
        String lower = expr.toLowerCase(Locale.ROOT);
        LivingEntity victim = ctx.victim;
        LivingEntity attacker = ctx.attacker;

        if (lower.startsWith("%victim health%")) {
            return compareNumber(victim != null ? victim.getHealth() : 20.0, lower.substring(15));
        }
        if (lower.startsWith("%victim health percentage%")) {
            double pct = victim != null ? (victim.getHealth() / Math.max(1.0, getMaxHealth(victim))) * 100.0 : 100.0;
            return compareNumber(pct, lower.substring(26));
        }
        if (lower.startsWith("%attacker health%")) {
            return compareNumber(attacker != null ? attacker.getHealth() : 20.0, lower.substring(17));
        }
        if (lower.startsWith("%attacker combo%")) {
            int combo = attackCombo.getOrDefault(ctx.owner.getUniqueId(), 1);
            return compareNumber(combo, lower.substring(16));
        }
        if (lower.startsWith("%block type% != ")) {
            Material mat = Material.matchMaterial(expr.substring(16).trim().toUpperCase(Locale.ROOT));
            Block blk = ctx.block;
            return blk == null || blk.getType() != mat;
        }
        if (lower.startsWith("%mob type% = ")) {
            String target = expr.substring(13).trim().toUpperCase(Locale.ROOT);
            return victim != null && (victim.getType().name().equals(target)
                    || (target.equals("ZOMBIE_PIGMAN") && victim.getType() == EntityType.ZOMBIFIED_PIGLIN)
                    || (target.equals("ENDERDRAGON") && victim.getType() == EntityType.ENDER_DRAGON));
        }
        if (lower.startsWith("%is under water%")) {
            return ctx.owner.isInWater();
        }
        if (lower.startsWith("%player is sneaking%")) {
            return ctx.owner.isSneaking();
        }
        if (lower.startsWith("%victim is sneaking%")) {
            return victim instanceof Player vp && vp.isSneaking();
        }
        if (lower.startsWith("%attacker is on fire%")) {
            return attacker != null && attacker.getFireTicks() > 0;
        }
        if (lower.startsWith("%victim helmet% = ")) {
            Material mat = Material.matchMaterial(expr.substring(19).trim().toUpperCase(Locale.ROOT));
            EntityEquipment eq = victim != null ? victim.getEquipment() : null;
            ItemStack helmet = eq != null ? eq.getHelmet() : null;
            return helmet != null && helmet.getType() == mat;
        }
        if (lower.startsWith("%victim is bleeding%")) {
            Long until = victim != null ? bleedingUntil.get(victim.getUniqueId()) : null;
            boolean bleeding = until != null && System.currentTimeMillis() < until;
            return lower.contains("= false") ? !bleeding : bleeding;
        }
        if (lower.startsWith("%victim has potion effect ")) {
            String rest = expr.substring(26);
            int pctIdx = rest.indexOf('%');
            PotionEffectType pt = pctIdx > 0 ? resolvePotionType(rest.substring(0, pctIdx).trim()) : null;
            boolean has = victim != null && pt != null && victim.hasPotionEffect(pt);
            return lower.contains("!= true") ? !has : has;
        }
        if (lower.startsWith("%victim is holding%")) {
            EntityEquipment eq = victim != null ? victim.getEquipment() : null;
            ItemStack held = eq != null ? eq.getItemInMainHand() : null;
            String needle = expr.substring(expr.lastIndexOf(' ') + 1).trim().toUpperCase(Locale.ROOT);
            return held != null && held.getType().name().contains(needle);
        }
        if (lower.startsWith("%attacker is holding%")) {
            EntityEquipment eq = attacker != null ? attacker.getEquipment() : null;
            ItemStack held = eq != null ? eq.getItemInMainHand() : null;
            String needle = expr.substring(expr.lastIndexOf(' ') + 1).trim().toUpperCase(Locale.ROOT);
            return held != null && held.getType().name().contains(needle);
        }
        if (lower.startsWith("%damage from behind%")) {
            if (attacker != null && victim != null) {
                Vector atkDir = attacker.getLocation().getDirection().setY(0).normalize();
                Vector vicDir = victim.getLocation().getDirection().setY(0).normalize();
                return atkDir.dot(vicDir) > 0.35;
            }
            return false;
        }
        if (lower.startsWith("%is headshot%")) {
            if (attacker != null && victim != null) {
                boolean head = attacker.getLocation().getY() >= victim.getEyeLocation().getY() - 0.55;
                return lower.contains("= false") ? !head : head;
            }
            return false;
        }
        return !lower.contains("%victim custom name%");
    }

    /*
     * Executes sequential and WAIT-delayed AE effects safely across players, victims, blocks, and AoE radii.
     */
    private void runEffects(@NotNull CustomEnchantType type, int level, @NotNull EffectContext ctx, @NotNull List<String> effects) {
        int i = 0;
        while (i < effects.size()) {
            String raw = effects.get(i).trim();
            Matcher waitMatcher = WAIT_PATTERN.matcher(raw);
            if (waitMatcher.matches()) {
                long delay = Math.max(1L, Math.min(200L, Long.parseLong(waitMatcher.group(1))));
                List<String> remaining = effects.subList(i + 1, effects.size());
                if (!remaining.isEmpty()) {
                    ctx.owner.getScheduler().runDelayed(plugin, t -> {
                        if (ctx.owner.isOnline()) {
                            runEffects(type, level, ctx, new ArrayList<>(remaining));
                        }
                    }, null, delay);
                }
                return;
            }
            executeSingleEffect(type, level, ctx, raw);
            i++;
        }
    }

    /*
     * Executes one parsed AE effect instruction line against its resolved target(s).
     */
    private void executeSingleEffect(@NotNull CustomEnchantType type, int level, @NotNull EffectContext ctx, @NotNull String rawLine) {
        String line = resolveRandomTags(rawLine.trim());
        List<LivingEntity> targets = resolveTargets(line, ctx);
        String body = stripTargetSuffix(line);
        String[] parts = body.split(":");
        String action = parts[0].trim().toUpperCase(Locale.ROOT);

        switch (action) {
            case "INCREASE_DAMAGE", "EXTRA_DAMAGE" -> {
                double val = parts.length > 1 ? parseNumber(parts[1], ctx, 10.0) : 10.0;
                ctx.baseDamage = action.equals("EXTRA_DAMAGE")
                        ? ctx.baseDamage + val
                        : ctx.baseDamage * (1.0 + (Math.min(150.0, val) / 100.0));
            }
            case "DOUBLE_DAMAGE" -> ctx.baseDamage *= 1.85;
            case "DECREASE_DAMAGE" -> {
                double val = parts.length > 1 ? parseNumber(parts[1], ctx, 15.0) : 15.0;
                ctx.baseDamage *= Math.max(0.25, 1.0 - (Math.min(75.0, val) / 100.0));
            }
            case "HALF_DAMAGE" -> ctx.baseDamage *= 0.5;
            case "NEGATE_DAMAGE" -> {
                double pct = parts.length > 1 ? parseNumber(parts[1], ctx, 20.0) : 20.0;
                ctx.baseDamage *= Math.max(0.2, 1.0 - (Math.min(80.0, pct) / 100.0));
            }
            case "IGNORE_ARMOR_PROTECTION" -> ctx.baseDamage *= 1.25;
            case "CANCEL_EVENT" -> ctx.cancelled = true;
            case "KEEP_ON_DEATH" -> ctx.keepOnDeath = true;
            case "SMELT" -> ctx.smeltTriggered = true;
            case "TP_DROPS" -> ctx.tpDropsTriggered = true;
            case "MORE_DROPS" -> ctx.bonusDrops += (int) Math.max(1, parts.length > 1 ? parseNumber(parts[1], ctx, 1) : 1);
            case "EXP" -> ctx.bonusExp += (int) Math.max(1, parts.length > 1 ? parseNumber(parts[1], ctx, 2) : 2);
            case "AIR" -> ctx.owner.setRemainingAir(Math.min(ctx.owner.getMaximumAir(), ctx.owner.getRemainingAir() + 60));
            case "STOP_KNOCKBACK" -> ctx.stopKnockback = true;
            case "POTION" -> applyPotionFromParts(parts, targets);
            case "CURE", "CURE_PERMANENT" -> {
                PotionEffectType pt = parts.length > 1 ? resolvePotionType(parts[1]) : null;
                if (pt != null) {
                    for (LivingEntity le : targets) {
                        le.removePotionEffect(pt);
                    }
                }
            }
            case "ADD_HEALTH" -> {
                double hp = parts.length > 1 ? parseNumber(parts[1], ctx, 4.0) : 4.0;
                for (LivingEntity le : targets) {
                    le.setHealth(Math.min(getMaxHealth(le), le.getHealth() + hp));
                }
                if (type.getId().equals("phoenix")) {
                    ctx.cancelled = true;
                }
            }
            case "STEAL_HEALTH" -> {
                double steal = parts.length > 1 ? parseNumber(parts[1], ctx, 2.0) : 2.0;
                ctx.owner.setHealth(Math.min(getMaxHealth(ctx.owner), ctx.owner.getHealth() + steal));
                for (LivingEntity le : targets) {
                    if (!le.equals(ctx.owner)) {
                        le.setHealth(Math.max(1.0, le.getHealth() - Math.min(steal, le.getHealth() - 1.0)));
                    }
                }
            }
            case "DO_HARM" -> {
                double dmg = parts.length > 1 ? parseNumber(parts[1], ctx, 2.0) : 2.0;
                for (LivingEntity le : targets) {
                    le.damage(Math.min(12.0, dmg));
                }
            }
            case "BLOOD" -> {
                for (LivingEntity le : targets) {
                    bleedingUntil.put(le.getUniqueId(), System.currentTimeMillis() + 3000L);
                    le.getWorld().spawnParticle(Particle.DUST, le.getLocation().add(0, 1.0, 0), 14, 0.3, 0.4, 0.3,
                            new Particle.DustOptions(Color.fromRGB(190, 20, 20), 1.3f));
                }
            }
            case "BURN" -> {
                int secs = (int) Math.max(1, parts.length > 1 ? parseNumber(parts[1], ctx, 3) : 3);
                for (LivingEntity le : targets) {
                    le.setFireTicks(Math.max(le.getFireTicks(), secs * 20));
                }
            }
            case "EXTINGUISH" -> {
                for (LivingEntity le : targets) {
                    le.setFireTicks(0);
                }
            }
            case "ADD_FOOD" -> {
                int food = (int) Math.max(1, parts.length > 1 ? parseNumber(parts[1], ctx, 2) : 2);
                for (LivingEntity le : targets) {
                    if (le instanceof Player p) {
                        p.setFoodLevel(Math.min(20, p.getFoodLevel() + food));
                        p.setSaturation(Math.min(20.0f, p.getSaturation() + food));
                    }
                }
            }
            case "ADD_DURABILITY_ARMOR" -> adjustArmorDurability(targets, parts.length > 1 ? -(int) parseNumber(parts[1], ctx, 1) : 1);
            case "DAMAGE_ARMOR" -> adjustArmorDurability(targets, parts.length > 1 ? -(int) Math.abs(parseNumber(parts[1], ctx, 2)) : -2);
            case "ADD_DURABILITY_ITEM" -> {
                int heal = parts.length > 1 ? (int) Math.abs(parseNumber(parts[1], ctx, 1)) : 1;
                ItemStack hand = ctx.owner.getInventory().getItemInMainHand();
                if (hand.getItemMeta() instanceof org.bukkit.inventory.meta.Damageable dmg && dmg.getDamage() > 0) {
                    dmg.setDamage(Math.max(0, dmg.getDamage() - heal));
                    hand.setItemMeta(dmg);
                }
            }
            case "LIGHTNING" -> {
                for (LivingEntity le : targets) {
                    le.getWorld().strikeLightningEffect(le.getLocation());
                    le.damage(3.0);
                }
            }
            case "FIREBALL" -> {
                for (LivingEntity le : targets) {
                    Location loc = ctx.owner.getEyeLocation().add(ctx.owner.getLocation().getDirection().multiply(1.2));
                    Fireball fb = ctx.owner.getWorld().spawn(loc, Fireball.class);
                    fb.setShooter(ctx.owner);
                    fb.setYield(0.0f);
                    fb.setIsIncendiary(false);
                    fb.setVelocity(le.getLocation().add(0, 1, 0).toVector().subtract(loc.toVector()).normalize().multiply(1.2));
                }
            }
            case "TNT" -> {
                for (LivingEntity le : targets) {
                    le.getWorld().createExplosion(le.getLocation(), 0.0f, false, false, ctx.owner);
                    le.getWorld().spawnParticle(Particle.EXPLOSION_EMITTER, le.getLocation().add(0, 0.5, 0), 1);
                    le.damage(4.0 + level);
                }
            }
            case "PULL_AWAY" -> {
                double power = parts.length > 1 ? Math.min(2.0, parseNumber(parts[1], ctx, 1.0)) : 1.0;
                for (LivingEntity le : targets) {
                    Vector push = le.getLocation().toVector().subtract(ctx.owner.getLocation().toVector()).setY(0).normalize();
                    le.setVelocity(push.multiply(power).setY(0.35));
                }
            }
            case "PULL_CLOSER" -> {
                double power = parts.length > 1 ? Math.min(2.0, parseNumber(parts[1], ctx, 0.6)) : 0.6;
                for (LivingEntity le : targets) {
                    Vector pull = ctx.owner.getLocation().toVector().subtract(le.getLocation().toVector()).setY(0).normalize();
                    le.setVelocity(pull.multiply(power).setY(0.28));
                }
            }
            case "TELEPORT_BEHIND" -> {
                LivingEntity vic = ctx.victim;
                if (vic != null) {
                    Location vicLoc = vic.getLocation();
                    Location behind = vicLoc.clone().subtract(vicLoc.getDirection().setY(0).normalize().multiply(1.5));
                    behind.setY(vicLoc.getY());
                    if (behind.getBlock().getType().isAir() && behind.getBlock().getRelative(BlockFace.UP).getType().isAir()) {
                        ctx.owner.teleport(behind);
                    }
                }
            }
            case "BOOST", "FLY" -> {
                double pow = Math.min(2.2, (parts.length > 1 ? parseNumber(parts[1], ctx, 12.0) : 12.0) / 14.0);
                ctx.owner.setVelocity(ctx.owner.getLocation().getDirection().multiply(pow).setY(Math.max(0.45, pow * 0.6)));
            }
            case "DROP_HEAD" -> {
                EntityDeathEvent deathEv = ctx.deathEvent;
                LivingEntity vic = ctx.victim;
                if (deathEv != null && vic != null) {
                    ItemStack head = buildHeadDrop(vic);
                    if (head != null) {
                        deathEv.getDrops().add(head);
                    }
                }
            }
            case "CANCEL_USE" -> {
                int ticks = (int) Math.max(20, parts.length > 2 ? parseNumber(parts[2], ctx, 100) : 100);
                for (LivingEntity le : targets) {
                    pearlBlockedUntil.put(le.getUniqueId(), System.currentTimeMillis() + (ticks * 50L));
                }
            }
            case "TAKE_AWAY" -> {
                Material mat = parts.length > 1 ? Material.matchMaterial(parts[1].trim().toUpperCase(Locale.ROOT)) : null;
                int amt = (int) Math.max(1, parts.length > 2 ? parseNumber(parts[2], ctx, 1) : 1);
                if (mat != null) {
                    for (LivingEntity le : targets) {
                        if (le instanceof Player tp) {
                            CustomEnchantManager.consumeVanillaMaterial(tp, mat, amt);
                        }
                    }
                }
            }
            case "REMOVE_RANDOM_ARMOR" -> {
                for (LivingEntity le : targets) {
                    if (le instanceof Player vp) {
                        unequipRandomArmor(vp);
                    }
                }
            }
            case "PUMPKIN" -> {
                long ticks = (long) Math.max(20, parts.length > 1 ? parseNumber(parts[1], ctx, 40) : 40);
                for (LivingEntity le : targets) {
                    if (le instanceof Player vp) {
                        applyTemporaryPumpkin(vp, ticks);
                    }
                }
            }
            case "SHUFFLE_HOTBAR" -> {
                for (LivingEntity le : targets) {
                    if (le instanceof Player vp) {
                        shuffleHotbar(vp);
                    }
                }
            }
            case "STEAL_EXP" -> {
                int amt = (int) Math.max(5, Math.min(200, parts.length > 1 ? parseNumber(parts[1], ctx, 20) : 20));
                ctx.owner.giveExp(amt);
            }
            case "STEAL_MONEY" -> {
                double amt = Math.min(500.0, parts.length > 1 ? parseNumber(parts[1], ctx, 50.0) : 50.0);
                CurrencyDefinition cur = plugin.getEconomyManager().getPrimaryCurrency();
                for (LivingEntity le : targets) {
                    if (le instanceof Player vp && plugin.getEconomyManager().has(vp.getUniqueId(), cur.id(), amt)) {
                        plugin.getEconomyManager().withdraw(vp.getUniqueId(), vp.getName(), cur.id(), amt);
                        plugin.getEconomyManager().deposit(ctx.owner.getUniqueId(), ctx.owner.getName(), cur.id(), amt);
                    }
                }
            }
            case "CONSOLE_COMMAND" -> {
                CurrencyDefinition cur = plugin.getEconomyManager().getPrimaryCurrency();
                plugin.getEconomyManager().deposit(ctx.owner.getUniqueId(), ctx.owner.getName(), cur.id(), 25.0 * level);
                ctx.owner.giveExp(10 * level);
            }
            case "DISABLE_ACTIVATION" -> {
                if (parts.length >= 3) {
                    String targetEnchant = parts[1].trim().toLowerCase(Locale.ROOT);
                    long durMs = (long) Math.max(1, parseNumber(parts[2], ctx, 3)) * 1000L;
                    for (LivingEntity le : targets) {
                        silencedUntil.put(le.getUniqueId() + ":" + targetEnchant, System.currentTimeMillis() + durMs);
                    }
                }
            }
            case "AUTO_REEL" -> {
                PlayerFishEvent fishEv = ctx.fishEvent;
                if (fishEv != null) {
                    FishHook hook = fishEv.getHook();
                    ItemStack caughtLoot = new ItemStack(Material.COD, 1);
                    ctx.owner.getInventory().addItem(caughtLoot);
                    ctx.owner.giveExp(2);
                    hook.remove();
                    ctx.owner.playSound(ctx.owner.getLocation(), Sound.ENTITY_FISHING_BOBBER_RETRIEVE, 0.9f, 1.2f);
                }
            }
            case "BREAK_TREE" -> {
                Block blk = ctx.block;
                if (blk != null && Tag.LOGS.isTagged(blk.getType())) {
                    breakConnectedTree(ctx.owner, blk);
                }
            }
            case "PLANT_SEEDS" -> {
                Block blk = ctx.block;
                if (blk != null) {
                    plantArea3x3(ctx.owner, blk);
                }
            }
            case "GUARD" -> {
                EntityType mobType = EntityType.WOLF;
                if (parts.length > 1) {
                    try {
                        mobType = EntityType.valueOf(parts[1].trim().toUpperCase(Locale.ROOT));
                    } catch (IllegalArgumentException ignored) {
                    }
                }
                spawnTemporaryGuard(ctx.owner, mobType);
            }
            case "KILL" -> {
                LivingEntity vic = ctx.victim;
                Component cname = vic != null ? vic.customName() : null;
                if (vic != null && !(vic instanceof Player)
                        && cname != null
                        && TextUtil.plain(cname).contains("GUARDS")) {
                    vic.setHealth(0.0);
                }
            }
            case "PLAY_SOUND", "PLAY_SOUND_OUTLOUD" -> ctx.owner.playSound(ctx.owner.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.6f, 1.2f);
            case "PARTICLE" -> {
                for (LivingEntity le : targets) {
                    le.getWorld().spawnParticle(Particle.CRIT, le.getLocation().add(0, 1.0, 0), 10, 0.3, 0.3, 0.3, 0.05);
                }
            }
            case "TITLE" -> {
                if (type.getId().equals("phoenix")) {
                    ctx.owner.showTitle(net.kyori.adventure.title.Title.title(
                            TextUtil.parse("<#FFD166><bold>PHOENIX</bold></#FFD166>"),
                            Component.empty()));
                }
            }
            default -> {
            }
        }
    }

    /*
     * Resolves @Victim, @Attacker, @Self, and @Aoe{r=...,t=...} target qualifiers safely.
     */
    private static @NotNull List<LivingEntity> resolveTargets(@NotNull String raw, @NotNull EffectContext ctx) {
        Matcher aoe = AOE_PATTERN.matcher(raw);
        if (aoe.find()) {
            double radius = 5.0;
            String spec = aoe.group(1);
            for (String token : spec.split(",")) {
                String[] kv = token.split("=");
                if (kv.length == 2 && (kv[0].trim().equalsIgnoreCase("r") || kv[0].trim().equalsIgnoreCase("radius"))) {
                    try {
                        radius = Math.min(12.0, Math.max(1.0, Double.parseDouble(kv[1].trim())));
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
            LivingEntity vic = ctx.victim;
            Location center = vic != null ? vic.getLocation() : ctx.owner.getLocation();
            boolean healMode = spec.toLowerCase(Locale.ROOT).contains("undamageable");
            List<LivingEntity> list = new ArrayList<>();
            for (Entity ent : center.getWorld().getNearbyEntities(center, radius, radius, radius)) {
                if (ent instanceof LivingEntity le) {
                    if (healMode && le.equals(ctx.owner)) {
                        list.add(le);
                    } else if (!healMode && !le.equals(ctx.owner)) {
                        list.add(le);
                    }
                }
            }
            return list;
        }
        if (raw.contains("@Self")) {
            return List.of(ctx.owner);
        }
        if (raw.contains("@Attacker")) {
            return ctx.attacker != null ? List.of(ctx.attacker) : List.of(ctx.owner);
        }
        if (raw.contains("@Victim")) {
            return ctx.victim != null ? List.of(ctx.victim) : List.of(ctx.owner);
        }
        return ctx.victim != null ? List.of(ctx.victim) : List.of(ctx.owner);
    }

    /*
     * Strips @Victim / @Attacker / @Self / @Aoe{...} suffixes cleanly before colon splitting.
     */
    private static @NotNull String stripTargetSuffix(@NotNull String line) {
        int idx = line.indexOf('@');
        return idx > 0 ? line.substring(0, idx).trim() : line;
    }

    /*
     * Periodically evaluates armor EFFECT_STATIC, HELD tool effects, REPEATING effects, and Overload max HP.
     */
    private void tickPassiveEnchants() {
        if (!manager.isEnabled()) {
            return;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!player.isOnline() || player.isDead()) {
                continue;
            }
            applyPassiveForPlayer(player);
        }
    }

    /*
     * Applies static armor buffs, Overload Health Boost attributes, and held-tool passive effects.
     */
    private void applyPassiveForPlayer(@NotNull Player player) {
        int maxHealthBoostAmp = -1;
        ItemStack @Nullable [] armorContents = player.getInventory().getArmorContents();
        if (armorContents != null) {
            for (ItemStack armor : armorContents) {
                if (armor == null || armor.getType().isAir()) {
                    continue;
                }
                for (Map.Entry<CustomEnchantType, Integer> e : CustomEnchantData.getEnchants(armor).entrySet()) {
                    CustomEnchantType t = e.getKey();
                    if (!t.hasTrigger("EFFECT_STATIC") && !t.hasTrigger("REPEATING")) {
                        continue;
                    }
                    EnchantLevelSpec spec = t.getLevelSpec(e.getValue());
                    for (String eff : spec.effects()) {
                        if (eff.startsWith("POTION:HEALTH_BOOST")) {
                            String[] p = eff.split(":");
                            int amp = p.length >= 3 ? (int) parseNumber(p[2], null, e.getValue() - 1) : (e.getValue() - 1);
                            maxHealthBoostAmp = Math.max(maxHealthBoostAmp, Math.min(6, amp));
                        } else if (eff.startsWith("POTION:")) {
                            applyPotionFromParts(stripTargetSuffix(eff).split(":"), List.of(player));
                        } else if (eff.startsWith("ADD_HEALTH:") || eff.startsWith("ADD_FOOD:")) {
                            EffectContext ctx = new EffectContext(player, null, player, null, null, null, null, 0);
                            executeSingleEffect(t, e.getValue(), ctx, eff);
                        }
                    }
                }
            }
        }
        updateOverloadModifier(player, maxHealthBoostAmp);

        ItemStack main = player.getInventory().getItemInMainHand();
        if (!main.getType().isAir()) {
            for (Map.Entry<CustomEnchantType, Integer> e : CustomEnchantData.getEnchants(main).entrySet()) {
                if (e.getKey().hasTrigger("HELD")) {
                    for (String eff : e.getKey().getLevelSpec(e.getValue()).effects()) {
                        if (eff.startsWith("POTION:")) {
                            applyPotionFromParts(stripTargetSuffix(eff).split(":"), List.of(player));
                        }
                    }
                }
            }
        }
    }

    /*
     * Updates max HP AttributeModifier safely for Overload and Godly Overload armor enchants.
     */
    private void updateOverloadModifier(@NotNull Player player, int amp) {
        AttributeInstance attr = player.getAttribute(Attribute.MAX_HEALTH);
        if (attr == null) {
            return;
        }
        AttributeModifier existing = attr.getModifier(KEY_OVERLOAD_HP);
        if (amp < 0) {
            if (existing != null) {
                attr.removeModifier(KEY_OVERLOAD_HP);
            }
            return;
        }
        double bonusHp = (amp + 1) * 4.0;
        if (existing != null && Math.abs(existing.getAmount() - bonusHp) < 0.01) {
            return;
        }
        if (existing != null) {
            attr.removeModifier(KEY_OVERLOAD_HP);
        }
        attr.addTransientModifier(new AttributeModifier(KEY_OVERLOAD_HP, bonusHp, AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.ANY));
    }

    /*
     * Removes any active Overload max HP modifier cleanly on quit.
     */
    private void clearOverloadModifier(@NotNull Player player) {
        AttributeInstance attr = player.getAttribute(Attribute.MAX_HEALTH);
        if (attr != null && attr.getModifier(KEY_OVERLOAD_HP) != null) {
            attr.removeModifier(KEY_OVERLOAD_HP);
        }
    }

    /*
     * Temporarily converts nearby surface lava beneath boots to Obsidian and restores it after 3 seconds.
     */
    private void freezeNearbyLava(@NotNull Location loc) {
        Block feet = loc.getBlock();
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                Block below = feet.getRelative(dx, -1, dz);
                if (below.getType() == Material.LAVA && !tempLavaObsidian.contains(below)) {
                    tempLavaObsidian.add(below);
                    below.setType(Material.OBSIDIAN);
                    Location blockLoc = below.getLocation();
                    plugin.getServer().getRegionScheduler().runDelayed(plugin, blockLoc, task -> {
                        Block b = blockLoc.getBlock();
                        tempLavaObsidian.remove(b);
                        if (b.getType() == Material.OBSIDIAN) {
                            b.setType(Material.LAVA);
                        }
                    }, 60L);
                }
            }
        }
    }

    /*
     * Safely fells connected natural tree log blocks up to 64 blocks for Timber axe enchants.
     */
    private void breakConnectedTree(@NotNull Player player, @NotNull Block origin) {
        areaBreakGuard.add(player.getUniqueId());
        try {
            Queue<Block> queue = new ArrayDeque<>();
            Set<Block> visited = new HashSet<>();
            queue.add(origin);
            visited.add(origin);
            int broken = 0;
            while (!queue.isEmpty() && broken < 64) {
                Block cur = queue.poll();
                if (!cur.equals(origin)) {
                    player.breakBlock(cur);
                    broken++;
                }
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dy = 0; dy <= 1; dy++) {
                        for (int dz = -1; dz <= 1; dz++) {
                            Block next = cur.getRelative(dx, dy, dz);
                            if (!visited.contains(next) && Tag.LOGS.isTagged(next.getType())) {
                                visited.add(next);
                                queue.add(next);
                            }
                        }
                    }
                }
            }
        } finally {
            areaBreakGuard.remove(player.getUniqueId());
        }
    }

    /*
     * Plants carried seeds/carrots/potatoes in a 3x3 farmland radius on Hoe right-click (Planter).
     */
    private void plantArea3x3(@NotNull Player player, @NotNull Block center) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                Block soil = center.getRelative(dx, 0, dz);
                if (soil.getType() != Material.FARMLAND) {
                    continue;
                }
                Block above = soil.getRelative(BlockFace.UP);
                if (!above.getType().isAir()) {
                    continue;
                }
                for (Material seedMat : CROP_SEEDS) {
                    if (CustomEnchantManager.consumeVanillaMaterial(player, seedMat, 1)) {
                        Material plantBlock = switch (seedMat) {
                            case CARROT -> Material.CARROTS;
                            case POTATO -> Material.POTATOES;
                            case BEETROOT_SEEDS -> Material.BEETROOTS;
                            default -> Material.WHEAT;
                        };
                        above.setType(plantBlock);
                        break;
                    }
                }
            }
        }
    }

    /*
     * Unequips one random armor piece cleanly into the victim's inventory (or drops safely if full).
     */
    private static void unequipRandomArmor(@NotNull Player victim) {
        PlayerInventory inv = victim.getInventory();
        ItemStack @Nullable [] armor = inv.getArmorContents();
        if (armor == null) {
            return;
        }
        List<Integer> occupied = new ArrayList<>();
        for (int i = 0; i < armor.length; i++) {
            ItemStack piece = armor[i];
            if (piece != null && !piece.getType().isAir()) {
                occupied.add(i);
            }
        }
        if (occupied.isEmpty()) {
            return;
        }
        int slot = occupied.get(ThreadLocalRandom.current().nextInt(occupied.size()));
        ItemStack removed = armor[slot];
        armor[slot] = null;
        inv.setArmorContents(armor);
        Map<Integer, ItemStack> overflow = inv.addItem(removed);
        for (ItemStack drop : overflow.values()) {
            victim.getWorld().dropItemNaturally(victim.getLocation(), drop);
        }
    }

    /*
     * Places a temporary Carved Pumpkin on a victim's head and safely restores their original helmet afterwards.
     */
    private void applyTemporaryPumpkin(@NotNull Player victim, long ticks) {
        UUID uuid = victim.getUniqueId();
        if (savedHelmets.containsKey(uuid)) {
            return;
        }
        ItemStack prev = victim.getInventory().getHelmet();
        savedHelmets.put(uuid, prev.clone());
        victim.getInventory().setHelmet(new ItemStack(Material.CARVED_PUMPKIN));
        victim.getScheduler().runDelayed(plugin, t -> restoreSavedHelmet(victim), null, ticks);
    }

    /*
     * Restores any temporary Halloweenify/Scare helmet safely.
     */
    private void restoreSavedHelmet(@NotNull Player player) {
        ItemStack prev = savedHelmets.remove(player.getUniqueId());
        if (prev != null && player.isOnline()) {
            player.getInventory().setHelmet(prev.getType().isAir() ? null : prev);
        }
    }

    /*
     * Shuffles two random hotbar slots on the target player cleanly.
     */
    private static void shuffleHotbar(@NotNull Player player) {
        PlayerInventory inv = player.getInventory();
        int a = ThreadLocalRandom.current().nextInt(9);
        int b = ThreadLocalRandom.current().nextInt(9);
        if (a != b) {
            ItemStack itemA = inv.getItem(a);
            inv.setItem(a, inv.getItem(b));
            inv.setItem(b, itemA);
        }
    }

    /*
     * Spawns a temporary guarded minion that defends its summoner and despawns after 15 seconds.
     */
    private void spawnTemporaryGuard(@NotNull Player owner, @NotNull EntityType type) {
        Entity ent = owner.getWorld().spawnEntity(owner.getLocation(), type);
        ent.customName(TextUtil.parse("<#48CAE4>" + owner.getName() + " GUARDS</#48CAE4>"));
        ent.setCustomNameVisible(true);
        if (ent instanceof Tameable tame) {
            tame.setOwner(owner);
        }
        ent.getScheduler().runDelayed(plugin, t -> {
            if (ent.isValid()) {
                ent.remove();
            }
        }, null, 300L);
    }

    /*
     * Adjusts durability across a living player's armor pieces cleanly.
     */
    private static void adjustArmorDurability(@NotNull List<LivingEntity> targets, int delta) {
        for (LivingEntity le : targets) {
            if (!(le instanceof Player p)) {
                continue;
            }
            ItemStack @Nullable [] armor = p.getInventory().getArmorContents();
            if (armor == null) {
                continue;
            }
            for (ItemStack piece : armor) {
                if (piece != null && piece.getItemMeta() instanceof org.bukkit.inventory.meta.Damageable dmg) {
                    int maxDur = piece.getType().getMaxDurability();
                    int next = Math.max(0, Math.min(maxDur - 1, dmg.getDamage() - delta));
                    dmg.setDamage(next);
                    piece.setItemMeta(dmg);
                }
            }
            p.getInventory().setArmorContents(armor);
        }
    }

    /*
     * Applies a PotionEffect safely from AE POTION:NAME:AMP[:TICKS] segments.
     */
    private static void applyPotionFromParts(@NotNull String[] parts, @NotNull List<LivingEntity> targets) {
        if (parts.length < 2) {
            return;
        }
        PotionEffectType pt = resolvePotionType(parts[1]);
        if (pt == null) {
            return;
        }
        int amp = parts.length >= 3 ? (int) Math.max(0, Math.min(4, parseNumber(parts[2], null, 0))) : 0;
        int ticks = parts.length >= 4 ? (int) Math.max(40, Math.min(600, parseNumber(parts[3], null, 100))) : 100;
        PotionEffect effect = new PotionEffect(pt, ticks, amp, true, false, true);
        for (LivingEntity le : targets) {
            le.addPotionEffect(effect);
        }
    }

    /*
     * Resolves legacy Bukkit/AE and modern Paper PotionEffectType names cleanly.
     */
    private static @Nullable PotionEffectType resolvePotionType(@NotNull String raw) {
        String key = raw.trim().toUpperCase(Locale.ROOT);
        String mapped = LEGACY_POTIONS.getOrDefault(key, key).toLowerCase(Locale.ROOT);
        return Registry.POTION_EFFECT_TYPE.get(NamespacedKey.minecraft(mapped));
    }

    /*
     * Updates attacker combo hit count cleanly.
     */
    private void updateCombo(@NotNull Player attacker, @NotNull LivingEntity victim) {
        UUID atkId = attacker.getUniqueId();
        UUID prev = lastAttackedTarget.put(atkId, victim.getUniqueId());
        if (victim.getUniqueId().equals(prev)) {
            attackCombo.merge(atkId, 1, Integer::sum);
        } else {
            attackCombo.put(atkId, 1);
        }
    }

    /*
     * Evaluates all random range expressions such as <random number>5-10</random number>.
     */
    private static @NotNull String resolveRandomTags(@NotNull String input) {
        Matcher m = RANDOM_NUM_PATTERN.matcher(input);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            int min = Integer.parseInt(m.group(1));
            int max = Integer.parseInt(m.group(2));
            int lo = Math.min(min, max);
            int hi = Math.max(min, max);
            int rolled = lo == hi ? lo : ThreadLocalRandom.current().nextInt(lo, hi + 1);
            m.appendReplacement(sb, String.valueOf(rolled));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    /*
     * Parses numeric AE parameters including %damage% variable fallbacks safely.
     */
    private static double parseNumber(@NotNull String raw, @Nullable EffectContext ctx, double fallback) {
        String clean = raw.replace("<math>", "").replace("</math>", "").trim();
        if (clean.contains("%damage%") && ctx != null) {
            clean = clean.replace("%damage%", String.valueOf(ctx.baseDamage));
            if (clean.contains("/")) {
                String[] parts = clean.split("/");
                try {
                    return Double.parseDouble(parts[0].trim()) / Math.max(1.0, Double.parseDouble(parts[1].trim()));
                } catch (NumberFormatException ignored) {
                    return fallback;
                }
            }
        }
        try {
            return Double.parseDouble(clean);
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    /*
     * Evaluates simple numeric comparison clauses from AE condition syntax.
     */
    private static boolean compareNumber(double lhs, @NotNull String clause) {
        String c = clause.trim();
        try {
            if (c.startsWith(">=")) {
                return lhs >= Double.parseDouble(c.substring(2).trim());
            }
            if (c.startsWith("<=")) {
                return lhs <= Double.parseDouble(c.substring(2).trim());
            }
            if (c.startsWith("!=")) {
                return lhs != Double.parseDouble(c.substring(2).trim());
            }
            if (c.startsWith(">")) {
                return lhs > Double.parseDouble(c.substring(1).trim());
            }
            if (c.startsWith("<")) {
                return lhs < Double.parseDouble(c.substring(1).trim());
            }
            if (c.startsWith("=")) {
                return lhs == Double.parseDouble(c.substring(1).trim());
            }
        } catch (NumberFormatException ignored) {
        }
        return false;
    }

    /*
     * Reads serialized Custom Enchantments stored on launched projectiles.
     */
    private static @NotNull Map<CustomEnchantType, Integer> readProjectileEnchants(@NotNull Projectile proj) {
        String raw = proj.getPersistentDataContainer().get(KEY_PROJ_ENCHANTS, PersistentDataType.STRING);
        if (raw == null || raw.isBlank()) {
            return Map.of();
        }
        Map<CustomEnchantType, Integer> out = new LinkedHashMap<>();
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
     * Reads serialized weapon upgrade bonus damage percentage stored on launched projectiles.
     */
    private static int readProjectileUpgradeBonus(@NotNull Projectile proj) {
        Integer bonus = proj.getPersistentDataContainer().get(KEY_PROJ_UPGRADE_BONUS, PersistentDataType.INTEGER);
        return bonus != null ? Math.max(0, bonus) : 0;
    }

    /*
     * Stamps Custom Enchantments and weapon upgrade bonus damage onto projectile PDC on launch.
     */
    private static void stampProjectile(@NotNull Entity projectile, @Nullable ItemStack weapon) {
        if (weapon == null) {
            return;
        }
        int upgradeBonusPct = CustomEnchantData.getWeaponDamageBonusPercent(weapon);
        if (upgradeBonusPct > 0) {
            projectile.getPersistentDataContainer().set(KEY_PROJ_UPGRADE_BONUS, PersistentDataType.INTEGER, upgradeBonusPct);
        }
        Map<CustomEnchantType, Integer> enchants = CustomEnchantData.getEnchants(weapon);
        if (enchants.isEmpty()) {
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<CustomEnchantType, Integer> e : enchants.entrySet()) {
            if (!sb.isEmpty()) {
                sb.append(';');
            }
            sb.append(e.getKey().getId()).append(':').append(e.getValue());
        }
        projectile.getPersistentDataContainer().set(KEY_PROJ_ENCHANTS, PersistentDataType.STRING, sb.toString());
    }

    /*
     * Safely resolves an entity's effective maximum health.
     */
    private static double getMaxHealth(@NotNull LivingEntity entity) {
        AttributeInstance attr = entity.getAttribute(Attribute.MAX_HEALTH);
        return attr != null ? attr.getValue() : 20.0;
    }

    /*
     * Builds a dropped player or mob head ItemStack for Decapitation and Headless kills.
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
