package com.harukiyu.hellnahcore.shop;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerCommon;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.component.ComponentTypes;
import com.github.retrooper.packetevents.protocol.component.builtin.item.ItemLore;
import com.github.retrooper.packetevents.protocol.item.type.ItemType;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientCreativeInventoryAction;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetCursorItem;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSetPlayerInventory;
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
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.logging.Level;

/*
 * PacketEvents 2.15.1 client-side item worth lore injector.
 * Manipulates PacketEvents ComponentTypes.LORE directly across SET_SLOT, WINDOW_ITEMS,
 * SET_PLAYER_INVENTORY, and SET_CURSOR_ITEM while stripping virtual lore cleanly in Creative mode.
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
            plugin.getLogger().log(Level.WARNING, "PacketEvents worth lore hook skipped: {0}", ex.getMessage());
        }
    }

    /*
     * Returns whether PacketEvents worth lore is actively hooked.
     */
    public boolean isHooked() {
        return hooked;
    }

    /*
     * Injects virtual worth lore into all outgoing inventory and cursor item packets.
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
            if (windowId == 0 && slot >= 0 && slot <= 4) {
                return;
            }
            com.github.retrooper.packetevents.protocol.item.ItemStack modified = injectWorth(player, packet.getItem());
            if (modified != null) {
                packet.setItem(modified);
                event.markForReEncode(true);
            }
        } else if (event.getPacketType() == PacketType.Play.Server.WINDOW_ITEMS) {
            WrapperPlayServerWindowItems packet = new WrapperPlayServerWindowItems(event);
            List<com.github.retrooper.packetevents.protocol.item.ItemStack> items = packet.getItems();
            boolean changed = false;
            int windowId = packet.getWindowId();
            if (items != null && !items.isEmpty()) {
                for (int i = 0; i < items.size(); i++) {
                    if (windowId == 0 && i <= 4) {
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
                }
            }
            Optional<com.github.retrooper.packetevents.protocol.item.ItemStack> carried = packet.getCarriedItem();
            if (carried.isPresent()) {
                com.github.retrooper.packetevents.protocol.item.ItemStack modifiedCarried = injectWorth(player, carried.get());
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
            com.github.retrooper.packetevents.protocol.item.ItemStack modified = injectWorth(player, packet.getStack());
            if (modified != null) {
                packet.setStack(modified);
                event.markForReEncode(true);
            }
        } else if (event.getPacketType() == PacketType.Play.Server.SET_CURSOR_ITEM) {
            WrapperPlayServerSetCursorItem packet = new WrapperPlayServerSetCursorItem(event);
            com.github.retrooper.packetevents.protocol.item.ItemStack modified = injectWorth(player, packet.getStack());
            if (modified != null) {
                packet.setStack(modified);
                event.markForReEncode(true);
            }
        }
    }

    /*
     * Strips virtual worth lore directly via ComponentTypes.LORE on Creative inventory actions
     * so vanilla items never inherit residual lore component patches, then refreshes the updated slot display.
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

        ClientVersion clientVersion = event.getUser() != null
                ? event.getUser().getClientVersion()
                : PacketEvents.getAPI().getServerManager().getVersion().toClientVersion();
        ItemType type = peItem.getType();
        ItemLore defaultLore = type.getComponents(clientVersion).get(ComponentTypes.LORE);
        Optional<ItemLore> loreOpt = peItem.getComponent(ComponentTypes.LORE);
        boolean changed = false;
        if (loreOpt.isPresent()) {
            List<Component> lines = loreOpt.get().getLines();
            List<Component> cleaned = stripWorthLines(lines);
            if (cleaned.size() != lines.size()) {
                if (cleaned.isEmpty()) {
                    peItem.getComponents().set(ComponentTypes.LORE, Optional.ofNullable(defaultLore));
                } else {
                    peItem.setComponent(ComponentTypes.LORE, new ItemLore(cleaned));
                }
                changed = true;
            } else if (lines.isEmpty()) {
                peItem.getComponents().set(ComponentTypes.LORE, Optional.ofNullable(defaultLore));
                if (defaultLore == null) {
                    changed = true;
                }
            }
        } else if (defaultLore != null) {
            peItem.getComponents().set(ComponentTypes.LORE, Optional.of(defaultLore));
            changed = true;
        }

        if (changed) {
            packet.setItemStack(peItem);
            event.markForReEncode(true);
        }

        int rawSlot = packet.getSlot();
        if (rawSlot >= 5 && rawSlot <= 45 && event.getPlayer() instanceof Player player) {
            scheduleCreativeSlotSync(player, rawSlot);
        }
    }

    /*
     * Sends a single-slot SET_SLOT refresh one tick after a Creative split/move so
     * client-predicted stacks immediately receive recalculated Worth lore without disturbing the cursor.
     */
    private void scheduleCreativeSlotSync(@NotNull Player player, int rawSlot) {
        player.getScheduler().runDelayed(plugin, task -> {
            if (!player.isOnline() || player.getGameMode() != GameMode.CREATIVE) {
                return;
            }
            try {
                InventoryView view = player.getOpenInventory();
                if (view.getTopInventory().getType() != InventoryType.CRAFTING) {
                    return;
                }
                if (rawSlot < 0 || rawSlot >= view.countSlots()) {
                    return;
                }
                ItemStack current = view.getItem(rawSlot);
                if (current == null || current.getType().isAir()) {
                    return;
                }
                if (PacketEvents.getAPI() != null) {
                    com.github.retrooper.packetevents.protocol.item.ItemStack pe = SpigotConversionUtil.fromBukkitItemStack(current);
                    PacketEvents.getAPI().getPlayerManager().sendPacket(player,
                            new WrapperPlayServerSetSlot(0, 0, rawSlot, pe));
                }
            } catch (Throwable ignored) {
            }
        }, null, 1L);
    }

    /*
     * Appends live boosted worth lore onto a copy of a PacketEvents ItemStack using native ComponentTypes.LORE.
     */
    private @Nullable com.github.retrooper.packetevents.protocol.item.ItemStack injectWorth(
            @NotNull Player player,
            @Nullable com.github.retrooper.packetevents.protocol.item.ItemStack peItem) {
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

        com.github.retrooper.packetevents.protocol.item.ItemStack copy = peItem.copy();
        List<Component> lore = copy.getComponent(ComponentTypes.LORE)
                .map(existing -> stripWorthLines(existing.getLines()))
                .orElseGet(ArrayList::new);
        if (!lore.isEmpty() && !TextUtil.plain(lore.getLast()).isBlank()) {
            lore.add(Component.empty());
        }
        lore.add(TextUtil.parse(formattedLine).decoration(TextDecoration.ITALIC, false));
        copy.setComponent(ComponentTypes.LORE, new ItemLore(lore));
        return copy;
    }

    /*
     * Removes virtual Worth lines along with any blank spacer line immediately preceding them.
     */
    private static @NotNull List<Component> stripWorthLines(@NotNull List<Component> lines) {
        List<Component> cleaned = new ArrayList<>(lines.size());
        for (Component line : lines) {
            if (TextUtil.plain(line).contains(WORTH_MARKER)) {
                if (!cleaned.isEmpty() && TextUtil.plain(cleaned.getLast()).isBlank()) {
                    cleaned.removeLast();
                }
            } else {
                cleaned.add(line);
            }
        }
        return cleaned;
    }

    /*
     * Checks whether the player currently has a blacklisted external GUI title open.
     */
    private boolean isBlacklistedOpenInventory(@NotNull Player player) {
        try {
            InventoryView view = player.getOpenInventory();
            InventoryType topType = view.getTopInventory().getType();
            if (topType == InventoryType.CRAFTING || topType == InventoryType.CREATIVE) {
                return false;
            }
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
