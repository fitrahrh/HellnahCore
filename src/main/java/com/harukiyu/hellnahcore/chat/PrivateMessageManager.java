package com.harukiyu.hellnahcore.chat;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.database.PlayerData;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.message.MessageStatus;
import com.harukiyu.hellnahcore.util.TextUtil;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/*
 * Handles /msg, /reply (/r), /msgtoggle, /socialspy, and /sc (Staff Chat).
 */
public final class PrivateMessageManager {

    private final HellnahCore plugin;
    private final Map<UUID, UUID> lastReply = new ConcurrentHashMap<>();
    private final Set<UUID> staffChatToggled = ConcurrentHashMap.newKeySet();

    /*
     * Creates the private messaging manager bound to HellnahCore.
     */
    public PrivateMessageManager(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    /*
     * Sends a private message between two players respecting /vanish and /msgtoggle.
     */
    public boolean sendPrivateMessage(@NotNull Player sender, @NotNull Player target, @NotNull String message) {
        if (sender.getUniqueId().equals(target.getUniqueId())) {
            plugin.getMessageService().sendKey(sender, "general.cannot_target_self");
            return false;
        }
        if (!plugin.getVanishManager().canSee(sender, target)) {
            plugin.getMessageService().sendKey(sender, "general.player_not_found",
                    Placeholder.unparsed("player", target.getName()));
            return false;
        }
        PlayerData targetData = plugin.getPlayerDataManager().getData(target);
        boolean staffBypass = plugin.getConfig().getBoolean("messaging.staff-bypass-msgtoggle", true)
                && plugin.getPermissionService().isHelperOrAbove(sender);
        if (!targetData.isMsgEnabled() && !staffBypass) {
            plugin.getMessageService().sendKey(sender, "msg.disabled_target",
                    Placeholder.unparsed("target", target.getName()));
            return false;
        }

        plugin.getMessageService().sendKey(sender, "msg.format_to",
                Placeholder.unparsed("target", target.getName()),
                Placeholder.unparsed("message", message));
        plugin.getMessageService().sendKey(target, "msg.format_from",
                Placeholder.unparsed("sender", sender.getName()),
                Placeholder.unparsed("message", message));

        if (plugin.getConfig().getBoolean("messaging.notification-sound", true)) {
            target.playSound(target.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.2f);
        }
        lastReply.put(sender.getUniqueId(), target.getUniqueId());
        lastReply.put(target.getUniqueId(), sender.getUniqueId());

        String spyLine = "[Spy] " + MessageService.hl(MessageStatus.INFO, sender.getName())
                + " -> " + MessageService.hl(MessageStatus.INFO, target.getName())
                + ": " + TextUtil.escape(message);
        for (Player staff : Bukkit.getOnlinePlayers()) {
            if (staff.equals(sender) || staff.equals(target)) {
                continue;
            }
            if (plugin.getPermissionService().isHelperOrAbove(staff)
                    && plugin.getPlayerDataManager().getData(staff).isSocialSpy()) {
                plugin.getMessageService().sendStatus(staff, MessageStatus.INFO, spyLine);
            }
        }
        return true;
    }

    /*
     * Replies to the sender's last private message conversation partner.
     */
    public boolean reply(@NotNull Player sender, @NotNull String message) {
        UUID partnerId = lastReply.get(sender.getUniqueId());
        if (partnerId == null) {
            plugin.getMessageService().sendKey(sender, "msg.no_reply");
            return false;
        }
        Player partner = Bukkit.getPlayer(partnerId);
        if (partner == null || !partner.isOnline() || !plugin.getVanishManager().canSee(sender, partner)) {
            plugin.getMessageService().sendKey(sender, "msg.no_reply");
            return false;
        }
        return sendPrivateMessage(sender, partner, message);
    }

    /*
     * Toggles incoming private message reception and persists asynchronously.
     */
    public void toggleMessages(@NotNull Player player) {
        PlayerData data = plugin.getPlayerDataManager().getData(player);
        boolean next = !data.isMsgEnabled();
        data.setMsgEnabled(next);
        plugin.getPlayerDataManager().saveAsync(data);
        plugin.getMessageService().sendKey(player, "msg.toggle_state",
                Placeholder.unparsed("state", next ? "ON" : "OFF"));
    }

    /*
     * Toggles staff SocialSpy visibility and persists asynchronously.
     */
    public void toggleSocialSpy(@NotNull Player staff) {
        PlayerData data = plugin.getPlayerDataManager().getData(staff);
        boolean next = !data.isSocialSpy();
        data.setSocialSpy(next);
        plugin.getPlayerDataManager().saveAsync(data);
        plugin.getMessageService().sendStatus(staff, MessageStatus.CONFIRM,
                "SocialSpy: " + MessageService.hl(MessageStatus.CONFIRM, next ? "ON" : "OFF"));
    }

    /*
     * Returns whether a staff member has persistent Staff Chat mode toggled on.
     */
    public boolean isStaffChatToggled(@NotNull UUID uuid) {
        return staffChatToggled.contains(uuid);
    }

    /*
     * Toggles Staff Chat mode for an online staff player.
     */
    public boolean toggleStaffChat(@NotNull Player player) {
        if (!staffChatToggled.add(player.getUniqueId())) {
            staffChatToggled.remove(player.getUniqueId());
            return false;
        }
        return true;
    }

    /*
     * Broadcasts a Staff Chat message to all online group.helper+ staff and console.
     */
    public void sendStaffChat(@NotNull CommandSender sender, @NotNull String message) {
        String body = "[Staff] " + MessageService.hl(MessageStatus.INFO, sender.getName())
                + ": " + TextUtil.escape(message);
        for (Player staff : Bukkit.getOnlinePlayers()) {
            if (plugin.getPermissionService().isHelperOrAbove(staff)) {
                plugin.getMessageService().sendStatus(staff, MessageStatus.INFO, body);
            }
        }
        plugin.getMessageService().sendStatus(Bukkit.getConsoleSender(), MessageStatus.INFO, body);
    }
}
