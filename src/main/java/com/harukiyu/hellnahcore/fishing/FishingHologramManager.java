package com.harukiyu.hellnahcore.fishing;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.util.TextUtil;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/*
 * Manages the native Paper TextDisplay Hologram showing live Spawn Fishing Tournament
 * leaderboards when active, or next-tournament countdown and schedule list when inactive.
 * Optimized for low client FPS impact and clean shutdown/restart orphan sweeping.
 */
public final class FishingHologramManager {

    private static final NamespacedKey KEY_HOLOGRAM = new NamespacedKey("hellnahcore", "fish_hologram");
    private static final double ACTIVE_PLAYER_RADIUS_SQ = 32.0 * 32.0;

    private final HellnahCore plugin;
    private final FishingManager manager;
    private volatile @Nullable UUID activeEntityUuid;
    private volatile @NotNull String lastRenderedMarkup = "";
    private volatile boolean spawnInFlight = false;

    /*
     * Constructs the FishingHologramManager bound to FishingManager.
     */
    public FishingHologramManager(@NotNull HellnahCore plugin, @NotNull FishingManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    /*
     * Sweeps any old/orphaned hologram entities and spawns a single optimized TextDisplay
     * at the configured location (only when the target chunk is loaded).
     */
    public void respawnIfConfigured() {
        Location loc = manager.getHologramLocation();
        if (loc == null || loc.getWorld() == null || !plugin.isEnabled()) {
            return;
        }
        World world = loc.getWorld();
        if (!world.isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)) {
            this.activeEntityUuid = null;
            this.lastRenderedMarkup = "";
            return;
        }
        if (spawnInFlight) {
            return;
        }
        spawnInFlight = true;
        Bukkit.getRegionScheduler().run(plugin, loc, task -> {
            try {
                if (!world.isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)) {
                    this.activeEntityUuid = null;
                    return;
                }
                sweepOrphanedHolograms(loc);
                String markup = buildHologramMarkup();
                Component comp = TextUtil.parse(markup);
                TextDisplay display = world.spawn(loc, TextDisplay.class, td -> {
                    td.setBillboard(Display.Billboard.VERTICAL);
                    td.setAlignment(TextDisplay.TextAlignment.CENTER);
                    td.setShadowed(true);
                    td.setSeeThrough(false);
                    td.setDefaultBackground(false);
                    td.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
                    td.setBrightness(new Display.Brightness(15, 15));
                    td.setViewRange(0.45f);
                    td.setInterpolationDuration(0);
                    td.setTeleportDuration(0);
                    td.setLineWidth(240);
                    td.setPersistent(false);
                    td.getPersistentDataContainer().set(KEY_HOLOGRAM, PersistentDataType.BYTE, (byte) 1);
                    td.text(comp);
                });
                this.activeEntityUuid = display.getUniqueId();
                this.lastRenderedMarkup = markup;
            } finally {
                spawnInFlight = false;
            }
        });
    }

    /*
     * Updates the live text displayed on the active TextDisplay hologram entity.
     * Skips unloaded chunks, skips when no players are nearby, and skips identical text diffs.
     */
    public void updateText() {
        Location loc = manager.getHologramLocation();
        if (loc == null || loc.getWorld() == null || !plugin.isEnabled()) {
            return;
        }
        World world = loc.getWorld();
        if (!world.isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)) {
            return;
        }
        if (!hasNearbyPlayer(world, loc)) {
            return;
        }
        UUID entityId = this.activeEntityUuid;
        if (entityId == null) {
            respawnIfConfigured();
            return;
        }
        String markup = buildHologramMarkup();
        if (markup.equals(this.lastRenderedMarkup)) {
            return;
        }
        Component text = TextUtil.parse(markup);
        Bukkit.getRegionScheduler().run(plugin, loc, task -> {
            if (!world.isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)) {
                return;
            }
            Entity entity = Bukkit.getEntity(entityId);
            if (entity instanceof TextDisplay td && td.isValid()) {
                td.text(text);
                this.lastRenderedMarkup = markup;
            } else {
                this.activeEntityUuid = null;
                this.lastRenderedMarkup = "";
                respawnIfConfigured();
            }
        });
    }

    /*
     * Removes the active TextDisplay hologram and sweeps any nearby orphans cleanly.
     * Executes synchronously during plugin disable so entities are never left behind after restart.
     */
    public void despawn() {
        UUID entityId = this.activeEntityUuid;
        this.activeEntityUuid = null;
        this.lastRenderedMarkup = "";
        Location loc = manager.getHologramLocation();
        if (loc == null || loc.getWorld() == null) {
            return;
        }
        if (!plugin.isEnabled()) {
            try {
                if (entityId != null) {
                    Entity e = Bukkit.getEntity(entityId);
                    if (e != null && e.isValid()) {
                        e.remove();
                    }
                }
                if (loc.getWorld().isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)) {
                    sweepOrphanedHolograms(loc);
                }
            } catch (Throwable ignored) {
            }
            return;
        }
        Bukkit.getRegionScheduler().run(plugin, loc, task -> {
            if (entityId != null) {
                Entity e = Bukkit.getEntity(entityId);
                if (e != null && e.isValid()) {
                    e.remove();
                }
            }
            if (loc.getWorld().isChunkLoaded(loc.getBlockX() >> 4, loc.getBlockZ() >> 4)) {
                sweepOrphanedHolograms(loc);
            }
        });
    }

    /*
     * Sweeps any old or orphaned Fishing Tournament TextDisplay entities near the configured location.
     */
    private void sweepOrphanedHolograms(@NotNull Location loc) {
        World world = loc.getWorld();
        if (world == null) {
            return;
        }
        for (Entity nearby : world.getNearbyEntities(loc, 8.0, 8.0, 8.0)) {
            if (!(nearby instanceof TextDisplay td)) {
                continue;
            }
            if (td.getPersistentDataContainer().has(KEY_HOLOGRAM, PersistentDataType.BYTE)) {
                td.remove();
                continue;
            }
            Component text = td.text();
            String plain = TextUtil.plain(text);
            if (plain.contains("FISHING TOURNAMENT")) {
                td.remove();
            }
        }
    }

    /*
     * Checks whether at least one online player is within view distance of the hologram.
     */
    private static boolean hasNearbyPlayer(@NotNull World world, @NotNull Location loc) {
        for (Player p : world.getPlayers()) {
            if (p.getLocation().distanceSquared(loc) <= ACTIVE_PLAYER_RADIUS_SQ) {
                return true;
            }
        }
        return false;
    }

    /*
     * Builds the dynamic MiniMessage markup for either an active tournament or inactive countdown state.
     */
    private @NotNull String buildHologramMarkup() {
        StringBuilder sb = new StringBuilder();
        sb.append("<#48CAE4><bold>FISHING TOURNAMENT</bold></#48CAE4>\n");
        if (manager.isTournamentActive()) {
            sb.append("<#00E676>ACTIVE</#00E676> <dark_gray>|</dark_gray> <white>")
                    .append(manager.getActiveMode().getLabel(false)).append("</white>\n")
                    .append("<gray>Time Left: <#FFD166>")
                    .append(FishingManager.formatCountdown(manager.getRemainingTournamentSeconds()))
                    .append("</#FFD166></gray>\n")
                    .append("<gray>Boost: <#55FF55>+").append((int) manager.getRarityLuckBonusPercent())
                    .append("% Rarity</#55FF55> <dark_gray>|</dark_gray> <#55FF55>+")
                    .append((int) manager.getWeightBonusPercent()).append("% Weight</#55FF55></gray>\n\n");

            List<FishingManager.TournamentScore> top = manager.getTopScores(5);
            if (top.isEmpty()) {
                sb.append("<gray>Cast your rod in Spawn to take #1!</gray>");
            } else {
                for (int i = 0; i < top.size(); i++) {
                    FishingManager.TournamentScore sc = top.get(i);
                    sb.append("<#FFD166>#").append(i + 1).append(" </#FFD166><white>")
                            .append(TextUtil.escape(sc.getName())).append("</white> <dark_gray>-</dark_gray> <#00E676>")
                            .append(FishData.formatWeight(sc.getScore(manager.getActiveMode()))).append("</#00E676>");
                    if (i + 1 < top.size()) {
                        sb.append("\n");
                    }
                }
            }
        } else {
            sb.append("<#FF5555>Tournament Inactive</#FF5555>\n\n");
            FishingManager.NextScheduleInfo next = manager.getNextSchedule();
            if (next != null) {
                long secs = next.secondsUntil();
                String countdown = secs >= 120L
                        ? formatCoarseCountdown(secs)
                        : FishingManager.formatCountdown(secs);
                sb.append("<gray>Starts in: <#FFD166>")
                        .append(countdown).append("</#FFD166></gray>\n")
                        .append("<gray>Next Mode: <white>")
                        .append(next.schedule().mode().getLabel(false)).append("</white> (")
                        .append(next.schedule().durationMinutes()).append("m)</gray>\n\n");
            } else {
                sb.append("<gray>No schedules configured yet.</gray>\n\n");
            }
            List<FishingManager.TournamentSchedule> all = manager.getSchedules();
            if (!all.isEmpty()) {
                sb.append("<gold>Daily Schedule:</gold>\n");
                for (int i = 0; i < all.size(); i++) {
                    FishingManager.TournamentSchedule sc = all.get(i);
                    sb.append("<gray>- <white>").append(sc.timeHHmm()).append("</white> ")
                            .append(sc.mode().getLabel(false)).append(" (").append(sc.durationMinutes()).append("m)</gray>");
                    if (i + 1 < all.size()) {
                        sb.append("\n");
                    }
                }
            }
        }
        return sb.toString();
    }

    /*
     * Formats idle countdowns in hours/minutes so TextDisplay clients avoid per-second re-tessellation.
     */
    private static @NotNull String formatCoarseCountdown(long seconds) {
        long safe = Math.max(0L, seconds);
        long hours = safe / 3600L;
        long mins = (safe % 3600L) / 60L;
        if (hours > 0L) {
            return hours + "h " + String.format(java.util.Locale.US, "%02dm", mins);
        }
        return mins + "m";
    }
}
