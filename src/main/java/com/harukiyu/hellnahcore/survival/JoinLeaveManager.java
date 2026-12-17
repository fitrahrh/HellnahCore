package com.harukiyu.hellnahcore.survival;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.database.PlayerData;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/*
 * Manages customizable Join, Leave, and First-Join messages loaded from join-leave.yml,
 * including four ready-to-use group templates (fire, lightning, royal, shadow),
 * vanish awareness, and Bedrock Mojangles glyph safety.
 */
public final class JoinLeaveManager implements Listener {

    /*
     * Immutable join template mapping LuckPerms group names to a formatted MiniMessage template.
     */
    private record JoinTemplate(@NotNull String id, @NotNull List<String> groups, @NotNull String message) {
    }

    private final HellnahCore plugin;
    private final File file;
    private boolean enabled = true;
    private String defaultJoin = "";
    private String defaultLeave = "";
    private String defaultFirstJoin = "";
    private final Map<String, JoinTemplate> templates = new LinkedHashMap<>();

    /*
     * Loads join-leave.yml defaults and custom templates.
     */
    public JoinLeaveManager(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "join-leave.yml");
        reload();
    }

    /*
     * Reloads join, leave, first-join, and group template definitions from join-leave.yml.
     */
    public synchronized void reload() {
        plugin.getConfigManager().ensureResource("join-leave.yml");
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        this.enabled = yaml.getBoolean("enabled", true);
        this.defaultJoin = yaml.getString("default.join",
                "<dark_gray>[<#00E676>+</#00E676>]</dark_gray> <#FFFFF0>{player}</#FFFFF0> <gray>joined Hellnah Survival.</gray>");
        this.defaultLeave = yaml.getString("default.leave",
                "<dark_gray>[<#D90429>-</#D90429>]</dark_gray> <#FFFFF0>{player}</#FFFFF0> <gray>left the server.</gray>");
        this.defaultFirstJoin = yaml.getString("default.first-join",
                "<bold><#ff2a2a>HELLNAH</#ff2a2a></bold> <gray>▷</gray> <#00E676>Welcome new player <#FFFFF0>{player}<#00E676> to Hellnah Survival!</#00E676>");

        templates.clear();
        ConfigurationSection sec = yaml.getConfigurationSection("templates");
        if (sec != null) {
            for (String key : sec.getKeys(false)) {
                ConfigurationSection sub = sec.getConfigurationSection(key);
                if (sub == null) {
                    continue;
                }
                List<String> groups = sub.getStringList("groups").stream()
                        .map(g -> g.trim().toLowerCase(Locale.ROOT)).toList();
                String msg = sub.getString("join", "");
                if (msg != null && !msg.isBlank()) {
                    templates.put(key.toLowerCase(Locale.ROOT), new JoinTemplate(key, groups, msg));
                }
            }
        }
    }

    /*
     * Intercepts vanilla join messages and broadcasts custom or first-join messages safely.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onJoin(@NotNull PlayerJoinEvent event) {
        if (!enabled) {
            return;
        }
        event.joinMessage(null);
        Player player = event.getPlayer();
        if (plugin.getVanishManager().isVanished(player.getUniqueId())) {
            return;
        }
        String raw;
        if (!player.hasPlayedBefore() && !defaultFirstJoin.isBlank()) {
            raw = defaultFirstJoin;
        } else {
            String custom = findTemplateFor(player);
            raw = custom != null ? custom : defaultJoin;
        }
        if (raw.isBlank()) {
            return;
        }
        String rendered = raw.replace("{player}", player.getName());
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            PlayerData viewerData = plugin.getPlayerDataManager().get(viewer.getUniqueId());
            if (viewerData != null && !viewerData.isJoinLeaveEnabled()
                    && !viewer.getUniqueId().equals(player.getUniqueId())) {
                continue;
            }
            plugin.getMessageService().sendRaw(viewer, rendered);
        }
    }

    /*
     * Intercepts vanilla quit messages and broadcasts Hellnah Survival leave messages.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onQuit(@NotNull PlayerQuitEvent event) {
        if (!enabled) {
            return;
        }
        event.quitMessage(null);
        Player player = event.getPlayer();
        if (plugin.getVanishManager().isVanished(player.getUniqueId()) || defaultLeave.isBlank()) {
            return;
        }
        String rendered = defaultLeave.replace("{player}", player.getName());
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            if (!viewer.getUniqueId().equals(player.getUniqueId())) {
                PlayerData viewerData = plugin.getPlayerDataManager().get(viewer.getUniqueId());
                if (viewerData != null && !viewerData.isJoinLeaveEnabled()) {
                    continue;
                }
                plugin.getMessageService().sendRaw(viewer, rendered);
            }
        }
    }

    /*
     * Resolves a custom join message template matching the player's primary LuckPerms group.
     */
    private @Nullable String findTemplateFor(@NotNull Player player) {
        String groupName = plugin.getPermissionService().resolveGroupName(player);
        for (JoinTemplate template : templates.values()) {
            if (template.groups().contains(groupName)) {
                return template.message();
            }
        }
        return null;
    }
}
