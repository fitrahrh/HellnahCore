package com.harukiyu.hellnahcore.guild;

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
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.geysermc.cumulus.form.CustomForm;
import org.geysermc.cumulus.form.SimpleForm;
import org.geysermc.cumulus.util.FormImage;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/*
 * Dual-platform Survival Guild UI using Paper Native Dialog API (Java)
 * and Cumulus 7+1 Forms (Bedrock). Excludes Guild War completely.
 */
public final class GuildDialogMenu {

    private final HellnahCore plugin;
    private final GuildManager guildManager;

    /*
     * Creates the guild dialog UI bound to HellnahCore and GuildManager.
     */
    public GuildDialogMenu(@NotNull HellnahCore plugin, @NotNull GuildManager guildManager) {
        this.plugin = plugin;
        this.guildManager = guildManager;
    }

    /*
     * Opens the main Guild menu (either No-Guild hub or Guild Lobby).
     */
    public void openMain(@NotNull Player player) {
        Guild guild = guildManager.getPlayerGuild(player.getUniqueId());
        if (BedrockFormHook.isBedrockPlayer(player)) {
            if (guild == null) {
                openBedrockNoGuild(player);
            } else {
                openBedrockLobby(player, guild);
            }
            return;
        }
        if (guild == null) {
            openJavaNoGuild(player);
        } else {
            openJavaLobby(player, guild);
        }
    }

    /*
     * Opens the Java Native Dialog hub for players not currently in a guild.
     */
    private void openJavaNoGuild(@NotNull Player player) {
        CurrencyDefinition cur = plugin.getEconomyManager().getPrimaryCurrency();
        String title = plugin.getLanguageManager().getRaw("dialog.guild_title", player);
        Component body = TextUtil.parse(plugin.getLanguageManager().getRaw("dialog.guild_no_guild_body", player),
                Placeholder.unparsed("cost", cur.format(guildManager.getCreateCost())));

        List<Guild> invites = guildManager.getPendingInvites(player.getUniqueId());
        List<ActionButton> buttons = new ArrayList<>();
        buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.NETHERITE_SWORD,
                        Component.text(plugin.getLanguageManager().getRaw("dialog.guild_btn_create", player), NamedTextColor.WHITE)))
                .width(180)
                .action(DialogAction.customClick((view, audience) -> {
                    if (audience instanceof Player p) {
                        openJavaCreateInput(p);
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());

        buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.PAPER,
                        Component.text(plugin.getLanguageManager().getRaw("dialog.guild_btn_invites", player) + " (" + invites.size() + ")", NamedTextColor.WHITE)))
                .width(180)
                .action(DialogAction.customClick((view, audience) -> {
                    if (audience instanceof Player p) {
                        openJavaInvites(p);
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());

        buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.COMPASS,
                        Component.text(plugin.getLanguageManager().getRaw("dialog.guild_btn_browse", player), NamedTextColor.WHITE)))
                .width(180)
                .action(DialogAction.customClick((view, audience) -> {
                    if (audience instanceof Player p) {
                        openBrowse(p, false);
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());

        buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.NETHER_STAR,
                        Component.text(plugin.getLanguageManager().getRaw("dialog.guild_btn_top", player), NamedTextColor.WHITE)))
                .width(180)
                .action(DialogAction.customClick((view, audience) -> {
                    if (audience instanceof Player p) {
                        openBrowse(p, true);
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());

        DialogBase base = DialogBase.builder(Component.text(title, NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(body)))
                .build();
        Dialog dialog = Dialog.create(b -> b.empty().base(base)
                .type(DialogType.multiAction(buttons, DialogButtons.closeButton(plugin, player, 180), 2)));
        player.showDialog(dialog);
    }

    /*
     * Opens the Java Native Dialog lobby for a member's active guild.
     */
    private void openJavaLobby(@NotNull Player player, @NotNull Guild guild) {
        CurrencyDefinition cur = plugin.getEconomyManager().getPrimaryCurrency();
        String title = guild.getTag();
        Component body = TextUtil.parse(plugin.getLanguageManager().getRaw("dialog.guild_lobby_body", player),
                Placeholder.unparsed("tier", String.valueOf(guild.getTier())),
                Placeholder.unparsed("exp", guild.getExp() + "/" + guild.getRequiredExpForNextTier()),
                Placeholder.unparsed("members", guild.getMemberCount() + "/" + guild.getMaxMembers()),
                Placeholder.unparsed("online", String.valueOf(guild.getOnlineCount())),
                Placeholder.unparsed("bank", cur.format(guild.getBalance())),
                Placeholder.unparsed("kdr", guild.getFormattedKdr()),
                Placeholder.unparsed("motd", guild.getMotd().isBlank() ? "-" : guild.getMotd()));

        List<ActionButton> buttons = new ArrayList<>();
        buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.PLAYER_HEAD,
                        Component.text(plugin.getLanguageManager().getRaw("dialog.guild_btn_members", player), NamedTextColor.WHITE)))
                .width(175)
                .action(DialogAction.customClick((view, audience) -> {
                    if (audience instanceof Player p) {
                        openJavaMembers(p, guild);
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());

        buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.GOLD_INGOT,
                        Component.text(plugin.getLanguageManager().getRaw("dialog.guild_btn_bank", player), NamedTextColor.WHITE)))
                .width(175)
                .action(DialogAction.customClick((view, audience) -> {
                    if (audience instanceof Player p) {
                        openJavaBank(p, guild);
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());

        buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.RED_BED,
                        Component.text(plugin.getLanguageManager().getRaw("dialog.guild_btn_home", player), NamedTextColor.WHITE)))
                .width(175)
                .action(DialogAction.customClick((view, audience) -> {
                    if (audience instanceof Player p) {
                        BedrockFormHook.forceCloseScreen(p);
                        guildManager.teleportHome(p);
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());

        buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.NETHER_STAR,
                        Component.text(plugin.getLanguageManager().getRaw("dialog.guild_btn_cosmetics", player), NamedTextColor.WHITE)))
                .width(175)
                .action(DialogAction.customClick((view, audience) -> {
                    if (audience instanceof Player p) {
                        openCosmetics(p, guild);
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());

        buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.WRITABLE_BOOK,
                        Component.text(plugin.getLanguageManager().getRaw("dialog.guild_btn_settings", player), NamedTextColor.WHITE)))
                .width(175)
                .action(DialogAction.customClick((view, audience) -> {
                    if (audience instanceof Player p) {
                        openJavaGuildSettings(p, guild);
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());

        buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.COMPASS,
                        Component.text(plugin.getLanguageManager().getRaw("dialog.guild_btn_browse", player), NamedTextColor.WHITE)))
                .width(175)
                .action(DialogAction.customClick((view, audience) -> {
                    if (audience instanceof Player p) {
                        openBrowse(p, false);
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());

        if (guild.isLeader(player.getUniqueId())) {
            buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.BARRIER,
                            Component.text(plugin.getLanguageManager().getRaw("dialog.guild_btn_disband", player), NamedTextColor.WHITE)))
                    .width(175)
                    .action(DialogAction.customClick((view, audience) -> {
                        if (audience instanceof Player p) {
                            BedrockFormHook.forceCloseScreen(p);
                            guildManager.disbandGuild(p);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        } else {
            buttons.add(ActionButton.builder(SpriteResolver.createButtonLabel(player, Material.IRON_DOOR,
                            Component.text(plugin.getLanguageManager().getRaw("dialog.guild_btn_leave", player), NamedTextColor.WHITE)))
                    .width(175)
                    .action(DialogAction.customClick((view, audience) -> {
                        if (audience instanceof Player p) {
                            BedrockFormHook.forceCloseScreen(p);
                            guildManager.leaveGuild(p);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }

        DialogBase base = DialogBase.builder(Component.text(title, NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(body)))
                .build();
        Dialog dialog = Dialog.create(b -> b.empty().base(base)
                .type(DialogType.multiAction(buttons, DialogButtons.closeButton(plugin, player, 175), 2)));
        player.showDialog(dialog);
    }

    /*
     * Opens the Java Create Guild TextDialogInput form.
     */
    private void openJavaCreateInput(@NotNull Player player) {
        String title = plugin.getLanguageManager().getRaw("dialog.guild_btn_create", player);
        ActionButton createBtn = ActionButton.builder(Component.text(plugin.getLanguageManager().getRaw("dialog.confirm", player), NamedTextColor.GREEN))
                .width(150)
                .action(DialogAction.customClick((view, audience) -> {
                    if (audience instanceof Player p) {
                        String tag = view.getText("guild_tag");
                        String name = view.getText("guild_name");
                        if (tag != null && name != null && guildManager.createGuild(p, tag, name)) {
                            openMain(p);
                        } else {
                            openJavaNoGuild(p);
                        }
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build();

        DialogBase base = DialogBase.builder(Component.text(title, NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .inputs(List.of(
                        DialogInput.text("guild_tag", Component.text(plugin.getLanguageManager().getRaw("dialog.guild_input_tag", player), NamedTextColor.GRAY)).maxLength(8).build(),
                        DialogInput.text("guild_name", Component.text(plugin.getLanguageManager().getRaw("dialog.guild_input_name", player), NamedTextColor.GRAY)).maxLength(24).build()
                ))
                .build();
        List<ActionButton> btns = List.of(createBtn, DialogButtons.backButton(plugin, player, 150, () -> openJavaNoGuild(player)));
        Dialog dialog = Dialog.create(b -> b.empty().base(base)
                .type(DialogType.multiAction(btns, DialogButtons.closeButton(plugin, player, 150), 2)));
        player.showDialog(dialog);
    }

    /*
     * Opens pending guild invitations for Java Edition.
     */
    private void openJavaInvites(@NotNull Player player) {
        List<Guild> invites = guildManager.getPendingInvites(player.getUniqueId());
        List<ActionButton> buttons = new ArrayList<>();
        for (Guild g : invites) {
            buttons.add(ActionButton.builder(Component.text(g.getTag(), NamedTextColor.WHITE))
                    .width(180)
                    .action(DialogAction.customClick((view, audience) -> {
                        if (audience instanceof Player p) {
                            guildManager.joinGuild(p, g);
                            openMain(p);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }
        buttons.add(DialogButtons.backButton(plugin, player, 180, () -> openJavaNoGuild(player)));
        DialogBase base = DialogBase.builder(Component.text(plugin.getLanguageManager().getRaw("dialog.guild_btn_invites", player), NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(TextUtil.parse(invites.isEmpty()
                        ? plugin.getLanguageManager().getRaw("dialog.guild_no_invites", player)
                        : plugin.getLanguageManager().getRaw("dialog.guild_invites_body", player)))))
                .build();
        Dialog dialog = Dialog.create(b -> b.empty().base(base)
                .type(DialogType.multiAction(buttons, DialogButtons.closeButton(plugin, player, 180), 1)));
        player.showDialog(dialog);
    }

    /*
     * Opens member roster and quick management actions for a guild.
     */
    private void openJavaMembers(@NotNull Player player, @NotNull Guild guild) {
        List<GuildMember> sorted = guild.getMembersMap().values().stream()
                .sorted(Comparator.comparingInt((GuildMember m) -> m.getRole().getLevel()).reversed())
                .toList();
        List<ActionButton> buttons = new ArrayList<>();
        for (GuildMember mem : sorted) {
            String roleName = plugin.getLanguageManager().getRaw(mem.getRole().getLangKey(), player);
            boolean online = Bukkit.getPlayer(mem.getPlayerUuid()) != null;
            Component headSprite = SpriteResolver.renderPlayerHead(mem.getPlayerUuid(), mem.getPlayerName());
            Component nameComp = Component.text(mem.getPlayerName() + " [" + roleName + "]",
                    online ? NamedTextColor.GREEN : NamedTextColor.GRAY);
            buttons.add(ActionButton.builder(headSprite.append(Component.space()).append(nameComp))
                    .width(180)
                    .tooltip(Component.text("K/D: " + mem.getKills() + "/" + mem.getDeaths(), NamedTextColor.GRAY))
                    .action(DialogAction.customClick((view, audience) -> {
                        if (audience instanceof Player p) {
                            openJavaMemberActions(p, guild, mem);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }
        buttons.add(DialogButtons.backButton(plugin, player, 180, () -> openJavaLobby(player, guild)));

        DialogBase base = DialogBase.builder(Component.text(plugin.getLanguageManager().getRaw("dialog.guild_btn_members", player), NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(TextUtil.parse("<gray>" + guild.getMemberCount() + "/" + guild.getMaxMembers() + "</gray>"))))
                .build();
        Dialog dialog = Dialog.create(b -> b.empty().base(base)
                .type(DialogType.multiAction(buttons, DialogButtons.closeButton(plugin, player, 180), 2)));
        player.showDialog(dialog);
    }

    /*
     * Opens Promote / Demote / Kick controls for a selected guild member.
     */
    private void openJavaMemberActions(@NotNull Player player, @NotNull Guild guild, @NotNull GuildMember target) {
        List<ActionButton> buttons = new ArrayList<>();
        if (!target.getPlayerUuid().equals(player.getUniqueId())) {
            buttons.add(ActionButton.builder(Component.text(plugin.getLanguageManager().getRaw("dialog.guild_btn_promote", player), NamedTextColor.GREEN))
                    .width(150)
                    .action(DialogAction.customClick((view, audience) -> {
                        if (audience instanceof Player p) {
                            guildManager.promoteMember(p, target.getPlayerUuid());
                            openJavaMembers(p, guild);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
            buttons.add(ActionButton.builder(Component.text(plugin.getLanguageManager().getRaw("dialog.guild_btn_demote", player), NamedTextColor.YELLOW))
                    .width(150)
                    .action(DialogAction.customClick((view, audience) -> {
                        if (audience instanceof Player p) {
                            guildManager.demoteMember(p, target.getPlayerUuid());
                            openJavaMembers(p, guild);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
            buttons.add(ActionButton.builder(Component.text(plugin.getLanguageManager().getRaw("dialog.guild_btn_kick", player), NamedTextColor.RED))
                    .width(150)
                    .action(DialogAction.customClick((view, audience) -> {
                        if (audience instanceof Player p) {
                            guildManager.kickMember(p, target.getPlayerUuid());
                            openJavaMembers(p, guild);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }
        buttons.add(DialogButtons.backButton(plugin, player, 150, () -> openJavaMembers(player, guild)));

        DialogBase base = DialogBase.builder(Component.text(target.getPlayerName(), NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .build();
        Dialog dialog = Dialog.create(b -> b.empty().base(base)
                .type(DialogType.multiAction(buttons, DialogButtons.closeButton(plugin, player, 150), 2)));
        player.showDialog(dialog);
    }

    /*
     * Opens the Guild Bank Deposit/Withdraw/Slot Upgrade dialog for Java Edition.
     */
    private void openJavaBank(@NotNull Player player, @NotNull Guild guild) {
        CurrencyDefinition cur = plugin.getEconomyManager().getPrimaryCurrency();
        List<ActionButton> buttons = new ArrayList<>();
        buttons.add(ActionButton.builder(Component.text(plugin.getLanguageManager().getRaw("dialog.guild_btn_deposit", player), NamedTextColor.GREEN))
                .width(150)
                .action(DialogAction.customClick((view, audience) -> {
                    if (audience instanceof Player p) {
                        double amt = parsePositive(view.getText("bank_amount"));
                        if (amt > 0.0) {
                            guildManager.depositMoney(p, amt);
                        }
                        openJavaBank(p, guild);
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());
        buttons.add(ActionButton.builder(Component.text(plugin.getLanguageManager().getRaw("dialog.guild_btn_withdraw", player), NamedTextColor.YELLOW))
                .width(150)
                .action(DialogAction.customClick((view, audience) -> {
                    if (audience instanceof Player p) {
                        double amt = parsePositive(view.getText("bank_amount"));
                        if (amt > 0.0) {
                            guildManager.withdrawMoney(p, amt);
                        }
                        openJavaBank(p, guild);
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());
        buttons.add(ActionButton.builder(Component.text(plugin.getLanguageManager().getRaw("dialog.guild_btn_upgrade_slot", player)
                        + " (" + cur.format(guildManager.getExtraSlotCost()) + ")", NamedTextColor.AQUA))
                .width(150)
                .action(DialogAction.customClick((view, audience) -> {
                    if (audience instanceof Player p) {
                        guildManager.upgradeMemberSlot(p);
                        openJavaBank(p, guild);
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());
        buttons.add(DialogButtons.backButton(plugin, player, 150, () -> openJavaLobby(player, guild)));

        DialogBase base = DialogBase.builder(Component.text(plugin.getLanguageManager().getRaw("dialog.guild_btn_bank", player), NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(TextUtil.parse("<gray>" + cur.format(guild.getBalance()) + "</gray>"))))
                .inputs(List.of(DialogInput.text("bank_amount",
                        Component.text(plugin.getLanguageManager().getRaw("dialog.guild_input_amount", player), NamedTextColor.GRAY)).initial("100").maxLength(12).build()))
                .build();
        Dialog dialog = Dialog.create(b -> b.empty().base(base)
                .type(DialogType.multiAction(buttons, DialogButtons.closeButton(plugin, player, 150), 2)));
        player.showDialog(dialog);
    }

    /*
     * Opens Guild Settings (Set Home, Friendly Fire, Open Join, Guild Chat) for Java Edition.
     */
    private void openJavaGuildSettings(@NotNull Player player, @NotNull Guild guild) {
        String onText = plugin.getLanguageManager().getRaw("dialog.state_on", player);
        String offText = plugin.getLanguageManager().getRaw("dialog.state_off", player);

        List<ActionButton> buttons = new ArrayList<>();
        buttons.add(ActionButton.builder(Component.text(plugin.getLanguageManager().getRaw("dialog.guild_btn_sethome", player), NamedTextColor.GREEN))
                .width(180)
                .action(DialogAction.customClick((view, audience) -> {
                    if (audience instanceof Player p) {
                        guildManager.setHome(p);
                        openJavaGuildSettings(p, guild);
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());

        buttons.add(ActionButton.builder(TextUtil.parse("<white>" + TextUtil.escape(plugin.getLanguageManager().getRaw("dialog.guild_btn_ff", player))
                        + ": </white>" + (guild.isFriendlyFire() ? "<#00E676>" + onText + "</#00E676>" : "<#D90429>" + offText + "</#D90429>")))
                .width(180)
                .action(DialogAction.customClick((view, audience) -> {
                    if (audience instanceof Player p) {
                        guildManager.toggleFriendlyFire(p);
                        openJavaGuildSettings(p, guild);
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());

        buttons.add(ActionButton.builder(TextUtil.parse("<white>" + TextUtil.escape(plugin.getLanguageManager().getRaw("dialog.guild_btn_open_join", player))
                        + ": </white>" + (guild.isOpenJoin() ? "<#00E676>" + onText + "</#00E676>" : "<#D90429>" + offText + "</#D90429>")))
                .width(180)
                .action(DialogAction.customClick((view, audience) -> {
                    if (audience instanceof Player p) {
                        guildManager.toggleOpenJoin(p);
                        openJavaGuildSettings(p, guild);
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());

        boolean gcOn = guildManager.isGuildChatToggled(player.getUniqueId());
        buttons.add(ActionButton.builder(TextUtil.parse("<white>" + TextUtil.escape(plugin.getLanguageManager().getRaw("dialog.guild_btn_chat_toggle", player))
                        + ": </white>" + (gcOn ? "<#00E676>" + onText + "</#00E676>" : "<#D90429>" + offText + "</#D90429>")))
                .width(180)
                .action(DialogAction.customClick((view, audience) -> {
                    if (audience instanceof Player p) {
                        guildManager.toggleGuildChat(p);
                        openJavaGuildSettings(p, guild);
                    }
                }, DialogButtons.CALLBACK_OPTIONS))
                .build());

        buttons.add(DialogButtons.backButton(plugin, player, 180, () -> openJavaLobby(player, guild)));

        DialogBase base = DialogBase.builder(Component.text(plugin.getLanguageManager().getRaw("dialog.guild_btn_settings", player), NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .build();
        Dialog dialog = Dialog.create(b -> b.empty().base(base)
                .type(DialogType.multiAction(buttons, DialogButtons.closeButton(plugin, player, 180), 2)));
        player.showDialog(dialog);
    }

    /*
     * Opens the guild directory / leaderboard list for both Java and Bedrock players.
     */
    public void openBrowse(@NotNull Player player, boolean byKdr) {
        List<Guild> list = guildManager.getSortedGuilds(byKdr);
        String title = plugin.getLanguageManager().getRaw(byKdr ? "dialog.guild_btn_top" : "dialog.guild_btn_browse", player);
        if (BedrockFormHook.isBedrockPlayer(player)) {
            SimpleForm.Builder fb = SimpleForm.builder()
                    .title(BedrockColorUtil.sanitizeTitleText(title))
                    .content(BedrockColorUtil.sanitizeBodyText(list.isEmpty()
                            ? plugin.getLanguageManager().getRaw("dialog.guild_empty_list", player)
                            : plugin.getLanguageManager().getRaw("dialog.guild_browse_body", player)));
            for (Guild g : list.stream().limit(15).toList()) {
                fb.button(BedrockColorUtil.sanitizeButtonText(g.getTag() + " (Lv." + g.getTier() + ")"));
            }
            fb.button(BedrockColorUtil.sanitizeButtonText(plugin.getLanguageManager().getRaw("dialog.back", player)));
            fb.closedOrInvalidResultHandler(() -> BedrockFormHook.forceCloseScreen(player));
            fb.validResultHandler(res -> {
                int idx = res.clickedButtonId();
                if (idx >= 0 && idx < Math.min(15, list.size())) {
                    Guild chosen = list.get(idx);
                    if (chosen.isOpenJoin() && guildManager.getPlayerGuild(player.getUniqueId()) == null) {
                        guildManager.joinGuild(player, chosen);
                    }
                    openMain(player);
                } else {
                    openMain(player);
                }
            });
            BedrockFormHook.sendForm(player, fb.build());
            return;
        }

        List<ActionButton> buttons = new ArrayList<>();
        for (Guild g : list.stream().limit(15).toList()) {
            Component tip = TextUtil.parse("<white>" + TextUtil.escape(g.getTag()) + "</white>\n"
                    + "<gray>Tier: <white>" + g.getTier() + "</white> | Members: <white>" + g.getMemberCount() + "/" + g.getMaxMembers() + "</white>\n"
                    + "KDR: <white>" + g.getFormattedKdr() + "</white> | Open: <white>" + (g.isOpenJoin() ? "ON" : "OFF") + "</white></gray>");
            buttons.add(ActionButton.builder(Component.text(g.getTag(), NamedTextColor.WHITE))
                    .width(180)
                    .tooltip(tip)
                    .action(DialogAction.customClick((view, audience) -> {
                        if (audience instanceof Player p && g.isOpenJoin() && guildManager.getPlayerGuild(p.getUniqueId()) == null) {
                            guildManager.joinGuild(p, g);
                            openMain(p);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }
        buttons.add(DialogButtons.backButton(plugin, player, 180, () -> openMain(player)));

        DialogBase base = DialogBase.builder(Component.text(title, NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(TextUtil.parse(list.isEmpty()
                        ? plugin.getLanguageManager().getRaw("dialog.guild_empty_list", player)
                        : plugin.getLanguageManager().getRaw("dialog.guild_browse_body", player)))))
                .build();
        Dialog dialog = Dialog.create(b -> b.empty().base(base)
                .type(DialogType.multiAction(buttons, DialogButtons.closeButton(plugin, player, 180), 2)));
        player.showDialog(dialog);
    }

    /*
     * Descriptor for an individual Guild Benefit option displayed in the Benefits dialog.
     */
    private record BenefitOption(@NotNull String kind,
                                 @NotNull String value,
                                 @NotNull String displayName,
                                 @NotNull String previewMiniMessage,
                                 @NotNull String categoryKey,
                                 int requiredLevel,
                                 @NotNull Material icon) {
    }

    /*
     * Opens the Guild Benefits hub without an initial inline feedback banner.
     */
    public void openCosmetics(@NotNull Player player, @NotNull Guild guild) {
        openCosmetics(player, guild, null);
    }

    /*
     * Opens the Guild Benefits hub (Lv.2 Tag Colors, Lv.3 Emblems, Lv.5 Auras, Lv.7 Gradients, Lv.10 Kill Effects)
     * with sprite icons, live color previews, level tooltips, and inline dialog feedback.
     */
    public void openCosmetics(@NotNull Player player, @NotNull Guild guild, @Nullable String feedbackMiniMessage) {
        String title = plugin.getLanguageManager().getRaw("dialog.guild_btn_cosmetics", player);
        String bodyRaw = plugin.getLanguageManager().getRaw("dialog.guild_cosmetics_body", player);
        if (feedbackMiniMessage != null && !feedbackMiniMessage.isBlank()) {
            bodyRaw = feedbackMiniMessage + "\n\n" + bodyRaw;
        }
        Component body = TextUtil.parse(bodyRaw,
                Placeholder.unparsed("tier", String.valueOf(guild.getTier())),
                Placeholder.unparsed("color", guild.getTagColor()),
                Placeholder.unparsed("emblem", guild.getEmblem().isBlank() ? "-" : guild.getEmblem()),
                Placeholder.unparsed("particle", guild.getParticleEffect()),
                Placeholder.unparsed("gradient", guild.getTagGradient()),
                Placeholder.unparsed("killeffect", guild.getKillEffect()));

        List<BenefitOption> options = List.of(
                new BenefitOption("color", "GOLD", "Gold Tag", "<#FFD166>Gold Tag</#FFD166>", "dialog.guild_cat_color", 2, Material.YELLOW_DYE),
                new BenefitOption("color", "RED", "Crimson Tag", "<#ff2a2a>Crimson Tag</#ff2a2a>", "dialog.guild_cat_color", 2, Material.RED_DYE),
                new BenefitOption("color", "AQUA", "Aqua Tag", "<#48CAE4>Aqua Tag</#48CAE4>", "dialog.guild_cat_color", 2, Material.LIGHT_BLUE_DYE),
                new BenefitOption("color", "GREEN", "Emerald Tag", "<#00E676>Emerald Tag</#00E676>", "dialog.guild_cat_color", 2, Material.LIME_DYE),
                new BenefitOption("color", "PURPLE", "Amethyst Tag", "<#C77DFF>Amethyst Tag</#C77DFF>", "dialog.guild_cat_color", 2, Material.PURPLE_DYE),
                new BenefitOption("emblem", "⚔", "Sword Emblem", "<white>⚔ Sword Emblem</white>", "dialog.guild_cat_emblem", 3, Material.IRON_SWORD),
                new BenefitOption("emblem", "✦", "Star Emblem", "<white>✦ Star Emblem</white>", "dialog.guild_cat_emblem", 3, Material.NETHER_STAR),
                new BenefitOption("emblem", "♛", "Crown Emblem", "<white>♛ Crown Emblem</white>", "dialog.guild_cat_emblem", 3, Material.GOLDEN_HELMET),
                new BenefitOption("emblem", "NONE", "Reset Emblem", "<white>Reset Emblem</white>", "dialog.guild_cat_emblem", 3, Material.BARRIER),
                new BenefitOption("particle", "FLAME", "Flame Aura", "<#FF8C42>Flame Aura</#FF8C42>", "dialog.guild_cat_aura", 5, Material.BLAZE_POWDER),
                new BenefitOption("particle", "ENCHANT", "Arcane Aura", "<#A8DADC>Arcane Aura</#A8DADC>", "dialog.guild_cat_aura", 5, Material.ENCHANTED_BOOK),
                new BenefitOption("particle", "CHERRY", "Sakura Aura", "<#FF99C8>Sakura Aura</#FF99C8>", "dialog.guild_cat_aura", 5, Material.PINK_DYE),
                new BenefitOption("particle", "SOUL", "Soul Aura", "<#48CAE4>Soul Aura</#48CAE4>", "dialog.guild_cat_aura", 5, Material.SOUL_LANTERN),
                new BenefitOption("particle", "NONE", "Disable Aura", "<white>Disable Aura</white>", "dialog.guild_cat_aura", 5, Material.BARRIER),
                new BenefitOption("gradient", "CRIMSON", "Crimson Flare", "<gradient:#ff2a2a:#ff8c42>Crimson Flare</gradient>", "dialog.guild_cat_gradient", 7, Material.MAGMA_CREAM),
                new BenefitOption("gradient", "OCEAN", "Ocean Wave", "<gradient:#00b4d8:#90e0ef>Ocean Wave</gradient>", "dialog.guild_cat_gradient", 7, Material.HEART_OF_THE_SEA),
                new BenefitOption("gradient", "EMERALD", "Emerald Pulse", "<gradient:#00e676:#a8ff78>Emerald Pulse</gradient>", "dialog.guild_cat_gradient", 7, Material.EMERALD),
                new BenefitOption("gradient", "ROYAL", "Royal Prism", "<gradient:#7b2cbf:#f72585>Royal Prism</gradient>", "dialog.guild_cat_gradient", 7, Material.AMETHYST_SHARD),
                new BenefitOption("gradient", "MYTHIC", "Mythic Dawn", "<gradient:#ff2a2a:#ffd166>Mythic Dawn</gradient>", "dialog.guild_cat_gradient", 7, Material.FIRE_CHARGE),
                new BenefitOption("killeffect", "LIGHTNING", "Lightning Strike", "<#FFD166>Lightning Strike</#FFD166>", "dialog.guild_cat_kill", 10, Material.TRIDENT),
                new BenefitOption("killeffect", "TOTEM", "Totem Burst", "<#00E676>Totem Burst</#00E676>", "dialog.guild_cat_kill", 10, Material.TOTEM_OF_UNDYING),
                new BenefitOption("killeffect", "NONE", "Disable Kill FX", "<white>Disable Kill FX</white>", "dialog.guild_cat_kill", 10, Material.BARRIER)
        );

        if (BedrockFormHook.isBedrockPlayer(player)) {
            SimpleForm.Builder fb = SimpleForm.builder()
                    .title(BedrockColorUtil.sanitizeTitleText(title))
                    .content(BedrockColorUtil.sanitizeBodyText(BedrockColorUtil.toBedrockText(body)));
            for (BenefitOption opt : options) {
                boolean unlocked = guild.getTier() >= opt.requiredLevel();
                boolean active = isBenefitActive(guild, opt);
                String tag = active ? " (ON)" : (unlocked ? "" : " (Lv." + opt.requiredLevel() + ")");
                fb.button(BedrockColorUtil.sanitizeButtonText(opt.displayName() + tag),
                        FormImage.Type.URL, BedrockColorUtil.materialTexture(opt.icon()));
            }
            fb.button(BedrockColorUtil.sanitizeButtonText(plugin.getLanguageManager().getRaw("dialog.back", player)));
            fb.closedOrInvalidResultHandler(() -> BedrockFormHook.forceCloseScreen(player));
            fb.validResultHandler(res -> {
                int idx = res.clickedButtonId();
                if (idx >= 0 && idx < options.size()) {
                    BenefitOption chosen = options.get(idx);
                    GuildManager.CosmeticResult result = guildManager.setCosmetic(player, chosen.kind(), chosen.value(), false);
                    playBenefitSound(player, result.success());
                    String fbMsg = result.success()
                            ? plugin.getLanguageManager().getRaw("dialog.guild_benefit_equipped_fb", player).replace("<value>", chosen.displayName())
                            : result.feedbackMiniMessage();
                    openCosmetics(player, guild, fbMsg);
                } else {
                    openMain(player);
                }
            });
            BedrockFormHook.sendForm(player, fb.build());
            return;
        }

        List<ActionButton> buttons = new ArrayList<>();
        for (BenefitOption opt : options) {
            boolean unlocked = guild.getTier() >= opt.requiredLevel();
            boolean active = isBenefitActive(guild, opt);
            String textRaw = unlocked
                    ? (active ? opt.previewMiniMessage() + " <#00E676>✔</#00E676>" : opt.previewMiniMessage())
                    : "<gray>" + TextUtil.escape(opt.displayName()) + "</gray>";
            Component label = SpriteResolver.createButtonLabel(player, opt.icon(), TextUtil.parse(textRaw));

            String catName = plugin.getLanguageManager().getRaw(opt.categoryKey(), player);
            String reqColor = unlocked ? "<#00E676>" : "<#ff2a2a>";
            String statusText = active
                    ? "<#00E676>" + TextUtil.escape(plugin.getLanguageManager().getRaw("dialog.guild_benefit_status_active", player)) + "</#00E676>"
                    : (unlocked
                    ? "<#55FF55>" + TextUtil.escape(plugin.getLanguageManager().getRaw("dialog.guild_benefit_status_unlocked", player)) + "</#55FF55>"
                    : "<#ff2a2a>" + TextUtil.escape(plugin.getLanguageManager().getRaw("dialog.guild_benefit_status_locked", player)) + "</#ff2a2a>");
            Component tip = TextUtil.parse(plugin.getLanguageManager().getRaw("dialog.guild_benefit_tooltip", player),
                    Placeholder.unparsed("name", opt.displayName()),
                    Placeholder.unparsed("category", catName),
                    Placeholder.parsed("req", reqColor + "Guild Lv. " + opt.requiredLevel() + "</" + reqColor.substring(1)),
                    Placeholder.parsed("status", statusText));

            buttons.add(ActionButton.builder(label)
                    .width(170)
                    .tooltip(tip)
                    .action(DialogAction.customClick((v, a) -> {
                        if (a instanceof Player p) {
                            GuildManager.CosmeticResult result = guildManager.setCosmetic(p, opt.kind(), opt.value(), false);
                            playBenefitSound(p, result.success());
                            String fbMsg = result.success()
                                    ? plugin.getLanguageManager().getRaw("dialog.guild_benefit_equipped_fb", p).replace("<value>", opt.displayName())
                                    : result.feedbackMiniMessage();
                            openCosmetics(p, guild, fbMsg);
                        }
                    }, DialogButtons.CALLBACK_OPTIONS))
                    .build());
        }
        buttons.add(DialogButtons.backButton(plugin, player, 170, () -> openMain(player)));
        DialogBase base = DialogBase.builder(Component.text(title, NamedTextColor.WHITE))
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(body)))
                .build();
        Dialog dialog = Dialog.create(b -> b.empty().base(base)
                .type(DialogType.multiAction(buttons, DialogButtons.closeButton(plugin, player, 170), 2)));
        player.showDialog(dialog);
    }

    /*
     * Checks whether a specific Guild Benefit option is currently active on the guild.
     */
    private boolean isBenefitActive(@NotNull Guild guild, @NotNull BenefitOption opt) {
        if ("NONE".equalsIgnoreCase(opt.value())) {
            return false;
        }
        return switch (opt.kind()) {
            case "color" -> "NONE".equalsIgnoreCase(guild.getTagGradient()) && guild.getTagColor().equalsIgnoreCase(opt.value());
            case "emblem" -> guild.getEmblem().equals(opt.value());
            case "particle" -> guild.getParticleEffect().equalsIgnoreCase(opt.value());
            case "gradient" -> guild.getTagGradient().equalsIgnoreCase(opt.value());
            case "killeffect" -> guild.getKillEffect().equalsIgnoreCase(opt.value());
            default -> false;
        };
    }

    /*
     * Plays a subtle UI feedback chime for Guild Benefit clicks.
     */
    private void playBenefitSound(@NotNull Player player, boolean success) {
        if (plugin.getPlayerDataManager().getOrCreate(player).isServerSoundsEnabled()) {
            player.playSound(player.getLocation(),
                    success ? Sound.ENTITY_EXPERIENCE_ORB_PICKUP : Sound.ENTITY_VILLAGER_NO,
                    0.6f, success ? 1.3f : 1.0f);
        }
    }

    /*
     * Opens the Bedrock 7+1 SimpleForm hub for guildless players.
     */
    private void openBedrockNoGuild(@NotNull Player player) {
        CurrencyDefinition cur = plugin.getEconomyManager().getPrimaryCurrency();
        String title = BedrockColorUtil.sanitizeTitleText(plugin.getLanguageManager().getRaw("dialog.guild_title", player));
        String content = BedrockColorUtil.sanitizeBodyText(plugin.getLanguageManager().getRaw("dialog.guild_no_guild_body", player)
                .replace("<cost>", cur.format(guildManager.getCreateCost())));
        List<Guild> invites = guildManager.getPendingInvites(player.getUniqueId());

        SimpleForm form = SimpleForm.builder()
                .title(title)
                .content(content)
                .button(BedrockColorUtil.sanitizeButtonText(plugin.getLanguageManager().getRaw("dialog.guild_btn_create", player)),
                        FormImage.Type.URL, BedrockColorUtil.itemTexture("netherite_sword"))
                .button(BedrockColorUtil.sanitizeButtonText(plugin.getLanguageManager().getRaw("dialog.guild_btn_invites", player) + " (" + invites.size() + ")"),
                        FormImage.Type.URL, BedrockColorUtil.itemTexture("paper"))
                .button(BedrockColorUtil.sanitizeButtonText(plugin.getLanguageManager().getRaw("dialog.guild_btn_browse", player)),
                        FormImage.Type.URL, BedrockColorUtil.itemTexture("compass"))
                .button(BedrockColorUtil.sanitizeButtonText(plugin.getLanguageManager().getRaw("dialog.guild_btn_top", player)),
                        FormImage.Type.URL, BedrockColorUtil.itemTexture("nether_star"))
                .button(BedrockColorUtil.sanitizeButtonText(plugin.getLanguageManager().getRaw("dialog.close", player)))
                .closedOrInvalidResultHandler(() -> BedrockFormHook.forceCloseScreen(player))
                .validResultHandler(res -> {
                    switch (res.clickedButtonId()) {
                        case 0 -> openBedrockCreateInput(player);
                        case 1 -> {
                            if (!invites.isEmpty()) {
                                guildManager.joinGuild(player, invites.getFirst());
                                openMain(player);
                            } else {
                                openBedrockNoGuild(player);
                            }
                        }
                        case 2 -> openBrowse(player, false);
                        case 3 -> openBrowse(player, true);
                        default -> BedrockFormHook.forceCloseScreen(player);
                    }
                })
                .build();
        BedrockFormHook.sendForm(player, form);
    }

    /*
     * Opens the Bedrock CustomForm Create Guild input screen.
     */
    private void openBedrockCreateInput(@NotNull Player player) {
        CustomForm form = CustomForm.builder()
                .title(BedrockColorUtil.sanitizeTitleText(plugin.getLanguageManager().getRaw("dialog.guild_btn_create", player)))
                .input("§f" + plugin.getLanguageManager().getRaw("dialog.guild_input_tag", player), "HN")
                .input("§f" + plugin.getLanguageManager().getRaw("dialog.guild_input_name", player), "Hellnah")
                .closedOrInvalidResultHandler(() -> openBedrockNoGuild(player))
                .validResultHandler(res -> {
                    String tag = res.asInput(0);
                    String name = res.asInput(1);
                    if (tag != null && name != null) {
                        guildManager.createGuild(player, tag, name);
                    }
                    openMain(player);
                })
                .build();
        BedrockFormHook.sendForm(player, form);
    }

    /*
     * Opens the Bedrock 7+1 SimpleForm Guild Lobby.
     */
    private void openBedrockLobby(@NotNull Player player, @NotNull Guild guild) {
        CurrencyDefinition cur = plugin.getEconomyManager().getPrimaryCurrency();
        String title = BedrockColorUtil.sanitizeTitleText(guild.getTag());
        String content = BedrockColorUtil.sanitizeBodyText(
                "§7Tier: §f" + guild.getTier() + " (" + guild.getProgressPercent() + "%)\n"
                        + "§7Members: §f" + guild.getMemberCount() + "/" + guild.getMaxMembers() + "\n"
                        + "§7Bank: §a" + cur.format(guild.getBalance()) + " §7KDR: §e" + guild.getFormattedKdr());

        SimpleForm form = SimpleForm.builder()
                .title(title)
                .content(content)
                .button(BedrockColorUtil.sanitizeButtonText(plugin.getLanguageManager().getRaw("dialog.guild_btn_home", player)),
                        FormImage.Type.URL, BedrockColorUtil.itemTexture("red_bed"))
                .button(BedrockColorUtil.sanitizeButtonText(plugin.getLanguageManager().getRaw("dialog.guild_btn_cosmetics", player)),
                        FormImage.Type.URL, BedrockColorUtil.itemTexture("nether_star"))
                .button(BedrockColorUtil.sanitizeButtonText(plugin.getLanguageManager().getRaw("dialog.guild_btn_sethome", player)),
                        FormImage.Type.URL, BedrockColorUtil.itemTexture("compass"))
                .button(BedrockColorUtil.sanitizeToggleButtonText(
                        plugin.getLanguageManager().getRaw("dialog.guild_btn_chat_toggle", player),
                        guildManager.isGuildChatToggled(player.getUniqueId())))
                .button(BedrockColorUtil.sanitizeButtonText(plugin.getLanguageManager().getRaw("dialog.guild_btn_browse", player)))
                .button(BedrockColorUtil.sanitizeButtonText(plugin.getLanguageManager().getRaw(
                        guild.isLeader(player.getUniqueId()) ? "dialog.guild_btn_disband" : "dialog.guild_btn_leave", player)))
                .button(BedrockColorUtil.sanitizeButtonText(plugin.getLanguageManager().getRaw("dialog.close", player)))
                .closedOrInvalidResultHandler(() -> BedrockFormHook.forceCloseScreen(player))
                .validResultHandler(res -> {
                    switch (res.clickedButtonId()) {
                        case 0 -> {
                            BedrockFormHook.forceCloseScreen(player);
                            guildManager.teleportHome(player);
                        }
                        case 1 -> openCosmetics(player, guild);
                        case 2 -> {
                            guildManager.setHome(player);
                            openBedrockLobby(player, guild);
                        }
                        case 3 -> {
                            guildManager.toggleGuildChat(player);
                            openBedrockLobby(player, guild);
                        }
                        case 4 -> openBrowse(player, false);
                        case 5 -> {
                            BedrockFormHook.forceCloseScreen(player);
                            if (guild.isLeader(player.getUniqueId())) {
                                guildManager.disbandGuild(player);
                            } else {
                                guildManager.leaveGuild(player);
                            }
                        }
                        default -> BedrockFormHook.forceCloseScreen(player);
                    }
                })
                .build();
        BedrockFormHook.sendForm(player, form);
    }

    /*
     * Parses a positive double safely from text input.
     */
    private double parsePositive(String raw) {
        if (raw == null || raw.isBlank()) {
            return 0.0;
        }
        try {
            double val = Double.parseDouble(raw.trim());
            return val > 0.0 ? val : 0.0;
        } catch (NumberFormatException e) {
            return 0.0;
        }
    }
}
