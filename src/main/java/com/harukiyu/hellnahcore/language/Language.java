package com.harukiyu.hellnahcore.language;

import org.jetbrains.annotations.NotNull;

import java.util.Locale;

/*
 * Immutable language metadata model supporting HellnahCore's 2 official languages (id_ID & en_US).
 */
public record Language(@NotNull String code, @NotNull String name, @NotNull String fallbackCode) {

    /*
     * Matches user input such as id, id_ID, indonesia, en, en_US, or english.
     */
    public boolean matchesQuery(@NotNull String query) {
        String clean = query.trim().toLowerCase(Locale.ROOT).replace('-', '_');
        if (code.equalsIgnoreCase(clean) || name.equalsIgnoreCase(query.trim())) {
            return true;
        }
        if (code.equalsIgnoreCase("id_ID")) {
            return clean.equals("id") || clean.equals("in") || clean.equals("indonesia") || clean.equals("indo");
        }
        if (code.equalsIgnoreCase("en_US")) {
            return clean.equals("en") || clean.equals("english") || clean.equals("inggris");
        }
        return false;
    }

    /*
     * Matches a player's Minecraft client Locale against this language.
     */
    public boolean matchesLocale(@NotNull Locale locale) {
        String lang = locale.getLanguage().toLowerCase(Locale.ROOT);
        if (code.equalsIgnoreCase("id_ID")) {
            return lang.equals("id") || lang.equals("in");
        }
        if (code.equalsIgnoreCase("en_US")) {
            return lang.equals("en");
        }
        return false;
    }
}
