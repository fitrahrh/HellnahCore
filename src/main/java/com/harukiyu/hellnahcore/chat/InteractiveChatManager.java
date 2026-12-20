package com.harukiyu.hellnahcore.chat;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.database.PlayerData;
import com.harukiyu.hellnahcore.economy.CurrencyDefinition;
import com.harukiyu.hellnahcore.enchant.CustomEnchantData;
import com.harukiyu.hellnahcore.enchant.CustomEnchantManager;
import com.harukiyu.hellnahcore.enchant.CustomEnchantType;
import com.harukiyu.hellnahcore.guild.Guild;
import com.harukiyu.hellnahcore.hook.BedrockColorUtil;
import com.harukiyu.hellnahcore.message.MessageStatus;
import com.harukiyu.hellnahcore.permission.RankGroup;
import com.harukiyu.hellnahcore.util.TextUtil;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/*
 * Native InteractiveChat engine for HellnahCore supporting @player / @here (non-AFK) / @everyone mentions,
 * clickable [item], [inv], [ender], [ping], [pos], [money], [guild], and [/command] chat tags,
 * 5-minute read-only preview snapshots, and anti-spam cooldowns bypassed by Helper/Admin+.
 */
public final class InteractiveChatManager implements Listener {

    private static final long SNAPSHOT_TTL_MILLIS = 5L * 60L * 1000L;
    private static final long COOLDOWN_MILLIS = 5_000L;
    private static final int MAX_PLACEHOLDERS_REGULAR = 3;

    private static final Pattern TOKEN_PATTERN = Pattern.compile(
            "(?i)(\\[(?:item|i|inv|ender|ec|ping|pos|loc|money|bal|guild)\\]|\\[/[^\\]\\n]{1,48}\\]|@[A-Za-z0-9_]{2,20})"
    );

    /*
     * Marker InventoryHolder identifying read-only chat preview inventories.
     */
    private static final class PreviewHolder implements InventoryHolder {
        private Inventory inventory;

        @Override
        public @NotNull Inventory getInventory() {
            return inventory;
        }

        private void bind(@NotNull Inventory inv) {
            this.inventory = inv;
        }
    }

    /*
     * Cached read-only snapshot of an item, inventory, or ender chest shared in chat.
     */
    private record ChatSnapshot(
            @NotNull String title,
            int size,
            @NotNull Map<Integer, ItemStack> slots,
            boolean frameEmpty,
            long expiresAt
    ) {
        private boolean isExpired() {
            return System.currentTimeMillis() > expiresAt;
        }
    }

    /*
     * Single parsed segment inside a processed public chat message.
     */
    private sealed interface Segment permits TextSegment, StaticTagSegment, MentionSegment {
    }

    private record TextSegment(@NotNull String rawText) implements Segment {
    }

    private record StaticTagSegment(@NotNull Component javaComponent, @NotNull Component bedrockComponent) implements Segment {
    }

    private record MentionSegment(
            @NotNull String displayToken,
            @NotNull String senderName,
            @NotNull Set<UUID> targetUuids
    ) implements Segment {
    }

    /*
     * Parsed public chat body supporting per-viewer mention highlighting and sound/actionbar alerts.
     */
    public static final class ProcessedMessage {
        private final String senderName;
        private final boolean allowColor;
        private final String msgColorOpen;
        private final String msgColorClose;
        private final List<Segment> segments;
        private final Set<UUID> allMentionedUuids;

        private ProcessedMessage(@NotNull String senderName,
                                 boolean allowColor,
                                 @NotNull String msgColorOpen,
                                 @NotNull String msgColorClose,
                                 @NotNull List<Segment> segments,
                                 @NotNull Set<UUID> allMentionedUuids) {
            this.senderName = senderName;
            this.allowColor = allowColor;
            this.msgColorOpen = msgColorOpen;
            this.msgColorClose = msgColorClose;
            this.segments = segments;
            this.allMentionedUuids = allMentionedUuids;
        }

        /*
         * Builds the rendered chat message body for a specific viewer (Java or Bedrock).
         */
        public @NotNull Component renderForViewer(@NotNull Player viewer, boolean bedrock) {
            UUID viewerId = viewer.getUniqueId();
            TextComponent.Builder out = Component.text();
            for (Segment seg : segments) {
                switch (seg) {
                    case TextSegment ts -> {
                        String formatted = allowColor ? TextUtil.convertLegacyToMiniMessage(ts.rawText()) : TextUtil.escape(ts.rawText());
                        Component parsed = TextUtil.parse(msgColorOpen + formatted + msgColorClose);
                        out.append(bedrock ? BedrockColorUtil.sanitizeChatComponentForBedrock(parsed) : TextUtil.toSmallCapsComponent(parsed));
                    }
                    case StaticTagSegment st -> out.append(bedrock ? st.bedrockComponent() : st.javaComponent());
                    case MentionSegment ms -> {
                        boolean isTarget = ms.targetUuids().contains(viewerId);
                        String color = isTarget ? "<#FFD166><bold>" : "<#48CAE4>";
                        String close = isTarget ? "</bold></#FFD166>" : "</#48CAE4>";
                        Component comp = TextUtil.parse(color + TextUtil.escape(ms.displayToken()) + close);
                        if (!bedrock && isTarget) {
                            comp = comp.hoverEvent(HoverEvent.showText(
                                    TextUtil.parse("<#FFD166>" + TextUtil.escape(ms.senderName()) + " mentioned you!</#FFD166>")));
                        }
                        out.append(bedrock ? BedrockColorUtil.sanitizeChatComponentForBedrock(comp) : comp);
                    }
                }
            }
            return out.build();
        }

        /*
         * Builds a clean console representation of the chat message body.
         */
        public @NotNull Component renderConsole() {
            TextComponent.Builder out = Component.text();
            for (Segment seg : segments) {
                switch (seg) {
                    case TextSegment ts -> out.append(Component.text(ts.rawText()));
                    case StaticTagSegment st -> out.append(st.bedrockComponent());
                    case MentionSegment ms -> out.append(Component.text(ms.displayToken(), NamedTextColor.AQUA));
                }
            }
            return out.build();
        }

        /*
         * Returns whether the given viewer UUID was targeted by any mention in this message.
         */
        public boolean isMentioned(@NotNull UUID viewerUuid) {
            return allMentionedUuids.contains(viewerUuid);
        }

        /*
         * Returns the username of the player who sent this message.
         */
        public @NotNull String getSenderName() {
            return senderName;
        }
    }

    private final HellnahCore plugin;
    private final Map<String, ChatSnapshot> snapshots = new ConcurrentHashMap<>();
    private final Map<UUID, Long> mentionCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, Long> placeholderCooldowns = new ConcurrentHashMap<>();

    /*
     * Constructs the InteractiveChatManager bound to HellnahCore.
     */
    public InteractiveChatManager(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    /*
     * Parses a public chat message for mentions and interactive placeholders with staff cooldown bypass.
     */
    public @NotNull ProcessedMessage processMessage(@NotNull Player sender,
                                                    @NotNull RankGroup actualRank,
                                                    @NotNull String plain,
                                                    boolean allowColor,
                                                    @NotNull String msgColorOpen,
                                                    @NotNull String msgColorClose) {
        purgeExpiredSnapshots();

        boolean bypassLimits = actualRank.getTier() >= RankGroup.HELPER.getTier();
        boolean canMassMention = plugin.getPermissionService().isAdminOrAbove(sender);
        long now = System.currentTimeMillis();

        boolean mentionReady = bypassLimits || (now - mentionCooldowns.getOrDefault(sender.getUniqueId(), 0L) >= COOLDOWN_MILLIS);
        boolean placeholderReady = bypassLimits || (now - placeholderCooldowns.getOrDefault(sender.getUniqueId(), 0L) >= COOLDOWN_MILLIS);

        List<Segment> segments = new ArrayList<>();
        Set<UUID> allMentioned = new LinkedHashSet<>();
        int usedPlaceholders = 0;
        boolean triggeredMention = false;
        boolean triggeredPlaceholder = false;

        Matcher matcher = TOKEN_PATTERN.matcher(plain);
        int cursor = 0;
        while (matcher.find()) {
            if (matcher.start() > cursor) {
                segments.add(new TextSegment(plain.substring(cursor, matcher.start())));
            }
            String token = matcher.group(1);
            Segment resolved = null;

            if (token.startsWith("@")) {
                if (mentionReady) {
                    resolved = resolveMentionToken(sender, token, canMassMention, allMentioned);
                    if (resolved != null) {
                        triggeredMention = true;
                    }
                }
            } else if (placeholderReady && (bypassLimits || usedPlaceholders < MAX_PLACEHOLDERS_REGULAR)) {
                resolved = resolvePlaceholderToken(sender, token);
                if (resolved != null) {
                    usedPlaceholders++;
                    triggeredPlaceholder = true;
                }
            }

            if (resolved != null) {
                segments.add(resolved);
            } else {
                segments.add(new TextSegment(token));
            }
            cursor = matcher.end();
        }
        if (cursor < plain.length()) {
            segments.add(new TextSegment(plain.substring(cursor)));
        }

        if (triggeredMention && !bypassLimits) {
            mentionCooldowns.put(sender.getUniqueId(), now);
        }
        if (triggeredPlaceholder && !bypassLimits) {
            placeholderCooldowns.put(sender.getUniqueId(), now);
        }

        return new ProcessedMessage(sender.getName(), allowColor, msgColorOpen, msgColorClose, segments, allMentioned);
    }

    /*
     * Plays a mention alert sound and ActionBar notification for a mentioned online player if enabled.
     */
    public void notifyMentioned(@NotNull Player viewer, @NotNull String senderName) {
        PlayerData data = plugin.getPlayerDataManager().get(viewer.getUniqueId());
        if (data != null && !data.isMentionsEnabled()) {
            return;
        }
        boolean id = isIndonesian(viewer);
        String msg = id
                ? "<#FFD166>" + TextUtil.escape(senderName) + "</#FFD166> <gray>menyebutmu di chat!</gray>"
                : "<#FFD166>" + TextUtil.escape(senderName) + "</#FFD166> <gray>mentioned you in chat!</gray>";
        viewer.getScheduler().run(plugin, task -> {
            if (!viewer.isOnline()) {
                return;
            }
            if (data == null || data.isServerSoundsEnabled()) {
                viewer.playSound(viewer.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.85f, 1.35f);
            }
            viewer.sendActionBar(TextUtil.parse(msg));
        }, null);
    }

    /*
     * Creates the internal /hnchatview command executed when players click [item], [inv], or [ender] in chat.
     */
    public @NotNull BasicCommand createViewCommand() {
        return (CommandSourceStack source, String[] args) -> {
            if (!(source.getSender() instanceof Player viewer)) {
                return;
            }
            if (args.length < 1) {
                return;
            }
            openSnapshot(viewer, args[0]);
        };
    }

    /*
     * Opens a cached read-only chat preview inventory for the viewing player.
     */
    public void openSnapshot(@NotNull Player viewer, @NotNull String id) {
        ChatSnapshot snap = snapshots.get(id);
        if (snap == null || snap.isExpired()) {
            snapshots.remove(id);
            boolean indonesian = isIndonesian(viewer);
            plugin.getMessageService().sendStatus(viewer, MessageStatus.WARNING,
                    indonesian ? "Preview chat tersebut sudah kedaluwarsa (lebih dari 5 menit)."
                            : "That chat preview has expired (older than 5 minutes).");
            return;
        }

        PreviewHolder holder = new PreviewHolder();
        Inventory inv = Bukkit.createInventory(holder, snap.size(), Component.text(snap.title(), NamedTextColor.DARK_GRAY));
        holder.bind(inv);

        if (snap.frameEmpty()) {
            ItemStack filler = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
            ItemMeta fm = filler.getItemMeta();
            if (fm != null) {
                fm.displayName(Component.empty());
                filler.setItemMeta(fm);
            }
            for (int i = 0; i < snap.size(); i++) {
                inv.setItem(i, filler);
            }
        }
        for (Map.Entry<Integer, ItemStack> e : snap.slots().entrySet()) {
            if (e.getKey() >= 0 && e.getKey() < snap.size() && e.getValue() != null) {
                inv.setItem(e.getKey(), e.getValue().clone());
            }
        }
        viewer.openInventory(inv);
    }

    /*
     * Prevents taking or moving items inside read-only chat preview inventories.
     */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPreviewClick(@NotNull InventoryClickEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof PreviewHolder) {
            event.setCancelled(true);
        }
    }

    /*
     * Prevents dragging items inside read-only chat preview inventories.
     */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPreviewDrag(@NotNull InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof PreviewHolder) {
            event.setCancelled(true);
        }
    }

    /*
     * Resolves @here (non-AFK, Admin+), @everyone (all online, Admin+), or @<onlinePlayer>.
     */
    private @Nullable Segment resolveMentionToken(@NotNull Player sender,
                                                  @NotNull String token,
                                                  boolean canMassMention,
                                                  @NotNull Set<UUID> allMentioned) {
        String targetRaw = token.substring(1);
        String lower = targetRaw.toLowerCase(Locale.ROOT);

        if (lower.equals("here")) {
            if (!canMassMention) {
                return null;
            }
            Set<UUID> targets = new LinkedHashSet<>();
            for (Player online : Bukkit.getOnlinePlayers()) {
                if (online.getUniqueId().equals(sender.getUniqueId())) {
                    continue;
                }
                if (plugin.getAfkManager().isAfk(online.getUniqueId())) {
                    continue;
                }
                PlayerData pd = plugin.getPlayerDataManager().get(online.getUniqueId());
                if (pd != null && !pd.isMentionsEnabled()) {
                    continue;
                }
                targets.add(online.getUniqueId());
                allMentioned.add(online.getUniqueId());
            }
            return new MentionSegment("@here", sender.getName(), targets);
        }

        if (lower.equals("everyone")) {
            if (!canMassMention) {
                return null;
            }
            Set<UUID> targets = new LinkedHashSet<>();
            for (Player online : Bukkit.getOnlinePlayers()) {
                if (online.getUniqueId().equals(sender.getUniqueId())) {
                    continue;
                }
                PlayerData pd = plugin.getPlayerDataManager().get(online.getUniqueId());
                if (pd != null && !pd.isMentionsEnabled()) {
                    continue;
                }
                targets.add(online.getUniqueId());
                allMentioned.add(online.getUniqueId());
            }
            return new MentionSegment("@everyone", sender.getName(), targets);
        }

        Player matched = Bukkit.getPlayerExact(targetRaw);
        if (matched == null) {
            for (Player online : Bukkit.getOnlinePlayers()) {
                if (online.getName().equalsIgnoreCase(targetRaw)) {
                    matched = online;
                    break;
                }
            }
        }
        if (matched == null || !matched.isOnline()) {
            return null;
        }
        Set<UUID> targets = new LinkedHashSet<>();
        PlayerData pd = plugin.getPlayerDataManager().get(matched.getUniqueId());
        if (pd == null || pd.isMentionsEnabled()) {
            targets.add(matched.getUniqueId());
            allMentioned.add(matched.getUniqueId());
        }
        return new MentionSegment("@" + matched.getName(), sender.getName(), targets);
    }

    /*
     * Resolves [item], [inv], [ender], [ping], [pos], [money], [guild], or [/command] tokens.
     */
    private @Nullable Segment resolvePlaceholderToken(@NotNull Player sender, @NotNull String token) {
        String lower = token.toLowerCase(Locale.ROOT);
        if (lower.equals("[item]") || lower.equals("[i]")) {
            return buildItemTag(sender);
        }
        if (lower.equals("[inv]")) {
            return buildInventoryTag(sender);
        }
        if (lower.equals("[ender]") || lower.equals("[ec]")) {
            return buildEnderChestTag(sender);
        }
        if (lower.equals("[ping]")) {
            return buildPingTag(sender);
        }
        if (lower.equals("[pos]") || lower.equals("[loc]")) {
            return buildPositionTag(sender);
        }
        if (lower.equals("[money]") || lower.equals("[bal]")) {
            return buildMoneyTag(sender);
        }
        if (lower.equals("[guild]")) {
            return buildGuildTag(sender);
        }
        if (token.startsWith("[/") && token.endsWith("]")) {
            String cmd = token.substring(1, token.length() - 1).trim();
            if (cmd.length() > 1) {
                return buildCommandTag(cmd);
            }
        }
        return null;
    }

    /*
     * Snapshots the player's held Main Hand item and builds a hoverable, clickable [item] chat tag.
     */
    private @NotNull Segment buildItemTag(@NotNull Player sender) {
        ItemStack hand = sender.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) {
            Component empty = TextUtil.parse("<gray>[Empty Hand]</gray>");
            return new StaticTagSegment(empty, BedrockColorUtil.sanitizeChatComponentForBedrock(empty));
        }

        ItemStack cloned = hand.clone();
        String id = storeSnapshot(sender.getName() + "'s Item", 27, Map.of(13, cloned), true);

        String displayName = resolveItemDisplayName(cloned);
        String amountSuffix = cloned.getAmount() > 1 ? " <aqua>x" + cloned.getAmount() + "</aqua>" : "";
        String tagMini = "<dark_gray>[</dark_gray><white>" + TextUtil.escape(displayName) + "</white>"
                + amountSuffix + "<dark_gray>]</dark_gray>";

        StringBuilder hover = new StringBuilder();
        hover.append("<#48CAE4><bold>").append(TextUtil.escape(displayName)).append("</bold></#48CAE4>");
        if (cloned.getAmount() > 1) {
            hover.append(" <gray>x").append(cloned.getAmount()).append("</gray>");
        }
        int upgLvl = CustomEnchantData.getUpgradeLevel(cloned);
        if (upgLvl > 0) {
            hover.append("\n").append(CustomEnchantData.buildStarLine(upgLvl));
        }
        Map<CustomEnchantType, Integer> ceMap = CustomEnchantData.getEnchants(cloned);
        if (!ceMap.isEmpty()) {
            hover.append("\n");
            for (Map.Entry<CustomEnchantType, Integer> e : ceMap.entrySet()) {
                hover.append("\n").append(e.getKey().getGroup().getColorTag())
                        .append("◆ ").append(e.getKey().getDisplayName()).append(" ")
                        .append(CustomEnchantData.toRoman(e.getValue()))
                        .append(e.getKey().getGroup().getColorCloseTag());
            }
        }
        hover.append("\n\n<yellow>Click to preview item</yellow>");

        Component javaComp = TextUtil.parse(tagMini)
                .hoverEvent(HoverEvent.showText(TextUtil.parse(hover.toString())))
                .clickEvent(ClickEvent.runCommand("/hnchatview " + id));
        Component bedrockComp = BedrockColorUtil.sanitizeChatComponentForBedrock(TextUtil.parse(tagMini));
        return new StaticTagSegment(javaComp, bedrockComp);
    }

    /*
     * Snapshots the player's full survival inventory (armor, offhand, and storage) for 5 minutes.
     */
    private @NotNull Segment buildInventoryTag(@NotNull Player sender) {
        Map<Integer, ItemStack> map = new ConcurrentHashMap<>();
        ItemStack[] armor = sender.getInventory().getArmorContents();
        if (armor != null) {
            if (armor.length > 3 && armor[3] != null && !armor[3].getType().isAir()) {
                map.put(0, armor[3].clone());
            }
            if (armor.length > 2 && armor[2] != null && !armor[2].getType().isAir()) {
                map.put(1, armor[2].clone());
            }
            if (armor.length > 1 && armor[1] != null && !armor[1].getType().isAir()) {
                map.put(2, armor[1].clone());
            }
            if (armor.length > 0 && armor[0] != null && !armor[0].getType().isAir()) {
                map.put(3, armor[0].clone());
            }
        }
        ItemStack offhand = sender.getInventory().getItemInOffHand();
        if (!offhand.getType().isAir()) {
            map.put(6, offhand.clone());
        }
        ItemStack mainHand = sender.getInventory().getItemInMainHand();
        if (!mainHand.getType().isAir()) {
            map.put(7, mainHand.clone());
        }

        ItemStack[] storage = sender.getInventory().getStorageContents();
        if (storage != null) {
            for (int i = 0; i < Math.min(36, storage.length); i++) {
                ItemStack item = storage[i];
                if (item != null && !item.getType().isAir()) {
                    int targetSlot = i < 9 ? (45 + i) : (9 + i);
                    map.put(targetSlot, item.clone());
                }
            }
        }

        String id = storeSnapshot(sender.getName() + "'s Inventory", 54, map, false);
        String tagMini = "<dark_gray>[</dark_gray><#48CAE4>Inventory: " + TextUtil.escape(sender.getName()) + "</#48CAE4><dark_gray>]</dark_gray>";
        Component javaComp = TextUtil.parse(tagMini)
                .hoverEvent(HoverEvent.showText(TextUtil.parse("<gray>Click to inspect <white>" + TextUtil.escape(sender.getName()) + "</white>'s inventory</gray>")))
                .clickEvent(ClickEvent.runCommand("/hnchatview " + id));
        Component bedrockComp = BedrockColorUtil.sanitizeChatComponentForBedrock(TextUtil.parse(tagMini));
        return new StaticTagSegment(javaComp, bedrockComp);
    }

    /*
     * Snapshots the player's 27-slot Ender Chest for 5 minutes.
     */
    private @NotNull Segment buildEnderChestTag(@NotNull Player sender) {
        Map<Integer, ItemStack> map = new ConcurrentHashMap<>();
        ItemStack[] contents = sender.getEnderChest().getContents();
        if (contents != null) {
            for (int i = 0; i < Math.min(27, contents.length); i++) {
                ItemStack item = contents[i];
                if (item != null && !item.getType().isAir()) {
                    map.put(i, item.clone());
                }
            }
        }

        String id = storeSnapshot(sender.getName() + "'s Ender Chest", 27, map, false);
        String tagMini = "<dark_gray>[</dark_gray><#C77DFF>Ender Chest: " + TextUtil.escape(sender.getName()) + "</#C77DFF><dark_gray>]</dark_gray>";
        Component javaComp = TextUtil.parse(tagMini)
                .hoverEvent(HoverEvent.showText(TextUtil.parse("<gray>Click to inspect <white>" + TextUtil.escape(sender.getName()) + "</white>'s Ender Chest</gray>")))
                .clickEvent(ClickEvent.runCommand("/hnchatview " + id));
        Component bedrockComp = BedrockColorUtil.sanitizeChatComponentForBedrock(TextUtil.parse(tagMini));
        return new StaticTagSegment(javaComp, bedrockComp);
    }

    /*
     * Builds a color-coded [ping] chat tag.
     */
    private @NotNull Segment buildPingTag(@NotNull Player sender) {
        int ping = Math.max(0, sender.getPing());
        String color = ping <= 80 ? "<#00E676>" : (ping <= 160 ? "<#FFD166>" : "<#FF5555>");
        String close = "</" + color.substring(1);
        String tagMini = color + ping + "ms" + close;
        Component javaComp = TextUtil.parse(tagMini)
                .hoverEvent(HoverEvent.showText(TextUtil.parse("<gray>" + TextUtil.escape(sender.getName()) + "'s Ping: " + tagMini + "</gray>")));
        Component bedrockComp = BedrockColorUtil.sanitizeChatComponentForBedrock(TextUtil.parse(tagMini));
        return new StaticTagSegment(javaComp, bedrockComp);
    }

    /*
     * Builds a clickable [pos] coordinate sharing chat tag.
     */
    private @NotNull Segment buildPositionTag(@NotNull Player sender) {
        Location loc = sender.getLocation();
        World world = loc.getWorld();
        String worldLabel = world == null ? "World" : switch (world.getEnvironment()) {
            case NORMAL -> "Overworld";
            case NETHER -> "Nether";
            case THE_END -> "The End";
            default -> world.getName();
        };
        String coords = loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ();
        String tagMini = "<dark_gray>[</dark_gray><#00E676>" + worldLabel + ": " + coords + "</#00E676><dark_gray>]</dark_gray>";
        Component javaComp = TextUtil.parse(tagMini)
                .hoverEvent(HoverEvent.showText(TextUtil.parse("<gray>World: <white>" + worldLabel
                        + "</white>\nCoords: <white>" + coords + "</white>\n<yellow>Click to copy coordinates</yellow></gray>")))
                .clickEvent(ClickEvent.suggestCommand(loc.getBlockX() + " " + loc.getBlockY() + " " + loc.getBlockZ()));
        Component bedrockComp = BedrockColorUtil.sanitizeChatComponentForBedrock(TextUtil.parse(tagMini));
        return new StaticTagSegment(javaComp, bedrockComp);
    }

    /*
     * Builds a [money] balance sharing chat tag.
     */
    private @NotNull Segment buildMoneyTag(@NotNull Player sender) {
        CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
        double bal = plugin.getEconomyManager().getBalance(sender.getUniqueId(), primary.id());
        String formatted = primary.format(bal);
        String tagMini = "<dark_gray>[</dark_gray><#00E676>" + TextUtil.escape(formatted) + "</#00E676><dark_gray>]</dark_gray>";
        Component javaComp = TextUtil.parse(tagMini)
                .hoverEvent(HoverEvent.showText(TextUtil.parse("<gray>" + TextUtil.escape(sender.getName())
                        + "'s Balance: <#00E676>" + TextUtil.escape(formatted) + "</#00E676></gray>")));
        Component bedrockComp = BedrockColorUtil.sanitizeChatComponentForBedrock(TextUtil.parse(tagMini));
        return new StaticTagSegment(javaComp, bedrockComp);
    }

    /*
     * Builds a [guild] summary chat tag with hoverable Guild Level, Leader, and Member count.
     */
    private @NotNull Segment buildGuildTag(@NotNull Player sender) {
        Guild guild = plugin.getGuildManager().getPlayerGuild(sender.getUniqueId());
        if (guild == null) {
            Component none = TextUtil.parse("<gray>[No Guild]</gray>");
            return new StaticTagSegment(none, BedrockColorUtil.sanitizeChatComponentForBedrock(none));
        }
        String tagMini = "<dark_gray>[</dark_gray><#FFD166>⚐ " + TextUtil.escape(guild.getTag()) + "</#FFD166><dark_gray>]</dark_gray>";
        String hover = "<#FFD166><bold>" + TextUtil.escape(guild.getName()) + "</bold></#FFD166> <gray>[" + TextUtil.escape(guild.getTag()) + "]</gray>\n"
                + "<gray>Level: <white>" + guild.getTier() + "</white></gray>\n"
                + "<gray>Members: <white>" + guild.getMemberCount() + "/" + guild.getMaxMembers() + "</white></gray>";
        Component javaComp = TextUtil.parse(tagMini)
                .hoverEvent(HoverEvent.showText(TextUtil.parse(hover)));
        Component bedrockComp = BedrockColorUtil.sanitizeChatComponentForBedrock(TextUtil.parse(tagMini));
        return new StaticTagSegment(javaComp, bedrockComp);
    }

    /*
     * Builds a clickable [/command] tag that suggests the command in the viewer's chat bar.
     */
    private @NotNull Segment buildCommandTag(@NotNull String command) {
        String tagMini = "<dark_gray>[</dark_gray><#48CAE4>" + TextUtil.escape(command) + "</#48CAE4><dark_gray>]</dark_gray>";
        Component javaComp = TextUtil.parse(tagMini)
                .hoverEvent(HoverEvent.showText(TextUtil.parse("<gray>Click to use <white>" + TextUtil.escape(command) + "</white></gray>")))
                .clickEvent(ClickEvent.suggestCommand(command));
        Component bedrockComp = BedrockColorUtil.sanitizeChatComponentForBedrock(TextUtil.parse(tagMini));
        return new StaticTagSegment(javaComp, bedrockComp);
    }

    /*
     * Stores a read-only preview snapshot with a 5-minute TTL and returns its short ID.
     */
    private @NotNull String storeSnapshot(@NotNull String title,
                                          int size,
                                          @NotNull Map<Integer, ItemStack> slots,
                                          boolean frameEmpty) {
        String id = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        snapshots.put(id, new ChatSnapshot(title, size, slots, frameEmpty, System.currentTimeMillis() + SNAPSHOT_TTL_MILLIS));
        return id;
    }

    /*
     * Removes expired preview snapshots from memory.
     */
    private void purgeExpiredSnapshots() {
        snapshots.entrySet().removeIf(e -> e.getValue().isExpired());
    }

    /*
     * Resolves a clean plain display name for an ItemStack.
     */
    private static @NotNull String resolveItemDisplayName(@NotNull ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (meta != null && meta.hasDisplayName() && meta.displayName() != null) {
            String plain = TextUtil.plain(meta.displayName());
            if (!plain.isBlank()) {
                return plain;
            }
        }
        return CustomEnchantManager.formatMaterialDisplay(item.getType());
    }

    /*
     * Checks whether the player's effective language is Indonesian.
     */
    private boolean isIndonesian(@NotNull Player player) {
        return plugin.getLanguageManager().getEffectiveLanguage(player).code().toLowerCase(Locale.ROOT).startsWith("id");
    }
}
