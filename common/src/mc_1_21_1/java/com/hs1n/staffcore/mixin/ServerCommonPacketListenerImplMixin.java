package com.hs1n.staffcore.mixin;

import com.hs1n.staffcore.disguise.DisguiseManager;
import com.hs1n.staffcore.disguise.MobDisguiseManager;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerCommonPacketListenerImpl.class)
public abstract class ServerCommonPacketListenerImplMixin {
    @ModifyVariable(
            method = "send(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketSendListener;)V",
            at = @At("HEAD"),
            argsOnly = true
    )
    private Packet<?> staffcore$rewriteOutgoingPacket(Packet<?> packet) {
        if ((Object) this instanceof ServerGamePacketListenerImpl gameListener
                && gameListener.player != null) {
            if (packet instanceof ClientboundPlayerInfoUpdatePacket infoPacket) {
                return DisguiseManager.rewritePlayerInfoPacket(gameListener.player, infoPacket);
            }
            if (packet instanceof ClientboundSetEquipmentPacket equipPacket) {
                return DisguiseManager.rewriteEquipmentPacket(gameListener.player, equipPacket);
            }
            if (packet instanceof ClientboundBundlePacket bundlePacket) {
                return DisguiseManager.rewriteBundlePacket(gameListener.player, bundlePacket);
            }
            if ((packet instanceof ClientboundAddEntityPacket || packet instanceof ClientboundSetEntityDataPacket)
                    && MobDisguiseManager.hasAnyDisguise()) {
                @SuppressWarnings("unchecked")
                Packet<? super ClientGamePacketListener> gamePacket = (Packet<? super ClientGamePacketListener>) packet;
                return MobDisguiseManager.rewriteOutgoingPacket(gameListener.player, gamePacket);
            }
        }
        return packet;
    }

    @Inject(
            method = "send(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketSendListener;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void staffcore$blockVanishedOutgoingPacket(Packet<?> packet, PacketSendListener listener, CallbackInfo ci) {
        if ((Object) this instanceof ServerGamePacketListenerImpl gameListener
                && gameListener.player != null
                && DisguiseManager.shouldDropOutgoingPacket(gameListener.player, packet)) {
            ci.cancel();
        }
    }
}
