package com.harukiyu.hellnahcore.quest;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.database.DatabaseManager;
import com.harukiyu.hellnahcore.database.PlayerData;
import com.harukiyu.hellnahcore.economy.CurrencyDefinition;
import com.harukiyu.hellnahcore.util.TextUtil;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/*
 * Manages the 150-quest Survival Daily Quest system (/quest):
 * assigns 6 random daily quests per player (WIB midnight reset), enforces strictly
 * 1 active quest at a time with 1 dedicated BossBar, and awards Vanilla items,
 * money, Player Level EXP, and Guild EXP (wasted if player has no Guild).
 */
public final class QuestManager {

    private final HellnahCore plugin;
    private final DatabaseManager db;
    private final File file;
    private final Map<String, QuestDefinition> catalog = new LinkedHashMap<>();
    private final Map<UUID, String> playerDateCache = new ConcurrentHashMap<>();
    private final Map<UUID, List<PlayerQuestEntry>> playerDailyQuests = new ConcurrentHashMap<>();
    private final Map<UUID, BossBar> activeBossBars = new ConcurrentHashMap<>();
    private final Set<String> placedBlocks = ConcurrentHashMap.newKeySet();

    private boolean enabled = true;
    private int dailyCount = 6;
    private ZoneId zoneId = ZoneId.of("Asia/Jakarta");

    /*
     * Initializes the QuestManager and loads the 150-quest catalog from quests.yml.
     */
    public QuestManager(@NotNull HellnahCore plugin, @NotNull DatabaseManager db) {
        this.plugin = plugin;
        this.db = db;
        this.file = new File(plugin.getDataFolder(), "quests.yml");
        reload();
    }

    /*
     * Reloads quest catalog and daily configuration from config.yml and quests.yml.
     */
    public synchronized void reload() {
        this.enabled = plugin.getConfig().getBoolean("quest.enabled", true);
        this.dailyCount = Math.max(1, Math.min(12, plugin.getConfig().getInt("quest.daily-count", 6)));
        try {
            this.zoneId = ZoneId.of(plugin.getConfig().getString("quest.timezone", "Asia/Jakarta"));
        } catch (Exception ignored) {
            this.zoneId = ZoneId.of("Asia/Jakarta");
        }

        plugin.getConfigManager().ensureResource("quests.yml");
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        catalog.clear();
        ConfigurationSection sec = yaml.getConfigurationSection("quests");
        if (sec == null) {
            return;
        }
        for (String id : sec.getKeys(false)) {
            ConfigurationSection sub = sec.getConfigurationSection(id);
            if (sub == null) {
                continue;
            }
            QuestObjectiveType type = parseObjective(sub.getString("objective-type", "BREAK_BLOCK"));
            Material icon = Material.matchMaterial(sub.getString("icon", "BOOK"));
            if (icon == null || icon.isAir()) {
                icon = Material.BOOK;
            }
            String fallbackDesc = sub.getString("description", "");
            String descEn = sub.getString("description-en", fallbackDesc);
            String descId = sub.getString("description-id", fallbackDesc);
            QuestDefinition def = new QuestDefinition(
                    id.trim().toLowerCase(Locale.ROOT),
                    sub.getString("name", id),
                    descEn,
                    descId,
                    icon,
                    type,
                    sub.getString("target-key", "").trim().toUpperCase(Locale.ROOT),
                    Math.max(1, sub.getInt("target-count", 1)),
                    Math.max(0.0, sub.getDouble("reward-money", 100.0)),
                    Math.max(0L, sub.getLong("reward-level-exp", 80L)),
                    Math.max(0L, sub.getLong("reward-guild-exp", 120L)),
                    List.copyOf(sub.getStringList("reward-items"))
            );
            catalog.put(def.id(), def);
        }
    }

    /*
     * Returns whether the Daily Quest system is enabled.
     */
    public boolean isEnabled() {
        return enabled;
    }

    /*
     * Returns the total number of quests loaded in the catalog.
     */
    public int getCatalogSize() {
        return catalog.size();
    }

    /*
     * Looks up a quest definition by ID.
     */
    public @Nullable QuestDefinition getDefinition(@NotNull String questId) {
        return catalog.get(questId.toLowerCase(Locale.ROOT));
    }

    /*
     * Returns today's ISO date string in the configured timezone.
     */
    public @NotNull String getTodayKey() {
        return LocalDate.now(zoneId).toString();
    }

    /*
     * Loads or generates today's 6 daily quests for a player and refreshes their BossBar.
     */
    public @NotNull List<PlayerQuestEntry> getDailyQuests(@NotNull Player player) {
        UUID uuid = player.getUniqueId();
        String today = getTodayKey();
        if (today.equals(playerDateCache.get(uuid)) && playerDailyQuests.containsKey(uuid)) {
            return playerDailyQuests.get(uuid);
        }
        List<PlayerQuestEntry> loaded = loadFromDbSync(uuid, today);
        if (loaded.isEmpty()) {
            loaded = generateDailySet(uuid, today);
            saveAllEntriesAsync(uuid, today, loaded);
        }
        playerDateCache.put(uuid, today);
        playerDailyQuests.put(uuid, loaded);
        refreshBossBar(player);
        return loaded;
    }

    /*
     * Returns the player's currently ACTIVE quest entry, or null if none is active.
     */
    public @Nullable PlayerQuestEntry getActiveQuest(@NotNull Player player) {
        for (PlayerQuestEntry entry : getDailyQuests(player)) {
            if (entry.getStatus() == QuestStatus.ACTIVE) {
                return entry;
            }
        }
        return null;
    }

    /*
     * Activates one of today's quests, enforcing strictly 1 focused active quest and 1 BossBar.
     */
    public boolean acceptQuest(@NotNull Player player, @NotNull String questId, boolean forceSwitch) {
        List<PlayerQuestEntry> entries = getDailyQuests(player);
        PlayerQuestEntry target = null;
        PlayerQuestEntry currentActive = null;
        for (PlayerQuestEntry e : entries) {
            if (e.getQuestId().equalsIgnoreCase(questId)) {
                target = e;
            }
            if (e.getStatus() == QuestStatus.ACTIVE) {
                currentActive = e;
            }
        }
        if (target == null || target.getStatus() == QuestStatus.COMPLETED) {
            return false;
        }
        if (target.getStatus() == QuestStatus.ACTIVE) {
            refreshBossBar(player);
            return true;
        }
        if (currentActive != null) {
            if (!forceSwitch) {
                QuestDefinition activeDef = getDefinition(currentActive.getQuestId());
                plugin.getMessageService().sendKey(player, "quest.already_active",
                        Placeholder.unparsed("quest", activeDef != null ? activeDef.name() : currentActive.getQuestId()));
                return false;
            }
            currentActive.setStatus(QuestStatus.AVAILABLE);
            saveEntryAsync(player.getUniqueId(), getTodayKey(), currentActive);
        }

        target.setStatus(QuestStatus.ACTIVE);
        saveEntryAsync(player.getUniqueId(), getTodayKey(), target);
        QuestDefinition def = getDefinition(target.getQuestId());
        plugin.getMessageService().sendKey(player, "quest.accepted",
                Placeholder.unparsed("quest", def != null ? def.name() : target.getQuestId()));
        refreshBossBar(player);
        return true;
    }

    /*
     * Pauses the player's currently active quest back to AVAILABLE and hides the BossBar.
     */
    public void pauseQuest(@NotNull Player player, @NotNull String questId) {
        for (PlayerQuestEntry e : getDailyQuests(player)) {
            if (e.getQuestId().equalsIgnoreCase(questId) && e.getStatus() == QuestStatus.ACTIVE) {
                e.setStatus(QuestStatus.AVAILABLE);
                saveEntryAsync(player.getUniqueId(), getTodayKey(), e);
                QuestDefinition def = getDefinition(e.getQuestId());
                plugin.getMessageService().sendKey(player, "quest.paused",
                        Placeholder.unparsed("quest", def != null ? def.name() : questId));
                hideBossBar(player);
                return;
            }
        }
    }

    /*
     * Handles direct item delivery from the /quest detail dialog (zero NPC required).
     */
    public boolean deliverItems(@NotNull Player player, @NotNull String questId) {
        PlayerQuestEntry active = getActiveQuest(player);
        if (active == null || !active.getQuestId().equalsIgnoreCase(questId)) {
            return false;
        }
        QuestDefinition def = getDefinition(active.getQuestId());
        if (def == null || def.objectiveType() != QuestObjectiveType.DELIVER_ITEM) {
            return false;
        }
        Material mat = Material.matchMaterial(def.targetKey());
        if (mat == null || mat.isAir()) {
            return false;
        }
        int remaining = Math.max(0, def.targetCount() - active.getProgress());
        if (remaining <= 0) {
            completeQuest(player, active, def);
            return true;
        }
        int available = countMaterial(player, mat);
        if (available <= 0) {
            plugin.getMessageService().sendKey(player, "quest.deliver_missing",
                    Placeholder.unparsed("item", mat.name()),
                    Placeholder.unparsed("need", String.valueOf(remaining)));
            return false;
        }
        int toConsume = Math.min(remaining, available);
        removeMaterial(player, mat, toConsume);
        recordProgress(player, QuestObjectiveType.DELIVER_ITEM, mat.name(), toConsume);
        return true;
    }

    /*
     * Advances progress on the player's single focused ACTIVE quest if objective and target match.
     */
    public void recordProgress(@NotNull Player player,
                               @NotNull QuestObjectiveType type,
                               @NotNull String targetKey,
                               int amount) {
        if (!enabled || amount <= 0) {
            return;
        }
        PlayerQuestEntry active = getActiveQuest(player);
        if (active == null || active.getStatus() != QuestStatus.ACTIVE) {
            return;
        }
        QuestDefinition def = getDefinition(active.getQuestId());
        if (def == null || def.objectiveType() != type) {
            return;
        }
        if (!matchesTarget(def.targetKey(), targetKey)) {
            return;
        }
        int next = Math.min(def.targetCount(), active.getProgress() + amount);
        if (next == active.getProgress()) {
            return;
        }
        active.setProgress(next);
        if (next >= def.targetCount()) {
            completeQuest(player, active, def);
        } else {
            saveEntryAsync(player.getUniqueId(), getTodayKey(), active);
            refreshBossBar(player);
        }
    }

    /*
     * Marks a quest completed, hides its BossBar, and distributes all 4 reward pillars.
     */
    private void completeQuest(@NotNull Player player, @NotNull PlayerQuestEntry entry, @NotNull QuestDefinition def) {
        entry.setProgress(def.targetCount());
        entry.setStatus(QuestStatus.COMPLETED);
        saveEntryAsync(player.getUniqueId(), getTodayKey(), entry);
        hideBossBar(player);

        CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
        if (def.rewardMoney() > 0.0) {
            plugin.getEconomyManager().deposit(player.getUniqueId(), player.getName(), primary.id(), def.rewardMoney());
        }
        for (String spec : def.rewardItems()) {
            String[] parts = spec.split(":");
            Material mat = Material.matchMaterial(parts[0].trim().toUpperCase(Locale.ROOT));
            if (mat == null || mat.isAir()) {
                continue;
            }
            int qty = 1;
            if (parts.length >= 2) {
                try {
                    qty = Math.max(1, Math.min(64, Integer.parseInt(parts[1].trim())));
                } catch (NumberFormatException ignored) {
                }
            }
            Map<Integer, ItemStack> overflow = player.getInventory().addItem(new ItemStack(mat, qty));
            for (ItemStack drop : overflow.values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), drop);
            }
        }

        if (def.rewardLevelExp() > 0L) {
            plugin.getLevelManager().addExp(player, def.rewardLevelExp(), false);
        }

        boolean hasGuild = plugin.getGuildManager().awardQuestExp(player, def.rewardGuildExp());
        plugin.getMessageService().sendKey(player, "quest.completed",
                Placeholder.unparsed("quest", def.name()),
                Placeholder.unparsed("money", primary.format(def.rewardMoney())),
                Placeholder.unparsed("level_exp", String.valueOf(def.rewardLevelExp())),
                Placeholder.unparsed("guild_exp", String.valueOf(def.rewardGuildExp())));
        if (!hasGuild && def.rewardGuildExp() > 0L) {
            plugin.getMessageService().sendKey(player, "quest.guild_exp_wasted",
                    Placeholder.unparsed("guild_exp", String.valueOf(def.rewardGuildExp())));
        }

        PlayerData pd = plugin.getPlayerDataManager().get(player.getUniqueId());
        if (pd == null || pd.isServerSoundsEnabled()) {
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.2f);
        }
    }

    /*
     * Updates or creates the single active Quest BossBar for the player.
     */
    public void refreshBossBar(@NotNull Player player) {
        PlayerQuestEntry active = getActiveQuest(player);
        if (active == null) {
            hideBossBar(player);
            return;
        }
        QuestDefinition def = getDefinition(active.getQuestId());
        if (def == null) {
            hideBossBar(player);
            return;
        }
        float ratio = Math.max(0.0f, Math.min(1.0f, (float) active.getProgress() / (float) Math.max(1, def.targetCount())));
        String barRaw = plugin.getLanguageManager().getRaw("dialog.quest_bossbar", player);
        net.kyori.adventure.text.Component title = TextUtil.parse(barRaw,
                Placeholder.unparsed("quest", def.name()),
                Placeholder.unparsed("progress", String.valueOf(active.getProgress())),
                Placeholder.unparsed("target", String.valueOf(def.targetCount())));

        BossBar bar = activeBossBars.computeIfAbsent(player.getUniqueId(),
                id -> BossBar.bossBar(title, ratio, BossBar.Color.YELLOW, BossBar.Overlay.NOTCHED_10));
        bar.name(title);
        bar.progress(ratio);
        player.showBossBar(bar);
    }

    /*
     * Hides and removes any active Quest BossBar from a player.
     */
    public void hideBossBar(@NotNull Player player) {
        BossBar bar = activeBossBars.remove(player.getUniqueId());
        if (bar != null) {
            player.hideBossBar(bar);
        }
    }

    /*
     * Records a player-placed block coordinate to guard against break-block quest exploits.
     */
    public void markPlacedBlock(@NotNull String world, int x, int y, int z) {
        if (placedBlocks.size() > 50_000) {
            placedBlocks.clear();
        }
        placedBlocks.add(world + ":" + x + ":" + y + ":" + z);
    }

    /*
     * Consumes a placed block marker; returns true if the block was player-placed.
     */
    public boolean consumePlacedBlock(@NotNull String world, int x, int y, int z) {
        return placedBlocks.remove(world + ":" + x + ":" + y + ":" + z);
    }

    /*
     * Cleans up active BossBars and caches on player disconnect.
     */
    public void handleQuit(@NotNull Player player) {
        hideBossBar(player);
    }

    /*
     * Hides all active BossBars cleanly on plugin shutdown.
     */
    public void shutdown() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            hideBossBar(p);
        }
        activeBossBars.clear();
    }

    /*
     * Generates 6 deterministic random daily quests from the 150-quest pool for the player and date.
     */
    private @NotNull List<PlayerQuestEntry> generateDailySet(@NotNull UUID uuid, @NotNull String date) {
        List<QuestDefinition> pool = new ArrayList<>(catalog.values());
        long seed = uuid.getMostSignificantBits() ^ uuid.getLeastSignificantBits() ^ date.hashCode();
        Collections.shuffle(pool, new Random(seed));
        int take = Math.min(dailyCount, pool.size());
        List<PlayerQuestEntry> out = new ArrayList<>(take);
        for (int i = 0; i < take; i++) {
            out.add(new PlayerQuestEntry(pool.get(i).id(), QuestStatus.AVAILABLE, 0));
        }
        return out;
    }

    /*
     * Loads today's assigned daily quest rows from SQL synchronously.
     */
    private @NotNull List<PlayerQuestEntry> loadFromDbSync(@NotNull UUID uuid, @NotNull String date) {
        List<PlayerQuestEntry> list = new ArrayList<>();
        db.executeSync(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT quest_id, status, progress FROM " + db.getPrefix()
                            + "player_quests WHERE player_uuid = ? AND reset_date = ?")) {
                ps.setString(1, uuid.toString());
                ps.setString(2, date);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        String qid = rs.getString("quest_id");
                        if (!catalog.containsKey(qid)) {
                            continue;
                        }
                        QuestStatus st;
                        try {
                            st = QuestStatus.valueOf(rs.getString("status"));
                        } catch (IllegalArgumentException ex) {
                            st = QuestStatus.AVAILABLE;
                        }
                        list.add(new PlayerQuestEntry(qid, st, rs.getInt("progress")));
                    }
                }
            }
        });
        return list;
    }

    /*
     * Persists all 6 daily entries asynchronously.
     */
    private void saveAllEntriesAsync(@NotNull UUID uuid, @NotNull String date, @NotNull List<PlayerQuestEntry> entries) {
        for (PlayerQuestEntry e : entries) {
            saveEntryAsync(uuid, date, e);
        }
    }

    /*
     * Upserts a single daily quest entry asynchronously into hn_player_quests.
     */
    private void saveEntryAsync(@NotNull UUID uuid, @NotNull String date, @NotNull PlayerQuestEntry entry) {
        String sql = db.isMysql()
                ? "INSERT INTO " + db.getPrefix() + "player_quests (player_uuid, reset_date, quest_id, status, progress) "
                + "VALUES (?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE status=VALUES(status), progress=VALUES(progress)"
                : "INSERT OR REPLACE INTO " + db.getPrefix() + "player_quests (player_uuid, reset_date, quest_id, status, progress) "
                + "VALUES (?, ?, ?, ?, ?)";
        db.executeAsync(conn -> {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                ps.setString(2, date);
                ps.setString(3, entry.getQuestId());
                ps.setString(4, entry.getStatus().name());
                ps.setInt(5, entry.getProgress());
                ps.executeUpdate();
            }
        });
    }

    /*
     * Checks whether an event target key satisfies a quest target filter (supports empty wildcard or comma list).
     */
    private static boolean matchesTarget(@NotNull String expected, @NotNull String actual) {
        if (expected.isBlank() || expected.equalsIgnoreCase("ANY")) {
            return true;
        }
        String normActual = actual.trim().toUpperCase(Locale.ROOT);
        for (String token : expected.split(",")) {
            String clean = token.trim().toUpperCase(Locale.ROOT);
            if (clean.equals(normActual) || normActual.endsWith("_" + clean)) {
                return true;
            }
        }
        return false;
    }

    /*
     * Counts matching items across a player's storage inventory.
     */
    private static int countMaterial(@NotNull Player player, @NotNull Material mat) {
        int total = 0;
        for (ItemStack item : player.getInventory().getStorageContents()) {
            if (item != null && item.getType() == mat) {
                total += item.getAmount();
            }
        }
        return total;
    }

    /*
     * Removes an exact quantity of a material from a player's storage inventory.
     */
    private static void removeMaterial(@NotNull Player player, @NotNull Material mat, int amount) {
        int rem = amount;
        ItemStack[] contents = player.getInventory().getStorageContents();
        for (int i = 0; i < contents.length && rem > 0; i++) {
            ItemStack item = contents[i];
            if (item == null || item.getType() != mat) {
                continue;
            }
            int take = Math.min(rem, item.getAmount());
            item.setAmount(item.getAmount() - take);
            if (item.getAmount() <= 0) {
                contents[i] = null;
            }
            rem -= take;
        }
        player.getInventory().setStorageContents(contents);
    }

    /*
     * Parses a QuestObjectiveType safely with BREAK_BLOCK fallback.
     */
    private static @NotNull QuestObjectiveType parseObjective(@NotNull String raw) {
        try {
            return QuestObjectiveType.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return QuestObjectiveType.BREAK_BLOCK;
        }
    }
}
