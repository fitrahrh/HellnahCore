package com.harukiyu.hellnahcore.chat;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.hook.BedrockFormHook;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.util.TextUtil;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/*
 * Dynamic scheduled auto-broadcast engine backed by autobroadcast.yml.
 * Supports full live CRUD from both in-game admins and console without manually editing YAML.
 */
public final class AutoBroadcastManager {

    private final HellnahCore plugin;
    private final File file;
    private final Map<String, AutoBroadcastEntry> entries = new LinkedHashMap<>();

    private boolean enabled = true;
    private int intervalSeconds = 180;
    private boolean soundEnabled = true;
    private String soundType = "BLOCK_NOTE_BLOCK_BELL";
    private float soundVolume = 0.4f;
    private float soundPitch = 1.2f;
    private int currentIndex = 0;
    private @Nullable ScheduledTask scheduledTask;

    /*
     * Initializes the auto-broadcast manager and loads autobroadcast.yml.
     */
    public AutoBroadcastManager(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "autobroadcast.yml");
        reload();
    }

    /*
     * Reloads autobroadcast.yml from disk and restarts the scheduler task.
     */
    public synchronized void reload() {
        plugin.getConfigManager().ensureResource("autobroadcast.yml");
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        this.enabled = yaml.getBoolean("enabled", true);
        this.intervalSeconds = Math.max(10, yaml.getInt("interval-seconds", 180));
        this.soundEnabled = yaml.getBoolean("sound.enabled", true);
        this.soundType = yaml.getString("sound.type", "BLOCK_NOTE_BLOCK_BELL");
        this.soundVolume = (float) yaml.getDouble("sound.volume", 0.4);
        this.soundPitch = (float) yaml.getDouble("sound.pitch", 1.2);

        entries.clear();
        ConfigurationSection sec = yaml.getConfigurationSection("messages");
        if (sec != null) {
            for (String key : sec.getKeys(false)) {
                List<String> lines = sec.getStringList(key);
                if (!lines.isEmpty()) {
                    entries.put(key.toLowerCase(Locale.ROOT), new AutoBroadcastEntry(key.toLowerCase(Locale.ROOT), lines));
                }
            }
        }
        restartTask();
    }

    /*
     * Saves all auto-broadcast settings and message entries immediately to autobroadcast.yml.
     */
    public synchronized void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("enabled", enabled);
        yaml.set("interval-seconds", intervalSeconds);
        yaml.set("sound.enabled", soundEnabled);
        yaml.set("sound.type", soundType);
        yaml.set("sound.volume", soundVolume);
        yaml.set("sound.pitch", soundPitch);
        for (AutoBroadcastEntry entry : entries.values()) {
            yaml.set("messages." + entry.getId(), entry.getLines());
        }
        plugin.getConfigManager().saveYaml(yaml, file);
    }

    /*
     * Restarts the Paper GlobalRegionScheduler task based on current enabled state and interval.
     */
    public synchronized void restartTask() {
        stop();
        if (!enabled || entries.isEmpty()) {
            return;
        }
        long ticks = Math.max(10L, intervalSeconds) * 20L;
        this.scheduledTask = plugin.getServer().getGlobalRegionScheduler()
                .runAtFixedRate(plugin, task -> broadcastNext(), ticks, ticks);
    }

    /*
     * Cancels the active auto-broadcast scheduler task.
     */
    public synchronized void stop() {
        if (scheduledTask != null) {
            scheduledTask.cancel();
            scheduledTask = null;
        }
    }

    /*
     * Broadcasts the next entry in rotation to all online players.
     */
    public synchronized void broadcastNext() {
        if (entries.isEmpty() || Bukkit.getOnlinePlayers().isEmpty()) {
            return;
        }
        List<AutoBroadcastEntry> list = new ArrayList<>(entries.values());
        AutoBroadcastEntry entry = list.get(currentIndex % list.size());
        currentIndex = (currentIndex + 1) % list.size();
        broadcastEntry(entry);
    }

    /*
     * Delivers a specific auto-broadcast entry with Java (285px) and Bedrock (195px) safe wrapping.
     */
    public void broadcastEntry(@NotNull AutoBroadcastEntry entry) {
        Sound sound = resolveSound();
        for (Player player : Bukkit.getOnlinePlayers()) {
            boolean bedrock = BedrockFormHook.isBedrockPlayer(player);
            player.sendMessage(Component.empty());
            for (String rawLine : entry.getLines()) {
                String converted = TextUtil.convertLegacyToMiniMessage(rawLine);
                for (String wrapped : TextUtil.wrapTextForPlatform(converted, bedrock)) {
                    String prefixed = wrapped.contains("HELLNAH") ? wrapped : (MessageService.PREFIX + wrapped);
                    plugin.getMessageService().sendRaw(player, prefixed);
                }
            }
            player.sendMessage(Component.empty());
            if (soundEnabled && sound != null) {
                player.playSound(player.getLocation(), sound, soundVolume, soundPitch);
            }
        }
    }

    /*
     * Adds or replaces an entry by splitting explicit newline markers and persists immediately.
     */
    public synchronized @NotNull AutoBroadcastEntry putEntry(@NotNull String rawId, @NotNull String rawMessage) {
        String id = rawId.trim().toLowerCase(Locale.ROOT);
        List<String> lines = splitMessageLines(rawMessage);
        AutoBroadcastEntry entry = new AutoBroadcastEntry(id, lines);
        entries.put(id, entry);
        save();
        restartTask();
        return entry;
    }

    /*
     * Appends a line to an existing entry and persists immediately.
     */
    public synchronized boolean addLine(@NotNull String rawId, @NotNull String line) {
        AutoBroadcastEntry entry = entries.get(rawId.trim().toLowerCase(Locale.ROOT));
        if (entry == null) {
            return false;
        }
        entry.getLines().add(line);
        save();
        return true;
    }

    /*
     * Replaces a 1-based line inside an existing entry and persists immediately.
     */
    public synchronized boolean setLine(@NotNull String rawId, int oneBasedIndex, @NotNull String text) {
        AutoBroadcastEntry entry = entries.get(rawId.trim().toLowerCase(Locale.ROOT));
        if (entry == null || oneBasedIndex < 1 || oneBasedIndex > entry.getLines().size()) {
            return false;
        }
        entry.getLines().set(oneBasedIndex - 1, text);
        save();
        return true;
    }

    /*
     * Deletes a 1-based line inside an existing entry and persists immediately.
     */
    public synchronized boolean deleteLine(@NotNull String rawId, int oneBasedIndex) {
        AutoBroadcastEntry entry = entries.get(rawId.trim().toLowerCase(Locale.ROOT));
        if (entry == null || oneBasedIndex < 1 || oneBasedIndex > entry.getLines().size() || entry.getLines().size() <= 1) {
            return false;
        }
        entry.getLines().remove(oneBasedIndex - 1);
        save();
        return true;
    }

    /*
     * Removes an entry completely and restarts the scheduler.
     */
    public synchronized boolean removeEntry(@NotNull String rawId) {
        AutoBroadcastEntry removed = entries.remove(rawId.trim().toLowerCase(Locale.ROOT));
        if (removed == null) {
            return false;
        }
        save();
        restartTask();
        return true;
    }

    /*
     * Returns an entry by ID if present.
     */
    public @Nullable AutoBroadcastEntry getEntry(@NotNull String rawId) {
        return entries.get(rawId.trim().toLowerCase(Locale.ROOT));
    }

    /*
     * Returns all registered auto-broadcast entries.
     */
    public @NotNull Collection<AutoBroadcastEntry> getEntries() {
        return entries.values();
    }

    /*
     * Returns whether auto-broadcasting is currently enabled.
     */
    public boolean isEnabled() {
        return enabled;
    }

    /*
     * Sets enabled state, saves to autobroadcast.yml, and updates scheduler live.
     */
    public synchronized void setEnabled(boolean enabled) {
        this.enabled = enabled;
        save();
        restartTask();
    }

    /*
     * Returns the configured broadcast interval in seconds.
     */
    public int getIntervalSeconds() {
        return intervalSeconds;
    }

    /*
     * Updates the broadcast interval (minimum 10s), saves, and restarts scheduler live.
     */
    public synchronized void setIntervalSeconds(int seconds) {
        this.intervalSeconds = Math.max(10, seconds);
        save();
        restartTask();
    }

    /*
     * Splits raw user input on literal \n or <newline> markers into individual lines.
     */
    private static @NotNull List<String> splitMessageLines(@NotNull String raw) {
        String normalized = raw.replace("\\n", "\n").replace("<newline>", "\n");
        List<String> out = new ArrayList<>();
        for (String part : normalized.split("\n")) {
            if (!part.isBlank()) {
                out.add(part.trim());
            }
        }
        return out.isEmpty() ? List.of(raw.trim()) : out;
    }

    /*
     * Resolves the configured Bukkit Sound safely via Paper Registry without deprecated enum lookups.
     */
    private @Nullable Sound resolveSound() {
        String keyStr = soundType.trim().toLowerCase(Locale.ROOT).replace('_', '.');
        Sound resolved = Registry.SOUNDS.get(NamespacedKey.minecraft(keyStr));
        return resolved != null ? resolved : Sound.BLOCK_NOTE_BLOCK_BELL;
    }
}
