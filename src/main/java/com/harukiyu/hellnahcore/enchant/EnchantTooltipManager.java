package com.harukiyu.hellnahcore.enchant;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerCommon;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientCreativeInventoryAction;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetCursorItem;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetPlayerInventory;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetSlot;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerWindowItems;
import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.hook.BedrockColorUtil;
import com.harukiyu.hellnahcore.hook.BedrockFormHook;
import com.harukiyu.hellnahcore.util.TextUtil;
import io.github.retrooper.packetevents.util.SpigotConversionUtil;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.TooltipDisplay;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.GameMode;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Level;

/*
 * PacketEvents 2.15.1 virtual tooltip injector for upgraded equipment (+0..+10),
 * Custom Enchantments, Enchantment Books, and Protection Charms.
 * Runs at NORMAL priority so WorthDisplayManager (HIGH priority) cleanly appends Worth: at the bottom.
 */
public final class EnchantTooltipManager {

    private static final String MARKER_QUOTA_EN = "Enchant Quota:";
    private static final String MARKER_QUOTA_ID = "Kuota Enchant:";
    private static final String MARKER_BOOK_EN = "Drag & drop onto equipment";
    private static final String MARKER_BOOK_ID = "Drag & drop ke peralatan";
    private static final String MARKER_LEGACY_BOOK_EN = "100% Success Rate";
    private static final String MARKER_LEGACY_BOOK_ID = "100% Berhasil Dipasang";
    private static final String MARKER_CHARM_EN = "Single-use forge protection";
    private static final String MARKER_CHARM_ID = "Pelindung tempa sekali pakai";

    private final HellnahCore plugin;
    private @Nullable PacketListenerCommon listener;
    private boolean hooked = false;

    /*
     * Initializes the PacketEvents 2.15.1 virtual enchant tooltip listener.
     */
    public EnchantTooltipManager(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
        registerPacketListener();
    }

    /*
     * Registers outgoing/incoming PacketEvents listeners at NORMAL priority.
     */
    private void registerPacketListener() {
        if (!org.bukkit.Bukkit.getPluginManager().isPluginEnabled("packetevents")) {
            return;
        }
        try {
            if (PacketEvents.getAPI() == null) {
                return;
            }
            PacketListenerAbstract adapter = new PacketListenerAbstract(PacketListenerPriority.NORMAL) {
                @Override
                public void onPacketSend(PacketSendEvent event) {
                    handlePacketSend(event);
                }

                @Override
                public void onPacketReceive(PacketReceiveEvent event) {
                    handlePacketReceive(event);
                }
            };
            this.listener = PacketEvents.getAPI().getEventManager().registerListener(adapter);
            this.hooked = true;
            plugin.getLogger().info("Hooked into PacketEvents 2.15.1 for Custom Enchantment & Weapon Upgrade virtual lore.");
        } catch (Throwable ex) {
            plugin.getLogger().log(Level.WARNING, "PacketEvents enchant tooltip hook skipped: {0}", ex.getMessage());
        }
    }

    /*
     * Returns whether PacketEvents virtual enchant tooltip rendering is active.
     */
    public boolean isHooked() {
        return hooked;
    }

    /*
     * Unregisters the PacketEvents listener cleanly on plugin shutdown.
     */
    public void shutdown() {
        if (hooked && listener != null) {
            try {
                PacketEvents.getAPI().getEventManager().unregisterListener(listener);
            } catch (Throwable ignored) {
            }
            listener = null;
            hooked = false;
        }
    }

    /*
     * Intercepts SET_SLOT and WINDOW_ITEMS packets to inject virtual weapon, book, and charm tooltips.
     */
    private void handlePacketSend(@NotNull PacketSendEvent event) {
        if (!plugin.getCustomEnchantManager().isEnabled()) {
            return;
        }
        Object rawPlayer = event.getPlayer();
        if (!(rawPlayer instanceof Player player)) {
            return;
        }
        if (player.getGameMode() == GameMode.CREATIVE) {
            return;
        }

        if (event.getPacketType() == PacketType.Play.Server.SET_SLOT) {
            WrapperPlayServerSetSlot packet = new WrapperPlayServerSetSlot(event);
            if (packet.getWindowId() == 0 && packet.getSlot() == 0) {
                return;
            }
            com.github.retrooper.packetevents.protocol.item.ItemStack peItem = packet.getItem();
            com.github.retrooper.packetevents.protocol.item.ItemStack modified = processItem(player, peItem);
            if (modified != null) {
                packet.setItem(modified);
                event.markForReEncode(true);
            }
        } else if (event.getPacketType() == PacketType.Play.Server.WINDOW_ITEMS) {
            WrapperPlayServerWindowItems packet = new WrapperPlayServerWindowItems(event);
            List<com.github.retrooper.packetevents.protocol.item.ItemStack> items = packet.getItems();
            int windowId = packet.getWindowId();
            boolean changed = false;
            if (items != null && !items.isEmpty()) {
                for (int i = 0; i < items.size(); i++) {
                    if (windowId == 0 && i == 0) {
                        continue;
                    }
                    com.github.retrooper.packetevents.protocol.item.ItemStack modified = processItem(player, items.get(i));
                    if (modified != null) {
                        items.set(i, modified);
                        changed = true;
                    }
                }
                if (changed) {
                    packet.setItems(items);
                }
            }
            Optional<com.github.retrooper.packetevents.protocol.item.ItemStack> carried = packet.getCarriedItem();
            if (carried.isPresent()) {
                com.github.retrooper.packetevents.protocol.item.ItemStack modifiedCarried = processItem(player, carried.get());
                if (modifiedCarried != null) {
                    packet.setCarriedItem(modifiedCarried);
                    changed = true;
                }
            }
            if (changed) {
                event.markForReEncode(true);
            }
        } else if (event.getPacketType() == PacketType.Play.Server.SET_PLAYER_INVENTORY) {
            WrapperPlayServerSetPlayerInventory packet = new WrapperPlayServerSetPlayerInventory(event);
            com.github.retrooper.packetevents.protocol.item.ItemStack modified = processItem(player, packet.getStack());
            if (modified != null) {
                packet.setStack(modified);
                event.markForReEncode(true);
            }
        } else if (event.getPacketType() == PacketType.Play.Server.SET_CURSOR_ITEM) {
            WrapperPlayServerSetCursorItem packet = new WrapperPlayServerSetCursorItem(event);
            com.github.retrooper.packetevents.protocol.item.ItemStack modified = processItem(player, packet.getStack());
            if (modified != null) {
                packet.setStack(modified);
                event.markForReEncode(true);
            }
        }
    }

    /*
     * Strips virtual lore on Creative inventory actions so packet-injected lines never persist to NBT.
     */
    private void handlePacketReceive(@NotNull PacketReceiveEvent event) {
        if (event.getPacketType() != PacketType.Play.Client.CREATIVE_INVENTORY_ACTION) {
            return;
        }
        WrapperPlayClientCreativeInventoryAction packet = new WrapperPlayClientCreativeInventoryAction(event);
        com.github.retrooper.packetevents.protocol.item.ItemStack peItem = packet.getItemStack();
        if (peItem == null || peItem.isEmpty()) {
            return;
        }
        ItemStack bukkit = SpigotConversionUtil.toBukkitItemStack(peItem);
        if (!bukkit.hasItemMeta()) {
            return;
        }
        if (CustomEnchantData.isSpecialEnchantItem(bukkit)) {
            ItemMeta meta = bukkit.getItemMeta();
            if (meta != null && meta.hasLore()) {
                meta.lore(null);
                bukkit.setItemMeta(meta);
                packet.setItemStack(SpigotConversionUtil.fromBukkitItemStack(bukkit));
                event.markForReEncode(true);
            }
            return;
        }
        if (CustomEnchantData.hasWeaponOrEnchantData(bukkit)) {
            ItemMeta meta = bukkit.getItemMeta();
            if (meta != null && meta.hasLore()) {
                List<Component> lore = meta.lore();
                if (lore != null && containsVirtualMarker(lore)) {
                    meta.lore(null);
                    meta.removeItemFlags(ItemFlag.HIDE_ENCHANTS);
                    bukkit.setItemMeta(meta);
                    packet.setItemStack(SpigotConversionUtil.fromBukkitItemStack(bukkit));
                    event.markForReEncode(true);
                }
            }
        }
    }

    /*
     * Applies virtual client-side lore if the packet ItemStack is a Book, Charm, or upgraded equipment.
     */
    private @Nullable com.github.retrooper.packetevents.protocol.item.ItemStack processItem(
            @NotNull Player player,
            @Nullable com.github.retrooper.packetevents.protocol.item.ItemStack peItem) {
        if (peItem == null || peItem.isEmpty()) {
            return null;
        }
        ItemStack bukkit = SpigotConversionUtil.toBukkitItemStack(peItem);
        if (bukkit.getType().isAir()) {
            return null;
        }

        CustomEnchantData.EnchantBookPayload book = CustomEnchantData.getEnchantBook(bukkit);
        if (book != null) {
            ItemStack copy = bukkit.clone();
            applyBookLore(copy, book, player);
            return SpigotConversionUtil.fromBukkitItemStack(copy);
        }

        EnchantGroup randomGroup = CustomEnchantData.getRandomBookGroup(bukkit);
        if (randomGroup != null) {
            ItemStack copy = bukkit.clone();
            applyRandomBookLore(copy, randomGroup, player);
            return SpigotConversionUtil.fromBukkitItemStack(copy);
        }

        if (CustomEnchantData.isProtectionCharm(bukkit)) {
            ItemStack copy = bukkit.clone();
            applyCharmLore(copy, player);
            return SpigotConversionUtil.fromBukkitItemStack(copy);
        }

        if (EnchantTargetCategory.isUpgradeableItem(bukkit.getType())
                && CustomEnchantData.hasWeaponOrEnchantData(bukkit)) {
            ItemStack copy = bukkit.clone();
            applyWeaponLore(copy, player);
            return SpigotConversionUtil.fromBukkitItemStack(copy);
        }
        return null;
    }

    /*
     * Renders virtual 100%-apply Enchantment Book lore matching the player's language and platform.
     */
    public void applyBookLore(@NotNull ItemStack item,
                              @NotNull CustomEnchantData.EnchantBookPayload book,
                              @NotNull Player player) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return;
        }
        boolean id = isIndonesian(player);
        boolean bedrock = BedrockFormHook.isBedrockPlayer(player);
        CustomEnchantType type = book.type();

        String title = type.getGroup().getColorTag()
                + type.getDisplayName() + " " + CustomEnchantData.toRoman(book.level())
                + type.getGroup().getColorCloseTag();
        Component nameComp = noItalic(TextUtil.parse(title));
        meta.displayName(bedrock ? BedrockColorUtil.sanitizeChatComponentForBedrock(nameComp) : nameComp);

        List<Component> lore = new ArrayList<>();
        String tierLine = "<gray>Tier: " + type.getGroup().getColorTag() + type.getGroup().getDisplayName()
                + type.getGroup().getColorCloseTag() + "</gray>";
        String targetLine = "<gray>Target: "
                + "<#48CAE4>" + type.getTargetLabel(id) + "</#48CAE4></gray>";

        lore.add(cleanLine(tierLine, bedrock));
        lore.add(cleanLine(targetLine, bedrock));
        lore.add(Component.empty());

        for (String wrapped : wrapLines(type.getDescription(id), 34)) {
            lore.add(cleanLine("<gray>" + TextUtil.escape(wrapped) + "</gray>", bedrock));
        }
        lore.add(Component.empty());

        String instr = bedrock
                ? (id ? "<gray><i>Seret & tempelkan ke peralatan untuk memasang.</i></gray>"
                : "<gray><i>Drag & drop onto equipment to apply.</i></gray>")
                : (id ? "<gray><i>Drag & drop ke peralatan untuk memasang.</i></gray>"
                : "<gray><i>Drag & drop onto equipment to apply.</i></gray>");
        Component instrComp = noItalic(TextUtil.parse(instr));
        lore.add(bedrock ? BedrockColorUtil.sanitizeChatComponentForBedrock(instrComp) : instrComp);

        meta.lore(lore);
        item.setItemMeta(meta);
    }

    /*
     * Renders virtual Random Enchantment Book (colored Firework Star) lore localized for Java or Bedrock.
     */
    public void applyRandomBookLore(@NotNull ItemStack item, @NotNull EnchantGroup group, @NotNull Player player) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return;
        }
        boolean id = isIndonesian(player);
        boolean bedrock = BedrockFormHook.isBedrockPlayer(player);

        String title = id
                ? group.getColorTag() + "<bold>Random Book " + group.getDisplayName() + "</bold>" + group.getColorCloseTag() + " <gray>(Klik Kanan)</gray>"
                : group.getColorTag() + "<bold>" + group.getDisplayName() + " Random Book</bold>" + group.getColorCloseTag() + " <gray>(Right Click)</gray>";
        Component nameComp = noItalic(TextUtil.parse(title));
        meta.displayName(bedrock ? BedrockColorUtil.sanitizeChatComponentForBedrock(nameComp) : nameComp);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);

        List<Component> lore = new ArrayList<>();
        lore.add(cleanLine("<gray>Tier: " + group.getColorTag() + group.getDisplayName() + group.getColorCloseTag() + "</gray>", bedrock));
        lore.add(Component.empty());
        if (id) {
            lore.add(cleanLine("<gray>Klik kanan saat dipegang untuk membuka</gray>", bedrock));
            lore.add(cleanLine("<gray>Buku Enchant " + group.getColorTag() + group.getDisplayName() + group.getColorCloseTag() + " secara acak.</gray>", bedrock));
        } else {
            lore.add(cleanLine("<gray>Right-click while holding to reveal</gray>", bedrock));
            lore.add(cleanLine("<gray>a random " + group.getColorTag() + group.getDisplayName() + group.getColorCloseTag() + " Enchantment Book.</gray>", bedrock));
        }

        meta.lore(lore);
        item.setItemMeta(meta);
        item.setData(DataComponentTypes.TOOLTIP_DISPLAY,
                TooltipDisplay.tooltipDisplay().addHiddenComponents(DataComponentTypes.FIREWORK_EXPLOSION).build());
    }

    /*
     * Renders virtual Forge Protection Charm lore localized for Java or Bedrock.
     */
    public void applyCharmLore(@NotNull ItemStack item, @NotNull Player player) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return;
        }
        boolean id = isIndonesian(player);
        boolean bedrock = BedrockFormHook.isBedrockPlayer(player);

        Component nameComp = noItalic(TextUtil.parse("<#FFD166><bold>Protection Charm</bold></#FFD166>"));
        meta.displayName(bedrock ? BedrockColorUtil.sanitizeChatComponentForBedrock(nameComp) : nameComp);

        List<Component> lore = new ArrayList<>();
        if (id) {
            lore.add(cleanLine("<gray>Pelindung tempa sekali pakai.</gray>", bedrock));
            lore.add(cleanLine("<gray>Mencegah item pecah atau turun</gray>", bedrock));
            lore.add(cleanLine("<gray>level saat gagal upgrade (+4 s/d +10).</gray>", bedrock));
            lore.add(Component.empty());
            lore.add(cleanLine("<#FFD166>Simpan di inventaris saat menempa.</#FFD166>", bedrock));
        } else {
            lore.add(cleanLine("<gray>Single-use forge protection charm.</gray>", bedrock));
            lore.add(cleanLine("<gray>Prevents shattering or downgrading</gray>", bedrock));
            lore.add(cleanLine("<gray>when failing an upgrade (+4 to +10).</gray>", bedrock));
            lore.add(Component.empty());
            lore.add(cleanLine("<#FFD166>Keep in inventory while forging.</#FFD166>", bedrock));
        }

        meta.lore(lore);
        item.setItemMeta(meta);
    }

    /*
     * Renders virtual compact weapon/armor lore preserving clean display names and summarizing vanilla & custom enchants.
     */
    public void applyWeaponLore(@NotNull ItemStack item, @NotNull Player player) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return;
        }
        if (!meta.getEnchants().isEmpty()) {
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        }
        meta.lore(buildWeaponLoreLines(item, player));
        item.setItemMeta(meta);
    }

    /*
     * Builds the virtual lore line list for upgraded and custom-enchanted weapons or armor.
     */
    public @NotNull List<Component> buildWeaponLoreLines(@NotNull ItemStack item, @NotNull Player player) {
        boolean id = isIndonesian(player);
        boolean bedrock = BedrockFormHook.isBedrockPlayer(player);
        List<Component> lore = new ArrayList<>();

        ItemMeta meta = item.getItemMeta();
        if (meta != null && !meta.getEnchants().isEmpty()) {
            List<String> van = new ArrayList<>();
            for (Map.Entry<Enchantment, Integer> entry : meta.getEnchants().entrySet()) {
                van.add(formatVanillaEnchantName(entry.getKey()) + " " + CustomEnchantData.toRoman(entry.getValue()));
            }
            for (int i = 0; i < van.size(); i += 3) {
                int end = Math.min(van.size(), i + 3);
                String joined = String.join(" <dark_gray>|</dark_gray> <gray>", van.subList(i, end));
                lore.add(cleanLine("<gray>" + joined + "</gray>", bedrock));
            }
            lore.add(Component.empty());
        }

        Map<CustomEnchantType, Integer> custom = CustomEnchantData.getEnchants(item);
        if (!custom.isEmpty()) {
            String bullet = bedrock ? "*" : "◆";
            for (Map.Entry<CustomEnchantType, Integer> entry : custom.entrySet()) {
                CustomEnchantType t = entry.getKey();
                int lvl = entry.getValue();
                String line = t.getGroup().getColorTag() + bullet + " " + t.getDisplayName()
                        + " " + CustomEnchantData.toRoman(lvl) + t.getGroup().getColorCloseTag();
                lore.add(cleanLine(line, bedrock));
            }
            lore.add(Component.empty());
        }

        int upgradeLvl = CustomEnchantData.getUpgradeLevel(item);
        int damageBonusPct = CustomEnchantData.getWeaponDamageBonusPercent(item);
        double armorDrPct = CustomEnchantData.getArmorDamageReductionPercent(item);
        double armorHpBonus = CustomEnchantData.getArmorHealthBonus(item);
        if (damageBonusPct > 0) {
            if (id) {
                if (upgradeLvl >= CustomEnchantData.MAX_UPGRADE_LEVEL) {
                    lore.add(cleanLine("<gray>Senjata Masterwork. Memberikan <#FFB703>+" + damageBonusPct + "%</#FFB703></gray>", bedrock));
                    lore.add(cleanLine("<gray>bonus damage serangan ke semua target.</gray>", bedrock));
                } else {
                    lore.add(cleanLine("<gray>Memberikan <#FFB703>+" + damageBonusPct + "%</#FFB703> bonus damage</gray>", bedrock));
                    lore.add(cleanLine("<gray>serangan ke semua target.</gray>", bedrock));
                }
            } else {
                if (upgradeLvl >= CustomEnchantData.MAX_UPGRADE_LEVEL) {
                    lore.add(cleanLine("<gray>Masterwork weapon. Deals <#FFB703>+" + damageBonusPct + "%</#FFB703> bonus</gray>", bedrock));
                    lore.add(cleanLine("<gray>attack damage against all targets.</gray>", bedrock));
                } else {
                    lore.add(cleanLine("<gray>Deals <#FFB703>+" + damageBonusPct + "%</#FFB703> bonus attack damage</gray>", bedrock));
                    lore.add(cleanLine("<gray>against all targets.</gray>", bedrock));
                }
            }
            lore.add(Component.empty());
        } else if (armorDrPct > 0.0 || armorHpBonus > 0.0) {
            String drStr = (armorDrPct == Math.floor(armorDrPct))
                    ? String.valueOf((int) armorDrPct)
                    : String.format(Locale.US, "%.1f", armorDrPct);
            String hpStr = String.valueOf((int) armorHpBonus);
            if (id) {
                if (upgradeLvl >= CustomEnchantData.MAX_UPGRADE_LEVEL) {
                    lore.add(cleanLine("<gray>Armor Masterwork. Mengurangi <#48CAE4>-" + drStr + "%</#48CAE4> damage</gray>", bedrock));
                    lore.add(cleanLine("<gray>diterima dan menambah <#FF5555>+" + hpStr + " Max HP</#FF5555>.</gray>", bedrock));
                } else {
                    lore.add(cleanLine("<gray>Mengurangi <#48CAE4>-" + drStr + "%</#48CAE4> damage diterima</gray>", bedrock));
                    lore.add(cleanLine("<gray>dan menambah <#FF5555>+" + hpStr + " Max HP</#FF5555>.</gray>", bedrock));
                }
            } else {
                if (upgradeLvl >= CustomEnchantData.MAX_UPGRADE_LEVEL) {
                    lore.add(cleanLine("<gray>Masterwork armor. Reduces incoming damage by <#48CAE4>" + drStr + "%</#48CAE4></gray>", bedrock));
                    lore.add(cleanLine("<gray>and grants <#FF5555>+" + hpStr + " Max HP</#FF5555>.</gray>", bedrock));
                } else {
                    lore.add(cleanLine("<gray>Reduces incoming damage by <#48CAE4>" + drStr + "%</#48CAE4></gray>", bedrock));
                    lore.add(cleanLine("<gray>and grants <#FF5555>+" + hpStr + " Max HP</#FF5555>.</gray>", bedrock));
                }
            }
            lore.add(Component.empty());
        }

        int maxQuota = CustomEnchantData.getUnlockedQuota(upgradeLvl);
        String quotaLabel = id ? MARKER_QUOTA_ID : MARKER_QUOTA_EN;
        String quotaColor = custom.size() >= maxQuota ? "<#FFD166>" : "<#00E676>";
        String quotaColorEnd = "</" + quotaColor.substring(1);
        String quotaLine = "<gray>" + quotaLabel + " " + quotaColor + custom.size() + "/" + maxQuota + quotaColorEnd
                + " <dark_gray>(Max " + CustomEnchantData.MAX_ENCHANT_SLOTS + ")</dark_gray></gray>";
        lore.add(cleanLine(quotaLine, bedrock));

        if (upgradeLvl > 0) {
            String starPrefix = bedrock
                    ? "<#FFD166>Upgrade: +" + upgradeLvl + "</#FFD166>"
                    : CustomEnchantData.buildStarLine(upgradeLvl);
            lore.add(cleanLine(starPrefix, bedrock));
        }

        return lore;
    }

    /*
     * Builds a combined hover Component matching inventory packet lore for Dialog preview tooltips.
     */
    public @NotNull Component buildWeaponTooltipComponent(@NotNull ItemStack item, @NotNull Player player) {
        ItemMeta meta = item.getItemMeta();
        Component header = (meta != null && meta.hasDisplayName() && meta.displayName() != null)
                ? noItalic(meta.displayName())
                : noItalic(TextUtil.parse("<#48CAE4>" + CustomEnchantManager.formatMaterialDisplay(item.getType()) + "</#48CAE4>"));
        Component result = header;
        for (Component line : buildWeaponLoreLines(item, player)) {
            result = result.append(Component.newline()).append(line);
        }
        return result;
    }

    /*
     * Checks whether an ItemMeta lore list contains any HellnahCore virtual tooltip marker.
     */
    private static boolean containsVirtualMarker(@NotNull List<Component> lore) {
        for (Component c : lore) {
            String p = TextUtil.plain(c);
            if (p.contains(MARKER_QUOTA_EN) || p.contains(MARKER_QUOTA_ID)
                    || p.contains(MARKER_BOOK_EN) || p.contains(MARKER_BOOK_ID)
                    || p.contains(MARKER_LEGACY_BOOK_EN) || p.contains(MARKER_LEGACY_BOOK_ID)
                    || p.contains(MARKER_CHARM_EN) || p.contains(MARKER_CHARM_ID)
                    || p.contains("★")) {
                return true;
            }
        }
        return false;
    }

    /*
     * Formats a MiniMessage line cleanly with optional Bedrock Mojangles sanitization.
     */
    private static @NotNull Component cleanLine(@NotNull String miniMessage, boolean bedrock) {
        Component c = noItalic(TextUtil.parse(miniMessage));
        return bedrock ? BedrockColorUtil.sanitizeChatComponentForBedrock(c) : c;
    }

    /*
     * Removes default italic lore decoration from a Component.
     */
    private static @NotNull Component noItalic(@NotNull Component comp) {
        return comp.decoration(TextDecoration.ITALIC, false);
    }

    /*
     * Checks whether the player's active language is Indonesian.
     */
    private boolean isIndonesian(@NotNull Player player) {
        return plugin.getLanguageManager().getEffectiveLanguage(player).code().toLowerCase(Locale.ROOT).startsWith("id");
    }

    /*
     * Formats a Bukkit Enchantment key into Title Case.
     */
    private static @NotNull String formatVanillaEnchantName(@NotNull Enchantment ench) {
        String[] words = ench.getKey().getKey().replace('_', ' ').split(" ");
        StringBuilder sb = new StringBuilder();
        for (String w : words) {
            if (w.isEmpty()) {
                continue;
            }
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return sb.toString();
    }

    /*
     * Wraps description text cleanly to fit tooltip width.
     */
    private static @NotNull List<String> wrapLines(@NotNull String text, int maxLen) {
        List<String> lines = new ArrayList<>();
        if (text.isBlank()) {
            return lines;
        }
        StringBuilder cur = new StringBuilder();
        for (String word : text.trim().split("\\s+")) {
            if (!cur.isEmpty() && cur.length() + 1 + word.length() > maxLen) {
                lines.add(cur.toString());
                cur.setLength(0);
            }
            if (!cur.isEmpty()) {
                cur.append(' ');
            }
            cur.append(word);
        }
        if (!cur.isEmpty()) {
            lines.add(cur.toString());
        }
        return lines;
    }
}
