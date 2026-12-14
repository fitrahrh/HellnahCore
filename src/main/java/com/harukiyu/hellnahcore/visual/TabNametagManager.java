package com.harukiyu.hellnahcore.visual;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.config.TabNametagConfig;
import com.harukiyu.hellnahcore.hook.BedrockColorUtil;
import com.harukiyu.hellnahcore.hook.BedrockFormHook;
import com.harukiyu.hellnahcore.hook.PlaceholderAPIHook;
import com.harukiyu.hellnahcore.scoreboard.FastPlayerBoard;
import com.harukiyu.hellnahcore.util.TextUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/*
 * Unified Tablist & Overhead Nametag visual manager driven by tab-nametag.yml.
 * Syncs TAB header/footer, TAB entry formatting, and sorted overhead nametag teams
 * cleanly onto both main and per-player FastPlayerBoard scoreboards.
 */
public final class TabNametagManager implements Listener {

    private final HellnahCore plugin;
    private @Nullable BukkitTask refreshTask;

    /*
     * Creates the unified Tablist and Nametag manager.
     */
    public TabNametagManager(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    /*
     * Starts or restarts the periodic visual refresh scheduler.
     */
    public synchronized void start() {
        stop();
        long ticks = plugin.getConfigManager().getTabNametagConfig().getRefreshIntervalTicks();
        this.refreshTask = Bukkit.getScheduler().runTaskTimer(plugin, this::refreshAll, 20L, ticks);
        refreshAll();
    }

    /*
     * Cancels the periodic visual refresh task.
     */
    public synchronized void stop() {
        if (refreshTask != null) {
            refreshTask.cancel();
            refreshTask = null;
        }
    }

    /*
     * Immediately refreshes visuals when a player joins.
     */
    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Bukkit.getScheduler().runTaskLater(plugin, this::refreshAll, 10L);
    }

    /*
     * Immediately refreshes TAB list entry and overhead nametags for a single player.
     */
    public void updatePlayer(@NotNull Player player) {
        TabNametagConfig cfg = plugin.getConfigManager().getTabNametagConfig();
        if (cfg.isTablistEnabled()) {
            updateHeaderFooter(player, cfg);
            updateTabListName(player, cfg);
        }
        if (cfg.isNametagEnabled()) {
            for (Player viewer : Bukkit.getOnlinePlayers()) {
                syncTeamsForViewer(viewer, cfg);
            }
        }
    }

    /*
     * Refreshes TAB headers, footers, player list names, and overhead nametag teams for all online players.
     */
    public void refreshAll() {
        TabNametagConfig cfg = plugin.getConfigManager().getTabNametagConfig();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!player.isOnline()) {
                continue;
            }
            if (cfg.isTablistEnabled()) {
                updateHeaderFooter(player, cfg);
                updateTabListName(player, cfg);
            }
            if (cfg.isNametagEnabled()) {
                syncTeamsForViewer(player, cfg);
            }
        }
    }

    /*
     * Sends formatted PlaceholderAPI-aware TAB header and footer to a viewer.
     */
    private void updateHeaderFooter(@NotNull Player viewer, @NotNull TabNametagConfig cfg) {
        boolean bedrock = BedrockFormHook.isBedrockPlayer(viewer);
        Component header = buildMultiLine(viewer, cfg.getHeaderLines(), bedrock);
        Component footer = buildMultiLine(viewer, cfg.getFooterLines(), bedrock);
        viewer.sendPlayerListHeaderAndFooter(header, footer);
    }

    /*
     * Updates a player's formatted TAB list entry name according to their LuckPerms group.
     */
    private void updateTabListName(@NotNull Player target, @NotNull TabNametagConfig cfg) {
        String gName = plugin.getPermissionService().resolveGroupName(target);
        String prefix = cfg.getTabPrefix(gName);
        String suffix = cfg.getTabSuffix(gName);
        String afkTag = plugin.getAfkManager().isAfk(target.getUniqueId()) ? " <gray>[AFK]</gray>" : "";
        String formatted = cfg.getTabFormat(gName)
                .replace("{prefix}", prefix)
                .replace("{suffix}", suffix + afkTag)
                .replace("{player}", TextUtil.escape(target.getName()))
                .replace("{displayname}", TextUtil.escape(TextUtil.plain(target.displayName())));
        String resolved = PlaceholderAPIHook.setPlaceholders(target, formatted);
        Component comp = TextUtil.parse(resolved);
        target.playerListName(comp);
    }

    /*
     * Synchronizes sorted Bukkit Teams onto the viewer's active Scoreboard for overhead nametags.
     */
    private void syncTeamsForViewer(@NotNull Player viewer, @NotNull TabNametagConfig cfg) {
        FastPlayerBoard fastBoard = plugin.getScoreboardManager().getBoard(viewer.getUniqueId());
        Scoreboard board = fastBoard != null ? fastBoard.getBukkitScoreboard() : viewer.getScoreboard();
        if (board == null) {
            return;
        }
        boolean bedrock = BedrockFormHook.isBedrockPlayer(viewer);

        for (Player target : Bukkit.getOnlinePlayers()) {
            String gName = plugin.getPermissionService().resolveGroupName(target);
            int weight = cfg.getSortWeight(gName);
            String teamName = String.format("hnt_%03d_%s", weight, sanitizeTeamKey(target.getName()));
            if (teamName.length() > 16) {
                teamName = teamName.substring(0, 16);
            }

            Team existing = board.getEntryTeam(target.getName());
            if (existing != null && !existing.getName().equals(teamName) && existing.getName().startsWith("hnt_")) {
                existing.removeEntry(target.getName());
            }

            Team team = board.getTeam(teamName);
            if (team == null) {
                team = board.registerNewTeam(teamName);
            }
            if (!team.hasEntry(target.getName())) {
                team.addEntry(target.getName());
            }

            String rawPrefix = PlaceholderAPIHook.setPlaceholders(target, cfg.getNametagPrefix(gName));
            String rawSuffix = PlaceholderAPIHook.setPlaceholders(target, cfg.getNametagSuffix(gName));
            Component prefixComp = TextUtil.parse(rawPrefix);
            Component suffixComp = TextUtil.parse(rawSuffix);
            if (bedrock) {
                prefixComp = BedrockColorUtil.sanitizeChatComponentForBedrock(prefixComp);
                suffixComp = BedrockColorUtil.sanitizeChatComponentForBedrock(suffixComp);
            }

            team.prefix(prefixComp);
            team.suffix(suffixComp);
            team.color(resolveNamedColor(cfg.getNameColor(gName)));
        }
    }

    /*
     * Joins configured YAML lines into a single multi-line Component with Bedrock sanitization.
     */
    private @NotNull Component buildMultiLine(@NotNull Player viewer, @NotNull List<String> lines, boolean bedrock) {
        if (lines.isEmpty()) {
            return Component.empty();
        }
        String joined = String.join("\n", lines);
        String resolved = PlaceholderAPIHook.setPlaceholders(viewer, joined);
        Component comp = TextUtil.parse(resolved);
        return bedrock ? BedrockColorUtil.sanitizeChatComponentForBedrock(comp) : comp;
    }

    /*
     * Resolves a NamedTextColor safely by uppercase or lowercase name.
     */
    public static @NotNull NamedTextColor resolveNamedColor(@Nullable String colorName) {
        if (colorName == null || colorName.isBlank()) {
            return NamedTextColor.WHITE;
        }
        NamedTextColor parsed = NamedTextColor.NAMES.value(colorName.trim().toLowerCase(Locale.ROOT));
        return parsed != null ? parsed : NamedTextColor.WHITE;
    }

    /*
     * Strips non-alphanumeric characters to produce a compact team suffix.
     */
    private static @NotNull String sanitizeTeamKey(@NotNull String name) {
        String clean = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        return clean.length() > 8 ? clean.substring(0, 8) : clean;
    }
}
