package com.harukiyu.hellnahcore.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/*
 * Typed loader and live saver for unified tab-nametag.yml supporting
 * in-game and console modifications via /hellnah tab, /hellnah nametag, and /hellnah setprefix.
 */
public final class TabNametagConfig {

    private final ConfigManager configManager;
    private final File file;
    private final YamlConfiguration yaml;

    /*
     * Loads tab-nametag.yml from disk.
     */
    public TabNametagConfig(@NotNull ConfigManager configManager, @NotNull File file) {
        this.configManager = configManager;
        this.file = file;
        this.yaml = YamlConfiguration.loadConfiguration(file);
    }

    /*
     * Returns the periodic visual refresh interval in server ticks.
     */
    public long getRefreshIntervalTicks() {
        return Math.max(20L, yaml.getLong("refresh-interval-ticks", 40L));
    }

    /*
     * Returns whether Tablist rendering is enabled.
     */
    public boolean isTablistEnabled() {
        return yaml.getBoolean("tablist.enabled", true);
    }

    /*
     * Toggles Tablist rendering and persists to tab-nametag.yml.
     */
    public void setTablistEnabled(boolean enabled) {
        yaml.set("tablist.enabled", enabled);
        save();
    }

    /*
     * Returns the configured Tablist header lines.
     */
    public @NotNull List<String> getHeaderLines() {
        return new ArrayList<>(yaml.getStringList("tablist.header"));
    }

    /*
     * Saves updated Tablist header lines to tab-nametag.yml.
     */
    public void setHeaderLines(@NotNull List<String> lines) {
        yaml.set("tablist.header", lines);
        save();
    }

    /*
     * Returns the configured Tablist footer lines.
     */
    public @NotNull List<String> getFooterLines() {
        return new ArrayList<>(yaml.getStringList("tablist.footer"));
    }

    /*
     * Saves updated Tablist footer lines to tab-nametag.yml.
     */
    public void setFooterLines(@NotNull List<String> lines) {
        yaml.set("tablist.footer", lines);
        save();
    }

    /*
     * Returns the default TAB entry format string.
     */
    public @NotNull String getDefaultTabFormat() {
        return Objects.requireNonNullElse(yaml.getString("tablist.default-format"), "{prefix}<white>{player}</white>{suffix}");
    }

    /*
     * Sets the default TAB entry format and saves tab-nametag.yml.
     */
    public void setDefaultTabFormat(@NotNull String format) {
        yaml.set("tablist.default-format", format);
        save();
    }

    /*
     * Returns whether overhead nametag rendering is enabled.
     */
    public boolean isNametagEnabled() {
        return yaml.getBoolean("nametag.enabled", true);
    }

    /*
     * Toggles overhead nametag rendering and persists to tab-nametag.yml.
     */
    public void setNametagEnabled(boolean enabled) {
        yaml.set("nametag.enabled", enabled);
        save();
    }

    /*
     * Returns whether optional BelowName display is enabled.
     */
    public boolean isBelowNameEnabled() {
        return yaml.getBoolean("nametag.below-name.enabled", false);
    }

    /*
     * Toggles BelowName display and persists to tab-nametag.yml.
     */
    public void setBelowNameEnabled(boolean enabled) {
        yaml.set("nametag.below-name.enabled", enabled);
        save();
    }

    /*
     * Returns the BelowName format string.
     */
    public @NotNull String getBelowNameFormat() {
        return Objects.requireNonNullElse(yaml.getString("nametag.below-name.format"),
                "<#ff2a2a>❤ <#FFFFF0>%player_health_rounded%</#FFFFF0>");
    }

    /*
     * Updates the BelowName format string and saves tab-nametag.yml.
     */
    public void setBelowNameFormat(@NotNull String format) {
        yaml.set("nametag.below-name.format", format);
        save();
    }

    /*
     * Returns the sorting weight for a LuckPerms group (lower values sort higher).
     */
    public int getSortWeight(@NotNull String group) {
        String key = group.toLowerCase(Locale.ROOT);
        return yaml.getInt("groups." + key + ".sort-weight", yaml.getInt("groups.default.sort-weight", 99));
    }

    /*
     * Updates the shared TAB/Nametag sorting weight for a group.
     */
    public void setSortWeight(@NotNull String group, int weight) {
        yaml.set("groups." + group.toLowerCase(Locale.ROOT) + ".sort-weight", Math.max(0, Math.min(999, weight)));
        save();
    }

    /*
     * Returns the TAB prefix for a group.
     */
    public @NotNull String getTabPrefix(@NotNull String group) {
        String key = group.toLowerCase(Locale.ROOT);
        String val = yaml.getString("groups." + key + ".tab-prefix");
        return val != null ? val : Objects.requireNonNullElse(yaml.getString("groups.default.tab-prefix"), "");
    }

    /*
     * Updates the TAB prefix for a group.
     */
    public void setTabPrefix(@NotNull String group, @NotNull String prefix) {
        yaml.set("groups." + group.toLowerCase(Locale.ROOT) + ".tab-prefix", prefix);
        save();
    }

    /*
     * Returns the TAB suffix for a group.
     */
    public @NotNull String getTabSuffix(@NotNull String group) {
        String key = group.toLowerCase(Locale.ROOT);
        String val = yaml.getString("groups." + key + ".tab-suffix");
        return val != null ? val : Objects.requireNonNullElse(yaml.getString("groups.default.tab-suffix"), "");
    }

    /*
     * Updates the TAB suffix for a group.
     */
    public void setTabSuffix(@NotNull String group, @NotNull String suffix) {
        yaml.set("groups." + group.toLowerCase(Locale.ROOT) + ".tab-suffix", suffix);
        save();
    }

    /*
     * Returns the TAB entry format for a group.
     */
    public @NotNull String getTabFormat(@NotNull String group) {
        String key = group.toLowerCase(Locale.ROOT);
        String custom = yaml.getString("groups." + key + ".tab-format");
        if (custom != null && !custom.isBlank()) {
            return custom;
        }
        return getDefaultTabFormat();
    }

    /*
     * Updates the TAB entry format for a group.
     */
    public void setTabFormat(@NotNull String group, @NotNull String format) {
        yaml.set("groups." + group.toLowerCase(Locale.ROOT) + ".tab-format", format);
        save();
    }

    /*
     * Returns the overhead nametag prefix for a group.
     */
    public @NotNull String getNametagPrefix(@NotNull String group) {
        String key = group.toLowerCase(Locale.ROOT);
        String val = yaml.getString("groups." + key + ".nametag-prefix");
        return val != null ? val : Objects.requireNonNullElse(yaml.getString("groups.default.nametag-prefix"), "");
    }

    /*
     * Updates the overhead nametag prefix for a group.
     */
    public void setNametagPrefix(@NotNull String group, @NotNull String prefix) {
        yaml.set("groups." + group.toLowerCase(Locale.ROOT) + ".nametag-prefix", prefix);
        save();
    }

    /*
     * Returns the overhead nametag suffix for a group.
     */
    public @NotNull String getNametagSuffix(@NotNull String group) {
        String key = group.toLowerCase(Locale.ROOT);
        String val = yaml.getString("groups." + key + ".nametag-suffix");
        return val != null ? val : Objects.requireNonNullElse(yaml.getString("groups.default.nametag-suffix"), "");
    }

    /*
     * Updates the overhead nametag suffix for a group.
     */
    public void setNametagSuffix(@NotNull String group, @NotNull String suffix) {
        yaml.set("groups." + group.toLowerCase(Locale.ROOT) + ".nametag-suffix", suffix);
        save();
    }

    /*
     * Returns the NamedTextColor name configured for a group's nametag.
     */
    public @NotNull String getNameColor(@NotNull String group) {
        String key = group.toLowerCase(Locale.ROOT);
        String val = yaml.getString("groups." + key + ".name-color");
        return val != null ? val : Objects.requireNonNullElse(yaml.getString("groups.default.name-color"), "WHITE");
    }

    /*
     * Updates the NamedTextColor name for a group's nametag.
     */
    public void setNameColor(@NotNull String group, @NotNull String colorName) {
        yaml.set("groups." + group.toLowerCase(Locale.ROOT) + ".name-color", colorName.toUpperCase(Locale.ROOT));
        save();
    }

    /*
     * Persists tab-nametag.yml changes to disk.
     */
    private void save() {
        configManager.saveYaml(yaml, file);
    }
}
