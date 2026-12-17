package com.harukiyu.hellnahcore.shop;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerCommon;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientCreativeInventoryAction;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetSlot;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerWindowItems;
import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.database.PlayerData;
import com.harukiyu.hellnahcore.economy.CurrencyDefinition;
import com.harukiyu.hellnahcore.util.TextUtil;
import io.github.retrooper.packetevents.util.SpigotConversionUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/*
 * PacketEvents 2.15.1 client-side item worth lore injector.
 * Dynamically appends live boosted shop sell prices to outgoing inventory packets
 * while protecting Creative mode items and blacklisted external GUIs.
 */
public final class WorthDisplayManager {

    private static final String WORTH_MARKER = "Worth:";

    private final HellnahCore plugin;
    private PacketListenerCommon listener;
    private boolean hooked = false;

    /*
     * Attempts to register the PacketEvents 2.15.1 worth lore listener if PacketEvents is installed.
     */
    public WorthDisplayManager(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
        registerPacketListener();
    }

    /*
     * Registers the outgoing/incoming PacketEvents listener safely when PacketEvents is present.
     */
    private void registerPacketListener() {
        if (!Bukkit.getPluginManager().isPluginEnabled("packetevents")) {
            return;
        }
        try {
            if (PacketEvents.getAPI() == null) {
                return;
            }
            PacketListenerAbstract adapter = new PacketListenerAbstract(PacketListenerPriority.HIGH) {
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
            plugin.getLogger().info("Hooked into PacketEvents 2.15.1 for live client-side item worth lore.");
        } catch (Throwable ex) {
            plugin.getLogger().warning("PacketEvents worth lore hook skipped: " + ex.getMessage());
        }
    }

    /*
     * Returns whether PacketEvents worth lore is actively hooked.
     */
    public boolean isHooked() {
        return hooked;
    }

    /*
     * Injects virtual worth lore into WINDOW_ITEMS and SET_SLOT packets sent to eligible players.
     */
    private void handlePacketSend(@NotNull PacketSendEvent event) {
        if (!plugin.getShopManager().isEnabled() || !plugin.getShopManager().isWorthEnabled()) {
            return;
        }
        Object rawPlayer = event.getPlayer();
        if (!(rawPlayer instanceof Player player)) {
            return;
        }
        PlayerData data = plugin.getPlayerDataManager().get(player.getUniqueId());
        if (data != null && !data.isWorthEnabled()) {
            return;
        }
        if (isBlacklistedOpenInventory(player)) {
            return;
        }

        if (event.getPacketType() == PacketType.Play.Server.SET_SLOT) {
            WrapperPlayServerSetSlot packet = new WrapperPlayServerSetSlot(event);
            int windowId = packet.getWindowId();
            int slot = packet.getSlot();
            if (windowId == 0 && slot >= 0 && slot <= 8) {
                return;
            }
            com.github.retrooper.packetevents.protocol.item.ItemStack peItem = packet.getItem();
            com.github.retrooper.packetevents.protocol.item.ItemStack modified = injectWorth(player, peItem);
            if (modified != null) {
                packet.setItem(modified);
                event.markForReEncode(true);
            }
        } else if (event.getPacketType() == PacketType.Play.Server.WINDOW_ITEMS) {
            WrapperPlayServerWindowItems packet = new WrapperPlayServerWindowItems(event);
            List<com.github.retrooper.packetevents.protocol.item.ItemStack> items = packet.getItems();
            if (items == null || items.isEmpty()) {
                return;
            }
            boolean changed = false;
            int windowId = packet.getWindowId();
            for (int i = 0; i < items.size(); i++) {
                if (windowId == 0 && i <= 8) {
                    continue;
                }
                com.github.retrooper.packetevents.protocol.item.ItemStack modified = injectWorth(player, items.get(i));
                if (modified != null) {
                    items.set(i, modified);
                    changed = true;
                }
            }
            if (changed) {
                packet.setItems(items);
                event.markForReEncode(true);
            }
        }
    }

    /*
     * Strips virtual worth lore on Creative inventory actions so real items never persist packet lore.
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
        ItemMeta meta = bukkit.getItemMeta();
        if (meta == null || !meta.hasLore()) {
            return;
        }
        List<Component> lore = meta.lore();
        if (lore == null || lore.isEmpty()) {
            return;
        }
        List<Component> cleaned = new ArrayList<>();
        boolean stripped = false;
        for (Component line : lore) {
            if (TextUtil.plain(line).contains(WORTH_MARKER)) {
                stripped = true;
            } else {
                cleaned.add(line);
            }
        }
        if (stripped) {
            meta.lore(cleaned.isEmpty() ? null : cleaned);
            bukkit.setItemMeta(meta);
            packet.setItemStack(SpigotConversionUtil.fromBukkitItemStack(bukkit));
            event.markForReEncode(true);
        }
    }

    /*
     * Appends live boosted worth lore to a copy of a PacketEvents ItemStack if sellable.
     */
    private com.github.retrooper.packetevents.protocol.item.ItemStack injectWorth(
            @NotNull Player player,
            com.github.retrooper.packetevents.protocol.item.ItemStack peItem) {
        if (peItem == null || peItem.isEmpty()) {
            return null;
        }
        ItemStack bukkit = SpigotConversionUtil.toBukkitItemStack(peItem);
        ShopItem shopItem = plugin.getShopManager().findSellableItem(bukkit);
        if (shopItem == null) {
            return null;
        }
        CurrencyDefinition cur = plugin.getEconomyManager().getCurrency(shopItem.currencyId());
        if (cur == null) {
            cur = plugin.getEconomyManager().getPrimaryCurrency();
        }
        double mult = plugin.getShopBoostManager().getEffectiveMultiplier(player.getUniqueId(), shopItem.categoryId());
        double unitPrice = shopItem.sellPrice() * mult;
        double stackPrice = unitPrice * bukkit.getAmount();

        String template = mult > 1.001
                ? plugin.getShopManager().getWorthBoostedFormat()
                : plugin.getShopManager().getWorthLoreFormat();
        String formattedLine = template
                .replace("{price}", cur.format(stackPrice))
                .replace("{unit}", cur.format(unitPrice))
                .replace("{boost}", ShopBoostManager.formatMult(mult));

        ItemMeta meta = bukkit.getItemMeta();
        if (meta == null) {
            return null;
        }
        List<Component> lore = meta.hasLore() && meta.lore() != null
                ? new ArrayList<>(meta.lore())
                : new ArrayList<>();
        lore.removeIf(line -> TextUtil.plain(line).contains(WORTH_MARKER));
        if (!lore.isEmpty() && !TextUtil.plain(lore.getLast()).isBlank()) {
            lore.add(Component.empty());
        }
        lore.add(TextUtil.parse(formattedLine).decoration(TextDecoration.ITALIC, false));
        meta.lore(lore);
        bukkit.setItemMeta(meta);
        return SpigotConversionUtil.fromBukkitItemStack(bukkit);
    }

    /*
     * Checks whether the player currently has a blacklisted external GUI title open.
     */
    private boolean isBlacklistedOpenInventory(@NotNull Player player) {
        try {
            InventoryView view = player.getOpenInventory();
            String title = TextUtil.plain(view.title()).toLowerCase(Locale.ROOT);
            if (title.isEmpty() || title.equals("crafting")) {
                return false;
            }
            for (String blocked : plugin.getShopManager().getBlacklistedGuiTitles()) {
                if (!blocked.isBlank() && title.contains(blocked.toLowerCase(Locale.ROOT))) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    /*
     * Schedules a safe delayed inventory refresh on the player's entity scheduler.
     */
    public void refreshInventory(@NotNull Player player) {
        player.getScheduler().runDelayed(plugin, task -> player.updateInventory(), null, 2L);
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
}
