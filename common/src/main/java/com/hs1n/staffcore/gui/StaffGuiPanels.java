package com.hs1n.staffcore.gui;

import com.hs1n.heynightlib.util.SkinResolver;
import com.hs1n.staffcore.audit.AuditCategory;
import com.hs1n.staffcore.audit.AuditEntry;
import com.hs1n.staffcore.audit.StaffAuditManager;
import com.hs1n.staffcore.auth.ManualFreezeManager;
import com.hs1n.staffcore.auth.PinGateManager;
import com.hs1n.staffcore.compat.StaffCompat;
import com.hs1n.staffcore.config.ColorTheme;
import com.hs1n.staffcore.config.StaffCoreConfig;
import com.hs1n.staffcore.config.StaffGroup;
import com.hs1n.staffcore.config.StaffStyle;
import com.hs1n.staffcore.disguise.DisguiseManager;
import com.hs1n.staffcore.disguise.MobDisguiseManager;
import com.hs1n.staffcore.duty.DutyManager;
import com.hs1n.staffcore.i18n.StaffLang;
import com.hs1n.staffcore.punish.PunishmentManager;
import com.hs1n.staffcore.staff.PlayerRecordManager;
import com.hs1n.staffcore.staff.StaffChatManager;
import com.hs1n.staffcore.staff.StaffPermissions;
import com.hs1n.staffcore.staff.StaffProfile;
import com.hs1n.staffcore.staff.StaffProfileManager;
import com.hs1n.staffcore.troll.MediaTrollManager;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.PlayerEnderChestContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

public final class StaffGuiPanels {
    public static final int RANK_ICON_CMD_MODER = 4101;
    public static final int RANK_ICON_CMD_ADMIN = 4102;
    public static final int RANK_ICON_CMD_OWNER = 4103;

    private static final int PAGE_SIZE = 45;
    private static final int[] MEDIA_MOB_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24
    };
    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
            .withZone(ZoneId.systemDefault());

    private StaffGuiPanels() {
    }

    public static int rankCustomModelData(StaffGroup group) {
        if (group == null) {
            return RANK_ICON_CMD_MODER;
        }
        return switch (group) {
            case MEDIA -> 0;
            case MODER -> RANK_ICON_CMD_MODER;
            case ADMIN -> RANK_ICON_CMD_ADMIN;
            case OWNER -> RANK_ICON_CMD_OWNER;
        };
    }

    public static Item rankFallbackItem(StaffGroup group) {
        if (group == null) {
            return Items.IRON_INGOT;
        }
        return switch (group) {
            case MEDIA -> Items.AMETHYST_SHARD;
            case MODER -> Items.IRON_INGOT;
            case ADMIN -> Items.GOLD_INGOT;
            case OWNER -> Items.NETHER_STAR;
        };
    }

    public static GuiItemBuilder rankIconBuilder(StaffGroup group) {
        GuiItemBuilder builder = GuiItemBuilder.of(rankFallbackItem(group));
        int cmd = rankCustomModelData(group);
        if (cmd > 0) {
            builder.customModelData(cmd);
        }
        return builder;
    }

    private static String tr(ServerPlayer viewer, String key, Object... args) {
        return StaffLang.tr(viewer, key, args);
    }

    private static void setPlayerHeadButton(
            StaffGuiMenu menu,
            int slot,
            ServerPlayer viewer,
            MinecraftServer server,
            String skinName,
            UUID knownUuid,
            ItemStack decoratedHead,
            Consumer<StaffGuiMenu.GuiClick> onClick
    ) {
        ItemStack initial = SkinResolver.applyToHead(
                server,
                decoratedHead,
                skinName,
                knownUuid,
                updated -> menu.updateSlotItemIfOpen(viewer, slot, updated)
        );
        menu.setButton(slot, initial, onClick);
    }

    private static void setPlayerHeadDisplay(
            StaffGuiMenu menu,
            int slot,
            ServerPlayer viewer,
            MinecraftServer server,
            String skinName,
            UUID knownUuid,
            ItemStack decoratedHead
    ) {
        setPlayerHeadButton(menu, slot, viewer, server, skinName, knownUuid, decoratedHead, null);
    }

    private static String resolveSkinLookupName(ServerPlayer viewer, ServerPlayer target) {
        String realName = StaffCompat.getPlayerName(target);
        StaffProfile profile = StaffProfileManager.getActive(target);
        if (profile == null || StaffPermissions.canSeeRealIdentity(viewer, target) || StaffPermissions.isModerOrAbove(viewer)) {
            return realName;
        }
        String alias = DisguiseManager.getOutsideDutyAlias(target.getUUID());
        if (alias != null && DisguiseManager.isAdminMaskedOutsideDuty(profile, target.getUUID())) {
            return alias;
        }
        if (DutyManager.isOnDuty(target) && DisguiseManager.shouldDisguiseOnDuty(profile)) {
            String customDutyNick = DisguiseManager.getOnDutyCustomDisguise(target.getUUID());
            return customDutyNick != null ? customDutyNick : StaffStyle.roleDisguiseText(profile.group());
        }
        return realName;
    }

    private static void openMenu(ServerPlayer viewer, Component title, Consumer<StaffGuiMenu> populator) {
        viewer.openMenu(new SimpleMenuProvider(
                (syncId, inv, player) -> {
                    StaffGuiMenu menu = new StaffGuiMenu(syncId, inv);
                    populator.accept(menu);
                    return menu;
                },
                title
        ));
    }

    private static void teleportInVanish(ServerPlayer staff, ServerPlayer target) {
        if (staff == null || target == null) {
            return;
        }
        if (!DutyManager.isVanished(staff.getUUID())) {
            DutyManager.setVanished(staff, true, false);
        }
        DutyManager.markCommandTeleport(staff.getUUID());
        StaffCompat.teleportPlayer(
                staff,
                StaffCompat.getServerLevel(target),
                target.getX(), target.getY(), target.getZ(),
                target.getYRot(), target.getXRot()
        );
        StaffAuditManager.record(staff, AuditCategory.TELEPORT, "GUI vanish-TP to " + StaffCompat.getPlayerName(target));
    }

    private static void handleOnlinePlayerCardClick(
            ServerPlayer viewer,
            MinecraftServer server,
            UUID targetId,
            StaffGuiMenu.GuiClick click,
            boolean adminMode,
            int returnPage
    ) {
        ServerPlayer target = server.getPlayerList().getPlayer(targetId);
        if (target == null) {
            viewer.sendSystemMessage(StaffStyle.errorKey(viewer, "staffcore.common.player_not_found", targetId.toString()));
            if (adminMode) {
                openAdminPanel(viewer, returnPage);
            } else {
                openModerPanel(viewer, returnPage);
            }
            return;
        }

        // Shift + LMB -> Toggle /freeze
        if (click.shiftClick() && click.button() == 0) {
            if (StaffPermissions.canPunishTarget(viewer.createCommandSourceStack(), target)) {
                ManualFreezeManager.toggle(viewer.createCommandSourceStack(), target);
            } else {
                viewer.sendSystemMessage(StaffStyle.errorKey(viewer, "staffcore.common.cannot_target", StaffCompat.getPlayerName(target)));
            }
            if (adminMode) {
                openAdminPanel(viewer, returnPage);
            } else {
                openModerPanel(viewer, returnPage);
            }
            return;
        }

        // Shift + RMB -> Full Player Actions Sub-Menu
        if (click.shiftClick() && click.button() == 1) {
            openPlayerActions(viewer, targetId, adminMode);
            return;
        }

        // RMB -> Live Inventory / EnderChest Inspector
        if (click.button() == 1) {
            openLiveInspector(viewer, targetId, false, adminMode);
            return;
        }

        // LMB -> Teleport in vanish
        teleportInVanish(viewer, target);
        viewer.closeContainer();
    }

    // ==================== 0. MEDIA PANEL (/mediapanel) ====================

    public static void openMediaPanel(ServerPlayer viewer) {
        if (!StaffPermissions.canUseMediaPanel(viewer)) {
            viewer.sendSystemMessage(StaffStyle.errorKey(viewer, "staffcore.common.no_permission"));
            return;
        }
        Component title = StaffStyle.guiTitle(viewer, "staffcore.gui.mediapanel.title");
        MobDisguiseManager.MobPreset active = MobDisguiseManager.getActiveDisguise(viewer.getUUID());

        openMenu(viewer, title, menu -> {
            MobDisguiseManager.MobPreset[] presets = MobDisguiseManager.MobPreset.values();
            for (int i = 0; i < presets.length && i < MEDIA_MOB_SLOTS.length; i++) {
                MobDisguiseManager.MobPreset preset = presets[i];
                boolean isCurrent = preset == active;
                String mobName = tr(viewer, preset.langKey());
                GuiItemBuilder icon = GuiItemBuilder.of(preset.icon())
                        .name(mobName, isCurrent ? StaffStyle.successColor() : StaffStyle.roleColor(StaffGroup.MEDIA), true)
                        .lore(
                                tr(viewer, isCurrent ? "staffcore.gui.media.active_lore" : "staffcore.gui.media.select_lore", mobName),
                                isCurrent ? ChatFormatting.GREEN : ChatFormatting.GRAY
                        )
                        .lore(tr(viewer, "staffcore.gui.media.self_view_hint"), ChatFormatting.DARK_GRAY);
                if (isCurrent) {
                    icon.glint();
                }
                menu.setButton(MEDIA_MOB_SLOTS[i], icon.build(), click -> {
                    MobDisguiseManager.setDisguise(viewer, preset);
                    openMediaPanel(viewer);
                });
            }

            menu.setButton(49, GuiItemBuilder.of(Items.MILK_BUCKET)
                    .name(tr(viewer, "staffcore.gui.media.reset_btn"), StaffStyle.errorColor(), true)
                    .lore(tr(viewer, "staffcore.gui.media.reset_lore"), ChatFormatting.GRAY)
                    .build(), click -> {
                MobDisguiseManager.clearDisguise(viewer, true);
                openMediaPanel(viewer);
            });

            // Unified Media / Troll Panel pagination: Page 2 (Troll Actions) is visible ONLY to MODER+.
            if (StaffPermissions.canUseTrollPanel(viewer)) {
                menu.setButton(51, GuiItemBuilder.of(Items.ARROW)
                        .nameFormatted("<light_purple><bold>" + tr(viewer, "staffcore.gui.btn.next_troll_page") + "</bold>")
                        .lore(tr(viewer, "staffcore.gui.media.next_troll_lore"), ChatFormatting.GRAY)
                        .build(), click -> openMediaTrollSelector(viewer, 0));
            }

            menu.setButton(53, GuiItemBuilder.of(Items.BARRIER)
                    .nameFormatted("<red><bold>" + tr(viewer, "staffcore.gui.btn.close") + "</bold>")
                    .build(), click -> viewer.closeContainer());
        });
    }

    // ==================== 1. MODERATOR PANEL (/mp) ====================

    public static void openModerPanel(ServerPlayer viewer, int page) {
        if (!StaffPermissions.isModerOrAbove(viewer)) {
            viewer.sendSystemMessage(StaffStyle.errorKey(viewer, "staffcore.common.no_permission"));
            return;
        }
        MinecraftServer server = StaffCompat.getServer(viewer);
        Component title = StaffStyle.guiTitle(viewer, "staffcore.gui.mp.title");

        openMenu(viewer, title, menu -> {
            List<ServerPlayer> online = new ArrayList<>(server.getPlayerList().getPlayers());
            online.sort(Comparator.comparing(StaffCompat::getPlayerName, String.CASE_INSENSITIVE_ORDER));

            int maxPage = Math.max(0, (online.size() - 1) / PAGE_SIZE);
            int safePage = Math.max(0, Math.min(page, maxPage));
            int start = safePage * PAGE_SIZE;

            for (int i = 0; i < PAGE_SIZE && (start + i) < online.size(); i++) {
                ServerPlayer target = online.get(start + i);
                UUID targetId = target.getUUID();
                String displayName = formatOnlinePlayerLabelForViewer(viewer, target);

                GuiItemBuilder icon = GuiItemBuilder.of(Items.PLAYER_HEAD)
                        .name(displayName, StaffStyle.accentColor(), true)
                        .lore(tr(viewer, "staffcore.gui.card.dim", StaffCompat.dimensionToString(StaffCompat.getServerLevel(target).dimension())), ChatFormatting.GRAY)
                        .lore(tr(viewer, "staffcore.gui.card.pos", target.getBlockX(), target.getBlockY(), target.getBlockZ()), ChatFormatting.GRAY);
                if (ManualFreezeManager.isFrozen(target)) {
                    icon.loreFormatted(tr(viewer, "staffcore.gui.badge.frozen"));
                }
                if (PunishmentManager.isPacifist(target)) {
                    icon.loreFormatted(tr(viewer, "staffcore.gui.badge.pacifist", StaffCoreConfig.get().pacifistSymbol));
                }
                if (PunishmentManager.isInDemorganSentence(targetId)) {
                    icon.loreFormatted(tr(viewer, "staffcore.gui.badge.demorgan"));
                }
                icon.loreFormatted(tr(viewer, "staffcore.gui.card.lmb_tp"));
                icon.loreFormatted(tr(viewer, "staffcore.gui.card.rmb_inspect"));
                icon.loreFormatted(tr(viewer, "staffcore.gui.card.shift_lmb_freeze"));
                icon.loreFormatted(tr(viewer, "staffcore.gui.card.shift_rmb_actions"));

                setPlayerHeadButton(
                        menu, i, viewer, server,
                        resolveSkinLookupName(viewer, target),
                        StaffPermissions.canSeeRealIdentity(viewer, target) ? targetId : null,
                        icon.build(),
                        click -> handleOnlinePlayerCardClick(viewer, server, targetId, click, false, safePage)
                );
            }

            if (safePage > 0) {
                menu.setButton(45, GuiItemBuilder.of(Items.ARROW)
                        .nameFormatted("<yellow><bold>" + tr(viewer, "staffcore.gui.btn.prev_page") + "</bold>")
                        .build(), c -> openModerPanel(viewer, safePage - 1));
            }

            boolean vanished = DutyManager.isVanished(viewer.getUUID());
            menu.setButton(47, GuiItemBuilder.of(vanished ? Items.ENDER_EYE : Items.ENDER_PEARL)
                    .name(tr(viewer, "staffcore.gui.btn.vanish"), vanished ? StaffStyle.successColor() : StaffStyle.errorColor(), true)
                    .lore(tr(viewer, "staffcore.gui.lore.current", tr(viewer, vanished ? "staffcore.gui.state.vanished" : "staffcore.gui.state.visible")), ChatFormatting.GRAY)
                    .lore(tr(viewer, "staffcore.gui.lore.vanish_hint"), ChatFormatting.DARK_GRAY)
                    .build(), click -> {
                DutyManager.toggleVanish(viewer);
                openModerPanel(viewer, safePage);
            });

            boolean adminChat = StaffChatManager.isAdminChatMode(viewer);
            menu.setButton(49, GuiItemBuilder.of(Items.PAPER)
                    .name(tr(viewer, "staffcore.gui.btn.admin_chat"), StaffStyle.staffChatColor(), true)
                    .lore(tr(viewer, "staffcore.gui.lore.channel", tr(viewer, adminChat ? "staffcore.gui.state.admin_chat" : "staffcore.gui.state.global_chat")),
                            adminChat ? ChatFormatting.GREEN : ChatFormatting.GRAY)
                    .lore(tr(viewer, "staffcore.gui.lore.admin_chat_hint"), ChatFormatting.YELLOW)
                    .build(), click -> {
                boolean enabled = StaffChatManager.toggleAdminChatMode(viewer);
                viewer.sendSystemMessage(StaffStyle.infoKey(viewer, enabled ? "staffcore.chat.admin_on" : "staffcore.chat.global_on"));
                openModerPanel(viewer, safePage);
            });

            menu.setButton(51, GuiItemBuilder.of(Items.CLOCK)
                    .nameFormatted("<aqua><bold>" + tr(viewer, "staffcore.gui.btn.refresh") + "</bold>")
                    .build(), click -> openModerPanel(viewer, safePage));

            if (safePage < maxPage) {
                menu.setButton(53, GuiItemBuilder.of(Items.ARROW)
                        .nameFormatted("<yellow><bold>" + tr(viewer, "staffcore.gui.btn.next_page") + "</bold>")
                        .build(), c -> openModerPanel(viewer, safePage + 1));
            } else {
                menu.setButton(53, GuiItemBuilder.of(Items.BARRIER)
                        .nameFormatted("<red><bold>" + tr(viewer, "staffcore.gui.btn.close") + "</bold>")
                        .build(), c -> viewer.closeContainer());
            }
        });
    }

    // ==================== 2. ADMIN PANEL (/ap) ====================

    public static void openAdminPanel(ServerPlayer viewer, int page) {
        if (!StaffPermissions.isAdminOrAbove(viewer)) {
            viewer.sendSystemMessage(StaffStyle.errorKey(viewer, "staffcore.common.no_permission"));
            return;
        }
        MinecraftServer server = StaffCompat.getServer(viewer);
        Component title = StaffStyle.guiTitle(viewer, "staffcore.gui.ap.title");

        openMenu(viewer, title, menu -> {
            List<ServerPlayer> online = new ArrayList<>(server.getPlayerList().getPlayers());
            online.sort(Comparator.comparing(StaffCompat::getPlayerName, String.CASE_INSENSITIVE_ORDER));

            int maxPage = Math.max(0, (online.size() - 1) / PAGE_SIZE);
            int safePage = Math.max(0, Math.min(page, maxPage));
            int start = safePage * PAGE_SIZE;

            for (int i = 0; i < PAGE_SIZE && (start + i) < online.size(); i++) {
                ServerPlayer target = online.get(start + i);
                UUID targetId = target.getUUID();
                String displayName = formatOnlinePlayerLabelForViewer(viewer, target);

                GuiItemBuilder icon = GuiItemBuilder.of(Items.PLAYER_HEAD)
                        .name(displayName, StaffStyle.accentColor(), true)
                        .lore(tr(viewer, "staffcore.gui.card.dim", StaffCompat.dimensionToString(StaffCompat.getServerLevel(target).dimension())), ChatFormatting.GRAY)
                        .lore(tr(viewer, "staffcore.gui.card.pos", target.getBlockX(), target.getBlockY(), target.getBlockZ()), ChatFormatting.GRAY);
                if (ManualFreezeManager.isFrozen(target)) {
                    icon.loreFormatted(tr(viewer, "staffcore.gui.badge.frozen"));
                }
                if (PunishmentManager.isPacifist(target)) {
                    icon.loreFormatted(tr(viewer, "staffcore.gui.badge.pacifist", StaffCoreConfig.get().pacifistSymbol));
                }
                if (PunishmentManager.isInDemorganSentence(targetId)) {
                    icon.loreFormatted(tr(viewer, "staffcore.gui.badge.demorgan"));
                }
                icon.loreFormatted(tr(viewer, "staffcore.gui.card.lmb_tp"));
                icon.loreFormatted(tr(viewer, "staffcore.gui.card.rmb_inspect"));
                icon.loreFormatted(tr(viewer, "staffcore.gui.card.shift_lmb_freeze"));
                icon.loreFormatted(tr(viewer, "staffcore.gui.card.shift_rmb_admin_actions"));

                setPlayerHeadButton(
                        menu, i, viewer, server,
                        resolveSkinLookupName(viewer, target),
                        StaffPermissions.canSeeRealIdentity(viewer, target) ? targetId : null,
                        icon.build(),
                        click -> handleOnlinePlayerCardClick(viewer, server, targetId, click, true, safePage)
                );
            }

            if (safePage > 0) {
                menu.setButton(45, GuiItemBuilder.of(Items.ARROW)
                        .nameFormatted("<yellow><bold>" + tr(viewer, "staffcore.gui.btn.prev_page") + "</bold>")
                        .build(), c -> openAdminPanel(viewer, safePage - 1));
            }

            boolean onDuty = DutyManager.isOnDuty(viewer);
            GuiItemBuilder dutyBtn = onDuty
                    ? GuiItemBuilder.of(Items.EMERALD)
                    : rankIconBuilder(StaffGroup.ADMIN);
            menu.setButton(46, dutyBtn
                    .name(tr(viewer, "staffcore.gui.btn.duty"), onDuty ? StaffStyle.successColor() : StaffStyle.primaryColor(), true)
                    .lore(tr(viewer, "staffcore.gui.lore.current", tr(viewer, onDuty ? "staffcore.gui.state.on_duty" : "staffcore.gui.state.no_admin")), ChatFormatting.GRAY)
                    .lore(tr(viewer, "staffcore.gui.lore.duty_hint"), ChatFormatting.DARK_GRAY)
                    .build(), click -> {
                DutyManager.toggleDutyCommand(viewer);
                openAdminPanel(viewer, safePage);
            });

            menu.setButton(47, GuiItemBuilder.of(Items.BOOK)
                    .name(tr(viewer, "staffcore.gui.btn.staff_roster"), StaffStyle.primaryColor(), true)
                    .lore(tr(viewer, "staffcore.gui.lore.roster_statuses"), ChatFormatting.GRAY)
                    .lore(tr(viewer, "staffcore.gui.lore.roster_click"), ChatFormatting.YELLOW)
                    .build(), click -> openStaffRosterPanel(viewer, 0, false));

            menu.setButton(48, GuiItemBuilder.of(Items.NAME_TAG)
                    .name(tr(viewer, "staffcore.gui.btn.name_history"), StaffStyle.accentColor(), true)
                    .lore(tr(viewer, "staffcore.gui.lore.name_history_browse"), ChatFormatting.GRAY)
                    .build(), click -> openNameHistoryDirectory(viewer, 0));

            menu.setButton(49, GuiItemBuilder.of(Items.CREEPER_HEAD)
                    .nameFormatted("<light_purple><bold>" + tr(viewer, "staffcore.gui.btn.media_troll") + "</bold>")
                    .lore(tr(viewer, "staffcore.gui.lore.media_troll_open"), ChatFormatting.GRAY)
                    .build(), click -> openMediaTrollSelector(viewer, 0));

            menu.setButton(50, GuiItemBuilder.of(Items.CLOCK)
                    .nameFormatted("<gold><bold>" + tr(viewer, "staffcore.gui.btn.time_weather") + "</bold>")
                    .lore(tr(viewer, "staffcore.gui.lore.time_weather_desc"), ChatFormatting.GRAY)
                    .build(), click -> openTimeWeatherPanel(viewer));

            boolean vanished = DutyManager.isVanished(viewer.getUUID());
            menu.setButton(51, GuiItemBuilder.of(vanished ? Items.ENDER_EYE : Items.ENDER_PEARL)
                    .name(tr(viewer, "staffcore.gui.btn.vanish"), vanished ? StaffStyle.successColor() : StaffStyle.errorColor(), true)
                    .lore(tr(viewer, "staffcore.gui.lore.current", tr(viewer, vanished ? "staffcore.gui.state.vanished" : "staffcore.gui.state.visible")), ChatFormatting.GRAY)
                    .lore(tr(viewer, "staffcore.gui.lore.vanish_hint"), ChatFormatting.DARK_GRAY)
                    .build(), click -> {
                DutyManager.toggleVanish(viewer);
                openAdminPanel(viewer, safePage);
            });

            boolean adminChat = StaffChatManager.isAdminChatMode(viewer);
            menu.setButton(52, GuiItemBuilder.of(Items.PAPER)
                    .name(tr(viewer, "staffcore.gui.btn.admin_chat"), StaffStyle.staffChatColor(), true)
                    .lore(tr(viewer, "staffcore.gui.lore.channel", tr(viewer, adminChat ? "staffcore.gui.state.admin_chat" : "staffcore.gui.state.global_chat")),
                            adminChat ? ChatFormatting.GREEN : ChatFormatting.GRAY)
                    .lore(tr(viewer, "staffcore.gui.lore.admin_chat_hint"), ChatFormatting.YELLOW)
                    .build(), click -> {
                boolean enabled = StaffChatManager.toggleAdminChatMode(viewer);
                viewer.sendSystemMessage(StaffStyle.infoKey(viewer, enabled ? "staffcore.chat.admin_on" : "staffcore.chat.global_on"));
                openAdminPanel(viewer, safePage);
            });

            if (safePage < maxPage) {
                menu.setButton(53, GuiItemBuilder.of(Items.ARROW)
                        .nameFormatted("<yellow><bold>" + tr(viewer, "staffcore.gui.btn.next_page") + "</bold>")
                        .build(), c -> openAdminPanel(viewer, safePage + 1));
            } else {
                menu.setButton(53, GuiItemBuilder.of(Items.BARRIER)
                        .nameFormatted("<red><bold>" + tr(viewer, "staffcore.gui.btn.close") + "</bold>")
                        .build(), c -> viewer.closeContainer());
            }
        });
    }

    // ==================== TIME & WEATHER SUB-MENU (/ap) ====================

    public static void openTimeWeatherPanel(ServerPlayer viewer) {
        if (!StaffPermissions.isAdminOrAbove(viewer)) {
            return;
        }
        ServerLevel level = StaffCompat.getServerLevel(viewer);
        Component title = StaffStyle.guiTitle(viewer, "staffcore.gui.time_weather.title");

        openMenu(viewer, title, menu -> {
            String sunriseLabel = tr(viewer, "staffcore.gui.time.sunrise");
            menu.setButton(10, GuiItemBuilder.of(Items.GLOWSTONE)
                    .nameFormatted("<yellow><bold>" + sunriseLabel + "</bold>")
                    .lore(tr(viewer, "staffcore.gui.time.sunrise_lore"), ChatFormatting.GRAY)
                    .build(), c -> {
                StaffCompat.setWorldTime(level, 0L);
                StaffAuditManager.record(viewer, AuditCategory.COMMAND, "GUI set time: Sunrise (0)");
                viewer.sendSystemMessage(StaffStyle.successKey(viewer, "staffcore.world.time_set", sunriseLabel));
            });

            String noonLabel = tr(viewer, "staffcore.gui.time.noon");
            menu.setButton(12, GuiItemBuilder.of(Items.GOLD_BLOCK)
                    .nameFormatted("<gold><bold>" + noonLabel + "</bold>")
                    .lore(tr(viewer, "staffcore.gui.time.noon_lore"), ChatFormatting.GRAY)
                    .build(), c -> {
                StaffCompat.setWorldTime(level, 6000L);
                StaffAuditManager.record(viewer, AuditCategory.COMMAND, "GUI set time: Noon (6000)");
                viewer.sendSystemMessage(StaffStyle.successKey(viewer, "staffcore.world.time_set", noonLabel));
            });

            String sunsetLabel = tr(viewer, "staffcore.gui.time.sunset");
            menu.setButton(14, GuiItemBuilder.of(Items.REDSTONE_LAMP)
                    .nameFormatted("<#FF8A65><bold>" + sunsetLabel + "</bold>")
                    .lore(tr(viewer, "staffcore.gui.time.sunset_lore"), ChatFormatting.GRAY)
                    .build(), c -> {
                StaffCompat.setWorldTime(level, 12000L);
                StaffAuditManager.record(viewer, AuditCategory.COMMAND, "GUI set time: Sunset (12000)");
                viewer.sendSystemMessage(StaffStyle.successKey(viewer, "staffcore.world.time_set", sunsetLabel));
            });

            String midnightLabel = tr(viewer, "staffcore.gui.time.midnight");
            menu.setButton(16, GuiItemBuilder.of(Items.COAL_BLOCK)
                    .nameFormatted("<dark_purple><bold>" + midnightLabel + "</bold>")
                    .lore(tr(viewer, "staffcore.gui.time.midnight_lore"), ChatFormatting.GRAY)
                    .build(), c -> {
                StaffCompat.setWorldTime(level, 18000L);
                StaffAuditManager.record(viewer, AuditCategory.COMMAND, "GUI set time: Midnight (18000)");
                viewer.sendSystemMessage(StaffStyle.successKey(viewer, "staffcore.world.time_set", midnightLabel));
            });

            String clearLabel = tr(viewer, "staffcore.gui.weather.clear");
            menu.setButton(29, GuiItemBuilder.of(Items.EMERALD)
                    .nameFormatted("<green><bold>" + clearLabel + "</bold>")
                    .lore(tr(viewer, "staffcore.gui.weather.clear_lore"), ChatFormatting.GRAY)
                    .build(), c -> {
                StaffCompat.setWeather(level, false, false, 12000);
                StaffAuditManager.record(viewer, AuditCategory.COMMAND, "GUI set weather: Clear");
                viewer.sendSystemMessage(StaffStyle.successKey(viewer, "staffcore.world.weather_set", clearLabel));
            });

            String rainLabel = tr(viewer, "staffcore.gui.weather.rain");
            menu.setButton(31, GuiItemBuilder.of(Items.LAPIS_LAZULI)
                    .nameFormatted("<aqua><bold>" + rainLabel + "</bold>")
                    .lore(tr(viewer, "staffcore.gui.weather.rain_lore"), ChatFormatting.GRAY)
                    .build(), c -> {
                StaffCompat.setWeather(level, true, false, 12000);
                StaffAuditManager.record(viewer, AuditCategory.COMMAND, "GUI set weather: Rain");
                viewer.sendSystemMessage(StaffStyle.successKey(viewer, "staffcore.world.weather_set", rainLabel));
            });

            String thunderLabel = tr(viewer, "staffcore.gui.weather.thunder");
            menu.setButton(33, GuiItemBuilder.of(Items.TRIDENT)
                    .nameFormatted("<red><bold>" + thunderLabel + "</bold>")
                    .lore(tr(viewer, "staffcore.gui.weather.thunder_lore"), ChatFormatting.GRAY)
                    .build(), c -> {
                StaffCompat.setWeather(level, true, true, 12000);
                StaffAuditManager.record(viewer, AuditCategory.COMMAND, "GUI set weather: Thunder");
                viewer.sendSystemMessage(StaffStyle.successKey(viewer, "staffcore.world.weather_set", thunderLabel));
            });

            menu.setButton(45, GuiItemBuilder.of(Items.ARROW)
                    .nameFormatted("<yellow><bold>" + tr(viewer, "staffcore.gui.btn.back_ap") + "</bold>")
                    .build(), c -> openAdminPanel(viewer, 0));
            menu.setButton(53, GuiItemBuilder.of(Items.BARRIER)
                    .nameFormatted("<red><bold>" + tr(viewer, "staffcore.gui.btn.close") + "</bold>")
                    .build(), c -> viewer.closeContainer());
        });
    }

    // ==================== PLAYER ACTIONS SUB-MENU ====================

    public static void openPlayerActions(ServerPlayer viewer, UUID targetId, boolean adminMode) {
        MinecraftServer server = StaffCompat.getServer(viewer);
        ServerPlayer target = server.getPlayerList().getPlayer(targetId);
        if (target == null) {
            viewer.sendSystemMessage(StaffStyle.errorKey(viewer, "staffcore.common.player_not_found", targetId.toString()));
            if (adminMode) {
                openAdminPanel(viewer, 0);
            } else {
                openModerPanel(viewer, 0);
            }
            return;
        }

        String targetName = StaffCompat.getPlayerName(target);
        Component title = StaffStyle.guiTitle(viewer, "staffcore.gui.player_actions.title", targetName);

        openMenu(viewer, title, menu -> {
            menu.setButton(10, GuiItemBuilder.of(Items.COMPASS)
                    .name(tr(viewer, "staffcore.gui.action.tp_vanish"), StaffStyle.accentColor(), true)
                    .lore(tr(viewer, "staffcore.gui.action.tp_vanish_lore", targetName), ChatFormatting.GRAY)
                    .build(), click -> {
                ServerPlayer live = server.getPlayerList().getPlayer(targetId);
                if (live != null) {
                    teleportInVanish(viewer, live);
                }
                viewer.closeContainer();
            });

            menu.setButton(12, GuiItemBuilder.of(Items.CHEST)
                    .nameFormatted("<gold><bold>" + tr(viewer, "staffcore.gui.action.live_inv") + "</bold>")
                    .lore(tr(viewer, "staffcore.gui.action.live_inv_lore"), ChatFormatting.GRAY)
                    .build(), click -> openLiveInspector(viewer, targetId, false, adminMode));

            menu.setButton(14, GuiItemBuilder.of(Items.ENDER_CHEST)
                    .nameFormatted("<dark_purple><bold>" + tr(viewer, "staffcore.gui.action.live_ec") + "</bold>")
                    .lore(tr(viewer, "staffcore.gui.action.live_ec_lore"), ChatFormatting.GRAY)
                    .build(), click -> openLiveInspector(viewer, targetId, true, adminMode));

            boolean isFrozen = ManualFreezeManager.isFrozen(target);
            menu.setButton(16, GuiItemBuilder.of(isFrozen ? Items.BLUE_ICE : Items.PACKED_ICE)
                    .name(tr(viewer, isFrozen ? "staffcore.gui.action.unfreeze" : "staffcore.gui.action.freeze"), ChatFormatting.AQUA, true)
                    .lore(tr(viewer, "staffcore.gui.lore.status", tr(viewer, isFrozen ? "staffcore.gui.state.frozen" : "staffcore.gui.state.active")), ChatFormatting.GRAY)
                    .build(), click -> {
                ServerPlayer live = server.getPlayerList().getPlayer(targetId);
                if (live != null) {
                    if (StaffPermissions.canPunishTarget(viewer.createCommandSourceStack(), live)) {
                        ManualFreezeManager.toggle(viewer.createCommandSourceStack(), live);
                    } else {
                        viewer.sendSystemMessage(StaffStyle.errorKey(viewer, "staffcore.common.cannot_target", targetName));
                    }
                }
                openPlayerActions(viewer, targetId, adminMode);
            });

            if (adminMode && StaffPermissions.isAdminOrAbove(viewer)) {
                boolean inDemorgan = PunishmentManager.isInDemorganSentence(targetId);
                menu.setButton(28, GuiItemBuilder.of(Items.IRON_BARS)
                        .name(tr(viewer, inDemorgan ? "staffcore.gui.action.demorgan_release" : "staffcore.gui.action.demorgan_15"), ChatFormatting.RED, true)
                        .lore(tr(viewer, inDemorgan ? "staffcore.gui.action.demorgan_release_lore" : "staffcore.gui.action.demorgan_15_lore"), ChatFormatting.GRAY)
                        .build(), click -> {
                    ServerPlayer live = server.getPlayerList().getPlayer(targetId);
                    if (inDemorgan) {
                        PunishmentManager.releaseFromDemorgan(viewer.createCommandSourceStack(), server, targetId, targetName, "Admin Panel");
                    } else if (live != null && StaffPermissions.canPunishTarget(viewer.createCommandSourceStack(), live)) {
                        PunishmentManager.sendToDemorgan(viewer.createCommandSourceStack(), live, 15, "Rule violation");
                    } else {
                        viewer.sendSystemMessage(StaffStyle.errorKey(viewer, "staffcore.common.cannot_target", targetName));
                    }
                    openPlayerActions(viewer, targetId, true);
                });

                menu.setButton(29, GuiItemBuilder.of(Items.REDSTONE_BLOCK)
                        .nameFormatted("<dark_red><bold>" + tr(viewer, "staffcore.gui.action.demorgan_60") + "</bold>")
                        .lore(tr(viewer, "staffcore.gui.action.demorgan_60_lore"), ChatFormatting.GRAY)
                        .build(), click -> {
                    ServerPlayer live = server.getPlayerList().getPlayer(targetId);
                    if (live != null && StaffPermissions.canPunishTarget(viewer.createCommandSourceStack(), live)) {
                        PunishmentManager.sendToDemorgan(viewer.createCommandSourceStack(), live, 60, "Rule violation");
                    } else {
                        viewer.sendSystemMessage(StaffStyle.errorKey(viewer, "staffcore.common.cannot_target", targetName));
                    }
                    openPlayerActions(viewer, targetId, true);
                });

                boolean isPacifist = PunishmentManager.isPacifist(targetId);
                menu.setButton(31, GuiItemBuilder.of(isPacifist ? Items.EMERALD : Items.FEATHER)
                        .name(isPacifist
                                ? tr(viewer, "staffcore.gui.action.pacifist_remove", StaffCoreConfig.get().pacifistSymbol)
                                : tr(viewer, "staffcore.gui.action.pacifist_apply"),
                                StaffStyle.pacifistColor(), true)
                        .lore(tr(viewer, isPacifist ? "staffcore.gui.action.pacifist_remove_lore" : "staffcore.gui.action.pacifist_apply_lore"), ChatFormatting.GRAY)
                        .build(), click -> {
                    ServerPlayer live = server.getPlayerList().getPlayer(targetId);
                    if (isPacifist) {
                        PunishmentManager.removePacifist(viewer.createCommandSourceStack(), server, targetId, targetName);
                    } else if (live != null && StaffPermissions.canPunishTarget(viewer.createCommandSourceStack(), live)) {
                        int mins = click.button() == 1 ? 0 : 30;
                        PunishmentManager.applyPacifist(viewer.createCommandSourceStack(), server, targetId, targetName, mins);
                    } else {
                        viewer.sendSystemMessage(StaffStyle.errorKey(viewer, "staffcore.common.cannot_target", targetName));
                    }
                    openPlayerActions(viewer, targetId, true);
                });

                menu.setButton(33, GuiItemBuilder.of(Items.NAME_TAG)
                        .name(tr(viewer, "staffcore.gui.btn.name_history"), StaffStyle.accentColor(), true)
                        .lore(tr(viewer, "staffcore.gui.action.name_history_lore", targetName), ChatFormatting.GRAY)
                        .build(), click -> openPlayerNameHistory(viewer, targetId, () -> openPlayerActions(viewer, targetId, true)));
            }

            if (StaffPermissions.canUseTrollPanel(viewer) && StaffPermissions.canTrollTarget(viewer, target)) {
                menu.setButton(34, GuiItemBuilder.of(Items.CREEPER_HEAD)
                        .nameFormatted("<light_purple><bold>" + tr(viewer, "staffcore.gui.btn.media_troll") + "</bold>")
                        .lore(tr(viewer, "staffcore.gui.action.media_troll_lore", targetName), ChatFormatting.GRAY)
                        .build(), click -> openMediaTrollControls(viewer, targetId));
            }

            menu.setButton(49, GuiItemBuilder.of(Items.ARROW)
                    .nameFormatted("<yellow><bold>" + tr(viewer, "staffcore.gui.btn.back") + "</bold>")
                    .build(), click -> {
                if (adminMode) {
                    openAdminPanel(viewer, 0);
                } else {
                    openModerPanel(viewer, 0);
                }
            });
        });
    }

    // ==================== LIVE INVENTORY & ENDERCHEST INSPECTOR ====================

    public static void openLiveInspector(ServerPlayer viewer, UUID targetId, boolean enderChest, boolean adminMode) {
        MinecraftServer server = StaffCompat.getServer(viewer);
        ServerPlayer target = server.getPlayerList().getPlayer(targetId);
        if (target == null) {
            viewer.sendSystemMessage(StaffStyle.errorKey(viewer, "staffcore.common.player_not_found", targetId.toString()));
            return;
        }
        String targetName = StaffCompat.getPlayerName(target);
        StaffAuditManager.record(viewer, AuditCategory.CONTAINER,
                "Opened live " + (enderChest ? "EnderChest" : "Inventory") + " inspector for " + targetName);

        String titleKey = enderChest ? "staffcore.gui.inspector_ec.title" : "staffcore.gui.inspector_inv.title";
        openMenu(viewer, StaffStyle.guiTitle(viewer, titleKey, targetName), menu -> {
            Runnable sync = () -> {
                ServerPlayer live = server.getPlayerList().getPlayer(targetId);
                if (live == null) {
                    return;
                }
                if (enderChest) {
                    PlayerEnderChestContainer ec = live.getEnderChestInventory();
                    for (int s = 0; s < 27 && s < ec.getContainerSize(); s++) {
                        menu.setDisplay(s, ec.getItem(s).copy());
                    }
                    for (int s = 27; s < 45; s++) {
                        menu.setDisplay(s, ItemStack.EMPTY);
                    }
                } else {
                    Inventory inv = live.getInventory();
                    int size = Math.min(41, inv.getContainerSize());
                    for (int s = 0; s < size; s++) {
                        menu.setDisplay(s, inv.getItem(s).copy());
                    }
                    for (int s = size; s < 45; s++) {
                        menu.setDisplay(s, ItemStack.EMPTY);
                    }
                }
            };

            sync.run();
            menu.setTickUpdater(sync);

            menu.setButton(45, GuiItemBuilder.of(Items.ARROW)
                    .nameFormatted("<yellow><bold>" + tr(viewer, "staffcore.gui.btn.back") + "</bold>")
                    .build(), c -> {
                if (adminMode) {
                    openAdminPanel(viewer, 0);
                } else {
                    openModerPanel(viewer, 0);
                }
            });
            menu.setButton(48, GuiItemBuilder.of(enderChest ? Items.CHEST : Items.ENDER_CHEST)
                    .name(tr(viewer, enderChest ? "staffcore.gui.btn.switch_inv" : "staffcore.gui.btn.switch_ec"), ChatFormatting.GOLD, true)
                    .build(), c -> openLiveInspector(viewer, targetId, !enderChest, adminMode));
            menu.setButton(50, GuiItemBuilder.of(Items.PACKED_ICE)
                    .nameFormatted("<aqua><bold>" + tr(viewer, "staffcore.gui.btn.toggle_freeze") + "</bold>")
                    .build(), c -> {
                ServerPlayer live = server.getPlayerList().getPlayer(targetId);
                if (live != null && StaffPermissions.canPunishTarget(viewer.createCommandSourceStack(), live)) {
                    ManualFreezeManager.toggle(viewer.createCommandSourceStack(), live);
                }
            });
            menu.setButton(53, GuiItemBuilder.of(Items.BARRIER)
                    .nameFormatted("<red><bold>" + tr(viewer, "staffcore.gui.btn.close") + "</bold>")
                    .build(), c -> viewer.closeContainer());
        });
    }

    // ==================== 3. UNIFIED TROLL PANEL (PAGE 2 OF /mp & /mt) ====================

    public static void openMediaTrollSelector(ServerPlayer viewer, int page) {
        if (!StaffPermissions.canUseTrollPanel(viewer)) {
            viewer.sendSystemMessage(StaffStyle.errorKey(viewer, "staffcore.common.no_permission"));
            return;
        }
        MinecraftServer server = StaffCompat.getServer(viewer);
        Component title = StaffStyle.guiTitle(viewer, "staffcore.gui.mt.title");

        openMenu(viewer, title, menu -> {
            List<ServerPlayer> online = new ArrayList<>(server.getPlayerList().getPlayers());
            online.sort(Comparator.comparing(StaffCompat::getPlayerName, String.CASE_INSENSITIVE_ORDER));

            int maxPage = Math.max(0, (online.size() - 1) / PAGE_SIZE);
            int safePage = Math.max(0, Math.min(page, maxPage));
            int start = safePage * PAGE_SIZE;

            for (int i = 0; i < PAGE_SIZE && (start + i) < online.size(); i++) {
                ServerPlayer target = online.get(start + i);
                UUID targetId = target.getUUID();
                String targetName = StaffCompat.getPlayerName(target);
                boolean allowed = StaffPermissions.canTrollTarget(viewer, target);
                GuiItemBuilder card = GuiItemBuilder.of(Items.PLAYER_HEAD)
                        .name(targetName, allowed ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.DARK_GRAY, true)
                        .lore(tr(viewer, allowed ? "staffcore.gui.mt.click_controls" : "staffcore.gui.mt.protected_target"),
                                allowed ? ChatFormatting.GRAY : ChatFormatting.RED);
                setPlayerHeadButton(
                        menu, i, viewer, server, targetName, targetId,
                        card.build(),
                        c -> {
                            ServerPlayer live = server.getPlayerList().getPlayer(targetId);
                            if (live == null) {
                                viewer.sendSystemMessage(StaffStyle.errorKey(viewer, "staffcore.common.player_not_found", targetName));
                                openMediaTrollSelector(viewer, safePage);
                            } else if (!StaffPermissions.canTrollTarget(viewer, live)) {
                                viewer.sendSystemMessage(StaffStyle.errorKey(viewer, "staffcore.common.cannot_target", targetName));
                            } else {
                                openMediaTrollControls(viewer, targetId);
                            }
                        }
                );
            }

            if (safePage > 0) {
                menu.setButton(45, GuiItemBuilder.of(Items.ARROW)
                        .nameFormatted("<yellow><bold>" + tr(viewer, "staffcore.gui.btn.prev_page") + "</bold>")
                        .build(), c -> openMediaTrollSelector(viewer, safePage - 1));
                menu.setButton(47, GuiItemBuilder.of(Items.AMETHYST_SHARD)
                        .nameFormatted("<light_purple><bold>" + tr(viewer, "staffcore.gui.btn.prev_media_page") + "</bold>")
                        .lore(tr(viewer, "staffcore.gui.media.prev_media_lore"), ChatFormatting.GRAY)
                        .build(), c -> openMediaPanel(viewer));
            } else {
                menu.setButton(45, GuiItemBuilder.of(Items.ARROW)
                        .nameFormatted("<light_purple><bold>" + tr(viewer, "staffcore.gui.btn.prev_media_page") + "</bold>")
                        .lore(tr(viewer, "staffcore.gui.media.prev_media_lore"), ChatFormatting.GRAY)
                        .build(), c -> openMediaPanel(viewer));
            }

            if (StaffPermissions.isAdminOrAbove(viewer)) {
                menu.setButton(49, GuiItemBuilder.of(Items.BOOK)
                        .nameFormatted("<yellow><bold>" + tr(viewer, "staffcore.gui.btn.back_ap") + "</bold>")
                        .build(), c -> openAdminPanel(viewer, 0));
            } else {
                menu.setButton(49, GuiItemBuilder.of(Items.BOOK)
                        .nameFormatted("<yellow><bold>" + tr(viewer, "staffcore.gui.btn.back_mp") + "</bold>")
                        .build(), c -> openModerPanel(viewer, 0));
            }

            if (safePage < maxPage) {
                menu.setButton(53, GuiItemBuilder.of(Items.ARROW)
                        .nameFormatted("<yellow><bold>" + tr(viewer, "staffcore.gui.btn.next_page") + "</bold>")
                        .build(), c -> openMediaTrollSelector(viewer, safePage + 1));
            } else {
                menu.setButton(53, GuiItemBuilder.of(Items.BARRIER)
                        .nameFormatted("<red><bold>" + tr(viewer, "staffcore.gui.btn.close") + "</bold>")
                        .build(), c -> viewer.closeContainer());
            }
        });
    }

    public static void openMediaTrollControls(ServerPlayer viewer, UUID targetId) {
        if (!StaffPermissions.canUseTrollPanel(viewer)) {
            viewer.sendSystemMessage(StaffStyle.errorKey(viewer, "staffcore.common.no_permission"));
            return;
        }
        MinecraftServer server = StaffCompat.getServer(viewer);
        ServerPlayer target = server.getPlayerList().getPlayer(targetId);
        if (target == null) {
            viewer.sendSystemMessage(StaffStyle.errorKey(viewer, "staffcore.common.player_not_found", targetId.toString()));
            openMediaTrollSelector(viewer, 0);
            return;
        }
        String targetName = StaffCompat.getPlayerName(target);
        if (!StaffPermissions.canTrollTarget(viewer, target)) {
            viewer.sendSystemMessage(StaffStyle.errorKey(viewer, "staffcore.common.cannot_target", targetName));
            openMediaTrollSelector(viewer, 0);
            return;
        }
        Component title = StaffStyle.guiTitle(viewer, "staffcore.gui.mt.target_title", targetName);

        openMenu(viewer, title, menu -> {
            addTrollButton(menu, 10, Items.CREEPER_HEAD, viewer, server, targetId, MediaTrollManager.TrollAction.FAKE_CREEPER, "staffcore.gui.troll.desc.fake_creeper");
            addTrollButton(menu, 12, Items.SLIME_BALL, viewer, server, targetId, MediaTrollManager.TrollAction.LAUNCH, "staffcore.gui.troll.desc.launch");
            addTrollButton(menu, 14, Items.DIAMOND, viewer, server, targetId, MediaTrollManager.TrollAction.GHOST_DIAMOND, "staffcore.gui.troll.desc.ghost_diamond");
            addTrollButton(menu, 16, Items.COMPASS, viewer, server, targetId, MediaTrollManager.TrollAction.SPIN_180, "staffcore.gui.troll.desc.spin_180");
            addTrollButton(menu, 29, Items.BELL, viewer, server, targetId, MediaTrollManager.TrollAction.SCREAMER, "staffcore.gui.troll.desc.screamer");
            addTrollButton(menu, 31, Items.FIREWORK_ROCKET, viewer, server, targetId, MediaTrollManager.TrollAction.FIREWORKS, "staffcore.gui.troll.desc.fireworks");
            addTrollButton(menu, 33, Items.SHULKER_SHELL, viewer, server, targetId, MediaTrollManager.TrollAction.LEVITATION, "staffcore.gui.troll.desc.levitation");

            menu.setButton(45, GuiItemBuilder.of(Items.ARROW)
                    .nameFormatted("<yellow><bold>" + tr(viewer, "staffcore.gui.btn.back_targets") + "</bold>")
                    .build(), c -> openMediaTrollSelector(viewer, 0));
            menu.setButton(49, GuiItemBuilder.of(Items.AMETHYST_SHARD)
                    .nameFormatted("<light_purple><bold>" + tr(viewer, "staffcore.gui.btn.prev_media_page") + "</bold>")
                    .lore(tr(viewer, "staffcore.gui.media.prev_media_lore"), ChatFormatting.GRAY)
                    .build(), c -> openMediaPanel(viewer));
            menu.setButton(53, GuiItemBuilder.of(Items.BARRIER)
                    .nameFormatted("<red><bold>" + tr(viewer, "staffcore.gui.btn.close") + "</bold>")
                    .build(), c -> viewer.closeContainer());
        });
    }

    private static void addTrollButton(
            StaffGuiMenu menu,
            int slot,
            Item icon,
            ServerPlayer viewer,
            MinecraftServer server,
            UUID targetId,
            MediaTrollManager.TrollAction action,
            String descKey
    ) {
        menu.setButton(slot, GuiItemBuilder.of(icon)
                .name(tr(viewer, action.langKey), ChatFormatting.LIGHT_PURPLE, true)
                .lore(tr(viewer, descKey), ChatFormatting.GRAY)
                .loreFormatted("<yellow>" + tr(viewer, "staffcore.gui.mt.click_trigger"))
                .build(), c -> {
            ServerPlayer live = server.getPlayerList().getPlayer(targetId);
            if (live != null) {
                MediaTrollManager.execute(viewer, live, action);
            }
        });
    }

    // ==================== STAFF ROSTER (3 STATUSES) & STAFFLOG ====================

    public static void openStaffRosterPanel(ServerPlayer viewer, int page, boolean ownerMode) {
        if (!StaffPermissions.isAdminOrAbove(viewer)) {
            viewer.sendSystemMessage(StaffStyle.errorKey(viewer, "staffcore.common.no_permission"));
            return;
        }
        MinecraftServer server = StaffCompat.getServer(viewer);
        Component title = StaffStyle.guiTitle(viewer, "staffcore.gui.staff_roster.title");

        openMenu(viewer, title, menu -> {
            List<StaffProfile> profiles = StaffProfileManager.getAllActiveSorted();
            int maxPage = Math.max(0, (profiles.size() - 1) / PAGE_SIZE);
            int safePage = Math.max(0, Math.min(page, maxPage));
            int start = safePage * PAGE_SIZE;

            boolean canManagePin = StaffPermissions.isOwnerOrOp(viewer);
            for (int i = 0; i < PAGE_SIZE && (start + i) < profiles.size(); i++) {
                StaffProfile profile = profiles.get(start + i);
                UUID id = profile.uuidValue();
                if (id == null) {
                    continue;
                }
                DutyManager.AdminStatus status = DutyManager.getAdminStatus(server, id);
                String statusTag = switch (status) {
                    case ON_DUTY -> "<green><bold>" + tr(viewer, "staffcore.gui.state.on_duty") + "</bold>";
                    case NO_ADMIN -> "<yellow><bold>" + tr(viewer, "staffcore.gui.state.no_admin") + "</bold>";
                    case OFFLINE -> "<gray>" + tr(viewer, "staffcore.gui.state.offline");
                };

                GuiItemBuilder builder = GuiItemBuilder.of(Items.PLAYER_HEAD)
                        .name(profile.realName + " [" + profile.group().name() + "]", StaffStyle.roleColor(profile.group()), true)
                        .loreFormatted(tr(viewer, "staffcore.gui.roster.status_line", statusTag))
                        .lore(tr(viewer, "staffcore.gui.roster.stage_pin", profile.stageName(),
                                tr(viewer, profile.hasPin() ? "staffcore.gui.state.pin_set" : "staffcore.gui.state.pin_not_set")), ChatFormatting.GRAY)
                        .lore(tr(viewer, "staffcore.gui.roster.buffered_logs", StaffAuditManager.getBufferedCount(id)), ChatFormatting.AQUA);
                if (status == DutyManager.AdminStatus.ON_DUTY) {
                    builder.glint();
                }

                long cd = profile.remainingCooldownMs(System.currentTimeMillis());
                if (cd > 0L) {
                    builder.loreFormatted(tr(viewer, "staffcore.gui.roster.cooldown_left", StaffStyle.formatDuration(cd)));
                }
                if (ownerMode) {
                    builder.lore(tr(viewer, "staffcore.gui.roster.click_manage"), ChatFormatting.YELLOW);
                } else if (canManagePin) {
                    builder.loreFormatted(tr(viewer, "staffcore.gui.roster.click_log_or_manage"));
                } else {
                    builder.lore(tr(viewer, "staffcore.gui.roster.click_log"), ChatFormatting.YELLOW);
                }

                setPlayerHeadButton(menu, i, viewer, server, profile.realName, id, builder.build(), c -> {
                    if ((ownerMode || c.button() == 1) && canManagePin) {
                        openOwnerStaffManage(viewer, id, ownerMode, safePage);
                    } else {
                        openStaffLogPanel(viewer, id, profile.realName, () -> openStaffRosterPanel(viewer, safePage, ownerMode));
                    }
                });
            }

            if (safePage > 0) {
                menu.setButton(45, GuiItemBuilder.of(Items.ARROW)
                        .nameFormatted("<yellow><bold>" + tr(viewer, "staffcore.gui.btn.prev_page") + "</bold>")
                        .build(), c -> openStaffRosterPanel(viewer, safePage - 1, ownerMode));
            }
            menu.setButton(49, GuiItemBuilder.of(Items.ARROW)
                    .nameFormatted("<yellow><bold>" + tr(viewer, "staffcore.gui.btn.back") + "</bold>")
                    .build(), c -> {
                if (ownerMode) {
                    openOwnerPanel(viewer);
                } else {
                    openAdminPanel(viewer, 0);
                }
            });
            if (safePage < maxPage) {
                menu.setButton(53, GuiItemBuilder.of(Items.ARROW)
                        .nameFormatted("<yellow><bold>" + tr(viewer, "staffcore.gui.btn.next_page") + "</bold>")
                        .build(), c -> openStaffRosterPanel(viewer, safePage + 1, ownerMode));
            } else {
                menu.setButton(53, GuiItemBuilder.of(Items.BARRIER)
                        .nameFormatted("<red><bold>" + tr(viewer, "staffcore.gui.btn.close") + "</bold>")
                        .build(), c -> viewer.closeContainer());
            }
        });
    }

    public static void openStaffLogPanel(ServerPlayer viewer, UUID targetId, String targetName, Runnable backAction) {
        Component title = StaffStyle.guiTitle(viewer, "staffcore.gui.staff_log.title", targetName);
        openMenu(viewer, title, menu -> {
            List<AuditEntry> recent = StaffAuditManager.getRecentEntries(targetId, PAGE_SIZE);
            int idx = 0;
            for (int i = recent.size() - 1; i >= 0 && idx < PAGE_SIZE; i--, idx++) {
                AuditEntry entry = recent.get(i);
                Item icon = switch (entry.category()) {
                    case PUNISHMENT, PIN_FAIL -> Items.REDSTONE;
                    case DUTY_ENTER, DUTY_EXIT -> Items.EMERALD;
                    case TELEPORT -> Items.ENDER_PEARL;
                    case CONTAINER -> Items.CHEST;
                    case TROLL -> Items.CREEPER_HEAD;
                    default -> Items.PAPER;
                };
                menu.setDisplay(idx, GuiItemBuilder.of(icon)
                        .name("[" + entry.timeText() + "] " + entry.category().name(), StaffStyle.primaryColor(), true)
                        .lore(entry.details(), ChatFormatting.WHITE)
                        .lore(tr(viewer, "staffcore.gui.log.loc", entry.dimension(), entry.x(), entry.y(), entry.z()), ChatFormatting.DARK_GRAY)
                        .build());
            }

            menu.setButton(45, GuiItemBuilder.of(Items.ARROW)
                    .nameFormatted("<yellow><bold>" + tr(viewer, "staffcore.gui.btn.back") + "</bold>")
                    .build(), c -> backAction.run());
            if (StaffPermissions.isOwnerOrOp(viewer) && StaffProfileManager.getActive(targetId) != null) {
                menu.setButton(47, GuiItemBuilder.of(Items.REDSTONE_TORCH)
                        .nameFormatted("<red><bold>" + tr(viewer, "staffcore.gui.btn.reset_pin") + "</bold>")
                        .lore(tr(viewer, "staffcore.gui.lore.reset_pin"), ChatFormatting.GRAY)
                        .build(), c -> {
                    performPinResetFromGui(viewer, StaffCompat.getServer(viewer), targetId, targetName);
                    openStaffLogPanel(viewer, targetId, targetName, backAction);
                });
            }
            menu.setButton(49, GuiItemBuilder.of(Items.WRITABLE_BOOK)
                    .nameFormatted("<green><bold>" + tr(viewer, "staffcore.gui.btn.print_logs") + "</bold>")
                    .build(), c -> {
                viewer.closeContainer();
                printStaffLogToChat(viewer, targetId, targetName, 20);
            });
            menu.setButton(53, GuiItemBuilder.of(Items.BARRIER)
                    .nameFormatted("<red><bold>" + tr(viewer, "staffcore.gui.btn.close") + "</bold>")
                    .build(), c -> viewer.closeContainer());
        });
    }

    public static void printStaffLogToChat(ServerPlayer viewer, UUID targetId, String targetName, int limit) {
        List<AuditEntry> entries = StaffAuditManager.getRecentEntries(targetId, limit);
        int total = StaffAuditManager.getBufferedCount(targetId);
        StaffProfile profile = StaffProfileManager.get(targetId);
        String groupSuffix = profile != null ? " [" + profile.group().name() + "]" : "";
        viewer.sendSystemMessage(StaffStyle.infoKey(viewer, "staffcore.log.header", targetName, groupSuffix, entries.size(), total));
        if (entries.isEmpty()) {
            viewer.sendSystemMessage(StaffStyle.infoKey(viewer, "staffcore.log.empty"));
            return;
        }
        for (AuditEntry e : entries) {
            viewer.sendSystemMessage(StaffStyle.format("<gray>[" + e.timeText() + "] [" + e.category().name() + "] ")
                    .append(Component.literal(e.details()).withStyle(ChatFormatting.WHITE)));
        }
    }

    // ==================== NICKNAME HISTORY ====================

    public static void openNameHistoryDirectory(ServerPlayer viewer, int page) {
        MinecraftServer server = StaffCompat.getServer(viewer);
        Component title = StaffStyle.guiTitle(viewer, "staffcore.gui.name_history_dir.title");
        openMenu(viewer, title, menu -> {
            List<PlayerRecordManager.PlayerRecord> all = PlayerRecordManager.getAllSorted();
            int maxPage = Math.max(0, (all.size() - 1) / PAGE_SIZE);
            int safePage = Math.max(0, Math.min(page, maxPage));
            int start = safePage * PAGE_SIZE;

            for (int i = 0; i < PAGE_SIZE && (start + i) < all.size(); i++) {
                PlayerRecordManager.PlayerRecord rec = all.get(start + i);
                UUID id = rec.uuidValue();
                if (id == null) {
                    continue;
                }
                GuiItemBuilder icon = GuiItemBuilder.of(Items.PLAYER_HEAD)
                        .name(rec.lastName, StaffStyle.accentColor(), true)
                        .lore(tr(viewer, "staffcore.gui.history.known_count", rec.nameHistory.size()), ChatFormatting.GRAY)
                        .lore(tr(viewer, "staffcore.gui.history.last_seen", TS_FMT.format(Instant.ofEpochMilli(rec.lastSeenEpochMs))), ChatFormatting.DARK_GRAY);
                setPlayerHeadButton(menu, i, viewer, server, rec.lastName, id, icon.build(),
                        c -> openPlayerNameHistory(viewer, id, () -> openNameHistoryDirectory(viewer, safePage)));
            }

            if (safePage > 0) {
                menu.setButton(45, GuiItemBuilder.of(Items.ARROW)
                        .nameFormatted("<yellow><bold>" + tr(viewer, "staffcore.gui.btn.prev_page") + "</bold>")
                        .build(), c -> openNameHistoryDirectory(viewer, safePage - 1));
            }
            menu.setButton(49, GuiItemBuilder.of(Items.ARROW)
                    .nameFormatted("<yellow><bold>" + tr(viewer, "staffcore.gui.btn.back_ap") + "</bold>")
                    .build(), c -> openAdminPanel(viewer, 0));
            if (safePage < maxPage) {
                menu.setButton(53, GuiItemBuilder.of(Items.ARROW)
                        .nameFormatted("<yellow><bold>" + tr(viewer, "staffcore.gui.btn.next_page") + "</bold>")
                        .build(), c -> openNameHistoryDirectory(viewer, safePage + 1));
            }
        });
    }

    public static void openPlayerNameHistory(ServerPlayer viewer, UUID targetId, Runnable backAction) {
        PlayerRecordManager.PlayerRecord rec = PlayerRecordManager.get(targetId);
        String name = rec != null ? rec.lastName : targetId.toString();
        Component title = StaffStyle.guiTitle(viewer, "staffcore.gui.name_history.title", name);

        openMenu(viewer, title, menu -> {
            if (rec != null) {
                int idx = 0;
                for (int i = rec.nameHistory.size() - 1; i >= 0 && idx < PAGE_SIZE; i--, idx++) {
                    PlayerRecordManager.NameEntry entry = rec.nameHistory.get(i);
                    menu.setDisplay(idx, GuiItemBuilder.of(Items.PAPER)
                            .name(entry.name, StaffStyle.accentColor(), true)
                            .lore(tr(viewer, "staffcore.gui.history.recorded", TS_FMT.format(Instant.ofEpochMilli(entry.seenAtEpochMs))), ChatFormatting.GRAY)
                            .build());
                }
            }
            menu.setButton(45, GuiItemBuilder.of(Items.ARROW)
                    .nameFormatted("<yellow><bold>" + tr(viewer, "staffcore.gui.btn.back") + "</bold>")
                    .build(), c -> backAction.run());
            menu.setButton(53, GuiItemBuilder.of(Items.BARRIER)
                    .nameFormatted("<red><bold>" + tr(viewer, "staffcore.gui.btn.close") + "</bold>")
                    .build(), c -> viewer.closeContainer());
        });
    }

    // ==================== 4. OWNER PANEL (/staffcore:ownerpanel & /staffcore:op) ====================

    public static void openOwnerPanel(ServerPlayer viewer) {
        if (!StaffPermissions.isOwnerOrOp(viewer)) {
            viewer.sendSystemMessage(StaffStyle.errorKey(viewer, "staffcore.common.no_permission"));
            return;
        }
        Component title = StaffStyle.guiTitle(viewer, "staffcore.gui.owner.title");

        openMenu(viewer, title, menu -> {
            menu.setButton(10, rankIconBuilder(StaffGroup.OWNER)
                    .name(tr(viewer, "staffcore.gui.owner.all_staff"), StaffStyle.primaryColor(), true)
                    .lore(tr(viewer, "staffcore.gui.owner.all_staff_lore"), ChatFormatting.GRAY)
                    .lore(tr(viewer, "staffcore.gui.owner.listed_count", StaffProfileManager.getAllActive().size()), ChatFormatting.YELLOW)
                    .glint()
                    .build(), c -> openStaffRosterPanel(viewer, 0, true));

            menu.setButton(12, rankIconBuilder(StaffGroup.ADMIN)
                    .nameFormatted("<gold><bold>" + tr(viewer, "staffcore.gui.owner.rank_mgmt") + "</bold>")
                    .lore(tr(viewer, "staffcore.gui.owner.rank_mgmt_lore"), ChatFormatting.GRAY)
                    .build(), c -> openRankPicker(viewer, 0));

            menu.setButton(14, GuiItemBuilder.of(Items.ENDER_EYE)
                    .nameFormatted("<aqua><bold>" + tr(viewer, "staffcore.gui.owner.ip_tracker") + "</bold>")
                    .lore(tr(viewer, "staffcore.gui.owner.ip_tracker_lore"), ChatFormatting.GRAY)
                    .build(), c -> openIpTrackerDirectory(viewer, 0));

            menu.setButton(16, GuiItemBuilder.of(Items.IRON_BARS)
                    .nameFormatted("<red><bold>" + tr(viewer, "staffcore.gui.owner.demorgan") + "</bold>")
                    .loreFormatted(tr(viewer, "staffcore.gui.owner.demorgan_lmb"))
                    .loreFormatted(tr(viewer, "staffcore.gui.owner.demorgan_rmb", PunishmentManager.getAllDemorganRecords().size()))
                    .build(), c -> {
                if (c.button() == 1) {
                    openDemorganPrisoners(viewer, 0);
                } else {
                    viewer.closeContainer();
                    PunishmentManager.teleportToDemorganOrBack(viewer);
                }
            });

            menu.setButton(29, GuiItemBuilder.of(Items.PAINTING)
                    .name(tr(viewer, "staffcore.gui.owner.themes"), StaffStyle.accentColor(), true)
                    .lore(tr(viewer, "staffcore.gui.lore.current", StaffCoreConfig.get().resolveTheme().name()), ChatFormatting.GRAY)
                    .lore(tr(viewer, "staffcore.gui.owner.themes_lore"), ChatFormatting.YELLOW)
                    .build(), c -> openThemeSwitcher(viewer));

            menu.setButton(31, GuiItemBuilder.of(Items.CLOCK)
                    .nameFormatted("<green><bold>" + tr(viewer, "staffcore.gui.owner.reload") + "</bold>")
                    .lore(tr(viewer, "staffcore.gui.owner.reload_lore"), ChatFormatting.GRAY)
                    .build(), c -> {
                StaffCoreConfig cfg = StaffCoreConfig.reload();
                DisguiseManager.refreshAllTabs(StaffCompat.getServer(viewer));
                viewer.sendSystemMessage(StaffStyle.successKey(viewer, "staffcore.setstaff.reloaded", cfg.resolveTheme().name()));
                openOwnerPanel(viewer);
            });

            menu.setButton(33, GuiItemBuilder.of(Items.BOOK)
                    .nameFormatted("<yellow><bold>" + tr(viewer, "staffcore.gui.owner.open_ap") + "</bold>")
                    .build(), c -> openAdminPanel(viewer, 0));

            menu.setButton(49, GuiItemBuilder.of(Items.BARRIER)
                    .nameFormatted("<red><bold>" + tr(viewer, "staffcore.gui.btn.close") + "</bold>")
                    .build(), c -> viewer.closeContainer());
        });
    }

    public static void openOwnerStaffManage(ServerPlayer viewer, UUID targetId) {
        openOwnerStaffManage(viewer, targetId, true, 0);
    }

    public static void openOwnerStaffManage(ServerPlayer viewer, UUID targetId, boolean fromOwnerPanel, int returnPage) {
        if (!StaffPermissions.isOwnerOrOp(viewer)) {
            return;
        }
        MinecraftServer server = StaffCompat.getServer(viewer);
        StaffProfile profile = StaffProfileManager.getActive(targetId);
        if (profile == null) {
            openStaffRosterPanel(viewer, returnPage, fromOwnerPanel);
            return;
        }
        String name = profile.realName;
        Component title = StaffStyle.guiTitle(viewer, "staffcore.gui.rank_manage.title", name);

        openMenu(viewer, title, menu -> {
            DutyManager.AdminStatus status = DutyManager.getAdminStatus(server, targetId);
            String statusText = switch (status) {
                case ON_DUTY -> tr(viewer, "staffcore.gui.state.on_duty");
                case NO_ADMIN -> tr(viewer, "staffcore.gui.state.no_admin");
                case OFFLINE -> tr(viewer, "staffcore.gui.state.offline");
            };
            setPlayerHeadDisplay(
                    menu, 4, viewer, server, name, targetId,
                    GuiItemBuilder.of(Items.PLAYER_HEAD)
                            .name(name + " [" + profile.group().name() + "]", StaffStyle.roleColor(profile.group()), true)
                            .lore(tr(viewer, "staffcore.gui.lore.status", statusText), status == DutyManager.AdminStatus.ON_DUTY ? ChatFormatting.GREEN : ChatFormatting.GRAY)
                            .lore(tr(viewer, "staffcore.gui.roster.stage_pin", profile.stageName(),
                                    tr(viewer, profile.hasPin() ? "staffcore.gui.state.pin_set" : "staffcore.gui.state.pin_not_set")), ChatFormatting.GRAY)
                            .build()
            );

            menu.setButton(10, GuiItemBuilder.of(Items.REDSTONE_TORCH)
                    .nameFormatted("<red><bold>" + tr(viewer, "staffcore.gui.btn.reset_pin") + "</bold>")
                    .lore(tr(viewer, "staffcore.gui.lore.reset_pin"), ChatFormatting.GRAY)
                    .build(), c -> {
                performPinResetFromGui(viewer, server, targetId, name);
                openOwnerStaffManage(viewer, targetId, fromOwnerPanel, returnPage);
            });

            long cd = profile.remainingCooldownMs(System.currentTimeMillis());
            menu.setButton(12, GuiItemBuilder.of(Items.FEATHER)
                    .nameFormatted("<green><bold>" + tr(viewer, "staffcore.gui.btn.bypass_cooldown") + "</bold>")
                    .lore(tr(viewer, "staffcore.gui.lore.stage", profile.stageName()), ChatFormatting.GRAY)
                    .lore(cd > 0
                            ? tr(viewer, "staffcore.gui.lore.remaining", StaffStyle.formatDuration(cd))
                            : tr(viewer, "staffcore.gui.lore.bypass_hint"), ChatFormatting.YELLOW)
                    .build(), c -> {
                StaffProfileManager.bypassCooldown(targetId);
                StaffAuditManager.recordForTarget(targetId, name, profile.group().name(), AuditCategory.STAFF_CHANGE,
                        "Cooldown bypassed via Owner Panel by " + StaffCompat.getPlayerName(viewer));
                viewer.sendSystemMessage(StaffStyle.successKey(viewer,
                        profile.isReady() ? "staffcore.setstaff.bypass_ready" : "staffcore.setstaff.bypass_pre",
                        name, profile.group().name()));
                openOwnerStaffManage(viewer, targetId, fromOwnerPanel, returnPage);
            });

            menu.setButton(14, GuiItemBuilder.of(Items.BOOK)
                    .nameFormatted("<aqua><bold>" + tr(viewer, "staffcore.gui.btn.view_log") + "</bold>")
                    .lore(tr(viewer, "staffcore.gui.roster.buffered_logs", StaffAuditManager.getBufferedCount(targetId)), ChatFormatting.GRAY)
                    .build(), c -> openStaffLogPanel(viewer, targetId, name, () -> openOwnerStaffManage(viewer, targetId, fromOwnerPanel, returnPage)));

            menu.setButton(16, GuiItemBuilder.of(Items.ENDER_EYE)
                    .nameFormatted("<light_purple><bold>" + tr(viewer, "staffcore.gui.owner.ip_tracker") + "</bold>")
                    .build(), c -> openIpDetails(viewer, targetId, () -> openOwnerStaffManage(viewer, targetId, fromOwnerPanel, returnPage)));

            addRankButton(menu, 28, viewer, server, targetId, name, StaffGroup.MEDIA);
            addRankButton(menu, 30, viewer, server, targetId, name, StaffGroup.MODER);
            addRankButton(menu, 32, viewer, server, targetId, name, StaffGroup.ADMIN);
            addRankButton(menu, 34, viewer, server, targetId, name, StaffGroup.OWNER);

            menu.setButton(40, GuiItemBuilder.of(Items.BARRIER)
                    .nameFormatted("<dark_red><bold>" + tr(viewer, "staffcore.gui.btn.remove_staff") + "</bold>")
                    .lore(tr(viewer, "staffcore.gui.lore.remove_staff"), ChatFormatting.GRAY)
                    .build(), c -> {
                StaffProfileManager.demoteToPlayer(server, targetId, StaffCompat.getPlayerName(viewer), true);
                viewer.sendSystemMessage(StaffStyle.successKey(viewer, "staffcore.setstaff.removed", name, profile.group().name()));
                openStaffRosterPanel(viewer, returnPage, fromOwnerPanel);
            });

            menu.setButton(45, GuiItemBuilder.of(Items.ARROW)
                    .nameFormatted("<yellow><bold>" + tr(viewer, "staffcore.gui.btn.back") + "</bold>")
                    .build(), c -> openStaffRosterPanel(viewer, returnPage, fromOwnerPanel));
        });
    }

    private static void performPinResetFromGui(ServerPlayer viewer, MinecraftServer server, UUID targetId, String targetName) {
        StaffProfile profile = StaffProfileManager.get(targetId);
        String groupName = profile != null ? profile.group().name() : "STAFF";
        StaffProfileManager.resetPin(targetId);
        ServerPlayer online = server != null ? server.getPlayerList().getPlayer(targetId) : null;
        if (online != null) {
            if (DutyManager.isOnDuty(online)) {
                DutyManager.exitDuty(online, false, true);
            }
            online.sendSystemMessage(StaffStyle.infoKey(online, "staffcore.pin.reset_target"));
            if (profile != null && profile.isActiveStaff() && profile.group().isModerationRole()) {
                PinGateManager.requirePinSetup(online, profile);
            }
        }
        StaffAuditManager.recordForTarget(targetId, targetName, groupName, AuditCategory.STAFF_CHANGE,
                "PIN reset by " + StaffCompat.getPlayerName(viewer));
        viewer.sendSystemMessage(StaffStyle.successKey(viewer, "staffcore.pin.reset_done", targetName, groupName));
    }

    private static void openRankPicker(ServerPlayer viewer, int page) {
        MinecraftServer server = StaffCompat.getServer(viewer);
        Component title = StaffStyle.guiTitle(viewer, "staffcore.gui.rank_picker.title");
        openMenu(viewer, title, menu -> {
            List<PlayerRecordManager.PlayerRecord> all = PlayerRecordManager.getAllSorted();
            int maxPage = Math.max(0, (all.size() - 1) / PAGE_SIZE);
            int safePage = Math.max(0, Math.min(page, maxPage));
            int start = safePage * PAGE_SIZE;

            for (int i = 0; i < PAGE_SIZE && (start + i) < all.size(); i++) {
                PlayerRecordManager.PlayerRecord rec = all.get(start + i);
                UUID id = rec.uuidValue();
                if (id == null) {
                    continue;
                }
                StaffProfile existing = StaffProfileManager.getActive(id);
                String roleLabel = existing != null ? existing.group().name() : tr(viewer, "staffcore.gui.state.player");
                setPlayerHeadButton(
                        menu, i, viewer, server, rec.lastName, id,
                        GuiItemBuilder.of(Items.PLAYER_HEAD)
                                .name(rec.lastName, StaffStyle.accentColor(), true)
                                .lore(tr(viewer, "staffcore.gui.rank.current_role", roleLabel), ChatFormatting.GRAY)
                                .lore(tr(viewer, "staffcore.gui.rank.click_assign"), ChatFormatting.YELLOW)
                                .build(),
                        c -> openAssignRankTarget(viewer, id, rec.lastName, safePage)
                );
            }

            if (safePage > 0) {
                menu.setButton(45, GuiItemBuilder.of(Items.ARROW)
                        .nameFormatted("<yellow><bold>" + tr(viewer, "staffcore.gui.btn.prev_page") + "</bold>")
                        .build(), c -> openRankPicker(viewer, safePage - 1));
            }
            menu.setButton(49, GuiItemBuilder.of(Items.ARROW)
                    .nameFormatted("<yellow><bold>" + tr(viewer, "staffcore.gui.btn.back_owner") + "</bold>")
                    .build(), c -> openOwnerPanel(viewer));
            if (safePage < maxPage) {
                menu.setButton(53, GuiItemBuilder.of(Items.ARROW)
                        .nameFormatted("<yellow><bold>" + tr(viewer, "staffcore.gui.btn.next_page") + "</bold>")
                        .build(), c -> openRankPicker(viewer, safePage + 1));
            }
        });
    }

    private static void openAssignRankTarget(ServerPlayer viewer, UUID targetId, String targetName, int returnPage) {
        MinecraftServer server = StaffCompat.getServer(viewer);
        Component title = StaffStyle.guiTitle(viewer, "staffcore.gui.rank_manage.title", targetName);
        openMenu(viewer, title, menu -> {
            addRankButton(menu, 19, viewer, server, targetId, targetName, StaffGroup.MEDIA);
            addRankButton(menu, 21, viewer, server, targetId, targetName, StaffGroup.MODER);
            addRankButton(menu, 23, viewer, server, targetId, targetName, StaffGroup.ADMIN);
            addRankButton(menu, 25, viewer, server, targetId, targetName, StaffGroup.OWNER);
            menu.setButton(45, GuiItemBuilder.of(Items.ARROW)
                    .nameFormatted("<yellow><bold>" + tr(viewer, "staffcore.gui.btn.back") + "</bold>")
                    .build(), c -> openRankPicker(viewer, returnPage));
        });
    }

    private static void addRankButton(
            StaffGuiMenu menu,
            int slot,
            ServerPlayer viewer,
            MinecraftServer server,
            UUID targetId,
            String targetName,
            StaffGroup group
    ) {
        StaffProfile existing = StaffProfileManager.get(targetId);
        boolean hasExistingPin = existing != null && existing.hasPin();
        String loreText;
        if (group == StaffGroup.MEDIA) {
            loreText = tr(viewer, "staffcore.gui.rank.media_lore");
        } else {
            loreText = tr(viewer, hasExistingPin ? "staffcore.gui.rank.preserve_pin" : "staffcore.gui.rank.require_pin");
        }
        menu.setButton(slot, rankIconBuilder(group)
                .name(tr(viewer, "staffcore.gui.rank.assign", group.name()), StaffStyle.roleColor(group), true)
                .lore(loreText, ChatFormatting.GRAY)
                .build(), c -> {
            String actorName = StaffCompat.getPlayerName(viewer);
            StaffProfile updated = StaffProfileManager.assignOrUpdateRole(server, targetId, targetName, group, actorName, true);
            String msgKey = (group == StaffGroup.MEDIA || updated.hasPin())
                    ? "staffcore.setstaff.rank_updated"
                    : "staffcore.setstaff.assigned";
            viewer.sendSystemMessage(StaffStyle.successKey(viewer, msgKey, targetName, group.name()));
            openOwnerStaffManage(viewer, targetId);
        });
    }

    // ==================== IP & MULTI-ACCOUNT TRACKER ====================

    private static void openIpTrackerDirectory(ServerPlayer viewer, int page) {
        if (!StaffPermissions.isOwnerOrOp(viewer)) {
            return;
        }
        MinecraftServer server = StaffCompat.getServer(viewer);
        Component title = StaffStyle.guiTitle(viewer, "staffcore.gui.ip_dir.title");
        openMenu(viewer, title, menu -> {
            List<PlayerRecordManager.PlayerRecord> all = PlayerRecordManager.getAllSorted();
            int maxPage = Math.max(0, (all.size() - 1) / PAGE_SIZE);
            int safePage = Math.max(0, Math.min(page, maxPage));
            int start = safePage * PAGE_SIZE;

            for (int i = 0; i < PAGE_SIZE && (start + i) < all.size(); i++) {
                PlayerRecordManager.PlayerRecord rec = all.get(start + i);
                UUID id = rec.uuidValue();
                if (id == null) {
                    continue;
                }
                boolean selfOnline = server.getPlayerList().getPlayer(id) != null;
                List<PlayerRecordManager.PlayerRecord> alts = PlayerRecordManager.findAltAccounts(id);
                int onlineAlts = 0;
                for (PlayerRecordManager.PlayerRecord alt : alts) {
                    UUID altId = alt.uuidValue();
                    if (altId != null && server.getPlayerList().getPlayer(altId) != null) {
                        onlineAlts++;
                    }
                }
                boolean simultaneousOnline = selfOnline && onlineAlts > 0;

                GuiItemBuilder icon = GuiItemBuilder.of(Items.PLAYER_HEAD)
                        .name(rec.lastName, simultaneousOnline ? StaffStyle.errorColor() : StaffStyle.accentColor(), true)
                        .lore(tr(viewer, "staffcore.gui.lore.status", tr(viewer, selfOnline ? "staffcore.gui.state.online" : "staffcore.gui.state.offline")),
                                selfOnline ? ChatFormatting.GREEN : ChatFormatting.GRAY)
                        .lore(tr(viewer, "staffcore.gui.ip.last_ip", rec.lastIp != null ? rec.lastIp : tr(viewer, "staffcore.gui.state.unknown")), ChatFormatting.GRAY)
                        .lore(tr(viewer, "staffcore.gui.ip.known_and_alts", rec.ipHistory.size(), alts.size()),
                                alts.isEmpty() ? ChatFormatting.GREEN : ChatFormatting.GOLD);
                if (simultaneousOnline) {
                    icon.loreFormatted(tr(viewer, "staffcore.gui.ip.simultaneous_alts", onlineAlts));
                    icon.glint();
                } else if (onlineAlts > 0) {
                    icon.loreFormatted(tr(viewer, "staffcore.gui.ip.online_alts", onlineAlts));
                }
                setPlayerHeadButton(menu, i, viewer, server, rec.lastName, id, icon.build(),
                        c -> openIpDetails(viewer, id, () -> openIpTrackerDirectory(viewer, safePage)));
            }

            if (safePage > 0) {
                menu.setButton(45, GuiItemBuilder.of(Items.ARROW)
                        .nameFormatted("<yellow><bold>" + tr(viewer, "staffcore.gui.btn.prev_page") + "</bold>")
                        .build(), c -> openIpTrackerDirectory(viewer, safePage - 1));
            }
            menu.setButton(49, GuiItemBuilder.of(Items.ARROW)
                    .nameFormatted("<yellow><bold>" + tr(viewer, "staffcore.gui.btn.back_owner") + "</bold>")
                    .build(), c -> openOwnerPanel(viewer));
            if (safePage < maxPage) {
                menu.setButton(53, GuiItemBuilder.of(Items.ARROW)
                        .nameFormatted("<yellow><bold>" + tr(viewer, "staffcore.gui.btn.next_page") + "</bold>")
                        .build(), c -> openIpTrackerDirectory(viewer, safePage + 1));
            }
        });
    }

    private static void openIpDetails(ServerPlayer viewer, UUID targetId, Runnable backAction) {
        MinecraftServer server = StaffCompat.getServer(viewer);
        PlayerRecordManager.PlayerRecord rec = PlayerRecordManager.get(targetId);
        String name = rec != null ? rec.lastName : targetId.toString();
        boolean targetOnline = server.getPlayerList().getPlayer(targetId) != null;
        Component title = StaffStyle.guiTitle(viewer, "staffcore.gui.ip_tracker.title", name);

        openMenu(viewer, title, menu -> {
            int slot = 0;
            if (rec != null) {
                for (String ip : rec.ipHistory) {
                    if (slot >= 18) {
                        break;
                    }
                    menu.setDisplay(slot++, GuiItemBuilder.of(Items.COMPASS)
                            .nameFormatted("<aqua><bold>IP: " + ip + "</bold>")
                            .lore(tr(viewer, ip.equals(rec.lastIp) ? "staffcore.gui.ip.latest_label" : "staffcore.gui.ip.historical_label"), ChatFormatting.GRAY)
                            .build());
                }
                List<PlayerRecordManager.PlayerRecord> alts = PlayerRecordManager.findAltAccounts(targetId);
                int altSlot = 18;
                for (PlayerRecordManager.PlayerRecord alt : alts) {
                    if (altSlot >= 45) {
                        break;
                    }
                    UUID altId = alt.uuidValue();
                    boolean altOnline = altId != null && server.getPlayerList().getPlayer(altId) != null;
                    boolean bothOnline = targetOnline && altOnline;
                    GuiItemBuilder builder = GuiItemBuilder.of(Items.PLAYER_HEAD)
                            .name(tr(viewer, "staffcore.gui.ip.alt_name", alt.lastName), bothOnline ? StaffStyle.errorColor() : StaffStyle.accentColor(), true)
                            .lore("UUID: " + alt.uuid, ChatFormatting.DARK_GRAY)
                            .lore(tr(viewer, "staffcore.gui.ip.last_ip", alt.lastIp), ChatFormatting.GRAY);
                    if (bothOnline) {
                        builder.loreFormatted(tr(viewer, "staffcore.gui.ip.badge_both_online"));
                        builder.glint();
                    } else if (altOnline) {
                        builder.loreFormatted(tr(viewer, "staffcore.gui.ip.badge_online"));
                    } else {
                        builder.loreFormatted(tr(viewer, "staffcore.gui.ip.badge_offline"));
                    }
                    setPlayerHeadDisplay(menu, altSlot++, viewer, server, alt.lastName, altId, builder.build());
                }
            }
            menu.setButton(45, GuiItemBuilder.of(Items.ARROW)
                    .nameFormatted("<yellow><bold>" + tr(viewer, "staffcore.gui.btn.back") + "</bold>")
                    .build(), c -> backAction.run());
            menu.setButton(53, GuiItemBuilder.of(Items.BARRIER)
                    .nameFormatted("<red><bold>" + tr(viewer, "staffcore.gui.btn.close") + "</bold>")
                    .build(), c -> viewer.closeContainer());
        });
    }

    // ==================== DEMORGAN PRISONERS & THEME SWITCHER ====================

    private static void openDemorganPrisoners(ServerPlayer viewer, int page) {
        MinecraftServer server = StaffCompat.getServer(viewer);
        Component title = StaffStyle.guiTitle(viewer, "staffcore.gui.demorgan_list.title");
        openMenu(viewer, title, menu -> {
            List<PunishmentManager.DemorganRecord> list = new ArrayList<>(PunishmentManager.getAllDemorganRecords());
            int maxPage = Math.max(0, (list.size() - 1) / PAGE_SIZE);
            int safePage = Math.max(0, Math.min(page, maxPage));
            int start = safePage * PAGE_SIZE;

            for (int i = 0; i < PAGE_SIZE && (start + i) < list.size(); i++) {
                PunishmentManager.DemorganRecord rec = list.get(start + i);
                UUID id = rec.uuidValue();
                if (id == null) {
                    continue;
                }
                long rem = Math.max(0L, rec.expiresAtEpochMs - System.currentTimeMillis());
                setPlayerHeadButton(
                        menu, i, viewer, server, rec.playerName, id,
                        GuiItemBuilder.of(Items.PLAYER_HEAD)
                                .name(rec.playerName, ChatFormatting.RED, true)
                                .lore(tr(viewer, "staffcore.gui.demorgan.time_left", StaffStyle.formatDuration(rem)), ChatFormatting.YELLOW)
                                .lore(tr(viewer, "staffcore.gui.demorgan.reason", rec.reason), ChatFormatting.GRAY)
                                .lore(tr(viewer, "staffcore.gui.demorgan.issued_by", rec.issuedBy), ChatFormatting.DARK_GRAY)
                                .loreFormatted("<green>" + tr(viewer, "staffcore.gui.demorgan.click_release"))
                                .build(),
                        c -> {
                            PunishmentManager.releaseFromDemorgan(viewer.createCommandSourceStack(), server, id, rec.playerName, "Owner Panel");
                            openDemorganPrisoners(viewer, safePage);
                        }
                );
            }

            menu.setButton(45, GuiItemBuilder.of(Items.ARROW)
                    .nameFormatted("<yellow><bold>" + tr(viewer, "staffcore.gui.btn.back_owner") + "</bold>")
                    .build(), c -> openOwnerPanel(viewer));
            menu.setButton(49, GuiItemBuilder.of(Items.ENDER_PEARL)
                    .nameFormatted("<light_purple><bold>" + tr(viewer, "staffcore.gui.demorgan.tp_btn") + "</bold>")
                    .build(), c -> {
                viewer.closeContainer();
                PunishmentManager.teleportToDemorganOrBack(viewer);
            });
            menu.setButton(53, GuiItemBuilder.of(Items.BARRIER)
                    .nameFormatted("<red><bold>" + tr(viewer, "staffcore.gui.btn.close") + "</bold>")
                    .build(), c -> viewer.closeContainer());
        });
    }

    private static void openThemeSwitcher(ServerPlayer viewer) {
        if (!StaffPermissions.isOwnerOrOp(viewer)) {
            return;
        }
        Component title = StaffStyle.guiTitle(viewer, "staffcore.gui.themes.title");
        ColorTheme active = StaffCoreConfig.get().resolveTheme();

        openMenu(viewer, title, menu -> {
            addThemeButton(menu, 19, Items.REDSTONE, viewer, ColorTheme.DARK_RED, active);
            addThemeButton(menu, 21, Items.DIAMOND, viewer, ColorTheme.CYBER_BLUE, active);
            addThemeButton(menu, 23, Items.GOLD_INGOT, viewer, ColorTheme.GOLD_CLASSIC, active);
            addThemeButton(menu, 25, Items.AMETHYST_SHARD, viewer, ColorTheme.CUSTOM, active);

            menu.setButton(45, GuiItemBuilder.of(Items.ARROW)
                    .nameFormatted("<yellow><bold>" + tr(viewer, "staffcore.gui.btn.back_owner") + "</bold>")
                    .build(), c -> openOwnerPanel(viewer));
        });
    }

    private static void addThemeButton(
            StaffGuiMenu menu,
            int slot,
            Item icon,
            ServerPlayer viewer,
            ColorTheme theme,
            ColorTheme active
    ) {
        GuiItemBuilder builder = GuiItemBuilder.of(icon)
                .nameFormatted("<gradient:" + theme.primaryHex + ":" + theme.accentHex + "><bold>" + theme.name() + "</bold></gradient>")
                .lore(tr(viewer, theme == active ? "staffcore.gui.theme.active" : "staffcore.gui.theme.click"),
                        theme == active ? ChatFormatting.GREEN : ChatFormatting.GRAY);
        if (theme == active) {
            builder.glint();
        }
        menu.setButton(slot, builder.build(), c -> {
            StaffCoreConfig cfg = StaffCoreConfig.get();
            cfg.theme = theme.name();
            StaffCoreConfig.save();
            DisguiseManager.refreshAllTabs(StaffCompat.getServer(viewer));
            viewer.sendSystemMessage(StaffStyle.successKey(viewer, "staffcore.setstaff.theme_changed", theme.name()));
            openThemeSwitcher(viewer);
        });
    }

    private static String formatOnlinePlayerLabelForViewer(ServerPlayer viewer, ServerPlayer target) {
        String realName = StaffCompat.getPlayerName(target);
        StaffProfile profile = StaffProfileManager.getActive(target);
        if (profile == null) {
            return realName;
        }
        if (StaffPermissions.canSeeRealIdentity(viewer, target) || StaffPermissions.isModerOrAbove(viewer)) {
            return realName + " [" + profile.group().name() + "]";
        }
        String alias = DisguiseManager.getOutsideDutyAlias(target.getUUID());
        if (alias != null && DisguiseManager.isAdminMaskedOutsideDuty(profile, target.getUUID())) {
            return alias;
        }
        if (DutyManager.isOnDuty(target) && DisguiseManager.shouldDisguiseOnDuty(profile)) {
            String customDutyNick = DisguiseManager.getOnDutyCustomDisguise(target.getUUID());
            return customDutyNick != null ? customDutyNick : StaffStyle.roleDisguiseText(profile.group());
        }
        return realName;
    }
}
