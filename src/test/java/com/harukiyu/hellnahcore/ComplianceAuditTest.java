package com.harukiyu.hellnahcore;

import com.harukiyu.hellnahcore.daily.DailyRewardManager;
import com.harukiyu.hellnahcore.daily.PlayerDailyData;
import com.harukiyu.hellnahcore.economy.PlayerPointsBridge;
import com.harukiyu.hellnahcore.enchant.CustomEnchantData;
import com.harukiyu.hellnahcore.enchant.CustomEnchantManager;
import com.harukiyu.hellnahcore.enchant.CustomEnchantType;
import com.harukiyu.hellnahcore.enchant.EnchantGroup;
import com.harukiyu.hellnahcore.enchant.EnchantTargetCategory;
import com.harukiyu.hellnahcore.guild.Guild;
import com.harukiyu.hellnahcore.hook.BedrockColorUtil;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.permission.RankGroup;
import com.harukiyu.hellnahcore.ranked.RankedDivision;
import com.harukiyu.hellnahcore.shop.ShopBoostManager;
import com.harukiyu.hellnahcore.util.TextUtil;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/*
 * Automated compliance and regression test suite enforcing HellnahCore SOP standards:
 * localization parity, chat prefix rules, Bedrock 7+1 form safety, additive shop boost math,
 * YAML resource integrity, and multi-line comment formatting standards.
 */
public final class ComplianceAuditTest {

    private static final Path RESOURCES_DIR = Path.of("src", "main", "resources");
    private static final Path JAVA_SRC_DIR = Path.of("src", "main", "java");

    /*
     * Verifies 100% key parity between languages/id_ID.yml and languages/en_US.yml,
     * plus Hellnah chat prefix, clean dialog rules, and Bedrock chat link safety.
     */
    @Test
    void auditLocalizationParityAndCompliance() {
        YamlConfiguration idYaml = YamlConfiguration.loadConfiguration(RESOURCES_DIR.resolve("languages/id_ID.yml").toFile());
        YamlConfiguration enYaml = YamlConfiguration.loadConfiguration(RESOURCES_DIR.resolve("languages/en_US.yml").toFile());

        Set<String> idKeys = idYaml.getKeys(true);
        Set<String> enKeys = enYaml.getKeys(true);
        assertEquals(idKeys, enKeys, "id_ID.yml and en_US.yml must have identical key trees!");

        for (YamlConfiguration yaml : List.of(idYaml, enYaml)) {
            for (String key : yaml.getKeys(true)) {
                if (!yaml.isString(key)) {
                    continue;
                }
                String value = Objects.requireNonNullElse(yaml.getString(key), "");
                boolean isFragment = key.startsWith("dialog.")
                        || key.startsWith("guild.role_")
                        || key.startsWith("scoreboard.value_")
                        || key.equals("guild.friendly_fire_blocked")
                        || key.equals("guild.ally_fire_blocked")
                        || key.equals("lang.active_tag");
                if (isFragment) {
                    assertFalse(value.contains("HELLNAH"), "UI/fragment key must not contain HELLNAH prefix: " + key);
                    assertFalse(value.contains("│"), "UI/fragment key must not contain vertical bar │: " + key);
                } else if (!key.startsWith("language.")) {
                    String[] lines = value.split("<newline>");
                    for (String line : lines) {
                        assertTrue(line.startsWith(MessageService.PREFIX),
                                "Chat key line must start with Hellnah prefix (" + key + "): " + line);
                    }
                }
                String lowerVal = value.toLowerCase();
                assertFalse(lowerVal.contains("hubungi admin")
                                || lowerVal.contains("unlock admin")
                                || lowerVal.contains("oleh admin")
                                || lowerVal.contains("contact an admin")
                                || lowerVal.contains("require admin unlock")
                                || lowerVal.contains("unlocked by an admin"),
                        "Locked feature message must use formal wording without admin reference (" + key + "): " + value);
                if (key.endsWith("_bedrock")) {
                    assertFalse(lowerVal.contains("<click:"), "Bedrock key must not contain click tag: " + key);
                    assertFalse(lowerVal.contains("klik di sini") || lowerVal.contains("click to"),
                            "Bedrock key must not reference clickable text: " + key);
                }
            }
        }
    }

    /*
     * Verifies the 7+1 Bedrock Form Standards and Mojangles glyph safety.
     */
    @Test
    void auditBedrockColorUtilStandards() {
        String btn = BedrockColorUtil.sanitizeButtonText("<bold><#ff2a2a>★ Teleport ▶</bold>");
        assertTrue(btn.startsWith("§0"), "Bedrock button must start with §0: " + btn);
        assertFalse(btn.contains("§l"), "Bedrock button must never contain bold §l: " + btn);
        assertFalse(btn.contains("★") || btn.contains("▶"), "Bedrock button must strip decorative symbols: " + btn);

        String title = BedrockColorUtil.sanitizeTitleText("<bold><yellow>⚡ Hellnah Shop │ Menu</yellow></bold>");
        assertTrue(title.startsWith("§0"), "Bedrock title must start with §0: " + title);
        assertFalse(title.contains("§l"), "Bedrock title must never contain bold §l: " + title);
        assertFalse(title.contains("⚡") || title.contains("│"), "Bedrock title must strip decorative symbols: " + title);

        String chatMapped = BedrockColorUtil.cleanBedrockSymbols("HELLNAH ▷ Welcome!");
        assertTrue(chatMapped.contains("»") && !chatMapped.contains("▷"),
                "Bedrock chat must map ▷ to Mojangles-safe »: " + chatMapped);
    }

    /*
     * Verifies additive Shop Boost stacking: Server 2.0x + Player 1.5x = 2.5x.
     */
    @Test
    void auditAdditiveShopBoostFormula() {
        assertEquals(2.5, ShopBoostManager.computeEffectiveMultiplier(2.0, 1.5, 5.0), 0.001);
        assertEquals(2.0, ShopBoostManager.computeEffectiveMultiplier(2.0, 1.0, 5.0), 0.001);
        assertEquals(1.5, ShopBoostManager.computeEffectiveMultiplier(1.0, 1.5, 5.0), 0.001);
        assertEquals(1.0, ShopBoostManager.computeEffectiveMultiplier(1.0, 1.0, 5.0), 0.001);
        assertEquals(5.0, ShopBoostManager.computeEffectiveMultiplier(4.0, 3.0, 5.0), 0.001);
    }

    /*
     * Verifies quoted command argument tokenization (createwarp) and duration parsing.
     */
    @Test
    void auditTextUtilParsers() {
        List<String> tokens = TextUtil.tokenizeQuoted(
                new String[]{"pvp", "DIAMOND_SWORD", "\"Arena", "PvP\"", "Bertarung", "bebas"});
        assertEquals(List.of("pvp", "DIAMOND_SWORD", "Arena PvP", "Bertarung", "bebas"), tokens);

        assertEquals(1800L, TextUtil.parseDurationSeconds("30m"));
        assertEquals(5400L, TextUtil.parseDurationSeconds("1h30m"));
        assertEquals(172800L, TextUtil.parseDurationSeconds("2d"));
        assertEquals(0L, TextUtil.parseDurationSeconds("0"));
        assertEquals(-1L, TextUtil.parseDurationSeconds("invalid"));
        assertEquals("ꜱᴜʀᴠɪᴠᴀʟ ᴍɪx", TextUtil.toSmallCaps("Survival Mix"));
        assertEquals("OWNER", TextUtil.fromSmallCaps("ᴏᴡɴᴇʀ"));
        assertTrue(RankGroup.OWNER.getBedrockPrefix().contains("OWNER"));
        net.kyori.adventure.text.Component clickable = net.kyori.adventure.text.Component.text("Harukiyu: Hello")
                .clickEvent(net.kyori.adventure.text.event.ClickEvent.suggestCommand("/msg Harukiyu "));
        net.kyori.adventure.text.Component converted = TextUtil.toSmallCapsComponent(clickable);
        assertEquals("ʜᴀʀᴜᴋɪʏᴜ: ʜᴇʟʟᴏ", TextUtil.plain(converted));
        assertEquals(net.kyori.adventure.text.event.ClickEvent.suggestCommand("/msg Harukiyu "), converted.clickEvent());
        assertEquals("OWNER Harukiyu » Hello", TextUtil.plain(
                BedrockColorUtil.sanitizeChatComponentForBedrock(
                        net.kyori.adventure.text.Component.text("ᴏᴡɴᴇʀ Harukiyu ▷ Hello"))));
    }

    /*
     * Verifies scoreboard.yml, chat.yml, and tab-nametag.yml have been removed in favor of hardcoded visuals.
     */
    @Test
    void auditHardcodedVisualYamlsRemoved() {
        assertFalse(Files.exists(RESOURCES_DIR.resolve("scoreboard.yml")),
                "scoreboard.yml must not exist when using hardcoded Survival Mix scoreboard!");
        assertFalse(Files.exists(RESOURCES_DIR.resolve("chat.yml")),
                "chat.yml must not exist when using hardcoded chat formatting!");
        assertFalse(Files.exists(RESOURCES_DIR.resolve("tab-nametag.yml")),
                "tab-nametag.yml must not exist when using hardcoded tab and nametag visuals!");
    }

    /*
     * Verifies 150 bilingual Daily Quests exist in quests.yml without 'taruhan' wording,
     * Guild slot scaling (16 default, +1 per 3 levels, max 25), and Ranked division mapping.
     */
    @Test
    void auditQuestCatalogGuildScalingAndRankedDivisions() throws IOException {
        Path questsPath = RESOURCES_DIR.resolve("quests.yml");
        String rawQuests = Files.readString(questsPath, StandardCharsets.UTF_8).toLowerCase();
        assertFalse(rawQuests.contains("taruhan"), "quests.yml must replace 'taruhan' with natural block wording!");

        YamlConfiguration qYaml = YamlConfiguration.loadConfiguration(questsPath.toFile());
        ConfigurationSection questsSec = qYaml.getConfigurationSection("quests");
        assertNotNull(questsSec, "quests.yml must contain a 'quests' root section!");
        Set<String> questIds = Objects.requireNonNull(questsSec).getKeys(false);
        assertEquals(150, questIds.size(), "quests.yml must contain exactly 150 daily quests!");
        for (String qid : questIds) {
            assertFalse(Objects.requireNonNullElse(qYaml.getString("quests." + qid + ".description-en"), "").isBlank(),
                    "Missing English description for " + qid);
            assertFalse(Objects.requireNonNullElse(qYaml.getString("quests." + qid + ".description-id"), "").isBlank(),
                    "Missing Indonesian description for " + qid);
        }

        Guild g = new Guild(java.util.UUID.randomUUID(), "TestGuild", "TST", java.util.UUID.randomUUID(), "Leader",
                1, 0, 0, 0, 0, 0, null, 0, 64, 0, 0, 0, "", false, false, 0, 0);
        assertEquals(16, g.getBaseMaxMembers());
        g.setTier(4);
        assertEquals(17, g.getBaseMaxMembers());
        g.setTier(7);
        assertEquals(18, g.getBaseMaxMembers());
        g.setTier(99);
        assertEquals(25, g.getTier());
        assertEquals(24, g.getBaseMaxMembers());

        assertEquals(RankedDivision.BRONZE, RankedDivision.fromRp(1000));
        assertEquals(RankedDivision.GOLD, RankedDivision.fromRp(1350));
        assertEquals(RankedDivision.LEGEND, RankedDivision.fromRp(2700));
    }

    /*
     * Verifies dailyrewards.yml defines days 1..31 and milestones 5/10/15/20/25,
     * and enforces strict consecutive streak reset when a single calendar day is missed.
     */
    @Test
    void auditMonthlyDailyRewardsConfigAndStrictStreak() {
        YamlConfiguration dYaml = YamlConfiguration.loadConfiguration(RESOURCES_DIR.resolve("dailyrewards.yml").toFile());
        ConfigurationSection daysSec = dYaml.getConfigurationSection("days");
        ConfigurationSection msSec = dYaml.getConfigurationSection("milestones");
        assertNotNull(daysSec, "dailyrewards.yml must contain a 'days' section!");
        assertNotNull(msSec, "dailyrewards.yml must contain a 'milestones' section!");
        for (int day = 1; day <= 31; day++) {
            assertNotNull(Objects.requireNonNull(daysSec).getConfigurationSection(String.valueOf(day)),
                    "Missing daily reward definition for day " + day);
        }
        for (int milestone : DailyRewardManager.MILESTONE_DAYS) {
            assertNotNull(Objects.requireNonNull(msSec).getConfigurationSection(String.valueOf(milestone)),
                    "Missing milestone definition for " + milestone + " days");
        }

        PlayerDailyData data = new PlayerDailyData(java.util.UUID.randomUUID(), "2026-12");
        data.setCurrentStreak(5);
        data.setLastClaimDate("2026-12-14");
        assertEquals(5, DailyRewardManager.computeEffectiveStreak(data, java.time.LocalDate.of(2026, 12, 15)));
        assertEquals(0, DailyRewardManager.computeEffectiveStreak(data, java.time.LocalDate.of(2026, 12, 16)));
        data.addClaimedDay(14);
        data.addClaimedMilestone(5);
        data.ensureMonth("2027-01");
        assertTrue(data.getClaimedDays().isEmpty());
        assertTrue(data.getClaimedMilestones().isEmpty());
        assertEquals(0, data.getCurrentStreak());
    }

    /*
     * Verifies the full 24-rank hierarchy ordered from Level 1 (default) up to Level 24 (owner)
     * with pure MiniMessage prefixes (zero legacy ampersand color codes).
     */
    @Test
    void auditRankGroupHierarchyAndMiniMessagePrefixes() {
        RankGroup[] ranks = RankGroup.values();
        assertEquals(24, ranks.length, "Expected 24 configured RankGroup tiers!");
        assertEquals(RankGroup.DEFAULT, ranks[0]);
        assertEquals(1, RankGroup.DEFAULT.getTier());
        assertEquals(RankGroup.OWNER, ranks[ranks.length - 1]);
        assertEquals(24, RankGroup.OWNER.getTier());

        for (int i = 0; i < ranks.length; i++) {
            assertEquals(i + 1, ranks[i].getTier(), "Rank tiers must ascend monotonically: " + ranks[i].name());
            assertFalse(ranks[i].getPrefix().contains("&"),
                    "Rank prefix must use pure MiniMessage without legacy '&': " + ranks[i].name());
        }
    }

    /*
     * Verifies custom-enchants.yml upgrade steps (+1..+10), Blacksmith forge recipes,
     * unlocked enchantment quota limits (max 9 matching AdvancedEnchantments), and equipment targeting.
     */
    @Test
    void auditCustomEnchantsAndWeaponUpgradeRules() throws IOException {
        Path cfgPath = RESOURCES_DIR.resolve("custom-enchants.yml");
        assertTrue(Files.exists(cfgPath), "custom-enchants.yml must exist");
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(Files.newBufferedReader(cfgPath, StandardCharsets.UTF_8));
        assertTrue(cfg.getBoolean("enabled"), "custom-enchants.yml must be enabled by default");

        ConfigurationSection steps = cfg.getConfigurationSection("upgrade.steps");
        assertNotNull(steps, "Missing upgrade.steps section in custom-enchants.yml");
        for (int lvl = 1; lvl <= CustomEnchantData.MAX_UPGRADE_LEVEL; lvl++) {
            assertNotNull(Objects.requireNonNull(steps).getConfigurationSection(String.valueOf(lvl)),
                    "Missing upgrade step definition for +" + lvl);
        }

        ConfigurationSection tiers = cfg.getConfigurationSection("blacksmith.tiers");
        assertNotNull(tiers, "Missing blacksmith.tiers section in custom-enchants.yml");
        for (EnchantGroup group : EnchantGroup.values()) {
            assertNotNull(Objects.requireNonNull(tiers).getConfigurationSection(group.name()),
                    "Missing blacksmith tier config for " + group.name());
        }
        assertNotNull(cfg.getConfigurationSection("blacksmith.protection-charm"),
                "Missing blacksmith.protection-charm recipe config");

        assertEquals(0, CustomEnchantData.getUnlockedQuota(0));
        for (int lvl = 1; lvl <= 8; lvl++) {
            assertEquals(lvl, CustomEnchantData.getUnlockedQuota(lvl));
        }
        assertEquals(9, CustomEnchantData.getUnlockedQuota(9));
        assertEquals(9, CustomEnchantData.getUnlockedQuota(10));
        assertEquals(0, CustomEnchantData.getWeaponDamageBonusPercent(3));
        assertEquals(3, CustomEnchantData.getWeaponDamageBonusPercent(4));
        assertEquals(3, CustomEnchantData.getWeaponDamageBonusPercent(6));
        assertEquals(5, CustomEnchantData.getWeaponDamageBonusPercent(7));
        assertEquals(5, CustomEnchantData.getWeaponDamageBonusPercent(9));
        assertEquals(10, CustomEnchantData.getWeaponDamageBonusPercent(10));
        assertTrue(EnchantTargetCategory.isWeapon(Material.NETHERITE_SWORD));
        assertTrue(EnchantTargetCategory.isWeapon(Material.BOW));
        assertFalse(EnchantTargetCategory.isWeapon(Material.DIAMOND_CHESTPLATE));

        assertEquals(7, EnchantGroup.values().length, "Expected 7 MMORPG rarity tiers (Common -> Divine)");
        for (EnchantGroup group : EnchantGroup.values()) {
            assertNotNull(group.getFireworkColor(), "Missing Firework Star color for " + group.name());
            boolean hasAny = CustomEnchantType.values().stream().anyMatch(t -> t.getGroup() == group);
            assertTrue(hasAny, "Expected at least one enchantment in rarity " + group.name());
        }
        assertEquals(204, CustomEnchantType.values().size(), "Expected all 204 enchantments loaded from enchantments.yml");
        for (CustomEnchantType type : CustomEnchantType.values()) {
            assertFalse(type.getDescription(false).isBlank(), "Missing EN description for " + type.getId());
            assertFalse(type.getDescription(true).isBlank(), "Missing ID description for " + type.getId());
            assertNotNull(type.getLevelSpec(1), "Missing level 1 spec for " + type.getId());
        }
        assertEquals(EnchantGroup.DIVINE, Objects.requireNonNull(CustomEnchantType.fromId("phoenix")).getGroup());
        assertEquals(EnchantGroup.DIVINE, Objects.requireNonNull(CustomEnchantType.fromId("soulbound")).getGroup());
        assertEquals(EnchantGroup.DIVINE, Objects.requireNonNull(CustomEnchantType.fromId("chainlifesteal")).getGroup());
        assertEquals(EnchantGroup.MYTHIC, Objects.requireNonNull(CustomEnchantType.fromId("timber")).getGroup());
        assertEquals(EnchantGroup.MYTHIC, Objects.requireNonNull(CustomEnchantType.fromId("pickpocket")).getGroup());
        assertTrue(EnchantTargetCategory.isSword(Material.NETHERITE_SWORD));
        assertFalse(EnchantTargetCategory.isSword(Material.DIAMOND_PICKAXE));
        assertTrue(EnchantTargetCategory.isAxe(Material.DIAMOND_AXE));
        assertNotNull(CustomEnchantType.fromId("lifesteal"));
        assertNotNull(CustomEnchantType.fromId("trench"));
        assertNotNull(CustomEnchantType.fromId("auto_smelt"));
        assertNotNull(CustomEnchantType.fromId("autoreel"));
        assertEquals("III", CustomEnchantData.toRoman(3));
        assertTrue(CustomEnchantData.buildStarLine(5).contains("★★★★★"));
        assertEquals("Netherite Sword", CustomEnchantManager.formatMaterialDisplay(Material.NETHERITE_SWORD));

        YamlConfiguration ppConfig = YamlConfiguration.loadConfiguration(RESOURCES_DIR.resolve("playerpoints.yml").toFile());
        assertEquals("hn-saldo", ppConfig.getString("currency-id"));
        assertNotNull(ppConfig.getConfigurationSection("mysql"));
        assertTrue(ppConfig.getConfigurationSection("mysql").contains("host"));
        assertTrue(ppConfig.getConfigurationSection("mysql").contains("port"));
        assertTrue(ppConfig.getConfigurationSection("mysql").contains("database"));
        assertTrue(ppConfig.getConfigurationSection("mysql").contains("username"));
        assertTrue(ppConfig.getConfigurationSection("mysql").contains("password"));

        YamlConfiguration currenciesConfig = YamlConfiguration.loadConfiguration(RESOURCES_DIR.resolve("currencies.yml").toFile());
        assertNotNull(currenciesConfig.getConfigurationSection("currencies.hn-saldo"));
        assertEquals("1,500", PlayerPointsBridge.formatPoints(1500));
        assertEquals("1.5k", PlayerPointsBridge.formatShorthand(1500));
    }

    /*
     * Verifies every bundled YAML resource file parses cleanly without syntax errors.
     */
    @Test
    void auditAllBundledYamlFilesParseCleanly() throws IOException {
        try (Stream<Path> walk = Files.walk(RESOURCES_DIR)) {
            List<Path> ymls = walk.filter(p -> p.toString().endsWith(".yml")).toList();
            assertFalse(ymls.isEmpty(), "Expected bundled YAML resources to exist");
            for (Path yml : ymls) {
                YamlConfiguration loaded = new YamlConfiguration();
                String content = Files.readString(yml, StandardCharsets.UTF_8);
                try {
                    loaded.loadFromString(content);
                } catch (InvalidConfigurationException ex) {
                    throw new AssertionError("Failed to parse YAML resource: " + yml + " -> " + ex.getMessage(), ex);
                }
            }
        }
    }

    /*
     * Verifies all Java source files strictly use multi-line block comments above declarations
     * and contain zero trailing single-line double-slash comments.
     */
    @Test
    void auditNoInlineDoubleSlashCommentsInMainSources() throws IOException {
        try (Stream<Path> walk = Files.walk(JAVA_SRC_DIR)) {
            List<Path> javaFiles = walk.filter(p -> p.toString().endsWith(".java")).toList();
            assertFalse(javaFiles.isEmpty(), "Expected Java source files to exist");
            for (Path javaFile : javaFiles) {
                List<String> lines = Files.readAllLines(javaFile, StandardCharsets.UTF_8);
                for (int i = 0; i < lines.size(); i++) {
                    String stripped = stripQuotedStrings(lines.get(i));
                    assertFalse(stripped.contains("//"),
                            "Disallowed inline '//' comment in " + javaFile + " at line " + (i + 1) + ": " + lines.get(i));
                }
            }
        }
    }

    /*
     * Strips double-quoted string literals from a line before checking for '//' comments.
     */
    private static String stripQuotedStrings(String line) {
        StringBuilder sb = new StringBuilder();
        boolean inQuote = false;
        boolean escaped = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (escaped) {
                escaped = false;
                continue;
            }
            if (c == '\\' && inQuote) {
                escaped = true;
                continue;
            }
            if (c == '"') {
                inQuote = !inQuote;
                continue;
            }
            if (!inQuote) {
                sb.append(c);
            }
        }
        return sb.toString();
    }
}
