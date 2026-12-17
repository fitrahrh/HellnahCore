package com.harukiyu.hellnahcore.ranked;

import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Location;
import org.bukkit.WorldBorder;
import org.bukkit.block.BlockState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/*
 * Active PvP Ranked or Guild Ranked arena session tracking participants, per-guild slot caps,
 * virtual shrinking WorldBorder, kill attribution, block rollback snapshots, and match phase.
 */
public final class RankedSession {

    /*
     * Match lifecycle phases modeled after Gladiator Event.
     */
    public enum Phase {
        LOBBY,
        COUNTDOWN,
        FIGHTING,
        ENDED
    }

    /*
     * Immutable elimination record used to calculate placement RP and match podiums.
     */
    public record EliminatedEntry(@NotNull UUID playerUuid,
                                  @NotNull String playerName,
                                  @Nullable UUID guildId,
                                  int placement,
                                  int kills) {
    }

    private final UUID sessionId = UUID.randomUUID();
    private final RankedMode mode;
    private final RankedKitMode kitMode;
    private final RankedArena arena;
    private final int maxMembersPerGuild;
    private final boolean forcedByAdmin;

    private final Set<UUID> alivePlayers = ConcurrentHashMap.newKeySet();
    private final Set<UUID> spectators = ConcurrentHashMap.newKeySet();
    private final Map<UUID, String> participantNames = new ConcurrentHashMap<>();
    private final Map<UUID, RankedPlayerSnapshot> snapshots = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> killCounts = new ConcurrentHashMap<>();
    private final List<EliminatedEntry> eliminationOrder = Collections.synchronizedList(new ArrayList<>());

    private final Map<UUID, UUID> playerGuilds = new ConcurrentHashMap<>();
    private final Map<UUID, Set<UUID>> guildSlots = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> explosionOwners = new ConcurrentHashMap<>();
    private final Map<Location, BlockState> modifiedBlocks = new ConcurrentHashMap<>();

    private Phase phase = Phase.LOBBY;
    private int phaseCountdownSeconds;
    private int elapsedFightSeconds = 0;
    private double currentDiameter;
    private @Nullable WorldBorder virtualBorder;
    private @Nullable BossBar bossBar;

    /*
     * Creates a new RankedSession in LOBBY phase.
     */
    public RankedSession(@NotNull RankedMode mode,
                         @NotNull RankedKitMode kitMode,
                         @NotNull RankedArena arena,
                         int maxMembersPerGuild,
                         int lobbySeconds,
                         boolean forcedByAdmin) {
        this.mode = mode;
        this.kitMode = kitMode;
        this.arena = arena;
        this.maxMembersPerGuild = Math.max(1, maxMembersPerGuild);
        this.phaseCountdownSeconds = Math.max(10, lobbySeconds);
        this.currentDiameter = arena.getInitialDiameter();
        this.forcedByAdmin = forcedByAdmin;
    }

    /*
     * Returns the unique session UUID.
     */
    public @NotNull UUID getSessionId() {
        return sessionId;
    }

    /*
     * Returns the ranked match mode (PVP or GUILD).
     */
    public @NotNull RankedMode getMode() {
        return mode;
    }

    /*
     * Returns the kit mode (VANILLA or OWN).
     */
    public @NotNull RankedKitMode getKitMode() {
        return kitMode;
    }

    /*
     * Returns the backing RankedArena definition.
     */
    public @NotNull RankedArena getArena() {
        return arena;
    }

    /*
     * Returns the maximum concurrent members allowed per guild in GUILD Ranked mode.
     */
    public int getMaxMembersPerGuild() {
        return maxMembersPerGuild;
    }

    /*
     * Returns whether this session was manually triggered by an admin.
     */
    public boolean isForcedByAdmin() {
        return forcedByAdmin;
    }

    /*
     * Returns the current match phase.
     */
    public @NotNull Phase getPhase() {
        return phase;
    }

    /*
     * Updates the current match phase.
     */
    public void setPhase(@NotNull Phase phase) {
        this.phase = phase;
    }

    /*
     * Returns remaining seconds in LOBBY or COUNTDOWN phase.
     */
    public int getPhaseCountdownSeconds() {
        return phaseCountdownSeconds;
    }

    /*
     * Sets remaining countdown seconds.
     */
    public void setPhaseCountdownSeconds(int phaseCountdownSeconds) {
        this.phaseCountdownSeconds = Math.max(0, phaseCountdownSeconds);
    }

    /*
     * Returns elapsed seconds since FIGHTING started.
     */
    public int getElapsedFightSeconds() {
        return elapsedFightSeconds;
    }

    /*
     * Increments elapsed fight seconds by one.
     */
    public void incrementElapsedFightSeconds() {
        this.elapsedFightSeconds++;
    }

    /*
     * Returns the current active playzone diameter.
     */
    public double getCurrentDiameter() {
        return currentDiameter;
    }

    /*
     * Updates the current playzone diameter.
     */
    public void setCurrentDiameter(double currentDiameter) {
        this.currentDiameter = currentDiameter;
    }

    /*
     * Returns the per-player virtual WorldBorder instance.
     */
    public @Nullable WorldBorder getVirtualBorder() {
        return virtualBorder;
    }

    /*
     * Sets the per-player virtual WorldBorder instance.
     */
    public void setVirtualBorder(@Nullable WorldBorder virtualBorder) {
        this.virtualBorder = virtualBorder;
    }

    /*
     * Returns the session BossBar.
     */
    public @Nullable BossBar getBossBar() {
        return bossBar;
    }

    /*
     * Sets the session BossBar.
     */
    public void setBossBar(@Nullable BossBar bossBar) {
        this.bossBar = bossBar;
    }

    /*
     * Returns the set of alive combatant UUIDs.
     */
    public @NotNull Set<UUID> getAlivePlayers() {
        return alivePlayers;
    }

    /*
     * Returns the set of spectator UUIDs.
     */
    public @NotNull Set<UUID> getSpectators() {
        return spectators;
    }

    /*
     * Returns cached participant names.
     */
    public @NotNull Map<UUID, String> getParticipantNames() {
        return participantNames;
    }

    /*
     * Returns stored survival state snapshots for all participants.
     */
    public @NotNull Map<UUID, RankedPlayerSnapshot> getSnapshots() {
        return snapshots;
    }

    /*
     * Returns per-participant kill counts in this match.
     */
    public @NotNull Map<UUID, Integer> getKillCounts() {
        return killCounts;
    }

    /*
     * Returns the ordered list of eliminated participants.
     */
    public @NotNull List<EliminatedEntry> getEliminationOrder() {
        return eliminationOrder;
    }

    /*
     * Returns player-to-guild mapping for GUILD Ranked mode.
     */
    public @NotNull Map<UUID, UUID> getPlayerGuilds() {
        return playerGuilds;
    }

    /*
     * Returns enrolled player slots grouped by guild UUID (enforces first-come-first-served cap).
     */
    public @NotNull Map<UUID, Set<UUID>> getGuildSlots() {
        return guildSlots;
    }

    /*
     * Returns explosion entity attribution map (Crystal / TNT kill credit).
     */
    public @NotNull Map<UUID, UUID> getExplosionOwners() {
        return explosionOwners;
    }

    /*
     * Returns original block states captured before arena modifications for rollback.
     */
    public @NotNull Map<Location, BlockState> getModifiedBlocks() {
        return modifiedBlocks;
    }

    /*
     * Attempts to claim a first-come-first-served slot for a player inside their guild.
     */
    public synchronized boolean tryClaimGuildSlot(@NotNull UUID guildId, @NotNull UUID playerUuid) {
        Set<UUID> slots = guildSlots.computeIfAbsent(guildId, k -> ConcurrentHashMap.newKeySet());
        if (slots.contains(playerUuid)) {
            return true;
        }
        if (slots.size() >= maxMembersPerGuild) {
            return false;
        }
        slots.add(playerUuid);
        playerGuilds.put(playerUuid, guildId);
        return true;
    }

    /*
     * Releases a guild slot when a player leaves during LOBBY before the match begins.
     */
    public synchronized void releaseGuildSlot(@NotNull UUID playerUuid) {
        UUID gid = playerGuilds.remove(playerUuid);
        if (gid != null) {
            Set<UUID> slots = guildSlots.get(gid);
            if (slots != null) {
                slots.remove(playerUuid);
                if (slots.isEmpty()) {
                    guildSlots.remove(gid);
                }
            }
        }
    }

    /*
     * Checks whether two players belong to the same Guild in this GUILD Ranked match.
     */
    public boolean areTeammates(@NotNull UUID a, @NotNull UUID b) {
        if (mode != RankedMode.GUILD) {
            return false;
        }
        UUID ga = playerGuilds.get(a);
        UUID gb = playerGuilds.get(b);
        return ga != null && ga.equals(gb);
    }

    /*
     * Counts how many distinct Guilds still have at least one alive member in the arena.
     */
    public int getAliveGuildCount() {
        Set<UUID> aliveGuilds = ConcurrentHashMap.newKeySet();
        for (UUID alive : alivePlayers) {
            UUID gid = playerGuilds.get(alive);
            if (gid != null) {
                aliveGuilds.add(gid);
            }
        }
        return aliveGuilds.size();
    }

    /*
     * Returns the sole surviving Guild UUID when only one Guild remains alive, or null otherwise.
     */
    public @Nullable UUID getLastStandingGuildId() {
        UUID found = null;
        for (UUID alive : alivePlayers) {
            UUID gid = playerGuilds.get(alive);
            if (gid == null) {
                continue;
            }
            if (found == null) {
                found = gid;
            } else if (!found.equals(gid)) {
                return null;
            }
        }
        return found;
    }
}
