package com.harukiyu.hellnahcore.bounty;

import com.destroystokyo.paper.profile.ProfileProperty;
import com.harukiyu.hellnahcore.HellnahCore;
import com.harukiyu.hellnahcore.economy.CurrencyDefinition;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.map.MapCanvas;
import org.bukkit.map.MapRenderer;
import org.bukkit.map.MapView;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/*
 * Custom MapRenderer that renders a Western parchment WANTED poster onto 128x128 maps
 * for spawn Item Frames. Supports SkinsRestorer v15 skin lookup, Paper PlayerProfile,
 * dynamic Top-Rank auto-updating boards, and fixed-target CLAIMED stamps.
 */
public final class BountyPosterRenderer extends MapRenderer {

    private static final long SKIN_CACHE_TTL_MS = 10L * 60L * 1000L;
    private static final Map<UUID, CachedFace> SKIN_CACHE = new ConcurrentHashMap<>();

    private record CachedFace(@NotNull BufferedImage image, long fetchedAtMs) {
    }

    private final HellnahCore plugin;
    private final BountyManager bountyManager;
    private final @Nullable UUID fixedTargetUuid;
    private final @Nullable String fixedTargetName;
    private final @Nullable Integer topRank;

    private volatile @Nullable UUID lastRenderedUuid;
    private volatile double lastRenderedAmount = -1.0;
    private volatile boolean lastRenderedHasBounty = false;
    private volatile @Nullable BufferedImage cachedPoster;
    private volatile boolean rendering = false;
    private volatile boolean drawn = false;

    /*
     * Creates a renderer for a fixed target player poster.
     */
    public BountyPosterRenderer(@NotNull HellnahCore plugin,
                                @NotNull BountyManager bountyManager,
                                @NotNull UUID targetUuid,
                                @NotNull String targetName) {
        super(false);
        this.plugin = plugin;
        this.bountyManager = bountyManager;
        this.fixedTargetUuid = targetUuid;
        this.fixedTargetName = targetName;
        this.topRank = null;
    }

    /*
     * Creates a renderer for a dynamic auto-updating Top-Rank poster slot (1-based).
     */
    public BountyPosterRenderer(@NotNull HellnahCore plugin,
                                @NotNull BountyManager bountyManager,
                                int topRank) {
        super(false);
        this.plugin = plugin;
        this.bountyManager = bountyManager;
        this.fixedTargetUuid = null;
        this.fixedTargetName = null;
        this.topRank = Math.max(1, topRank);
    }

    public @Nullable Integer getTopRank() {
        return topRank;
    }

    public @Nullable UUID getFixedTargetUuid() {
        return fixedTargetUuid;
    }

    @Override
    public void render(@NotNull MapView map, @NotNull MapCanvas canvas, @NotNull Player player) {
        BufferedImage ready = cachedPoster;
        if (drawn && ready != null) {
            return;
        }
        if (ready != null) {
            canvas.drawImage(0, 0, ready);
            drawn = true;
            return;
        }
        if (!rendering && plugin.isEnabled()) {
            rendering = true;
            Bukkit.getAsyncScheduler().runNow(plugin, task -> {
                try {
                    BufferedImage generated = generatePosterImage();
                    cachedPoster = generated;
                    Bukkit.getGlobalRegionScheduler().run(plugin, mainTask -> {
                        canvas.drawImage(0, 0, generated);
                        drawn = true;
                    });
                } catch (RuntimeException ex) {
                    plugin.getLogger().log(Level.WARNING, "Failed to render bounty poster: {0}", ex.getMessage());
                } finally {
                    rendering = false;
                }
            });
        }
    }

    /*
     * Checks whether bounty state changed and invalidates the rendered cache when needed.
     */
    public void checkAndUpdate() {
        if (topRank != null) {
            List<BountyEntry> topList = bountyManager.getSortedBounties();
            boolean hasBounty = topRank <= topList.size();
            UUID currentUuid = null;
            double currentAmt = 0.0;
            if (hasBounty) {
                BountyEntry b = topList.get(topRank - 1);
                currentUuid = b.getTargetUuid();
                currentAmt = b.getTotalAmount();
            }
            if (hasBounty != lastRenderedHasBounty
                    || !Objects.equals(currentUuid, lastRenderedUuid)
                    || Double.compare(currentAmt, lastRenderedAmount) != 0) {
                invalidate();
            }
        } else if (fixedTargetUuid != null) {
            BountyEntry b = bountyManager.getBounty(fixedTargetUuid);
            boolean hasBounty = b != null;
            double currentAmt = b != null ? b.getTotalAmount() : 0.0;
            if (hasBounty != lastRenderedHasBounty
                    || Double.compare(currentAmt, lastRenderedAmount) != 0) {
                invalidate();
            }
        }
    }

    /*
     * Clears cached image so the next map render pass redraws fresh data.
     */
    public void invalidate() {
        this.cachedPoster = null;
        this.drawn = false;
    }

    /*
     * Clears the shared face cache on shutdown or manual refresh.
     */
    public static void clearSkinCache() {
        SKIN_CACHE.clear();
    }

    /*
     * Generates the 128x128 parchment WANTED poster image with player face and reward banner.
     */
    private @NotNull BufferedImage generatePosterImage() {
        BufferedImage image = new BufferedImage(128, 128, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);

        Color paperBg = new Color(236, 218, 185);
        Color paperEdge = new Color(205, 180, 142);
        Color borderDark = new Color(74, 46, 22);

        g.setColor(paperBg);
        g.fillRect(0, 0, 128, 128);

        g.setColor(paperEdge);
        g.fillRect(0, 0, 128, 6);
        g.fillRect(0, 122, 128, 6);
        g.fillRect(0, 0, 6, 128);
        g.fillRect(122, 0, 6, 128);

        g.setColor(borderDark);
        g.setStroke(new BasicStroke(2));
        g.drawRect(4, 4, 119, 119);
        g.drawRect(7, 7, 113, 113);

        UUID targetUuid;
        String targetName;
        double amount;
        boolean hasBounty;

        if (topRank != null) {
            List<BountyEntry> topList = bountyManager.getSortedBounties();
            if (topRank <= topList.size()) {
                BountyEntry b = topList.get(topRank - 1);
                targetUuid = b.getTargetUuid();
                targetName = b.getTargetName();
                amount = b.getTotalAmount();
                hasBounty = true;
            } else {
                targetUuid = null;
                targetName = "VACANT";
                amount = 0.0;
                hasBounty = false;
            }
        } else {
            targetUuid = fixedTargetUuid;
            targetName = fixedTargetName != null ? fixedTargetName : "Unknown";
            BountyEntry b = fixedTargetUuid != null ? bountyManager.getBounty(fixedTargetUuid) : null;
            amount = b != null ? b.getTotalAmount() : 0.0;
            hasBounty = b != null;
        }

        lastRenderedUuid = targetUuid;
        lastRenderedAmount = amount;
        lastRenderedHasBounty = hasBounty;

        Font headerFont = new Font(Font.SERIF, Font.BOLD, hasBounty ? 17 : (topRank != null ? 15 : 18));
        g.setFont(headerFont);
        g.setColor(new Color(36, 20, 9));
        FontMetrics fm = g.getFontMetrics();
        g.drawString("WANTED", (128 - fm.stringWidth("WANTED")) / 2, 21);

        if (topRank != null) {
            Font topFont = new Font(Font.SANS_SERIF, Font.BOLD, 8);
            g.setFont(topFont);
            g.setColor(hasBounty ? new Color(180, 100, 20) : new Color(130, 90, 40));
            String topBadge = (hasBounty ? "TOP #" : "SLOT #") + topRank;
            FontMetrics topFm = g.getFontMetrics();
            g.drawString(topBadge, (128 - topFm.stringWidth(topBadge)) / 2, 29);
        }

        int picX = 36;
        int picY = 31;
        int picSize = 56;
        g.setColor(new Color(110, 80, 50));
        g.fillRect(picX - 2, picY - 2, picSize + 4, picSize + 4);

        if (hasBounty && targetUuid != null) {
            BufferedImage face = getOrFetchPlayerFace(targetUuid, targetName);
            if (face != null) {
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
                g.drawImage(face, picX, picY, picSize, picSize, null);
            } else {
                g.setColor(new Color(175, 150, 120));
                g.fillRect(picX, picY, picSize, picSize);
                g.setColor(Color.WHITE);
                g.drawString("?", picX + 22, picY + 36);
            }
        } else {
            g.setColor(new Color(195, 175, 140));
            g.fillRect(picX, picY, picSize, picSize);
            g.setColor(new Color(130, 105, 75));
            g.drawRect(picX + 4, picY + 4, picSize - 8, picSize - 8);
            Font emblemFont = new Font(Font.SERIF, Font.BOLD, 18);
            g.setFont(emblemFont);
            FontMetrics embFm = g.getFontMetrics();
            String emblem = topRank != null ? "#" + topRank : "-";
            g.drawString(emblem, picX + (picSize - embFm.stringWidth(emblem)) / 2, picY + 35);
        }

        g.setColor(borderDark);
        g.drawRect(picX - 1, picY - 1, picSize + 1, picSize + 1);

        Font nameFont = new Font(Font.SANS_SERIF, Font.BOLD, 11);
        g.setFont(nameFont);
        g.setColor(new Color(25, 15, 6));
        FontMetrics nameFm = g.getFontMetrics();
        String safeName = targetName.length() > 14 ? targetName.substring(0, 13) + "…" : targetName;
        g.drawString(safeName, (128 - nameFm.stringWidth(safeName)) / 2, 100);

        CurrencyDefinition primary = plugin.getEconomyManager().getPrimaryCurrency();
        String rewardText = hasBounty
                ? "REWARD: " + primary.format(amount)
                : (topRank != null ? "NO ACTIVE BOUNTY" : "REWARD: NONE");
        Font rewardFont = new Font(Font.SERIF, Font.BOLD, hasBounty ? 9 : 8);
        g.setFont(rewardFont);
        g.setColor(hasBounty ? new Color(170, 20, 20) : new Color(100, 80, 60));
        FontMetrics rewFm = g.getFontMetrics();
        g.drawString(rewardText, (128 - rewFm.stringWidth(rewardText)) / 2, 114);

        if (topRank == null && !hasBounty) {
            g.rotate(Math.toRadians(-25), 64, 64);
            g.setColor(new Color(200, 0, 0, 220));
            g.setStroke(new BasicStroke(3));
            g.drawRect(18, 50, 92, 26);
            Font stampFont = new Font(Font.SANS_SERIF, Font.BOLD, 16);
            g.setFont(stampFont);
            g.drawString("CLAIMED", 26, 69);
            g.rotate(Math.toRadians(25), 64, 64);
        }

        g.dispose();
        return image;
    }

    /*
     * Fetches a 64x64 cropped player face + hat overlay prioritizing SkinsRestorer v15,
     * then Paper PlayerProfile textures, then Crafatar/Minotar/MC-Heads fallbacks.
     */
    private @Nullable BufferedImage getOrFetchPlayerFace(@NotNull UUID uuid, @NotNull String name) {
        long now = System.currentTimeMillis();
        CachedFace cached = SKIN_CACHE.get(uuid);
        if (cached != null && (now - cached.fetchedAtMs()) < SKIN_CACHE_TTL_MS) {
            return cached.image();
        }

        String base64Texture = resolveSkinsRestorerTexture(uuid, name);
        if (base64Texture == null || base64Texture.isBlank()) {
            base64Texture = resolveOnlineProfileTexture(uuid);
        }
        if (base64Texture != null && !base64Texture.isBlank()) {
            String skinUrl = extractSkinUrlFromBase64(base64Texture);
            if (skinUrl != null) {
                BufferedImage cropped = fetchAndCropSkinFace(skinUrl);
                if (cropped != null) {
                    SKIN_CACHE.put(uuid, new CachedFace(cropped, now));
                    return cropped;
                }
            }
        }

        boolean isFloodgateUuid = uuid.getMostSignificantBits() == 0L;
        if (!isFloodgateUuid) {
            BufferedImage crafatar = fetchAvatarImage("https://crafatar.com/avatars/" + uuid + "?size=64&overlay=true");
            if (crafatar != null) {
                SKIN_CACHE.put(uuid, new CachedFace(crafatar, now));
                return crafatar;
            }
        }

        String cleanName = (name.startsWith(".") || name.startsWith("*")) ? name.substring(1) : name;
        if (!cleanName.isBlank()) {
            BufferedImage minotar = fetchAvatarImage("https://minotar.net/helm/" + cleanName + "/64.png");
            if (minotar != null) {
                SKIN_CACHE.put(uuid, new CachedFace(minotar, now));
                return minotar;
            }
            BufferedImage mcHeads = fetchAvatarImage("https://mc-heads.net/avatar/" + cleanName + "/64");
            if (mcHeads != null) {
                SKIN_CACHE.put(uuid, new CachedFace(mcHeads, now));
                return mcHeads;
            }
        }
        return null;
    }

    /*
     * Queries SkinsRestorer v15 API via reflection to obtain the player's active Base64 skin texture.
     */
    private @Nullable String resolveSkinsRestorerTexture(@NotNull UUID uuid, @NotNull String name) {
        try {
            Class<?> provider = Class.forName("net.skinsrestorer.api.SkinsRestorerProvider");
            Object api = provider.getMethod("get").invoke(null);
            if (api == null) {
                return null;
            }
            Object playerStorage = api.getClass().getMethod("getPlayerStorage").invoke(api);
            if (playerStorage == null) {
                return null;
            }
            Object optRaw = playerStorage.getClass()
                    .getMethod("getSkinForPlayer", UUID.class, String.class)
                    .invoke(playerStorage, uuid, name);
            if (optRaw instanceof Optional<?> opt && opt.isPresent()) {
                Object skinProp = opt.get();
                Object val = skinProp.getClass().getMethod("getValue").invoke(skinProp);
                if (val instanceof String s && !s.isBlank()) {
                    return s;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /*
     * Reads Base64 textures property directly from an online player's Paper PlayerProfile.
     */
    private @Nullable String resolveOnlineProfileTexture(@NotNull UUID uuid) {
        Player online = Bukkit.getPlayer(uuid);
        if (online == null) {
            return null;
        }
        for (ProfileProperty prop : online.getPlayerProfile().getProperties()) {
            if ("textures".equals(prop.getName()) && prop.getValue() != null && !prop.getValue().isBlank()) {
                return prop.getValue();
            }
        }
        return null;
    }

    /*
     * Extracts the Mojang texture URL from a Base64-encoded Minecraft textures JSON payload.
     */
    private static @Nullable String extractSkinUrlFromBase64(@NotNull String base64) {
        try {
            String decoded = new String(Base64.getDecoder().decode(base64), StandardCharsets.UTF_8);
            int urlIdx = decoded.indexOf("\"url\":\"");
            if (urlIdx == -1) {
                urlIdx = decoded.indexOf("\"url\" : \"");
            }
            if (urlIdx == -1) {
                return null;
            }
            int quoteStart = decoded.indexOf('"', urlIdx + 5) + 1;
            int endIdx = decoded.indexOf('"', quoteStart);
            if (quoteStart > 0 && endIdx > quoteStart) {
                return decoded.substring(quoteStart, endIdx);
            }
        } catch (IllegalArgumentException | IndexOutOfBoundsException ignored) {
        }
        return null;
    }

    /*
     * Downloads a full Minecraft skin sheet and crops face (8,8..16,16) + hat overlay (40,8..48,16).
     */
    private static @Nullable BufferedImage fetchAndCropSkinFace(@NotNull String skinUrl) {
        try {
            HttpURLConnection conn = (HttpURLConnection) URI.create(skinUrl).toURL().openConnection();
            conn.setConnectTimeout(2500);
            conn.setReadTimeout(2500);
            conn.setRequestProperty("User-Agent", "HellnahCore/1.0");
            try (InputStream in = conn.getInputStream()) {
                BufferedImage fullSkin = ImageIO.read(in);
                if (fullSkin != null && fullSkin.getWidth() >= 64 && fullSkin.getHeight() >= 32) {
                    BufferedImage head = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
                    Graphics2D g2 = head.createGraphics();
                    g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
                    g2.drawImage(fullSkin, 0, 0, 64, 64, 8, 8, 16, 16, null);
                    g2.drawImage(fullSkin, 0, 0, 64, 64, 40, 8, 48, 16, null);
                    g2.dispose();
                    return head;
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    /*
     * Downloads a pre-rendered avatar image from a fallback avatar service.
     */
    private static @Nullable BufferedImage fetchAvatarImage(@NotNull String urlStr) {
        try {
            HttpURLConnection conn = (HttpURLConnection) URI.create(urlStr).toURL().openConnection();
            conn.setConnectTimeout(2500);
            conn.setReadTimeout(2500);
            conn.setRequestProperty("User-Agent", "HellnahCore/1.0");
            try (InputStream in = conn.getInputStream()) {
                return ImageIO.read(in);
            }
        } catch (Exception ignored) {
            return null;
        }
    }
}
