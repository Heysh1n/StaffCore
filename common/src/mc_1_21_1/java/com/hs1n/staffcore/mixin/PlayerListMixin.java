package com.hs1n.staffcore.mixin;

import com.hs1n.staffcore.auth.PinGateManager;
import com.hs1n.staffcore.duty.DutyManager;
import com.mojang.authlib.GameProfile;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.net.SocketAddress;

@Mixin(PlayerList.class)
public abstract class PlayerListMixin {
    @Inject(method = "canPlayerLogin", at = @At("HEAD"), cancellable = true)
    private void staffcore$checkOnboardingCooldown(SocketAddress address, GameProfile profile, CallbackInfoReturnable<Component> cir) {
        if (profile == null || profile.getId() == null) {
            return;
        }
        Component denial = PinGateManager.checkLoginCooldown(profile.getId());
        if (denial != null) {
            cir.setReturnValue(denial);
        }
    }

    @Inject(method = "remove", at = @At("HEAD"))
    private void staffcore$restoreDutyBeforeSave(ServerPlayer player, CallbackInfo ci) {
        DutyManager.onPlayerPreDisconnect(player);
    }
}
