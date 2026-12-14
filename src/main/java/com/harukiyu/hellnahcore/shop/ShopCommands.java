package com.harukiyu.hellnahcore.shop;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.database.PlayerData;
import com.harukiyu.hellnahcore.economy.CurrencyDefinition;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.message.MessageStatus;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.Collection;
import java.util.List;
import java.util.Locale;

/*
 * Handles /shop (/market), /sell (/sell all), /sellhand, and /worth [toggle].
 */
public final class ShopCommands {

    private final HellnahCore plugin;

    /*
     * Constructs shop command handlers bound to HellnahCore.
     */
    public ShopCommands(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    /*
     * Creates the /shop and /market command handler.
     */
    public @NotNull BasicCommand shopCommand() {
        return (source, args) -> {
            if (!(source.getSender() instanceof Player player)) {
                plugin.getMessageService().sendKey(source.getSender(), "general.only_players");
                return;
            }
            plugin.getShopDialogMenu().openMainMenu(player);
        };
    }

    /*
     * Creates the /sellhand command handler.
     */
    public @NotNull BasicCommand sellHandCommand() {
        return (source, args) -> {
            if (!(source.getSender() instanceof Player player)) {
                plugin.getMessageService().sendKey(source.getSender(), "general.only_players");
                return;
            }
            plugin.getShopManager().sellHand(player);
        };
    }

    /*
     * Creates the /sell command handler supporting /sell all and /sell hand.
     */
    public @NotNull BasicCommand sellCommand() {
        return new BasicCommand() {
            @Override
            public void execute(@NotNull CommandSourceStack source, @NotNull String[] args) {
                if (!(source.getSender() instanceof Player player)) {
                    plugin.getMessageService().sendKey(source.getSender(), "general.only_players");
                    return;
                }
                if (args.length == 0 || args[0].equalsIgnoreCase("all")) {
                    plugin.getShopManager().sellAll(player);
                } else if (args[0].equalsIgnoreCase("hand")) {
                    plugin.getShopManager().sellHand(player);
                } else {
                    plugin.getMessageService().sendStatus(player, MessageStatus.WARNING,
                            "Usage: " + MessageService.hl(MessageStatus.WARNING, "/sell all")
                                    + " or " + MessageService.hl(MessageStatus.WARNING, "/sell hand"));
                }
            }

            @Override
            public @NotNull Collection<String> suggest(@NotNull CommandSourceStack source, @NotNull String[] args) {
                if (args.length <= 1) {
                    String prefix = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
                    return List.of("all", "hand").stream().filter(s -> s.startsWith(prefix)).toList();
                }
                return List.of();
            }
        };
    }

    /*
     * Creates the /worth [toggle] command handler.
     */
    public @NotNull BasicCommand worthCommand() {
        return new BasicCommand() {
            @Override
            public void execute(@NotNull CommandSourceStack source, @NotNull String[] args) {
                if (!(source.getSender() instanceof Player player)) {
                    plugin.getMessageService().sendKey(source.getSender(), "general.only_players");
                    return;
                }
                if (args.length > 0 && args[0].equalsIgnoreCase("toggle")) {
                    PlayerData data = plugin.getPlayerDataManager().getOrCreate(player);
                    boolean next = !data.isWorthEnabled();
                    data.setWorthEnabled(next);
                    plugin.getPlayerDataManager().saveAsync(data);
                    plugin.getWorthDisplayManager().refreshInventory(player);
                    plugin.getMessageService().sendStatus(player, MessageStatus.CONFIRM,
                            "Live item Worth Lore: " + MessageService.hl(MessageStatus.CONFIRM, next ? "ON" : "OFF") + ".");
                    return;
                }
                ItemStack hand = player.getInventory().getItemInMainHand();
                if (hand.getType().isAir()) {
                    plugin.getMessageService().sendStatus(player, MessageStatus.WARNING,
                            "Hold an item to check its worth, or type " + MessageService.hl(MessageStatus.WARNING, "/worth toggle") + ".");
                    return;
                }
                ShopItem item = plugin.getShopManager().findSellableItem(hand);
                if (item == null) {
                    plugin.getMessageService().sendStatus(player, MessageStatus.INFO,
                            "This item cannot be sold in the shop.");
                    return;
                }
                CurrencyDefinition cur = plugin.getEconomyManager().getCurrency(item.currencyId());
                if (cur == null) {
                    cur = plugin.getEconomyManager().getPrimaryCurrency();
                }
                double mult = plugin.getShopBoostManager().getEffectiveMultiplier(player.getUniqueId(), item.categoryId());
                double unit = item.sellPrice() * mult;
                double stack = unit * hand.getAmount();
                plugin.getMessageService().sendStatus(player, MessageStatus.INFO,
                        "Worth of " + MessageService.hl(MessageStatus.INFO, hand.getAmount() + "x " + item.name())
                                + ": " + MessageService.hl(MessageStatus.INFO, cur.format(stack))
                                + " (" + MessageService.hl(MessageStatus.INFO, cur.format(unit) + "/ea")
                                + ", Boost " + MessageService.hl(MessageStatus.INFO, ShopBoostManager.formatMult(mult) + "x") + ").");
            }

            @Override
            public @NotNull Collection<String> suggest(@NotNull CommandSourceStack source, @NotNull String[] args) {
                if (args.length <= 1) {
                    return List.of("toggle");
                }
                return List.of();
            }
        };
    }
}
