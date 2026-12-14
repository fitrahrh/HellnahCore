package com.harukiyu.hellnahcore.hook;

import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

/*
 * Lightweight client protocol version helper for safe sprite fallbacks.
 */
public final class ClientVersionHook {

    private static final int PROTOCOL_1_21_9 = 773;
    private static final int PROTOCOL_1_21_4 = 769;

    /*
     * Prevents instantiation of utility class.
     */
    private ClientVersionHook() {
    }

    /*
     * Returns true when a player runs an older client protocol where bed sprites need wool fallback.
     */
    public static boolean isLegacyClient(@Nullable Player player) {
        if (player == null) {
            return false;
        }
        try {
            return player.getProtocolVersion() < PROTOCOL_1_21_9;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /*
     * Returns true when a player runs an ultra-legacy client protocol without modern head objects.
     */
    public static boolean isUltraLegacyClient(@Nullable Player player) {
        if (player == null) {
            return false;
        }
        try {
            return player.getProtocolVersion() < PROTOCOL_1_21_4;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
