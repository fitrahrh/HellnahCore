package com.harukiyu.hellnahcore;

import com.harukiyu.hellnahcore.hook.BedrockColorUtil;
import com.harukiyu.hellnahcore.message.MessageService;
import com.harukiyu.hellnahcore.permission.RankGroup;
import com.harukiyu.hellnahcore.shop.ShopBoostManager;
import com.harukiyu.hellnahcore.util.TextUtil;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
                String value = yaml.getString(key, "");
                if (key.startsWith("dialog.")) {
                    assertFalse(value.contains("HELLNAH"), "Dialog key must not contain HELLNAH prefix: " + key);
                    assertFalse(value.contains("│"), "Dialog key must not contain vertical bar │: " + key);
                } else if (!key.startsWith("language.") && !key.equals("lang.active_tag")) {
                    String[] lines = value.split("<newline>");
                    for (String line : lines) {
                        assertTrue(line.startsWith(MessageService.PREFIX),
                                "Chat key line must start with Hellnah prefix (" + key + "): " + line);
                    }
                }
                if (key.endsWith("_bedrock")) {
                    String lower = value.toLowerCase();
                    assertFalse(lower.contains("<click:"), "Bedrock key must not contain click tag: " + key);
                    assertFalse(lower.contains("klik di sini") || lower.contains("click to"),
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
    }

    /*
     * Verifies RankGroup contains strictly the 4 default ranks: default, helper, admin, owner.
     */
    @Test
    void auditDefaultRankGroupHierarchy() {
        Set<String> names = java.util.Arrays.stream(RankGroup.values())
                .map(RankGroup::getGroupName)
                .collect(java.util.stream.Collectors.toSet());
        assertEquals(Set.of("default", "helper", "admin", "owner"), names);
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
                } catch (Exception ex) {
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
