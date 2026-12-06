package com.hs1n.staffcore.mixin;

import com.hs1n.staffcore.punish.PunishmentManager;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerLevel.class)
public abstract class ServerLevelExplosionMixin {
    @Inject(
            method = "explode(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/damagesource/DamageSource;Lnet/minecraft/world/level/ExplosionDamageCalculator;DDDFZLnet/minecraft/world/level/Level$ExplosionInteraction;Lnet/minecraft/core/particles/ParticleOptions;Lnet/minecraft/core/particles/ParticleOptions;Lnet/minecraft/core/Holder;)Lnet/minecraft/world/level/Explosion;",
            at = @At("HEAD"),
            cancellable = true
    )
    private void staffcore$blockDemorganExplosions(
            Entity source,
            DamageSource damageSource,
            ExplosionDamageCalculator damageCalculator,
            double x,
            double y,
            double z,
            float radius,
            boolean fire,
            Level.ExplosionInteraction explosionInteraction,
            ParticleOptions smallExplosionParticles,
            ParticleOptions largeExplosionParticles,
            Holder<SoundEvent> explosionSound,
            CallbackInfoReturnable<Explosion> cir
    ) {
        ServerLevel self = (ServerLevel) (Object) this;
        if (PunishmentManager.isDemorganLevel(self)) {
            cir.setReturnValue(new Explosion(
                    self,
                    source,
                    damageSource,
                    damageCalculator,
                    x,
                    y,
                    z,
                    0.0f,
                    false,
                    Explosion.BlockInteraction.KEEP,
                    smallExplosionParticles,
                    largeExplosionParticles,
                    explosionSound
            ));
        }
    }
}
