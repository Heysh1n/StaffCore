package com.hs1n.staffcore.troll;

import com.hs1n.staffcore.audit.AuditCategory;
import com.hs1n.staffcore.audit.StaffAuditManager;
import com.hs1n.staffcore.compat.StaffCompat;
import com.hs1n.staffcore.config.StaffStyle;
import com.hs1n.staffcore.disguise.DisguiseManager;
import com.hs1n.staffcore.i18n.StaffLang;
import com.hs1n.staffcore.staff.StaffPermissions;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.Fireworks;
import net.minecraft.world.phys.Vec3;

import java.util.Iterator;
import java.util.List;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;

public final class MediaTrollManager {
    private static final Queue<GhostItemTask> GHOST_ITEMS = new ConcurrentLinkedQueue<>();
    private static final Queue<FakeExplosionTask> FAKE_EXPLOSIONS = new ConcurrentLinkedQueue<>();

    public enum TrollAction {
        FAKE_CREEPER("staffcore.troll.fake_creeper"),
        LAUNCH("staffcore.troll.launch"),
        GHOST_DIAMOND("staffcore.troll.ghost_diamond"),
        SPIN_180("staffcore.troll.spin_180"),
        SCREAMER("staffcore.troll.screamer"),
        FIREWORKS("staffcore.troll.fireworks"),
        LEVITATION("staffcore.troll.levitation");

        public final String langKey;

        TrollAction(String langKey) {
            this.langKey = langKey;
        }
    }

    private static final class GhostItemTask {
        final UUID targetUuid;
        final int entityId;
        final double x;
        final double y;
        final double z;
        int ticksRemaining;

        GhostItemTask(UUID targetUuid, int entityId, double x, double y, double z, int ticksRemaining) {
            this.targetUuid = targetUuid;
            this.entityId = entityId;
            this.x = x;
            this.y = y;
            this.z = z;
            this.ticksRemaining = ticksRemaining;
        }
    }

    private static final class FakeExplosionTask {
        final UUID targetUuid;
        int ticksRemaining;

        FakeExplosionTask(UUID targetUuid, int ticksRemaining) {
            this.targetUuid = targetUuid;
            this.ticksRemaining = ticksRemaining;
        }
    }

    private MediaTrollManager() {
    }

    public static void execute(ServerPlayer actor, ServerPlayer target, TrollAction action) {
        if (actor == null || target == null || action == null) {
            return;
        }
        if (!StaffPermissions.canUseTrollPanel(actor)) {
            actor.sendSystemMessage(StaffStyle.errorKey(actor, "staffcore.common.no_permission"));
            return;
        }
        if (!StaffPermissions.canTrollTarget(actor, target)) {
            actor.sendSystemMessage(StaffStyle.errorKey(actor, "staffcore.common.cannot_target", StaffCompat.getPlayerName(target)));
            return;
        }
        ServerLevel level = StaffCompat.getServerLevel(target);

        switch (action) {
            case FAKE_CREEPER -> triggerFakeCreeper(level, target);
            case LAUNCH -> triggerLaunch(target);
            case GHOST_DIAMOND -> triggerGhostDiamond(level, target);
            case SPIN_180 -> triggerSpin180(target);
            case SCREAMER -> triggerScreamer(target);
            case FIREWORKS -> triggerFireworks(level, target);
            case LEVITATION -> triggerLevitation(target);
        }

        StaffAuditManager.record(
                actor,
                AuditCategory.TROLL,
                "MediaTroll " + action.name() + " on " + StaffCompat.getPlayerName(target)
        );
        actor.sendSystemMessage(StaffStyle.successKey(
                actor,
                "staffcore.troll.executed",
                StaffLang.tr(actor, action.langKey),
                StaffCompat.getPlayerName(target)
        ));
    }

    private static void triggerFakeCreeper(ServerLevel level, ServerPlayer target) {
        Vec3 behind = target.position().subtract(target.getLookAngle().normalize().scale(1.5));
        sendSound(target, SoundEvents.CREEPER_PRIMED, SoundSource.HOSTILE, behind.x, behind.y + 1.0, behind.z, 1.0f, 0.5f);
        StaffCompat.sendParticlesToPlayer(level, target, ParticleTypes.LARGE_SMOKE, behind.x, behind.y + 1.0, behind.z, 16, 0.4, 0.5, 0.4, 0.02);
        // Follow up with a harmless fake creeper explosion sound + particle burst after 1.5s
        FAKE_EXPLOSIONS.add(new FakeExplosionTask(target.getUUID(), 30));
    }

    private static void triggerLaunch(ServerPlayer target) {
        Vec3 launch = new Vec3(0.0, 1.35, 0.0);
        target.setDeltaMovement(launch);
        target.resetFallDistance();
        if (target.connection != null) {
            target.connection.send(new ClientboundSetEntityMotionPacket(target.getId(), launch));
        }
        sendSound(target, SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.PLAYERS, target.getX(), target.getY(), target.getZ(), 1.0f, 1.2f);
    }

    private static void triggerGhostDiamond(ServerLevel level, ServerPlayer target) {
        if (target.connection == null) {
            return;
        }
        Vec3 look = target.getLookAngle();
        Vec3 horizontal = new Vec3(look.x, 0.0, look.z);
        if (horizontal.lengthSqr() < 1.0e-4) {
            horizontal = new Vec3(1.0, 0.0, 0.0);
        } else {
            horizontal = horizontal.normalize();
        }
        double gx = target.getX() + horizontal.x * 2.4;
        double gy = target.getY() + 0.35;
        double gz = target.getZ() + horizontal.z * 2.4;

        int entityId = DisguiseManager.allocateVirtualEntityId();
        UUID entityUuid = UUID.randomUUID();

        ItemEntity dummy = new ItemEntity(level, gx, gy, gz, new ItemStack(Items.DIAMOND, 1));
        dummy.setId(entityId);
        dummy.setNoGravity(true);

        target.connection.send(new ClientboundAddEntityPacket(
                entityId,
                entityUuid,
                gx, gy, gz,
                0.0f, 0.0f,
                StaffCompat.itemEntityType(),
                0,
                Vec3.ZERO,
                0.0
        ));
        List<SynchedEntityData.DataValue<?>> values = dummy.getEntityData().getNonDefaultValues();
        if (values != null && !values.isEmpty()) {
            target.connection.send(new ClientboundSetEntityDataPacket(entityId, values));
        }
        sendSound(target, SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, gx, gy, gz, 0.8f, 1.4f);
        GHOST_ITEMS.add(new GhostItemTask(target.getUUID(), entityId, gx, gy, gz, 60));
    }

    private static void triggerSpin180(ServerPlayer target) {
        if (target.connection == null) {
            return;
        }
        float newYaw = (target.getYRot() + 180.0f) % 360.0f;
        target.connection.teleport(target.getX(), target.getY(), target.getZ(), newYaw, target.getXRot());
    }

    private static void triggerScreamer(ServerPlayer target) {
        if (target.connection != null) {
            target.connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.GUARDIAN_ELDER_EFFECT, 0.0f));
        }
        sendSound(target, SoundEvents.WARDEN_ROAR, SoundSource.HOSTILE, target.getX(), target.getY(), target.getZ(), 1.0f, 0.9f);
        sendSound(target, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.HOSTILE, target.getX(), target.getY(), target.getZ(), 0.9f, 1.0f);
        sendSound(target, SoundEvents.ENDERMAN_SCREAM, SoundSource.HOSTILE, target.getX(), target.getY(), target.getZ(), 1.0f, 0.85f);
    }

    private static void triggerFireworks(ServerLevel level, ServerPlayer target) {
        ItemStack rocketStack = new ItemStack(Items.FIREWORK_ROCKET);
        FireworkExplosion explosion = new FireworkExplosion(
                FireworkExplosion.Shape.STAR,
                IntList.of(0xFF3366, 0x00E5FF, 0xFFD54F),
                IntList.of(0xFFFFFF),
                true,
                true
        );
        rocketStack.set(DataComponents.FIREWORKS, new Fireworks(1, List.of(explosion)));
        FireworkRocketEntity rocket = new FireworkRocketEntity(
                level,
                target.getX(),
                target.getY() + target.getBbHeight() + 0.5,
                target.getZ(),
                rocketStack
        );
        level.addFreshEntity(rocket);
    }

    private static void triggerLevitation(ServerPlayer target) {
        target.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 100, 1, false, true, true));
    }

    private static void sendSound(
            ServerPlayer target,
            SoundEvent event,
            SoundSource source,
            double x,
            double y,
            double z,
            float volume,
            float pitch
    ) {
        sendSoundHolder(target, BuiltInRegistries.SOUND_EVENT.wrapAsHolder(event), source, x, y, z, volume, pitch);
    }

    private static void sendSoundHolder(
            ServerPlayer target,
            Holder<SoundEvent> sound,
            SoundSource source,
            double x,
            double y,
            double z,
            float volume,
            float pitch
    ) {
        if (target.connection == null) {
            return;
        }
        target.connection.send(new ClientboundSoundPacket(
                sound,
                source,
                x, y, z,
                volume, pitch,
                target.getRandom().nextLong()
        ));
    }

    public static void tickServer(MinecraftServer server) {
        if (server == null) {
            return;
        }

        if (!GHOST_ITEMS.isEmpty()) {
            Iterator<GhostItemTask> it = GHOST_ITEMS.iterator();
            while (it.hasNext()) {
                GhostItemTask task = it.next();
                task.ticksRemaining--;
                if (task.ticksRemaining > 0) {
                    continue;
                }
                it.remove();
                ServerPlayer target = server.getPlayerList().getPlayer(task.targetUuid);
                if (target != null && target.connection != null) {
                    target.connection.send(new ClientboundRemoveEntitiesPacket(task.entityId));
                    ServerLevel level = StaffCompat.getServerLevel(target);
                    StaffCompat.sendParticlesToPlayer(level, target, ParticleTypes.POOF, task.x, task.y, task.z, 10, 0.2, 0.2, 0.2, 0.03);
                    sendSound(target, SoundEvents.VILLAGER_NO, SoundSource.PLAYERS, task.x, task.y, task.z, 0.7f, 1.3f);
                }
            }
        }

        if (!FAKE_EXPLOSIONS.isEmpty()) {
            Iterator<FakeExplosionTask> it = FAKE_EXPLOSIONS.iterator();
            while (it.hasNext()) {
                FakeExplosionTask task = it.next();
                task.ticksRemaining--;
                if (task.ticksRemaining > 0) {
                    continue;
                }
                it.remove();
                ServerPlayer target = server.getPlayerList().getPlayer(task.targetUuid);
                if (target != null && target.connection != null) {
                    ServerLevel level = StaffCompat.getServerLevel(target);
                    Vec3 behind = target.position().subtract(target.getLookAngle().normalize().scale(1.5));
                    sendSoundHolder(target, SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, behind.x, behind.y + 1.0, behind.z, 1.0f, 1.0f);
                    StaffCompat.sendParticlesToPlayer(level, target, ParticleTypes.EXPLOSION_EMITTER, behind.x, behind.y + 1.0, behind.z, 2, 0.2, 0.2, 0.2, 0.0);
                }
            }
        }
    }

    public static void clearAll() {
        GHOST_ITEMS.clear();
        FAKE_EXPLOSIONS.clear();
    }
}
