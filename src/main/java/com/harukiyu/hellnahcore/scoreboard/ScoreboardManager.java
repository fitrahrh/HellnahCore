package com.harukiyu.hellnahcore.scoreboard;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.config.ScoreboardConfig;
import com.harukiyu.hellnahcore.database.PlayerData;
import com.harukiyu.hellnahcore.hook.BedrockColorUtil;
import com.harukiyu.hellnahcore.hook.BedrockFormHook;
import com.harukiyu.hellnahcore.hook.PlaceholderAPIHook;
import com.harukiyu.hellnahcore.util.TextUtil;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/*
 * Manages personal toggleable Survival Scoreboards driven by scoreboard.yml,
 * PlaceholderAPI, Bedrock Mojangles safety, and flicker-free FastPlayerBoard rendering.
 */
public final class ScoreboardManager implements Listener {

    private final HellnahCore plugin;
    private final Map<UUID, FastPlayerBoard> activeBoards = new ConcurrentHashMap<>();
    private @Nullable ScheduledTask updateTask;

    /*
     * Creates the scoreboard manager bound to HellnahCore.
     */
    public ScoreboardManager(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    /*
     * Starts or restarts the async scoreboard update loop.
     */
    public synchronized void start() {
        stop();
        ScoreboardConfig cfg = plugin.getConfigManager().getScoreboardConfig();
        long intervalMs = Math.max(500L, cfg.getUpdateIntervalTicks() * 50L);
        this.updateTask = Bukkit.getAsyncScheduler().runAtFixedRate(plugin, task -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (player.isOnline()) {
                    updatePlayer(player);
                }
            }
        }, 500L, intervalMs, TimeUnit.MILLISECONDS);
    }

    /*
     * Stops the update loop and removes all active sidebar scoreboards cleanly.
     */
    public synchronized void stop() {
        if (updateTask != null) {
            updateTask.cancel();
            updateTask = null;
        }
    }

    /*
     * Fully shuts down scoreboards during plugin disable.
     */
    public synchronized void shutdown() {
        stop();
        for (Player player : Bukkit.getOnlinePlayers()) {
            removeBoard(player);
        }
        activeBoards.clear();
    }

    /*
     * Cleans up cached board state when a player quits.
     */
    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        activeBoards.remove(event.getPlayer().getUniqueId());
    }

    /*
     * Returns the player's active FastPlayerBoard if visible.
     */
    public @Nullable FastPlayerBoard getBoard(@NotNull UUID uuid) {
        return activeBoards.get(uuid);
    }

    /*
     * Removes a player's sidebar scoreboard safely.
     */
    public void removeBoard(@NotNull Player player) {
        FastPlayerBoard board = activeBoards.remove(player.getUniqueId());
        if (board != null) {
            board.delete();
        }
    }

    /*
     * Toggles a player's personal scoreboard preference and persists asynchronously.
     */
    public boolean toggle(@NotNull Player player) {
        PlayerData data = plugin.getPlayerDataManager().getData(player);
        boolean next = !data.isScoreboardEnabled();
        data.setScoreboardEnabled(next);
        plugin.getPlayerDataManager().saveAsync(data);
        if (next) {
            updatePlayer(player);
            plugin.getMessageService().sendKey(player, "scoreboard.enabled");
        } else {
            removeBoard(player);
            plugin.getMessageService().sendKey(player, "scoreboard.disabled");
        }
        return next;
    }

    /*
     * Evaluates scoreboard title and lines with PAPI and applies them safely on the main thread.
     */
    public void updatePlayer(@NotNull Player player) {
        ScoreboardConfig cfg = plugin.getConfigManager().getScoreboardConfig();
        PlayerData data = plugin.getPlayerDataManager().getData(player);
        if (!cfg.isEnabled() || !data.isScoreboardEnabled()) {
            Bukkit.getScheduler().runTask(plugin, () -> removeBoard(player));
            return;
        }

        boolean bedrock = BedrockFormHook.isBedrockPlayer(player);
        String rawTitle = PlaceholderAPIHook.setPlaceholders(player, cfg.getTitle());
        Component title = TextUtil.parse(rawTitle);
        if (bedrock) {
            title = BedrockColorUtil.sanitizeChatComponentForBedrock(title);
        }

        List<Component> rendered = new ArrayList<>();
        for (String lineTemplate : cfg.getLines()) {
            if (lineTemplate == null || lineTemplate.isEmpty()) {
                rendered.add(Component.empty());
                continue;
            }
            String parsed = PlaceholderAPIHook.setPlaceholders(player, lineTemplate);
            Component comp = TextUtil.parse(parsed);
            if (bedrock) {
                comp = BedrockColorUtil.sanitizeChatComponentForBedrock(comp);
            }
            rendered.add(comp);
        }

        Component finalTitle = title;
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            FastPlayerBoard board = activeBoards.computeIfAbsent(player.getUniqueId(), k -> new FastPlayerBoard(player));
            board.update(finalTitle, rendered);
        });
    }
}
