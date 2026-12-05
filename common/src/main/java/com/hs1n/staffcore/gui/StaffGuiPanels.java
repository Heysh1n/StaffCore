package com.hs1n.staffcore.gui;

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
    private static final int PAGE_SIZE = 45;
    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
            .withZone(ZoneId.systemDefault());

    private StaffGuiPanels() {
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
        // Automatically enable vanish (silent invisibility + hidden equipment) before teleporting to suspect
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

        // Shift + RMB -> Full Player Actions Sub-Menu (Demorgan, Pacifist, History, Troll, etc.)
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
                        .lore("Dim: " + StaffCompat.dimensionToString(StaffCompat.getServerLevel(target).dimension()), ChatFormatting.GRAY)
                        .lore("Pos: " + target.getBlockX() + ", " + target.getBlockY() + ", " + target.getBlockZ(), ChatFormatting.GRAY);
                if (ManualFreezeManager.isFrozen(target)) {
                    icon.loreFormatted("<aqua><bold>[FROZEN]</bold>");
                }
                if (PunishmentManager.isPacifist(target)) {
                    icon.loreFormatted("<green>[PACIFIST " + StaffCoreConfig.get().pacifistSymbol + "]");
                }
                if (PunishmentManager.isInDemorganSentence(targetId)) {
                    icon.loreFormatted("<red><bold>[DEMORGAN]</bold>");
                }
                icon.loreFormatted("<yellow>LMB:</yellow> <gray>Teleport in vanish");
                icon.loreFormatted("<yellow>RMB:</yellow> <gray>Live Inventory / EnderChest Inspector");
                icon.loreFormatted("<yellow>Shift+LMB:</yellow> <gray>Toggle /freeze");
                icon.loreFormatted("<yellow>Shift+RMB:</yellow> <gray>Open Player Actions");

                menu.setButton(i, icon.build(), click ->
                        handleOnlinePlayerCardClick(viewer, server, targetId, click, false, safePage)
                );
            }

            if (safePage > 0) {
                menu.setButton(45, GuiItemBuilder.of(Items.ARROW).nameFormatted("<yellow><bold>Previous Page</bold>").build(),
                        c -> openModerPanel(viewer, safePage - 1));
            }

            boolean vanished = DutyManager.isVanished(viewer.getUUID());
            menu.setButton(47, GuiItemBuilder.of(vanished ? Items.ENDER_EYE : Items.ENDER_PEARL)
                    .name("Toggle Vanish (/vanish)", vanished ? StaffStyle.successColor() : StaffStyle.errorColor(), true)
                    .lore("Current: " + (vanished ? "VANISHED" : "VISIBLE"), ChatFormatting.GRAY)
                    .lore("Alias: /v | Hides body, armor & held items", ChatFormatting.DARK_GRAY)
                    .build(), click -> {
                DutyManager.toggleVanish(viewer);
                openModerPanel(viewer, safePage);
            });

            boolean adminChat = StaffChatManager.isAdminChatMode(viewer);
            menu.setButton(49, GuiItemBuilder.of(Items.PAPER)
                    .name("Admin Chat (/aa)", StaffStyle.staffChatColor(), true)
                    .lore("Channel: " + (adminChat ? "ADMIN CHAT" : "GLOBAL"), adminChat ? ChatFormatting.GREEN : ChatFormatting.GRAY)
                    .lore("Click to toggle (/aa toggle | /chat a | /chat global)", ChatFormatting.YELLOW)
                    .build(), click -> {
                boolean enabled = StaffChatManager.toggleAdminChatMode(viewer);
                viewer.sendSystemMessage(StaffStyle.infoKey(viewer, enabled ? "staffcore.chat.admin_on" : "staffcore.chat.global_on"));
                openModerPanel(viewer, safePage);
            });

            menu.setButton(51, GuiItemBuilder.of(Items.CLOCK)
                    .nameFormatted("<aqua><bold>Refresh</bold>")
                    .build(), click -> openModerPanel(viewer, safePage));

            if (safePage < maxPage) {
                menu.setButton(53, GuiItemBuilder.of(Items.ARROW).nameFormatted("<yellow><bold>Next Page</bold>").build(),
                        c -> openModerPanel(viewer, safePage + 1));
            } else {
                menu.setButton(53, GuiItemBuilder.of(Items.BARRIER).nameFormatted("<red><bold>Close</bold>").build(),
                        c -> viewer.closeContainer());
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
                        .lore("Dim: " + StaffCompat.dimensionToString(StaffCompat.getServerLevel(target).dimension()), ChatFormatting.GRAY)
                        .lore("Pos: " + target.getBlockX() + ", " + target.getBlockY() + ", " + target.getBlockZ(), ChatFormatting.GRAY);
                if (ManualFreezeManager.isFrozen(target)) {
                    icon.loreFormatted("<aqua><bold>[FROZEN]</bold>");
                }
                if (PunishmentManager.isPacifist(target)) {
                    icon.loreFormatted("<green>[PACIFIST " + StaffCoreConfig.get().pacifistSymbol + "]");
                }
                if (PunishmentManager.isInDemorganSentence(targetId)) {
                    icon.loreFormatted("<red><bold>[DEMORGAN]</bold>");
                }
                icon.loreFormatted("<yellow>LMB:</yellow> <gray>Teleport in vanish");
                icon.loreFormatted("<yellow>RMB:</yellow> <gray>Live Inventory / EnderChest Inspector");
                icon.loreFormatted("<yellow>Shift+LMB:</yellow> <gray>Toggle /freeze");
                icon.loreFormatted("<gold>Shift+RMB:</gold> <gray>Demorgan, Pacifist, History, Troll");

                menu.setButton(i, icon.build(), click ->
                        handleOnlinePlayerCardClick(viewer, server, targetId, click, true, safePage)
                );
            }

            if (safePage > 0) {
                menu.setButton(45, GuiItemBuilder.of(Items.ARROW).nameFormatted("<yellow><bold>Previous Page</bold>").build(),
                        c -> openAdminPanel(viewer, safePage - 1));
            }

            boolean onDuty = DutyManager.isOnDuty(viewer);
            menu.setButton(46, GuiItemBuilder.of(onDuty ? Items.EMERALD : Items.GOLD_INGOT)
                    .name("Toggle Duty (/staff)", onDuty ? StaffStyle.successColor() : StaffStyle.primaryColor(), true)
                    .lore("Current: " + (onDuty ? "ON_DUTY" : "NO_ADMIN"), ChatFormatting.GRAY)
                    .lore("Saves/loads isolated admin inventory + ender chest", ChatFormatting.DARK_GRAY)
                    .build(), click -> {
                DutyManager.toggleDutyCommand(viewer);
                openAdminPanel(viewer, safePage);
            });

            menu.setButton(47, GuiItemBuilder.of(Items.BOOK)
                    .name("Staff Roster & StaffLog", StaffStyle.primaryColor(), true)
                    .lore("3 statuses: ON_DUTY / NO_ADMIN / OFFLINE", ChatFormatting.GRAY)
                    .lore("Click any staff member to view live StaffLog", ChatFormatting.YELLOW)
                    .build(), click -> openStaffRosterPanel(viewer, 0, false));

            menu.setButton(48, GuiItemBuilder.of(Items.NAME_TAG)
                    .name("Nickname History", StaffStyle.accentColor(), true)
                    .lore("Browse recorded player username history", ChatFormatting.GRAY)
                    .build(), click -> openNameHistoryDirectory(viewer, 0));

            menu.setButton(49, GuiItemBuilder.of(Items.CREEPER_HEAD)
                    .nameFormatted("<light_purple><bold>Media Troll (/mt)</bold>")
                    .lore("Open Media Troll target selector", ChatFormatting.GRAY)
                    .build(), click -> openMediaTrollSelector(viewer, 0));

            menu.setButton(50, GuiItemBuilder.of(Items.CLOCK)
                    .nameFormatted("<gold><bold>Time & Weather</bold>")
                    .lore("Set Day / Night / Clear / Rain / Thunder", ChatFormatting.GRAY)
                    .build(), click -> openTimeWeatherPanel(viewer));

            boolean vanished = DutyManager.isVanished(viewer.getUUID());
            menu.setButton(51, GuiItemBuilder.of(vanished ? Items.ENDER_EYE : Items.ENDER_PEARL)
                    .name("Toggle Vanish (/vanish)", vanished ? StaffStyle.successColor() : StaffStyle.errorColor(), true)
                    .lore("Current: " + (vanished ? "VANISHED" : "VISIBLE"), ChatFormatting.GRAY)
                    .lore("Alias: /v | Hides body, armor & held items", ChatFormatting.DARK_GRAY)
                    .build(), click -> {
                DutyManager.toggleVanish(viewer);
                openAdminPanel(viewer, safePage);
            });

            boolean adminChat = StaffChatManager.isAdminChatMode(viewer);
            menu.setButton(52, GuiItemBuilder.of(Items.PAPER)
                    .name("Admin Chat (/aa)", StaffStyle.staffChatColor(), true)
                    .lore("Channel: " + (adminChat ? "ADMIN CHAT" : "GLOBAL"), adminChat ? ChatFormatting.GREEN : ChatFormatting.GRAY)
                    .lore("Click to toggle (/aa toggle | /chat a | /chat global)", ChatFormatting.YELLOW)
                    .build(), click -> {
                boolean enabled = StaffChatManager.toggleAdminChatMode(viewer);
                viewer.sendSystemMessage(StaffStyle.infoKey(viewer, enabled ? "staffcore.chat.admin_on" : "staffcore.chat.global_on"));
                openAdminPanel(viewer, safePage);
            });

            if (safePage < maxPage) {
                menu.setButton(53, GuiItemBuilder.of(Items.ARROW).nameFormatted("<yellow><bold>Next Page</bold>").build(),
                        c -> openAdminPanel(viewer, safePage + 1));
            } else {
                menu.setButton(53, GuiItemBuilder.of(Items.BARRIER).nameFormatted("<red><bold>Close</bold>").build(),
                        c -> viewer.closeContainer());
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
            // Time controls
            menu.setButton(10, GuiItemBuilder.of(Items.GLOWSTONE)
                    .nameFormatted("<yellow><bold>Sunrise (0)</bold>")
                    .lore("Set world time to morning", ChatFormatting.GRAY)
                    .build(), c -> {
                StaffCompat.setWorldTime(level, 0L);
                StaffAuditManager.record(viewer, AuditCategory.COMMAND, "GUI set time: Sunrise (0)");
                viewer.sendSystemMessage(StaffStyle.successKey(viewer, "staffcore.world.time_set", "Sunrise (0)"));
            });

            menu.setButton(12, GuiItemBuilder.of(Items.GOLD_BLOCK)
                    .nameFormatted("<gold><bold>Noon (6000)</bold>")
                    .lore("Set world time to midday", ChatFormatting.GRAY)
                    .build(), c -> {
                StaffCompat.setWorldTime(level, 6000L);
                StaffAuditManager.record(viewer, AuditCategory.COMMAND, "GUI set time: Noon (6000)");
                viewer.sendSystemMessage(StaffStyle.successKey(viewer, "staffcore.world.time_set", "Noon (6000)"));
            });

            menu.setButton(14, GuiItemBuilder.of(Items.REDSTONE_LAMP)
                    .nameFormatted("<#FF8A65><bold>Sunset (12000)</bold>")
                    .lore("Set world time to dusk", ChatFormatting.GRAY)
                    .build(), c -> {
                StaffCompat.setWorldTime(level, 12000L);
                StaffAuditManager.record(viewer, AuditCategory.COMMAND, "GUI set time: Sunset (12000)");
                viewer.sendSystemMessage(StaffStyle.successKey(viewer, "staffcore.world.time_set", "Sunset (12000)"));
            });

            menu.setButton(16, GuiItemBuilder.of(Items.COAL_BLOCK)
                    .nameFormatted("<dark_purple><bold>Midnight (18000)</bold>")
                    .lore("Set world time to midnight", ChatFormatting.GRAY)
                    .build(), c -> {
                StaffCompat.setWorldTime(level, 18000L);
                StaffAuditManager.record(viewer, AuditCategory.COMMAND, "GUI set time: Midnight (18000)");
                viewer.sendSystemMessage(StaffStyle.successKey(viewer, "staffcore.world.time_set", "Midnight (18000)"));
            });

            // Weather controls
            menu.setButton(29, GuiItemBuilder.of(Items.EMERALD)
                    .nameFormatted("<green><bold>Clear Weather</bold>")
                    .lore("Stops rain & thunder", ChatFormatting.GRAY)
                    .build(), c -> {
                StaffCompat.setWeather(level, false, false, 12000);
                StaffAuditManager.record(viewer, AuditCategory.COMMAND, "GUI set weather: Clear");
                viewer.sendSystemMessage(StaffStyle.successKey(viewer, "staffcore.world.weather_set", "Clear"));
            });

            menu.setButton(31, GuiItemBuilder.of(Items.LAPIS_LAZULI)
                    .nameFormatted("<aqua><bold>Rain</bold>")
                    .lore("Starts rainfall", ChatFormatting.GRAY)
                    .build(), c -> {
                StaffCompat.setWeather(level, true, false, 12000);
                StaffAuditManager.record(viewer, AuditCategory.COMMAND, "GUI set weather: Rain");
                viewer.sendSystemMessage(StaffStyle.successKey(viewer, "staffcore.world.weather_set", "Rain"));
            });

            menu.setButton(33, GuiItemBuilder.of(Items.TRIDENT)
                    .nameFormatted("<red><bold>Thunderstorm</bold>")
                    .lore("Starts thunderstorm", ChatFormatting.GRAY)
                    .build(), c -> {
                StaffCompat.setWeather(level, true, true, 12000);
                StaffAuditManager.record(viewer, AuditCategory.COMMAND, "GUI set weather: Thunder");
                viewer.sendSystemMessage(StaffStyle.successKey(viewer, "staffcore.world.weather_set", "Thunder"));
            });

            menu.setButton(45, GuiItemBuilder.of(Items.ARROW).nameFormatted("<yellow><bold>Back to Admin Panel</bold>").build(),
                    c -> openAdminPanel(viewer, 0));
            menu.setButton(53, GuiItemBuilder.of(Items.BARRIER).nameFormatted("<red><bold>Close</bold>").build(),
                    c -> viewer.closeContainer());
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
                    .name("Teleport in Vanish", StaffStyle.accentColor(), true)
                    .lore("Warp silently to " + targetName, ChatFormatting.GRAY)
                    .build(), click -> {
                ServerPlayer live = server.getPlayerList().getPlayer(targetId);
                if (live != null) {
                    teleportInVanish(viewer, live);
                }
                viewer.closeContainer();
            });

            menu.setButton(12, GuiItemBuilder.of(Items.CHEST)
                    .nameFormatted("<gold><bold>Live Inventory Inspector</bold>")
                    .lore("Real-time view of inventory, armor & offhand", ChatFormatting.GRAY)
                    .build(), click -> openLiveInspector(viewer, targetId, false, adminMode));

            menu.setButton(14, GuiItemBuilder.of(Items.ENDER_CHEST)
                    .nameFormatted("<dark_purple><bold>Live EnderChest Inspector</bold>")
                    .lore("Real-time view of EnderChest", ChatFormatting.GRAY)
                    .build(), click -> openLiveInspector(viewer, targetId, true, adminMode));

            boolean isFrozen = ManualFreezeManager.isFrozen(target);
            menu.setButton(16, GuiItemBuilder.of(isFrozen ? Items.BLUE_ICE : Items.PACKED_ICE)
                    .name(isFrozen ? "Unfreeze Player" : "Freeze Player (/freeze)", ChatFormatting.AQUA, true)
                    .lore("Status: " + (isFrozen ? "FROZEN" : "ACTIVE"), ChatFormatting.GRAY)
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
                        .name(inDemorgan ? "Release from Demorgan" : "Demorgan (15 min)", ChatFormatting.RED, true)
                        .lore(inDemorgan ? "Click to /undemorgan immediately" : "Send to staffcore:demorgan for 15m", ChatFormatting.GRAY)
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
                        .nameFormatted("<dark_red><bold>Demorgan (60 min)</bold>")
                        .lore("Send to staffcore:demorgan for 60m", ChatFormatting.GRAY)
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
                        .name(isPacifist ? "Remove Pacifist (" + StaffCoreConfig.get().pacifistSymbol + ")" : "Apply Pacifist (30m)",
                                StaffStyle.pacifistColor(), true)
                        .lore(isPacifist ? "Click to /unpacifist" : "LMB: 30m | RMB: Permanent", ChatFormatting.GRAY)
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
                        .name("Nickname History", StaffStyle.accentColor(), true)
                        .lore("View all past usernames for " + targetName, ChatFormatting.GRAY)
                        .build(), click -> openPlayerNameHistory(viewer, targetId, () -> openPlayerActions(viewer, targetId, true)));

                menu.setButton(34, GuiItemBuilder.of(Items.CREEPER_HEAD)
                        .nameFormatted("<light_purple><bold>Media Troll</bold>")
                        .lore("Open Media Troll controls for " + targetName, ChatFormatting.GRAY)
                        .build(), click -> openMediaTrollControls(viewer, targetId));
            }

            menu.setButton(49, GuiItemBuilder.of(Items.ARROW).nameFormatted("<yellow><bold>Back</bold>").build(),
                    click -> {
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

            menu.setButton(45, GuiItemBuilder.of(Items.ARROW).nameFormatted("<yellow><bold>Back</bold>").build(),
                    c -> {
                        if (adminMode) {
                            openAdminPanel(viewer, 0);
                        } else {
                            openModerPanel(viewer, 0);
                        }
                    });
            menu.setButton(48, GuiItemBuilder.of(enderChest ? Items.CHEST : Items.ENDER_CHEST)
                    .name(enderChest ? "Switch to Inventory" : "Switch to EnderChest", ChatFormatting.GOLD, true)
                    .build(), c -> openLiveInspector(viewer, targetId, !enderChest, adminMode));
            menu.setButton(50, GuiItemBuilder.of(Items.PACKED_ICE)
                    .nameFormatted("<aqua><bold>Toggle Freeze</bold>")
                    .build(), c -> {
                ServerPlayer live = server.getPlayerList().getPlayer(targetId);
                if (live != null && StaffPermissions.canPunishTarget(viewer.createCommandSourceStack(), live)) {
                    ManualFreezeManager.toggle(viewer.createCommandSourceStack(), live);
                }
            });
            menu.setButton(53, GuiItemBuilder.of(Items.BARRIER).nameFormatted("<red><bold>Close</bold>").build(),
                    c -> viewer.closeContainer());
        });
    }

    // ==================== 3. MEDIA TROLL (/mt) ====================

    public static void openMediaTrollSelector(ServerPlayer viewer, int page) {
        if (!StaffPermissions.isAdminOrAbove(viewer)) {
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
                menu.setButton(i, GuiItemBuilder.of(Items.PLAYER_HEAD)
                        .name(StaffCompat.getPlayerName(target), ChatFormatting.LIGHT_PURPLE, true)
                        .lore("Click to open Media Troll controls", ChatFormatting.GRAY)
                        .build(), c -> openMediaTrollControls(viewer, targetId));
            }

            if (safePage > 0) {
                menu.setButton(45, GuiItemBuilder.of(Items.ARROW).nameFormatted("<yellow><bold>Previous Page</bold>").build(),
                        c -> openMediaTrollSelector(viewer, safePage - 1));
            }
            menu.setButton(49, GuiItemBuilder.of(Items.BOOK).nameFormatted("<yellow><bold>Back to Admin Panel</bold>").build(),
                    c -> openAdminPanel(viewer, 0));
            if (safePage < maxPage) {
                menu.setButton(53, GuiItemBuilder.of(Items.ARROW).nameFormatted("<yellow><bold>Next Page</bold>").build(),
                        c -> openMediaTrollSelector(viewer, safePage + 1));
            } else {
                menu.setButton(53, GuiItemBuilder.of(Items.BARRIER).nameFormatted("<red><bold>Close</bold>").build(),
                        c -> viewer.closeContainer());
            }
        });
    }

    public static void openMediaTrollControls(ServerPlayer viewer, UUID targetId) {
        if (!StaffPermissions.isAdminOrAbove(viewer)) {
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
        Component title = StaffStyle.guiTitle(viewer, "staffcore.gui.mt.target_title", targetName);

        openMenu(viewer, title, menu -> {
            addTrollButton(menu, 10, Items.CREEPER_HEAD, viewer, server, targetId, MediaTrollManager.TrollAction.FAKE_CREEPER, "Creeper hiss + harmless fake explosion");
            addTrollButton(menu, 12, Items.SLIME_BALL, viewer, server, targetId, MediaTrollManager.TrollAction.LAUNCH, "Launches player into the air");
            addTrollButton(menu, 14, Items.DIAMOND, viewer, server, targetId, MediaTrollManager.TrollAction.GHOST_DIAMOND, "Unpickable fake diamond (vanishes in 3s)");
            addTrollButton(menu, 16, Items.COMPASS, viewer, server, targetId, MediaTrollManager.TrollAction.SPIN_180, "Instant 180-degree camera spin");
            addTrollButton(menu, 29, Items.BELL, viewer, server, targetId, MediaTrollManager.TrollAction.SCREAMER, "Warden roar + Enderman scream + scare");
            addTrollButton(menu, 31, Items.FIREWORK_ROCKET, viewer, server, targetId, MediaTrollManager.TrollAction.FIREWORKS, "Colorful firework burst above player");
            addTrollButton(menu, 33, Items.SHULKER_SHELL, viewer, server, targetId, MediaTrollManager.TrollAction.LEVITATION, "Applies Levitation II for 5 seconds");

            menu.setButton(45, GuiItemBuilder.of(Items.ARROW).nameFormatted("<yellow><bold>Back to Targets</bold>").build(),
                    c -> openMediaTrollSelector(viewer, 0));
            menu.setButton(53, GuiItemBuilder.of(Items.BARRIER).nameFormatted("<red><bold>Close</bold>").build(),
                    c -> viewer.closeContainer());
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
            String desc
    ) {
        menu.setButton(slot, GuiItemBuilder.of(icon)
                .name(StaffLang.tr(viewer, action.langKey), ChatFormatting.LIGHT_PURPLE, true)
                .lore(desc, ChatFormatting.GRAY)
                .loreFormatted("<yellow>Click to trigger!")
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
            // ONLY explicitly listed staff from staff_profiles.json — Hidden OP NEVER appears!
            List<StaffProfile> profiles = StaffProfileManager.getAllSorted();
            int maxPage = Math.max(0, (profiles.size() - 1) / PAGE_SIZE);
            int safePage = Math.max(0, Math.min(page, maxPage));
            int start = safePage * PAGE_SIZE;

            for (int i = 0; i < PAGE_SIZE && (start + i) < profiles.size(); i++) {
                StaffProfile profile = profiles.get(start + i);
                UUID id = profile.uuidValue();
                if (id == null) {
                    continue;
                }
                DutyManager.AdminStatus status = DutyManager.getAdminStatus(server, id);
                Item statusIcon = switch (status) {
                    case ON_DUTY -> Items.EMERALD;
                    case NO_ADMIN -> Items.GOLD_INGOT;
                    case OFFLINE -> Items.COAL;
                };
                String statusTag = switch (status) {
                    case ON_DUTY -> "<green><bold>ON_DUTY</bold>";
                    case NO_ADMIN -> "<yellow><bold>NO_ADMIN</bold>";
                    case OFFLINE -> "<gray>OFFLINE";
                };

                GuiItemBuilder builder = GuiItemBuilder.of(statusIcon)
                        .name(profile.realName + " [" + profile.group().name() + "]", StaffStyle.roleColor(profile.group()), true)
                        .loreFormatted("<gray>Status: " + statusTag)
                        .lore("Stage: " + profile.stageName(), ChatFormatting.GRAY)
                        .lore("Buffered logs: " + StaffAuditManager.getBufferedCount(id), ChatFormatting.AQUA);

                long cd = profile.remainingCooldownMs(System.currentTimeMillis());
                if (cd > 0L) {
                    builder.loreFormatted("<red>Cooldown left: " + StaffStyle.formatDuration(cd));
                }
                builder.lore(ownerMode ? "Click to manage (PIN / Bypass / Rank / Log)" : "Click to view StaffLog", ChatFormatting.YELLOW);

                menu.setButton(i, builder.build(), c -> {
                    if (ownerMode && StaffPermissions.isOwnerOrOp(viewer)) {
                        openOwnerStaffManage(viewer, id);
                    } else {
                        openStaffLogPanel(viewer, id, profile.realName, () -> openStaffRosterPanel(viewer, safePage, ownerMode));
                    }
                });
            }

            if (safePage > 0) {
                menu.setButton(45, GuiItemBuilder.of(Items.ARROW).nameFormatted("<yellow><bold>Previous Page</bold>").build(),
                        c -> openStaffRosterPanel(viewer, safePage - 1, ownerMode));
            }
            menu.setButton(49, GuiItemBuilder.of(Items.ARROW).nameFormatted("<yellow><bold>Back</bold>").build(),
                    c -> {
                        if (ownerMode) {
                            openOwnerPanel(viewer);
                        } else {
                            openAdminPanel(viewer, 0);
                        }
                    });
            if (safePage < maxPage) {
                menu.setButton(53, GuiItemBuilder.of(Items.ARROW).nameFormatted("<yellow><bold>Next Page</bold>").build(),
                        c -> openStaffRosterPanel(viewer, safePage + 1, ownerMode));
            } else {
                menu.setButton(53, GuiItemBuilder.of(Items.BARRIER).nameFormatted("<red><bold>Close</bold>").build(),
                        c -> viewer.closeContainer());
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
                        .lore("Loc: " + entry.dimension() + " (" + entry.x() + "," + entry.y() + "," + entry.z() + ")", ChatFormatting.DARK_GRAY)
                        .build());
            }

            menu.setButton(45, GuiItemBuilder.of(Items.ARROW).nameFormatted("<yellow><bold>Back</bold>").build(),
                    c -> backAction.run());
            menu.setButton(49, GuiItemBuilder.of(Items.WRITABLE_BOOK)
                    .nameFormatted("<green><bold>Print Last 20 to Chat</bold>")
                    .build(), c -> {
                viewer.closeContainer();
                printStaffLogToChat(viewer, targetId, targetName, 20);
            });
            menu.setButton(53, GuiItemBuilder.of(Items.BARRIER).nameFormatted("<red><bold>Close</bold>").build(),
                    c -> viewer.closeContainer());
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
        Component title = StaffStyle.guiTitleLiteral("Nickname History Directory");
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
                GuiItemBuilder icon = GuiItemBuilder.of(Items.NAME_TAG)
                        .name(rec.lastName, StaffStyle.accentColor(), true)
                        .lore("Known names: " + rec.nameHistory.size(), ChatFormatting.GRAY)
                        .lore("Last seen: " + TS_FMT.format(Instant.ofEpochMilli(rec.lastSeenEpochMs)), ChatFormatting.DARK_GRAY);
                menu.setButton(i, icon.build(), c -> openPlayerNameHistory(viewer, id, () -> openNameHistoryDirectory(viewer, safePage)));
            }

            if (safePage > 0) {
                menu.setButton(45, GuiItemBuilder.of(Items.ARROW).nameFormatted("<yellow><bold>Previous Page</bold>").build(),
                        c -> openNameHistoryDirectory(viewer, safePage - 1));
            }
            menu.setButton(49, GuiItemBuilder.of(Items.ARROW).nameFormatted("<yellow><bold>Back to Admin Panel</bold>").build(),
                    c -> openAdminPanel(viewer, 0));
            if (safePage < maxPage) {
                menu.setButton(53, GuiItemBuilder.of(Items.ARROW).nameFormatted("<yellow><bold>Next Page</bold>").build(),
                        c -> openNameHistoryDirectory(viewer, safePage + 1));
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
                            .lore("Recorded: " + TS_FMT.format(Instant.ofEpochMilli(entry.seenAtEpochMs)), ChatFormatting.GRAY)
                            .build());
                }
            }
            menu.setButton(45, GuiItemBuilder.of(Items.ARROW).nameFormatted("<yellow><bold>Back</bold>").build(), c -> backAction.run());
            menu.setButton(53, GuiItemBuilder.of(Items.BARRIER).nameFormatted("<red><bold>Close</bold>").build(), c -> viewer.closeContainer());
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
            menu.setButton(10, GuiItemBuilder.of(Items.NETHER_STAR)
                    .name("All Staff (Online & Offline)", StaffStyle.primaryColor(), true)
                    .lore("Reset PIN, Bypass 1h Cooldown, Change Rank, View Logs", ChatFormatting.GRAY)
                    .lore("Listed profiles: " + StaffProfileManager.getAll().size(), ChatFormatting.YELLOW)
                    .glint()
                    .build(), c -> openStaffRosterPanel(viewer, 0, true));

            menu.setButton(12, GuiItemBuilder.of(Items.GOLD_INGOT)
                    .nameFormatted("<gold><bold>Rank Management (/setstaff)</bold>")
                    .lore("Assign MODER / ADMIN / OWNER or remove staff", ChatFormatting.GRAY)
                    .build(), c -> openRankPicker(viewer, 0));

            menu.setButton(14, GuiItemBuilder.of(Items.ENDER_EYE)
                    .nameFormatted("<aqua><bold>IP & Multi-Account Tracker</bold>")
                    .lore("Inspect IPs, linked alts & simultaneous online highlights", ChatFormatting.GRAY)
                    .build(), c -> openIpTrackerDirectory(viewer, 0));

            menu.setButton(16, GuiItemBuilder.of(Items.IRON_BARS)
                    .nameFormatted("<red><bold>Demorgan Dimension</bold>")
                    .loreFormatted("<yellow>LMB:</yellow> <gray>Teleport to staffcore:demorgan (/demorgan tp)")
                    .loreFormatted("<yellow>RMB:</yellow> <gray>Active prisoners (" + PunishmentManager.getAllDemorganRecords().size() + ")")
                    .build(), c -> {
                if (c.button() == 1) {
                    openDemorganPrisoners(viewer, 0);
                } else {
                    viewer.closeContainer();
                    PunishmentManager.teleportToDemorgan(viewer);
                }
            });

            menu.setButton(29, GuiItemBuilder.of(Items.PAINTING)
                    .name("Color Themes", StaffStyle.accentColor(), true)
                    .lore("Current: " + StaffCoreConfig.get().resolveTheme().name(), ChatFormatting.GRAY)
                    .lore("Switch DARK_RED / CYBER_BLUE / GOLD_CLASSIC / CUSTOM", ChatFormatting.YELLOW)
                    .build(), c -> openThemeSwitcher(viewer));

            menu.setButton(31, GuiItemBuilder.of(Items.CLOCK)
                    .nameFormatted("<green><bold>Reload Config</bold>")
                    .lore("Reload config/staffcore.json & refresh TAB/tags", ChatFormatting.GRAY)
                    .build(), c -> {
                StaffCoreConfig cfg = StaffCoreConfig.reload();
                DisguiseManager.refreshAllTabs(StaffCompat.getServer(viewer));
                viewer.sendSystemMessage(StaffStyle.successKey(viewer, "staffcore.setstaff.reloaded", cfg.resolveTheme().name()));
                openOwnerPanel(viewer);
            });

            menu.setButton(33, GuiItemBuilder.of(Items.BOOK)
                    .nameFormatted("<yellow><bold>Open Admin Panel (/ap)</bold>")
                    .build(), c -> openAdminPanel(viewer, 0));

            menu.setButton(49, GuiItemBuilder.of(Items.BARRIER).nameFormatted("<red><bold>Close</bold>").build(),
                    c -> viewer.closeContainer());
        });
    }

    public static void openOwnerStaffManage(ServerPlayer viewer, UUID targetId) {
        if (!StaffPermissions.isOwnerOrOp(viewer)) {
            return;
        }
        MinecraftServer server = StaffCompat.getServer(viewer);
        StaffProfile profile = StaffProfileManager.get(targetId);
        if (profile == null) {
            openStaffRosterPanel(viewer, 0, true);
            return;
        }
        String name = profile.realName;
        Component title = StaffStyle.guiTitle(viewer, "staffcore.gui.rank_manage.title", name);

        openMenu(viewer, title, menu -> {
            menu.setButton(10, GuiItemBuilder.of(Items.REDSTONE_TORCH)
                    .nameFormatted("<red><bold>Reset PIN</bold>")
                    .lore("Clears PIN hash & sets stage back to 0", ChatFormatting.GRAY)
                    .build(), c -> {
                StaffProfileManager.resetPin(targetId);
                ServerPlayer online = server.getPlayerList().getPlayer(targetId);
                if (online != null) {
                    if (DutyManager.isOnDuty(online)) {
                        DutyManager.exitDuty(online, false, true);
                    }
                    online.sendSystemMessage(StaffStyle.infoKey(online, "staffcore.pin.reset_target"));
                }
                StaffAuditManager.recordForTarget(targetId, name, profile.group().name(), AuditCategory.STAFF_CHANGE,
                        "PIN reset by " + StaffCompat.getPlayerName(viewer));
                viewer.sendSystemMessage(StaffStyle.successKey(viewer, "staffcore.pin.reset_done", name, profile.group().name()));
                openOwnerStaffManage(viewer, targetId);
            });

            long cd = profile.remainingCooldownMs(System.currentTimeMillis());
            menu.setButton(12, GuiItemBuilder.of(Items.FEATHER)
                    .nameFormatted("<green><bold>Bypass 1h Cooldown</bold>")
                    .lore("Stage: " + profile.stageName(), ChatFormatting.GRAY)
                    .lore(cd > 0 ? "Remaining: " + StaffStyle.formatDuration(cd) : "Marks bypass / sets stage READY", ChatFormatting.YELLOW)
                    .build(), c -> {
                StaffProfileManager.bypassCooldown(targetId);
                StaffAuditManager.recordForTarget(targetId, name, profile.group().name(), AuditCategory.STAFF_CHANGE,
                        "Cooldown bypassed via Owner Panel by " + StaffCompat.getPlayerName(viewer));
                viewer.sendSystemMessage(StaffStyle.successKey(viewer,
                        profile.isReady() ? "staffcore.setstaff.bypass_ready" : "staffcore.setstaff.bypass_pre",
                        name, profile.group().name()));
                openOwnerStaffManage(viewer, targetId);
            });

            menu.setButton(14, GuiItemBuilder.of(Items.BOOK)
                    .nameFormatted("<aqua><bold>View StaffLog</bold>")
                    .lore("Buffered entries: " + StaffAuditManager.getBufferedCount(targetId), ChatFormatting.GRAY)
                    .build(), c -> openStaffLogPanel(viewer, targetId, name, () -> openOwnerStaffManage(viewer, targetId)));

            menu.setButton(16, GuiItemBuilder.of(Items.ENDER_EYE)
                    .nameFormatted("<light_purple><bold>IP & Alt Tracker</bold>")
                    .build(), c -> openIpDetails(viewer, targetId, () -> openOwnerStaffManage(viewer, targetId)));

            addRankButton(menu, 29, Items.IRON_INGOT, viewer, server, targetId, name, StaffGroup.MODER);
            addRankButton(menu, 31, Items.GOLD_INGOT, viewer, server, targetId, name, StaffGroup.ADMIN);
            addRankButton(menu, 33, Items.NETHER_STAR, viewer, server, targetId, name, StaffGroup.OWNER);

            menu.setButton(40, GuiItemBuilder.of(Items.BARRIER)
                    .nameFormatted("<dark_red><bold>Remove from Staff</bold>")
                    .lore("Revokes staff profile immediately", ChatFormatting.GRAY)
                    .build(), c -> {
                ServerPlayer online = server.getPlayerList().getPlayer(targetId);
                if (online != null) {
                    if (DutyManager.isOnDuty(online)) {
                        DutyManager.exitDuty(online, false, true);
                    } else if (DutyManager.isVanished(targetId)) {
                        DutyManager.setVanished(online, false, false);
                    }
                    PinGateManager.unfreezeForRemoval(online);
                    DisguiseManager.onExitDutyComplete(online);
                    online.sendSystemMessage(StaffStyle.infoKey(online, "staffcore.setstaff.removed_target", profile.group().name()));
                }
                StaffChatManager.clear(targetId);
                StaffProfileManager.removeStaff(targetId);
                StaffAuditManager.recordForTarget(targetId, name, profile.group().name(), AuditCategory.STAFF_CHANGE,
                        "Removed from staff via Owner Panel by " + StaffCompat.getPlayerName(viewer));
                viewer.sendSystemMessage(StaffStyle.successKey(viewer, "staffcore.setstaff.removed", name, profile.group().name()));
                openStaffRosterPanel(viewer, 0, true);
            });

            menu.setButton(45, GuiItemBuilder.of(Items.ARROW).nameFormatted("<yellow><bold>Back</bold>").build(),
                    c -> openStaffRosterPanel(viewer, 0, true));
        });
    }

    private static void openRankPicker(ServerPlayer viewer, int page) {
        Component title = StaffStyle.guiTitleLiteral("Select Player for Rank (/setstaff)");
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
                StaffProfile existing = StaffProfileManager.get(id);
                String roleLabel = existing != null ? existing.group().name() : "PLAYER";
                menu.setButton(i, GuiItemBuilder.of(Items.PLAYER_HEAD)
                        .name(rec.lastName, StaffStyle.accentColor(), true)
                        .lore("Current role: " + roleLabel, ChatFormatting.GRAY)
                        .lore("Click to assign MODER / ADMIN / OWNER", ChatFormatting.YELLOW)
                        .build(), c -> openAssignRankTarget(viewer, id, rec.lastName, safePage));
            }

            if (safePage > 0) {
                menu.setButton(45, GuiItemBuilder.of(Items.ARROW).nameFormatted("<yellow><bold>Previous Page</bold>").build(),
                        c -> openRankPicker(viewer, safePage - 1));
            }
            menu.setButton(49, GuiItemBuilder.of(Items.ARROW).nameFormatted("<yellow><bold>Back to Owner Panel</bold>").build(),
                    c -> openOwnerPanel(viewer));
            if (safePage < maxPage) {
                menu.setButton(53, GuiItemBuilder.of(Items.ARROW).nameFormatted("<yellow><bold>Next Page</bold>").build(),
                        c -> openRankPicker(viewer, safePage + 1));
            }
        });
    }

    private static void openAssignRankTarget(ServerPlayer viewer, UUID targetId, String targetName, int returnPage) {
        MinecraftServer server = StaffCompat.getServer(viewer);
        Component title = StaffStyle.guiTitle(viewer, "staffcore.gui.rank_manage.title", targetName);
        openMenu(viewer, title, menu -> {
            addRankButton(menu, 20, Items.IRON_INGOT, viewer, server, targetId, targetName, StaffGroup.MODER);
            addRankButton(menu, 22, Items.GOLD_INGOT, viewer, server, targetId, targetName, StaffGroup.ADMIN);
            addRankButton(menu, 24, Items.NETHER_STAR, viewer, server, targetId, targetName, StaffGroup.OWNER);
            menu.setButton(45, GuiItemBuilder.of(Items.ARROW).nameFormatted("<yellow><bold>Back</bold>").build(),
                    c -> openRankPicker(viewer, returnPage));
        });
    }

    private static void addRankButton(
            StaffGuiMenu menu,
            int slot,
            Item icon,
            ServerPlayer viewer,
            MinecraftServer server,
            UUID targetId,
            String targetName,
            StaffGroup group
    ) {
        menu.setButton(slot, GuiItemBuilder.of(icon)
                .name("Assign " + group.name(), StaffStyle.roleColor(group), true)
                .lore("Sets stage 0 (PENDING_PIN_SETUP)", ChatFormatting.GRAY)
                .build(), c -> {
            ServerPlayer online = server.getPlayerList().getPlayer(targetId);
            if (online != null) {
                if (DutyManager.isOnDuty(online)) {
                    DutyManager.exitDuty(online, false, true);
                }
                PinGateManager.unfreezeForRemoval(online);
                DisguiseManager.onExitDutyComplete(online);
            }
            String actorName = StaffCompat.getPlayerName(viewer);
            StaffProfileManager.assignStaff(targetId, targetName, group, actorName);
            StaffAuditManager.recordForTarget(targetId, targetName, group.name(), AuditCategory.STAFF_CHANGE,
                    "Assigned to " + group.name() + " via Owner Panel by " + actorName);
            viewer.sendSystemMessage(StaffStyle.successKey(viewer, "staffcore.setstaff.assigned", targetName, group.name()));
            if (online != null) {
                online.sendSystemMessage(StaffStyle.infoKey(online, "staffcore.setstaff.assigned_target", group.name()));
            }
            openOwnerStaffManage(viewer, targetId);
        });
    }

    // ==================== IP & MULTI-ACCOUNT TRACKER (WITH SIMULTANEOUS ONLINE HIGHLIGHT) ====================

    private static void openIpTrackerDirectory(ServerPlayer viewer, int page) {
        if (!StaffPermissions.isOwnerOrOp(viewer)) {
            return;
        }
        MinecraftServer server = StaffCompat.getServer(viewer);
        Component title = StaffStyle.guiTitleLiteral("IP & Multi-Account Tracker");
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

                Item iconItem = simultaneousOnline
                        ? Items.REDSTONE_BLOCK
                        : (alts.isEmpty() ? Items.PAPER : Items.REDSTONE);

                GuiItemBuilder icon = GuiItemBuilder.of(iconItem)
                        .name(rec.lastName, simultaneousOnline ? StaffStyle.errorColor() : StaffStyle.accentColor(), true)
                        .lore("Status: " + (selfOnline ? "ONLINE" : "OFFLINE"), selfOnline ? ChatFormatting.GREEN : ChatFormatting.GRAY)
                        .lore("Last IP: " + (rec.lastIp != null ? rec.lastIp : "unknown"), ChatFormatting.GRAY)
                        .lore("Known IPs: " + rec.ipHistory.size() + " | Linked Alts: " + alts.size(),
                                alts.isEmpty() ? ChatFormatting.GREEN : ChatFormatting.GOLD);
                if (simultaneousOnline) {
                    icon.loreFormatted("<red><bold>[SIMULTANEOUS ONLINE ALTS: " + onlineAlts + "]</bold>");
                    icon.glint();
                } else if (onlineAlts > 0) {
                    icon.loreFormatted("<yellow>[Online alts now: " + onlineAlts + "]");
                }
                menu.setButton(i, icon.build(), c -> openIpDetails(viewer, id, () -> openIpTrackerDirectory(viewer, safePage)));
            }

            if (safePage > 0) {
                menu.setButton(45, GuiItemBuilder.of(Items.ARROW).nameFormatted("<yellow><bold>Previous Page</bold>").build(),
                        c -> openIpTrackerDirectory(viewer, safePage - 1));
            }
            menu.setButton(49, GuiItemBuilder.of(Items.ARROW).nameFormatted("<yellow><bold>Back to Owner Panel</bold>").build(),
                    c -> openOwnerPanel(viewer));
            if (safePage < maxPage) {
                menu.setButton(53, GuiItemBuilder.of(Items.ARROW).nameFormatted("<yellow><bold>Next Page</bold>").build(),
                        c -> openIpTrackerDirectory(viewer, safePage + 1));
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
                            .lore(ip.equals(rec.lastIp) ? "Last used IP" : "Historical IP", ChatFormatting.GRAY)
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
                    GuiItemBuilder builder = GuiItemBuilder.of(bothOnline ? Items.EMERALD : Items.PLAYER_HEAD)
                            .name("Alt: " + alt.lastName, bothOnline ? StaffStyle.errorColor() : StaffStyle.accentColor(), true)
                            .lore("UUID: " + alt.uuid, ChatFormatting.DARK_GRAY)
                            .lore("Last IP: " + alt.lastIp, ChatFormatting.GRAY);
                    if (bothOnline) {
                        builder.loreFormatted("<green><bold>[ONLINE SIMULTANEOUSLY!]</bold>");
                        builder.glint();
                    } else if (altOnline) {
                        builder.loreFormatted("<green>[ONLINE]");
                    } else {
                        builder.loreFormatted("<gray>[OFFLINE]");
                    }
                    menu.setDisplay(altSlot++, builder.build());
                }
            }
            menu.setButton(45, GuiItemBuilder.of(Items.ARROW).nameFormatted("<yellow><bold>Back</bold>").build(), c -> backAction.run());
            menu.setButton(53, GuiItemBuilder.of(Items.BARRIER).nameFormatted("<red><bold>Close</bold>").build(), c -> viewer.closeContainer());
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
                menu.setButton(i, GuiItemBuilder.of(Items.IRON_BARS)
                        .name(rec.playerName, ChatFormatting.RED, true)
                        .lore("Time left: " + StaffStyle.formatDuration(rem), ChatFormatting.YELLOW)
                        .lore("Reason: " + rec.reason, ChatFormatting.GRAY)
                        .lore("Issued by: " + rec.issuedBy, ChatFormatting.DARK_GRAY)
                        .loreFormatted("<green>Click to release (/undemorgan)")
                        .build(), c -> {
                    PunishmentManager.releaseFromDemorgan(viewer.createCommandSourceStack(), server, id, rec.playerName, "Owner Panel");
                    openDemorganPrisoners(viewer, safePage);
                });
            }

            menu.setButton(45, GuiItemBuilder.of(Items.ARROW).nameFormatted("<yellow><bold>Back to Owner Panel</bold>").build(),
                    c -> openOwnerPanel(viewer));
            menu.setButton(49, GuiItemBuilder.of(Items.ENDER_PEARL).nameFormatted("<light_purple><bold>Teleport to Demorgan</bold>").build(),
                    c -> {
                        viewer.closeContainer();
                        PunishmentManager.teleportToDemorgan(viewer);
                    });
            menu.setButton(53, GuiItemBuilder.of(Items.BARRIER).nameFormatted("<red><bold>Close</bold>").build(),
                    c -> viewer.closeContainer());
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

            menu.setButton(45, GuiItemBuilder.of(Items.ARROW).nameFormatted("<yellow><bold>Back to Owner Panel</bold>").build(),
                    c -> openOwnerPanel(viewer));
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
                .lore(theme == active ? "ACTIVE THEME" : "Click to activate", theme == active ? ChatFormatting.GREEN : ChatFormatting.GRAY);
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
        StaffProfile profile = StaffProfileManager.get(target);
        if (profile == null) {
            return realName;
        }
        if (StaffPermissions.canSeeRealIdentity(viewer, target)) {
            return realName + " [" + profile.group().name() + "]";
        }
        String alias = DisguiseManager.getOutsideDutyAlias(target.getUUID());
        if (alias != null && DisguiseManager.isAdminMaskedOutsideDuty(profile, target.getUUID())) {
            return alias;
        }
        if (DutyManager.isOnDuty(target) && DisguiseManager.shouldDisguiseOnDuty(profile)) {
            return StaffStyle.roleDisguiseText(profile.group());
        }
        return realName;
    }
}
