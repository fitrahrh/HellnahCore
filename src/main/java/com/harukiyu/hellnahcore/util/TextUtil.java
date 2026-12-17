package com.harukiyu.hellnahcore.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/*
 * Shared text parsing, legacy color conversion, duration formatting,
 * quoted argument tokenization, and platform-safe line wrapping utilities.
 */
public final class TextUtil {

    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();
    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();
    private static final DecimalFormat MONEY_DEC = new DecimalFormat("#,##0.00");
    private static final DecimalFormat MONEY_INT = new DecimalFormat("#,##0");
    private static final Pattern LEGACY_HEX = Pattern.compile("&#([0-9a-fA-F]{6})");
    private static final Pattern DURATION_PART = Pattern.compile("(\\d+)([dhms])", Pattern.CASE_INSENSITIVE);

    /*
     * Prevents instantiation of utility class.
     */
    private TextUtil() {
    }

    /*
     * Parses a MiniMessage string with optional tag resolvers.
     */
    public static @NotNull Component parse(@Nullable String text, @NotNull TagResolver... resolvers) {
        if (text == null || text.isEmpty()) {
            return Component.empty();
        }
        return MINI_MESSAGE.deserialize(text, resolvers);
    }

    /*
     * Serializes an Adventure component to plain unformatted text.
     */
    public static @NotNull String plain(@Nullable Component component) {
        if (component == null) {
            return "";
        }
        return PLAIN.serialize(component);
    }

    /*
     * Escapes MiniMessage tags in untrusted user text.
     */
    public static @NotNull String escape(@Nullable String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        return MINI_MESSAGE.escapeTags(text);
    }

    /*
     * Converts legacy ampersand color codes and &#RRGGBB sequences to MiniMessage tags.
     */
    public static @NotNull String convertLegacyToMiniMessage(@Nullable String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }
        String s = LEGACY_HEX.matcher(input).replaceAll("<#$1>");
        s = s.replace("&0", "<black>")
                .replace("&1", "<dark_blue>")
                .replace("&2", "<dark_green>")
                .replace("&3", "<dark_aqua>")
                .replace("&4", "<dark_red>")
                .replace("&5", "<dark_purple>")
                .replace("&6", "<gold>")
                .replace("&7", "<gray>")
                .replace("&8", "<dark_gray>")
                .replace("&9", "<blue>")
                .replace("&a", "<green>")
                .replace("&A", "<green>")
                .replace("&b", "<aqua>")
                .replace("&B", "<aqua>")
                .replace("&c", "<red>")
                .replace("&C", "<red>")
                .replace("&d", "<light_purple>")
                .replace("&D", "<light_purple>")
                .replace("&e", "<yellow>")
                .replace("&E", "<yellow>")
                .replace("&f", "<white>")
                .replace("&F", "<white>")
                .replace("&l", "<bold>")
                .replace("&L", "<bold>")
                .replace("&o", "<italic>")
                .replace("&O", "<italic>")
                .replace("&n", "<underlined>")
                .replace("&N", "<underlined>")
                .replace("&m", "<strikethrough>")
                .replace("&M", "<strikethrough>")
                .replace("&r", "<reset>")
                .replace("&R", "<reset>");
        return s;
    }

    /*
     * Tokenizes raw command arguments supporting double-quoted multi-word tokens.
     */
    public static @NotNull List<String> tokenizeQuoted(@NotNull String[] args) {
        String joined = String.join(" ", args);
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;

        for (int i = 0; i < joined.length(); i++) {
            char c = joined.charAt(i);
            if (c == '"') {
                inQuotes = !inQuotes;
            } else if (Character.isWhitespace(c) && !inQuotes) {
                if (!current.isEmpty()) {
                    tokens.add(current.toString());
                    current.setLength(0);
                }
            } else {
                current.append(c);
            }
        }
        if (!current.isEmpty()) {
            tokens.add(current.toString());
        }
        return tokens;
    }

    /*
     * Parses a human duration string such as 30m, 2h, 1d, or 1h30m into seconds.
     */
    public static long parseDurationSeconds(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return -1L;
        }
        String trimmed = raw.trim().toLowerCase(Locale.ROOT);
        if (trimmed.equals("0")) {
            return 0L;
        }
        if (trimmed.matches("^\\d+$")) {
            return Long.parseLong(trimmed);
        }
        Matcher matcher = DURATION_PART.matcher(trimmed);
        long total = 0L;
        int matchedChars = 0;
        while (matcher.find()) {
            long val = Long.parseLong(matcher.group(1));
            char unit = matcher.group(2).charAt(0);
            matchedChars += matcher.group(0).length();
            switch (unit) {
                case 'd' -> total += val * 86400L;
                case 'h' -> total += val * 3600L;
                case 'm' -> total += val * 60L;
                case 's' -> total += val;
                default -> {
                    return -1L;
                }
            }
        }
        if (matchedChars != trimmed.length() || total <= 0L) {
            return -1L;
        }
        return total;
    }

    /*
     * Formats a duration in seconds into a concise human-readable string.
     */
    public static @NotNull String formatDuration(long totalSeconds) {
        if (totalSeconds <= 0L) {
            return "0s";
        }
        long days = totalSeconds / 86400L;
        long hours = (totalSeconds % 86400L) / 3600L;
        long minutes = (totalSeconds % 3600L) / 60L;
        long seconds = totalSeconds % 60L;
        StringBuilder sb = new StringBuilder();
        if (days > 0) {
            sb.append(days).append("d ");
        }
        if (hours > 0) {
            sb.append(hours).append("h ");
        }
        if (minutes > 0) {
            sb.append(minutes).append("m ");
        }
        if (seconds > 0 || sb.isEmpty()) {
            sb.append(seconds).append("s");
        }
        return sb.toString().trim();
    }

    /*
     * Formats a numeric monetary value cleanly with optional decimal digits.
     */
    public static @NotNull String formatNumber(double value, boolean decimals) {
        if (!decimals || Math.abs(value - Math.rint(value)) < 0.005) {
            return MONEY_INT.format(Math.rint(value));
        }
        return MONEY_DEC.format(value);
    }

    /*
     * Wraps plain or MiniMessage lines to stay within Java (285px) or Bedrock (195px) chat width.
     */
    public static @NotNull List<String> wrapTextForPlatform(@NotNull String rawLine, boolean bedrock) {
        int maxChars = bedrock ? 34 : 52;
        String plain = rawLine.replaceAll("<[^>]+>", "");
        if (plain.length() <= maxChars) {
            return List.of(rawLine);
        }
        String leadingTags = extractLeadingTags(rawLine);
        String body = rawLine.substring(leadingTags.length());
        String[] words = body.split("\\s+");
        List<String> lines = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        int currentPlainLen = 0;

        for (String word : words) {
            int wordLen = word.replaceAll("<[^>]+>", "").length();
            if (currentPlainLen > 0 && currentPlainLen + 1 + wordLen > maxChars) {
                lines.add(leadingTags + current.toString().trim());
                current.setLength(0);
                currentPlainLen = 0;
            }
            if (!current.isEmpty()) {
                current.append(' ');
                currentPlainLen++;
            }
            current.append(word);
            currentPlainLen += wordLen;
        }
        if (!current.isEmpty()) {
            lines.add(leadingTags + current.toString().trim());
        }
        return lines.isEmpty() ? List.of(rawLine) : lines;
    }

    /*
     * Converts ASCII letters to Unicode Small Caps for styled Survival Mix scoreboard text.
     */
    public static @NotNull String toSmallCaps(@Nullable String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(input.length());
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            sb.append(switch (Character.toLowerCase(c)) {
                case 'a' -> 'ᴀ';
                case 'b' -> 'ʙ';
                case 'c' -> 'ᴄ';
                case 'd' -> 'ᴅ';
                case 'e' -> 'ᴇ';
                case 'f' -> 'ꜰ';
                case 'g' -> 'ɢ';
                case 'h' -> 'ʜ';
                case 'i' -> 'ɪ';
                case 'j' -> 'ᴊ';
                case 'k' -> 'ᴋ';
                case 'l' -> 'ʟ';
                case 'm' -> 'ᴍ';
                case 'n' -> 'ɴ';
                case 'o' -> 'ᴏ';
                case 'p' -> 'ᴘ';
                case 'q' -> 'ǫ';
                case 'r' -> 'ʀ';
                case 's' -> 'ꜱ';
                case 't' -> 'ᴛ';
                case 'u' -> 'ᴜ';
                case 'v' -> 'ᴠ';
                case 'w' -> 'ᴡ';
                case 'x' -> 'x';
                case 'y' -> 'ʏ';
                case 'z' -> 'ᴢ';
                default -> c;
            });
        }
        return sb.toString();
    }

    /*
     * Converts Unicode Small Caps characters back into standard uppercase ASCII letters
     * while leaving regular mixed-case text untouched.
     */
    public static @NotNull String fromSmallCaps(@Nullable String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(input.length());
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            sb.append(switch (c) {
                case 'ᴀ' -> 'A';
                case 'ʙ' -> 'B';
                case 'ᴄ' -> 'C';
                case 'ᴅ' -> 'D';
                case 'ᴇ' -> 'E';
                case 'ꜰ' -> 'F';
                case 'ɢ' -> 'G';
                case 'ʜ' -> 'H';
                case 'ɪ' -> 'I';
                case 'ᴊ' -> 'J';
                case 'ᴋ' -> 'K';
                case 'ʟ' -> 'L';
                case 'ᴍ' -> 'M';
                case 'ɴ' -> 'N';
                case 'ᴏ' -> 'O';
                case 'ᴘ' -> 'P';
                case 'ǫ' -> 'Q';
                case 'ʀ' -> 'R';
                case 'ꜱ' -> 'S';
                case 'ᴛ' -> 'T';
                case 'ᴜ' -> 'U';
                case 'ᴠ' -> 'V';
                case 'ᴡ' -> 'W';
                case 'ʏ' -> 'Y';
                case 'ᴢ' -> 'Z';
                default -> c;
            });
        }
        return sb.toString();
    }

    /*
     * Recursively converts visible TextComponent content (and show_text hover events)
     * into Unicode Small Caps while preserving styles, sprites, and ClickEvents intact.
     */
    public static @NotNull Component toSmallCapsComponent(@NotNull Component component) {
        Component result = component;
        if (result instanceof TextComponent textComp) {
            String content = textComp.content();
            if (!content.isEmpty()) {
                result = textComp.content(toSmallCaps(content));
            }
        }
        HoverEvent<?> hover = result.hoverEvent();
        if (hover != null && hover.action() == HoverEvent.Action.SHOW_TEXT && hover.value() instanceof Component hoverComp) {
            result = result.hoverEvent(HoverEvent.showText(toSmallCapsComponent(hoverComp)));
        }
        List<Component> children = result.children();
        if (!children.isEmpty()) {
            List<Component> mapped = new ArrayList<>(children.size());
            for (Component child : children) {
                mapped.add(toSmallCapsComponent(child));
            }
            result = result.children(mapped);
        }
        return result;
    }

    /*
     * Recursively replaces Unicode Small Caps glyphs with standard ASCII letters across a Component tree.
     */
    public static @NotNull Component fromSmallCapsComponent(@NotNull Component component) {
        Component result = component;
        if (result instanceof TextComponent textComp) {
            String content = textComp.content();
            if (!content.isEmpty()) {
                result = textComp.content(fromSmallCaps(content));
            }
        }
        List<Component> children = result.children();
        if (!children.isEmpty()) {
            List<Component> mapped = new ArrayList<>(children.size());
            for (Component child : children) {
                mapped.add(fromSmallCapsComponent(child));
            }
            result = result.children(mapped);
        }
        return result;
    }

    /*
     * Extracts leading MiniMessage tags so wrapped continuation lines preserve base styling.
     */
    private static @NotNull String extractLeadingTags(@NotNull String raw) {
        StringBuilder sb = new StringBuilder();
        int idx = 0;
        while (idx < raw.length() && raw.charAt(idx) == '<') {
            int end = raw.indexOf('>', idx);
            if (end < 0) {
                break;
            }
            sb.append(raw, idx, end + 1);
            idx = end + 1;
        }
        return sb.toString();
    }
}
