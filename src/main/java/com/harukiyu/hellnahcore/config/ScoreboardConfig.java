package com.harukiyu.hellnahcore.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.util.List;
import java.util.Objects;

/*
 * Typed configuration loader for dedicated scoreboard.yml.
 */
public final class ScoreboardConfig {

    private final YamlConfiguration yaml;

    /*
     * Loads scoreboard.yml from disk.
     */
    public ScoreboardConfig(@NotNull File file) {
        this.yaml = YamlConfiguration.loadConfiguration(file);
    }

    /*
     * Returns whether the scoreboard system is globally enabled.
     */
    public boolean isEnabled() {
        return yaml.getBoolean("enabled", true);
    }

    /*
     * Returns the default scoreboard toggle state for new players.
     */
    public boolean isDefaultPlayerState() {
        return yaml.getBoolean("default-player-state", true);
    }

    /*
     * Returns the scoreboard refresh interval in server ticks.
     */
    public long getUpdateIntervalTicks() {
        return Math.max(10L, yaml.getLong("update-interval-ticks", 20L));
    }

    /*
     * Returns the MiniMessage scoreboard title template.
     */
    public @NotNull String getTitle() {
        return Objects.requireNonNullElse(yaml.getString("title"), "<bold><#ff2a2a>Hellnah Survival</#ff2a2a></bold>");
    }

    /*
     * Returns the configured scoreboard body and footer line templates.
     */
    public @NotNull List<String> getLines() {
        List<String> list = yaml.getStringList("lines");
        if (list.isEmpty()) {
            return List.of(
                    "",
                    "<gray>Nama: <#FFFFF0>%player_name%</#FFFFF0>",
                    "<gray>Kills: <#FFFFF0>%statistic_player_kills%</#FFFFF0>",
                    "<gray>Deaths: <#FFFFF0>%statistic_deaths%</#FFFFF0>",
                    "",
                    "<#ff2a2a>www.hellnah.id</#ff2a2a>"
            );
        }
        return list;
    }
}
