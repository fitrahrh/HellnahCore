package com.harukiyu.hellnahcore.portal;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/*
 * Definition of a Custom Portal supporting fixed teleport, instant Solo RTP,
 * and player or console command execution upon entry.
 */
public final class CustomPortal {

    /*
     * Primary action triggered when a player steps into the portal.
     */
    public enum ActionType {
        NONE,
        TELEPORT,
        RTP_SOLO,
        COMMAND_ONLY
    }

    private final String name;
    private PortalCuboid region;
    private boolean enabled;
    private PortalTrigger trigger;
    private int cooldownSeconds;
    private String requiredPermission;
    private ActionType actionType;

    private @Nullable String destWorld;
    private double destX;
    private double destY;
    private double destZ;
    private float destYaw;
    private float destPitch;

    private @Nullable String rtpDimension;

    private final List<String> playerCommands = new ArrayList<>();
    private final List<String> consoleCommands = new ArrayList<>();

    /*
     * Creates a new enabled CustomPortal with a default 3-second cooldown.
     */
    public CustomPortal(@NotNull String name, @NotNull PortalCuboid region, @NotNull PortalTrigger trigger) {
        this.name = name;
        this.region = region;
        this.enabled = true;
        this.trigger = trigger;
        this.cooldownSeconds = 3;
        this.requiredPermission = "";
        this.actionType = ActionType.NONE;
    }

    public @NotNull String getName() {
        return name;
    }

    public @NotNull PortalCuboid getRegion() {
        return region;
    }

    public void setRegion(@NotNull PortalCuboid region) {
        this.region = region;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public @NotNull PortalTrigger getTrigger() {
        return trigger;
    }

    public void setTrigger(@NotNull PortalTrigger trigger) {
        this.trigger = trigger;
    }

    public int getCooldownSeconds() {
        return cooldownSeconds;
    }

    public void setCooldownSeconds(int cooldownSeconds) {
        this.cooldownSeconds = Math.max(0, cooldownSeconds);
    }

    public @NotNull String getRequiredPermission() {
        return requiredPermission;
    }

    public void setRequiredPermission(@Nullable String requiredPermission) {
        this.requiredPermission = requiredPermission == null ? "" : requiredPermission.trim();
    }

    public @NotNull ActionType getActionType() {
        return actionType;
    }

    public void setActionType(@NotNull ActionType actionType) {
        this.actionType = actionType;
    }

    /*
     * Sets the fixed teleport destination for ActionType.TELEPORT.
     */
    public void setDestination(@NotNull Location loc) {
        if (loc.getWorld() == null) {
            return;
        }
        this.destWorld = loc.getWorld().getName();
        this.destX = loc.getX();
        this.destY = loc.getY();
        this.destZ = loc.getZ();
        this.destYaw = loc.getYaw();
        this.destPitch = loc.getPitch();
    }

    /*
     * Restores a persisted fixed destination directly from YAML coordinates.
     */
    public void setRawDestination(@Nullable String world, double x, double y, double z, float yaw, float pitch) {
        this.destWorld = world;
        this.destX = x;
        this.destY = y;
        this.destZ = z;
        this.destYaw = yaw;
        this.destPitch = pitch;
    }

    /*
     * Resolves the fixed teleport destination Location, or null if world is unloaded.
     */
    public @Nullable Location getDestination() {
        if (destWorld == null || destWorld.isBlank()) {
            return null;
        }
        World w = Bukkit.getWorld(destWorld);
        return w != null ? new Location(w, destX, destY, destZ, destYaw, destPitch) : null;
    }

    public @Nullable String getDestWorld() {
        return destWorld;
    }

    public double getDestX() {
        return destX;
    }

    public double getDestY() {
        return destY;
    }

    public double getDestZ() {
        return destZ;
    }

    public float getDestYaw() {
        return destYaw;
    }

    public float getDestPitch() {
        return destPitch;
    }

    public @Nullable String getRtpDimension() {
        return rtpDimension;
    }

    public void setRtpDimension(@Nullable String rtpDimension) {
        this.rtpDimension = (rtpDimension == null || rtpDimension.isBlank()) ? null : rtpDimension.trim().toLowerCase();
    }

    public @NotNull List<String> getPlayerCommands() {
        return Collections.unmodifiableList(playerCommands);
    }

    public @NotNull List<String> getConsoleCommands() {
        return Collections.unmodifiableList(consoleCommands);
    }

    public void addPlayerCommand(@NotNull String cmd) {
        String clean = cmd.trim();
        if (clean.startsWith("/")) {
            clean = clean.substring(1);
        }
        if (!clean.isEmpty()) {
            playerCommands.add(clean);
        }
    }

    public void addConsoleCommand(@NotNull String cmd) {
        String clean = cmd.trim();
        if (clean.startsWith("/")) {
            clean = clean.substring(1);
        }
        if (!clean.isEmpty()) {
            consoleCommands.add(clean);
        }
    }

    public void clearCommands() {
        playerCommands.clear();
        consoleCommands.clear();
    }
}
