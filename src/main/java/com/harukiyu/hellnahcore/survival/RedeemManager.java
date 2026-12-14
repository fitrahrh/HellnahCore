package com.harukiyu.hellnahcore.survival;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.database.DatabaseManager;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.message.MessageStatus;
import com.harukiyu.hellnahcore.util.TextUtil;
import org.bukkit.Bukkit;
import org.bukkit.Statistic;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.net.InetSocketAddress;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/*
 * Anti-cheat redeem code engine backed by hn_redeem_codes and hn_redeem_claims.
 * Enforces per-code atomic synchronization, 1x UUID claim, per-IP anti-alt caps,
 * brute-force cooldown/lockout, global max-uses, flexible expiry dates, minimum playtime,
 * and multi-command console reward dispatch.
 */
public final class RedeemManager {

    private static final String CMD_DELIMITER = "\n@@HNCMD@@\n";
    private static final DateTimeFormatter DATE_TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH:mm");

    /*
     * Tracks per-player brute-force failure counts and lockout timestamps.
     */
    private static final class RateLimitState {
        long lastAttemptMs;
        int failedCount;
        long windowStartMs;
        long lockoutUntilMs;
    }

    private final HellnahCore plugin;
    private final DatabaseManager db;
    private final Map<String, RedeemCode> codes = new ConcurrentHashMap<>();
    private final Map<String, Set<UUID>> claimedUuids = new ConcurrentHashMap<>();
    private final Map<String, Map<String, Integer>> claimedIpCounts = new ConcurrentHashMap<>();
    private final Map<String, Object> codeLocks = new ConcurrentHashMap<>();
    private final Map<UUID, RateLimitState> rateLimits = new ConcurrentHashMap<>();

    /*
     * Initializes the redeem manager and loads codes and claim records asynchronously.
     */
    public RedeemManager(@NotNull HellnahCore plugin, @NotNull DatabaseManager db) {
        this.plugin = plugin;
        this.db = db;
        loadAllAsync();
    }

    /*
     * Loads all redeem code definitions and historical claims from SQL asynchronously.
     */
    private void loadAllAsync() {
        db.executeAsync(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("SELECT * FROM " + db.getPrefix() + "redeem_codes");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String codeKey = rs.getString("code").toUpperCase(Locale.ROOT);
                    List<String> cmds = deserializeCommands(rs.getString("commands_json"));
                    RedeemCode rc = new RedeemCode(
                            codeKey,
                            cmds,
                            rs.getInt("max_uses"),
                            rs.getInt("used_count"),
                            rs.getInt("ip_limit"),
                            rs.getInt("min_playtime_minutes"),
                            rs.getLong("expires_at"),
                            rs.getBoolean("enabled"),
                            rs.getString("created_by"),
                            rs.getLong("created_at")
                    );
                    codes.put(codeKey, rc);
                }
            }
            try (PreparedStatement ps = conn.prepareStatement("SELECT code, player_uuid, ip_address FROM " + db.getPrefix() + "redeem_claims");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String codeKey = rs.getString("code").toUpperCase(Locale.ROOT);
                    UUID uuid = UUID.fromString(rs.getString("player_uuid"));
                    String ip = rs.getString("ip_address");
                    claimedUuids.computeIfAbsent(codeKey, k -> ConcurrentHashMap.newKeySet()).add(uuid);
                    claimedIpCounts.computeIfAbsent(codeKey, k -> new ConcurrentHashMap<>())
                            .merge(ip, 1, Integer::sum);
                }
            }
        });
    }

    /*
     * Attempts to redeem a code for a player with full anti-cheat validation and atomic reward execution.
     */
    public void attemptRedeem(@NotNull Player player, @NotNull String rawCode) {
        if (!plugin.getConfig().getBoolean("redeem.enabled", true)) {
            plugin.getMessageService().sendStatus(player, MessageStatus.WARNING, "Redeem codes are currently disabled.");
            return;
        }
        String codeKey = rawCode.trim().toUpperCase(Locale.ROOT);
        if (codeKey.isEmpty() || codeKey.length() > 48) {
            plugin.getMessageService().sendStatus(player, MessageStatus.ERROR, "Invalid redeem code format.");
            return;
        }

        long now = System.currentTimeMillis();
        RateLimitState limit = rateLimits.computeIfAbsent(player.getUniqueId(), k -> new RateLimitState());
        long attemptCdMs = plugin.getConfig().getLong("redeem.attempt-cooldown-seconds", 3L) * 1000L;
        if (limit.lockoutUntilMs > now) {
            long remSec = (limit.lockoutUntilMs - now + 999L) / 1000L;
            plugin.getMessageService().sendStatus(player, MessageStatus.ERROR,
                    "Too many failed redeem attempts! Locked for "
                            + MessageService.hl(MessageStatus.ERROR, TextUtil.formatDuration(remSec)) + ".");
            return;
        }
        if (now - limit.lastAttemptMs < attemptCdMs) {
            plugin.getMessageService().sendStatus(player, MessageStatus.WARNING,
                    "Please wait a moment before trying another redeem code.");
            return;
        }
        limit.lastAttemptMs = now;

        Object lock = codeLocks.computeIfAbsent(codeKey, k -> new Object());
        synchronized (lock) {
            RedeemCode rc = codes.get(codeKey);
            if (rc == null || !rc.isEnabled()) {
                recordFailure(limit, now);
                plugin.getMessageService().sendStatus(player, MessageStatus.ERROR,
                        "Redeem code " + MessageService.hl(MessageStatus.ERROR, codeKey) + " is invalid or disabled!");
                return;
            }
            if (rc.isExpired(now)) {
                recordFailure(limit, now);
                plugin.getMessageService().sendStatus(player, MessageStatus.ERROR,
                        "Redeem code " + MessageService.hl(MessageStatus.ERROR, codeKey) + " has expired!");
                return;
            }
            if (rc.isExhausted()) {
                plugin.getMessageService().sendStatus(player, MessageStatus.ERROR,
                        "Redeem code " + MessageService.hl(MessageStatus.ERROR, codeKey) + " has reached its maximum usage limit!");
                return;
            }
            Set<UUID> claimed = claimedUuids.computeIfAbsent(codeKey, k -> ConcurrentHashMap.newKeySet());
            if (claimed.contains(player.getUniqueId())) {
                plugin.getMessageService().sendStatus(player, MessageStatus.WARNING,
                        "You have already redeemed code " + MessageService.hl(MessageStatus.WARNING, codeKey) + "!");
                return;
            }
            String ip = resolveIp(player);
            Map<String, Integer> ipMap = claimedIpCounts.computeIfAbsent(codeKey, k -> new ConcurrentHashMap<>());
            if (rc.getIpLimit() > 0 && ipMap.getOrDefault(ip, 0) >= rc.getIpLimit()) {
                plugin.getMessageService().sendStatus(player, MessageStatus.ERROR,
                        "Redeem IP limit reached for code " + MessageService.hl(MessageStatus.ERROR, codeKey) + "!");
                return;
            }
            if (rc.getMinPlaytimeMinutes() > 0) {
                int playedMinutes = player.getStatistic(Statistic.PLAY_ONE_MINUTE) / 1200;
                if (playedMinutes < rc.getMinPlaytimeMinutes()) {
                    plugin.getMessageService().sendStatus(player, MessageStatus.ERROR,
                            "You need at least " + MessageService.hl(MessageStatus.ERROR, rc.getMinPlaytimeMinutes() + " minutes")
                                    + " of playtime to redeem this code!");
                    return;
                }
            }
            if (rc.getCommands().isEmpty()) {
                plugin.getMessageService().sendStatus(player, MessageStatus.WARNING,
                        "Redeem code " + MessageService.hl(MessageStatus.WARNING, codeKey) + " has no configured rewards yet.");
                return;
            }

            claimed.add(player.getUniqueId());
            ipMap.merge(ip, 1, Integer::sum);
            rc.incrementUsedCount();
            limit.failedCount = 0;

            persistClaimAsync(rc, player.getUniqueId(), ip, now);

            List<String> commandsToRun = new ArrayList<>(rc.getCommands());
            Bukkit.getGlobalRegionScheduler().run(plugin, task -> {
                for (String rawCmd : commandsToRun) {
                    String cmd = rawCmd
                            .replace("{player}", player.getName())
                            .replace("{uuid}", player.getUniqueId().toString())
                            .replace("{code}", codeKey);
                    if (cmd.startsWith("/")) {
                        cmd = cmd.substring(1);
                    }
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
                }
            });

            plugin.getMessageService().sendStatus(player, MessageStatus.SUCCESS,
                    "Successfully redeemed code " + MessageService.hl(MessageStatus.SUCCESS, codeKey) + "! Rewards delivered.");
        }
    }

    /*
     * Creates a new redeem code and persists it asynchronously to hn_redeem_codes.
     */
    public boolean createCode(@NotNull String rawCode,
                              int maxUses,
                              long expiresAtMs,
                              int ipLimit,
                              @NotNull String createdBy) {
        String key = rawCode.trim().toUpperCase(Locale.ROOT);
        if (!key.matches("^[A-Z0-9_-]{3,48}$") || codes.containsKey(key)) {
            return false;
        }
        RedeemCode rc = new RedeemCode(key, List.of(), maxUses, 0, ipLimit, 0, expiresAtMs, true, createdBy, System.currentTimeMillis());
        codes.put(key, rc);
        saveCodeAsync(rc);
        return true;
    }

    /*
     * Appends a console reward command to an existing redeem code.
     */
    public boolean addCommand(@NotNull String rawCode, @NotNull String command) {
        RedeemCode rc = codes.get(rawCode.trim().toUpperCase(Locale.ROOT));
        if (rc == null) {
            return false;
        }
        rc.getCommands().add(command.trim());
        saveCodeAsync(rc);
        return true;
    }

    /*
     * Removes a 1-based reward command index from an existing redeem code.
     */
    public boolean removeCommand(@NotNull String rawCode, int oneBasedIdx) {
        RedeemCode rc = codes.get(rawCode.trim().toUpperCase(Locale.ROOT));
        if (rc == null) {
            return false;
        }
        int idx = oneBasedIdx - 1;
        if (idx < 0 || idx >= rc.getCommands().size()) {
            return false;
        }
        rc.getCommands().remove(idx);
        saveCodeAsync(rc);
        return true;
    }

    /*
     * Updates expiration timestamp on an existing redeem code.
     */
    public boolean setExpiry(@NotNull String rawCode, long expiresAtMs) {
        RedeemCode rc = codes.get(rawCode.trim().toUpperCase(Locale.ROOT));
        if (rc == null) {
            return false;
        }
        rc.setExpiresAtMs(expiresAtMs);
        saveCodeAsync(rc);
        return true;
    }

    /*
     * Updates global max-uses cap on an existing redeem code.
     */
    public boolean setMaxUses(@NotNull String rawCode, int maxUses) {
        RedeemCode rc = codes.get(rawCode.trim().toUpperCase(Locale.ROOT));
        if (rc == null) {
            return false;
        }
        rc.setMaxUses(maxUses);
        saveCodeAsync(rc);
        return true;
    }

    /*
     * Updates per-IP claim cap on an existing redeem code.
     */
    public boolean setIpLimit(@NotNull String rawCode, int ipLimit) {
        RedeemCode rc = codes.get(rawCode.trim().toUpperCase(Locale.ROOT));
        if (rc == null) {
            return false;
        }
        rc.setIpLimit(ipLimit);
        saveCodeAsync(rc);
        return true;
    }

    /*
     * Updates minimum playtime gate (minutes) on an existing redeem code.
     */
    public boolean setMinPlaytime(@NotNull String rawCode, int minutes) {
        RedeemCode rc = codes.get(rawCode.trim().toUpperCase(Locale.ROOT));
        if (rc == null) {
            return false;
        }
        rc.setMinPlaytimeMinutes(minutes);
        saveCodeAsync(rc);
        return true;
    }

    /*
     * Toggles a redeem code enabled/disabled.
     */
    public @Nullable Boolean toggleCode(@NotNull String rawCode) {
        RedeemCode rc = codes.get(rawCode.trim().toUpperCase(Locale.ROOT));
        if (rc == null) {
            return null;
        }
        rc.setEnabled(!rc.isEnabled());
        saveCodeAsync(rc);
        return rc.isEnabled();
    }

    /*
     * Permanently deletes a redeem code and its historical claim rows.
     */
    public boolean deleteCode(@NotNull String rawCode) {
        String key = rawCode.trim().toUpperCase(Locale.ROOT);
        if (codes.remove(key) == null) {
            return false;
        }
        claimedUuids.remove(key);
        claimedIpCounts.remove(key);
        db.executeAsync(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM " + db.getPrefix() + "redeem_codes WHERE code = ?")) {
                ps.setString(1, key);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM " + db.getPrefix() + "redeem_claims WHERE code = ?")) {
                ps.setString(1, key);
                ps.executeUpdate();
            }
        });
        return true;
    }

    /*
     * Looks up a redeem code by case-insensitive key.
     */
    public @Nullable RedeemCode getCode(@NotNull String rawCode) {
        return codes.get(rawCode.trim().toUpperCase(Locale.ROOT));
    }

    /*
     * Returns all registered redeem codes.
     */
    public @NotNull Collection<RedeemCode> getCodes() {
        return Collections.unmodifiableCollection(codes.values());
    }

    /*
     * Parses flexible expiry specs: never, 0, duration (7d/2h), YYYY-MM-DD, or YYYY-MM-DD_HH:mm.
     */
    public long parseExpirySpec(@NotNull String raw) {
        String s = raw.trim();
        if (s.equalsIgnoreCase("never") || s.equals("0") || s.equals("-1")) {
            return 0L;
        }
        long durSec = TextUtil.parseDurationSeconds(s);
        if (durSec > 0L) {
            return System.currentTimeMillis() + (durSec * 1000L);
        }
        ZoneId zone;
        try {
            zone = ZoneId.of(plugin.getConfig().getString("redeem.timezone", "Asia/Jakarta"));
        } catch (Exception ignored) {
            zone = ZoneId.of("Asia/Jakarta");
        }
        try {
            if (s.contains("_")) {
                return LocalDateTime.parse(s, DATE_TIME_FMT).atZone(zone).toInstant().toEpochMilli();
            }
            return LocalDate.parse(s).atTime(23, 59, 59).atZone(zone).toInstant().toEpochMilli();
        } catch (Exception ignored) {
            return -1L;
        }
    }

    /*
     * Records a failed brute-force attempt and triggers lockout when the threshold is exceeded.
     */
    private void recordFailure(@NotNull RateLimitState limit, long now) {
        long windowMs = plugin.getConfig().getLong("redeem.failed-window-seconds", 300L) * 1000L;
        int maxFails = plugin.getConfig().getInt("redeem.max-failed-attempts", 5);
        long lockoutMs = plugin.getConfig().getLong("redeem.lockout-seconds", 300L) * 1000L;

        if (now - limit.windowStartMs > windowMs) {
            limit.windowStartMs = now;
            limit.failedCount = 1;
        } else {
            limit.failedCount++;
        }
        if (limit.failedCount >= maxFails) {
            limit.lockoutUntilMs = now + lockoutMs;
            limit.failedCount = 0;
        }
    }

    /*
     * Upserts a redeem code definition into hn_redeem_codes asynchronously.
     */
    private void saveCodeAsync(@NotNull RedeemCode rc) {
        String serialized = serializeCommands(rc.getCommands());
        db.executeAsync(conn -> {
            String sql = db.isMysql()
                    ? "INSERT INTO " + db.getPrefix() + "redeem_codes (code, commands_json, max_uses, used_count, ip_limit, min_playtime_minutes, expires_at, enabled, created_by, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE commands_json=VALUES(commands_json), max_uses=VALUES(max_uses), used_count=VALUES(used_count), ip_limit=VALUES(ip_limit), min_playtime_minutes=VALUES(min_playtime_minutes), expires_at=VALUES(expires_at), enabled=VALUES(enabled)"
                    : "INSERT OR REPLACE INTO " + db.getPrefix() + "redeem_codes (code, commands_json, max_uses, used_count, ip_limit, min_playtime_minutes, expires_at, enabled, created_by, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, rc.getCode());
                ps.setString(2, serialized);
                ps.setInt(3, rc.getMaxUses());
                ps.setInt(4, rc.getUsedCount());
                ps.setInt(5, rc.getIpLimit());
                ps.setInt(6, rc.getMinPlaytimeMinutes());
                ps.setLong(7, rc.getExpiresAtMs());
                ps.setBoolean(8, rc.isEnabled());
                ps.setString(9, rc.getCreatedBy());
                ps.setLong(10, rc.getCreatedAtMs());
                ps.executeUpdate();
            }
        });
    }

    /*
     * Persists a successful player claim into hn_redeem_claims and updates used_count in hn_redeem_codes.
     */
    private void persistClaimAsync(@NotNull RedeemCode rc, @NotNull UUID uuid, @NotNull String ip, long claimedAt) {
        db.executeAsync(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO " + db.getPrefix() + "redeem_claims (code, player_uuid, ip_address, claimed_at) VALUES (?, ?, ?, ?)")) {
                ps.setString(1, rc.getCode());
                ps.setString(2, uuid.toString());
                ps.setString(3, ip);
                ps.setLong(4, claimedAt);
                ps.executeUpdate();
            }
            try (PreparedStatement upd = conn.prepareStatement(
                    "UPDATE " + db.getPrefix() + "redeem_codes SET used_count = ? WHERE code = ?")) {
                upd.setInt(1, rc.getUsedCount());
                upd.setString(2, rc.getCode());
                upd.executeUpdate();
            }
        });
    }

    /*
     * Resolves a normalized IP address string for per-IP anti-alt enforcement.
     */
    private @NotNull String resolveIp(@NotNull Player player) {
        InetSocketAddress addr = player.getAddress();
        if (addr == null || addr.getAddress() == null) {
            return "unknown";
        }
        return addr.getAddress().getHostAddress();
    }

    /*
     * Serializes reward commands into a safe multi-command text payload.
     */
    private @NotNull String serializeCommands(@NotNull List<String> cmds) {
        return String.join(CMD_DELIMITER, cmds);
    }

    /*
     * Deserializes stored reward commands back into an ordered list.
     */
    private @NotNull List<String> deserializeCommands(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        String[] parts = raw.split(java.util.regex.Pattern.quote(CMD_DELIMITER));
        List<String> list = new ArrayList<>();
        for (String part : parts) {
            if (!part.isBlank()) {
                list.add(part.trim());
            }
        }
        return list;
    }
}
