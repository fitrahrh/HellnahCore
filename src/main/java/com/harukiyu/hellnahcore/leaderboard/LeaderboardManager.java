package com.harukiyu.hellnahcore.leaderboard;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.economy.CurrencyDefinition;
import com.harukiyu.hellnahcore.hook.BedrockColorUtil;
import com.harukiyu.hellnahcore.hook.BedrockFormHook;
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
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Statistic;
import org.bukkit.entity.Player;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.cumulus.util.FormImage;
import org.jetbrains.annotations.NotNull;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/*
 * Cached 3-category Survival Leaderboard (/leaderboard, /lb, /top, /baltop)
 * with Paper Native Dialog API (Java) and Cumulus 7+1 SimpleForm (Bedrock).
 */
public final class LeaderboardManager {

    /*
     * Supported Survival leaderboard categories (Top Money, Top Kills, Top Deaths).
     */
    public enum Category {

        MONEY("Top Money", Material.EMERALD),
        KILLS("Top Kills", Material.DIAMOND_SWORD),
        DEATHS("Top Deaths", Material.SKELETON_SKULL),
        LEVEL("Top Level", Material.NETHER_STAR);

        private final String label;
        private final Material icon;

        /*
         * Constructs a leaderboard category with display label and sprite material.
         */
        Category(@NotNull String label, @NotNull Material icon) {
            this.label = label;
            this.icon = icon;
        }

        /*
         * Returns the human-readable category label.
         */
        public @NotNull String label() {
            return label;
        }

        /*
         * Returns the vanilla Material icon for this category.
         */
        public @NotNull Material icon() {
            return icon;
        }

        /*
         * Parses a category enum from user input, defaulting to MONEY.
         */
        public static @NotNull Category parse(@NotNull String raw) {
            String key = raw.trim().toLowerCase(Locale.ROOT);
            return switch (key) {
                case "kill", "kills", "player_kills" -> KILLS;
                case "death", "deaths" -> DEATHS;
                case "level", "levels", "lv" -> LEVEL;
                default -> MONEY;
            };
        }
    }

    /*
     * Ranked leaderboard row entry.
     */
    public record Entry(@NotNull String name, @NotNull String formattedValue, double rawValue) {
    }

    /*
     * Cached category ranking list with timestamp.
     */
    private record CachedBoard(@NotNull List<Entry> entries, long timestampMs) {
    }

    private static final DecimalFormat INT_FMT = new DecimalFormat("#,##0");

    private final HellnahCore plugin;
    private final Map<Category, CachedBoard> cache = new ConcurrentHashMap<>();

    /*
     * Creates the leaderboard manager bound to HellnahCore.
     */
    public LeaderboardManager(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    /*
     * Clears cached leaderboard rankings (e.g. on /hellnah reload).
     */
    public void invalidateCache() {
        cache.clear();
    }

    /*
     * Resolves cached or freshly computed leaderboard entries asynchronously.
     */
    public @NotNull CompletableFuture<List<Entry>> getEntriesAsync(@NotNull Category category) {
        long ttlMs = Math.max(10L, plugin.getConfig().getLong("economy.leaderboard-cache-seconds", 60L)) * 1000L;
        CachedBoard cached = cache.get(category);
        if (cached != null && (System.currentTimeMillis() - cached.timestampMs()) < ttlMs) {
            return CompletableFuture.completedFuture(cached.entries());
        }
        CompletableFuture<List<Entry>> future = new CompletableFuture<>();
        Bukkit.getScheduler().runTask(plugin, () -> {
            List<Entry> computed = compute(category);
            cache.put(category, new CachedBoard(computed, System.currentTimeMillis()));
            future.complete(computed);
        });
        return future;
    }

    /*
     * Computes sorted rankings for the requested Survival category.
     */
    private @NotNull List<Entry> compute(@NotNull Category category) {
        List<Entry> list = new ArrayList<>();
        if (category == Category.MONEY) {
            CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
            for (Map.Entry<String, Double> row : plugin.getEconomyManager().getLeaderboardSnapshot(primary.id()).entrySet()) {
                list.add(new Entry(row.getKey(), primary.format(row.getValue()), row.getValue()));
            }
        } else if (category == Category.LEVEL) {
            for (com.harukiyu.hellnahcore.level.LevelManager.LevelEntry row : plugin.getLevelManager().getTopLevels(50)) {
                list.add(new Entry(row.name(), "Lv. " + row.level(), row.level()));
            }
        } else {
            Statistic stat = category == Category.KILLS ? Statistic.PLAYER_KILLS : Statistic.DEATHS;
            for (OfflinePlayer op : Bukkit.getOfflinePlayers()) {
                String name = op.getName();
                if (name == null) {
                    continue;
                }
                int val = op.getStatistic(stat);
                list.add(new Entry(name, INT_FMT.format(val), val));
            }
        }
        list.sort(Comparator.comparingDouble(Entry::rawValue).reversed());
        return list;
    }

    /*
     * Opens the dual-platform leaderboard dialog for the selected category.
     */
    public void openDialog(@NotNull Player player, @NotNull Category category) {
        getEntriesAsync(category).thenAccept(allEntries -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            if (BedrockFormHook.isBedrockPlayer(player)) {
                openBedrock(player, category, allEntries);
                return;
            }

            StringBuilder body = new StringBuilder();
            int shown = Math.min(10, allEntries.size());
            if (shown == 0) {
                body.append("<gray>").append(TextUtil.escape(plugin.getLanguageManager().getRaw("dialog.lb_empty", player))).append("</gray>");
            } else {
                for (int i = 0; i < shown; i++) {
                    Entry e = allEntries.get(i);
                    String rankColor = i == 0 ? "<#FFD166>" : (i == 1 ? "<#E0FBFC>" : (i == 2 ? "<#F4A261>" : "<gray>"));
                    body.append(rankColor).append("#").append(i + 1).append(" ")
                            .append("<white>").append(TextUtil.escape(e.name())).append("</white>")
                            .append(" <dark_gray>-</dark_gray> <#00E676>").append(TextUtil.escape(e.formattedValue())).append("</#00E676>\n");
                }
            }

            int selfRank = findPlayerRank(allEntries, player.getName());
            if (selfRank > 0) {
                Entry self = allEntries.get(selfRank - 1);
                String yourRankLabel = plugin.getLanguageManager().getRaw("dialog.lb_your_rank", player);
                body.append("\n<gray>").append(TextUtil.escape(yourRankLabel)).append(": <white>#").append(selfRank).append("</white> (<#00E676>")
                        .append(TextUtil.escape(self.formattedValue())).append("</#00E676>)</gray>");
            }

            List<ActionButton> buttons = new ArrayList<>();
            for (Category c : Category.values()) {
                String catLabel = localizedCategory(player, c);
                Component lbl = SpriteResolver.createButtonLabel(player, c.icon(),
                        Component.text(catLabel, c == category ? NamedTextColor.YELLOW : NamedTextColor.WHITE));
                buttons.add(ActionButton.builder(lbl)
                        .width(120)
                        .tooltip(Component.text(catLabel, NamedTextColor.GRAY))
                        .action(DialogAction.customClick((view, audience) -> {
                            if (audience instanceof Player p) {
                                openDialog(p, c);
                            }
                        }, DialogButtons.CALLBACK_OPTIONS))
                        .build());
            }

            String title = plugin.getLanguageManager().getRaw("dialog.leaderboard_title", player) + " - " + localizedCategory(player, category);
            Dialog dialog = Dialog.create(b -> b.empty()
                    .base(DialogBase.builder(Component.text(title, NamedTextColor.WHITE))
                            .canCloseWithEscape(true)
                            .pause(false)
                            .afterAction(DialogBase.DialogAfterAction.NONE)
                            .body(List.of(DialogBody.plainMessage(TextUtil.parse(body.toString()))))
                            .build())
                    .type(DialogType.multiAction(buttons, DialogButtons.closeButton(plugin, player, 140), 3)));
            player.showDialog(dialog);
        }));
    }

    /*
     * Opens the Bedrock 7+1 compliant SimpleForm leaderboard.
     */
    private void openBedrock(@NotNull Player player, @NotNull Category category, @NotNull List<Entry> allEntries) {
        StringBuilder body = new StringBuilder();
        int shown = Math.min(10, allEntries.size());
        if (shown == 0) {
            body.append("§7").append(plugin.getLanguageManager().getRaw("dialog.lb_empty", player));
        } else {
            for (int i = 0; i < shown; i++) {
                Entry e = allEntries.get(i);
                body.append(i < 3 ? "§e#" : "§7#").append(i + 1).append(" §f")
                        .append(e.name()).append(" §7- §a").append(e.formattedValue()).append("\n");
            }
        }
        int selfRank = findPlayerRank(allEntries, player.getName());
        if (selfRank > 0) {
            Entry self = allEntries.get(selfRank - 1);
            body.append("\n§7").append(plugin.getLanguageManager().getRaw("dialog.lb_your_rank", player))
                    .append(": §f#").append(selfRank).append(" §7(§a").append(self.formattedValue()).append("§7)");
        }

        Category[] cats = Category.values();
        SimpleForm.Builder fb = SimpleForm.builder()
                .title(BedrockColorUtil.sanitizeTitleText(
                        plugin.getLanguageManager().getRaw("dialog.leaderboard_title", player) + " - " + localizedCategory(player, category)))
                .content(BedrockColorUtil.sanitizeBodyText(body.toString()));
        for (Category c : cats) {
            fb.button(BedrockColorUtil.sanitizeButtonText(localizedCategory(player, c)),
                    FormImage.Type.URL, BedrockColorUtil.materialTexture(c.icon()));
        }
        fb.button(BedrockColorUtil.sanitizeButtonText(plugin.getLanguageManager().getRaw("dialog.close", player)));
        fb.closedOrInvalidResultHandler(() -> BedrockFormHook.forceCloseScreen(player));
        fb.validResultHandler(res -> {
            int idx = res.clickedButtonId();
            if (idx >= 0 && idx < cats.length) {
                openDialog(player, cats[idx]);
            } else {
                BedrockFormHook.forceCloseScreen(player);
            }
        });
        BedrockFormHook.sendForm(player, fb.build());
    }

    /*
     * Returns the localized display label for a leaderboard category.
     */
    private @NotNull String localizedCategory(@NotNull Player player, @NotNull Category category) {
        return switch (category) {
            case MONEY -> plugin.getLanguageManager().getRaw("dialog.lb_cat_money", player);
            case KILLS -> plugin.getLanguageManager().getRaw("dialog.lb_cat_kills", player);
            case DEATHS -> plugin.getLanguageManager().getRaw("dialog.lb_cat_deaths", player);
            case LEVEL -> plugin.getLanguageManager().getRaw("dialog.lb_cat_level", player);
        };
    }

    /*
     * Finds the 1-based rank index of a player name in a sorted ranking list.
     */
    private static int findPlayerRank(@NotNull List<Entry> entries, @NotNull String name) {
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).name().equalsIgnoreCase(name)) {
                return i + 1;
            }
        }
        return -1;
    }
}
