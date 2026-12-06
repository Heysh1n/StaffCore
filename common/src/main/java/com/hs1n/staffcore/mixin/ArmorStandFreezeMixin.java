package com.hs1n.staffcore.mixin;

import com.hs1n.staffcore.auth.ManualFreezeManager;
import com.hs1n.staffcore.compat.StaffCompat;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.material.PushReaction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ArmorStand.class)
public abstract class ArmorStandFreezeMixin {
    @Inject(method = "getPistonPushReaction", at = @At("HEAD"), cancellable = true)
    private void staffcore$ignorePistonForFreezeAnchor(CallbackInfoReturnable<PushReaction> cir) {
        if (ManualFreezeManager.isFreezeAnchor((ArmorStand) (Object) this)) {
            cir.setReturnValue(StaffCompat.pistonIgnoreReaction());
        }
    }

    @Inject(method = "isPushable", at = @At("HEAD"), cancellable = true)
    private void staffcore$freezeAnchorNotPushable(CallbackInfoReturnable<Boolean> cir) {
        if (ManualFreezeManager.isFreezeAnchor((ArmorStand) (Object) this)) {
            cir.setReturnValue(false);
        }
    }
}
