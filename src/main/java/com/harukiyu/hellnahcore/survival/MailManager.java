package com.harukiyu.hellnahcore.survival;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.database.DatabaseManager;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.message.MessageStatus;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jetbrains.annotations.NotNull;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/*
 * Asynchronous offline player mail manager backed by hn_mail.
 * Supports /mail send, /mail read, /mail clear, /mail sendall, and login unread alerts.
 */
public final class MailManager implements Listener {

    /*
     * Immutable offline mail record loaded from hn_mail.
     */
    public record MailEntry(
            @NotNull String id,
            @NotNull String senderName,
            @NotNull String message,
            long sentAt,
            boolean read
    ) {
    }

    private final HellnahCore plugin;
    private final DatabaseManager db;
    private final Map<UUID, Integer> unreadCache = new ConcurrentHashMap<>();

    /*
     * Constructs the offline mail manager bound to DatabaseManager.
     */
    public MailManager(@NotNull HellnahCore plugin, @NotNull DatabaseManager db) {
        this.plugin = plugin;
        this.db = db;
    }

    /*
     * Returns the cached unread mail count for PlaceholderAPI and login notices.
     */
    public int getUnreadCount(@NotNull UUID uuid) {
        return unreadCache.getOrDefault(uuid, 0);
    }

    /*
     * Loads unread mail count on player join and notifies the player with platform-safe links.
     */
    @EventHandler
    public void onJoin(@NotNull PlayerJoinEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        db.executeAsync(conn -> {
            int count = 0;
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT COUNT(*) FROM " + db.getPrefix() + "mail WHERE recipient_uuid = ? AND is_read = FALSE")) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        count = rs.getInt(1);
                    }
                }
            }
            unreadCache.put(uuid, count);
            if (count > 0) {
                int finalCount = count;
                player.getScheduler().runDelayed(plugin, task -> plugin.getMessageService().sendPlatformKey(
                        player,
                        "mail.unread_java",
                        "mail.unread_bedrock",
                        Placeholder.unparsed("count", String.valueOf(finalCount))
                ), null, 40L);
            }
        });
    }

    /*
     * Clears cached unread count when a player disconnects.
     */
    @EventHandler
    public void onQuit(@NotNull PlayerQuitEvent event) {
        unreadCache.remove(event.getPlayer().getUniqueId());
    }

    /*
     * Sends an offline mail message to a target player and notifies them immediately if online.
     */
    public void sendMail(@NotNull CommandSender sender, @NotNull String targetName, @NotNull String message) {
        OfflinePlayer target = Bukkit.getPlayerExact(targetName);
        if (target == null) {
            target = Bukkit.getOfflinePlayerIfCached(targetName);
        }
        if (target == null || (!target.hasPlayedBefore() && !target.isOnline())) {
            plugin.getMessageService().sendStatus(sender, MessageStatus.ERROR,
                    "Player " + MessageService.hl(MessageStatus.ERROR, targetName) + " was not found!");
            return;
        }
        UUID recipientId = target.getUniqueId();
        String recipientName = target.getName() != null ? target.getName() : targetName;
        String senderName = sender.getName();
        String mailId = UUID.randomUUID().toString();
        long now = System.currentTimeMillis();

        db.executeAsync(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO " + db.getPrefix() + "mail (id, recipient_uuid, sender_name, message, sent_at, is_read) VALUES (?, ?, ?, ?, ?, FALSE)")) {
                ps.setString(1, mailId);
                ps.setString(2, recipientId.toString());
                ps.setString(3, senderName);
                ps.setString(4, message);
                ps.setLong(5, now);
                ps.executeUpdate();
            }
            unreadCache.merge(recipientId, 1, Integer::sum);
        });

        plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                "Mail sent to " + MessageService.hl(MessageStatus.SUCCESS, recipientName) + ".");

        Player online = target.getPlayer();
        if (online != null && online.isOnline()) {
            plugin.getMessageService().sendStatus(online, MessageStatus.INFO,
                    "New mail received from " + MessageService.hl(MessageStatus.INFO, senderName)
                            + "! Type " + MessageService.hl(MessageStatus.INFO, "/mail read") + " to open.");
        }
    }

    /*
     * Sends an announcement mail to every online player (admin only).
     */
    public void sendAll(@NotNull CommandSender sender, @NotNull String message) {
        String senderName = sender.getName();
        long now = System.currentTimeMillis();
        List<Player> recipients = new ArrayList<>(Bukkit.getOnlinePlayers());
        db.executeAsync(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO " + db.getPrefix() + "mail (id, recipient_uuid, sender_name, message, sent_at, is_read) VALUES (?, ?, ?, ?, ?, FALSE)")) {
                for (Player target : recipients) {
                    ps.setString(1, UUID.randomUUID().toString());
                    ps.setString(2, target.getUniqueId().toString());
                    ps.setString(3, senderName);
                    ps.setString(4, message);
                    ps.setLong(5, now);
                    ps.addBatch();
                    unreadCache.merge(target.getUniqueId(), 1, Integer::sum);
                }
                ps.executeBatch();
            }
        });
        plugin.getMessageService().sendStatus(sender, MessageStatus.SUCCESS,
                "Broadcast mail delivered to " + MessageService.hl(MessageStatus.SUCCESS, String.valueOf(recipients.size())) + " online players.");
    }

    /*
     * Reads all mail messages in a player's inbox asynchronously and marks them as read.
     */
    public void readMail(@NotNull Player player) {
        UUID uuid = player.getUniqueId();
        db.executeAsync(conn -> {
            List<MailEntry> entries = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT id, sender_name, message, sent_at, is_read FROM " + db.getPrefix()
                            + "mail WHERE recipient_uuid = ? ORDER BY sent_at DESC LIMIT 20")) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        entries.add(new MailEntry(
                                rs.getString("id"),
                                rs.getString("sender_name"),
                                rs.getString("message"),
                                rs.getLong("sent_at"),
                                rs.getBoolean("is_read")
                        ));
                    }
                }
            }
            try (PreparedStatement upd = conn.prepareStatement(
                    "UPDATE " + db.getPrefix() + "mail SET is_read = TRUE WHERE recipient_uuid = ? AND is_read = FALSE")) {
                upd.setString(1, uuid.toString());
                upd.executeUpdate();
            }
            unreadCache.put(uuid, 0);

            player.getScheduler().run(plugin, task -> {
                if (entries.isEmpty()) {
                    plugin.getMessageService().sendStatus(player, MessageStatus.INFO, "Your mail inbox is empty.");
                    return;
                }
                SimpleDateFormat fmt = new SimpleDateFormat("MM-dd HH:mm");
                StringBuilder sb = new StringBuilder("Your Mail Inbox (" + entries.size() + "):");
                for (MailEntry entry : entries) {
                    sb.append("<newline>[")
                            .append(fmt.format(new Date(entry.sentAt())))
                            .append("] ")
                            .append(MessageService.hl(MessageStatus.INFO, entry.senderName()))
                            .append(": ")
                            .append(MessageService.hl(MessageStatus.INFO, entry.message()));
                }
                plugin.getMessageService().sendStatus(player, MessageStatus.INFO, sb.toString());
            }, null);
        });
    }

    /*
     * Deletes all mail messages in the player's inbox asynchronously.
     */
    public void clearMail(@NotNull Player player) {
        UUID uuid = player.getUniqueId();
        unreadCache.put(uuid, 0);
        db.executeAsync(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM " + db.getPrefix() + "mail WHERE recipient_uuid = ?")) {
                ps.setString(1, uuid.toString());
                ps.executeUpdate();
            }
        });
        plugin.getMessageService().sendStatus(player, MessageStatus.WARNING, "Your mail inbox has been cleared.");
    }
}
