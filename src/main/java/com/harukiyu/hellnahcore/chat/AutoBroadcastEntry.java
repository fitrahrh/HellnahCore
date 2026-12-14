package com.harukiyu.hellnahcore.chat;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/*
 * Mutable model representing a single scheduled auto-broadcast entry persisted in autobroadcast.yml.
 */
public final class AutoBroadcastEntry {

    private final String id;
    private final List<String> lines;

    /*
     * Creates an auto-broadcast entry with its unique identifier and list of MiniMessage lines.
     */
    public AutoBroadcastEntry(@NotNull String id, @NotNull List<String> lines) {
        this.id = id;
        this.lines = new ArrayList<>(lines);
    }

    /*
     * Returns the unique lowercase broadcast entry ID.
     */
    public @NotNull String getId() {
        return id;
    }

    /*
     * Returns the mutable list of message lines for this broadcast entry.
     */
    public @NotNull List<String> getLines() {
        return lines;
    }
}
