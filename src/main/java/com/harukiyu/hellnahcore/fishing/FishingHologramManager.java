package com.harukiyu.hellnahcore.fishing;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.util.TextUtil;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.TextDisplay;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/*
 * Manages the native Paper TextDisplay Hologram showing live Spawn Fishing Tournament
 * leaderboards when active, or next-tournament countdown and schedule list when inactive.
 */
public final class FishingHologramManager {

    private static final NamespacedKey KEY_HOLOGRAM = new NamespacedKey("hellnahcore", "fish_hologram");

    private final HellnahCore plugin;
    private final FishingManager manager;
    private volatile @Nullable UUID activeEntityUuid;

    /*
     * Constructs the FishingHologramManager bound to FishingManager.
     */
    public FishingHologramManager(@NotNull HellnahCore plugin, @NotNull FishingManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    /*
     * Despawns any previous hologram entity and spawns a fresh TextDisplay at the configured location.
     */
    public void respawnIfConfigured() {
        despawn();
        Location loc = manager.getHologramLocation();
        if (loc == null || loc.getWorld() == null) {
            return;
        }
        Bukkit.getRegionScheduler().run(plugin, loc, task -> {
            for (Entity nearby : loc.getWorld().getNearbyEntities(loc, 3.0, 3.0, 3.0)) {
                if (nearby instanceof TextDisplay td
                        && td.getPersistentDataContainer().has(KEY_HOLOGRAM, PersistentDataType.BYTE)) {
                    td.remove();
                }
            }
            TextDisplay display = loc.getWorld().spawn(loc, TextDisplay.class, td -> {
                td.setBillboard(Display.Billboard.CENTER);
                td.setShadowed(true);
                td.setSeeThrough(false);
                td.setDefaultBackground(false);
                td.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
                td.setBrightness(new Display.Brightness(15, 15));
                td.setLineWidth(240);
                td.setPersistent(false);
                td.getPersistentDataContainer().set(KEY_HOLOGRAM, PersistentDataType.BYTE, (byte) 1);
                td.text(buildHologramComponent());
            });
            this.activeEntityUuid = display.getUniqueId();
        });
    }

    /*
     * Updates the live text displayed on the active TextDisplay hologram entity.
     */
    public void updateText() {
        Location loc = manager.getHologramLocation();
        if (loc == null || loc.getWorld() == null) {
            return;
        }
        UUID entityId = this.activeEntityUuid;
        if (entityId == null) {
            respawnIfConfigured();
            return;
        }
        Component text = buildHologramComponent();
        Bukkit.getRegionScheduler().run(plugin, loc, task -> {
            Entity entity = Bukkit.getEntity(entityId);
            if (entity instanceof TextDisplay td && td.isValid()) {
                td.text(text);
            } else {
                respawnIfConfigured();
            }
        });
    }

    /*
     * Removes the active TextDisplay hologram cleanly.
     */
    public void despawn() {
        UUID entityId = this.activeEntityUuid;
        this.activeEntityUuid = null;
        Location loc = manager.getHologramLocation();
        if (entityId != null && loc != null && loc.getWorld() != null) {
            Bukkit.getRegionScheduler().run(plugin, loc, task -> {
                Entity e = Bukkit.getEntity(entityId);
                if (e != null && e.isValid()) {
                    e.remove();
                }
            });
        }
    }

    /*
     * Builds the dynamic hologram text for either an active tournament or inactive countdown state.
     */
    private @NotNull Component buildHologramComponent() {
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
                sb.append("<gray>Starts in: <#FFD166>")
                        .append(FishingManager.formatCountdown(next.secondsUntil())).append("</#FFD166></gray>\n")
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
        return TextUtil.parse(sb.toString());
    }
}
