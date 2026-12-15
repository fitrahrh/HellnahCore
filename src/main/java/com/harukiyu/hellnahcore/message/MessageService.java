package com.harukiyu.hellnahcore.message;

import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.hook.BedrockColorUtil;
import com.harukiyu.hellnahcore.hook.BedrockFormHook;
import com.harukiyu.hellnahcore.hook.PlaceholderAPIHook;
import com.harukiyu.hellnahcore.util.TextUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/*
 * Unified system chat dispatcher enforcing the Hellnah primary prefix,
 * 5-Status Color SOP, multi-line prefix repetition, PlaceholderAPI parsing,
 * and Bedrock Mojangles sanitization.
 */
public final class MessageService {

    public static final String PREFIX = "<bold><#ff2a2a>HELLNAH</#ff2a2a></bold> <gray>▷</gray> ";
    public static final String HIGHLIGHT = "<#FFFFF0>";

    private final HellnahCore plugin;

    /*
     * Constructs the message service bound to HellnahCore.
     */
    public MessageService(@NotNull HellnahCore plugin) {
        this.plugin = plugin;
    }

    /*
     * Formats a status message body with the Hellnah prefix repeated across every newline.
     */
    public static @NotNull String formatWithStatus(@NotNull MessageStatus status, @NotNull String body) {
        String normalized = body.replace("\r", "").replace("\n", "<newline>");
        String[] lines = normalized.split("<newline>");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) {
                sb.append("<newline>");
            }
            sb.append(PREFIX).append(status.getTextColorTag()).append(lines[i]);
        }
        return sb.toString();
    }

    /*
     * Wraps a variable value in Ivory White highlight and restores the active status text color.
     */
    public static @NotNull String hl(@NotNull MessageStatus status, @NotNull String value) {
        return HIGHLIGHT + TextUtil.escape(value) + status.getTextColorTag();
    }

    /*
     * Sends a formatted status chat message to a player or console sender.
     */
    public void sendStatus(@NotNull CommandSender sender,
                           @NotNull MessageStatus status,
                           @NotNull String body,
                           @NotNull TagResolver... resolvers) {
        sendRaw(sender, formatWithStatus(status, body), resolvers);
    }

    /*
     * Sends a localized message key from languages/id_ID.yml or languages/en_US.yml.
     */
    public void sendKey(@NotNull CommandSender sender,
                        @NotNull String key,
                        @NotNull TagResolver... resolvers) {
        String raw = sender instanceof Player player
                ? plugin.getLanguageManager().getRaw(key, player)
                : plugin.getLanguageManager().getRawDefault(key);
        sendRaw(sender, raw, resolvers);
    }

    /*
     * Sends a platform-specific localized message key choosing _bedrock automatically for Bedrock clients.
     */
    public void sendPlatformKey(@NotNull Player player,
                                @NotNull String javaKey,
                                @NotNull String bedrockKey,
                                @NotNull TagResolver... resolvers) {
        String chosen = BedrockFormHook.isBedrockPlayer(player) ? bedrockKey : javaKey;
        sendKey(player, chosen, resolvers);
    }

    /*
     * Parses placeholders and MiniMessage then delivers Small Caps to Java clients
     * and Mojangles-safe normal text to Bedrock clients and console.
     */
    public void sendRaw(@NotNull CommandSender sender,
                        @NotNull String rawMiniMessage,
                        @NotNull TagResolver... resolvers) {
        Player player = sender instanceof Player p ? p : null;
        String parsed = PlaceholderAPIHook.setPlaceholders(player, rawMiniMessage);
        Component component = TextUtil.parse(parsed, resolvers);
        if (player != null) {
            if (BedrockFormHook.isBedrockPlayer(player)) {
                component = BedrockColorUtil.sanitizeChatComponentForBedrock(component);
            } else {
                component = TextUtil.toSmallCapsComponent(component);
            }
        } else {
            component = TextUtil.fromSmallCapsComponent(component);
        }
        sender.sendMessage(component);
    }

    /*
     * Strips the Hellnah prefix from a raw chat template for clean inline dialog feedback.
     */
    public static @NotNull String stripPrefixForDialog(@NotNull String raw) {
        return raw.replace(PREFIX, "").replace("│", "").trim();
    }
}
