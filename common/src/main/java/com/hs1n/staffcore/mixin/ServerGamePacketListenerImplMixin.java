package com.hs1n.staffcore.mixin;

import com.hs1n.staffcore.audit.StaffAuditManager;
import com.hs1n.staffcore.auth.ManualFreezeManager;
import com.hs1n.staffcore.auth.PinGateManager;
import com.hs1n.staffcore.compat.StaffCompat;
import com.hs1n.staffcore.config.StaffCoreConfig;
import com.hs1n.staffcore.config.StaffStyle;
import com.hs1n.staffcore.duty.DutyManager;
import com.hs1n.staffcore.gui.StaffGuiMenu;
import com.hs1n.staffcore.punish.PunishmentManager;
import net.minecraft.network.chat.LastSeenMessages;
import net.minecraft.network.chat.PlayerChatMessage;
import net.minecraft.network.protocol.game.ServerboundChatCommandSignedPacket;
import net.minecraft.network.protocol.game.ServerboundContainerButtonClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerGamePacketListenerImplMixin {
    @Unique
    private static final String ENSURE_SAME_THREAD =
            "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread("
                    + "Lnet/minecraft/network/protocol/Packet;"
                    + "Lnet/minecraft/network/PacketListener;"
                    + "Lnet/minecraft/server/level/ServerLevel;)V";

    @Shadow
    public ServerPlayer player;

    @Inject(method = "handleMovePlayer", at = @At(value = "INVOKE", target = ENSURE_SAME_THREAD, shift = At.Shift.AFTER), cancellable = true)
    private void staffcore$handleMovePlayer(ServerboundMovePlayerPacket packet, CallbackInfo ci) {
        if (PinGateManager.isFrozen(this.player)) {
            if (packet.hasPosition()) {
                PinGateManager.enforceAnchor(this.player, false);
            }
            ci.cancel();
            return;
        }
        if (ManualFreezeManager.isFrozen(this.player)) {
            ManualFreezeManager.handleMoveAttempt(this.player, packet);
            ci.cancel();
            return;
        }
        // Hard 200x200 Demorgan boundary check BEFORE chunk movement runs (applies to ALL players incl. OWNER/OP).
        if (packet.hasPosition() && PunishmentManager.isInDemorganDimension(this.player)) {
            int limit = StaffCoreConfig.get().demorganBorderRadius;
            double nextX = packet.getX(this.player.getX());
            double nextY = packet.getY(this.player.getY());
            double nextZ = packet.getZ(this.player.getZ());
            if (Math.abs(nextX) > limit || Math.abs(nextZ) > limit || nextY < PunishmentManager.DEMORGAN_VOID_RESCUE_Y) {
                PunishmentManager.enforceDemorganBounds(this.player);
                ci.cancel();
            }
        }
    }

    @Inject(method = "handlePlayerInput", at = @At(value = "INVOKE", target = ENSURE_SAME_THREAD, shift = At.Shift.AFTER), cancellable = true)
    private void staffcore$handlePlayerInput(ServerboundPlayerInputPacket packet, CallbackInfo ci) {
        if (PinGateManager.isAnyFreezeActive(this.player)) {
            if (ManualFreezeManager.isFrozen(this.player)) {
                ManualFreezeManager.handlePlayerInput(this.player, StaffCompat.isDismountInput(packet));
            }
            ci.cancel();
        }
    }

    @Inject(method = "handlePlayerCommand", at = @At(value = "INVOKE", target = ENSURE_SAME_THREAD, shift = At.Shift.AFTER), cancellable = true)
    private void staffcore$handlePlayerCommand(ServerboundPlayerCommandPacket packet, CallbackInfo ci) {
        if (PinGateManager.isAnyFreezeActive(this.player)) {
            if (ManualFreezeManager.isFrozen(this.player)) {
                ManualFreezeManager.enforceAnchor(this.player, false);
            }
            ci.cancel();
        }
    }

    @Inject(method = "handleMoveVehicle", at = @At(value = "INVOKE", target = ENSURE_SAME_THREAD, shift = At.Shift.AFTER), cancellable = true)
    private void staffcore$handleMoveVehicle(ServerboundMoveVehiclePacket packet, CallbackInfo ci) {
        if (PinGateManager.isFrozen(this.player)) {
            PinGateManager.enforceAnchor(this.player, true);
            ci.cancel();
            return;
        }
        if (ManualFreezeManager.isFrozen(this.player)) {
            ManualFreezeManager.enforceAnchor(this.player, true);
            ci.cancel();
            return;
        }
        if (PunishmentManager.isInDemorganDimension(this.player) && PunishmentManager.enforceDemorganBounds(this.player)) {
            ci.cancel();
        }
    }

    @Inject(method = "handleContainerClick", at = @At(value = "INVOKE", target = ENSURE_SAME_THREAD, shift = At.Shift.AFTER), cancellable = true)
    private void staffcore$handleContainerClick(ServerboundContainerClickPacket packet, CallbackInfo ci) {
        // 1. StaffCore 54-slot GUI panels (completely theft-proof)
        if (this.player.containerMenu instanceof StaffGuiMenu guiMenu) {
            if (StaffCompat.getContainerClickId(packet) == guiMenu.containerId) {
                int slot = StaffCompat.getContainerClickSlot(packet);
                int button = StaffCompat.getContainerClickButton(packet);
                boolean shift = StaffCompat.isContainerQuickMoveClick(packet);
                guiMenu.handleSlotClick(this.player, slot, button, shift);
            }
            this.player.containerMenu.sendAllDataToRemote();
            ci.cancel();
            return;
        }

        // 2. PIN or manual freeze lock
        if (PinGateManager.isAnyFreezeActive(this.player)) {
            this.player.containerMenu.sendAllDataToRemote();
            PinGateManager.remindFrozen(this.player);
            ci.cancel();
            return;
        }

        // 3. Admin ON_DUTY anti-cheat: block throwing items or putting items into external containers
        if (DutyManager.isAdminAntiCheatRestricted(this.player)) {
            boolean throwing = StaffCompat.isContainerThrowClick(packet);
            boolean externalContainer = this.player.containerMenu != this.player.inventoryMenu;
            if (throwing || externalContainer) {
                this.player.containerMenu.sendAllDataToRemote();
                this.player.sendSystemMessage(StaffStyle.errorKey(this.player, "staffcore.duty.anticheat_blocked"), true);
                ci.cancel();
                return;
            }
        }

        StaffAuditManager.onContainerClick(this.player, packet);
    }

    @Inject(method = "handleContainerButtonClick", at = @At(value = "INVOKE", target = ENSURE_SAME_THREAD, shift = At.Shift.AFTER), cancellable = true)
    private void staffcore$handleContainerButtonClick(ServerboundContainerButtonClickPacket packet, CallbackInfo ci) {
        if (this.player.containerMenu instanceof StaffGuiMenu || PinGateManager.isAnyFreezeActive(this.player)) {
            this.player.containerMenu.sendAllDataToRemote();
            ci.cancel();
        }
    }

    @Inject(method = "handleSetCarriedItem", at = @At(value = "INVOKE", target = ENSURE_SAME_THREAD, shift = At.Shift.AFTER), cancellable = true)
    private void staffcore$handleSetCarriedItem(ServerboundSetCarriedItemPacket packet, CallbackInfo ci) {
        if (PinGateManager.isAnyFreezeActive(this.player)) {
            this.player.inventoryMenu.sendAllDataToRemote();
            ci.cancel();
        }
    }

    @Inject(method = "handlePlayerAction", at = @At(value = "INVOKE", target = ENSURE_SAME_THREAD, shift = At.Shift.AFTER), cancellable = true)
    private void staffcore$handlePlayerAction(ServerboundPlayerActionPacket packet, CallbackInfo ci) {
        if (PinGateManager.isAnyFreezeActive(this.player)) {
            this.player.inventoryMenu.sendAllDataToRemote();
            PinGateManager.remindFrozen(this.player);
            ci.cancel();
            return;
        }
        // Admin ON_DUTY anti-cheat: block Q drop / Ctrl+Q drop stack
        ServerboundPlayerActionPacket.Action action = packet.getAction();
        if (DutyManager.isAdminAntiCheatRestricted(this.player)) {
            if (action == ServerboundPlayerActionPacket.Action.DROP_ITEM
                    || action == ServerboundPlayerActionPacket.Action.DROP_ALL_ITEMS) {
                this.player.inventoryMenu.sendAllDataToRemote();
                this.player.sendSystemMessage(StaffStyle.errorKey(this.player, "staffcore.duty.anticheat_blocked"), true);
                ci.cancel();
                return;
            }
        }
        // Block releasing bow / trident while restricted in Demorgan or under Pacifist targeting players
        if (action == ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM) {
            ItemStack useItem = this.player.getUseItem();
            if (PunishmentManager.shouldBlockDemorganItem(this.player, useItem)
                    || PunishmentManager.shouldBlockPacifistRangedUse(this.player, useItem)) {
                this.player.stopUsingItem();
                this.player.inventoryMenu.sendAllDataToRemote();
                ci.cancel();
            }
        }
    }

    @Inject(method = "handleUseItemOn", at = @At(value = "INVOKE", target = ENSURE_SAME_THREAD, shift = At.Shift.AFTER), cancellable = true)
    private void staffcore$handleUseItemOn(ServerboundUseItemOnPacket packet, CallbackInfo ci) {
        if (PinGateManager.isAnyFreezeActive(this.player)) {
            PinGateManager.remindFrozen(this.player);
            ci.cancel();
            return;
        }
        ItemStack handItem = this.player.getItemInHand(StaffCompat.getUseItemOnHand(packet));
        var hitResult = StaffCompat.getUseItemOnHitResult(packet);
        var targetPos = hitResult != null ? hitResult.getBlockPos() : null;
        var targetState = targetPos != null ? StaffCompat.getServerLevel(this.player).getBlockState(targetPos) : null;
        if (PunishmentManager.shouldBlockDemorganBlockInteract(this.player, targetState, handItem)) {
            this.player.inventoryMenu.sendAllDataToRemote();
            ci.cancel();
            return;
        }
        if (PunishmentManager.shouldBlockPacifistRangedUse(this.player, handItem)) {
            this.player.inventoryMenu.sendAllDataToRemote();
            ci.cancel();
            return;
        }
        if (PunishmentManager.isPacifist(this.player)) {
            ItemStack main = this.player.getItemInHand(InteractionHand.MAIN_HAND);
            ItemStack off = this.player.getItemInHand(InteractionHand.OFF_HAND);
            if ((PunishmentManager.isHazardousPacifistItem(main) || PunishmentManager.isHazardousPacifistItem(off))
                    && PunishmentManager.shouldBlockPacifistHazard(this.player, this.player.position())) {
                this.player.inventoryMenu.sendAllDataToRemote();
                ci.cancel();
            }
        }
    }

    @Inject(method = "handleUseItem", at = @At(value = "INVOKE", target = ENSURE_SAME_THREAD, shift = At.Shift.AFTER), cancellable = true)
    private void staffcore$handleUseItem(ServerboundUseItemPacket packet, CallbackInfo ci) {
        if (PinGateManager.isAnyFreezeActive(this.player)) {
            PinGateManager.remindFrozen(this.player);
            ci.cancel();
            return;
        }
        ItemStack handItem = this.player.getItemInHand(StaffCompat.getUseItemHand(packet));
        if (PunishmentManager.shouldBlockDemorganItem(this.player, handItem)) {
            this.player.inventoryMenu.sendAllDataToRemote();
            ci.cancel();
            return;
        }
        if (PunishmentManager.shouldBlockPacifistRangedUse(this.player, handItem)) {
            this.player.inventoryMenu.sendAllDataToRemote();
            ci.cancel();
            return;
        }
        if (PunishmentManager.isPacifist(this.player)) {
            ItemStack main = this.player.getItemInHand(InteractionHand.MAIN_HAND);
            ItemStack off = this.player.getItemInHand(InteractionHand.OFF_HAND);
            if ((PunishmentManager.isHazardousPacifistItem(main) || PunishmentManager.isHazardousPacifistItem(off))
                    && PunishmentManager.shouldBlockPacifistHazard(this.player, this.player.position())) {
                this.player.inventoryMenu.sendAllDataToRemote();
                ci.cancel();
            }
        }
    }

    @Inject(method = "handleInteract", at = @At(value = "INVOKE", target = ENSURE_SAME_THREAD, shift = At.Shift.AFTER), cancellable = true)
    private void staffcore$handleInteract(ServerboundInteractPacket packet, CallbackInfo ci) {
        if (PinGateManager.isAnyFreezeActive(this.player)) {
            PinGateManager.remindFrozen(this.player);
            ci.cancel();
        }
    }

    @Inject(method = "handleSetCreativeModeSlot", at = @At(value = "INVOKE", target = ENSURE_SAME_THREAD, shift = At.Shift.AFTER), cancellable = true)
    private void staffcore$handleSetCreativeModeSlot(ServerboundSetCreativeModeSlotPacket packet, CallbackInfo ci) {
        if (PinGateManager.isAnyFreezeActive(this.player)) {
            this.player.inventoryMenu.sendAllDataToRemote();
            PinGateManager.remindFrozen(this.player);
            ci.cancel();
            return;
        }
        if (DutyManager.isAdminAntiCheatRestricted(this.player) && packet.slotNum() < 0) {
            this.player.inventoryMenu.sendAllDataToRemote();
            this.player.sendSystemMessage(StaffStyle.errorKey(this.player, "staffcore.duty.anticheat_blocked"), true);
            ci.cancel();
        }
    }

    @Inject(method = "broadcastChatMessage", at = @At("HEAD"), cancellable = true)
    private void staffcore$blockFrozenChat(PlayerChatMessage message, CallbackInfo ci) {
        if (PinGateManager.isFrozen(this.player)) {
            PinGateManager.remindFrozen(this.player);
            ci.cancel();
        }
    }

    @Inject(method = "performUnsignedChatCommand", at = @At("HEAD"), cancellable = true)
    private void staffcore$guardUnsignedCommand(String command, CallbackInfo ci) {
        if (staffcore$shouldBlockCommandPacket(command)) {
            ci.cancel();
        }
    }

    @Inject(method = "performSignedChatCommand", at = @At("HEAD"), cancellable = true)
    private void staffcore$guardSignedCommand(ServerboundChatCommandSignedPacket packet, LastSeenMessages lastSeen, CallbackInfo ci) {
        if (packet != null && staffcore$shouldBlockCommandPacket(packet.command())) {
            ci.cancel();
        }
    }

    @Unique
    private boolean staffcore$shouldBlockCommandPacket(String rawCommand) {
        if (this.player == null) {
            return false;
        }
        String root = StaffAuditManager.extractRootCommand(rawCommand);
        if (PinGateManager.isFrozen(this.player)) {
            if ("pin".equals(root)) {
                return false;
            }
            PinGateManager.remindFrozen(this.player);
            return true;
        }
        if (PunishmentManager.shouldBlockDemorganCommand(this.player, rawCommand)) {
            this.player.sendSystemMessage(StaffStyle.errorKey(this.player, "staffcore.demorgan.command_blocked"));
            return true;
        }
        return false;
    }
}
