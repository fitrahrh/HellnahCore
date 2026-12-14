package com.harukiyu.hellnahcore.survival;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.database.PlayerData;
import com.harukiyu.hellnahcore.hook.BedrockColorUtil;
import com.harukiyu.hellnahcore.hook.BedrockFormHook;
import com.harukiyu.hellnahcore.ui.DialogButtons;
import com.harukiyu.hellnahcore.util.TextUtil;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.geysermc.cumulus.form.SimpleForm;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/*
 * Native Changelog / Update dialog manager backed by changelog.yml with live
 * in-game and console editing (/hellnah changelog) and per-version dismissal tracking.
 */
public final class ChangelogManager implements Listener {

    private final HellnahCore plugin;
    private final File file;

    private boolean enabled = true;
    private String currentUpdateId = "v1.0.0";
    private boolean dailyReminder = true;
    private String title = "Hellnah Survival Updates";
    private final List<String> entries = new ArrayList<>();

    /*
     * Initializes changelog data from changelog.yml.
     */
    public ChangelogManager(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "changelog.yml");
        reload();
    }

    /*
     * Reloads changelog configuration and entries from changelog.yml.
     */
    public synchronized void reload() {
        plugin.getConfigManager().ensureResource("changelog.yml");
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        this.enabled = yaml.getBoolean("enabled", true);
        this.currentUpdateId = yaml.getString("current-update-id", "v1.0.0");
        this.dailyReminder = yaml.getBoolean("daily-reminder", true);
        this.title = yaml.getString("title", "Hellnah Survival Updates");
        this.entries.clear();
        this.entries.addAll(yaml.getStringList("entries"));
    }

    /*
     * Persists live changelog edits back to changelog.yml.
     */
    public synchronized void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("enabled", enabled);
        yaml.set("current-update-id", currentUpdateId);
        yaml.set("daily-reminder", dailyReminder);
        yaml.set("title", title);
        yaml.set("entries", new ArrayList<>(entries));
        plugin.getConfigManager().saveYaml(yaml, file);
    }

    /*
     * Automatically prompts newly joined players who have not dismissed the current update ID.
     */
    @EventHandler
    public void onJoin(@NotNull PlayerJoinEvent event) {
        if (!enabled || !dailyReminder || entries.isEmpty()) {
            return;
        }
        Player player = event.getPlayer();
        player.getScheduler().runDelayed(plugin, task -> {
            if (!player.isOnline()) {
                return;
            }
            PlayerData data = plugin.getPlayerDataManager().get(player.getUniqueId());
            if (data != null && currentUpdateId.equalsIgnoreCase(data.getDismissedUpdateId())) {
                return;
            }
            if (data != null && data.getLanguageCode() == null && plugin.getConfig().getBoolean("language.prompt-on-first-join", true)) {
                return;
            }
            openChangelog(player);
        }, null, 60L);
    }

    /*
     * Opens the clean prefix-free Native Dialog (Java) or SimpleForm (Bedrock) changelog screen.
     */
    public void openChangelog(@NotNull Player player) {
        String dismissLabel = plugin.getLanguageManager().getRaw("dialog.changelog_dismiss", player);
        String headerTitle = title + " (" + currentUpdateId + ")";

        if (BedrockFormHook.isBedrockPlayer(player)) {
            StringBuilder body = new StringBuilder();
            if (entries.isEmpty()) {
                body.append("§7No update notes yet.");
            } else {
                for (int i = 0; i < entries.size(); i++) {
                    if (i > 0) {
                        body.append("\n");
                    }
                    body.append("§e").append(i + 1).append(". §f").append(BedrockColorUtil.sanitizeBodyText(entries.get(i)));
                }
            }
            SimpleForm form = SimpleForm.builder()
                    .title(BedrockColorUtil.sanitizeTitleText(headerTitle))
                    .content(body.toString())
                    .button(BedrockColorUtil.sanitizeButtonText(dismissLabel))
                    .button(BedrockColorUtil.sanitizeButtonText(plugin.getLanguageManager().getRaw("dialog.close", player)))
                    .closedOrInvalidResultHandler(() -> BedrockFormHook.forceCloseScreen(player))
                    .validResultHandler(res -> {
                        if (res.clickedButtonId() == 0) {
                            dismissFor(player);
                        }
                        BedrockFormHook.forceCloseScreen(player);
                    })
                    .build();
            BedrockFormHook.sendForm(player, form);
            return;
        }

        StringBuilder bodyMini = new StringBuilder();
        if (entries.isEmpty()) {
            bodyMini.append("<gray>No update notes have been added yet.</gray>");
        } else {
            for (int i = 0; i < entries.size(); i++) {
                if (i > 0) {
                    bodyMini.append("\n");
                }
                bodyMini.append("<yellow>").append(i + 1).append(".</yellow> <white>")
                        .append(TextUtil.escape(entries.get(i))).append("</white>");
            }
        }

        ActionButton dismissBtn = ActionButton.builder(Component.text(dismissLabel, NamedTextColor.GRAY))
                .width(160)
                .tooltip(Component.text("Hide automatic popup until the next update version", NamedTextColor.GRAY))
                .action(DialogAction.customClick((view, audience) -> {
                    if (audience instanceof Player p) {
                        dismissFor(p);
                        BedrockFormHook.forceCloseScreen(p);
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build();

        ActionButton closeBtn = DialogButtons.closeButton(plugin, player, 160);
        DialogBase base = DialogBase.builder(Component.text(headerTitle, NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(TextUtil.parse(bodyMini.toString()))))
                .build();

        Dialog dialog = Dialog.create(b -> b.empty().base(base).type(DialogType.multiAction(List.of(dismissBtn), closeBtn, 1)));
        player.showDialog(dialog);
    }

    /*
     * Records dismissal of the current update version ID for the player.
     */
    private void dismissFor(@NotNull Player player) {
        PlayerData data = plugin.getPlayerDataManager().getOrCreate(player);
        data.setDismissedUpdateId(currentUpdateId);
        plugin.getPlayerDataManager().saveAsync(data);
    }

    /*
     * Updates the current version identifier and saves changelog.yml.
     */
    public synchronized void setVersion(@NotNull String version) {
        this.currentUpdateId = version.trim();
        save();
    }

    /*
     * Updates the dialog title and saves changelog.yml.
     */
    public synchronized void setTitle(@NotNull String newTitle) {
        this.title = newTitle.trim();
        save();
    }

    /*
     * Appends a new bullet entry to changelog.yml.
     */
    public synchronized int addEntry(@NotNull String text) {
        entries.add(text.trim());
        save();
        return entries.size();
    }

    /*
     * Edits an existing 1-based bullet entry and saves changelog.yml.
     */
    public synchronized boolean editEntry(int oneBasedIndex, @NotNull String text) {
        int idx = oneBasedIndex - 1;
        if (idx < 0 || idx >= entries.size()) {
            return false;
        }
        entries.set(idx, text.trim());
        save();
        return true;
    }

    /*
     * Removes an existing 1-based bullet entry and saves changelog.yml.
     */
    public synchronized boolean removeEntry(int oneBasedIndex) {
        int idx = oneBasedIndex - 1;
        if (idx < 0 || idx >= entries.size()) {
            return false;
        }
        entries.remove(idx);
        save();
        return true;
    }

    /*
     * Toggles whether the join changelog reminder is enabled.
     */
    public synchronized boolean toggleReminder() {
        this.dailyReminder = !this.dailyReminder;
        save();
        return this.dailyReminder;
    }

    /*
     * Returns an unmodifiable snapshot of current changelog entries.
     */
    public synchronized @NotNull List<String> getEntries() {
        return Collections.unmodifiableList(new ArrayList<>(entries));
    }

    /*
     * Returns the active changelog version ID.
     */
    public @NotNull String getCurrentUpdateId() {
        return currentUpdateId;
    }
}
