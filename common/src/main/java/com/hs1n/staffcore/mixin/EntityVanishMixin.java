package com.hs1n.staffcore.mixin;

import com.hs1n.staffcore.disguise.DisguiseManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class EntityVanishMixin {
    @Inject(method = "canSpawnSprintParticle", at = @At("HEAD"), cancellable = true)
    private void staffcore$blockVanishedSprintParticleCheck(CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof ServerPlayer sp && DisguiseManager.isVanishedOrPinFrozen(sp)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "spawnSprintParticle", at = @At("HEAD"), cancellable = true)
    private void staffcore$blockVanishedSprintParticle(CallbackInfo ci) {
        if ((Object) this instanceof ServerPlayer sp && DisguiseManager.isVanishedOrPinFrozen(sp)) {
            ci.cancel();
        }
    }

    @Inject(method = "playStepSound", at = @At("HEAD"), cancellable = true)
    private void staffcore$blockVanishedStepSound(BlockPos pos, BlockState state, CallbackInfo ci) {
        if ((Object) this instanceof ServerPlayer sp && DisguiseManager.isVanishedOrPinFrozen(sp)) {
            ci.cancel();
        }
    }

    @Inject(method = "isSilent", at = @At("HEAD"), cancellable = true)
    private void staffcore$vanishedIsSilent(CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof ServerPlayer sp && DisguiseManager.isVanishedOrPinFrozen(sp)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "dampensVibrations", at = @At("HEAD"), cancellable = true)
    private void staffcore$vanishedDampensVibrations(CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof ServerPlayer sp && DisguiseManager.isVanishedOrPinFrozen(sp)) {
            cir.setReturnValue(true);
        }
    }
}
