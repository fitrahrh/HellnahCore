package com.harukiyu.hellnahcore;

import com.harukiyu.hellnahcore.afkzone.AfkZoneListener;
import com.harukiyu.hellnahcore.afkzone.AfkZoneManager;
import com.harukiyu.hellnahcore.sellwand.SellWandListener;
import com.harukiyu.hellnahcore.sellwand.SellWandManager;
import com.harukiyu.hellnahcore.rpg.RpgListener;
import com.harukiyu.hellnahcore.rpg.RpgMobManager;
import com.harukiyu.hellnahcore.rpg.RpgSkillManager;
import com.harukiyu.hellnahcore.rpg.RpgSkillsCommand;
import com.harukiyu.hellnahcore.rpg.RpgSkillsDialogMenu;
import com.harukiyu.hellnahcore.jobs.JobsCommand;
import com.harukiyu.hellnahcore.jobs.JobsDialogMenu;
import com.harukiyu.hellnahcore.jobs.JobsListener;
import com.harukiyu.hellnahcore.jobs.JobsManager;
import com.harukiyu.hellnahcore.bounty.BountyCommand;
import com.harukiyu.hellnahcore.bounty.BountyDialogMenu;
import com.harukiyu.hellnahcore.bounty.BountyListener;
import com.harukiyu.hellnahcore.bounty.BountyManager;
import com.harukiyu.hellnahcore.bounty.BountyPosterManager;
import com.harukiyu.hellnahcore.chat.AutoBroadcastCommands;
import com.harukiyu.hellnahcore.chat.AutoBroadcastManager;
import com.harukiyu.hellnahcore.chat.BroadcastCommands;
import com.harukiyu.hellnahcore.chat.BroadcastManager;
import com.harukiyu.hellnahcore.chat.ChatFormatManager;
import com.harukiyu.hellnahcore.chat.InteractiveChatManager;
import com.harukiyu.hellnahcore.chat.PrivateMessageCommands;
import com.harukiyu.hellnahcore.chat.PrivateMessageManager;
import com.harukiyu.hellnahcore.combat.CombatCommands;
import com.harukiyu.hellnahcore.combat.CombatTagManager;
import com.harukiyu.hellnahcore.command.HellnahAdminCommand;
import com.harukiyu.hellnahcore.config.ConfigManager;
import com.harukiyu.hellnahcore.daily.DailyRewardCommand;
import com.harukiyu.hellnahcore.daily.DailyRewardDialogMenu;
import com.harukiyu.hellnahcore.daily.DailyRewardManager;
import com.harukiyu.hellnahcore.database.DatabaseManager;
import com.harukiyu.hellnahcore.database.PlayerDataManager;
import com.harukiyu.hellnahcore.economy.EconomyCommands;
import com.harukiyu.hellnahcore.economy.EconomyManager;
import com.harukiyu.hellnahcore.economy.PlayerPointsBridge;
import com.harukiyu.hellnahcore.enchant.CustomEnchantManager;
import com.harukiyu.hellnahcore.enchant.EnchantDialogMenu;
import com.harukiyu.hellnahcore.enchant.EnchantExecutionListener;
import com.harukiyu.hellnahcore.enchant.EnchantTooltipManager;
import com.harukiyu.hellnahcore.fishing.FishingCommand;
import com.harukiyu.hellnahcore.fishing.FishingDialogMenu;
import com.harukiyu.hellnahcore.fishing.FishingListener;
import com.harukiyu.hellnahcore.fishing.FishingManager;
import com.harukiyu.hellnahcore.guild.GuildCommands;
import com.harukiyu.hellnahcore.guild.GuildDialogMenu;
import com.harukiyu.hellnahcore.guild.GuildListener;
import com.harukiyu.hellnahcore.guild.GuildManager;
import com.harukiyu.hellnahcore.home.HomeCommands;
import com.harukiyu.hellnahcore.home.HomeDialogMenu;
import com.harukiyu.hellnahcore.home.HomeManager;
import com.harukiyu.hellnahcore.hook.PlaceholderAPIHook;
import com.harukiyu.hellnahcore.hook.VaultHook;
import com.harukiyu.hellnahcore.language.LanguageCommand;
import com.harukiyu.hellnahcore.language.LanguageDialogMenu;
import com.harukiyu.hellnahcore.language.LanguageManager;
import com.harukiyu.hellnahcore.leaderboard.LeaderboardCommand;
import com.harukiyu.hellnahcore.leaderboard.LeaderboardManager;
import com.harukiyu.hellnahcore.level.LevelCommand;
import com.harukiyu.hellnahcore.level.LevelDialogMenu;
import com.harukiyu.hellnahcore.level.LevelListener;
import com.harukiyu.hellnahcore.level.LevelManager;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.permission.GroupPermissionService;
import com.harukiyu.hellnahcore.portal.PortalCommand;
import com.harukiyu.hellnahcore.portal.PortalListener;
import com.harukiyu.hellnahcore.portal.PortalManager;
import com.harukiyu.hellnahcore.quest.QuestCommand;
import com.harukiyu.hellnahcore.quest.QuestDialogMenu;
import com.harukiyu.hellnahcore.quest.QuestListener;
import com.harukiyu.hellnahcore.quest.QuestManager;
import com.harukiyu.hellnahcore.ranked.RankedCommand;
import com.harukiyu.hellnahcore.ranked.RankedDialogMenu;
import com.harukiyu.hellnahcore.ranked.RankedListener;
import com.harukiyu.hellnahcore.ranked.RankedManager;
import com.harukiyu.hellnahcore.rtp.RtpCommands;
import com.harukiyu.hellnahcore.rtp.RtpDialogMenu;
import com.harukiyu.hellnahcore.rtp.RtpManager;
import com.harukiyu.hellnahcore.scoreboard.ScoreboardCommand;
import com.harukiyu.hellnahcore.scoreboard.ScoreboardDialogMenu;
import com.harukiyu.hellnahcore.scoreboard.ScoreboardManager;
import com.harukiyu.hellnahcore.security.CommandProtectionListener;
import com.harukiyu.hellnahcore.security.OreAnnouncerManager;
import com.harukiyu.hellnahcore.session.SeenManager;
import com.harukiyu.hellnahcore.session.SessionCommands;
import com.harukiyu.hellnahcore.session.VanishManager;
import com.harukiyu.hellnahcore.settings.SettingsCommand;
import com.harukiyu.hellnahcore.settings.SettingsDialogMenu;
import com.harukiyu.hellnahcore.settings.SettingsListener;
import com.harukiyu.hellnahcore.shop.ShopBoostCommands;
import com.harukiyu.hellnahcore.shop.ShopBoostManager;
import com.harukiyu.hellnahcore.shop.ShopCommands;
import com.harukiyu.hellnahcore.shop.ShopDialogMenu;
import com.harukiyu.hellnahcore.shop.ShopManager;
import com.harukiyu.hellnahcore.shop.WorthDisplayManager;
import com.harukiyu.hellnahcore.survival.AfkManager;
import com.harukiyu.hellnahcore.survival.ChangelogManager;
import com.harukiyu.hellnahcore.survival.ClearLagManager;
import com.harukiyu.hellnahcore.survival.CoreUtilityCommands;
import com.harukiyu.hellnahcore.survival.FlyManager;
import com.harukiyu.hellnahcore.survival.JoinLeaveManager;
import com.harukiyu.hellnahcore.survival.KitManager;
import com.harukiyu.hellnahcore.survival.MailManager;
import com.harukiyu.hellnahcore.survival.RedeemDialogMenu;
import com.harukiyu.hellnahcore.survival.RedeemManager;
import com.harukiyu.hellnahcore.survival.SitManager;
import com.harukiyu.hellnahcore.survival.SurvivalUtilityCommands;
import com.harukiyu.hellnahcore.teleport.SpawnManager;
import com.harukiyu.hellnahcore.teleport.TeleportCommands;
import com.harukiyu.hellnahcore.teleport.TeleportManager;
import com.harukiyu.hellnahcore.visual.TabNametagManager;
import com.harukiyu.hellnahcore.warp.WarpCommands;
import com.harukiyu.hellnahcore.warp.WarpDialogMenu;
import com.harukiyu.hellnahcore.warp.WarpManager;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Objects;
import java.util.logging.Level;

/*
 * Main plugin entrypoint for HellnahCore (Paper 26.3+ / Java 25).
 * Bootstraps modular Survival essentials, multi-currency Vault economy,
 * Paper Native Dialog / Bedrock 7+1 UIs, PacketEvents 2.15.1 worth lore,
 * additive Shop Boosts, timed/unlimited Fly, anti-cheat Redeem, and live admin editing.
 */
public final class HellnahCore extends JavaPlugin {

    private ConfigManager configManager;
    private GroupPermissionService permissionService;
    private VaultHook vaultHook;
    private DatabaseManager databaseManager;
    private PlayerDataManager playerDataManager;
    private LanguageManager languageManager;
    private LanguageDialogMenu languageDialogMenu;
    private MessageService messageService;

    private ChatFormatManager chatFormatManager;
    private InteractiveChatManager interactiveChatManager;
    private PortalManager portalManager;
    private PortalListener portalListener;
    private BountyManager bountyManager;
    private BountyListener bountyListener;
    private BountyPosterManager bountyPosterManager;
    private BountyDialogMenu bountyDialogMenu;
    private FishingManager fishingManager;
    private FishingListener fishingListener;
    private FishingDialogMenu fishingDialogMenu;
    private AfkZoneManager afkZoneManager;
    private AfkZoneListener afkZoneListener;
    private SellWandManager sellWandManager;
    private SellWandListener sellWandListener;
    private RpgSkillManager rpgSkillManager;
    private RpgMobManager rpgMobManager;
    private RpgSkillsDialogMenu rpgSkillsDialogMenu;
    private RpgListener rpgListener;
    private JobsManager jobsManager;
    private JobsDialogMenu jobsDialogMenu;
    private JobsListener jobsListener;
    private PrivateMessageManager privateMessageManager;
    private BroadcastManager broadcastManager;
    private AutoBroadcastManager autoBroadcastManager;
    private ScoreboardManager scoreboardManager;
    private ScoreboardDialogMenu scoreboardDialogMenu;
    private TabNametagManager tabNametagManager;
    private GuildManager guildManager;
    private GuildDialogMenu guildDialogMenu;
    private GuildListener guildListener;
    private SettingsDialogMenu settingsDialogMenu;
    private SettingsListener settingsListener;
    private LevelManager levelManager;
    private LevelListener levelListener;
    private LevelDialogMenu levelDialogMenu;
    private QuestManager questManager;
    private QuestListener questListener;
    private QuestDialogMenu questDialogMenu;
    private RankedManager rankedManager;
    private RankedListener rankedListener;
    private RankedDialogMenu rankedDialogMenu;

    private EconomyManager economyManager;
    private PlayerPointsBridge playerPointsBridge;
    private LeaderboardManager leaderboardManager;
    private SpawnManager spawnManager;
    private TeleportManager teleportManager;
    private HomeManager homeManager;
    private HomeDialogMenu homeDialogMenu;
    private WarpManager warpManager;
    private WarpDialogMenu warpDialogMenu;
    private RtpManager rtpManager;
    private RtpDialogMenu rtpDialogMenu;

    private ShopBoostManager shopBoostManager;
    private ShopManager shopManager;
    private ShopDialogMenu shopDialogMenu;
    private WorthDisplayManager worthDisplayManager;

    private CombatTagManager combatTagManager;
    private VanishManager vanishManager;
    private SeenManager seenManager;
    private CommandProtectionListener commandProtectionListener;
    private OreAnnouncerManager oreAnnouncerManager;

    private JoinLeaveManager joinLeaveManager;
    private SitManager sitManager;
    private MailManager mailManager;
    private KitManager kitManager;
    private ClearLagManager clearLagManager;
    private ChangelogManager changelogManager;
    private FlyManager flyManager;
    private AfkManager afkManager;
    private RedeemManager redeemManager;
    private RedeemDialogMenu redeemDialogMenu;
    private DailyRewardManager dailyRewardManager;
    private DailyRewardDialogMenu dailyRewardDialogMenu;
    private CustomEnchantManager customEnchantManager;
    private EnchantDialogMenu enchantDialogMenu;
    private EnchantTooltipManager enchantTooltipManager;
    private EnchantExecutionListener enchantExecutionListener;

    private PlaceholderAPIHook placeholderAPIHook;

    /*
     * Initializes all managers, listeners, Paper Brigadier commands, and hooks on plugin startup.
     */
    @Override
    public void onEnable() {
        this.configManager = new ConfigManager(this);
        this.permissionService = new GroupPermissionService(Objects.requireNonNullElse(getConfig().getString("server-id"), "survival"));
        this.vaultHook = new VaultHook();
        this.databaseManager = new DatabaseManager(this);
        this.playerDataManager = new PlayerDataManager(this, databaseManager);
        this.languageManager = new LanguageManager(this);
        this.languageDialogMenu = new LanguageDialogMenu(this);
        this.messageService = new MessageService(this);

        this.economyManager = new EconomyManager(this, databaseManager);
        this.playerPointsBridge = new PlayerPointsBridge(this);
        this.economyManager.setPlayerPointsBridge(playerPointsBridge);
        this.portalManager = new PortalManager(this);
        this.portalListener = new PortalListener(this, portalManager);
        this.bountyManager = new BountyManager(this, databaseManager);
        this.bountyListener = new BountyListener(bountyManager);
        this.bountyPosterManager = new BountyPosterManager(this, bountyManager);
        this.bountyDialogMenu = new BountyDialogMenu(this, bountyManager);
        this.fishingManager = new FishingManager(this);
        this.fishingListener = new FishingListener(this, fishingManager);
        this.fishingDialogMenu = new FishingDialogMenu(this, fishingManager);
        this.afkZoneManager = new AfkZoneManager(this);
        this.afkZoneListener = new AfkZoneListener(this, afkZoneManager);
        this.sellWandManager = new SellWandManager(this);
        this.sellWandListener = new SellWandListener(sellWandManager);
        this.rpgSkillManager = new RpgSkillManager(this, databaseManager);
        this.rpgMobManager = new RpgMobManager(this);
        this.rpgSkillsDialogMenu = new RpgSkillsDialogMenu(this, rpgSkillManager);
        this.rpgListener = new RpgListener(this, rpgSkillManager, rpgMobManager);
        this.jobsManager = new JobsManager(this, databaseManager);
        this.jobsDialogMenu = new JobsDialogMenu(this, jobsManager);
        this.jobsListener = new JobsListener(this, jobsManager);
        this.leaderboardManager = new LeaderboardManager(this);

        this.vanishManager = new VanishManager(this);
        this.seenManager = new SeenManager(this);
        this.afkManager = new AfkManager(this);
        this.combatTagManager = new CombatTagManager(this);
        this.flyManager = new FlyManager(this);

        this.interactiveChatManager = new InteractiveChatManager(this);
        this.chatFormatManager = new ChatFormatManager(this);
        this.privateMessageManager = new PrivateMessageManager(this);
        this.broadcastManager = new BroadcastManager(this);
        this.autoBroadcastManager = new AutoBroadcastManager(this);
        this.scoreboardManager = new ScoreboardManager(this);
        this.scoreboardDialogMenu = new ScoreboardDialogMenu(this);
        this.tabNametagManager = new TabNametagManager(this);
        this.guildManager = new GuildManager(this, databaseManager);
        this.guildDialogMenu = new GuildDialogMenu(this, guildManager);
        this.guildListener = new GuildListener(this, guildManager);
        this.settingsDialogMenu = new SettingsDialogMenu(this);
        this.settingsListener = new SettingsListener(this);
        this.levelManager = new LevelManager(this);
        this.levelListener = new LevelListener(levelManager);
        this.levelDialogMenu = new LevelDialogMenu(this, levelManager);
        this.questManager = new QuestManager(this, databaseManager);
        this.questListener = new QuestListener(questManager);
        this.questDialogMenu = new QuestDialogMenu(this, questManager);
        this.rankedManager = new RankedManager(this, databaseManager);
        this.rankedListener = new RankedListener(this, rankedManager);
        this.rankedDialogMenu = new RankedDialogMenu(this, rankedManager);

        this.spawnManager = new SpawnManager(this);
        this.teleportManager = new TeleportManager(this);
        this.homeManager = new HomeManager(this, databaseManager);
        this.homeDialogMenu = new HomeDialogMenu(this, homeManager);
        this.warpManager = new WarpManager(this);
        this.warpDialogMenu = new WarpDialogMenu(this);
        this.rtpManager = new RtpManager(this, databaseManager);
        this.rtpDialogMenu = new RtpDialogMenu(this);

        this.shopBoostManager = new ShopBoostManager(this, databaseManager);
        this.shopManager = new ShopManager(this);
        this.shopDialogMenu = new ShopDialogMenu(this);
        this.worthDisplayManager = new WorthDisplayManager(this);

        this.commandProtectionListener = new CommandProtectionListener(this);
        this.oreAnnouncerManager = new OreAnnouncerManager(this);
        this.joinLeaveManager = new JoinLeaveManager(this);
        this.sitManager = new SitManager(this);
        this.mailManager = new MailManager(this, databaseManager);
        this.kitManager = new KitManager(this, databaseManager);
        this.clearLagManager = new ClearLagManager(this);
        this.changelogManager = new ChangelogManager(this);
        this.redeemManager = new RedeemManager(this, databaseManager);
        this.redeemDialogMenu = new RedeemDialogMenu(this);
        this.dailyRewardManager = new DailyRewardManager(this, databaseManager);
        this.dailyRewardDialogMenu = new DailyRewardDialogMenu(this, dailyRewardManager);
        this.customEnchantManager = new CustomEnchantManager(this, databaseManager);
        this.enchantTooltipManager = new EnchantTooltipManager(this);
        this.enchantDialogMenu = new EnchantDialogMenu(this, customEnchantManager);
        this.enchantExecutionListener = new EnchantExecutionListener(this, customEnchantManager);

        registerListeners();
        registerCommands();
        registerPlaceholderExpansion();

        this.autoBroadcastManager.restartTask();
        this.scoreboardManager.start();
        this.tabNametagManager.start();

        getLogger().log(Level.INFO, "HellnahCore v{0} enabled cleanly on Paper 26.3!", getPluginMeta().getVersion());
    }

    /*
     * Gracefully shuts down all schedulers, PacketEvents hooks, seats, BossBars, and database pool.
     */
    @Override
    public void onDisable() {
        if (placeholderAPIHook != null) {
            try {
                placeholderAPIHook.unregister();
            } catch (Throwable ignored) {
            }
        }
        if (worthDisplayManager != null) {
            worthDisplayManager.shutdown();
        }
        if (enchantTooltipManager != null) {
            enchantTooltipManager.shutdown();
        }
        if (shopBoostManager != null) {
            shopBoostManager.shutdown();
        }
        if (autoBroadcastManager != null) {
            autoBroadcastManager.stop();
        }
        if (scoreboardManager != null) {
            scoreboardManager.shutdown();
        }
        if (tabNametagManager != null) {
            tabNametagManager.stop();
        }
        if (combatTagManager != null) {
            combatTagManager.shutdown();
        }
        if (clearLagManager != null) {
            clearLagManager.shutdown();
        }
        if (flyManager != null) {
            flyManager.shutdown();
        }
        if (sitManager != null) {
            sitManager.shutdown();
        }
        if (guildManager != null) {
            guildManager.shutdown();
        }
        if (questManager != null) {
            questManager.shutdown();
        }
        if (rankedManager != null) {
            rankedManager.shutdown();
        }
        if (dailyRewardManager != null) {
            dailyRewardManager.shutdown();
        }
        if (afkZoneManager != null) {
            afkZoneManager.shutdown();
        }
        if (sellWandManager != null) {
            sellWandManager.shutdown();
        }
        if (rpgSkillManager != null) {
            rpgSkillManager.shutdown();
        }
        if (jobsManager != null) {
            jobsManager.shutdown();
        }
        if (fishingManager != null) {
            fishingManager.shutdown();
        }
        if (bountyPosterManager != null) {
            bountyPosterManager.shutdown();
        }
        if (bountyManager != null) {
            bountyManager.shutdown();
        }
        if (playerPointsBridge != null) {
            playerPointsBridge.shutdown();
        }
        if (customEnchantManager != null) {
            customEnchantManager.shutdown();
        }
        if (playerDataManager != null) {
            playerDataManager.saveAllSync();
        }
        if (databaseManager != null) {
            databaseManager.shutdown();
        }
        getLogger().info("HellnahCore shut down cleanly.");
    }

    /*
     * Hot-reloads every YAML configuration, language file, shop catalog, and visual loop.
     */
    public void reloadAll() {
        configManager.reloadAll();
        permissionService.setServerId(Objects.requireNonNullElse(getConfig().getString("server-id"), "survival"));
        languageManager.reload();
        economyManager.reloadCurrencies();
        playerPointsBridge.reload();
        portalManager.load();
        bountyManager.reload();
        fishingManager.reload();
        afkZoneManager.reload();
        sellWandManager.reload();
        rpgSkillManager.reload();
        rpgMobManager.reload();
        jobsManager.reload();
        spawnManager.reload();
        warpManager.reload();
        rtpManager.reload();
        shopBoostManager.reload();
        shopManager.reload();
        autoBroadcastManager.reload();
        joinLeaveManager.reload();
        kitManager.reload();
        clearLagManager.reload();
        changelogManager.reload();
        oreAnnouncerManager.reload();
        levelManager.reload();
        questManager.reload();
        rankedManager.reload();
        dailyRewardManager.reload();
        customEnchantManager.reload();
        scoreboardManager.start();
        tabNametagManager.start();
        vaultHook.refresh();
    }

    /*
     * Registers all Bukkit/Paper event listeners.
     */
    private void registerListeners() {
        PluginManager pm = Bukkit.getPluginManager();
        pm.registerEvents(playerDataManager, this);
        pm.registerEvents(interactiveChatManager, this);
        pm.registerEvents(chatFormatManager, this);
        pm.registerEvents(scoreboardManager, this);
        pm.registerEvents(tabNametagManager, this);
        pm.registerEvents(spawnManager, this);
        pm.registerEvents(teleportManager, this);
        pm.registerEvents(guildListener, this);
        pm.registerEvents(settingsListener, this);
        pm.registerEvents(levelListener, this);
        pm.registerEvents(questListener, this);
        pm.registerEvents(rankedListener, this);
        pm.registerEvents(combatTagManager, this);
        pm.registerEvents(vanishManager, this);
        pm.registerEvents(seenManager, this);
        pm.registerEvents(commandProtectionListener, this);
        pm.registerEvents(oreAnnouncerManager, this);
        pm.registerEvents(joinLeaveManager, this);
        pm.registerEvents(sitManager, this);
        pm.registerEvents(mailManager, this);
        pm.registerEvents(changelogManager, this);
        pm.registerEvents(flyManager, this);
        pm.registerEvents(afkManager, this);
        pm.registerEvents(dailyRewardManager, this);
        pm.registerEvents(enchantExecutionListener, this);
        pm.registerEvents(worthDisplayManager, this);
        pm.registerEvents(playerPointsBridge, this);
        pm.registerEvents(portalListener, this);
        pm.registerEvents(bountyListener, this);
        pm.registerEvents(bountyPosterManager, this);
        pm.registerEvents(fishingListener, this);
        pm.registerEvents(afkZoneListener, this);
        pm.registerEvents(sellWandListener, this);
        pm.registerEvents(rpgListener, this);
        pm.registerEvents(jobsListener, this);
    }

    /*
     * Registers all Paper Brigadier commands and aliases via LifecycleEvents.COMMANDS.
     */
    private void registerCommands() {
        AutoBroadcastCommands autoBcCmd = new AutoBroadcastCommands(this);
        EconomyCommands.EcoCmd ecoCmd = new EconomyCommands.EcoCmd(this);
        ShopBoostCommands shopBoostCmd = new ShopBoostCommands(this);
        HomeCommands.HomeLimitCmd homeLimitCmd = new HomeCommands.HomeLimitCmd(this);
        ShopCommands shopCmds = new ShopCommands(this);
        SessionCommands sessionCmds = new SessionCommands(this);
        CoreUtilityCommands coreCmds = new CoreUtilityCommands(this);
        SurvivalUtilityCommands survivalCmds = new SurvivalUtilityCommands(this);
        GuildCommands guildCmds = new GuildCommands(this);
        HellnahAdminCommand adminCmd = new HellnahAdminCommand(this, autoBcCmd, ecoCmd, shopBoostCmd, homeLimitCmd);

        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            Commands reg = event.registrar();

            reg.register("hellnah", "HellnahCore administrative command", List.of("hn", "hellnahcore"), adminCmd);
            reg.register("hnchatview", "Internal read-only interactive chat preview viewer", interactiveChatManager.createViewCommand());
            reg.register("language", "Select your personal language", List.of("lang", "bahasa"), new LanguageCommand(this));
            reg.register("scoreboard", "Customize or toggle personal sidebar scoreboard", List.of("sb"), new ScoreboardCommand(this));
            reg.register("settings", "Open personal Survival settings hub", List.of("setting"), new SettingsCommand(this));
            reg.register("guild", "Manage your Survival Guild", List.of("g"), guildCmds.guildCommand());
            reg.register("gc", "Send or toggle Guild chat", List.of("guildchat"), guildCmds.guildChatCommand());
            reg.register("level", "View personal Survival Level and Top Levels", List.of("lv"), new LevelCommand(this));
            reg.register("quest", "Open Daily Quest Board (6 daily quests)", List.of("quests"), new QuestCommand(this));
            reg.register("daily", "Open Monthly Daily Rewards calendar", List.of("absen", "dailyreward", "reward"), new DailyRewardCommand(this));
            reg.register("ranked", "Open PvP Ranked and Guild Ranked Hub", new RankedCommand(this));
            reg.register("portal", "Manage Custom Portals (Admin)", new PortalCommand(this, portalManager));
            reg.register("bounty", "View, place, or track player bounties", List.of("bounties"), new BountyCommand(this, bountyManager, bountyDialogMenu));
            reg.register("fish", "Open Custom Fishing Hub, Fish Market, and Tournament standings", List.of("fishing"), new FishingCommand(this, fishingManager, fishingDialogMenu));
            reg.register("skills", "Open RPG Skills & Stats menu", List.of("skill", "stats"), new RpgSkillsCommand(this, rpgSkillsDialogMenu));
            reg.register("jobs", "Open Jobs & Professions menu", List.of("job"), new JobsCommand(this, jobsManager, jobsDialogMenu));
            reg.register("leaderboard", "View server leaderboards", List.of("lb", "top", "baltop"),
                    new LeaderboardCommand(this, LeaderboardManager.Category.MONEY));

            reg.register("tpa", "Request to teleport to a player", new TeleportCommands.TpaCmd(this, TeleportManager.RequestType.NORMAL));
            reg.register("tpahere", "Request a player to teleport to you", new TeleportCommands.TpaCmd(this, TeleportManager.RequestType.HERE));
            reg.register("tpaccept", "Accept pending teleport request", List.of("tpyes"), new TeleportCommands.TpAcceptCmd(this));
            reg.register("tpdeny", "Deny pending teleport request", List.of("tpno"), new TeleportCommands.TpDenyCmd(this));
            reg.register("tptoggle", "Toggle incoming teleport requests", new TeleportCommands.TpToggleCmd(this));
            reg.register("spawn", "Teleport to server spawn", new TeleportCommands.SpawnCmd(this));
            reg.register("setspawn", "Set server spawn point", new TeleportCommands.SetSpawnCmd(this));
            reg.register("back", "Return to your last death location", new TeleportCommands.BackCmd(this));

            reg.register("msg", "Send a private message", List.of("tell", "w", "whisper"), new PrivateMessageCommands.MsgCmd(this));
            reg.register("reply", "Reply to the last private message", List.of("r"), new PrivateMessageCommands.ReplyCmd(this));
            reg.register("msgtoggle", "Toggle incoming private messages", new PrivateMessageCommands.MsgToggleCmd(this));
            reg.register("socialspy", "Monitor private messages (Staff)", new PrivateMessageCommands.SocialSpyCmd(this));
            reg.register("sc", "Staff chat channel", List.of("staffchat"), new PrivateMessageCommands.StaffChatCmd(this));

            reg.register("broadcast", "Broadcast a chat announcement", List.of("bc"), new BroadcastCommands.BroadcastCmd(this));
            reg.register("broadcasttitle", "Broadcast a screen title and subtitle", List.of("bctitle"), new BroadcastCommands.BroadcastTitleCmd(this));
            reg.register("autobc", "Manage scheduled auto-broadcasts", List.of("ab", "autobroadcast"), autoBcCmd);

            reg.register("home", "Open Home Dialog or teleport to a home", List.of("homes"), new HomeCommands.HomeCmd(this));
            reg.register("sethome", "Save a survival home", new HomeCommands.SetHomeCmd(this));
            reg.register("delhome", "Delete a saved survival home", new HomeCommands.DelHomeCmd(this));
            reg.register("homelimit", "View or manage dynamic extra home slots", homeLimitCmd);

            reg.register("warp", "Open Server Warps Dialog or teleport to a warp", List.of("warps"), new WarpCommands(this));
            reg.register("rtp", "Randomly teleport across survival dimensions", List.of("wild"), new RtpCommands(this));

            reg.register("balance", "Check currency balances", List.of("bal", "money"), new EconomyCommands.BalanceCmd(this));
            reg.register("pay", "Transfer currency to another player", new EconomyCommands.PayCmd(this));
            reg.register("eco", "Manage player currency balances", ecoCmd);

            reg.register("shop", "Open the Survival Shop", List.of("market"), shopCmds.shopCommand());
            reg.register("sell", "Sell items from your inventory", shopCmds.sellCommand());
            reg.register("sellhand", "Sell the item held in your main hand", shopCmds.sellHandCommand());
            reg.register("worth", "Check item worth or toggle live worth lore", shopCmds.worthCommand());
            reg.register("shopboost", "Check or manage Shop Sell Boosts", List.of("sellboost"), shopBoostCmd);

            reg.register("pvp", "Toggle personal PvP status", new CombatCommands(this));
            reg.register("vanish", "Toggle staff vanish visibility", List.of("v"), sessionCmds.vanishCommand());
            reg.register("seen", "Check when a player was last online", sessionCmds.seenCommand());
            reg.register("orecheck", "Inspect player session mined ores (Staff)", oreAnnouncerManager.oreCheckCommand());
            reg.register("oretoggle", "Toggle Anti-Xray ore alerts (Staff)", oreAnnouncerManager.oreToggleCommand());

            reg.register("gm", "Change gamemode", List.of("gamemode"), coreCmds.gamemodeCommand());
            reg.register("gmc", "Switch to Creative mode", coreCmds.fixedGamemodeCommand(GameMode.CREATIVE));
            reg.register("gms", "Switch to Survival mode", coreCmds.fixedGamemodeCommand(GameMode.SURVIVAL));
            reg.register("gmsp", "Switch to Spectator mode", coreCmds.fixedGamemodeCommand(GameMode.SPECTATOR));
            reg.register("gma", "Switch to Adventure mode", coreCmds.fixedGamemodeCommand(GameMode.ADVENTURE));
            reg.register("fly", "Toggle timed or unlimited flight", coreCmds.flyCommand());
            reg.register("speed", "Adjust walk or fly speed", coreCmds.speedCommand());
            reg.register("feed", "Restore hunger", coreCmds.feedCommand());
            reg.register("heal", "Restore health and hunger", coreCmds.healCommand());
            reg.register("afk", "Toggle AFK status", coreCmds.afkCommand());
            reg.register("craft", "Open portable crafting table", List.of("wb", "workbench"), coreCmds.craftCommand());
            reg.register("ec", "Open portable ender chest", List.of("enderchest"), coreCmds.enderChestCommand());
            reg.register("redeem", "Redeem a gift code via Dialog or instant code", coreCmds.redeemCommand());
            reg.register("kill", "Kill yourself or a target player", coreCmds.killCommand());
            reg.register("killall", "Remove mobs or entities by category or EntityType", coreCmds.killAllCommand());

            reg.register("sit", "Sit on any block", survivalCmds.sitCommand());
            reg.register("lay", "Lay down on any block", survivalCmds.layCommand());
            reg.register("legsup", "Lounge with legs up on any block", survivalCmds.legsUpCommand());
            reg.register("bellyflop", "Bellyflop flat on any block", survivalCmds.bellyflopCommand());
            reg.register("spin", "Spin around in place", survivalCmds.spinCommand());
            reg.register("crawl", "Crawl on the ground", survivalCmds.crawlCommand());
            reg.register("mail", "Send or read offline player mail", survivalCmds.mailCommand());
            reg.register("kit", "Open Kits Dialog or claim a survival kit", List.of("kits"), survivalCmds.kitCommand());
            reg.register("clearlag", "Check ClearLag timer or sweep now", survivalCmds.clearLagCommand());
            reg.register("update", "View server changelog updates", List.of("changelog"), survivalCmds.updateCommand());
        });
    }

    /*
     * Registers the HellnahCore PlaceholderAPI expansion if PlaceholderAPI is installed.
     */
    private void registerPlaceholderExpansion() {
        if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            try {
                this.placeholderAPIHook = new PlaceholderAPIHook(this);
                this.placeholderAPIHook.register();
                getLogger().info("Registered PlaceholderAPI expansion (%hellnah_*%).");
            } catch (Throwable ex) {
                getLogger().log(Level.WARNING, "PlaceholderAPI expansion registration failed: {0}", ex.getMessage());
            }
        }
    }

    /*
     * Returns the central configuration manager.
     */
    public @NotNull ConfigManager getConfigManager() {
        return configManager;
    }

    /*
     * Returns the LuckPerms group permission resolver.
     */
    public @NotNull GroupPermissionService getPermissionService() {
        return permissionService;
    }

    /*
     * Returns the Vault economy/chat soft-depend hook.
     */
    public @NotNull VaultHook getVaultHook() {
        return vaultHook;
    }

    /*
     * Returns the asynchronous HikariCP database manager.
     */
    public @NotNull DatabaseManager getDatabaseManager() {
        return databaseManager;
    }

    /*
     * Returns the per-player data cache manager.
     */
    public @NotNull PlayerDataManager getPlayerDataManager() {
        return playerDataManager;
    }

    /*
     * Returns the 2-language localization manager.
     */
    public @NotNull LanguageManager getLanguageManager() {
        return languageManager;
    }

    /*
     * Returns the language selection Dialog/Form menu.
     */
    public @NotNull LanguageDialogMenu getLanguageDialogMenu() {
        return languageDialogMenu;
    }

    /*
     * Returns the unified Hellnah chat message dispatcher.
     */
    public @NotNull MessageService getMessageService() {
        return messageService;
    }

    /*
     * Returns the public chat formatting manager.
     */
    public @NotNull ChatFormatManager getChatFormatManager() {
        return chatFormatManager;
    }

    /*
     * Returns the private messaging, reply, SocialSpy, and StaffChat manager.
     */
    public @NotNull PrivateMessageManager getPrivateMessageManager() {
        return privateMessageManager;
    }

    /*
     * Returns the chat and title broadcast manager.
     */
    public @NotNull BroadcastManager getBroadcastManager() {
        return broadcastManager;
    }

    /*
     * Returns the live-editable auto-broadcast scheduler.
     */
    public @NotNull AutoBroadcastManager getAutoBroadcastManager() {
        return autoBroadcastManager;
    }

    /*
     * Returns the personal toggleable scoreboard manager.
     */
    public @NotNull ScoreboardManager getScoreboardManager() {
        return scoreboardManager;
    }

    /*
     * Returns the personal scoreboard customization Dialog/Form presenter.
     */
    public @NotNull ScoreboardDialogMenu getScoreboardDialogMenu() {
        return scoreboardDialogMenu;
    }

    /*
     * Returns the Survival Guild manager.
     */
    public @NotNull GuildManager getGuildManager() {
        return guildManager;
    }

    /*
     * Returns the Survival Guild Dialog/Form presenter.
     */
    public @NotNull GuildDialogMenu getGuildDialogMenu() {
        return guildDialogMenu;
    }

    /*
     * Returns the /settings hub Dialog/Form presenter.
     */
    public @NotNull SettingsDialogMenu getSettingsDialogMenu() {
        return settingsDialogMenu;
    }

    /*
     * Returns the Player Level progression manager.
     */
    public @NotNull LevelManager getLevelManager() {
        return levelManager;
    }

    /*
     * Returns the /level Dialog/Form presenter.
     */
    public @NotNull LevelDialogMenu getLevelDialogMenu() {
        return levelDialogMenu;
    }

    /*
     * Returns the 150-quest Daily Quest manager.
     */
    public @NotNull QuestManager getQuestManager() {
        return questManager;
    }

    /*
     * Returns the /quest Dialog/Form presenter.
     */
    public @NotNull QuestDialogMenu getQuestDialogMenu() {
        return questDialogMenu;
    }

    /*
     * Returns the automated PvP Ranked and Guild Ranked manager.
     */
    public @NotNull RankedManager getRankedManager() {
        return rankedManager;
    }

    /*
     * Returns the /ranked Dialog/Form presenter.
     */
    public @NotNull RankedDialogMenu getRankedDialogMenu() {
        return rankedDialogMenu;
    }

    /*
     * Returns the unified Tablist and Overhead Nametag manager.
     */
    public @NotNull TabNametagManager getTabNametagManager() {
        return tabNametagManager;
    }

    /*
     * Returns the multi-currency economy engine.
     */
    public @NotNull EconomyManager getEconomyManager() {
        return economyManager;
    }

    /*
     * Returns the 3-category Survival leaderboard manager.
     */
    public @NotNull LeaderboardManager getLeaderboardManager() {
        return leaderboardManager;
    }

    /*
     * Returns the server spawn persistence manager.
     */
    public @NotNull SpawnManager getSpawnManager() {
        return spawnManager;
    }

    /*
     * Returns the TPA, warmup, and death /back manager.
     */
    public @NotNull TeleportManager getTeleportManager() {
        return teleportManager;
    }

    /*
     * Returns the player home persistence and quota manager.
     */
    public @NotNull HomeManager getHomeManager() {
        return homeManager;
    }

    /*
     * Returns the Home Native Dialog / Bedrock Form menu.
     */
    public @NotNull HomeDialogMenu getHomeDialogMenu() {
        return homeDialogMenu;
    }

    /*
     * Returns the server warp manager.
     */
    public @NotNull WarpManager getWarpManager() {
        return warpManager;
    }

    /*
     * Returns the Server Warps Dialog / Bedrock Form menu.
     */
    public @NotNull WarpDialogMenu getWarpDialogMenu() {
        return warpDialogMenu;
    }

    /*
     * Returns the 3-world RTP manager with Nether/End lock controls.
     */
    public @NotNull RtpManager getRtpManager() {
        return rtpManager;
    }

    /*
     * Returns the RTP dimension selector Dialog / Bedrock Form menu.
     */
    public @NotNull RtpDialogMenu getRtpDialogMenu() {
        return rtpDialogMenu;
    }

    /*
     * Returns the additive Server + Personal Shop Boost manager.
     */
    public @NotNull ShopBoostManager getShopBoostManager() {
        return shopBoostManager;
    }

    /*
     * Returns the Survival Shop catalog and transaction manager.
     */
    public @NotNull ShopManager getShopManager() {
        return shopManager;
    }

    /*
     * Returns the Survival Shop Dialog / Bedrock Form menu.
     */
    public @NotNull ShopDialogMenu getShopDialogMenu() {
        return shopDialogMenu;
    }

    /*
     * Returns the PacketEvents 2.15.1 live worth lore manager.
     */
    public @NotNull WorthDisplayManager getWorthDisplayManager() {
        return worthDisplayManager;
    }

    /*
     * Returns the PvP combat tag and /pvp manager.
     */
    public @NotNull CombatTagManager getCombatTagManager() {
        return combatTagManager;
    }

    /*
     * Returns the staff vanish manager.
     */
    public @NotNull VanishManager getVanishManager() {
        return vanishManager;
    }

    /*
     * Returns the /seen session tracker.
     */
    public @NotNull SeenManager getSeenManager() {
        return seenManager;
    }

    /*
     * Returns the whitelist command protection listener.
     */
    public @NotNull CommandProtectionListener getCommandProtectionListener() {
        return commandProtectionListener;
    }

    /*
     * Returns the Overworld + Nether Anti-Xray ore alert manager.
     */
    public @NotNull OreAnnouncerManager getOreAnnouncerManager() {
        return oreAnnouncerManager;
    }

    /*
     * Returns the customizable Join & Leave message manager.
     */
    public @NotNull JoinLeaveManager getJoinLeaveManager() {
        return joinLeaveManager;
    }

    /*
     * Returns the GSit-style /sit, /lay, and /crawl manager.
     */
    public @NotNull SitManager getSitManager() {
        return sitManager;
    }

    /*
     * Returns the asynchronous offline mail manager.
     */
    public @NotNull MailManager getMailManager() {
        return mailManager;
    }

    /*
     * Returns the survival kit manager.
     */
    public @NotNull KitManager getKitManager() {
        return kitManager;
    }

    /*
     * Returns the Smart ClearLag sweep manager.
     */
    public @NotNull ClearLagManager getClearLagManager() {
        return clearLagManager;
    }

    /*
     * Returns the native changelog dialog and live editor manager.
     */
    public @NotNull ChangelogManager getChangelogManager() {
        return changelogManager;
    }

    /*
     * Returns the timed and unlimited /fly manager.
     */
    public @NotNull FlyManager getFlyManager() {
        return flyManager;
    }

    /*
     * Returns the /afk status manager.
     */
    public @NotNull AfkManager getAfkManager() {
        return afkManager;
    }

    /*
     * Returns the anti-cheat redeem code engine.
     */
    public @NotNull RedeemManager getRedeemManager() {
        return redeemManager;
    }

    /*
     * Returns the Redeem Code Dialog / Bedrock Form presenter.
     */
    public @NotNull RedeemDialogMenu getRedeemDialogMenu() {
        return redeemDialogMenu;
    }

    /*
     * Returns the Monthly Daily Rewards and consecutive login streak manager.
     */
    public @NotNull DailyRewardManager getDailyRewardManager() {
        return dailyRewardManager;
    }

    /*
     * Returns the Monthly Daily Rewards Dialog / Bedrock Form presenter.
     */
    public @NotNull DailyRewardDialogMenu getDailyRewardDialogMenu() {
        return dailyRewardDialogMenu;
    }

    /*
     * Returns the Weapon Upgrade & Blacksmith Custom Enchantment manager.
     */
    public @NotNull CustomEnchantManager getCustomEnchantManager() {
        return customEnchantManager;
    }

    /*
     * Returns the Blacksmith Dialog & Bedrock Cumulus UI presenter.
     */
    public @NotNull EnchantDialogMenu getEnchantDialogMenu() {
        return enchantDialogMenu;
    }

    /*
     * Returns the PacketEvents 2.15.1 virtual Enchantment & Upgrade tooltip manager.
     */
    public @NotNull EnchantTooltipManager getEnchantTooltipManager() {
        return enchantTooltipManager;
    }

    /*
     * Returns the external PlayerPoints MySQL bridge used for cross-server hn-saldo synchronization.
     */
    public @NotNull PlayerPointsBridge getPlayerPointsBridge() {
        return playerPointsBridge;
    }

    /*
     * Returns the InteractiveChatManager handling mentions, chat placeholders, and read-only previews.
     */
    public @NotNull InteractiveChatManager getInteractiveChatManager() {
        return interactiveChatManager;
    }

    /*
     * Returns the Custom Portal manager.
     */
    public @NotNull PortalManager getPortalManager() {
        return portalManager;
    }

    /*
     * Returns the Survival Bounty & Bounty Tracker manager.
     */
    public @NotNull BountyManager getBountyManager() {
        return bountyManager;
    }

    /*
     * Returns the Bounty Wanted Poster manager.
     */
    public @NotNull BountyPosterManager getBountyPosterManager() {
        return bountyPosterManager;
    }

    /*
     * Returns the Custom Fishing, Fish Market, and Spawn Tournament manager.
     */
    public @NotNull FishingManager getFishingManager() {
        return fishingManager;
    }

    /*
     * Returns the Fishing Dialog UI presenter.
     */
    public @NotNull FishingDialogMenu getFishingDialogMenu() {
        return fishingDialogMenu;
    }

    /*
     * Returns the AFK Zone manager.
     */
    public @NotNull AfkZoneManager getAfkZoneManager() {
        return afkZoneManager;
    }

    /*
     * Returns the Sell Wand manager.
     */
    public @NotNull SellWandManager getSellWandManager() {
        return sellWandManager;
    }

    /*
     * Returns the Full RPG Skills & Stats manager.
     */
    public @NotNull RpgSkillManager getRpgSkillManager() {
        return rpgSkillManager;
    }

    /*
     * Returns the Leveled RPG Mobs manager.
     */
    public @NotNull RpgMobManager getRpgMobManager() {
        return rpgMobManager;
    }

    /*
     * Returns the Jobs & Professions manager.
     */
    public @NotNull JobsManager getJobsManager() {
        return jobsManager;
    }
}
