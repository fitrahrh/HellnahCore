package com.harukiyu.hellnahcore.hook;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.geysermc.cumulus.form.Form;
import org.geysermc.floodgate.api.FloodgateApi;
import org.geysermc.geyser.api.GeyserApi;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/*
 * Universal Bedrock Edition platform detection, Cumulus form delivery,
 * and clean bounce-back-free dialog/screen closure utility.
 */
public final class BedrockFormHook {

    private static final long JAVA_CACHE_TTL_MS = 10_000L;

    /*
     * Cached platform result record with expiration timestamp.
     */
    private record CachedPlatform(boolean bedrock, long expiresAtMs) {
    }

    private static final ConcurrentHashMap<UUID, CachedPlatform> PLATFORM_CACHE = new ConcurrentHashMap<>();

    /*
     * Prevents instantiation of utility class.
     */
    private BedrockFormHook() {
    }

    /*
     * Clears cached platform state when a player disconnects.
     */
    public static void clearCache(@NotNull UUID uuid) {
        PLATFORM_CACHE.remove(uuid);
    }

    /*
     * Detects whether a player is connected via Bedrock Edition (Floodgate or Geyser).
     */
    public static boolean isBedrockPlayer(@NotNull Player player) {
        UUID uuid = player.getUniqueId();
        long now = System.currentTimeMillis();
        CachedPlatform cached = PLATFORM_CACHE.get(uuid);
        if (cached != null && (cached.bedrock() || now < cached.expiresAtMs())) {
            return cached.bedrock();
        }
        boolean detected = detectUncached(player);
        PLATFORM_CACHE.put(uuid, new CachedPlatform(detected, detected ? Long.MAX_VALUE : (now + JAVA_CACHE_TTL_MS)));
        return detected;
    }

    /*
     * Performs direct Bedrock detection via username prefix, Floodgate API, Geyser API, and metadata.
     */
    private static boolean detectUncached(@NotNull Player player) {
        String name = player.getName();
        if (name.startsWith(".") || name.startsWith("*")) {
            return true;
        }
        UUID uuid = player.getUniqueId();
        try {
            FloodgateApi fg = FloodgateApi.getInstance();
            if (fg != null && (fg.isFloodgatePlayer(uuid) || fg.isFloodgateId(uuid))) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        try {
            GeyserApi geyser = GeyserApi.api();
            if (geyser != null && geyser.isBedrockPlayer(uuid)) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        try {
            if (player.hasMetadata("floodgate:player") || player.hasMetadata("geyser:player")) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    /*
     * Sends a Cumulus Form to a Bedrock Edition player via Floodgate or Geyser.
     */
    public static boolean sendForm(@NotNull Player player, @NotNull Form form) {
        UUID uuid = player.getUniqueId();
        try {
            FloodgateApi fg = FloodgateApi.getInstance();
            if (fg != null && fg.isFloodgatePlayer(uuid)) {
                return fg.sendForm(uuid, form);
            }
        } catch (Throwable ignored) {
        }
        try {
            GeyserApi geyser = GeyserApi.api();
            if (geyser != null && geyser.isBedrockPlayer(uuid)) {
                return geyser.sendForm(uuid, form);
            }
        } catch (Throwable ignored) {
        }
        try {
            FloodgateApi fg = FloodgateApi.getInstance();
            if (fg != null) {
                return fg.sendForm(uuid, form);
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    /*
     * Cleanly closes any open Java dialog or Bedrock form without bounce-back loops.
     */
    public static void forceCloseScreen(@NotNull Player player) {
        try {
            player.closeDialog();
        } catch (IllegalArgumentException | IllegalStateException ignored) {
        }
        try {
            player.closeInventory();
        } catch (IllegalArgumentException | IllegalStateException ignored) {
        }
        if (!isBedrockPlayer(player)) {
            try {
                Inventory dummy = Bukkit.createInventory(player, 9, Component.empty());
                player.openInventory(dummy);
                player.closeInventory();
            } catch (IllegalArgumentException | IllegalStateException ignored) {
            }
        }
    }
}
