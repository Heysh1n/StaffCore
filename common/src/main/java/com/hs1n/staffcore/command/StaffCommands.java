package com.hs1n.staffcore.command;

import com.hs1n.staffcore.audit.AuditCategory;
import com.hs1n.staffcore.audit.AuditEntry;
import com.hs1n.staffcore.audit.StaffAuditManager;
import com.hs1n.staffcore.auth.ManualFreezeManager;
import com.hs1n.staffcore.auth.PinGateManager;
import com.hs1n.staffcore.compat.ResolvedIdentity;
import com.hs1n.staffcore.compat.StaffCompat;
import com.hs1n.staffcore.config.StaffCoreConfig;
import com.hs1n.staffcore.config.StaffGroup;
import com.hs1n.staffcore.config.StaffStyle;
import com.hs1n.staffcore.disguise.DisguiseManager;
import com.hs1n.staffcore.duty.DutyManager;
import com.hs1n.staffcore.gui.StaffGuiPanels;
import com.hs1n.staffcore.punish.PunishmentManager;
import com.hs1n.staffcore.staff.StaffChatManager;
import com.hs1n.staffcore.staff.StaffPermissions;
import com.hs1n.staffcore.staff.StaffProfile;
import com.hs1n.staffcore.staff.StaffProfileManager;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public final class StaffCommands {
    private static final int DEFAULT_LOG_LIMIT = 15;
    private static final int MAX_LOG_DISPLAY = 50;

    private StaffCommands() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        registerSetStaff(dispatcher);
        registerPin(dispatcher);
        registerStaffAndAduty(dispatcher);
        registerVanish(dispatcher);
        registerStaffLog(dispatcher);
        registerStaffChat(dispatcher);
        registerFreeze(dispatcher);
        registerDemorgan(dispatcher);
        registerPacifist(dispatcher);
        registerGuiPanels(dispatcher);
    }

    private static void registerSetStaff(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("setstaff")
                .requires(StaffPermissions::isOwnerOrOp)
                .then(Commands.literal("bypass")
                        .then(Commands.argument("player", StringArgumentType.word())
                                .suggests(StaffCommands::suggestStaffAndOnlinePlayers)
                                .executes(ctx -> executeSetStaffBypass(ctx.getSource(), StringArgumentType.getString(ctx, "player")))))
                .then(Commands.literal("remove")
                        .then(Commands.argument("player", StringArgumentType.word())
                                .suggests(StaffCommands::suggestStaffNames)
                                .executes(ctx -> executeSetStaffRemove(ctx.getSource(), StringArgumentType.getString(ctx, "player")))))
                .then(Commands.literal("resetpin")
                        .then(Commands.argument("player", StringArgumentType.word())
                                .suggests(StaffCommands::suggestStaffNames)
                                .executes(ctx -> executeSetStaffResetPin(ctx.getSource(), StringArgumentType.getString(ctx, "player")))))
                .then(Commands.literal("reload")
                        .executes(ctx -> executeReload(ctx.getSource())))
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests(StaffCommands::suggestStaffAndOnlinePlayers)
                        .then(Commands.argument("groupId", StringArgumentType.word())
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                                        Arrays.stream(StaffGroup.values()).map(Enum::name),
                                        builder
                                ))
                                .executes(ctx -> executeSetStaffAssign(
                                        ctx.getSource(),
                                        StringArgumentType.getString(ctx, "player"),
                                        StringArgumentType.getString(ctx, "groupId")
                                )))));
    }

    private static void registerPin(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("pin")
                .then(Commands.literal("setup")
                        .then(Commands.argument("code", StringArgumentType.word())
                                .executes(ctx -> {
                                    ServerPlayer player = ctx.getSource().getPlayer();
                                    if (player == null) {
                                        ctx.getSource().sendFailure(StaffStyle.errorKey(ctx.getSource(), "staffcore.common.player_only"));
                                        return 0;
                                    }
                                    return PinGateManager.handlePinSetup(player, StringArgumentType.getString(ctx, "code")) ? 1 : 0;
                                })))
                .then(Commands.argument("code", StringArgumentType.word())
                        .executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayer();
                            if (player == null) {
                                ctx.getSource().sendFailure(StaffStyle.errorKey(ctx.getSource(), "staffcore.common.player_only"));
                                return 0;
                            }
                            return PinGateManager.handlePinVerify(player, StringArgumentType.getString(ctx, "code")) ? 1 : 0;
                        })));
    }

    private static void registerStaffAndAduty(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("staff")
                .executes(ctx -> executeToggleDuty(ctx.getSource()))
                .then(Commands.literal("vanish")
                        .executes(ctx -> executeToggleVanish(ctx.getSource())))
                .then(Commands.literal("status")
                        .executes(ctx -> executeStaffStatus(ctx.getSource()))));

        dispatcher.register(Commands.literal("aduty")
                .requires(StaffPermissions::isAdminOrAbove)
                .executes(ctx -> executeToggleDuty(ctx.getSource())));
    }

    private static void registerVanish(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("vanish")
                .requires(StaffPermissions::isModerOrAbove)
                .executes(ctx -> executeToggleVanish(ctx.getSource())));

        dispatcher.register(Commands.literal("v")
                .requires(StaffPermissions::isModerOrAbove)
                .executes(ctx -> executeToggleVanish(ctx.getSource())));
    }

    private static void registerStaffLog(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("stafflog")
                .requires(StaffPermissions::canViewStaffLogs)
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests(StaffCommands::suggestStaffAndOnlinePlayers)
                        .executes(ctx -> executeStaffLog(
                                ctx.getSource(),
                                StringArgumentType.getString(ctx, "player"),
                                DEFAULT_LOG_LIMIT
                        ))
                        .then(Commands.argument("limit", IntegerArgumentType.integer(1, MAX_LOG_DISPLAY))
                                .executes(ctx -> executeStaffLog(
                                        ctx.getSource(),
                                        StringArgumentType.getString(ctx, "player"),
                                        IntegerArgumentType.getInteger(ctx, "limit")
                                )))));
    }

    private static void registerStaffChat(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("aa")
                .requires(StaffPermissions::canUseStaffChat)
                .then(Commands.literal("toggle")
                        .executes(ctx -> executeToggleAdminChat(ctx.getSource())))
                .then(Commands.argument("message", StringArgumentType.greedyString())
                        .executes(ctx -> executeStaffChat(
                                ctx.getSource(),
                                StringArgumentType.getString(ctx, "message")
                        ))));

        dispatcher.register(Commands.literal("adminchat")
                .requires(StaffPermissions::canUseStaffChat)
                .then(Commands.literal("toggle")
                        .executes(ctx -> executeToggleAdminChat(ctx.getSource())))
                .then(Commands.argument("message", StringArgumentType.greedyString())
                        .executes(ctx -> executeStaffChat(
                                ctx.getSource(),
                                StringArgumentType.getString(ctx, "message")
                        ))));

        dispatcher.register(Commands.literal("chat")
                .requires(StaffPermissions::canUseStaffChat)
                .then(Commands.literal("a")
                        .executes(ctx -> executeSetAdminChatMode(ctx.getSource(), true)))
                .then(Commands.literal("global")
                        .executes(ctx -> executeSetAdminChatMode(ctx.getSource(), false))));
    }

    private static void registerFreeze(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("freeze")
                .requires(StaffPermissions::isModerOrAbove)
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests(StaffCommands::suggestOnlinePlayers)
                        .executes(ctx -> executeFreeze(ctx.getSource(), StringArgumentType.getString(ctx, "player"), true))));

        dispatcher.register(Commands.literal("unfreeze")
                .requires(StaffPermissions::isModerOrAbove)
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests(StaffCommands::suggestOnlinePlayers)
                        .executes(ctx -> executeFreeze(ctx.getSource(), StringArgumentType.getString(ctx, "player"), false))));
    }

    private static void registerDemorgan(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("demorgan")
                .requires(StaffPermissions::isAdminOrAbove)
                .then(Commands.literal("tp")
                        .requires(StaffPermissions::isOwnerOrOp)
                        .executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayer();
                            if (player == null) {
                                ctx.getSource().sendFailure(StaffStyle.errorKey(ctx.getSource(), "staffcore.common.player_only"));
                                return 0;
                            }
                            return PunishmentManager.teleportToDemorgan(player) ? 1 : 0;
                        }))
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests(StaffCommands::suggestOnlinePlayers)
                        .then(Commands.argument("minutes", IntegerArgumentType.integer(1, 43200))
                                .then(Commands.argument("reason", StringArgumentType.greedyString())
                                        .executes(ctx -> executeDemorgan(
                                                ctx.getSource(),
                                                StringArgumentType.getString(ctx, "player"),
                                                IntegerArgumentType.getInteger(ctx, "minutes"),
                                                StringArgumentType.getString(ctx, "reason")
                                        ))))));

        dispatcher.register(Commands.literal("undemorgan")
                .requires(StaffPermissions::isAdminOrAbove)
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests(StaffCommands::suggestDemorganPrisoners)
                        .executes(ctx -> executeUnDemorgan(
                                ctx.getSource(),
                                StringArgumentType.getString(ctx, "player"),
                                "Released"
                        ))
                        .then(Commands.argument("reason", StringArgumentType.greedyString())
                                .executes(ctx -> executeUnDemorgan(
                                        ctx.getSource(),
                                        StringArgumentType.getString(ctx, "player"),
                                        StringArgumentType.getString(ctx, "reason")
                                )))));
    }

    private static void registerPacifist(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("pacifist")
                .requires(StaffPermissions::isAdminOrAbove)
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests(StaffCommands::suggestOnlinePlayers)
                        .executes(ctx -> executePacifist(
                                ctx.getSource(),
                                StringArgumentType.getString(ctx, "player"),
                                0
                        ))
                        .then(Commands.argument("minutes", IntegerArgumentType.integer(0, 43200))
                                .executes(ctx -> executePacifist(
                                        ctx.getSource(),
                                        StringArgumentType.getString(ctx, "player"),
                                        IntegerArgumentType.getInteger(ctx, "minutes")
                                )))));

        dispatcher.register(Commands.literal("unpacifist")
                .requires(StaffPermissions::isAdminOrAbove)
                .then(Commands.argument("player", StringArgumentType.word())
                        .suggests(StaffCommands::suggestOnlinePlayers)
                        .executes(ctx -> executeUnPacifist(
                                ctx.getSource(),
                                StringArgumentType.getString(ctx, "player")
                        ))));
    }

    private static void registerGuiPanels(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("mp")
                .requires(StaffPermissions::isModerOrAbove)
                .executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayer();
                    if (player == null) {
                        ctx.getSource().sendFailure(StaffStyle.errorKey(ctx.getSource(), "staffcore.common.player_only"));
                        return 0;
                    }
                    StaffGuiPanels.openModerPanel(player, 0);
                    return 1;
                }));

        dispatcher.register(Commands.literal("ap")
                .requires(StaffPermissions::isAdminOrAbove)
                .executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayer();
                    if (player == null) {
                        ctx.getSource().sendFailure(StaffStyle.errorKey(ctx.getSource(), "staffcore.common.player_only"));
                        return 0;
                    }
                    StaffGuiPanels.openAdminPanel(player, 0);
                    return 1;
                }));

        dispatcher.register(Commands.literal("mt")
                .requires(StaffPermissions::isAdminOrAbove)
                .executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayer();
                    if (player == null) {
                        ctx.getSource().sendFailure(StaffStyle.errorKey(ctx.getSource(), "staffcore.common.player_only"));
                        return 0;
                    }
                    StaffGuiPanels.openMediaTrollSelector(player, 0);
                    return 1;
                }));

        // Strictly namespaced with staffcore: — never collides with vanilla /op
        dispatcher.register(Commands.literal("staffcore:ownerpanel")
                .requires(StaffPermissions::isOwnerOrOp)
                .executes(ctx -> openOwnerPanelCommand(ctx.getSource())));

        dispatcher.register(Commands.literal("staffcore:op")
                .requires(StaffPermissions::isOwnerOrOp)
                .executes(ctx -> openOwnerPanelCommand(ctx.getSource())));
    }

    private static int openOwnerPanelCommand(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendFailure(StaffStyle.errorKey(source, "staffcore.common.player_only"));
            return 0;
        }
        StaffGuiPanels.openOwnerPanel(player);
        return 1;
    }

    private static int executeSetStaffAssign(CommandSourceStack source, String playerArg, String groupArg) {
        StaffGroup group = StaffGroup.fromString(groupArg);
        if (group == null) {
            source.sendFailure(StaffStyle.errorKey(source, "staffcore.setstaff.invalid_group", groupArg));
            return 0;
        }

        MinecraftServer server = source.getServer();
        Optional<ResolvedIdentity> resolved = StaffProfileManager.resolvePlayer(server, playerArg);
        if (resolved.isEmpty()) {
            source.sendFailure(StaffStyle.errorKey(source, "staffcore.common.player_not_found", playerArg));
            return 0;
        }

        ResolvedIdentity identity = resolved.get();
        ServerPlayer onlineTarget = server.getPlayerList().getPlayer(identity.uuid());
        if (onlineTarget != null) {
            if (DutyManager.isOnDuty(onlineTarget)) {
                DutyManager.exitDuty(onlineTarget, false, true);
            } else if (DutyManager.isVanished(identity.uuid())) {
                DutyManager.setVanished(onlineTarget, false, false);
            }
            PinGateManager.unfreezeForRemoval(onlineTarget);
            DisguiseManager.onExitDutyComplete(onlineTarget);
        }
        StaffChatManager.clear(identity.uuid());

        String actorName = source.getTextName();
        StaffProfileManager.assignStaff(identity.uuid(), identity.name(), group, actorName);
        StaffAuditManager.recordForTarget(
                identity.uuid(),
                identity.name(),
                group.name(),
                AuditCategory.STAFF_CHANGE,
                "Assigned to " + group.name() + " (stage=0 PENDING_PIN_SETUP) by " + actorName
        );

        source.sendSuccess(() -> StaffStyle.successKey(source, "staffcore.setstaff.assigned", identity.name(), group.name()), true);
        if (onlineTarget != null) {
            onlineTarget.sendSystemMessage(StaffStyle.infoKey(onlineTarget, "staffcore.setstaff.assigned_target", group.name()));
            DisguiseManager.refreshTabForAll(server, onlineTarget);
        }
        return 1;
    }

    private static int executeSetStaffBypass(CommandSourceStack source, String playerArg) {
        MinecraftServer server = source.getServer();
        StaffProfile profile = StaffProfileManager.findByName(playerArg);
        if (profile == null) {
            Optional<ResolvedIdentity> resolved = StaffProfileManager.resolvePlayer(server, playerArg);
            if (resolved.isPresent()) {
                profile = StaffProfileManager.get(resolved.get().uuid());
            }
        }
        if (profile == null || profile.uuidValue() == null) {
            source.sendFailure(StaffStyle.errorKey(source, "staffcore.common.profile_not_found", playerArg));
            return 0;
        }

        UUID targetUuid = profile.uuidValue();
        String targetName = profile.realName;
        String groupName = profile.group().name();
        String prevStage = profile.stageName();
        StaffProfileManager.bypassCooldown(targetUuid);

        StaffAuditManager.recordForTarget(
                targetUuid,
                targetName,
                groupName,
                AuditCategory.STAFF_CHANGE,
                "Onboarding cooldown bypassed (" + prevStage + " -> " + profile.stageName() + ") by " + source.getTextName()
        );

        String key = profile.isReady() ? "staffcore.setstaff.bypass_ready" : "staffcore.setstaff.bypass_pre";
        source.sendSuccess(() -> StaffStyle.successKey(source, key, targetName, groupName), true);

        ServerPlayer onlineTarget = server.getPlayerList().getPlayer(targetUuid);
        if (onlineTarget != null) {
            onlineTarget.sendSystemMessage(StaffStyle.successKey(onlineTarget, "staffcore.setstaff.bypass_target"));
        }
        return 1;
    }

    private static int executeSetStaffRemove(CommandSourceStack source, String playerArg) {
        MinecraftServer server = source.getServer();
        StaffProfile profile = StaffProfileManager.findByName(playerArg);
        if (profile == null) {
            Optional<ResolvedIdentity> resolved = StaffProfileManager.resolvePlayer(server, playerArg);
            if (resolved.isPresent()) {
                profile = StaffProfileManager.get(resolved.get().uuid());
            }
        }
        if (profile == null || profile.uuidValue() == null) {
            source.sendFailure(StaffStyle.errorKey(source, "staffcore.common.profile_not_found", playerArg));
            return 0;
        }

        UUID targetUuid = profile.uuidValue();
        String removedName = profile.realName;
        String removedGroup = profile.group().name();
        ServerPlayer onlineTarget = server.getPlayerList().getPlayer(targetUuid);
        if (onlineTarget != null) {
            if (DutyManager.isOnDuty(onlineTarget)) {
                DutyManager.exitDuty(onlineTarget, false, true);
            } else if (DutyManager.isVanished(targetUuid)) {
                DutyManager.setVanished(onlineTarget, false, false);
            }
            PinGateManager.unfreezeForRemoval(onlineTarget);
            DisguiseManager.onExitDutyComplete(onlineTarget);
        }
        StaffChatManager.clear(targetUuid);

        StaffProfileManager.removeStaff(targetUuid);
        StaffAuditManager.recordForTarget(
                targetUuid,
                removedName,
                removedGroup,
                AuditCategory.STAFF_CHANGE,
                "Removed from staff (" + removedGroup + ") by " + source.getTextName()
        );

        if (onlineTarget != null) {
            onlineTarget.sendSystemMessage(StaffStyle.infoKey(onlineTarget, "staffcore.setstaff.removed_target", removedGroup));
            DisguiseManager.refreshTabForAll(server, onlineTarget);
        }

        source.sendSuccess(() -> StaffStyle.successKey(source, "staffcore.setstaff.removed", removedName, removedGroup), true);
        return 1;
    }

    private static int executeSetStaffResetPin(CommandSourceStack source, String playerArg) {
        MinecraftServer server = source.getServer();
        StaffProfile profile = StaffProfileManager.findByName(playerArg);
        if (profile == null || profile.uuidValue() == null) {
            source.sendFailure(StaffStyle.errorKey(source, "staffcore.common.profile_not_found", playerArg));
            return 0;
        }
        UUID targetUuid = profile.uuidValue();
        String targetName = profile.realName;
        String groupName = profile.group().name();
        StaffProfileManager.resetPin(targetUuid);

        ServerPlayer online = server.getPlayerList().getPlayer(targetUuid);
        if (online != null) {
            if (DutyManager.isOnDuty(online)) {
                DutyManager.exitDuty(online, false, true);
            }
            online.sendSystemMessage(StaffStyle.infoKey(online, "staffcore.pin.reset_target"));
        }
        StaffAuditManager.recordForTarget(
                targetUuid, targetName, groupName, AuditCategory.STAFF_CHANGE,
                "PIN reset by " + source.getTextName()
        );
        source.sendSuccess(() -> StaffStyle.successKey(source, "staffcore.pin.reset_done", targetName, groupName), true);
        return 1;
    }

    private static int executeReload(CommandSourceStack source) {
        StaffCoreConfig cfg = StaffCoreConfig.reload();
        DisguiseManager.refreshAllTabs(source.getServer());
        source.sendSuccess(() -> StaffStyle.successKey(source, "staffcore.setstaff.reloaded", cfg.resolveTheme().name()), true);
        return 1;
    }

    private static int executeToggleDuty(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendFailure(StaffStyle.errorKey(source, "staffcore.common.player_only"));
            return 0;
        }
        return DutyManager.toggleDutyCommand(player) ? 1 : 0;
    }

    private static int executeToggleVanish(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendFailure(StaffStyle.errorKey(source, "staffcore.common.player_only"));
            return 0;
        }
        if (PinGateManager.isFrozen(player)) {
            PinGateManager.remindFrozen(player);
            return 0;
        }
        DutyManager.toggleVanish(player);
        return 1;
    }

    private static int executeStaffStatus(CommandSourceStack source) {
        ServerPlayer viewer = source.getPlayer();
        if (viewer != null && PinGateManager.isFrozen(viewer)) {
            PinGateManager.remindFrozen(viewer);
            return 0;
        }
        if (viewer != null && !StaffPermissions.isModerOrAbove(viewer)) {
            source.sendFailure(StaffStyle.errorKey(source, "staffcore.common.no_permission"));
            return 0;
        }

        MinecraftServer server = source.getServer();
        source.sendSuccess(() -> StaffStyle.infoKey(source, "staffcore.status.header"), false);
        int count = 0;

        // ONLY iterate explicitly listed staff_profiles — Hidden OP NEVER appears!
        for (StaffProfile profile : StaffProfileManager.getAllSorted()) {
            UUID id = profile.uuidValue();
            if (id == null) {
                continue;
            }
            ServerPlayer online = server.getPlayerList().getPlayer(id);
            if (online == null) {
                continue;
            }
            boolean seeReal = viewer == null || StaffPermissions.canSeeRealIdentity(viewer, online);
            if (!seeReal && !StaffPermissions.isAdminOrAbove(viewer)) {
                continue;
            }
            DutyManager.AdminStatus status = DutyManager.getAdminStatus(server, id);
            MutableComponent line = Component.literal(" - ")
                    .withStyle(Style.EMPTY.withColor(StaffStyle.secondaryColor()))
                    .append(StaffStyle.rolePrefixComponent(profile.group()))
                    .append(Component.literal(" " + profile.realName + " ")
                            .withStyle(Style.EMPTY.withColor(StaffStyle.accentColor())))
                    .append(Component.literal("[" + status.name() + "]")
                            .withStyle(Style.EMPTY.withColor(status == DutyManager.AdminStatus.ON_DUTY
                                    ? StaffStyle.successColor() : StaffStyle.primaryColor())));
            source.sendSuccess(() -> line, false);
            count++;
        }
        if (count == 0) {
            source.sendSuccess(() -> StaffStyle.infoKey(source, "staffcore.status.empty"), false);
        }
        return 1;
    }

    private static int executeStaffLog(CommandSourceStack source, String playerArg, int limit) {
        MinecraftServer server = source.getServer();
        UUID targetUuid = null;
        String displayName = playerArg;

        StaffProfile profile = StaffProfileManager.findByName(playerArg);
        if (profile != null && profile.uuidValue() != null) {
            targetUuid = profile.uuidValue();
            displayName = profile.realName;
        } else {
            ServerPlayer online = server.getPlayerList().getPlayerByName(playerArg);
            if (online != null) {
                targetUuid = online.getUUID();
                displayName = StaffCompat.getPlayerName(online);
            } else {
                targetUuid = StaffAuditManager.findIndexedUuid(playerArg);
            }
        }

        if (targetUuid == null) {
            source.sendFailure(StaffStyle.errorKey(source, "staffcore.common.profile_not_found", playerArg));
            return 0;
        }

        List<AuditEntry> entries = StaffAuditManager.getRecentEntries(targetUuid, limit);
        int totalBuffered = StaffAuditManager.getBufferedCount(targetUuid);
        String finalName = displayName;
        String groupLabel = profile != null ? " [" + profile.group().name() + "]" : "";

        source.sendSuccess(() -> StaffStyle.infoKey(
                source, "staffcore.log.header", finalName, groupLabel, entries.size(), totalBuffered
        ), false);

        if (entries.isEmpty()) {
            source.sendSuccess(() -> StaffStyle.infoKey(source, "staffcore.log.empty"), false);
            return 1;
        }

        for (AuditEntry entry : entries) {
            MutableComponent line = Component.literal("[" + entry.timeText() + "] ")
                    .withStyle(Style.EMPTY.withColor(StaffStyle.secondaryColor()))
                    .append(Component.literal("[" + entry.category().name() + "] ")
                            .withStyle(Style.EMPTY.withColor(categoryColor(entry.category()))))
                    .append(Component.literal("(" + entry.x() + "," + entry.y() + "," + entry.z() + ") ")
                            .withStyle(ChatFormatting.DARK_GRAY))
                    .append(Component.literal(entry.details()).withStyle(ChatFormatting.WHITE));
            source.sendSuccess(() -> line, false);
        }
        return 1;
    }

    private static int executeStaffChat(CommandSourceStack source, String message) {
        return StaffChatManager.sendFromSource(source, message) ? 1 : 0;
    }

    private static int executeToggleAdminChat(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendFailure(StaffStyle.errorKey(source, "staffcore.common.player_only"));
            return 0;
        }
        if (PinGateManager.isFrozen(player)) {
            PinGateManager.remindFrozen(player);
            return 0;
        }
        boolean enabled = StaffChatManager.toggleAdminChatMode(player);
        player.sendSystemMessage(StaffStyle.infoKey(player, enabled ? "staffcore.chat.admin_on" : "staffcore.chat.global_on"));
        return 1;
    }

    private static int executeSetAdminChatMode(CommandSourceStack source, boolean adminMode) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendFailure(StaffStyle.errorKey(source, "staffcore.common.player_only"));
            return 0;
        }
        if (PinGateManager.isFrozen(player)) {
            PinGateManager.remindFrozen(player);
            return 0;
        }
        StaffChatManager.setAdminChatMode(player, adminMode);
        player.sendSystemMessage(StaffStyle.infoKey(player, adminMode ? "staffcore.chat.admin_on" : "staffcore.chat.global_on"));
        return 1;
    }

    private static int executeFreeze(CommandSourceStack source, String playerArg, boolean freeze) {
        ServerPlayer target = source.getServer().getPlayerList().getPlayerByName(playerArg);
        if (target == null) {
            source.sendFailure(StaffStyle.errorKey(source, "staffcore.common.player_not_found", playerArg));
            return 0;
        }
        if (!StaffPermissions.canPunishTarget(source, target)) {
            source.sendFailure(StaffStyle.errorKey(source, "staffcore.common.cannot_target", StaffCompat.getPlayerName(target)));
            return 0;
        }
        if (freeze) {
            return ManualFreezeManager.freeze(source, target) ? 1 : 0;
        }
        return ManualFreezeManager.unfreeze(source, target) ? 1 : 0;
    }

    private static int executeDemorgan(CommandSourceStack source, String playerArg, int minutes, String reason) {
        ServerPlayer target = source.getServer().getPlayerList().getPlayerByName(playerArg);
        if (target == null) {
            source.sendFailure(StaffStyle.errorKey(source, "staffcore.common.player_not_found", playerArg));
            return 0;
        }
        if (!StaffPermissions.canPunishTarget(source, target)) {
            source.sendFailure(StaffStyle.errorKey(source, "staffcore.common.cannot_target", StaffCompat.getPlayerName(target)));
            return 0;
        }
        return PunishmentManager.sendToDemorgan(source, target, minutes, reason) ? 1 : 0;
    }

    private static int executeUnDemorgan(CommandSourceStack source, String playerArg, String reason) {
        MinecraftServer server = source.getServer();
        Optional<ResolvedIdentity> resolved = StaffProfileManager.resolvePlayer(server, playerArg);
        if (resolved.isEmpty()) {
            source.sendFailure(StaffStyle.errorKey(source, "staffcore.common.player_not_found", playerArg));
            return 0;
        }
        ResolvedIdentity id = resolved.get();
        return PunishmentManager.releaseFromDemorgan(source, server, id.uuid(), id.name(), reason) ? 1 : 0;
    }

    private static int executePacifist(CommandSourceStack source, String playerArg, int minutes) {
        MinecraftServer server = source.getServer();
        ServerPlayer online = server.getPlayerList().getPlayerByName(playerArg);
        if (online != null) {
            if (!StaffPermissions.canPunishTarget(source, online)) {
                source.sendFailure(StaffStyle.errorKey(source, "staffcore.common.cannot_target", StaffCompat.getPlayerName(online)));
                return 0;
            }
            return PunishmentManager.applyPacifist(source, server, online.getUUID(), StaffCompat.getPlayerName(online), minutes) ? 1 : 0;
        }
        Optional<ResolvedIdentity> resolved = StaffProfileManager.resolvePlayer(server, playerArg);
        if (resolved.isEmpty()) {
            source.sendFailure(StaffStyle.errorKey(source, "staffcore.common.player_not_found", playerArg));
            return 0;
        }
        ResolvedIdentity id = resolved.get();
        return PunishmentManager.applyPacifist(source, server, id.uuid(), id.name(), minutes) ? 1 : 0;
    }

    private static int executeUnPacifist(CommandSourceStack source, String playerArg) {
        MinecraftServer server = source.getServer();
        Optional<ResolvedIdentity> resolved = StaffProfileManager.resolvePlayer(server, playerArg);
        if (resolved.isEmpty()) {
            source.sendFailure(StaffStyle.errorKey(source, "staffcore.common.player_not_found", playerArg));
            return 0;
        }
        ResolvedIdentity id = resolved.get();
        return PunishmentManager.removePacifist(source, server, id.uuid(), id.name()) ? 1 : 0;
    }

    private static TextColor categoryColor(AuditCategory category) {
        return switch (category) {
            case PUNISHMENT, PIN_FAIL -> StaffStyle.errorColor();
            case DUTY_ENTER, PIN_SUCCESS -> StaffStyle.successColor();
            case TELEPORT, CONTAINER, TROLL -> StaffStyle.accentColor();
            case STAFF_CHAT -> StaffStyle.staffChatColor();
            default -> StaffStyle.primaryColor();
        };
    }

    private static CompletableFuture<Suggestions> suggestOnlinePlayers(
            CommandContext<CommandSourceStack> ctx,
            SuggestionsBuilder builder
    ) {
        Set<String> names = new LinkedHashSet<>();
        MinecraftServer server = ctx.getSource().getServer();
        if (server != null) {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                names.add(StaffCompat.getPlayerName(player));
            }
        }
        return SharedSuggestionProvider.suggest(names, builder);
    }

    private static CompletableFuture<Suggestions> suggestStaffNames(
            CommandContext<CommandSourceStack> ctx,
            SuggestionsBuilder builder
    ) {
        Set<String> names = new LinkedHashSet<>();
        for (StaffProfile profile : StaffProfileManager.getAll()) {
            if (profile.realName != null && !profile.realName.isBlank()) {
                names.add(profile.realName);
            }
        }
        return SharedSuggestionProvider.suggest(names, builder);
    }

    private static CompletableFuture<Suggestions> suggestStaffAndOnlinePlayers(
            CommandContext<CommandSourceStack> ctx,
            SuggestionsBuilder builder
    ) {
        Set<String> names = new LinkedHashSet<>();
        MinecraftServer server = ctx.getSource().getServer();
        if (server != null) {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                names.add(StaffCompat.getPlayerName(player));
            }
        }
        for (StaffProfile profile : StaffProfileManager.getAll()) {
            if (profile.realName != null && !profile.realName.isBlank()) {
                names.add(profile.realName);
            }
        }
        return SharedSuggestionProvider.suggest(names, builder);
    }

    private static CompletableFuture<Suggestions> suggestDemorganPrisoners(
            CommandContext<CommandSourceStack> ctx,
            SuggestionsBuilder builder
    ) {
        Set<String> names = new LinkedHashSet<>();
        for (PunishmentManager.DemorganRecord rec : PunishmentManager.getAllDemorganRecords()) {
            if (rec.playerName != null && !rec.playerName.isBlank()) {
                names.add(rec.playerName);
            }
        }
        return SharedSuggestionProvider.suggest(names, builder);
    }
}
