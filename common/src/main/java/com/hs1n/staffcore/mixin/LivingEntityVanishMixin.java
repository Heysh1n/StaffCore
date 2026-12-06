package com.hs1n.staffcore.mixin;

import com.hs1n.staffcore.disguise.DisguiseManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
public abstract class LivingEntityVanishMixin {
    @Shadow
    protected abstract void removeEffectParticles();

    @Inject(method = "updateEffectVisibility", at = @At("HEAD"), cancellable = true)
    private void staffcore$hideVanishedPotionParticles(CallbackInfo ci) {
        if ((Object) this instanceof ServerPlayer sp && DisguiseManager.isVanishedOrPinFrozen(sp)) {
            this.removeEffectParticles();
            ci.cancel();
        }
    }
}
