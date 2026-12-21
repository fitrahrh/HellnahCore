package com.harukiyu.hellnahcore.hook;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.database.PlayerData;
import com.harukiyu.hellnahcore.economy.CurrencyDefinition;
import com.harukiyu.hellnahcore.economy.PlayerPointsBridge;
import com.harukiyu.hellnahcore.guild.Guild;
import com.harukiyu.hellnahcore.guild.GuildMember;
import com.harukiyu.hellnahcore.language.Language;
import com.harukiyu.hellnahcore.ranked.RankedDivision;
import com.harukiyu.hellnahcore.rtp.RtpDimension;
import com.harukiyu.hellnahcore.util.TextUtil;
import me.clip.placeholderapi.PlaceholderAPI;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.Statistic;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/*
 * PlaceholderAPI expansion (%hellnah_*%) and universal outbound placeholder parser
 * with native fallbacks for player name, kills, and deaths.
 */
public final class PlaceholderAPIHook extends PlaceholderExpansion {

    private final HellnahCore plugin;

    /*
     * Creates the PlaceholderAPI expansion bound to the HellnahCore plugin instance.
     */
    public PlaceholderAPIHook(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    /*
     * Parses PlaceholderAPI tags for a player with built-in survival statistic fallbacks.
     */
    public static @NotNull String setPlaceholders(@Nullable Player player, @Nullable String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        String result = text;
        if (player != null && Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            try {
                result = PlaceholderAPI.setPlaceholders(player, result);
            } catch (Throwable ignored) {
            }
        }
        if (player != null) {
            if (result.contains("%player_name%")) {
                result = result.replace("%player_name%", player.getName());
            }
            if (result.contains("%statistic_player_kills%")) {
                result = result.replace("%statistic_player_kills%", String.valueOf(player.getStatistic(Statistic.PLAYER_KILLS)));
            }
            if (result.contains("%statistic_deaths%")) {
                result = result.replace("%statistic_deaths%", String.valueOf(player.getStatistic(Statistic.DEATHS)));
            }
            if (result.contains("%server_online%")) {
                result = result.replace("%server_online%", String.valueOf(Bukkit.getOnlinePlayers().size()));
            }
            if (result.contains("%player_ping%")) {
                result = result.replace("%player_ping%", String.valueOf(player.getPing()));
            }
            if (result.contains("%player_health_rounded%")) {
                result = result.replace("%player_health_rounded%", String.valueOf((int) Math.ceil(player.getHealth())));
            }
        }
        return result;
    }

    @Override
    public @NotNull String getIdentifier() {
        return "hellnah";
    }

    @Override
    public @NotNull String getAuthor() {
        return "Harukiyu";
    }

    @Override
    public @NotNull String getVersion() {
        return plugin.getPluginMeta().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public @Nullable String onRequest(@Nullable OfflinePlayer player, @NotNull String params) {
        String key = params.toLowerCase(Locale.ROOT);
        if (key.equals("warps_count")) {
            return String.valueOf(plugin.getWarpManager().getWarps().size());
        }
        if (key.equals("boost_server")) {
            return formatMult(plugin.getShopBoostManager().getHighestServerMultiplier("all")) + "x";
        }
        if (player == null) {
            return "";
        }

        Player online = player.getPlayer();
        PlayerData data = plugin.getPlayerDataManager().getData(player.getUniqueId());

        if (key.equals("balance")) {
            CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
            return String.valueOf(plugin.getEconomyManager().getBalance(player.getUniqueId(), primary.id()));
        }
        if (key.equals("balance_formatted")) {
            CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
            return primary.format(plugin.getEconomyManager().getBalance(player.getUniqueId(), primary.id()));
        }
        if (key.startsWith("jobs_level_")) {
            String jobId = key.substring("jobs_level_".length());
            var jp = plugin.getJobsManager().getProfile(player.getUniqueId()).getProgress(jobId);
            return jp != null ? String.valueOf(jp.getLevel()) : "0";
        }
        if (key.startsWith("jobs_prestige_")) {
            String jobId = key.substring("jobs_prestige_".length());
            var jp = plugin.getJobsManager().getProfile(player.getUniqueId()).getProgress(jobId);
            return jp != null ? String.valueOf(jp.getPrestige()) : "0";
        }
        if (key.startsWith("rpg_skill_")) {
            String skillRaw = key.substring("rpg_skill_".length());
            com.harukiyu.hellnahcore.rpg.RpgSkillType st = com.harukiyu.hellnahcore.rpg.RpgSkillType.fromName(skillRaw);
            return st != null ? String.valueOf(plugin.getRpgSkillManager().getProfile(player.getUniqueId()).getLevel(st)) : "1";
        }
        if (key.startsWith("balance_formatted_")) {
            String curId = key.substring("balance_formatted_".length());
            CurrencyDefinition def = plugin.getEconomyManager().getCurrency(curId);
            if (def == null) {
                return "0";
            }
            return def.format(plugin.getEconomyManager().getBalance(player.getUniqueId(), def.id()));
        }
        if (key.startsWith("balance_")) {
            String curId = key.substring("balance_".length());
            return String.valueOf(plugin.getEconomyManager().getBalance(player.getUniqueId(), curId));
        }

        return switch (key) {
            case "rank" -> online != null
                    ? plugin.getPermissionService().resolveGroupName(online)
                    : plugin.getPermissionService().resolveGroupName(player.getUniqueId());
            case "language" -> {
                Language lang = online != null
                        ? plugin.getLanguageManager().getEffectiveLanguage(online)
                        : plugin.getLanguageManager().getLanguageOrDefault(data.getLanguageCode());
                yield lang.code();
            }
            case "language_name" -> {
                Language lang = online != null
                        ? plugin.getLanguageManager().getEffectiveLanguage(online)
                        : plugin.getLanguageManager().getLanguageOrDefault(data.getLanguageCode());
                yield lang.name();
            }
            case "homes_count" -> String.valueOf(plugin.getHomeManager().getHomes(player.getUniqueId()).size());
            case "homes_max" -> String.valueOf(plugin.getHomeManager().getMaxHomes(player.getUniqueId()));
            case "homes_base" -> String.valueOf(plugin.getHomeManager().getBaseQuota(player.getUniqueId()));
            case "homes_extra" -> String.valueOf(data.getExtraHomes());
            case "scoreboard_enabled" -> String.valueOf(data.isScoreboardEnabled());
            case "tpa_enabled" -> String.valueOf(data.isTpaEnabled());
            case "msg_enabled" -> String.valueOf(data.isMsgEnabled());
            case "worth_enabled" -> String.valueOf(data.isWorthEnabled());
            case "pvp_enabled" -> String.valueOf(data.isPvpEnabled());
            case "combat_tagged" -> String.valueOf(plugin.getCombatTagManager().isTagged(player.getUniqueId()));
            case "combat_time" -> String.valueOf(plugin.getCombatTagManager().getRemainingSeconds(player.getUniqueId()));
            case "rtp_nether_unlocked" -> String.valueOf(plugin.getRtpManager().isUnlocked(player.getUniqueId(), RtpDimension.NETHER));
            case "rtp_end_unlocked" -> String.valueOf(plugin.getRtpManager().isUnlocked(player.getUniqueId(), RtpDimension.THE_END));
            case "fly_active" -> String.valueOf(online != null && plugin.getFlyManager().isFlyActive(online));
            case "fly_unlimited" -> String.valueOf(online != null ? plugin.getFlyManager().hasUnlimitedFly(online) : data.isFlyUnlimited());
            case "fly_time" -> {
                boolean unlimited = online != null ? plugin.getFlyManager().hasUnlimitedFly(online) : data.isFlyUnlimited();
                yield unlimited ? "Unlimited" : TextUtil.formatDuration(data.getFlyTimeSeconds());
            }
            case "fly_time_seconds" -> String.valueOf(data.getFlyTimeSeconds());
            case "afk" -> String.valueOf(plugin.getAfkManager().isAfk(player.getUniqueId()));
            case "mail_unread" -> String.valueOf(plugin.getMailManager().getUnreadCount(player.getUniqueId()));
            case "vanished" -> String.valueOf(plugin.getVanishManager().isVanished(player.getUniqueId()));
            case "boost_player" -> formatMult(plugin.getShopBoostManager().getPlayerMultiplier(player.getUniqueId(), "all")) + "x";
            case "boost_total" -> formatMult(plugin.getShopBoostManager().getEffectiveMultiplier(player.getUniqueId(), "all")) + "x";
            case "boost_player_time" -> plugin.getShopBoostManager().getPlayerBoostRemainingFormatted(player.getUniqueId());
            case "guild_name" -> {
                Guild g = plugin.getGuildManager().getPlayerGuild(player.getUniqueId());
                yield g != null ? g.getName() : "";
            }
            case "guild_tag" -> {
                Guild g = plugin.getGuildManager().getPlayerGuild(player.getUniqueId());
                yield g != null ? g.getTag() : "";
            }
            case "guild_tag_formatted" -> {
                Guild g = plugin.getGuildManager().getPlayerGuild(player.getUniqueId());
                yield g != null ? "[" + g.getTag() + "]" : "";
            }
            case "guild_role" -> {
                Guild g = plugin.getGuildManager().getPlayerGuild(player.getUniqueId());
                GuildMember gm = g != null ? g.getMember(player.getUniqueId()) : null;
                yield gm != null ? gm.getRole().name() : "";
            }
            case "guild_tier" -> {
                Guild g = plugin.getGuildManager().getPlayerGuild(player.getUniqueId());
                yield g != null ? String.valueOf(g.getTier()) : "0";
            }
            case "guild_members" -> {
                Guild g = plugin.getGuildManager().getPlayerGuild(player.getUniqueId());
                yield g != null ? String.valueOf(g.getMemberCount()) : "0";
            }
            case "guild_kdr" -> {
                Guild g = plugin.getGuildManager().getPlayerGuild(player.getUniqueId());
                yield g != null ? String.format(Locale.US, "%.2f", g.getKdr()) : "0.00";
            }
            case "level" -> String.valueOf(data.getPlayerLevel());
            case "level_prefix" -> plugin.getLevelManager().formatBadge(data.getPlayerLevel());
            case "level_exp" -> String.valueOf(data.getPlayerLevelExp());
            case "level_next_exp" -> String.valueOf(plugin.getLevelManager().getRequiredExp(data.getPlayerLevel()));
            case "level_progress" -> {
                long req = plugin.getLevelManager().getRequiredExp(data.getPlayerLevel());
                double pct = req <= 0L ? 100.0 : Math.min(100.0, (data.getPlayerLevelExp() * 100.0) / req);
                yield String.format(Locale.US, "%.1f%%", pct);
            }
            case "ranked_rp" -> String.valueOf(plugin.getRankedManager().getPlayerStats(player.getUniqueId(), data.getUsername()).rp());
            case "ranked_division" -> RankedDivision.fromRp(
                    plugin.getRankedManager().getPlayerStats(player.getUniqueId(), data.getUsername()).rp()).getDisplayName();
            case "ranked_wins" -> String.valueOf(plugin.getRankedManager().getPlayerStats(player.getUniqueId(), data.getUsername()).wins());
            case "guild_ranked_rp" -> {
                Guild g = plugin.getGuildManager().getPlayerGuild(player.getUniqueId());
                yield g != null ? String.valueOf(plugin.getRankedManager().getGuildStats(g).rp()) : "0";
            }
            case "guild_ranked_division" -> {
                Guild g = plugin.getGuildManager().getPlayerGuild(player.getUniqueId());
                yield g != null ? RankedDivision.fromRp(plugin.getRankedManager().getGuildStats(g).rp()).getDisplayName() : "";
            }
            case "hnsaldo", "hn_saldo" -> String.valueOf(resolveHnSaldo(player.getUniqueId()));
            case "hnsaldo_formatted", "hn_saldo_formatted" -> PlayerPointsBridge.formatPoints(resolveHnSaldo(player.getUniqueId()));
            case "hnsaldo_shorthand", "hn_saldo_shorthand" -> PlayerPointsBridge.formatShorthand(resolveHnSaldo(player.getUniqueId()));
            case "afkzone_time" -> plugin.getAfkZoneManager().getRemainingTimeFormatted(player.getUniqueId());
            case "afkzone_inzone" -> String.valueOf(plugin.getAfkZoneManager().isInAfkZone(player.getUniqueId()));
            case "rpg_power" -> String.valueOf(plugin.getRpgSkillManager().getProfile(player.getUniqueId()).getPowerLevel());
            case "rpg_health" -> online != null ? String.valueOf(Math.round(online.getHealth())) : "20";
            case "rpg_maxhealth" -> online != null ? String.valueOf(Math.round(plugin.getRpgSkillManager().computeTargetMaxHealth(online))) : "20";
            case "rpg_mana" -> String.valueOf(Math.round(plugin.getRpgSkillManager().getProfile(player.getUniqueId()).getMana()));
            case "rpg_maxmana" -> String.valueOf(Math.round(plugin.getRpgSkillManager().getMaxMana(plugin.getRpgSkillManager().getProfile(player.getUniqueId()))));
            case "jobs_count" -> String.valueOf(plugin.getJobsManager().getProfile(player.getUniqueId()).getActiveJobCount());
            case "jobs_max" -> String.valueOf(plugin.getJobsManager().getMaxJobsForUuid(player.getUniqueId()));
            case "jobs_boost" -> formatMult(plugin.getJobsManager().getActiveGlobalBoostMultiplier()) + "x";
            case "jobs_active" -> {
                var activeList = plugin.getJobsManager().getProfile(player.getUniqueId()).getActiveJobs();
                if (activeList.isEmpty()) {
                    yield "None";
                }
                StringBuilder sb = new StringBuilder();
                for (var jp : activeList) {
                    var def = plugin.getJobsManager().getJob(jp.getJobId());
                    if (def != null) {
                        if (!sb.isEmpty()) {
                            sb.append(", ");
                        }
                        sb.append(def.getPlainName());
                    }
                }
                yield sb.toString();
            }
            case "daily_streak" -> String.valueOf(plugin.getDailyRewardManager().getEffectiveStreak(player.getUniqueId()));
            case "daily_claimed_month" -> String.valueOf(plugin.getDailyRewardManager().getPlayerData(player.getUniqueId()).getClaimedDays().size());
            case "daily_claimed_today" -> String.valueOf(plugin.getDailyRewardManager().hasClaimedToday(player.getUniqueId()));
            default -> "";
        };
    }

    /*
     * Resolves synchronized hn-saldo points from PlayerPointsBridge when active,
     * falling back to local EconomyManager balance when disconnected.
     */
    private int resolveHnSaldo(@NotNull java.util.UUID uuid) {
        PlayerPointsBridge bridge = plugin.getPlayerPointsBridge();
        if (bridge.isActive()) {
            return bridge.getCachedPoints(uuid);
        }
        return (int) Math.max(0L, Math.round(
                plugin.getEconomyManager().getBalance(uuid, bridge.getLinkedCurrencyId())));
    }

    /*
     * Formats multiplier decimals concisely (e.g. 2.0 or 2.5).
     */
    private static @NotNull String formatMult(double mult) {
        return String.format(Locale.US, "%.2f", mult).replaceAll("0$", "");
    }
}
