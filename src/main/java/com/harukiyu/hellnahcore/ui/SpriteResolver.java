package com.harukiyu.hellnahcore.ui;

import com.harukiyu.hellnahcore.hook.ClientVersionHook;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.object.ObjectContents;
import net.kyori.adventure.text.object.PlayerHeadObjectContents;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/*
 * Resolves vanilla Minecraft item and block textures into Adventure Sprite ObjectComponents
 * for Paper Native Dialog API buttons without requiring external resource packs.
 */
public final class SpriteResolver {

    private static final Map<Material, Component> SPRITE_CACHE = new EnumMap<>(Material.class);
    private static final Map<Material, Component> LEGACY_SPRITE_CACHE = new EnumMap<>(Material.class);
    private static final Map<String, Component> CUSTOM_HEAD_CACHE = new ConcurrentHashMap<>();
    private static final Key ATLAS_BLOCKS = Key.key("minecraft", "blocks");
    private static final Key ATLAS_ITEMS = Key.key("minecraft", "items");

    /*
     * Atlas and sprite key pair for Adventure ObjectContents rendering.
     */
    public record TargetSprite(@NotNull Key atlas, @NotNull Key sprite) {
    }

    private static final Map<String, TargetSprite> SPRITE_OVERRIDES = Map.ofEntries(
            Map.entry("GRASS_BLOCK", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/grass_block_side"))),
            Map.entry("PODZOL", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/podzol_side"))),
            Map.entry("MYCELIUM", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/mycelium_side"))),
            Map.entry("CRAFTING_TABLE", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/crafting_table_front"))),
            Map.entry("FURNACE", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/furnace_front"))),
            Map.entry("BLAST_FURNACE", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/blast_furnace_front"))),
            Map.entry("SMOKER", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/smoker_front"))),
            Map.entry("SMITHING_TABLE", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/smithing_table_front"))),
            Map.entry("FLETCHING_TABLE", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/fletching_table_front"))),
            Map.entry("CARTOGRAPHY_TABLE", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/cartography_table_top"))),
            Map.entry("LOOM", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/loom_front"))),
            Map.entry("STONECUTTER", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/stonecutter_side"))),
            Map.entry("BARREL", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/barrel_side"))),
            Map.entry("ENCHANTING_TABLE", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/enchanting_table_top"))),
            Map.entry("BEACON", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/beacon"))),
            Map.entry("ANVIL", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/anvil"))),
            Map.entry("GRINDSTONE", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/grindstone_side"))),
            Map.entry("OAK_STAIRS", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/oak_planks"))),
            Map.entry("PISTON", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/piston_side"))),
            Map.entry("STICKY_PISTON", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/piston_top_sticky"))),
            Map.entry("DISPENSER", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/dispenser_front"))),
            Map.entry("DROPPER", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/dropper_front"))),
            Map.entry("OBSERVER", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/observer_front"))),
            Map.entry("QUARTZ_BLOCK", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/quartz_block_side"))),
            Map.entry("PUMPKIN", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/pumpkin_side"))),
            Map.entry("MELON", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/melon_side"))),
            Map.entry("CACTUS", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/cactus_side"))),
            Map.entry("ANCIENT_DEBRIS", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/ancient_debris_side"))),
            Map.entry("BASALT", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/basalt_side"))),
            Map.entry("HAY_BLOCK", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/hay_block_side"))),
            Map.entry("BONE_BLOCK", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/bone_block_side"))),
            Map.entry("DRIED_KELP_BLOCK", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/dried_kelp_side"))),
            Map.entry("TNT", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/tnt_side"))),
            Map.entry("JUKEBOX", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/jukebox_side"))),
            Map.entry("LODESTONE", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/lodestone_side"))),
            Map.entry("TARGET", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/target_side"))),
            Map.entry("SCULK_SENSOR", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/sculk_sensor_side"))),
            Map.entry("CALIBRATED_SCULK_SENSOR", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/calibrated_sculk_sensor_top"))),
            Map.entry("POINTED_DRIPSTONE", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/pointed_dripstone_down_tip"))),
            Map.entry("COMPASS", new TargetSprite(ATLAS_ITEMS, Key.key("minecraft", "item/compass_00"))),
            Map.entry("CLOCK", new TargetSprite(ATLAS_ITEMS, Key.key("minecraft", "item/clock_00"))),
            Map.entry("RECOVERY_COMPASS", new TargetSprite(ATLAS_ITEMS, Key.key("minecraft", "item/recovery_compass_00"))),
            Map.entry("CROSSBOW", new TargetSprite(ATLAS_ITEMS, Key.key("minecraft", "item/crossbow_standby"))),
            Map.entry("SHIELD", new TargetSprite(ATLAS_ITEMS, Key.key("minecraft", "item/iron_chestplate"))),
            Map.entry("WITHER_SKELETON_SKULL", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/wither_rose"))),
            Map.entry("CHEST", new TargetSprite(ATLAS_ITEMS, Key.key("minecraft", "item/chest_minecart"))),
            Map.entry("ENDER_CHEST", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/obsidian"))),
            Map.entry("TORCH", new TargetSprite(ATLAS_BLOCKS, Key.key("minecraft", "block/torch"))),
            Map.entry("GOLDEN_APPLE", new TargetSprite(ATLAS_ITEMS, Key.key("minecraft", "item/golden_apple"))),
            Map.entry("ENCHANTED_GOLDEN_APPLE", new TargetSprite(ATLAS_ITEMS, Key.key("minecraft", "item/golden_apple")))
    );

    private static final Set<String> ITEM_ATLAS_ITEMS = Set.of(
            "REDSTONE", "REPEATER", "COMPARATOR", "LEVER", "STRING", "HOPPER",
            "CAULDRON", "BREWING_STAND", "ITEM_FRAME", "GLOW_ITEM_FRAME", "PAINTING",
            "ARMOR_STAND", "CAMPFIRE", "SOUL_CAMPFIRE", "LANTERN", "SOUL_LANTERN",
            "CHAIN", "END_CRYSTAL", "FLOWER_POT", "SUGAR_CANE", "KELP", "BAMBOO",
            "BELL", "BARRIER", "SPYGLASS", "LIGHTNING_ROD", "BRUSH", "BUNDLE",
            "WHEAT", "NETHER_WART", "CARROT", "POTATO", "BEETROOT", "COCOA_BEANS",
            "SWEET_BERRIES", "GLOW_BERRIES", "SEA_PICKLE", "MANGROVE_PROPAGULE",
            "WHEAT_SEEDS", "BEETROOT_SEEDS", "PUMPKIN_SEEDS", "MELON_SEEDS",
            "TORCHFLOWER_SEEDS", "PITCHER_POD"
    );

    private static final Map<Material, Component> HEAD_COMPONENTS = new EnumMap<>(Material.class);

    static {
        registerHead(Material.CHEST, "758305e527fcf08525fdff07e4cd6e79774acdd426cc27327d45df8a5ff86419");
        registerHead(Material.ENDER_CHEST, "87acb8b99d478ba35053e9f212acb5c55cc144840468fd0242b39f5bd75acb41");
        registerHead(Material.PLAYER_HEAD, "d5c4ee5ce20aed9e33e866c66caa37178606234b3721084bf01d13320fb2eb3f");
    }

    /*
     * Prevents instantiation of utility class.
     */
    private SpriteResolver() {
    }

    /*
     * Registers a vanilla skin hash as a PlayerHead ObjectComponent for block-entity icons.
     */
    private static void registerHead(@NotNull Material material, @NotNull String hash) {
        try {
            String json = "{\"textures\":{\"SKIN\":{\"url\":\"http://textures.minecraft.net/texture/" + hash + "\"}}}";
            String b64 = Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
            HEAD_COMPONENTS.put(material, Component.object(
                    ObjectContents.playerHead()
                            .profileProperty(PlayerHeadObjectContents.property("textures", b64))
                            .hat(true)
                            .build()
            ));
        } catch (Throwable ignored) {
        }
    }

    /*
     * Renders a vanilla item or block sprite Component for a given player and material.
     */
    public static @NotNull Component renderItemSprite(@Nullable Player player, @Nullable Material material) {
        if (material == null || material.isAir()) {
            return Component.empty();
        }
        if (ClientVersionHook.isUltraLegacyClient(player)
                && (material == Material.CHEST || material == Material.ENDER_CHEST)) {
            return Component.text("[]", NamedTextColor.GOLD);
        }
        Component head = HEAD_COMPONENTS.get(material);
        if (head != null) {
            return head;
        }
        if (ClientVersionHook.isLegacyClient(player)) {
            Material fallback = getLegacyFallbackMaterial(material);
            synchronized (LEGACY_SPRITE_CACHE) {
                return LEGACY_SPRITE_CACHE.computeIfAbsent(fallback, SpriteResolver::renderUncached);
            }
        }
        synchronized (SPRITE_CACHE) {
            return SPRITE_CACHE.computeIfAbsent(material, SpriteResolver::renderUncached);
        }
    }

    /*
     * Renders a live player head ObjectComponent for Java clients on scoreboards and dialogs.
     */
    public static @NotNull Component renderPlayerHead(@NotNull Player player) {
        try {
            PlayerHeadObjectContents.Builder builder = ObjectContents.playerHead()
                    .id(player.getUniqueId())
                    .name(player.getName())
                    .hat(true);
            for (com.destroystokyo.paper.profile.ProfileProperty prop : player.getPlayerProfile().getProperties()) {
                if ("textures".equals(prop.getName())) {
                    builder.profileProperty(PlayerHeadObjectContents.property("textures", prop.getValue()));
                    break;
                }
            }
            return Component.object(builder.build());
        } catch (Throwable ignored) {
            return Component.empty();
        }
    }

    /*
     * Renders a player head ObjectComponent for either an online or offline member UUID and username.
     */
    public static @NotNull Component renderPlayerHead(@NotNull UUID uuid, @NotNull String name) {
        Player online = Bukkit.getPlayer(uuid);
        if (online != null) {
            return renderPlayerHead(online);
        }
        try {
            return Component.object(ObjectContents.playerHead()
                    .id(uuid)
                    .name(name)
                    .hat(true)
                    .build());
        } catch (Throwable ignored) {
            Component fallback = HEAD_COMPONENTS.get(Material.PLAYER_HEAD);
            return fallback != null ? fallback : Component.empty();
        }
    }

    /*
     * Renders a custom Base64 player head texture as an ObjectComponent, falling back to a vanilla sprite if unavailable.
     */
    public static @NotNull Component renderTextureHead(@Nullable Player player,
                                                       @Nullable String base64Texture,
                                                       @Nullable Material fallback) {
        if (base64Texture == null || base64Texture.isBlank() || ClientVersionHook.isUltraLegacyClient(player)) {
            return renderItemSprite(player, fallback);
        }
        try {
            return CUSTOM_HEAD_CACHE.computeIfAbsent(base64Texture, tex -> Component.object(
                    ObjectContents.playerHead()
                            .profileProperty(PlayerHeadObjectContents.property("textures", tex))
                            .hat(true)
                            .build()
            ));
        } catch (Throwable ignored) {
            return renderItemSprite(player, fallback);
        }
    }

    /*
     * Builds a composite ActionButton label with a custom player head texture (or fallback sprite) followed by a space and text.
     */
    public static @NotNull Component createHeadButtonLabel(@Nullable Player player,
                                                           @Nullable String base64Texture,
                                                           @Nullable Material fallback,
                                                           @NotNull Component text) {
        Component icon = renderTextureHead(player, base64Texture, fallback);
        if (icon.equals(Component.empty())) {
            return text;
        }
        return icon.append(Component.space()).append(text);
    }

    /*
     * Builds a composite ActionButton label with a vanilla sprite followed by a space and text.
     */
    public static @NotNull Component createButtonLabel(@Nullable Player player,
                                                       @Nullable Material material,
                                                       @NotNull Component text) {
        if (material == null || material.isAir()) {
            return text;
        }
        return renderItemSprite(player, material).append(Component.space()).append(text);
    }

    /*
     * Formats a Bukkit Material enum name into clean Title Case text.
     */
    public static @NotNull String formatMaterialName(@NotNull Material material) {
        String[] words = material.name().toLowerCase(Locale.ROOT).split("_");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < words.length; i++) {
            if (i > 0) {
                sb.append(' ');
            }
            if (!words[i].isEmpty()) {
                sb.append(Character.toUpperCase(words[i].charAt(0))).append(words[i].substring(1));
            }
        }
        return sb.toString();
    }

    /*
     * Creates an Adventure sprite ObjectComponent for a resolved Material target.
     */
    private static @NotNull Component renderUncached(@NotNull Material material) {
        TargetSprite target = resolveTargetSprite(material);
        return Component.object(ObjectContents.sprite(target.atlas(), target.sprite()));
    }

    /*
     * Substitutes bed materials with matching wool for legacy clients lacking bed head sprites.
     */
    private static @NotNull Material getLegacyFallbackMaterial(@NotNull Material material) {
        String name = material.name();
        if (name.endsWith("_BED")) {
            Material wool = Material.matchMaterial(name.replace("_BED", "_WOOL"));
            return wool != null ? wool : Material.RED_WOOL;
        }
        return material;
    }

    /*
     * Determines the Minecraft texture atlas and sprite path for a given Material.
     */
    public static @NotNull TargetSprite resolveTargetSprite(@NotNull Material material) {
        String name = material.name();
        if (SPRITE_OVERRIDES.containsKey(name)) {
            return SPRITE_OVERRIDES.get(name);
        }
        String matKey = material.getKey().getKey();
        String ns = material.getKey().getNamespace();

        if (name.endsWith("_HELMET") || name.endsWith("_CHESTPLATE") || name.endsWith("_LEGGINGS")
                || name.endsWith("_BOOTS") || name.endsWith("_SWORD") || name.endsWith("_PICKAXE")
                || name.endsWith("_AXE") || name.endsWith("_SHOVEL") || name.endsWith("_HOE")
                || name.equals("BOW") || name.equals("TRIDENT") || name.equals("MACE")
                || name.equals("FISHING_ROD") || name.equals("SHEARS") || name.equals("FLINT_AND_STEEL")
                || name.endsWith("_DOOR") || name.endsWith("_SIGN") || ITEM_ATLAS_ITEMS.contains(name)) {
            return new TargetSprite(ATLAS_ITEMS, Key.key(ns, "item/" + matKey));
        }
        if (name.endsWith("_BED")) {
            return new TargetSprite(ATLAS_BLOCKS, Key.key(ns, "block/" + matKey + "_head_up"));
        }
        if (name.endsWith("_BANNER")) {
            return new TargetSprite(ATLAS_ITEMS, Key.key("minecraft", "item/globe_banner_pattern"));
        }
        if (material.isBlock()) {
            return new TargetSprite(ATLAS_BLOCKS, Key.key(ns, "block/" + matKey));
        }
        return new TargetSprite(ATLAS_ITEMS, Key.key(ns, "item/" + matKey));
    }
}
