package com.hs1n.staffcore.mixin;

import com.hs1n.staffcore.disguise.DisguiseManager;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(ServerCommonPacketListenerImpl.class)
public abstract class ServerCommonPacketListenerImplMixin {
    @ModifyVariable(
            method = "send(Lnet/minecraft/network/protocol/Packet;)V",
            at = @At("HEAD"),
            argsOnly = true
    )
    private Packet<?> staffcore$rewriteTabPacket(Packet<?> packet) {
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
        }
        return packet;
    }
}
