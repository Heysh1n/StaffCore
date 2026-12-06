package com.hs1n.staffcore.mixin;

import com.hs1n.staffcore.auth.ManualFreezeManager;
import com.hs1n.staffcore.auth.PinGateManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FishingHook.class)
public abstract class FishingHookFreezeMixin {
    @Inject(method = "canHitEntity", at = @At("HEAD"), cancellable = true)
    private void staffcore$blockHookingFrozenOrAnchor(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (ManualFreezeManager.isFreezeAnchor(entity)
                || (entity instanceof Player p && PinGateManager.isAnyFreezeActive(p))) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "pullEntity", at = @At("HEAD"), cancellable = true)
    private void staffcore$blockPullingFrozenOrAnchor(Entity entity, CallbackInfo ci) {
        if (ManualFreezeManager.isFreezeAnchor(entity)
                || (entity instanceof Player p && PinGateManager.isAnyFreezeActive(p))) {
            ci.cancel();
        }
    }
}
