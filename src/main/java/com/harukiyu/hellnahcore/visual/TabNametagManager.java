package com.harukiyu.hellnahcore.visual;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.guild.Guild;
import com.harukiyu.hellnahcore.hook.BedrockColorUtil;
import com.harukiyu.hellnahcore.hook.BedrockFormHook;
import com.harukiyu.hellnahcore.hook.PlaceholderAPIHook;
import com.harukiyu.hellnahcore.permission.RankGroup;
import com.harukiyu.hellnahcore.scoreboard.FastPlayerBoard;
import com.harukiyu.hellnahcore.util.TextUtil;
import io.papermc.paper.scoreboard.numbers.NumberFormat;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Score;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/*
 * Hardcoded unified Tablist, Overhead Nametag, and BelowName visual manager
 * powered directly by the 29-rank RankGroup MiniMessage hierarchy, Guild tag, and Player Level.
 */
public final class TabNametagManager implements Listener {

    private static final long REFRESH_TICKS = 40L;

    private static final List<String> TAB_HEADER = List.of(
            "",
            "<bold><#ff2a2a>HELLNAH SURVIVAL</#ff2a2a></bold>",
            "<gray>Online: <#FFFFF0>%server_online%</#FFFFF0> <dark_gray>|</dark_gray> Ping: <#FFFFF0>%player_ping%ms</#FFFFF0></gray>",
            ""
    );

    private static final List<String> TAB_FOOTER = List.of(
            "",
            "<gray>Website: <#ff2a2a>www.hellnah.id</#ff2a2a></gray>",
            "<gray>Gunakan <#FFFFF0>/quest</#FFFFF0>, <#FFFFF0>/guild</#FFFFF0>, <#FFFFF0>/ranked</#FFFFF0> & <#FFFFF0>/shop</#FFFFF0></gray>",
            ""
    );

    private final HellnahCore plugin;
    private @Nullable BukkitTask refreshTask;

    /*
     * Creates the hardcoded Tablist and Nametag manager.
     */
    public TabNametagManager(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    /*
     * Starts or restarts the periodic visual refresh scheduler.
     */
    public synchronized void start() {
        stop();
        this.refreshTask = Bukkit.getScheduler().runTaskTimer(plugin, this::refreshAll, 20L, REFRESH_TICKS);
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
    public void onJoin(@NotNull PlayerJoinEvent event) {
        Bukkit.getScheduler().runTaskLater(plugin, this::refreshAll, 10L);
    }

    /*
     * Immediately refreshes TAB list entry and overhead nametags for a single player.
     */
    public void updatePlayer(@NotNull Player player) {
        updateHeaderFooter(player);
        updateTabListName(player);
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            syncTeamsForViewer(viewer);
        }
    }

    /*
     * Refreshes TAB headers, footers, player list names, and overhead nametag teams for all online players.
     */
    public void refreshAll() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!player.isOnline()) {
                continue;
            }
            updateHeaderFooter(player);
            updateTabListName(player);
            syncTeamsForViewer(player);
        }
    }

    /*
     * Sends formatted PlaceholderAPI-aware TAB header and footer to a viewer.
     */
    private void updateHeaderFooter(@NotNull Player viewer) {
        boolean bedrock = BedrockFormHook.isBedrockPlayer(viewer);
        Component header = buildMultiLine(viewer, TAB_HEADER, bedrock);
        Component footer = buildMultiLine(viewer, TAB_FOOTER, bedrock);
        viewer.sendPlayerListHeaderAndFooter(header, footer);
    }

    /*
     * Updates a player's formatted TAB list entry with Rank Prefix + Name Color + Guild Suffix.
     */
    private void updateTabListName(@NotNull Player target) {
        RankGroup rank = plugin.getPermissionService().resolveDisplayGroup(
                target, plugin.getPlayerDataManager().get(target.getUniqueId()));
        Guild guild = plugin.getGuildManager().getPlayerGuild(target.getUniqueId());
        String guildSuffix = guild != null ? guild.formatStyledSuffix(false) : "";
        String afkTag = plugin.getAfkManager().isAfk(target.getUniqueId()) ? " <gray>[AFK]</gray>" : "";

        String line = rank.getPrefix() + " "
                + rank.getNameColorTag() + TextUtil.escape(target.getName()) + rank.getNameColorCloseTag()
                + guildSuffix
                + afkTag;
        target.playerListName(TextUtil.parse(PlaceholderAPIHook.setPlaceholders(target, line)));
    }

    /*
     * Synchronizes sorted Bukkit Teams onto the viewer's active Scoreboard for overhead nametags and BelowName.
     */
    private void syncTeamsForViewer(@NotNull Player viewer) {
        FastPlayerBoard fastBoard = plugin.getScoreboardManager().getBoard(viewer.getUniqueId());
        Scoreboard board = fastBoard != null ? fastBoard.getBukkitScoreboard() : viewer.getScoreboard();
        if (board == null) {
            return;
        }
        boolean bedrock = BedrockFormHook.isBedrockPlayer(viewer);

        for (Player target : Bukkit.getOnlinePlayers()) {
            RankGroup rank = plugin.getPermissionService().resolveDisplayGroup(
                    target, plugin.getPlayerDataManager().get(target.getUniqueId()));
            int weight = rank.getSortWeight();
            String teamName = String.format("hnt_%02d_%s", weight, sanitizeTeamKey(target.getName()));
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

            Guild guild = plugin.getGuildManager().getPlayerGuild(target.getUniqueId());
            Component prefixComp = TextUtil.parse((bedrock ? rank.getBedrockPrefix() : rank.getPrefix()) + " ");
            Component suffixComp = guild != null
                    ? TextUtil.parse(guild.formatStyledSuffix(bedrock))
                    : Component.empty();
            if (bedrock) {
                prefixComp = BedrockColorUtil.sanitizeChatComponentForBedrock(prefixComp);
                suffixComp = BedrockColorUtil.sanitizeChatComponentForBedrock(suffixComp);
            }
            team.prefix(prefixComp);
            team.suffix(suffixComp);
            team.color(rank.getTeamColor());
        }

        syncBelowNameForViewer(board, bedrock);
    }

    /*
     * Renders the overhead BelowName line displaying each player's Level cleanly.
     */
    private void syncBelowNameForViewer(@NotNull Scoreboard board, boolean bedrock) {
        Objective obj = board.getObjective("hn_belowname");
        if (obj == null) {
            obj = board.registerNewObjective("hn_belowname", Criteria.DUMMY, Component.empty());
            obj.setDisplaySlot(DisplaySlot.BELOW_NAME);
        }
        for (Player target : Bukkit.getOnlinePlayers()) {
            int lvl = plugin.getLevelManager().getLevel(target.getUniqueId());
            String lvlBadge = plugin.getLevelManager().isEnabled()
                    ? plugin.getLevelManager().formatBadge(lvl)
                    : "";
            Component lineComp = TextUtil.parse(lvlBadge.trim());
            if (bedrock) {
                lineComp = BedrockColorUtil.sanitizeChatComponentForBedrock(lineComp);
            }
            Score score = obj.getScore(target.getName());
            score.setScore(lvl);
            score.numberFormat(NumberFormat.fixed(lineComp));
        }
    }

    /*
     * Joins hardcoded lines into a single multi-line Component with Bedrock sanitization.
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
     * Strips non-alphanumeric characters to produce a compact team suffix.
     */
    private static @NotNull String sanitizeTeamKey(@NotNull String name) {
        String clean = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        return clean.length() > 9 ? clean.substring(0, 9) : clean;
    }
}
