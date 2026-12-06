package com.hs1n.staffcore.duty;

import com.hs1n.staffcore.audit.AuditCategory;
import com.hs1n.staffcore.audit.StaffAuditManager;
import com.hs1n.staffcore.auth.PinGateManager;
import com.hs1n.staffcore.compat.StaffCompat;
import com.hs1n.staffcore.config.StaffGroup;
import com.hs1n.staffcore.config.StaffStyle;
import com.hs1n.staffcore.disguise.DisguiseManager;
import com.hs1n.staffcore.staff.StaffPermissions;
import com.hs1n.staffcore.staff.StaffProfile;
import com.hs1n.staffcore.staff.StaffProfileManager;
import net.minecraft.network.protocol.game.ClientboundSetExperiencePacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class DutyManager {
    private static final double TELEPORT_DETECT_DISTANCE_SQR = 32.0 * 32.0;

    private static final Map<UUID, DutyState> ON_DUTY = new ConcurrentHashMap<>();
    private static final Set<UUID> VANISHED = ConcurrentHashMap.newKeySet();
    private static final Set<UUID> AUTHENTICATED_NO_ADMIN = ConcurrentHashMap.newKeySet();

    public enum AdminStatus {
        ON_DUTY,
        NO_ADMIN,
        OFFLINE
    }

    public static final class DutyState {
        public final UUID uuid;
        public boolean vanished;
        public Vec3 lastAuditPos;
        public ResourceKey<Level> lastAuditDim;
        public long lastCommandTeleportMs;
        public int tickCounter;

        public DutyState(UUID uuid, Vec3 pos, ResourceKey<Level> dim) {
            this.uuid = uuid;
            this.vanished = true;
            this.lastAuditPos = pos;
            this.lastAuditDim = dim;
            this.lastCommandTeleportMs = 0L;
            this.tickCounter = 0;
        }
    }

    private DutyManager() {
    }

    public static boolean isOnDuty(ServerPlayer player) {
        return player != null && ON_DUTY.containsKey(player.getUUID());
    }

    public static boolean isOnDuty(UUID uuid) {
        return uuid != null && ON_DUTY.containsKey(uuid);
    }

    public static boolean isVanished(UUID uuid) {
        return uuid != null && VANISHED.contains(uuid);
    }

    public static boolean hasAnyVanished() {
        return !VANISHED.isEmpty();
    }

    public static boolean isInNoAdminMode(UUID uuid) {
        return uuid != null && AUTHENTICATED_NO_ADMIN.contains(uuid);
    }

    public static AdminStatus getAdminStatus(MinecraftServer server, UUID uuid) {
        if (server == null || uuid == null) {
            return AdminStatus.OFFLINE;
        }
        ServerPlayer online = server.getPlayerList().getPlayer(uuid);
        if (online == null) {
            return AdminStatus.OFFLINE;
        }
        return isOnDuty(uuid) ? AdminStatus.ON_DUTY : AdminStatus.NO_ADMIN;
    }

    /**
     * Admin anti-cheat: while ON_DUTY, ADMIN (and MODER) cannot drop items, stash items
     * in chests/frames/hoppers, or transfer items to players. Allowed only for OWNER / Hidden OP.
     */
    public static boolean isAdminAntiCheatRestricted(ServerPlayer player) {
        if (player == null || !isOnDuty(player)) {
            return false;
        }
        return !StaffPermissions.canBypassAntiCheat(player);
    }

    public static void onAdminEnterNoAdminMode(ServerPlayer player) {
        if (player == null) {
            return;
        }
        AUTHENTICATED_NO_ADMIN.add(player.getUUID());
        DisguiseManager.onEnterNoAdminMode(player);
    }

    public static boolean enterDuty(ServerPlayer player) {
        if (player == null) {
            return false;
        }
        UUID uuid = player.getUUID();
        StaffProfile profile = StaffProfileManager.getActive(uuid);
        if (profile == null || !profile.isReady() || !profile.group().isModerationRole() || PinGateManager.isFrozen(player)) {
            player.sendSystemMessage(StaffStyle.errorKey(player, "staffcore.duty.not_ready"));
            return false;
        }
        if (ON_DUTY.containsKey(uuid)) {
            return false;
        }

        MinecraftServer server = StaffCompat.getServer(player);
        player.closeContainer();

        // Save survival inventory, armor, XP, and ender chest (preserve existing snapshot after crash).
        if (!ProfileSnapshot.hasSurvivalSnapshot(server, uuid)) {
            if (!ProfileSnapshot.saveSurvival(player)) {
                player.sendSystemMessage(StaffStyle.errorKey(player, "staffcore.duty.save_failed"));
                return false;
            }
        }

        if (profile.group() == StaffGroup.MODER) {
            // MODER gets a clean staff inventory & empty ender chest during shift.
            player.getInventory().clearContent();
            player.getInventory().setChanged();
            player.getEnderChestInventory().clearContent();
            player.getEnderChestInventory().setChanged();
            player.inventoryMenu.broadcastChanges();

            player.experienceLevel = 0;
            player.experienceProgress = 0.0f;
            player.totalExperience = 0;
            if (player.connection != null) {
                player.connection.send(new ClientboundSetExperiencePacket(0.0f, 0, 0));
            }
        } else {
            // ADMIN / OWNER: load isolated admin inventory + isolated admin ender chest.
            ProfileSnapshot.loadAdminOrEmpty(player);
        }

        PinGateManager.applySilentInvisibility(player);
        player.getAbilities().mayfly = true;
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        player.resetFallDistance();

        AUTHENTICATED_NO_ADMIN.remove(uuid);
        VANISHED.add(uuid);
        ON_DUTY.put(uuid, new DutyState(uuid, player.position(), StaffCompat.getServerLevel(player).dimension()));

        DisguiseManager.onEnterDuty(player);
        DisguiseManager.syncVanishVisibilityForAll(server, player);
        DisguiseManager.refreshAllTabsForViewer(server, player);

        StaffAuditManager.record(
                player,
                AuditCategory.DUTY_ENTER,
                "Entered ON_DUTY (" + profile.group().name() + ", vanished=true, fly=true)"
        );

        if (profile.group() == StaffGroup.MODER) {
            player.sendSystemMessage(StaffStyle.successKey(
                    player,
                    "staffcore.duty.enter_moder",
                    StaffStyle.roleDisguiseText(profile.group())
            ));
        } else {
            player.sendSystemMessage(StaffStyle.successKey(player, "staffcore.duty.enter_admin"));
        }
        return true;
    }

    public static boolean exitDuty(ServerPlayer player, boolean disconnecting, boolean forcedByOwner) {
        if (player == null) {
            return false;
        }
        UUID uuid = player.getUUID();
        StaffProfile profile = StaffProfileManager.getActive(uuid);

        // MODER cannot manually exit duty into player mode.
        if (profile != null && profile.group() == StaffGroup.MODER && !disconnecting && !forcedByOwner) {
            player.sendSystemMessage(StaffStyle.errorKey(player, "staffcore.duty.moder_locked"));
            return false;
        }

        DutyState removed = ON_DUTY.remove(uuid);
        if (removed == null) {
            return false;
        }
        VANISHED.remove(uuid);

        boolean isAdminProfile = profile != null && profile.group().rank() >= StaffGroup.ADMIN.rank();
        player.closeContainer();
        player.removeEffect(MobEffects.INVISIBILITY);
        if (!disconnecting) {
            DisguiseManager.syncVanishVisibilityForAll(StaffCompat.getServer(player), player);
        }

        // Save isolated admin inventory + ender chest before switching back to survival.
        if (isAdminProfile) {
            ProfileSnapshot.saveAdmin(player);
        }

        // For ADMIN exiting duty to NO_ADMIN, teleport to player's respawn point / world spawn.
        boolean teleportToRespawn = isAdminProfile && !disconnecting;
        boolean restored = ProfileSnapshot.restoreSurvival(player, teleportToRespawn, disconnecting);
        if (!restored) {
            player.getAbilities().mayfly = player.gameMode.getGameModeForPlayer().isCreative();
            player.getAbilities().flying = false;
            if (!disconnecting) {
                player.onUpdateAbilities();
            }
        }

        if (!disconnecting && profile != null && profile.group() == StaffGroup.ADMIN) {
            AUTHENTICATED_NO_ADMIN.add(uuid);
            DisguiseManager.onExitDutyToNoAdmin(player);
            player.sendSystemMessage(StaffStyle.infoKey(player, "staffcore.duty.exit_admin"));
            String alias = DisguiseManager.getOutsideDutyAlias(uuid);
            if (alias != null) {
                player.sendSystemMessage(StaffStyle.infoKey(player, "staffcore.duty.admin_alias_active", alias));
            }
        } else {
            DisguiseManager.onExitDutyComplete(player);
            if (!disconnecting) {
                player.sendSystemMessage(StaffStyle.infoKey(player, "staffcore.duty.exit_admin"));
            }
        }

        StaffAuditManager.record(
                player,
                AuditCategory.DUTY_EXIT,
                "Exited ON_DUTY (" + (profile != null ? profile.group().name() : "UNKNOWN")
                        + ", reason=" + (disconnecting ? "DISCONNECT" : (forcedByOwner ? "FORCED" : "COMMAND"))
                        + ", restored=" + restored + ")"
        );
        return true;
    }

    public static boolean toggleDutyCommand(ServerPlayer player) {
        if (player == null) {
            return false;
        }
        if (PinGateManager.isFrozen(player)) {
            PinGateManager.remindFrozen(player);
            return false;
        }
        StaffProfile profile = StaffProfileManager.getActive(player);
        if (profile == null || !profile.isReady() || !profile.group().isModerationRole()) {
            player.sendSystemMessage(StaffStyle.errorKey(player, "staffcore.duty.not_ready"));
            return false;
        }
        if (isOnDuty(player)) {
            return exitDuty(player, false, false);
        }
        return enterDuty(player);
    }

    public static boolean toggleVanish(ServerPlayer player) {
        if (player == null) {
            return false;
        }
        return setVanished(player, !isVanished(player.getUUID()), true);
    }

    public static boolean setVanished(ServerPlayer player, boolean vanish, boolean notify) {
        if (player == null) {
            return false;
        }
        if (PinGateManager.isFrozen(player)) {
            PinGateManager.remindFrozen(player);
            return false;
        }
        if (!StaffPermissions.isModerOrAbove(player)) {
            if (notify) {
                player.sendSystemMessage(StaffStyle.errorKey(player, "staffcore.common.no_permission"));
            }
            return false;
        }

        UUID uuid = player.getUUID();
        DutyState state = ON_DUTY.get(uuid);
        if (state != null) {
            state.vanished = vanish;
        }

        MinecraftServer server = StaffCompat.getServer(player);
        if (vanish) {
            VANISHED.add(uuid);
            PinGateManager.applySilentInvisibility(player);
            DisguiseManager.syncVanishVisibilityForAll(server, player);
            if (notify) {
                player.sendSystemMessage(StaffStyle.successKey(player, "staffcore.duty.vanish_on"));
            }
        } else {
            VANISHED.remove(uuid);
            player.removeEffect(MobEffects.INVISIBILITY);
            DisguiseManager.syncVanishVisibilityForAll(server, player);
            DisguiseManager.refreshTabForAll(server, player);
            if (notify) {
                player.sendSystemMessage(StaffStyle.infoKey(player, "staffcore.duty.vanish_off"));
            }
        }
        return vanish;
    }

    public static void markCommandTeleport(UUID uuid) {
        DutyState state = ON_DUTY.get(uuid);
        if (state != null) {
            state.lastCommandTeleportMs = System.currentTimeMillis();
        }
    }

    public static void onPlayerPreDisconnect(ServerPlayer player) {
        if (player != null && isOnDuty(player)) {
            exitDuty(player, true, false);
        }
    }

    public static void onPlayerQuit(ServerPlayer player) {
        if (player == null) {
            return;
        }
        if (isOnDuty(player)) {
            exitDuty(player, true, false);
        } else if (VANISHED.remove(player.getUUID())) {
            player.removeEffect(MobEffects.INVISIBILITY);
        }
        AUTHENTICATED_NO_ADMIN.remove(player.getUUID());
    }

    public static void restoreOrphanedSnapshotIfPresent(ServerPlayer player) {
        if (player == null) {
            return;
        }
        MinecraftServer server = StaffCompat.getServer(player);
        if (ProfileSnapshot.hasSurvivalSnapshot(server, player.getUUID())) {
            if (ProfileSnapshot.restoreSurvival(player, false, false)) {
                player.sendSystemMessage(StaffStyle.infoKey(player, "staffcore.duty.orphan_restored"));
            }
        }
    }

    public static void onServerStopping(MinecraftServer server) {
        if (server == null) {
            return;
        }
        for (UUID uuid : new ArrayList<>(ON_DUTY.keySet())) {
            ServerPlayer player = server.getPlayerList().getPlayer(uuid);
            if (player != null) {
                exitDuty(player, true, false);
            } else {
                ON_DUTY.remove(uuid);
            }
        }
        for (UUID uuid : new ArrayList<>(VANISHED)) {
            ServerPlayer player = server.getPlayerList().getPlayer(uuid);
            if (player != null) {
                player.removeEffect(MobEffects.INVISIBILITY);
            }
        }
        ON_DUTY.clear();
        VANISHED.clear();
        AUTHENTICATED_NO_ADMIN.clear();
    }

    public static void tickServer(MinecraftServer server) {
        if (!VANISHED.isEmpty()) {
            for (UUID uuid : new ArrayList<>(VANISHED)) {
                ServerPlayer player = server.getPlayerList().getPlayer(uuid);
                if (player == null) {
                    VANISHED.remove(uuid);
                    continue;
                }
                if (!player.hasEffect(MobEffects.INVISIBILITY)) {
                    PinGateManager.applySilentInvisibility(player);
                }
            }
        }
        if (ON_DUTY.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        for (DutyState state : ON_DUTY.values()) {
            ServerPlayer player = server.getPlayerList().getPlayer(state.uuid);
            if (player == null) {
                ON_DUTY.remove(state.uuid);
                continue;
            }
            if (state.vanished && !player.hasEffect(MobEffects.INVISIBILITY)) {
                PinGateManager.applySilentInvisibility(player);
            }
            if (!player.getAbilities().mayfly) {
                player.getAbilities().mayfly = true;
                player.onUpdateAbilities();
            }

            state.tickCounter++;
            if (state.tickCounter >= 20) {
                state.tickCounter = 0;
                ResourceKey<Level> currentDim = StaffCompat.getServerLevel(player).dimension();
                Vec3 currentPos = player.position();
                if (state.lastAuditDim != null && currentDim.equals(state.lastAuditDim) && state.lastAuditPos != null) {
                    double distSqr = currentPos.distanceToSqr(state.lastAuditPos);
                    if (distSqr > TELEPORT_DETECT_DISTANCE_SQR && (now - state.lastCommandTeleportMs) > 2_000L) {
                        StaffAuditManager.record(
                                player,
                                AuditCategory.TELEPORT,
                                String.format(
                                        "Rapid movement/teleport from (%.1f, %.1f, %.1f) to (%.1f, %.1f, %.1f) [dist=%.1f]",
                                        state.lastAuditPos.x, state.lastAuditPos.y, state.lastAuditPos.z,
                                        currentPos.x, currentPos.y, currentPos.z,
                                        Math.sqrt(distSqr)
                                )
                        );
                    }
                }
                state.lastAuditPos = currentPos;
                state.lastAuditDim = currentDim;
            }
        }
    }
}
