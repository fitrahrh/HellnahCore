package com.harukiyu.hellnahcore.survival;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.database.DatabaseManager;
import com.harukiyu.hellnahcore.hook.BedrockColorUtil;
import com.harukiyu.hellnahcore.hook.BedrockFormHook;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.message.MessageStatus;
import com.harukiyu.hellnahcore.permission.RankGroup;
import com.harukiyu.hellnahcore.ui.DialogButtons;
import com.harukiyu.hellnahcore.ui.SpriteResolver;
import com.harukiyu.hellnahcore.util.TextUtil;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.cumulus.util.FormImage;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/*
 * Survival kit system loaded from kits.yml with SQL cooldown persistence in hn_kit_claims,
 * dual-platform Dialog/Bedrock kit picker, and live in-game kit creation/deletion.
 */
public final class KitManager {

    /*
     * Immutable kit specification loaded from kits.yml.
     */
    public record KitDefinition(
            @NotNull String id,
            @NotNull String displayName,
            @NotNull String icon,
            @NotNull RankGroup minGroup,
            long cooldownSeconds,
            @NotNull String description,
            @NotNull List<ItemStack> items
    ) {
    }

    private final HellnahCore plugin;
    private final DatabaseManager db;
    private final File file;
    private final Map<String, KitDefinition> kits = new LinkedHashMap<>();
    private final Map<UUID, Map<String, Long>> claimTimestamps = new ConcurrentHashMap<>();

    /*
     * Initializes kit definitions from kits.yml and loads claim cooldowns asynchronously.
     */
    public KitManager(@NotNull HellnahCore plugin, @NotNull DatabaseManager db) {
        this.plugin = plugin;
        this.db = db;
        this.file = new File(plugin.getDataFolder(), "kits.yml");
        reload();
        loadClaimsAsync();
    }

    /*
     * Reloads all kit definitions from kits.yml.
     */
    public synchronized void reload() {
        plugin.getConfigManager().ensureResource("kits.yml");
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        kits.clear();
        ConfigurationSection sec = yaml.getConfigurationSection("kits");
        if (sec == null) {
            return;
        }
        for (String key : sec.getKeys(false)) {
            ConfigurationSection sub = sec.getConfigurationSection(key);
            if (sub == null) {
                continue;
            }
            String id = key.trim().toLowerCase(Locale.ROOT);
            String displayName = sub.getString("display-name", id);
            String icon = sub.getString("icon", "CHEST");
            RankGroup parsedGroup = RankGroup.fromName(sub.getString("min-group", "default"));
            RankGroup minGroup = parsedGroup != null ? parsedGroup : RankGroup.DEFAULT;
            long cooldown = Math.max(0L, sub.getLong("cooldown-seconds", 86400L));
            String desc = sub.getString("description", "");
            List<ItemStack> parsedItems = new ArrayList<>();
            for (String spec : sub.getStringList("items")) {
                String[] parts = spec.split(":");
                Material mat = Material.matchMaterial(parts[0].trim().toUpperCase(Locale.ROOT));
                if (mat == null || mat.isAir()) {
                    continue;
                }
                int qty = 1;
                if (parts.length >= 2) {
                    try {
                        qty = Math.max(1, Math.min(64, Integer.parseInt(parts[1].trim())));
                    } catch (NumberFormatException ignored) {
                    }
                }
                parsedItems.add(new ItemStack(mat, qty));
            }
            kits.put(id, new KitDefinition(id, displayName, icon, minGroup, cooldown, desc, List.copyOf(parsedItems)));
        }
    }

    /*
     * Loads persisted kit claim timestamps from hn_kit_claims asynchronously.
     */
    private void loadClaimsAsync() {
        db.executeAsync(conn -> {
            try (PreparedStatement ps = conn.prepareStatement("SELECT player_uuid, kit_id, claimed_at FROM " + db.getPrefix() + "kit_claims");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    UUID uuid = UUID.fromString(rs.getString("player_uuid"));
                    String kitId = rs.getString("kit_id").toLowerCase(Locale.ROOT);
                    long claimedAt = rs.getLong("claimed_at");
                    claimTimestamps.computeIfAbsent(uuid, k -> new ConcurrentHashMap<>()).put(kitId, claimedAt);
                }
            }
        });
    }

    /*
     * Saves all kit definitions back to kits.yml.
     */
    private synchronized void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        for (KitDefinition kit : kits.values()) {
            String path = "kits." + kit.id();
            yaml.set(path + ".display-name", kit.displayName());
            yaml.set(path + ".icon", kit.icon());
            yaml.set(path + ".min-group", kit.minGroup().getName());
            yaml.set(path + ".cooldown-seconds", kit.cooldownSeconds());
            yaml.set(path + ".description", kit.description());
            List<String> specs = new ArrayList<>();
            for (ItemStack stack : kit.items()) {
                specs.add(stack.getType().name() + ":" + stack.getAmount());
            }
            yaml.set(path + ".items", specs);
        }
        plugin.getConfigManager().saveYaml(yaml, file);
    }

    /*
     * Returns all configured kits.
     */
    public @NotNull Collection<KitDefinition> getKits() {
        return Collections.unmodifiableCollection(kits.values());
    }

    /*
     * Looks up a kit by lowercase ID.
     */
    public @Nullable KitDefinition getKit(@NotNull String id) {
        return kits.get(id.trim().toLowerCase(Locale.ROOT));
    }

    /*
     * Returns remaining cooldown seconds before the player can claim the kit again.
     */
    public long getRemainingCooldownSeconds(@NotNull UUID uuid, @NotNull KitDefinition kit) {
        Map<String, Long> map = claimTimestamps.get(uuid);
        if (map == null || kit.cooldownSeconds() <= 0L) {
            return 0L;
        }
        Long last = map.get(kit.id());
        if (last == null) {
            return 0L;
        }
        long elapsedSec = (System.currentTimeMillis() - last) / 1000L;
        return Math.max(0L, kit.cooldownSeconds() - elapsedSec);
    }

    /*
     * Claims a kit for a player if rank group and cooldown checks pass, or bypasses checks if admin-given.
     */
    public boolean claimKit(@NotNull Player player, @NotNull String kitId, boolean bypassChecks) {
        KitDefinition kit = getKit(kitId);
        if (kit == null) {
            plugin.getMessageService().sendStatus(player, MessageStatus.ERROR,
                    "Kit " + MessageService.hl(MessageStatus.ERROR, kitId) + " was not found!");
            return false;
        }
        if (!bypassChecks && !plugin.getPermissionService().hasAtLeast(player, kit.minGroup())) {
            plugin.getMessageService().sendKey(player, "general.no_permission");
            return false;
        }
        if (!bypassChecks && !plugin.getPermissionService().isAdmin(player)) {
            long rem = getRemainingCooldownSeconds(player.getUniqueId(), kit);
            if (rem > 0L) {
                plugin.getMessageService().sendKey(player, "general.cooldown_active",
                        net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("time", TextUtil.formatDuration(rem)));
                return false;
            }
        }
        for (ItemStack item : kit.items()) {
            Map<Integer, ItemStack> overflow = player.getInventory().addItem(item.clone());
            for (ItemStack drop : overflow.values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), drop);
            }
        }
        if (!bypassChecks) {
            long now = System.currentTimeMillis();
            claimTimestamps.computeIfAbsent(player.getUniqueId(), k -> new ConcurrentHashMap<>()).put(kit.id(), now);
            db.executeAsync(conn -> {
                String sql = db.isMysql()
                        ? "INSERT INTO " + db.getPrefix() + "kit_claims (player_uuid, kit_id, claimed_at) VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE claimed_at=VALUES(claimed_at)"
                        : "INSERT OR REPLACE INTO " + db.getPrefix() + "kit_claims (player_uuid, kit_id, claimed_at) VALUES (?, ?, ?)";
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, player.getUniqueId().toString());
                    ps.setString(2, kit.id());
                    ps.setLong(3, now);
                    ps.executeUpdate();
                }
            });
        }
        plugin.getMessageService().sendStatus(player, MessageStatus.SUCCESS,
                "You claimed kit " + MessageService.hl(MessageStatus.SUCCESS, kit.displayName()) + "!");
        return true;
    }

    /*
     * Creates a new kit snapshot from an admin player's current hotbar/storage inventory.
     */
    public synchronized boolean createKitFromInventory(@NotNull Player admin,
                                                       @NotNull String rawId,
                                                       long cooldownSeconds,
                                                       @NotNull RankGroup minGroup) {
        String id = rawId.trim().toLowerCase(Locale.ROOT);
        if (!id.matches("^[a-z0-9_]{1,24}$")) {
            return false;
        }
        List<ItemStack> snapshot = new ArrayList<>();
        ItemStack[] contents = admin.getInventory().getStorageContents();
        if (contents != null) {
            for (ItemStack stack : contents) {
                if (stack != null && !stack.getType().isAir()) {
                    snapshot.add(new ItemStack(stack.getType(), stack.getAmount()));
                }
            }
        }
        if (snapshot.isEmpty()) {
            return false;
        }
        String icon = snapshot.get(0).getType().name();
        kits.put(id, new KitDefinition(id, id.substring(0, 1).toUpperCase(Locale.ROOT) + id.substring(1) + " Kit",
                icon, minGroup, Math.max(0L, cooldownSeconds), "Custom survival kit", List.copyOf(snapshot)));
        save();
        return true;
    }

    /*
     * Deletes a configured kit from kits.yml.
     */
    public synchronized boolean deleteKit(@NotNull String rawId) {
        String id = rawId.trim().toLowerCase(Locale.ROOT);
        if (kits.remove(id) == null) {
            return false;
        }
        save();
        return true;
    }

    /*
     * Opens the dual-platform Kit Selection Dialog (Java) or SimpleForm (Bedrock).
     */
    public void openKitMenu(@NotNull Player player) {
        List<KitDefinition> list = new ArrayList<>(kits.values());
        if (list.isEmpty()) {
            plugin.getMessageService().sendStatus(player, MessageStatus.WARNING, "No survival kits are currently configured.");
            return;
        }
        String title = plugin.getLanguageManager().getRaw("dialog.kit_title", player);
        String body = plugin.getLanguageManager().getRaw("dialog.kit_body", player);

        if (BedrockFormHook.isBedrockPlayer(player)) {
            SimpleForm.Builder fb = SimpleForm.builder()
                    .title(BedrockColorUtil.sanitizeTitleText(title))
                    .content(BedrockColorUtil.sanitizeBodyText(body));
            String readyLabel = plugin.getLanguageManager().getRaw("dialog.kit_ready", player);
            String lockedLabel = plugin.getLanguageManager().getRaw("dialog.locked_tag", player);
            for (KitDefinition kit : list) {
                long rem = getRemainingCooldownSeconds(player.getUniqueId(), kit);
                boolean hasAccess = plugin.getPermissionService().hasAtLeast(player, kit.minGroup());
                String status = !hasAccess ? " (" + lockedLabel + ")"
                        : (rem > 0L ? " (" + TextUtil.formatDuration(rem) + ")" : " (" + readyLabel + ")");
                Material mat = Material.matchMaterial(kit.icon());
                fb.button(BedrockColorUtil.sanitizeButtonText(kit.displayName() + status),
                        FormImage.Type.URL, BedrockColorUtil.materialTexture(mat));
            }
            fb.closedOrInvalidResultHandler(() -> BedrockFormHook.forceCloseScreen(player));
            fb.validResultHandler(res -> {
                int idx = res.clickedButtonId();
                if (idx >= 0 && idx < list.size()) {
                    claimKit(player, list.get(idx).id(), false);
                }
            });
            BedrockFormHook.sendForm(player, fb.build());
            return;
        }

        String readyLabel = plugin.getLanguageManager().getRaw("dialog.kit_ready", player);
        String lockedLabel = plugin.getLanguageManager().getRaw("dialog.locked_tag", player);
        List<ActionButton> buttons = new ArrayList<>();
        for (KitDefinition kit : list) {
            long rem = getRemainingCooldownSeconds(player.getUniqueId(), kit);
            boolean hasAccess = plugin.getPermissionService().hasAtLeast(player, kit.minGroup());
            Material mat = Material.matchMaterial(kit.icon());
            String stateText = !hasAccess ? lockedLabel
                    : (rem > 0L ? "Cooldown: " + TextUtil.formatDuration(rem) : readyLabel);
            NamedTextColor color = !hasAccess ? NamedTextColor.RED : (rem > 0L ? NamedTextColor.YELLOW : NamedTextColor.GREEN);
            Component label = SpriteResolver.createButtonLabel(player, mat != null ? mat : Material.CHEST,
                    Component.text(kit.displayName(), color));
            Component tip = TextUtil.parse("<white>" + TextUtil.escape(kit.displayName()) + "</white>\n"
                    + "<gray>" + TextUtil.escape(kit.description()) + "</gray>\n"
                    + "<gray>Status: <white>" + TextUtil.escape(stateText) + "</white></gray>");
            buttons.add(ActionButton.builder(label)
                    .width(180)
                    .tooltip(tip)
                    .action(DialogAction.customClick((view, audience) -> {
                        if (audience instanceof Player p) {
                            BedrockFormHook.forceCloseScreen(p);
                            claimKit(p, kit.id(), false);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }

        DialogBase base = DialogBase.builder(Component.text(title, NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(TextUtil.parse(body))))
                .build();
        ActionButton close = DialogButtons.closeButton(plugin, player, 180);
        Dialog dialog = Dialog.create(b -> b.empty().base(base).type(DialogType.multiAction(buttons, close, 2)));
        player.showDialog(dialog);
    }
}
