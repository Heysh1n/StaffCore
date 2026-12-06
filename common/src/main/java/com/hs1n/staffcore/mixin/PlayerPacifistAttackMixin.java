package com.hs1n.staffcore.mixin;

import com.hs1n.staffcore.auth.PinGateManager;
import com.hs1n.staffcore.punish.PunishmentManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Player.class)
public abstract class PlayerPacifistAttackMixin {
    @Inject(method = "attack", at = @At("HEAD"), cancellable = true)
    private void staffcore$blockPacifistMeleeAttack(Entity target, CallbackInfo ci) {
        if (!((Object) this instanceof ServerPlayer attacker)) {
            return;
        }
        if (PinGateManager.isAnyFreezeActive(attacker)) {
            PinGateManager.remindFrozen(attacker);
            ci.cancel();
            return;
        }
        if (PunishmentManager.isInDemorganSentence(attacker.getUUID())) {
            ci.cancel();
            return;
        }
        if (target instanceof ServerPlayer victim && PunishmentManager.shouldBlockPacifistMeleeAttack(attacker, victim)) {
            ci.cancel();
        }
    }
}
