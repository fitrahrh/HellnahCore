package com.harukiyu.hellnahcore.hook;

import net.milkbowl.vault.chat.Chat;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/*
 * Soft integration hook for Vault Chat (prefixes/suffixes) and external Vault Economy fallback.
 */
public final class VaultHook {

    private @Nullable Chat chat;
    private @Nullable Economy economy;

    /*
     * Initializes Vault service bindings if Vault is installed.
     */
    public VaultHook() {
        refresh();
    }

    /*
     * Refreshes Vault Chat and Economy service providers from the Bukkit ServicesManager.
     */
    public void refresh() {
        if (!Bukkit.getPluginManager().isPluginEnabled("Vault")) {
            this.chat = null;
            this.economy = null;
            return;
        }
        try {
            RegisteredServiceProvider<Chat> chatRsp = Bukkit.getServicesManager().getRegistration(Chat.class);
            this.chat = chatRsp != null ? chatRsp.getProvider() : null;
        } catch (Throwable ignored) {
            this.chat = null;
        }
        try {
            RegisteredServiceProvider<Economy> ecoRsp = Bukkit.getServicesManager().getRegistration(Economy.class);
            this.economy = ecoRsp != null ? ecoRsp.getProvider() : null;
        } catch (Throwable ignored) {
            this.economy = null;
        }
    }

    /*
     * Returns the Vault chat prefix for a player, or an empty string if unavailable.
     */
    public @NotNull String getPlayerPrefix(@NotNull Player player) {
        if (chat == null) {
            return "";
        }
        try {
            String prefix = chat.getPlayerPrefix(player);
            return prefix != null ? prefix : "";
        } catch (Throwable ignored) {
            return "";
        }
    }

    /*
     * Returns the Vault chat suffix for a player, or an empty string if unavailable.
     */
    public @NotNull String getPlayerSuffix(@NotNull Player player) {
        if (chat == null) {
            return "";
        }
        try {
            String suffix = chat.getPlayerSuffix(player);
            return suffix != null ? suffix : "";
        } catch (Throwable ignored) {
            return "";
        }
    }

    /*
     * Returns the registered Vault Economy provider if available.
     */
    public @Nullable Economy getEconomy() {
        return economy;
    }
}
