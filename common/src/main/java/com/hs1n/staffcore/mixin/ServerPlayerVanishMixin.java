package com.hs1n.staffcore.mixin;

import com.hs1n.staffcore.disguise.DisguiseManager;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerPlayer.class)
public abstract class ServerPlayerVanishMixin {
    @Inject(method = "broadcastToPlayer", at = @At("HEAD"), cancellable = true)
    private void staffcore$hideVanishedFromTracking(ServerPlayer viewer, CallbackInfoReturnable<Boolean> cir) {
        if (DisguiseManager.shouldHideVanishedFrom(viewer, (ServerPlayer) (Object) this)) {
            cir.setReturnValue(false);
        }
    }
}
