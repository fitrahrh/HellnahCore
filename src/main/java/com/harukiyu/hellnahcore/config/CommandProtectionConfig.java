package com.harukiyu.hellnahcore.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/*
 * Typed configuration loader for dedicated command-protection.yml.
 */
public final class CommandProtectionConfig {

    private final boolean enabled;
    private final boolean bypassOp;
    private final boolean blockNamespaced;
    private final boolean hideTabComplete;
    private final boolean blockExecution;
    private final boolean unknownFeedback;
    private final Set<String> whitelist;

    /*
     * Loads command-protection.yml settings and whitelisted command set.
     */
    public CommandProtectionConfig(@NotNull File file) {
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        this.enabled = yaml.getBoolean("enabled", true);
        this.bypassOp = yaml.getBoolean("bypass-op", true);
        this.blockNamespaced = yaml.getBoolean("block-namespaced-commands", true);
        this.hideTabComplete = yaml.getBoolean("hide-tab-complete", true);
        this.blockExecution = yaml.getBoolean("block-execution", true);
        this.unknownFeedback = yaml.getBoolean("unknown-command-feedback", true);
        this.whitelist = new HashSet<>();
        for (String cmd : yaml.getStringList("whitelist-commands")) {
            if (cmd != null && !cmd.isBlank()) {
                this.whitelist.add(cmd.trim().toLowerCase(Locale.ROOT));
            }
        }
    }

    /*
     * Returns whether command protection is active.
     */
    public boolean isEnabled() {
        return enabled;
    }

    /*
     * Returns whether server operators bypass command protection.
     */
    public boolean isBypassOp() {
        return bypassOp;
    }

    /*
     * Returns whether namespaced commands (e.g. /bukkit:pl) are blocked for non-staff.
     */
    public boolean isBlockNamespaced() {
        return blockNamespaced;
    }

    /*
     * Returns whether non-whitelisted commands are hidden from tab completion.
     */
    public boolean isHideTabComplete() {
        return hideTabComplete;
    }

    /*
     * Returns whether execution of non-whitelisted commands is cancelled.
     */
    public boolean isBlockExecution() {
        return blockExecution;
    }

    /*
     * Returns whether blocked commands send an unknown-command message.
     */
    public boolean isUnknownFeedback() {
        return unknownFeedback;
    }

    /*
     * Returns the set of whitelisted lowercase command names.
     */
    public @NotNull Set<String> getWhitelist() {
        return whitelist;
    }
}
