package com.hs1n.staffcore.mixin;

import com.hs1n.staffcore.punish.PunishmentManager;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Projectile.class)
public abstract class ProjectilePacifistMixin {
    @Inject(method = "onHit", at = @At("HEAD"), cancellable = true)
    private void staffcore$blockPacifistProjectileHit(HitResult hitResult, CallbackInfo ci) {
        Projectile self = (Projectile) (Object) this;
        if (PunishmentManager.shouldBlockPacifistProjectileHit(self, hitResult)) {
            self.discard();
            ci.cancel();
        }
    }
}
