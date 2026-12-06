package com.hs1n.staffcore;

import com.hs1n.staffcore.audit.StaffAuditManager;
import com.hs1n.staffcore.auth.ManualFreezeManager;
import com.hs1n.staffcore.auth.PinGateManager;
import com.hs1n.staffcore.command.StaffCommands;
import com.hs1n.staffcore.compat.StaffCompat;
import com.hs1n.staffcore.config.StaffStyle;
import com.hs1n.staffcore.disguise.DisguiseManager;
import com.hs1n.staffcore.disguise.MobDisguiseManager;
import com.hs1n.staffcore.duty.DutyManager;
import com.hs1n.staffcore.gui.StaffGuiMenu;
import com.hs1n.staffcore.punish.PunishmentManager;
import com.hs1n.staffcore.staff.PlayerRecordManager;
import com.hs1n.staffcore.staff.StaffChatManager;
import com.hs1n.staffcore.staff.StaffPermissions;
import com.hs1n.staffcore.staff.StaffProfileManager;
import com.hs1n.staffcore.troll.MediaTrollManager;
import dev.architectury.event.EventResult;
import dev.architectury.event.events.common.BlockEvent;
import dev.architectury.event.events.common.ChatEvent;
import dev.architectury.event.events.common.CommandPerformEvent;
import dev.architectury.event.events.common.CommandRegistrationEvent;
import dev.architectury.event.events.common.EntityEvent;
import dev.architectury.event.events.common.InteractionEvent;
import dev.architectury.event.events.common.LifecycleEvent;
import dev.architectury.event.events.common.PlayerEvent;
import dev.architectury.event.events.common.TickEvent;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.GlowItemFrame;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public final class StaffEventHooks {
    private StaffEventHooks() {
    }

    public static void register() {
        LifecycleEvent.SERVER_STARTING.register(server -> {
            StaffProfileManager.load(server);
            PlayerRecordManager.load(server);
            PunishmentManager.load(server);
            StaffAuditManager.init(server);
        });

        LifecycleEvent.SERVER_STARTED.register(server -> {
            PunishmentManager.configureDemorganLevel(server);
            com.hs1n.staffcore.compat.StaffPlaceholders.register(server);
        });

        LifecycleEvent.SERVER_LEVEL_LOAD.register(PunishmentManager::configureDemorganLevel);

        LifecycleEvent.SERVER_STOPPING.register(server -> {
            DutyManager.onServerStopping(server);
            ManualFreezeManager.onServerStopping(server);
            DisguiseManager.onServerStopping(server);
            MobDisguiseManager.clearAll();
            MediaTrollManager.clearAll();
            StaffChatManager.clearAll();
            StaffAuditManager.flushAndClose();
        });

        LifecycleEvent.SERVER_STOPPED.register(server -> {
            PinGateManager.clearAll();
            ManualFreezeManager.clearAll();
            MobDisguiseManager.clearAll();
            StaffChatManager.clearAll();
            StaffProfileManager.clear();
            PlayerRecordManager.clear();
            PunishmentManager.clear();
        });

        CommandRegistrationEvent.EVENT.register((dispatcher, registry, selection) ->
                StaffCommands.register(dispatcher)
        );

        PlayerEvent.PLAYER_JOIN.register(PinGateManager::onPlayerJoin);

        PlayerEvent.PLAYER_QUIT.register(player -> {
            DutyManager.onPlayerQuit(player);
            PinGateManager.onPlayerQuit(player);
            ManualFreezeManager.onPlayerQuit(player);
            DisguiseManager.onPlayerQuit(player);
            MobDisguiseManager.onPlayerQuit(player);
            PunishmentManager.onPlayerQuit(player);
            StaffChatManager.onPlayerQuit(player);
        });

        PlayerEvent.PLAYER_RESPAWN.register((player, conqueredEnd, removalReason) ->
                PunishmentManager.onPlayerRespawn(player)
        );

        PlayerEvent.CHANGE_DIMENSION.register((player, oldLevel, newLevel) -> {
            StaffAuditManager.onDimensionChanged(player, oldLevel, newLevel);
            if (PunishmentManager.DEMORGAN_DIMENSION.equals(newLevel)) {
                PunishmentManager.enforceDemorganBounds(player);
            }
        });

        TickEvent.SERVER_POST.register(server -> {
            PinGateManager.tickServer(server);
            ManualFreezeManager.tickServer(server);
            DutyManager.tickServer(server);
            DisguiseManager.tickServer(server);
            PunishmentManager.tickServer(server);
            MediaTrollManager.tickServer(server);
            StaffGuiMenu.tickOpenMenus(server);
        });

        ChatEvent.RECEIVED.register(DisguiseManager::handlePublicChat);

        CommandPerformEvent.EVENT.register(event -> {
            if (event.getResults() == null || event.getResults().getContext() == null) {
                return EventResult.pass();
            }
            CommandSourceStack source = event.getResults().getContext().getSource();
            ServerPlayer player = source != null ? source.getPlayer() : null;
            if (player == null) {
                return EventResult.pass();
            }

            String rawCommand = event.getResults().getReader() != null
                    ? event.getResults().getReader().getString()
                    : "";
            String root = StaffAuditManager.extractRootCommand(rawCommand);

            if (PinGateManager.isFrozen(player)) {
                if ("pin".equals(root)) {
                    return EventResult.pass();
                }
                PinGateManager.remindFrozen(player);
                return EventResult.interruptFalse();
            }

            if (PunishmentManager.shouldBlockDemorganCommand(player, rawCommand)) {
                player.sendSystemMessage(StaffStyle.errorKey(player, "staffcore.demorgan.command_blocked"));
                return EventResult.interruptFalse();
            }

            StaffAuditManager.onCommandPerformed(player, rawCommand);
            return EventResult.pass();
        });

        // Demorgan natural & unauthorized mob/crystal spawn guard
        StaffCompat.registerDemorganMobSpawnGuard(PunishmentManager::isDemorganLevel);
        EntityEvent.ADD.register((entity, level) -> {
            if (PunishmentManager.shouldBlockDemorganEntityAdd(entity, level)) {
                return EventResult.interruptFalse();
            }
            return EventResult.pass();
        });

        // Damage protection: Demorgan explosions, frozen players, Demorgan prisoners, and Pacifist PvP block
        EntityEvent.LIVING_HURT.register((entity, source, amount) -> {
            if (PunishmentManager.isExplosionDamageInDemorgan(entity, source)) {
                return EventResult.interruptFalse();
            }
            if (entity instanceof ServerPlayer victim) {
                if (PinGateManager.isAnyFreezeActive(victim)) {
                    return EventResult.interruptFalse();
                }
                if (PunishmentManager.isInDemorganSentence(victim.getUUID())) {
                    return EventResult.interruptFalse();
                }
                if (PunishmentManager.isPvpBlockedByPacifist(victim, source)) {
                    return EventResult.interruptFalse();
                }
            }
            if (source != null && source.getEntity() instanceof ServerPlayer attacker) {
                if (PinGateManager.isAnyFreezeActive(attacker)) {
                    PinGateManager.remindFrozen(attacker);
                    return EventResult.interruptFalse();
                }
                if (PunishmentManager.isInDemorganSentence(attacker.getUUID())) {
                    return EventResult.interruptFalse();
                }
            }
            return EventResult.pass();
        });

        // Item drop protection: frozen players + Admin ON_DUTY anti-cheat
        PlayerEvent.DROP_ITEM.register((player, entity) -> {
            if (player instanceof ServerPlayer sp) {
                if (PinGateManager.isAnyFreezeActive(sp)) {
                    PinGateManager.remindFrozen(sp);
                    return EventResult.interruptFalse();
                }
                if (DutyManager.isAdminAntiCheatRestricted(sp)) {
                    sp.sendSystemMessage(StaffStyle.errorKey(sp, "staffcore.duty.anticheat_blocked"), true);
                    return EventResult.interruptFalse();
                }
            }
            return EventResult.pass();
        });

        PlayerEvent.PICKUP_ITEM_PRE.register((player, entity, stack) -> {
            if (player instanceof ServerPlayer sp && PinGateManager.isAnyFreezeActive(sp)) {
                return EventResult.interruptFalse();
            }
            return EventResult.pass();
        });

        PlayerEvent.ATTACK_ENTITY.register((player, level, target, hand, hitResult) -> {
            if (player instanceof ServerPlayer sp) {
                if (PinGateManager.isAnyFreezeActive(sp)) {
                    PinGateManager.remindFrozen(sp);
                    return EventResult.interruptFalse();
                }
                if (PunishmentManager.isInDemorganSentence(sp.getUUID())) {
                    return EventResult.interruptFalse();
                }
                if (target instanceof ServerPlayer victim
                        && PunishmentManager.shouldBlockPacifistMeleeAttack(sp, victim)) {
                    return EventResult.interruptFalse();
                }
            }
            return EventResult.pass();
        });

        StaffCompat.registerRightClickBlock((player, hand, pos, face) -> {
            if (player instanceof ServerPlayer sp) {
                if (PinGateManager.isAnyFreezeActive(sp)) {
                    PinGateManager.remindFrozen(sp);
                    return EventResult.interruptFalse();
                }
                ServerLevel sl = StaffCompat.getServerLevel(sp);
                BlockState state = sl.getBlockState(pos);
                ItemStack held = sp.getItemInHand(hand);

                if (PunishmentManager.shouldBlockDemorganBlockInteract(sp, state, held)) {
                    sp.inventoryMenu.sendAllDataToRemote();
                    return EventResult.interruptFalse();
                }
                if (PunishmentManager.shouldBlockPacifistRangedUse(sp, held)) {
                    sp.inventoryMenu.sendAllDataToRemote();
                    return EventResult.interruptFalse();
                }

                if (PunishmentManager.isPacifist(sp)) {
                    if ((PunishmentManager.isHazardousPacifistItem(held) || PunishmentManager.isHazardousPacifistBlock(state))
                            && PunishmentManager.shouldBlockPacifistHazard(sp, Vec3.atCenterOf(pos))) {
                        return EventResult.interruptFalse();
                    }
                }

                if (hand == InteractionHand.MAIN_HAND) {
                    StaffAuditManager.onContainerOpened(sp, sl, pos);
                }
            }
            return EventResult.pass();
        });

        StaffCompat.registerLeftClickBlock((player, hand, pos, face) -> {
            if (player instanceof ServerPlayer sp && PinGateManager.isAnyFreezeActive(sp)) {
                PinGateManager.remindFrozen(sp);
                return EventResult.interruptFalse();
            }
            return EventResult.pass();
        });

        InteractionEvent.INTERACT_ENTITY.register((player, entity, hand) -> {
            if (player instanceof ServerPlayer sp) {
                if (PinGateManager.isAnyFreezeActive(sp)) {
                    PinGateManager.remindFrozen(sp);
                    return EventResult.interruptFalse();
                }
                if (PunishmentManager.shouldBlockDemorganItem(sp, sp.getItemInHand(hand))) {
                    sp.inventoryMenu.sendAllDataToRemote();
                    return EventResult.interruptFalse();
                }
                // Admin ON_DUTY anti-cheat: block placing items into Item Frames, Armor Stands, or handing to players
                if (DutyManager.isAdminAntiCheatRestricted(sp)) {
                    if (entity instanceof ItemFrame
                            || entity instanceof GlowItemFrame
                            || entity instanceof ArmorStand
                            || entity instanceof ServerPlayer) {
                        if (!sp.getItemInHand(hand).isEmpty()) {
                            sp.sendSystemMessage(StaffStyle.errorKey(sp, "staffcore.duty.anticheat_blocked"), true);
                            return EventResult.interruptFalse();
                        }
                    }
                }
                if (PunishmentManager.isPacifist(sp)) {
                    ItemStack held = sp.getItemInHand(hand);
                    if (PunishmentManager.isHazardousPacifistItem(held)
                            && PunishmentManager.shouldBlockPacifistHazard(sp, entity.position())) {
                        return EventResult.interruptFalse();
                    }
                }
            }
            return EventResult.pass();
        });

        StaffCompat.registerBlockBreak((level, pos, state, player) -> {
            if (player != null) {
                if (PinGateManager.isAnyFreezeActive(player)) {
                    PinGateManager.remindFrozen(player);
                    return EventResult.interruptFalse();
                }
                if (PunishmentManager.isInDemorganSentence(player.getUUID())) {
                    return EventResult.interruptFalse();
                }
            }
            return EventResult.pass();
        });

        BlockEvent.PLACE.register((level, pos, state, placer) -> {
            if (placer instanceof ServerPlayer sp) {
                if (PinGateManager.isAnyFreezeActive(sp)) {
                    PinGateManager.remindFrozen(sp);
                    return EventResult.interruptFalse();
                }
                if (PunishmentManager.isInDemorganSentence(sp.getUUID())
                        || PunishmentManager.shouldBlockDemorganBlockPlace(sp, state)) {
                    return EventResult.interruptFalse();
                }
                if (PunishmentManager.isPacifist(sp)
                        && PunishmentManager.isHazardousPacifistBlock(state)
                        && PunishmentManager.shouldBlockPacifistHazard(sp, Vec3.atCenterOf(pos))) {
                    return EventResult.interruptFalse();
                }
            }
            return EventResult.pass();
        });
    }
}
