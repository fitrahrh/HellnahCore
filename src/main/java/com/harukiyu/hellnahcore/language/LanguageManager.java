package com.harukiyu.hellnahcore.language;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.database.PlayerData;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/*
 * Manages the dedicated languages/ directory (id_ID.yml and en_US.yml)
 * and resolves per-player or auto-detected locale translations.
 */
public final class LanguageManager {

    private final HellnahCore plugin;
    private final Map<String, Language> languages = new LinkedHashMap<>();
    private final Map<String, YamlConfiguration> bundles = new LinkedHashMap<>();
    private String defaultCode = "id_ID";

    /*
     * Creates the language manager and extracts default language files.
     */
    public LanguageManager(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
        reload();
    }

    /*
     * Ensures languages/id_ID.yml and languages/en_US.yml exist and reloads both bundles.
     */
    public void reload() {
        languages.clear();
        bundles.clear();
        this.defaultCode = plugin.getConfig().getString("language.default-language", "id_ID");

        loadBundle("languages/id_ID.yml", new Language("id_ID", "Bahasa Indonesia", "en_US"));
        loadBundle("languages/en_US.yml", new Language("en_US", "English", "id_ID"));
    }

    /*
     * Extracts a language YAML bundle if absent and registers it into memory.
     */
    private void loadBundle(@NotNull String resourcePath, @NotNull Language fallbackMeta) {
        plugin.getConfigManager().ensureResource(resourcePath);
        File file = new File(plugin.getDataFolder(), resourcePath);
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        String code = Objects.requireNonNullElse(yaml.getString("language.code"), fallbackMeta.code());
        String name = Objects.requireNonNullElse(yaml.getString("language.name"), fallbackMeta.name());
        String fb = Objects.requireNonNullElse(yaml.getString("language.fallback"), fallbackMeta.fallbackCode());
        Language lang = new Language(code, name, fb);
        languages.put(code.toLowerCase(Locale.ROOT), lang);
        bundles.put(code.toLowerCase(Locale.ROOT), yaml);
    }

    /*
     * Returns the two registered languages (Bahasa Indonesia and English).
     */
    public @NotNull Collection<Language> getRegisteredLanguages() {
        return languages.values();
    }

    /*
     * Finds a registered language by code, alias, or display name.
     */
    public @Nullable Language findLanguage(@Nullable String query) {
        if (query == null || query.isBlank()) {
            return null;
        }
        for (Language lang : languages.values()) {
            if (lang.matchesQuery(query)) {
                return lang;
            }
        }
        return null;
    }

    /*
     * Resolves a language by code or returns the configured default language.
     */
    public @NotNull Language getLanguageOrDefault(@Nullable String code) {
        Language found = findLanguage(code);
        if (found != null) {
            return found;
        }
        Language def = findLanguage(defaultCode);
        return def != null ? def : languages.values().iterator().next();
    }

    /*
     * Matches a Minecraft client Locale to one of the two supported languages.
     */
    public @Nullable Language findMatchingLocale(@Nullable Locale locale) {
        if (locale == null) {
            return null;
        }
        for (Language lang : languages.values()) {
            if (lang.matchesLocale(locale)) {
                return lang;
            }
        }
        return null;
    }

    /*
     * Resolves the effective active language for an online player.
     */
    public @NotNull Language getEffectiveLanguage(@NotNull Player player) {
        PlayerData data = plugin.getPlayerDataManager().getData(player);
        String manualCode = data.getLanguageCode();
        if (manualCode != null && !manualCode.isBlank()) {
            Language manual = findLanguage(manualCode);
            if (manual != null) {
                return manual;
            }
        }
        if (plugin.getConfig().getBoolean("language.auto-detect-client-locale", true)) {
            Language detected = findMatchingLocale(player.locale());
            if (detected != null) {
                return detected;
            }
        }
        return getLanguageOrDefault(defaultCode);
    }

    /*
     * Saves a manual language preference asynchronously for a player.
     */
    public void setPlayerLanguage(@NotNull Player player, @NotNull Language language) {
        PlayerData data = plugin.getPlayerDataManager().getData(player);
        data.setLanguageCode(language.code());
        plugin.getPlayerDataManager().saveAsync(data);
    }

    /*
     * Clears a player's manual language override back to automatic client locale detection.
     */
    public void resetPlayerLanguage(@NotNull Player player) {
        PlayerData data = plugin.getPlayerDataManager().getData(player);
        data.setLanguageCode(null);
        plugin.getPlayerDataManager().saveAsync(data);
    }

    /*
     * Retrieves a raw translation string for an online player with fallback support.
     */
    public @NotNull String getRaw(@NotNull String key, @NotNull Player player) {
        Language lang = getEffectiveLanguage(player);
        return getRawByCode(key, lang.code(), lang.fallbackCode());
    }

    /*
     * Retrieves a raw translation string using the server default language.
     */
    public @NotNull String getRawDefault(@NotNull String key) {
        Language def = getLanguageOrDefault(defaultCode);
        return getRawByCode(key, def.code(), def.fallbackCode());
    }

    /*
     * Looks up a YAML key in the target language bundle, falling back cleanly if absent.
     */
    private @NotNull String getRawByCode(@NotNull String key, @NotNull String code, @NotNull String fallback) {
        YamlConfiguration primary = bundles.get(code.toLowerCase(Locale.ROOT));
        if (primary != null && primary.isString(key)) {
            String value = primary.getString(key);
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        YamlConfiguration fb = bundles.get(fallback.toLowerCase(Locale.ROOT));
        if (fb != null && fb.isString(key)) {
            String value = fb.getString(key);
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return key;
    }
}
