package com.harukiyu.hellnahcore.permission;

import com.harukiyu.hellnahcore.database.PlayerData;
import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.model.user.User;
import net.luckperms.api.node.Node;
import net.luckperms.api.node.NodeType;
import net.luckperms.api.node.types.InheritanceNode;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/*
 * Centralized LuckPerms group.<name> permission resolver with server=<server-id>
 * multi-server context isolation and zero manual permission setup.
 */
public final class GroupPermissionService {

    private String serverId;
    private LuckPerms luckPerms;
    private boolean luckPermsAvailable;

    /*
     * Initializes the service with the configured LuckPerms server context ID.
     */
    public GroupPermissionService(@NotNull String serverId) {
        this.serverId = serverId.trim().toLowerCase(Locale.ROOT);
        initLuckPerms();
    }

    /*
     * Updates the server context identifier on configuration reload.
     */
    public void setServerId(@NotNull String serverId) {
        this.serverId = serverId.trim().toLowerCase(Locale.ROOT);
        initLuckPerms();
    }

    /*
     * Returns the active LuckPerms server context ID (default: survival).
     */
    public @NotNull String getServerId() {
        return serverId;
    }

    /*
     * Attempts to bind to the LuckPerms API provider if enabled on the server.
     */
    public void initLuckPerms() {
        if (Bukkit.getPluginManager().isPluginEnabled("LuckPerms")) {
            try {
                this.luckPerms = LuckPermsProvider.get();
                this.luckPermsAvailable = this.luckPerms != null;
            } catch (Throwable ignored) {
                this.luckPermsAvailable = false;
            }
        } else {
            this.luckPermsAvailable = false;
        }
    }

    /*
     * Returns whether LuckPerms API is currently available.
     */
    public boolean isLuckPermsAvailable() {
        return luckPermsAvailable && luckPerms != null;
    }

    /*
     * Resolves the highest RankGroup held by an online player while respecting server context isolation.
     */
    public @NotNull RankGroup resolveHighestGroup(@NotNull Player player) {
        if (player.isOp()) {
            return RankGroup.OWNER;
        }
        RankGroup best = RankGroup.DEFAULT;
        int bestTier = 0;

        if (isLuckPermsAvailable()) {
            try {
                User user = luckPerms.getUserManager().getUser(player.getUniqueId());
                if (user != null) {
                    RankGroup primary = RankGroup.fromName(user.getPrimaryGroup());
                    if (primary != null && primary.getTier() >= bestTier) {
                        best = primary;
                        bestTier = primary.getTier();
                    }
                    for (InheritanceNode node : user.getNodes(NodeType.INHERITANCE)) {
                        if (!node.getValue() || node.hasExpired()) {
                            continue;
                        }
                        Set<String> serverContexts = node.getContexts().getValues("server");
                        if (!serverContexts.isEmpty() && !serverContexts.contains(serverId)) {
                            continue;
                        }
                        RankGroup candidate = RankGroup.fromName(node.getGroupName());
                        if (candidate != null) {
                            if (candidate.getTier() > bestTier
                                    || (candidate.getTier() == bestTier && candidate.isStaff() && !best.isStaff())) {
                                best = candidate;
                                bestTier = candidate.getTier();
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }

        for (RankGroup candidate : RankGroup.values()) {
            if (player.hasPermission(candidate.getPermissionNode())) {
                if (candidate.getTier() > bestTier
                        || (candidate.getTier() == bestTier && candidate.isStaff() && !best.isStaff())) {
                    best = candidate;
                    bestTier = candidate.getTier();
                }
            }
        }
        return best;
    }

    /*
     * Resolves the highest RankGroup for a player UUID (online or cached in LuckPerms).
     */
    public @NotNull RankGroup resolveHighestGroup(@NotNull UUID uuid) {
        Player online = Bukkit.getPlayer(uuid);
        if (online != null) {
            return resolveHighestGroup(online);
        }
        RankGroup best = RankGroup.DEFAULT;
        int bestTier = 0;
        if (isLuckPermsAvailable()) {
            try {
                User user = luckPerms.getUserManager().getUser(uuid);
                if (user != null) {
                    RankGroup primary = RankGroup.fromName(user.getPrimaryGroup());
                    if (primary != null) {
                        best = primary;
                        bestTier = primary.getTier();
                    }
                    for (InheritanceNode node : user.getNodes(NodeType.INHERITANCE)) {
                        if (!node.getValue() || node.hasExpired()) {
                            continue;
                        }
                        Set<String> serverContexts = node.getContexts().getValues("server");
                        if (!serverContexts.isEmpty() && !serverContexts.contains(serverId)) {
                            continue;
                        }
                        RankGroup candidate = RankGroup.fromName(node.getGroupName());
                        if (candidate != null && candidate.getTier() > bestTier) {
                            best = candidate;
                            bestTier = candidate.getTier();
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return best;
    }

    /*
     * Checks whether a command sender meets at least the specified RankGroup.
     * Console and OP senders always pass.
     */
    public boolean hasAtLeast(@NotNull CommandSender sender, @NotNull RankGroup required) {
        if (!(sender instanceof Player player)) {
            return true;
        }
        return hasAtLeast(player, required);
    }

    /*
     * Checks whether an online player meets at least the specified RankGroup.
     */
    public boolean hasAtLeast(@NotNull Player player, @NotNull RankGroup required) {
        if (player.isOp()) {
            return true;
        }
        if (required == RankGroup.DEFAULT) {
            return true;
        }
        RankGroup active = resolveHighestGroup(player);
        if (required.isStaff()) {
            return active.isStaff() && active.getTier() >= required.getTier();
        }
        return active.getTier() >= required.getTier();
    }

    /*
     * Convenience check for helper rank or higher.
     */
    public boolean isHelperOrAbove(@NotNull CommandSender sender) {
        return hasAtLeast(sender, RankGroup.HELPER);
    }

    /*
     * Convenience check for admin rank or higher.
     */
    public boolean isAdminOrAbove(@NotNull CommandSender sender) {
        return hasAtLeast(sender, RankGroup.ADMIN);
    }

    /*
     * Alias check for admin rank or higher (also returns true for Console and OP).
     */
    public boolean isAdmin(@NotNull CommandSender sender) {
        return isAdminOrAbove(sender);
    }

    /*
     * Checks whether a player has unlocked a specific cosmetic RankGroup display prefix
     * without affecting real permissions or command access.
     */
    public boolean isDisplayPrefixUnlocked(@NotNull Player player, @NotNull RankGroup candidate) {
        if (candidate == RankGroup.DEFAULT) {
            return true;
        }
        if (player.isOp() || player.hasPermission("hellnahcore.prefix.all")) {
            return true;
        }
        if (player.hasPermission("hellnahcore.prefix." + candidate.getGroupName())
                || player.hasPermission(candidate.getPermissionNode())) {
            return true;
        }
        RankGroup actual = resolveHighestGroup(player);
        if (candidate.isStaff()) {
            return actual.isStaff() && actual.getTier() >= candidate.getTier();
        }
        return actual.getTier() >= candidate.getTier();
    }

    /*
     * Resolves the effective cosmetic RankGroup to display in chat, tablist, nametag, and scoreboard.
     * Falls back to the player's real highest RankGroup if "auto" is selected or access was revoked.
     */
    public @NotNull RankGroup resolveDisplayGroup(@NotNull Player player, @Nullable PlayerData data) {
        RankGroup actual = resolveHighestGroup(player);
        if (data == null) {
            return actual;
        }
        String selected = data.getSelectedDisplayPrefix();
        if (selected.equalsIgnoreCase("auto")) {
            return actual;
        }
        RankGroup chosen = RankGroup.fromName(selected);
        if (chosen != null && isDisplayPrefixUnlocked(player, chosen)) {
            return chosen;
        }
        return actual;
    }

    /*
     * Returns the effective cosmetic prefix ID ("auto" or lowercase RankGroup name) for UI indicators.
     */
    public @NotNull String getEffectiveDisplayPrefixId(@NotNull Player player, @Nullable PlayerData data) {
        if (data == null) {
            return "auto";
        }
        String selected = data.getSelectedDisplayPrefix();
        if (selected.equalsIgnoreCase("auto")) {
            return "auto";
        }
        RankGroup chosen = RankGroup.fromName(selected);
        if (chosen != null && isDisplayPrefixUnlocked(player, chosen)) {
            return chosen.getGroupName();
        }
        return "auto";
    }

    /*
     * Alias returning the highest resolved RankGroup for an online player.
     */
    public @NotNull RankGroup getPrimaryGroup(@NotNull Player player) {
        return resolveHighestGroup(player);
    }

    /*
     * Resolves the active LuckPerms primary group name for YAML lookups,
     * prioritizing built-in staff groups (owner, admin, helper) before custom groups.
     */
    public @NotNull String resolveGroupName(@NotNull Player player) {
        RankGroup builtIn = resolveHighestGroup(player);
        if (builtIn.isStaff()) {
            return builtIn.getGroupName();
        }
        if (isLuckPermsAvailable()) {
            try {
                User user = luckPerms.getUserManager().getUser(player.getUniqueId());
                if (user != null && !user.getPrimaryGroup().isBlank()) {
                    return user.getPrimaryGroup().trim().toLowerCase(Locale.ROOT);
                }
            } catch (Throwable ignored) {
            }
        }
        return builtIn.getGroupName();
    }

    /*
     * Resolves the active LuckPerms primary group name for a UUID for YAML lookups.
     */
    public @NotNull String resolveGroupName(@NotNull UUID uuid) {
        Player online = Bukkit.getPlayer(uuid);
        if (online != null) {
            return resolveGroupName(online);
        }
        RankGroup builtIn = resolveHighestGroup(uuid);
        if (builtIn.isStaff()) {
            return builtIn.getGroupName();
        }
        if (isLuckPermsAvailable()) {
            try {
                User user = luckPerms.getUserManager().getUser(uuid);
                if (user != null && !user.getPrimaryGroup().isBlank()) {
                    return user.getPrimaryGroup().trim().toLowerCase(Locale.ROOT);
                }
            } catch (Throwable ignored) {
            }
        }
        return builtIn.getGroupName();
    }

    /*
     * Grants a server-scoped LuckPerms permission node (never global) for opt-in world bypasses.
     */
    public boolean grantScopedPermission(@NotNull UUID playerUuid, @NotNull String nodeKey) {
        if (!isLuckPermsAvailable() || nodeKey.isBlank()) {
            return false;
        }
        try {
            User user = luckPerms.getUserManager().loadUser(playerUuid).join();
            if (user == null) {
                return false;
            }
            user.data().add(Node.builder(nodeKey.trim().toLowerCase(Locale.ROOT))
                    .value(true)
                    .withContext("server", serverId)
                    .build());
            user.getCachedData().invalidate();
            luckPerms.getUserManager().saveUser(user);
            Player online = Bukkit.getPlayer(playerUuid);
            if (online != null) {
                online.recalculatePermissions();
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /*
     * Revokes a server-scoped LuckPerms permission node for a player UUID.
     */
    public boolean revokeScopedPermission(@NotNull UUID playerUuid, @NotNull String nodeKey) {
        if (!isLuckPermsAvailable() || nodeKey.isBlank()) {
            return false;
        }
        try {
            User user = luckPerms.getUserManager().loadUser(playerUuid).join();
            if (user == null) {
                return false;
            }
            user.data().remove(Node.builder(nodeKey.trim().toLowerCase(Locale.ROOT))
                    .value(true)
                    .withContext("server", serverId)
                    .build());
            user.getCachedData().invalidate();
            luckPerms.getUserManager().saveUser(user);
            Player online = Bukkit.getPlayer(playerUuid);
            if (online != null) {
                online.recalculatePermissions();
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
