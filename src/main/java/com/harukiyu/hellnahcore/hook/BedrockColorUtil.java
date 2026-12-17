package com.harukiyu.hellnahcore.hook;

import com.harukiyu.hellnahcore.util.TextUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextReplacementConfig;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Material;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/*
 * Enforces the 7+1 Bedrock Form Standards, Mojangles bitmap font safety
 * (including mapping the Hellnah prefix triangle ▷ to Mojangles-safe »),
 * and 1.21 GitHub texture asset URL resolution.
 */
public final class BedrockColorUtil {

    private static final String TEXTURE_BASE = "https://raw.githubusercontent.com/fitrahrh/minecraft-textures/refs/heads/main/1-21/textures/";

    private static final LegacyComponentSerializer LEGACY_HEX = LegacyComponentSerializer.builder()
            .character('§')
            .hexColors()
            .useUnusualXRepeatedCharacterHexFormat()
            .build();

    private static final int[][] STD_RGB = {
            {0x00, 0x00, 0x00},
            {0x00, 0x00, 0xAA},
            {0x00, 0xAA, 0x00},
            {0x00, 0xAA, 0xAA},
            {0xAA, 0x00, 0x00},
            {0xAA, 0x00, 0xAA},
            {0xFF, 0xAA, 0x00},
            {0xAA, 0xAA, 0xAA},
            {0x55, 0x55, 0x55},
            {0x55, 0x55, 0xFF},
            {0x55, 0xFF, 0x55},
            {0x55, 0xFF, 0xFF},
            {0xFF, 0x55, 0x55},
            {0xFF, 0x55, 0xFF},
            {0xFF, 0xFF, 0x55},
            {0xFF, 0xFF, 0xFF}
    };

    private static final char[] STD_CHARS = {
            '0', '1', '2', '3', '4', '5', '6', '7',
            '8', '9', 'a', 'b', 'c', 'd', 'e', 'f'
    };

    private static final Pattern KYORI_HEX_PATTERN =
            Pattern.compile("§x§([0-9a-fA-F])§([0-9a-fA-F])§([0-9a-fA-F])§([0-9a-fA-F])§([0-9a-fA-F])§([0-9a-fA-F])");
    private static final Pattern MINIMESSAGE_HEX_PATTERN =
            Pattern.compile("<(?:color:)?#([0-9a-fA-F]{6})>", Pattern.CASE_INSENSITIVE);
    private static final Pattern AMPERSAND_HEX_PATTERN =
            Pattern.compile("&#([0-9a-fA-F]{6})");
    private static final Pattern REMAINING_TAGS_PATTERN =
            Pattern.compile("<[^>]+>");
    private static final Pattern DECORATIVE_UI_SYMBOLS_PATTERN =
            Pattern.compile("[◀▶◄►▷◁▲▼■◆◇★✩✰⚐⚑⭐✦✧✪✔✖✕«»⬅➡←→☆◈❖•●○▪✅❌❤♛♕⚡⚔☠✠➶☀❄☽✿❀♪♣♠☣☕│♦⛁]");
    private static final Pattern MULTI_SPACE_PATTERN =
            Pattern.compile("[ \\t]{2,}");

    private static final Map<String, String> BEDROCK_CHAT_GLYPH_MAP = Map.ofEntries(
            Map.entry("▷", "»"),
            Map.entry("◁", "«"),
            Map.entry("►", "»"),
            Map.entry("▶", "»"),
            Map.entry("◄", "«"),
            Map.entry("◀", "«"),
            Map.entry("⚐", "*"),
            Map.entry("⚑", "*"),
            Map.entry("✩", "*"),
            Map.entry("✰", "*"),
            Map.entry("★", "*"),
            Map.entry("⭐", "*"),
            Map.entry("✦", "*"),
            Map.entry("✧", "*"),
            Map.entry("✪", "*"),
            Map.entry("❖", "*"),
            Map.entry("◆", "*"),
            Map.entry("♦", "*"),
            Map.entry("⛁", "$"),
            Map.entry("❤", "+"),
            Map.entry("♛", "^"),
            Map.entry("♕", "^"),
            Map.entry("⚡", "!"),
            Map.entry("🌐", "[T]"),
            Map.entry("●", "*"),
            Map.entry("○", "-"),
            Map.entry("✔", "+"),
            Map.entry("✖", "x"),
            Map.entry("•", "-"),
            Map.entry("♂", "[M]"),
            Map.entry("♀", "[F]"),
            Map.entry("✉", "[Mail]")
    );

    private static final TextReplacementConfig BEDROCK_CHAT_REPLACER = TextReplacementConfig.builder()
            .match("[▷◁►▶◄◀⚐⚑✩✰★⭐✦✧✪❖◆♦⛁❤♛♕⚡🌐●○✔✖•♂♀✉]")
            .replacement((matchResult, builder) ->
                    builder.content(BEDROCK_CHAT_GLYPH_MAP.getOrDefault(matchResult.group(), "")))
            .build();

    /*
     * Prevents instantiation of utility class.
     */
    private BedrockColorUtil() {
    }

    /*
     * Builds the 1.21 GitHub raw texture URL for an item material.
     */
    public static @NotNull String itemTexture(@NotNull String itemName) {
        return TEXTURE_BASE + "item/" + itemName.trim().toLowerCase(Locale.ROOT) + ".png";
    }

    /*
     * Builds the 1.21 GitHub raw texture URL for a block material.
     */
    public static @NotNull String blockTexture(@NotNull String blockName) {
        return TEXTURE_BASE + "block/" + blockName.trim().toLowerCase(Locale.ROOT) + ".png";
    }

    /*
     * Resolves a valid 1.21 GitHub raw texture URL for any Bukkit Material.
     */
    public static @NotNull String materialTexture(@Nullable Material material) {
        if (material == null || material.isAir()) {
            return itemTexture("compass");
        }
        String key = material.getKey().getKey().toLowerCase(Locale.ROOT);
        if (material.isBlock() && !key.endsWith("_bed") && !key.endsWith("_door") && !key.endsWith("_sign")) {
            return blockTexture(key);
        }
        return itemTexture(key);
    }

    /*
     * Converts an Adventure Component to Bedrock-safe legacy section text.
     */
    public static @NotNull String toBedrockText(@Nullable Component comp) {
        if (comp == null) {
            return "";
        }
        return cleanForBedrock(LEGACY_HEX.serialize(comp));
    }

    /*
     * Strips MiniMessage tags, downsamples hex colors to legacy codes, and sanitizes symbols.
     */
    public static @NotNull String cleanForBedrock(@Nullable String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        String s = text.replace("\\n", "\n").replace("\\r", "");
        s = s.replace("<newline>", "\n").replace("<nl>", "\n");
        s = replaceHexPattern(s, KYORI_HEX_PATTERN, true);
        s = replaceHexPattern(s, MINIMESSAGE_HEX_PATTERN, false);
        s = replaceHexPattern(s, AMPERSAND_HEX_PATTERN, false);

        s = s.replace("<dark_red>", "§4")
                .replace("<red>", "§c")
                .replace("<gold>", "§6")
                .replace("<yellow>", "§e")
                .replace("<dark_green>", "§2")
                .replace("<green>", "§a")
                .replace("<aqua>", "§b")
                .replace("<dark_aqua>", "§3")
                .replace("<dark_blue>", "§1")
                .replace("<blue>", "§9")
                .replace("<light_purple>", "§d")
                .replace("<dark_purple>", "§5")
                .replace("<white>", "§f")
                .replace("<gray>", "§7")
                .replace("<dark_gray>", "§8")
                .replace("<black>", "§0")
                .replace("<bold>", "§l")
                .replace("<italic>", "§o")
                .replace("<underlined>", "§n")
                .replace("<reset>", "§r");

        s = REMAINING_TAGS_PATTERN.matcher(s).replaceAll("");
        s = s.replaceAll("&([0-9a-fk-orA-FK-OR])", "§$1");
        return cleanBedrockSymbols(s);
    }

    /*
     * Formats Bedrock form body text so dark codes are converted to readable dark-panel colors.
     */
    public static @NotNull String sanitizeBodyText(@Nullable String text) {
        String s = cleanForBedrock(text);
        return s.replace("§l", "")
                .replace("§0", "§f")
                .replace("§8", "§7")
                .replace("§1", "§b")
                .replace("§4", "§c")
                .replace("§2", "§a");
    }

    /*
     * Formats Bedrock SimpleForm button text strictly to §0 with zero bold and zero decorative symbols.
     */
    public static @NotNull String sanitizeButtonText(@Nullable String text) {
        String plain = cleanForBedrock(text);
        plain = plain.replaceAll("§[0-9a-fk-orA-FK-OR]", "");
        plain = DECORATIVE_UI_SYMBOLS_PATTERN.matcher(plain).replaceAll("");
        plain = MULTI_SPACE_PATTERN.matcher(plain).replaceAll(" ").trim();
        return "§0" + plain;
    }

    /*
     * Formats Bedrock form titles strictly to §0 with zero bold and zero decorative symbols.
     */
    public static @NotNull String sanitizeTitleText(@Nullable String text) {
        return sanitizeButtonText(text);
    }

    /*
     * Formats Bedrock toggle buttons using §0 label with high-contrast dark state colors.
     */
    public static @NotNull String sanitizeToggleButtonText(@Nullable String label, boolean enabled) {
        String cleanLabel = sanitizeButtonText(label);
        return cleanLabel + ": " + (enabled ? "§2ON" : "§4OFF");
    }

    /*
     * Replaces non-Mojangles Unicode glyphs and Small Caps inside chat, nametag, scoreboard, or actionbar components.
     */
    public static @NotNull Component sanitizeChatComponentForBedrock(@NotNull Component component) {
        return TextUtil.fromSmallCapsComponent(component.replaceText(BEDROCK_CHAT_REPLACER));
    }

    /*
     * Replaces non-Mojangles symbols and Small Caps inside raw legacy strings for Bedrock compatibility.
     */
    public static @NotNull String cleanBedrockSymbols(@Nullable String text) {
        if (text == null) {
            return "";
        }
        return TextUtil.fromSmallCaps(text)
                .replace("▷", "»")
                .replace("◁", "«")
                .replace("►", "»")
                .replace("▶", "»")
                .replace("◄", "«")
                .replace("◀", "«")
                .replace("●", "*")
                .replace("○", "-")
                .replace("✔", "+")
                .replace("✖", "x")
                .replace("★", "*")
                .replace("✩", "*")
                .replace("✰", "*")
                .replace("⚐", "*")
                .replace("⚑", "*")
                .replace("✦", "*")
                .replace("♦", "*")
                .replace("⛁", "$")
                .replace("♛", "^")
                .replace("❤", "+")
                .replace("⚡", "!")
                .replace("•", "-")
                .replace("│", "|");
    }

    /*
     * Downsamples RGB hex color matches into the nearest standard Minecraft legacy color code.
     */
    private static @NotNull String replaceHexPattern(@NotNull String input, @NotNull Pattern pattern, boolean kyoriSplit) {
        Matcher matcher = pattern.matcher(input);
        if (!matcher.find()) {
            return input;
        }
        StringBuilder sb = new StringBuilder();
        int lastEnd = 0;
        matcher.reset();
        while (matcher.find()) {
            sb.append(input, lastEnd, matcher.start());
            int r;
            int g;
            int b;
            if (kyoriSplit) {
                r = Integer.parseInt(matcher.group(1) + matcher.group(2), 16);
                g = Integer.parseInt(matcher.group(3) + matcher.group(4), 16);
                b = Integer.parseInt(matcher.group(5) + matcher.group(6), 16);
            } else {
                String hex = matcher.group(1);
                r = Integer.parseInt(hex.substring(0, 2), 16);
                g = Integer.parseInt(hex.substring(2, 4), 16);
                b = Integer.parseInt(hex.substring(4, 6), 16);
            }
            sb.append('§').append(findNearestLegacyCode(r, g, b));
            lastEnd = matcher.end();
        }
        sb.append(input.substring(lastEnd));
        return sb.toString();
    }

    /*
     * Finds the nearest 16-color Minecraft legacy code by Euclidean RGB distance.
     */
    private static char findNearestLegacyCode(int r, int g, int b) {
        int bestIdx = 15;
        int bestDist = Integer.MAX_VALUE;
        for (int i = 0; i < STD_RGB.length; i++) {
            int dr = r - STD_RGB[i][0];
            int dg = g - STD_RGB[i][1];
            int db = b - STD_RGB[i][2];
            int dist = dr * dr + dg * dg + db * db;
            if (dist < bestDist) {
                bestDist = dist;
                bestIdx = i;
            }
        }
        return STD_CHARS[bestIdx];
    }
}
