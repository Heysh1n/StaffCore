package com.hs1n.staffcore.staff;

import com.hs1n.heynightlib.permission.PermissionService;
import com.hs1n.staffcore.StaffCore;
import com.hs1n.staffcore.auth.PinGateManager;
import com.hs1n.staffcore.compat.StaffCompat;
import com.hs1n.staffcore.config.StaffGroup;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;
import java.util.function.Predicate;

public final class StaffPermissions {
    // Role / group / legacy nodes
    public static final String NODE_OWNER = "staffcore.owner";
    public static final String NODE_ADMIN = "staffcore.admin";
    public static final String NODE_MODER = "staffcore.moder";
    public static final String NODE_MEDIA = "staffcore.media";
    public static final String NODE_ROLE_OWNER = "staffcore.role.owner";
    public static final String NODE_ROLE_ADMIN = "staffcore.role.admin";
    public static final String NODE_ROLE_MODER = "staffcore.role.moder";
    public static final String NODE_ROLE_MEDIA = "staffcore.role.media";
    public static final String NODE_GROUP_OWNER = "staffcore.group.owner";
    public static final String NODE_GROUP_ADMIN = "staffcore.group.admin";
    public static final String NODE_GROUP_MODER = "staffcore.group.moder";
    public static final String NODE_GROUP_MEDIA = "staffcore.group.media";

    public static final String NODE_LOGS = "staffcore.logs";
    public static final String NODE_STAFFCHAT = "staffcore.staffchat";
    public static final String NODE_SEE_REAL_NAME = "staffcore.see_real_name";
    public static final String NODE_SEE_VANISHED = "staffcore.see_vanished";
    public static final String NODE_BYPASS_COOLDOWN = "staffcore.bypass_cooldown";

    // Granular command nodes (staffcore.command.*)
    public static final String CMD_SETSTAFF = "staffcore.command.setstaff";
    public static final String CMD_RESETPIN = "staffcore.command.resetpin";
    public static final String CMD_STAFF = "staffcore.command.staff";
    public static final String CMD_ADUTY = "staffcore.command.aduty";
    public static final String CMD_VANISH = "staffcore.command.vanish";
    public static final String CMD_FAKECHANGE = "staffcore.command.fakechange";
    public static final String CMD_STAFFLOG = "staffcore.command.stafflog";
    public static final String CMD_STAFFCHAT = "staffcore.command.staffchat";
    public static final String CMD_FREEZE = "staffcore.command.freeze";
    public static final String CMD_DEMORGAN = "staffcore.command.demorgan";
    public static final String CMD_DEMORGAN_TP = "staffcore.command.demorgan.tp";
    public static final String CMD_PACIFIST = "staffcore.command.pacifist";
    public static final String CMD_MP = "staffcore.command.mp";
    public static final String CMD_AP = "staffcore.command.ap";
    public static final String CMD_MT = "staffcore.command.mt";
    public static final String CMD_MEDIAPANEL = "staffcore.command.mediapanel";
    public static final String CMD_OWNERPANEL = "staffcore.command.ownerpanel";

    // Granular bypass nodes (staffcore.bypass.*)
    public static final String BYPASS_COOLDOWN = "staffcore.bypass.cooldown";
    public static final String BYPASS_ANTICHEAT = "staffcore.bypass.anticheat";
    public static final String BYPASS_DEMORGAN = "staffcore.bypass.demorgan";
    public static final String BYPASS_FREEZE = "staffcore.bypass.freeze";
    public static final String BYPASS_PACIFIST = "staffcore.bypass.pacifist";
    public static final String BYPASS_PUNISH = "staffcore.bypass.punish";

    private StaffPermissions() {
    }

    /**
     * Hidden OP: a player with vanilla OP level 4 (or staffcore.owner node) who is NOT
     * explicitly listed as active staff in staff_profiles.json. Has full '*' access to all
     * commands & panels, never appears in staff rosters, and looks like a regular player.
     */
    public static boolean isHiddenOp(ServerPlayer player) {
        if (player == null) {
            return false;
        }
        return StaffProfileManager.getActive(player) == null
                && (PermissionService.hasPermission(player, NODE_OWNER, 4)
                || PermissionService.hasPermission(player, NODE_ROLE_OWNER, 4)
                || PermissionService.hasPermission(player, NODE_GROUP_OWNER, 4));
    }

    public static boolean isListedStaff(UUID uuid) {
        return StaffProfileManager.getActive(uuid) != null;
    }

    public static boolean isOwnerOrOp(CommandSourceStack source) {
        if (source == null) {
            return false;
        }
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            return StaffCompat.hasOpLevel(source, 4);
        }
        return isOwnerOrOp(player);
    }

    public static boolean isOwnerOrOp(ServerPlayer player) {
        if (player == null) {
            return false;
        }
        if (isHiddenOp(player)) {
            return true;
        }
        StaffProfile profile = StaffProfileManager.getActive(player);
        if (profile != null && profile.group() == StaffGroup.OWNER && !PinGateManager.isFrozen(player)) {
            return true;
        }
        if (PinGateManager.isFrozen(player)) {
            return false;
        }
        return PermissionService.hasPermission(player, NODE_OWNER, 4)
                || PermissionService.hasPermission(player, NODE_ROLE_OWNER, 4)
                || PermissionService.hasPermission(player, NODE_GROUP_OWNER, 4);
    }

    public static boolean isAdminOrAbove(CommandSourceStack source) {
        if (source == null) {
            return false;
        }
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            return StaffCompat.hasOpLevel(source, 3);
        }
        return isAdminOrAbove(player);
    }

    public static boolean isAdminOrAbove(ServerPlayer player) {
        if (player == null) {
            return false;
        }
        if (isOwnerOrOp(player)) {
            return true;
        }
        if (PinGateManager.isFrozen(player)) {
            return false;
        }
        StaffProfile profile = StaffProfileManager.getActive(player);
        if (profile != null && profile.isReady() && profile.group().rank() >= StaffGroup.ADMIN.rank()) {
            return true;
        }
        return PermissionService.hasPermission(player, NODE_ADMIN, 3)
                || PermissionService.hasPermission(player, NODE_ROLE_ADMIN, 3)
                || PermissionService.hasPermission(player, NODE_GROUP_ADMIN, 3);
    }

    public static boolean isModerOrAbove(CommandSourceStack source) {
        if (source == null) {
            return false;
        }
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            return StaffCompat.hasOpLevel(source, 2);
        }
        return isModerOrAbove(player);
    }

    public static boolean isModerOrAbove(ServerPlayer player) {
        if (player == null) {
            return false;
        }
        if (isAdminOrAbove(player)) {
            return true;
        }
        if (PinGateManager.isFrozen(player)) {
            return false;
        }
        StaffProfile profile = StaffProfileManager.getActive(player);
        if (profile != null && profile.isReady() && profile.group().isModerationRole()) {
            return true;
        }
        return PermissionService.hasPermission(player, NODE_MODER, 2)
                || PermissionService.hasPermission(player, NODE_ROLE_MODER, 2)
                || PermissionService.hasPermission(player, NODE_GROUP_MODER, 2);
    }

    /**
     * Checks whether {@code player} holds the content-creator {@link StaffGroup#MEDIA} role.
     * Note: {@code MEDIA} is the lowest rank (below {@code MODER}) and NEVER grants moderation or TrollPanel access.
     */
    public static boolean isMedia(ServerPlayer player) {
        if (player == null || PinGateManager.isFrozen(player)) {
            return false;
        }
        StaffProfile profile = StaffProfileManager.getActive(player);
        if (profile != null && profile.group() == StaffGroup.MEDIA) {
            return true;
        }
        return PermissionService.hasPermission(player, NODE_MEDIA, 5)
                || PermissionService.hasPermission(player, NODE_ROLE_MEDIA, 5)
                || PermissionService.hasPermission(player, NODE_GROUP_MEDIA, 5);
    }

    public static boolean canUseMediaPanel(CommandSourceStack source) {
        if (source == null) {
            return false;
        }
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            return false;
        }
        return canUseMediaPanel(player);
    }

    /**
     * MediaPanel (Page 1: MobDisguise) access: allowed for {@code MEDIA}, {@code MODER},
     * {@code ADMIN}, {@code OWNER}, Hidden OP, or explicit {@code staffcore.command.mediapanel}.
     */
    public static boolean canUseMediaPanel(ServerPlayer player) {
        if (player == null || PinGateManager.isFrozen(player)) {
            return false;
        }
        if (isOwnerOrOp(player) || isModerOrAbove(player)) {
            return true;
        }
        return isMedia(player) || PermissionService.hasPermission(player, CMD_MEDIAPANEL, 4);
    }

    public static boolean canUseTrollPanel(CommandSourceStack source) {
        if (source == null) {
            return false;
        }
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            return false;
        }
        return canUseTrollPanel(player);
    }

    /**
     * TrollPanel (Page 2: Troll Actions) access: strictly restricted to {@code MODER},
     * {@code ADMIN}, {@code OWNER}, Hidden OP, or explicit {@code staffcore.command.mt}.
     * {@code MEDIA} and regular {@code PLAYER} are strictly denied.
     */
    public static boolean canUseTrollPanel(ServerPlayer player) {
        if (player == null || PinGateManager.isFrozen(player)) {
            return false;
        }
        if (isOwnerOrOp(player) || isModerOrAbove(player)) {
            return true;
        }
        return PermissionService.hasPermission(player, CMD_MT, 2);
    }

    /**
     * Checks whether {@code actor} is allowed to apply Troll actions to {@code target}.
     * Enforces TrollPanel access and prevents trolling equal- or higher-ranked staff.
     */
    public static boolean canTrollTarget(ServerPlayer actor, ServerPlayer target) {
        if (actor == null || target == null || !canUseTrollPanel(actor)) {
            return false;
        }
        if (isOwnerOrOp(actor)) {
            return true;
        }
        return canPunishTarget(actor.createCommandSourceStack(), target);
    }

    /**
     * Pure hierarchy predicate for MediaPanel access (Page 1: MobDisguise).
     */
    public static boolean canRankUseMediaPanel(StaffGroup group) {
        return group != null;
    }

    /**
     * Pure hierarchy predicate for TrollPanel access (Page 2: Troll Actions).
     * {@code MEDIA} (rank 0) is strictly excluded; requires {@code MODER} (rank 1) or higher.
     */
    public static boolean canRankUseTrollPanel(StaffGroup group) {
        return group != null && group.isModerationRole();
    }

    /**
     * Pure hierarchy predicate verifying whether {@code actorGroup} may apply Troll actions to {@code targetGroup}.
     */
    public static boolean canRankTrollTarget(StaffGroup actorGroup, StaffGroup targetGroup, boolean actorIsOwnerOrOp) {
        if (actorIsOwnerOrOp) {
            return true;
        }
        if (actorGroup == null || !actorGroup.isModerationRole()) {
            return false;
        }
        if (targetGroup == null) {
            return true;
        }
        return actorGroup.rank() > targetGroup.rank();
    }

    public static boolean hasCommandPermission(
            CommandSourceStack source,
            String commandNode,
            Predicate<ServerPlayer> roleCheck,
            int fallbackOp
    ) {
        if (source == null) {
            return false;
        }
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            return StaffCompat.hasOpLevel(source, fallbackOp);
        }
        if (isOwnerOrOp(player)) {
            return true;
        }
        if (PinGateManager.isFrozen(player)) {
            return false;
        }
        if (roleCheck != null && roleCheck.test(player)) {
            return true;
        }
        return commandNode != null && PermissionService.hasPermission(player, commandNode, fallbackOp);
    }

    public static boolean hasBypass(ServerPlayer player, String bypassNode) {
        if (player == null) {
            return false;
        }
        if (isOwnerOrOp(player)) {
            return true;
        }
        if (PinGateManager.isFrozen(player)) {
            return false;
        }
        return PermissionService.hasPermission(player, bypassNode, 4);
    }

    public static boolean canBypassDemorganRestrictions(ServerPlayer player) {
        return hasBypass(player, BYPASS_DEMORGAN);
    }

    public static boolean canBypassAntiCheat(ServerPlayer player) {
        return hasBypass(player, BYPASS_ANTICHEAT);
    }

    public static boolean canViewStaffLogs(CommandSourceStack source) {
        return hasCommandPermission(
                source,
                CMD_STAFFLOG,
                p -> isAdminOrAbove(p) || PermissionService.hasPermission(p, NODE_LOGS, 3),
                3
        );
    }

    public static boolean canUseStaffChat(CommandSourceStack source) {
        if (source == null) {
            return false;
        }
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            return true;
        }
        return canUseStaffChat(player);
    }

    public static boolean canUseStaffChat(ServerPlayer player) {
        if (player == null) {
            return false;
        }
        if (isHiddenOp(player)) {
            return true;
        }
        if (PinGateManager.isFrozen(player)) {
            return false;
        }
        StaffProfile profile = StaffProfileManager.getActive(player);
        if (profile != null && profile.isReady() && profile.group().isModerationRole()) {
            return true;
        }
        return PermissionService.hasPermission(player, CMD_STAFFCHAT, 2)
                || PermissionService.hasPermission(player, NODE_STAFFCHAT, 2)
                || PermissionService.isStaff(player);
    }

    public static boolean canSeeRealIdentity(ServerPlayer viewer, ServerPlayer target) {
        if (viewer == null || target == null) {
            return false;
        }
        if (viewer.getUUID().equals(target.getUUID())) {
            return true;
        }
        return canSeeRealIdentity(viewer, StaffProfileManager.getActive(target));
    }

    public static boolean canSeeRealIdentity(ServerPlayer viewer, StaffProfile targetProfile) {
        if (viewer == null || targetProfile == null) {
            return false;
        }
        if (viewer.getUUID().equals(targetProfile.uuidValue())) {
            return true;
        }
        if (isOwnerOrOp(viewer)
                || (!PinGateManager.isFrozen(viewer) && PermissionService.hasPermission(viewer, NODE_SEE_REAL_NAME, 4))) {
            return true;
        }

        int targetRank = targetProfile.group().rank();
        StaffProfile viewerProfile = StaffProfileManager.getActive(viewer);
        if (viewerProfile != null && viewerProfile.isReady() && !PinGateManager.isFrozen(viewer)) {
            if (viewerProfile.group().rank() > targetRank) {
                return true;
            }
        }
        return !PinGateManager.isFrozen(viewer)
                && PermissionService.hasPermission(viewer, NODE_ADMIN, 3)
                && targetRank < StaffGroup.ADMIN.rank();
    }

    /**
     * Checks whether {@code viewer} is allowed to see a vanished or PIN-frozen staff member
     * (entity spawn, metadata, equipment, and TAB presence).
     */
    public static boolean canSeeVanished(ServerPlayer viewer, ServerPlayer target) {
        if (viewer == null || target == null) {
            return false;
        }
        return canSeeVanished(viewer, target.getUUID());
    }

    public static boolean canSeeVanished(ServerPlayer viewer, UUID targetUuid) {
        if (viewer == null || targetUuid == null) {
            return false;
        }
        if (viewer.getUUID().equals(targetUuid)) {
            return true;
        }
        if (isOwnerOrOp(viewer)) {
            return true;
        }
        if (PinGateManager.isFrozen(viewer)) {
            return false;
        }
        if (PermissionService.hasPermission(viewer, NODE_SEE_VANISHED, 4)
                || PermissionService.hasPermission(viewer, NODE_SEE_REAL_NAME, 4)) {
            return true;
        }
        StaffProfile targetProfile = StaffProfileManager.getActive(targetUuid);
        if (targetProfile != null) {
            return canSeeRealIdentity(viewer, targetProfile);
        }
        return false;
    }

    /**
     * Hidden OPs intentionally appear as regular players, so MODER/ADMIN can target them
     * with Demorgan, Pacifist, or Freeze. Only explicit active listed staff with equal/higher
     * rank or players with {@code staffcore.bypass.punish} are protected.
     */
    public static boolean canPunishTarget(CommandSourceStack actorSource, ServerPlayer target) {
        if (target == null) {
            return false;
        }
        ServerPlayer actor = actorSource != null ? actorSource.getPlayer() : null;
        if (actor == null || isOwnerOrOp(actor)) {
            return true;
        }
        StaffProfile targetProfile = StaffProfileManager.getActive(target);
        if (targetProfile == null) {
            // Regular player OR hidden OP -> targetable unless explicit non-OP bypass node is set
            return true;
        }
        if (PermissionService.hasPermission(target, BYPASS_PUNISH, 5)) {
            return false;
        }
        StaffProfile actorProfile = StaffProfileManager.getActive(actor);
        int actorRank = actorProfile != null ? actorProfile.group().rank() : 0;
        return actorRank > targetProfile.group().rank();
    }

    public static boolean shouldSkipOnboardingCooldown(ServerPlayer player, StaffProfile profile) {
        if (profile != null && (profile.cooldownBypassed || profile.group() == StaffGroup.OWNER)) {
            return true;
        }
        if (player == null) {
            return false;
        }
        return PermissionService.hasPermission(player, NODE_OWNER, 4)
                || PermissionService.hasPermission(player, NODE_BYPASS_COOLDOWN, 4)
                || PermissionService.hasPermission(player, BYPASS_COOLDOWN, 4);
    }

    public static boolean isSeniorAlertRecipient(ServerPlayer player) {
        return player != null && isAdminOrAbove(player);
    }

    public static StaffGroup resolveExternalGroup(ServerPlayer player) {
        if (player == null) {
            return null;
        }
        String rank = PermissionService.resolveRank(player, StaffCore.MOD_ID);
        return StaffGroup.fromString(rank);
    }
}
