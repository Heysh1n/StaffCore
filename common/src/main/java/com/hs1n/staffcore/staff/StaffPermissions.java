package com.hs1n.staffcore.staff;

import com.hs1n.heynightlib.permission.PermissionService;
import com.hs1n.staffcore.auth.PinGateManager;
import com.hs1n.staffcore.compat.StaffCompat;
import com.hs1n.staffcore.config.StaffGroup;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

public final class StaffPermissions {
    public static final String NODE_OWNER = "staffcore.owner";
    public static final String NODE_ADMIN = "staffcore.admin";
    public static final String NODE_MODER = "staffcore.moder";
    public static final String NODE_LOGS = "staffcore.logs";
    public static final String NODE_STAFFCHAT = "staffcore.staffchat";
    public static final String NODE_SEE_REAL_NAME = "staffcore.see_real_name";
    public static final String NODE_BYPASS_COOLDOWN = "staffcore.bypass_cooldown";

    private StaffPermissions() {
    }

    /**
     * Hidden OP: a player with vanilla OP level 4 (or staffcore.owner node) who is NOT
     * explicitly listed in staff_profiles.json. Has full '*' access to all commands & panels,
     * never appears in staff rosters, and looks like a regular player.
     */
    public static boolean isHiddenOp(ServerPlayer player) {
        if (player == null) {
            return false;
        }
        return StaffProfileManager.get(player) == null
                && PermissionService.hasPermission(player, NODE_OWNER, 4);
    }

    public static boolean isListedStaff(UUID uuid) {
        return StaffProfileManager.get(uuid) != null;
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
        StaffProfile profile = StaffProfileManager.get(player);
        if (profile != null && profile.group() == StaffGroup.OWNER && !PinGateManager.isFrozen(player)) {
            return true;
        }
        return !PinGateManager.isFrozen(player) && PermissionService.hasPermission(player, NODE_OWNER, 4);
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
        StaffProfile profile = StaffProfileManager.get(player);
        if (profile != null && profile.isReady() && profile.group().rank() >= StaffGroup.ADMIN.rank()) {
            return true;
        }
        return PermissionService.hasPermission(player, NODE_ADMIN, 3);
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
        StaffProfile profile = StaffProfileManager.get(player);
        if (profile != null && profile.isReady()) {
            return true;
        }
        return PermissionService.hasPermission(player, NODE_MODER, 2);
    }

    public static boolean canViewStaffLogs(CommandSourceStack source) {
        if (source == null) {
            return false;
        }
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            return StaffCompat.hasOpLevel(source, 3);
        }
        return isAdminOrAbove(player)
                || (!PinGateManager.isFrozen(player) && PermissionService.hasPermission(player, NODE_LOGS, 3));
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
        StaffProfile profile = StaffProfileManager.get(player);
        if (profile != null && profile.isReady()) {
            return true;
        }
        return PermissionService.hasPermission(player, NODE_STAFFCHAT, 2) || PermissionService.isStaff(player);
    }

    public static boolean canSeeRealIdentity(ServerPlayer viewer, ServerPlayer target) {
        if (viewer == null || target == null) {
            return false;
        }
        if (viewer.getUUID().equals(target.getUUID())) {
            return true;
        }
        return canSeeRealIdentity(viewer, StaffProfileManager.get(target));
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
        StaffProfile viewerProfile = StaffProfileManager.get(viewer);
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
     * Hidden OPs intentionally appear as regular players, so MODER/ADMIN can target them
     * with Demorgan, Pacifist, or Freeze. Only explicit listed staff with equal/higher rank are protected.
     */
    public static boolean canPunishTarget(CommandSourceStack actorSource, ServerPlayer target) {
        if (target == null) {
            return false;
        }
        ServerPlayer actor = actorSource != null ? actorSource.getPlayer() : null;
        if (actor == null || isOwnerOrOp(actor)) {
            return true;
        }
        StaffProfile targetProfile = StaffProfileManager.get(target);
        if (targetProfile == null) {
            // Regular player OR hidden OP -> targetable!
            return true;
        }
        StaffProfile actorProfile = StaffProfileManager.get(actor);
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
                || PermissionService.hasPermission(player, NODE_BYPASS_COOLDOWN, 4);
    }

    public static boolean isSeniorAlertRecipient(ServerPlayer player) {
        return player != null && isAdminOrAbove(player);
    }
}
