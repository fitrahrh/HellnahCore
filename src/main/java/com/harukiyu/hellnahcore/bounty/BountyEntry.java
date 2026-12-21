package com.harukiyu.hellnahcore.bounty;

import org.jetbrains.annotations.NotNull;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/*
 * Active bounty record storing the target identity, total pooled reward, and individual contributors.
 */
public final class BountyEntry {

    private final UUID targetUuid;
    private String targetName;
    private double totalAmount;
    private boolean blockSameGuild;
    private final Map<UUID, Double> contributors = new LinkedHashMap<>();
    private final long createdAt;
    private long updatedAt;

    /*
     * Constructs a BountyEntry for a target player.
     */
    public BountyEntry(@NotNull UUID targetUuid,
                       @NotNull String targetName,
                       double totalAmount,
                       boolean blockSameGuild,
                       long createdAt,
                       long updatedAt) {
        this.targetUuid = targetUuid;
        this.targetName = targetName;
        this.totalAmount = Math.max(0.0, totalAmount);
        this.blockSameGuild = blockSameGuild;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public @NotNull UUID getTargetUuid() {
        return targetUuid;
    }

    public @NotNull String getTargetName() {
        return targetName;
    }

    public void setTargetName(@NotNull String targetName) {
        this.targetName = targetName;
    }

    public double getTotalAmount() {
        return totalAmount;
    }

    public boolean isBlockSameGuild() {
        return blockSameGuild;
    }

    public void setBlockSameGuild(boolean blockSameGuild) {
        this.blockSameGuild = blockSameGuild;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public long getUpdatedAt() {
        return updatedAt;
    }

    public @NotNull Map<UUID, Double> getContributors() {
        return Collections.unmodifiableMap(contributors);
    }

    /*
     * Adds a contribution to the bounty pool and updates the timestamp.
     */
    public void addContribution(@NotNull UUID contributorUuid, double amount) {
        if (amount <= 0.0) {
            return;
        }
        contributors.merge(contributorUuid, amount, Double::sum);
        this.totalAmount += amount;
        this.updatedAt = System.currentTimeMillis();
    }

    /*
     * Serializes contributor UUID-amount pairs into a compact storage string.
     */
    public @NotNull String serializeContributors() {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<UUID, Double> e : contributors.entrySet()) {
            if (!sb.isEmpty()) {
                sb.append(';');
            }
            sb.append(e.getKey()).append(':').append(String.format(java.util.Locale.US, "%.2f", e.getValue()));
        }
        return sb.toString();
    }

    /*
     * Restores serialized contributor pairs from database storage.
     */
    public void loadContributors(@NotNull String raw) {
        contributors.clear();
        if (raw.isBlank()) {
            return;
        }
        for (String token : raw.split(";")) {
            int sep = token.indexOf(':');
            if (sep <= 0) {
                continue;
            }
            try {
                UUID u = UUID.fromString(token.substring(0, sep).trim());
                double amt = Double.parseDouble(token.substring(sep + 1).trim());
                if (amt > 0.0) {
                    contributors.put(u, amt);
                }
            } catch (IllegalArgumentException ignored) {
            }
        }
    }
}
