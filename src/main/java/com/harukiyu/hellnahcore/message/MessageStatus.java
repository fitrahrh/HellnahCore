package com.harukiyu.hellnahcore.message;

import org.jetbrains.annotations.NotNull;

/*
 * Official 5-Status Color SOP palette paired with the Hellnah system chat prefix.
 */
public enum MessageStatus {

    SUCCESS("<#00E676>"),
    ERROR("<#D90429>"),
    WARNING("<#FFB703>"),
    CONFIRM("<#83C5BE>"),
    INFO("<#A8DADC>");

    private final String textColorTag;

    /*
     * Creates a message status with its primary MiniMessage color tag.
     */
    MessageStatus(@NotNull String textColorTag) {
        this.textColorTag = textColorTag;
    }

    /*
     * Returns the primary MiniMessage color tag for this status.
     */
    public @NotNull String getTextColorTag() {
        return textColorTag;
    }
}
