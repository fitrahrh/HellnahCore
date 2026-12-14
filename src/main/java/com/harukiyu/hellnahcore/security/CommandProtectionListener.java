package com.harukiyu.hellnahcore.security;

import com.destroystokyo.paper.event.server.AsyncTabCompleteEvent;
import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.config.CommandProtectionConfig;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerCommandSendEvent;
import org.bukkit.event.server.TabCompleteEvent;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;

/*
 * Enforces strict whitelist-based command hiding, tab-completion blocking,
 * and execution filtering driven by command-protection.yml.
 */
public final class CommandProtectionListener implements Listener {

    private final HellnahCore plugin;

    /*
     * Constructs the command protection listener bound to HellnahCore.
     */
    public CommandProtectionListener(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    /*
     * Evaluates whether a player bypasses command protection restrictions.
     */
    private boolean canBypass(@NotNull Player player, @NotNull CommandProtectionConfig cfg) {
        if (cfg.isBypassOp() && player.isOp()) {
            return true;
        }
        return plugin.getPermissionService().isAdminOrAbove(player);
    }

    /*
     * Evaluates whether a command root token is permitted by command-protection.yml.
     */
    private boolean isAllowed(@NotNull String rawCmd, @NotNull CommandProtectionConfig cfg) {
        String normalized = rawCmd.trim().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty()) {
            return false;
        }
        if (cfg.isBlockNamespaced() && normalized.contains(":")) {
            return false;
        }
        return cfg.getWhitelist().contains(normalized);
    }

    /*
     * Filters Brigadier command tree entries sent to non-bypass players.
     */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onCommandSend(@NotNull PlayerCommandSendEvent event) {
        CommandProtectionConfig cfg = plugin.getConfigManager().getCommandProtectionConfig();
        if (!cfg.isEnabled() || !cfg.isHideTabComplete() || canBypass(event.getPlayer(), cfg)) {
            return;
        }
        event.getCommands().removeIf(cmd -> !isAllowed(cmd, cfg));
    }

    /*
     * Blocks tab-completion suggestions on non-whitelisted commands for non-bypass players.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onAsyncTabComplete(@NotNull AsyncTabCompleteEvent event) {
        if (!(event.getSender() instanceof Player player)) {
            return;
        }
        CommandProtectionConfig cfg = plugin.getConfigManager().getCommandProtectionConfig();
        if (!cfg.isEnabled() || !cfg.isHideTabComplete() || canBypass(player, cfg)) {
            return;
        }
        String buffer = event.getBuffer().trim();
        if (!buffer.startsWith("/")) {
            return;
        }
        String root = buffer.substring(1).split("\\s+")[0].toLowerCase(Locale.ROOT);
        if (!isAllowed(root, cfg)) {
            event.setCancelled(true);
        }
    }

    /*
     * Blocks legacy synchronous tab-completion on non-whitelisted commands.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onTabComplete(@NotNull TabCompleteEvent event) {
        if (!(event.getSender() instanceof Player player)) {
            return;
        }
        CommandProtectionConfig cfg = plugin.getConfigManager().getCommandProtectionConfig();
        if (!cfg.isEnabled() || !cfg.isHideTabComplete() || canBypass(player, cfg)) {
            return;
        }
        String buffer = event.getBuffer().trim();
        if (!buffer.startsWith("/")) {
            return;
        }
        String root = buffer.substring(1).split("\\s+")[0].toLowerCase(Locale.ROOT);
        if (!isAllowed(root, cfg)) {
            event.setCancelled(true);
        }
    }

    /*
     * Cancels direct execution of non-whitelisted or namespaced commands for non-bypass players.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCommandPreprocess(@NotNull PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        CommandProtectionConfig cfg = plugin.getConfigManager().getCommandProtectionConfig();
        if (!cfg.isEnabled() || !cfg.isBlockExecution() || canBypass(player, cfg)) {
            return;
        }
        String raw = event.getMessage().trim();
        if (!raw.startsWith("/")) {
            return;
        }
        String root = raw.substring(1).split("\\s+")[0].toLowerCase(Locale.ROOT);
        if (!isAllowed(root, cfg)) {
            event.setCancelled(true);
            if (cfg.isUnknownFeedback()) {
                plugin.getMessageService().sendKey(player, "general.unknown_command");
            }
        }
    }
}
