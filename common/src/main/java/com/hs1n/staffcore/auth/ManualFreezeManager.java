package com.hs1n.staffcore.auth;

import com.hs1n.staffcore.audit.AuditCategory;
import com.hs1n.staffcore.audit.StaffAuditManager;
import com.hs1n.staffcore.compat.StaffCompat;
import com.hs1n.staffcore.config.StaffStyle;
import com.hs1n.staffcore.mixin.ArmorStandInvoker;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class ManualFreezeManager {
    public static final String FREEZE_ANCHOR_TAG = "staffcore_freeze_anchor";

    private static final long REMINDER_INTERVAL_MS = 3_000L;
    private static final double AGGRO_CLEAR_RADIUS = 32.0;
    private static final int FREEZE_SLOWNESS_AMPLIFIER = 255;
    private static final int UNFREEZE_SLOW_FALLING_TICKS = 80; // 4 seconds
    private static final double POS_EPSILON_SQR = 1.0e-4;
    private static final float ROT_EPSILON_DEG = 0.5f;

    private static final Map<UUID, FrozenAnchor> FROZEN = new ConcurrentHashMap<>();
    private static final Set<UUID> ALLOW_DISMOUNT = ConcurrentHashMap.newKeySet();

    private static final class FrozenAnchor {
        final UUID uuid;
        final ResourceKey<Level> dimension;
        final double x;
        final double y;
        final double z;
        final float yRot;
        final float xRot;
        ArmorStand anchorEntity;
        long lastReminderMs;
        int aggroTickCounter;

        FrozenAnchor(UUID uuid, ResourceKey<Level> dimension, double x, double y, double z, float yRot, float xRot) {
            this.uuid = uuid;
            this.dimension = dimension;
            this.x = x;
            this.y = y;
            this.z = z;
            this.yRot = yRot;
            this.xRot = xRot;
            this.lastReminderMs = 0L;
            this.aggroTickCounter = 0;
        }
    }

    private ManualFreezeManager() {
    }

    public static boolean isFrozen(Player player) {
        return player != null && FROZEN.containsKey(player.getUUID());
    }

    public static boolean isFrozen(UUID uuid) {
        return uuid != null && FROZEN.containsKey(uuid);
    }

    public static boolean isFreezeAnchor(Entity entity) {
        return entity instanceof ArmorStand stand && StaffCompat.hasEntityTag(stand, FREEZE_ANCHOR_TAG);
    }

    public static boolean shouldBlockDismount(ServerPlayer player) {
        if (player == null) {
            return false;
        }
        UUID uuid = player.getUUID();
        if (ALLOW_DISMOUNT.contains(uuid)) {
            return false;
        }
        FrozenAnchor anchor = FROZEN.get(uuid);
        if (anchor == null) {
            return false;
        }
        Entity vehicle = player.getVehicle();
        return vehicle != null && (vehicle == anchor.anchorEntity || isFreezeAnchor(vehicle));
    }

    public static boolean freeze(CommandSourceStack actor, ServerPlayer target) {
        if (target == null) {
            return false;
        }
        UUID targetId = target.getUUID();
        FrozenAnchor previous = FROZEN.remove(targetId);
        if (previous != null) {
            dismountAndDiscardAnchor(target, previous);
        } else if (target.isPassenger()) {
            target.stopRiding();
        }

        target.closeContainer();
        ServerLevel level = StaffCompat.getServerLevel(target);
        FrozenAnchor anchor = new FrozenAnchor(
                targetId,
                level.dimension(),
                target.getX(),
                target.getY(),
                target.getZ(),
                target.getYRot(),
                target.getXRot()
        );
        FROZEN.put(targetId, anchor);

        StaffCompat.setEntityInvulnerable(target, true);
        target.setDeltaMovement(Vec3.ZERO);
        target.resetFallDistance();
        applyFreezeEffects(target);
        clearMobAggro(target);

        ensureAnchorMounted(target, anchor, level);
        target.sendSystemMessage(StaffStyle.errorKey(target, "staffcore.freeze.frozen_target"));

        ServerPlayer actorPlayer = actor != null ? actor.getPlayer() : null;
        if (actorPlayer != null) {
            StaffAuditManager.record(actorPlayer, AuditCategory.PUNISHMENT, "Frozen player " + StaffCompat.getPlayerName(target));
        }
        if (actor != null) {
            actor.sendSuccess(() -> StaffStyle.successKey(actor, "staffcore.freeze.frozen_staff", StaffCompat.getPlayerName(target)), true);
        }
        return true;
    }

    public static boolean unfreeze(CommandSourceStack actor, ServerPlayer target) {
        if (target == null) {
            return false;
        }
        FrozenAnchor removed = FROZEN.remove(target.getUUID());
        if (removed == null) {
            return false;
        }
        dismountAndDiscardAnchor(target, removed);
        clearFreezeState(target);
        target.resetFallDistance();
        target.setDeltaMovement(Vec3.ZERO);
        if (target.connection != null) {
            target.connection.teleport(removed.x, removed.y, removed.z, removed.yRot, removed.xRot);
        }
        target.resetFallDistance();
        target.setDeltaMovement(Vec3.ZERO);
        target.addEffect(new MobEffectInstance(
                MobEffects.SLOW_FALLING,
                UNFREEZE_SLOW_FALLING_TICKS,
                0,
                false,
                false,
                true
        ));
        target.sendSystemMessage(StaffStyle.successKey(target, "staffcore.freeze.unfrozen_target"));

        ServerPlayer actorPlayer = actor != null ? actor.getPlayer() : null;
        if (actorPlayer != null) {
            StaffAuditManager.record(actorPlayer, AuditCategory.PUNISHMENT, "Unfrozen player " + StaffCompat.getPlayerName(target));
        }
        if (actor != null) {
            actor.sendSuccess(() -> StaffStyle.successKey(actor, "staffcore.freeze.unfrozen_staff", StaffCompat.getPlayerName(target)), true);
        }
        return true;
    }

    public static boolean toggle(CommandSourceStack actor, ServerPlayer target) {
        if (isFrozen(target)) {
            return unfreeze(actor, target);
        }
        return freeze(actor, target);
    }

    public static void handlePlayerInput(ServerPlayer player, boolean dismountRequested) {
        if (player == null) {
            return;
        }
        FrozenAnchor anchor = FROZEN.get(player.getUUID());
        if (anchor == null) {
            return;
        }
        if (dismountRequested) {
            remindFrozen(player);
        }
        enforceAnchor(player, false);
    }

    public static void handleMoveAttempt(ServerPlayer player, ServerboundMovePlayerPacket packet) {
        FrozenAnchor anchor = FROZEN.get(player.getUUID());
        if (anchor == null) {
            return;
        }
        boolean moved = false;
        if (packet.hasPosition()) {
            double dx = packet.getX(anchor.x) - anchor.x;
            double dy = packet.getY(anchor.y) - anchor.y;
            double dz = packet.getZ(anchor.z) - anchor.z;
            if ((dx * dx + dy * dy + dz * dz) > POS_EPSILON_SQR) {
                moved = true;
            }
        }
        boolean rotated = false;
        if (packet.hasRotation()) {
            float dYaw = Math.abs(Mth.wrapDegrees(packet.getYRot(anchor.yRot) - anchor.yRot));
            float dPitch = Math.abs(packet.getXRot(anchor.xRot) - anchor.xRot);
            if (dYaw > ROT_EPSILON_DEG || dPitch > ROT_EPSILON_DEG) {
                rotated = true;
            }
        }
        if (moved || rotated) {
            enforceAnchor(player, rotated);
            remindFrozen(player);
        } else {
            ensureAnchorMounted(player, anchor, StaffCompat.getServerLevel(player));
        }
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
    }

    public static void enforceAnchor(ServerPlayer player, boolean forceTeleport) {
        FrozenAnchor anchor = FROZEN.get(player.getUUID());
        if (anchor == null) {
            return;
        }
        ServerLevel currentLevel = StaffCompat.getServerLevel(player);
        if (!currentLevel.dimension().equals(anchor.dimension)) {
            MinecraftServer server = StaffCompat.getServer(player);
            ServerLevel targetLevel = server != null ? server.getLevel(anchor.dimension) : null;
            if (targetLevel != null) {
                dismountAndDiscardAnchor(player, anchor);
                StaffCompat.teleportPlayer(player, targetLevel, anchor.x, anchor.y, anchor.z, anchor.yRot, anchor.xRot);
                ensureAnchorMounted(player, anchor, targetLevel);
                player.setDeltaMovement(Vec3.ZERO);
                player.resetFallDistance();
                return;
            }
        }

        ensureAnchorMounted(player, anchor, currentLevel);

        double pdx = player.getX() - anchor.x;
        double pdy = player.getY() - anchor.y;
        double pdz = player.getZ() - anchor.z;
        boolean displaced = (pdx * pdx + pdy * pdy + pdz * pdz) > POS_EPSILON_SQR;
        float dYaw = Math.abs(Mth.wrapDegrees(player.getYRot() - anchor.yRot));
        float dPitch = Math.abs(player.getXRot() - anchor.xRot);
        if (forceTeleport || displaced || dYaw > ROT_EPSILON_DEG || dPitch > ROT_EPSILON_DEG) {
            if (player.connection != null) {
                player.connection.teleport(anchor.x, anchor.y, anchor.z, anchor.yRot, anchor.xRot);
            }
            if (anchor.anchorEntity != null && !anchor.anchorEntity.isRemoved() && player.getVehicle() != anchor.anchorEntity) {
                StaffCompat.startRidingForced(player, anchor.anchorEntity);
            }
        }
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
    }

    public static void remindFrozen(ServerPlayer player) {
        if (player == null) {
            return;
        }
        FrozenAnchor anchor = FROZEN.get(player.getUUID());
        if (anchor == null) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - anchor.lastReminderMs < REMINDER_INTERVAL_MS) {
            return;
        }
        anchor.lastReminderMs = now;
        player.sendSystemMessage(StaffStyle.errorKey(player, "staffcore.freeze.actionbar"), true);
    }

    public static void onPlayerQuit(ServerPlayer player) {
        if (player == null) {
            return;
        }
        FrozenAnchor removed = FROZEN.remove(player.getUUID());
        if (removed != null) {
            dismountAndDiscardAnchor(player, removed);
            clearFreezeState(player);
        }
    }

    public static void onServerStopping(MinecraftServer server) {
        for (Map.Entry<UUID, FrozenAnchor> entry : new ArrayList<>(FROZEN.entrySet())) {
            UUID uuid = entry.getKey();
            FrozenAnchor anchor = entry.getValue();
            ServerPlayer player = server != null ? server.getPlayerList().getPlayer(uuid) : null;
            if (player != null) {
                dismountAndDiscardAnchor(player, anchor);
                clearFreezeState(player);
            } else {
                discardAnchorOnly(anchor);
            }
        }
        FROZEN.clear();
        ALLOW_DISMOUNT.clear();
    }

    public static void clearAll() {
        for (FrozenAnchor anchor : FROZEN.values()) {
            discardAnchorOnly(anchor);
        }
        FROZEN.clear();
        ALLOW_DISMOUNT.clear();
    }

    public static void tickServer(MinecraftServer server) {
        if (FROZEN.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        for (FrozenAnchor anchor : new ArrayList<>(FROZEN.values())) {
            ServerPlayer player = server.getPlayerList().getPlayer(anchor.uuid);
            if (player == null) {
                FROZEN.remove(anchor.uuid);
                discardAnchorOnly(anchor);
                continue;
            }
            if (!player.isInvulnerable()) {
                StaffCompat.setEntityInvulnerable(player, true);
            }
            if (player.containerMenu != player.inventoryMenu) {
                player.closeContainer();
            }
            ensureFreezeEffects(player);
            enforceAnchor(player, false);

            anchor.aggroTickCounter++;
            if (anchor.aggroTickCounter >= 10) {
                anchor.aggroTickCounter = 0;
                clearMobAggro(player);
            }

            if (now - anchor.lastReminderMs >= REMINDER_INTERVAL_MS) {
                anchor.lastReminderMs = now;
                player.sendSystemMessage(StaffStyle.errorKey(player, "staffcore.freeze.actionbar"), true);
            }
        }
    }

    private static void ensureAnchorMounted(ServerPlayer player, FrozenAnchor anchor, ServerLevel level) {
        ArmorStand stand = anchor.anchorEntity;
        if (stand == null || stand.isRemoved() || stand.level() != level) {
            discardAnchorOnly(anchor);
            stand = spawnFreezeAnchor(level, anchor.x, anchor.y, anchor.z, anchor.yRot, anchor.xRot);
            anchor.anchorEntity = stand;
        } else {
            double dx = stand.getX() - anchor.x;
            double dy = stand.getY() - anchor.y;
            double dz = stand.getZ() - anchor.z;
            boolean drifted = (dx * dx + dy * dy + dz * dz) > POS_EPSILON_SQR;
            // Force-lock anchor coordinates, rotation, and zero velocity every tick against pistons/fluids/hooks
            stand.setNoGravity(true);
            StaffCompat.setEntityInvulnerable(stand, true);
            stand.setPos(anchor.x, anchor.y, anchor.z);
            stand.setYRot(anchor.yRot);
            stand.setXRot(anchor.xRot);
            stand.setDeltaMovement(Vec3.ZERO);
            stand.resetFallDistance();
            if (drifted) {
                var tpPacket = StaffCompat.createTeleportPacket(stand);
                for (ServerPlayer viewer : level.players()) {
                    if (viewer.connection != null && viewer.distanceToSqr(stand) <= 128.0 * 128.0) {
                        viewer.connection.send(tpPacket);
                    }
                }
            }
        }

        if (player.getVehicle() != stand) {
            UUID uuid = player.getUUID();
            if (player.isPassenger()) {
                ALLOW_DISMOUNT.add(uuid);
                try {
                    player.stopRiding();
                } finally {
                    ALLOW_DISMOUNT.remove(uuid);
                }
            }
            if (player.connection != null) {
                player.connection.teleport(anchor.x, anchor.y, anchor.z, anchor.yRot, anchor.xRot);
            }
            StaffCompat.startRidingForced(player, stand);
        }
    }

    private static ArmorStand spawnFreezeAnchor(ServerLevel level, double x, double y, double z, float yRot, float xRot) {
        ArmorStand stand = new ArmorStand(level, x, y, z);
        ((ArmorStandInvoker) stand).staffcore$setMarker(true);
        stand.setNoGravity(true);
        stand.setInvisible(true);
        stand.setSilent(true);
        StaffCompat.setEntityInvulnerable(stand, true);
        stand.setYRot(yRot);
        stand.setXRot(xRot);
        stand.addTag(FREEZE_ANCHOR_TAG);
        level.addFreshEntity(stand);
        return stand;
    }

    private static void dismountAndDiscardAnchor(ServerPlayer player, FrozenAnchor anchor) {
        if (player != null) {
            UUID uuid = player.getUUID();
            ALLOW_DISMOUNT.add(uuid);
            try {
                if (player.isPassenger()) {
                    player.stopRiding();
                }
            } finally {
                ALLOW_DISMOUNT.remove(uuid);
            }
        }
        discardAnchorOnly(anchor);
    }

    private static void discardAnchorOnly(FrozenAnchor anchor) {
        if (anchor == null) {
            return;
        }
        ArmorStand stand = anchor.anchorEntity;
        anchor.anchorEntity = null;
        if (stand != null && !stand.isRemoved()) {
            stand.discard();
        }
    }

    private static void applyFreezeEffects(ServerPlayer player) {
        player.addEffect(new MobEffectInstance(
                MobEffects.BLINDNESS,
                MobEffectInstance.INFINITE_DURATION,
                0,
                false,
                false,
                false
        ));
        player.addEffect(new MobEffectInstance(
                StaffCompat.slownessEffect(),
                MobEffectInstance.INFINITE_DURATION,
                FREEZE_SLOWNESS_AMPLIFIER,
                false,
                false,
                false
        ));
    }

    private static void ensureFreezeEffects(ServerPlayer player) {
        if (!player.hasEffect(MobEffects.BLINDNESS)) {
            player.addEffect(new MobEffectInstance(
                    MobEffects.BLINDNESS,
                    MobEffectInstance.INFINITE_DURATION,
                    0,
                    false,
                    false,
                    false
            ));
        }
        MobEffectInstance slow = player.getEffect(StaffCompat.slownessEffect());
        if (slow == null || slow.getAmplifier() < FREEZE_SLOWNESS_AMPLIFIER) {
            player.addEffect(new MobEffectInstance(
                    StaffCompat.slownessEffect(),
                    MobEffectInstance.INFINITE_DURATION,
                    FREEZE_SLOWNESS_AMPLIFIER,
                    false,
                    false,
                    false
            ));
        }
    }

    private static void clearFreezeState(ServerPlayer player) {
        StaffCompat.setEntityInvulnerable(player, false);
        player.resetFallDistance();
        player.setDeltaMovement(Vec3.ZERO);
        player.removeEffect(MobEffects.BLINDNESS);
        player.removeEffect(StaffCompat.slownessEffect());
    }

    private static void clearMobAggro(ServerPlayer target) {
        ServerLevel level = StaffCompat.getServerLevel(target);
        AABB box = target.getBoundingBox().inflate(AGGRO_CLEAR_RADIUS);
        for (Mob mob : level.getEntitiesOfClass(Mob.class, box)) {
            if (mob.getTarget() == target) {
                mob.setTarget(null);
            }
            if (mob.getLastHurtByMob() == target) {
                mob.setLastHurtByMob(null);
            }
            StaffCompat.clearNeutralAnger(mob, target);
        }
    }
}
