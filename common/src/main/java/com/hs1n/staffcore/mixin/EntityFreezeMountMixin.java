package com.hs1n.staffcore.mixin;

import com.hs1n.staffcore.auth.ManualFreezeManager;
import com.hs1n.staffcore.auth.PinGateManager;
import com.hs1n.staffcore.compat.StaffCompat;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class EntityFreezeMountMixin {
    @Unique
    private boolean staffcore$isFrozenOrAnchor() {
        Entity self = (Entity) (Object) this;
        return ManualFreezeManager.isFreezeAnchor(self)
                || (self instanceof Player p && PinGateManager.isAnyFreezeActive(p));
    }

    @Inject(method = "stopRiding", at = @At("HEAD"), cancellable = true)
    private void staffcore$blockFrozenStopRiding(CallbackInfo ci) {
        if ((Object) this instanceof ServerPlayer sp && ManualFreezeManager.shouldBlockDismount(sp)) {
            ManualFreezeManager.remindFrozen(sp);
            ci.cancel();
        }
    }

    @Inject(method = "removeVehicle", at = @At("HEAD"), cancellable = true)
    private void staffcore$blockFrozenRemoveVehicle(CallbackInfo ci) {
        if ((Object) this instanceof ServerPlayer sp && ManualFreezeManager.shouldBlockDismount(sp)) {
            ci.cancel();
        }
    }

    @Inject(method = "getPistonPushReaction", at = @At("HEAD"), cancellable = true)
    private void staffcore$ignorePistonPush(CallbackInfoReturnable<PushReaction> cir) {
        if (staffcore$isFrozenOrAnchor()) {
            cir.setReturnValue(StaffCompat.pistonIgnoreReaction());
        }
    }

    @Inject(method = "isPushedByFluid", at = @At("HEAD"), cancellable = true)
    private void staffcore$ignoreFluidPush(CallbackInfoReturnable<Boolean> cir) {
        if (staffcore$isFrozenOrAnchor()) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "push(Lnet/minecraft/world/entity/Entity;)V", at = @At("HEAD"), cancellable = true)
    private void staffcore$ignoreEntityPush(Entity other, CallbackInfo ci) {
        if (staffcore$isFrozenOrAnchor()) {
            ci.cancel();
        }
    }

    @Inject(method = "push(DDD)V", at = @At("HEAD"), cancellable = true)
    private void staffcore$ignoreDeltaPush(double x, double y, double z, CallbackInfo ci) {
        if (staffcore$isFrozenOrAnchor()) {
            ci.cancel();
        }
    }

    @Inject(method = "push(Lnet/minecraft/world/phys/Vec3;)V", at = @At("HEAD"), cancellable = true)
    private void staffcore$ignoreVecPush(Vec3 vec, CallbackInfo ci) {
        if (staffcore$isFrozenOrAnchor()) {
            ci.cancel();
        }
    }
}
