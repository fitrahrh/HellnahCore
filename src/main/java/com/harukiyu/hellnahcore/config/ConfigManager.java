package com.harukiyu.hellnahcore.config;

import com.harukiyu.hellnahcore.HellnahCore;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.IOException;
import java.util.Objects;
import java.util.logging.Level;

/*
 * Orchestrates loading, saving, and reloading of all strictly separated YAML configuration files.
 */
public final class ConfigManager {

    private final HellnahCore plugin;
    private ChatConfig chatConfig;
    private TabNametagConfig tabNametagConfig;
    private ScoreboardConfig scoreboardConfig;
    private CommandProtectionConfig commandProtectionConfig;

    /*
     * Initializes the config manager and ensures all bundled default files exist.
     */
    public ConfigManager(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
        reloadAll();
    }

    /*
     * Ensures default resources exist and reloads all typed configuration models.
     */
    public void reloadAll() {
        plugin.saveDefaultConfig();
        plugin.reloadConfig();
        ensureResource("command-protection.yml");
        ensureResource("chat.yml");
        ensureResource("tab-nametag.yml");
        ensureResource("scoreboard.yml");
        ensureResource("autobroadcast.yml");
        ensureResource("warps.yml");
        ensureResource("spawn.yml");
        ensureResource("currencies.yml");
        ensureResource("shop.yml");
        ensureResource("shop_boosts.yml");
        ensureResource("rtp.yml");
        ensureResource("join-leave.yml");
        ensureResource("kits.yml");
        ensureResource("changelog.yml");

        this.chatConfig = new ChatConfig(this, new File(plugin.getDataFolder(), "chat.yml"));
        this.tabNametagConfig = new TabNametagConfig(this, new File(plugin.getDataFolder(), "tab-nametag.yml"));
        this.scoreboardConfig = new ScoreboardConfig(new File(plugin.getDataFolder(), "scoreboard.yml"));
        this.commandProtectionConfig = new CommandProtectionConfig(new File(plugin.getDataFolder(), "command-protection.yml"));
    }

    /*
     * Saves a bundled YAML resource to the plugin data folder if missing.
     */
    public void ensureResource(@NotNull String path) {
        File file = new File(plugin.getDataFolder(), path);
        if (!file.exists()) {
            if (file.getParentFile() != null && !file.getParentFile().exists()) {
                file.getParentFile().mkdirs();
            }
            try {
                plugin.saveResource(path, false);
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    /*
     * Persists a YamlConfiguration safely to disk with warning log on I/O failure.
     */
    public void saveYaml(@NotNull YamlConfiguration yaml, @NotNull File file) {
        try {
            if (file.getParentFile() != null && !file.getParentFile().exists()) {
                file.getParentFile().mkdirs();
            }
            yaml.save(file);
        } catch (IOException e) {
            plugin.getLogger().log(Level.WARNING, "Failed saving {0}: {1}", new Object[]{file.getName(), e.getMessage()});
        }
    }

    /*
     * Returns the LuckPerms multi-server isolation context ID (default: survival).
     */
    public @NotNull String getServerId() {
        return Objects.requireNonNullElse(plugin.getConfig().getString("server-id"), "survival");
    }

    /*
     * Returns the typed chat.yml configuration model.
     */
    public @NotNull ChatConfig getChatConfig() {
        return chatConfig;
    }

    /*
     * Returns the typed unified tab-nametag.yml configuration model.
     */
    public @NotNull TabNametagConfig getTabNametagConfig() {
        return tabNametagConfig;
    }

    /*
     * Returns the typed scoreboard.yml configuration model.
     */
    public @NotNull ScoreboardConfig getScoreboardConfig() {
        return scoreboardConfig;
    }

    /*
     * Returns the typed command-protection.yml configuration model.
     */
    public @NotNull CommandProtectionConfig getCommandProtectionConfig() {
        return commandProtectionConfig;
    }
}
