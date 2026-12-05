package com.hs1n.staffcore.auth;

import com.hs1n.staffcore.audit.AuditCategory;
import com.hs1n.staffcore.audit.StaffAuditManager;
import com.hs1n.staffcore.compat.StaffCompat;
import com.hs1n.staffcore.config.StaffStyle;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class ManualFreezeManager {
    private static final long REMINDER_INTERVAL_MS = 3_000L;
    private static final double AGGRO_CLEAR_RADIUS = 32.0;
    private static final int FREEZE_SLOWNESS_AMPLIFIER = 255;
    private static final double POS_EPSILON_SQR = 1.0e-4;
    private static final float ROT_EPSILON_DEG = 0.5f;

    private static final Map<UUID, FrozenAnchor> FROZEN = new ConcurrentHashMap<>();

    private static final class FrozenAnchor {
        final UUID uuid;
        final ResourceKey<Level> dimension;
        final double x;
        final double y;
        final double z;
        final float yRot;
        final float xRot;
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

    public static boolean freeze(CommandSourceStack actor, ServerPlayer target) {
        if (target == null) {
            return false;
        }
        target.stopRiding();
        target.closeContainer();
        FrozenAnchor anchor = new FrozenAnchor(
                target.getUUID(),
                StaffCompat.getServerLevel(target).dimension(),
                target.getX(),
                target.getY(),
                target.getZ(),
                target.getYRot(),
                target.getXRot()
        );
        FROZEN.put(target.getUUID(), anchor);

        target.setInvulnerable(true);
        target.setDeltaMovement(Vec3.ZERO);
        target.resetFallDistance();
        applyFreezeEffects(target);
        clearMobAggro(target);
        if (target.connection != null) {
            target.connection.teleport(anchor.x, anchor.y, anchor.z, anchor.yRot, anchor.xRot);
        }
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
        clearFreezeState(target);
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
            if (player.connection != null) {
                player.connection.teleport(anchor.x, anchor.y, anchor.z, anchor.yRot, anchor.xRot);
            }
            remindFrozen(player);
        }
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
    }

    public static void enforceAnchor(ServerPlayer player, boolean forceTeleport) {
        FrozenAnchor anchor = FROZEN.get(player.getUUID());
        if (anchor == null) {
            return;
        }
        if (player.isPassenger()) {
            player.stopRiding();
        }
        ServerLevel currentLevel = StaffCompat.getServerLevel(player);
        if (!currentLevel.dimension().equals(anchor.dimension)) {
            MinecraftServer server = StaffCompat.getServer(player);
            ServerLevel targetLevel = server != null ? server.getLevel(anchor.dimension) : null;
            if (targetLevel != null) {
                StaffCompat.teleportPlayer(player, targetLevel, anchor.x, anchor.y, anchor.z, anchor.yRot, anchor.xRot);
                player.setDeltaMovement(Vec3.ZERO);
                player.resetFallDistance();
                return;
            }
        }
        double dx = player.getX() - anchor.x;
        double dy = player.getY() - anchor.y;
        double dz = player.getZ() - anchor.z;
        float dYaw = Math.abs(Mth.wrapDegrees(player.getYRot() - anchor.yRot));
        float dPitch = Math.abs(player.getXRot() - anchor.xRot);
        if (forceTeleport
                || (dx * dx + dy * dy + dz * dz) > POS_EPSILON_SQR
                || dYaw > ROT_EPSILON_DEG
                || dPitch > ROT_EPSILON_DEG) {
            if (player.connection != null) {
                player.connection.teleport(anchor.x, anchor.y, anchor.z, anchor.yRot, anchor.xRot);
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
            clearFreezeState(player);
        }
    }

    public static void onServerStopping(MinecraftServer server) {
        if (server != null) {
            for (UUID uuid : new ArrayList<>(FROZEN.keySet())) {
                ServerPlayer player = server.getPlayerList().getPlayer(uuid);
                if (player != null) {
                    clearFreezeState(player);
                }
            }
        }
        FROZEN.clear();
    }

    public static void clearAll() {
        FROZEN.clear();
    }

    public static void tickServer(MinecraftServer server) {
        if (FROZEN.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        for (FrozenAnchor anchor : FROZEN.values()) {
            ServerPlayer player = server.getPlayerList().getPlayer(anchor.uuid);
            if (player == null) {
                FROZEN.remove(anchor.uuid);
                continue;
            }
            if (!player.isInvulnerable()) {
                player.setInvulnerable(true);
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
        player.setInvulnerable(false);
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
