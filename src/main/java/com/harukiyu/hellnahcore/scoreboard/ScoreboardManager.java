package com.harukiyu.hellnahcore.scoreboard;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.database.PlayerData;
import com.harukiyu.hellnahcore.economy.CurrencyDefinition;
import com.harukiyu.hellnahcore.economy.PlayerPointsBridge;
import com.harukiyu.hellnahcore.guild.Guild;
import com.harukiyu.hellnahcore.hook.BedrockColorUtil;
import com.harukiyu.hellnahcore.hook.BedrockFormHook;
import com.harukiyu.hellnahcore.hook.PlaceholderAPIHook;
import com.harukiyu.hellnahcore.permission.RankGroup;
import com.harukiyu.hellnahcore.ui.SpriteResolver;
import com.harukiyu.hellnahcore.util.TextUtil;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/*
 * Hardcoded Survival Mix sidebar Scoreboard engine using MiniMessage shadows,
 * Unicode Small Caps styling, live player head and item sprites, per-column player toggles,
 * and automatic Bedrock Mojangles safety.
 */
public final class ScoreboardManager implements Listener {

    public static final String COL_PLAYER = "player";
    public static final String COL_RANK = "rank";
    public static final String COL_MONEY = "money";
    public static final String COL_SALDO = "saldo";
    public static final String COL_GUILD = "guild";
    public static final String COL_CLAIM = "claim";
    public static final String COL_LANDS = "lands";
    public static final String COL_FOOTER = "footer";

    public static final List<String> ALL_COLUMNS = List.of(
            COL_PLAYER, COL_RANK, COL_MONEY, COL_SALDO,
            COL_GUILD, COL_CLAIM, COL_LANDS, COL_FOOTER
    );

    private static final String TITLE_JAVA = "<shadow:#000000FF><b><#ff2a2a>ꜱᴜʀᴠɪᴠᴀʟ ᴍɪx</#ff2a2a></b></shadow>";
    private static final String TITLE_BEDROCK = "<bold><#ff2a2a>SURVIVAL MIX</#ff2a2a></bold>";
    private static final String SHADOW_OPEN = "<shadow:#000000FF>";
    private static final String SHADOW_CLOSE = "</shadow>";

    private final HellnahCore plugin;
    private final Map<UUID, FastPlayerBoard> activeBoards = new ConcurrentHashMap<>();
    private @Nullable ScheduledTask updateTask;

    /*
     * Creates the hardcoded scoreboard manager bound to HellnahCore.
     */
    public ScoreboardManager(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    /*
     * Starts or restarts the 1-second async scoreboard update loop.
     */
    public synchronized void start() {
        stop();
        this.updateTask = Bukkit.getAsyncScheduler().runAtFixedRate(plugin, task -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (player != null && player.isOnline()) {
                    updatePlayer(player);
                }
            }
        }, 500L, 1000L, TimeUnit.MILLISECONDS);
    }

    /*
     * Stops the update loop cleanly.
     */
    public synchronized void stop() {
        if (updateTask != null) {
            updateTask.cancel();
            updateTask = null;
        }
    }

    /*
     * Fully shuts down scoreboards during plugin disable.
     */
    public synchronized void shutdown() {
        stop();
        for (Player player : Bukkit.getOnlinePlayers()) {
            removeBoard(player);
        }
        activeBoards.clear();
    }

    /*
     * Cleans up cached board state when a player quits.
     */
    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        activeBoards.remove(event.getPlayer().getUniqueId());
    }

    /*
     * Returns the player's active FastPlayerBoard if visible.
     */
    public @Nullable FastPlayerBoard getBoard(@NotNull UUID uuid) {
        return activeBoards.get(uuid);
    }

    /*
     * Removes a player's sidebar scoreboard safely.
     */
    public void removeBoard(@NotNull Player player) {
        FastPlayerBoard board = activeBoards.remove(player.getUniqueId());
        if (board != null) {
            board.delete();
        }
    }

    /*
     * Toggles a player's master scoreboard visibility and persists asynchronously.
     */
    public boolean toggle(@NotNull Player player) {
        PlayerData data = plugin.getPlayerDataManager().getData(player);
        boolean next = !data.isScoreboardEnabled();
        data.setScoreboardEnabled(next);
        plugin.getPlayerDataManager().saveAsync(data);
        if (next) {
            updatePlayer(player);
            plugin.getMessageService().sendKey(player, "scoreboard.enabled");
        } else {
            removeBoard(player);
            plugin.getMessageService().sendKey(player, "scoreboard.disabled");
        }
        return next;
    }

    /*
     * Toggles an individual scoreboard column for a player and refreshes immediately.
     */
    public boolean toggleColumn(@NotNull Player player, @NotNull String columnKey) {
        PlayerData data = plugin.getPlayerDataManager().getData(player);
        boolean visible = data.toggleScoreboardColumn(columnKey);
        plugin.getPlayerDataManager().saveAsync(data);
        updatePlayer(player);
        return visible;
    }

    /*
     * Builds hardcoded Survival Mix scoreboard lines and applies them safely on the main thread.
     */
    public void updatePlayer(@NotNull Player player) {
        PlayerData data = plugin.getPlayerDataManager().getData(player);
        if (!data.isScoreboardEnabled()) {
            if (activeBoards.containsKey(player.getUniqueId())) {
                Bukkit.getScheduler().runTask(plugin, () -> removeBoard(player));
            }
            return;
        }

        boolean bedrock = BedrockFormHook.isBedrockPlayer(player);
        Component title = TextUtil.parse(bedrock ? TITLE_BEDROCK : TITLE_JAVA);
        List<Component> lines = buildLines(player, data, bedrock);

        FastPlayerBoard existing = activeBoards.get(player.getUniqueId());
        if (existing != null && existing.isUnchanged(title, lines)) {
            return;
        }

        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            FastPlayerBoard board = activeBoards.computeIfAbsent(player.getUniqueId(), k -> new FastPlayerBoard(player));
            board.update(title, lines);
        });
    }

    /*
     * Constructs all visible scoreboard lines respecting per-column toggles and platform rendering.
     */
    private @NotNull List<Component> buildLines(@NotNull Player player, @NotNull PlayerData data, boolean bedrock) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.empty());

        boolean hasPlayerBlock = false;
        if (data.isScoreboardColumnVisible(COL_PLAYER)) {
            if (bedrock) {
                lines.add(TextUtil.parse(" <#ff2a2a>" + TextUtil.escape(player.getName()) + "</#ff2a2a>"));
            } else {
                Component head = SpriteResolver.renderPlayerHead(player);
                Component name = TextUtil.parse(SHADOW_OPEN + "<#ff2a2a>" + TextUtil.escape(player.getName()) + "</#ff2a2a>" + SHADOW_CLOSE);
                lines.add(Component.space().append(head).append(Component.space()).append(name));
            }
            hasPlayerBlock = true;
        }

        List<Component> statsBlock = new ArrayList<>();
        if (data.isScoreboardColumnVisible(COL_RANK)) {
            String prefix = resolveDisplayPrefix(player, bedrock);
            String label = bedrock ? "Rank:" : "ʀᴀɴᴋ:";
            statsBlock.add(formatLine(bedrock, " <gray>" + label + "</gray> " + prefix));
        }
        if (data.isScoreboardColumnVisible(COL_MONEY)) {
            CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
            String formattedMoney = primary.format(plugin.getEconomyManager().getBalance(player.getUniqueId(), primary.id()));
            String label = bedrock ? "Money:" : "ᴍᴏɴᴇʏ:";
            statsBlock.add(formatLine(bedrock, " <gray>" + label + "</gray> <#00E676>" + TextUtil.escape(formattedMoney) + "</#00E676>"));
        }
        if (data.isScoreboardColumnVisible(COL_SALDO)) {
            String rawPoints;
            PlayerPointsBridge bridge = plugin.getPlayerPointsBridge();
            if (bridge.isActive()) {
                rawPoints = bridge.getFormattedPoints(player.getUniqueId());
            } else {
                rawPoints = PlaceholderAPIHook.setPlaceholders(player, "%playerpoints_points_formatted%");
                if (rawPoints.equals("%playerpoints_points_formatted%") || rawPoints.isBlank()) {
                    int localSaldo = (int) Math.max(0L, Math.round(
                            plugin.getEconomyManager().getBalance(player.getUniqueId(), bridge.getLinkedCurrencyId())));
                    rawPoints = PlayerPointsBridge.formatPoints(localSaldo);
                }
            }
            String label = bedrock ? "HN-Saldo:" : "ʜɴ-ꜱᴀʟᴅᴏ:";
            statsBlock.add(formatLine(bedrock, " <gray>" + label + "</gray> <#FFD166>" + TextUtil.escape(rawPoints) + "</#FFD166>"));
        }

        if (hasPlayerBlock && !statsBlock.isEmpty()) {
            lines.add(Component.empty());
        }
        lines.addAll(statsBlock);

        boolean hasGuildLine = false;
        if (data.isScoreboardColumnVisible(COL_GUILD)) {
            Guild guild = plugin.getGuildManager().getPlayerGuild(player.getUniqueId());
            String noneLabel = plugin.getLanguageManager().getRaw("scoreboard.value_none", player);
            String guildVal = guild != null
                    ? "<#FFB703>" + TextUtil.escape(guild.getTag()) + "</#FFB703>"
                    : "<gray>" + TextUtil.escape(bedrock ? noneLabel : TextUtil.toSmallCaps(noneLabel)) + "</gray>";
            String lineRaw = bedrock
                    ? " <gray>Guild:</gray> " + guildVal
                    : " <#FFB703>⚐</#FFB703> <gray>ɢᴜɪʟᴅ:</gray> " + guildVal;
            if (!statsBlock.isEmpty() || hasPlayerBlock) {
                lines.add(Component.empty());
            }
            lines.add(formatLine(bedrock, lineRaw));
            hasGuildLine = true;
        }

        List<Component> claimLandBlock = new ArrayList<>();
        if (data.isScoreboardColumnVisible(COL_LANDS)) {
            String owner = resolveGriefPreventionOwner(player);
            if (owner == null) {
                String papiOwner = PlaceholderAPIHook.setPlaceholders(player, "%griefprevention_currentclaim_ownername%");
                if (!papiOwner.equals("%griefprevention_currentclaim_ownername%") && !papiOwner.isBlank()
                        && !papiOwner.equalsIgnoreCase("none") && !papiOwner.equalsIgnoreCase("wilderness")) {
                    owner = papiOwner;
                }
            }
            if (owner == null || owner.isBlank() || owner.equalsIgnoreCase("none") || owner.equalsIgnoreCase("wilderness")) {
                String wild = plugin.getLanguageManager().getRaw("scoreboard.value_wilderness", player);
                owner = bedrock ? wild : TextUtil.toSmallCaps(wild);
            } else if (!bedrock) {
                owner = TextUtil.toSmallCaps(owner);
            }
            if (bedrock) {
                claimLandBlock.add(formatLine(true, " <gray>Lands:</gray> <#FFFFF0>" + TextUtil.escape(owner) + "</#FFFFF0>"));
            } else {
                Component sprite = SpriteResolver.renderItemSprite(player, Material.BELL);
                Component text = TextUtil.parse(SHADOW_OPEN + "<gray>ʟᴀɴᴅꜱ:</gray> <#FFFFF0>" + TextUtil.escape(owner) + "</#FFFFF0>" + SHADOW_CLOSE);
                claimLandBlock.add(Component.space().append(sprite).append(Component.space()).append(text));
            }
        }
        if (data.isScoreboardColumnVisible(COL_CLAIM)) {
            String claimVal = resolveGriefPreventionRemainingClaims(player);
            if (claimVal == null) {
                String papiClaims = PlaceholderAPIHook.setPlaceholders(player, "%griefprevention_remainingclaims_formatted%");
                if (!papiClaims.equals("%griefprevention_remainingclaims_formatted%") && !papiClaims.isBlank()) {
                    claimVal = papiClaims;
                }
            }
            if (claimVal == null || claimVal.isBlank()) {
                claimVal = "0";
            }
            if (bedrock) {
                claimLandBlock.add(formatLine(true, " <gray>Claim:</gray> <#A8DADC>" + TextUtil.escape(claimVal) + "</#A8DADC>"));
            } else {
                Component sprite = SpriteResolver.renderItemSprite(player, Material.OAK_SIGN);
                Component text = TextUtil.parse(SHADOW_OPEN + "<gray>ᴄʟᴀɪᴍ:</gray> <#A8DADC>" + TextUtil.escape(claimVal) + "</#A8DADC>" + SHADOW_CLOSE);
                claimLandBlock.add(Component.space().append(sprite).append(Component.space()).append(text));
            }
        }

        if ((hasGuildLine || !statsBlock.isEmpty() || hasPlayerBlock) && !claimLandBlock.isEmpty()) {
            lines.add(Component.empty());
        }
        lines.addAll(claimLandBlock);

        if (data.isScoreboardColumnVisible(COL_FOOTER)) {
            if (lines.size() > 1) {
                lines.add(Component.empty());
            }
            String footer = bedrock ? "    <#ff2a2a>store.hellnah.id</#ff2a2a>" : "    <#ff2a2a>ꜱᴛᴏʀᴇ.ʜᴇʟʟɴᴀʜ.ɪᴅ</#ff2a2a>";
            lines.add(formatLine(bedrock, footer));
        }

        return lines;
    }

    /*
     * Wraps a line with MiniMessage shadow on Java and Mojangles sanitization on Bedrock.
     */
    private @NotNull Component formatLine(boolean bedrock, @NotNull String miniMessage) {
        if (bedrock) {
            return BedrockColorUtil.sanitizeChatComponentForBedrock(TextUtil.parse(miniMessage));
        }
        return TextUtil.parse(SHADOW_OPEN + miniMessage + SHADOW_CLOSE);
    }

    /*
     * Resolves a player's effective cosmetic MiniMessage rank prefix from the 24-rank RankGroup hierarchy.
     */
    private @NotNull String resolveDisplayPrefix(@NotNull Player player, boolean bedrock) {
        RankGroup displayRank = plugin.getPermissionService().resolveDisplayGroup(
                player, plugin.getPlayerDataManager().get(player.getUniqueId()));
        String prefix = bedrock ? displayRank.getBedrockPrefix() : displayRank.getPrefix();
        return PlaceholderAPIHook.setPlaceholders(player, prefix);
    }

    /*
     * Reads the current GriefPrevention claim owner name at the player's location directly via reflection
     * so Lands displays accurately even without a separate PlaceholderAPI eCloud expansion.
     */
    private @Nullable String resolveGriefPreventionOwner(@NotNull Player player) {
        if (!Bukkit.getPluginManager().isPluginEnabled("GriefPrevention")) {
            return null;
        }
        try {
            Object dataStore = getGriefPreventionDataStore();
            if (dataStore == null) {
                return null;
            }
            java.lang.reflect.Method getClaimAt = findMethod(dataStore.getClass(), "getClaimAt", 3);
            if (getClaimAt == null) {
                return null;
            }
            Object claim = getClaimAt.invoke(dataStore, player.getLocation(), true, null);
            if (claim == null) {
                return "";
            }
            Object ownerObj = claim.getClass().getMethod("getOwnerName").invoke(claim);
            String owner = ownerObj != null ? ownerObj.toString().trim() : "";
            return owner.isEmpty() ? "Admin" : owner;
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return null;
        }
    }

    /*
     * Reads the player's remaining GriefPrevention claim blocks directly via reflection and formats with commas.
     */
    private @Nullable String resolveGriefPreventionRemainingClaims(@NotNull Player player) {
        if (!Bukkit.getPluginManager().isPluginEnabled("GriefPrevention")) {
            return null;
        }
        try {
            Object dataStore = getGriefPreventionDataStore();
            if (dataStore == null) {
                return null;
            }
            java.lang.reflect.Method getPlayerData = dataStore.getClass().getMethod("getPlayerData", UUID.class);
            Object gpData = getPlayerData.invoke(dataStore, player.getUniqueId());
            if (gpData == null) {
                return null;
            }
            Object remObj = gpData.getClass().getMethod("getRemainingClaimBlocks").invoke(gpData);
            if (remObj instanceof Number num) {
                return NumberFormat.getIntegerInstance(Locale.US).format(Math.max(0L, num.longValue()));
            }
            return null;
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return null;
        }
    }

    /*
     * Resolves GriefPrevention.instance.dataStore safely via reflection.
     */
    private static @Nullable Object getGriefPreventionDataStore() throws ReflectiveOperationException {
        Class<?> gpClass = Class.forName("me.ryanhamshire.GriefPrevention.GriefPrevention");
        Object instance = gpClass.getField("instance").get(null);
        if (instance == null) {
            return null;
        }
        return gpClass.getField("dataStore").get(instance);
    }

    /*
     * Finds a public method by name and parameter count on a reflected class.
     */
    private static @Nullable java.lang.reflect.Method findMethod(@NotNull Class<?> clazz,
                                                                 @NotNull String name,
                                                                 int paramCount) {
        for (java.lang.reflect.Method m : clazz.getMethods()) {
            if (m.getName().equals(name) && m.getParameterCount() == paramCount) {
                return m;
            }
        }
        return null;
    }
}
