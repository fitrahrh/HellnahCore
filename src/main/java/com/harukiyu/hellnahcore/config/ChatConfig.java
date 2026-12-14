package com.harukiyu.hellnahcore.config;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/*
 * Typed loader and live saver for chat.yml supporting in-game and console edits via /hellnah chat.
 */
public final class ChatConfig {

    private final ConfigManager configManager;
    private final File file;
    private final YamlConfiguration yaml;

    /*
     * Loads chat.yml from disk.
     */
    public ChatConfig(@NotNull ConfigManager configManager, @NotNull File file) {
        this.configManager = configManager;
        this.file = file;
        this.yaml = YamlConfiguration.loadConfiguration(file);
    }

    /*
     * Returns whether custom public chat formatting is enabled.
     */
    public boolean isEnabled() {
        return yaml.getBoolean("enabled", true);
    }

    /*
     * Toggles public chat formatting and persists immediately to chat.yml.
     */
    public void setEnabled(boolean enabled) {
        yaml.set("enabled", enabled);
        save();
    }

    /*
     * Returns the minimum LuckPerms group name permitted to use color codes in chat.
     */
    public @NotNull String getColorChatMinGroup() {
        return Objects.requireNonNullElse(yaml.getString("color-chat-min-group"), "helper");
    }

    /*
     * Updates the minimum color-chat LuckPerms group and saves chat.yml.
     */
    public void setColorChatMinGroup(@NotNull String group) {
        yaml.set("color-chat-min-group", group.toLowerCase(Locale.ROOT));
        save();
    }

    /*
     * Returns the default public chat format string.
     */
    public @NotNull String getDefaultFormat() {
        return Objects.requireNonNullElse(yaml.getString("default-format"),
                "{prefix}<white>{player}</white>{suffix} <gray>▷</gray> <white>{message}</white>");
    }

    /*
     * Updates the default public chat format and saves chat.yml.
     */
    public void setDefaultFormat(@NotNull String format) {
        yaml.set("default-format", format);
        save();
    }

    /*
     * Returns whether Java hover tooltip on chat lines is enabled.
     */
    public boolean isHoverEnabled() {
        return yaml.getBoolean("hover.enabled", true);
    }

    /*
     * Returns the configured Java hover tooltip lines.
     */
    public @NotNull List<String> getHoverLines() {
        return yaml.getStringList("hover.lines");
    }

    /*
     * Returns the Java click-suggest command template.
     */
    public @NotNull String getClickSuggestCommand() {
        return Objects.requireNonNullElse(yaml.getString("hover.click-suggest-command"), "/msg {player} ");
    }

    /*
     * Resolves the chat prefix for a specific LuckPerms group.
     */
    public @NotNull String getGroupPrefix(@NotNull String group) {
        String key = group.toLowerCase(Locale.ROOT);
        String val = yaml.getString("groups." + key + ".prefix");
        return val != null ? val : Objects.requireNonNullElse(yaml.getString("groups.default.prefix"), "");
    }

    /*
     * Updates the chat prefix for a specific group and saves chat.yml.
     */
    public void setGroupPrefix(@NotNull String group, @NotNull String prefix) {
        yaml.set("groups." + group.toLowerCase(Locale.ROOT) + ".prefix", prefix);
        save();
    }

    /*
     * Resolves the chat suffix for a specific LuckPerms group.
     */
    public @NotNull String getGroupSuffix(@NotNull String group) {
        String key = group.toLowerCase(Locale.ROOT);
        String val = yaml.getString("groups." + key + ".suffix");
        return val != null ? val : Objects.requireNonNullElse(yaml.getString("groups.default.suffix"), "");
    }

    /*
     * Updates the chat suffix for a specific group and saves chat.yml.
     */
    public void setGroupSuffix(@NotNull String group, @NotNull String suffix) {
        yaml.set("groups." + group.toLowerCase(Locale.ROOT) + ".suffix", suffix);
        save();
    }

    /*
     * Resolves the chat format template for a specific group, falling back to default-format.
     */
    public @NotNull String getGroupFormat(@NotNull String group) {
        String key = group.toLowerCase(Locale.ROOT);
        String custom = yaml.getString("groups." + key + ".format");
        if (custom != null && !custom.isBlank()) {
            return custom;
        }
        return getDefaultFormat();
    }

    /*
     * Updates the chat format template for a specific group and saves chat.yml.
     */
    public void setGroupFormat(@NotNull String group, @NotNull String format) {
        yaml.set("groups." + group.toLowerCase(Locale.ROOT) + ".format", format);
        save();
    }

    /*
     * Returns the raw groups section if present.
     */
    public @Nullable ConfigurationSection getGroupsSection() {
        return yaml.getConfigurationSection("groups");
    }

    /*
     * Persists chat.yml changes to disk.
     */
    private void save() {
        configManager.saveYaml(yaml, file);
    }
}
