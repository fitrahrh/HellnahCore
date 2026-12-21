package com.harukiyu.hellnahcore.scoreboard;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/*
 * Flicker-free per-player Bukkit Scoreboard sidebar renderer using unique Team prefixes.
 * Also exposes its underlying Scoreboard so TabNametagManager can safely sync overhead teams.
 */
public final class FastPlayerBoard {

    private static final String[] LINE_ENTRIES = {
            "§0", "§1", "§2", "§3", "§4", "§5", "§6", "§7",
            "§8", "§9", "§a", "§b", "§c", "§d", "§e"
    };

    private final Player player;
    private final Scoreboard scoreboard;
    private final Objective objective;
    private final List<Component> lastLines = new ArrayList<>();
    private Component lastTitle = Component.empty();
    private boolean deleted = false;

    /*
     * Allocates a dedicated per-player Bukkit Scoreboard and registers the sidebar Objective.
     */
    public FastPlayerBoard(@NotNull Player player) {
        this.player = player;
        this.scoreboard = Bukkit.getScoreboardManager().getNewScoreboard();
        this.objective = scoreboard.registerNewObjective("hn_sb", Criteria.DUMMY, Component.empty());
        this.objective.setDisplaySlot(DisplaySlot.SIDEBAR);
        player.setScoreboard(scoreboard);
    }

    /*
     * Returns the underlying per-player Bukkit Scoreboard instance.
     */
    public @NotNull Scoreboard getBukkitScoreboard() {
        return scoreboard;
    }

    /*
     * Returns true when the board is still active and both title and all lines match the last rendered state.
     */
    public boolean isUnchanged(@NotNull Component title, @NotNull List<Component> lines) {
        if (deleted) {
            return false;
        }
        int size = Math.min(lines.size(), LINE_ENTRIES.length);
        if (!title.equals(lastTitle) || size != lastLines.size()) {
            return false;
        }
        for (int i = 0; i < size; i++) {
            if (!lastLines.get(i).equals(lines.get(i))) {
                return false;
            }
        }
        return true;
    }

    /*
     * Diff-updates the sidebar title and lines without recreating objectives or causing flicker.
     */
    public void update(@NotNull Component title, @NotNull List<Component> lines) {
        if (deleted || !player.isOnline()) {
            return;
        }
        if (player.getScoreboard() != scoreboard) {
            player.setScoreboard(scoreboard);
        }
        if (!title.equals(lastTitle)) {
            objective.displayName(title);
            lastTitle = title;
        }
        int size = Math.min(lines.size(), LINE_ENTRIES.length);
        int prevSize = lastLines.size();
        boolean sizeChanged = (size != prevSize);
        for (int i = 0; i < size; i++) {
            Component line = lines.get(i);
            String entry = LINE_ENTRIES[i];
            String teamName = "hn_l" + i;
            Team team = scoreboard.getTeam(teamName);
            boolean created = false;
            if (team == null) {
                team = scoreboard.registerNewTeam(teamName);
                team.addEntry(entry);
                created = true;
            }
            if (i >= prevSize || !lastLines.get(i).equals(line)) {
                team.prefix(line);
            }
            if (created || sizeChanged || i >= prevSize) {
                objective.getScore(entry).setScore(size - i);
            }
        }
        for (int i = size; i < prevSize; i++) {
            scoreboard.resetScores(LINE_ENTRIES[i]);
        }
        lastLines.clear();
        for (int i = 0; i < size; i++) {
            lastLines.add(lines.get(i));
        }
    }

    /*
     * Removes this board cleanly and restores the server main scoreboard.
     */
    public void delete() {
        if (deleted) {
            return;
        }
        deleted = true;
        if (player.isOnline() && player.getScoreboard() == scoreboard) {
            player.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
        }
        objective.unregister();
    }
}
